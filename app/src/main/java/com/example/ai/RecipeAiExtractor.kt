package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.model.ExtractedRecipeDraft
import com.example.model.ImportStage
import com.example.model.Ingredient
import com.example.util.RecipeMath
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "RecipeAiExtractor"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class RecipeAiExtractor {

    private val recipeSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Clean, accurate recipe title"),
            "description" to Schema.string(description = "Short 1-2 sentence appetizing description"),
            "creator" to Schema.string(description = "Creator or author name if explicitly present, else empty string"),
            "prepTimeMinutes" to Schema.integer(description = "Preparation time in minutes, 0 if unspecified"),
            "cookTimeMinutes" to Schema.integer(description = "Cooking time in minutes, 0 if unspecified"),
            "totalTimeMinutes" to Schema.integer(description = "Total time in minutes, 0 if unspecified"),
            "servings" to Schema.integer(description = "Number of servings (default 2 if unspecified)"),
            "difficulty" to Schema.enumeration(
                values = listOf("easy", "medium", "hard", "unspecified"),
                description = "Recipe difficulty"
            ),
            "cookingTemperature" to Schema.string(description = "Cooking temperature if stated (e.g. 200°C / 400°F), else 'unspecified'"),
            "nutritionSummary" to Schema.string(description = "Reliable nutrition info per serving if stated, else empty string"),
            "ingredients" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "name" to Schema.string(description = "Ingredient name only, without quantity"),
                        "quantity" to Schema.double(description = "Numeric quantity, 0.0 if unspecified"),
                        "quantitySpecified" to Schema.boolean(description = "True only if a numeric quantity was stated; false for 'a little', 'pinch', 'to taste', or missing"),
                        "unit" to Schema.string(description = "Measurement unit like g, ml, cup, tbsp, tsp, oz, lb, or empty string"),
                        "category" to Schema.enumeration(
                            values = RecipeMath.GROCERY_CATEGORIES,
                            description = "Grocery aisle category"
                        )
                    ),
                    optionalProperties = listOf("quantity", "unit")
                ),
                description = "Structured ingredient list"
            ),
            "instructions" to Schema.array(
                items = Schema.string(),
                description = "Clear numbered cooking steps in sequential order without inventing missing steps"
            ),
            "categories" to Schema.array(
                items = Schema.string(),
                description = "Applicable meal categories from Breakfast, Lunch, Dinner, Dessert, Snacks, Drinks, Vegetarian"
            ),
            "tags" to Schema.array(
                items = Schema.string(),
                description = "Up to 6 concise lowercase tags"
            ),
            "missingFields" to Schema.array(
                items = Schema.string(),
                description = "Names of fields that were missing or uncertain in the source (e.g., prepTime, ingredients, instructions, cookingTemperature)"
            )
        ),
        optionalProperties = listOf(
            "description",
            "creator",
            "prepTimeMinutes",
            "cookTimeMinutes",
            "totalTimeMinutes",
            "cookingTemperature",
            "nutritionSummary",
            "categories",
            "tags",
            "missingFields"
        )
    )

    private val systemPrompt = content {
        text(
            """
            You are a precise culinary data extractor for a personal cookbook app.
            Extract recipe information ONLY from the provided sources (video audio/visuals, captions, metadata, website JSON-LD/text, or screenshots).
            STRICT HONESTY RULES:
            1. NEVER invent or hallucinate missing ingredients, measurements, temperatures, or cooking steps.
            2. If an ingredient says "a little sugar", "a pinch of salt", or "to taste" without a number, set quantitySpecified=false, quantity=0.0, unit="".
            3. Convert fraction quantities like "1/2" to 0.5, "1/4" to 0.25, "1 1/2" to 1.5.
            4. Preserve the creator's intended cooking method in clear sequential steps.
            5. If temperature, prep time, cook time, ingredients, or instructions are missing or uncertain, leave them unspecified (0 or empty) and list the missing field names in missingFields.
            6. If the provided content contains NO recipe information at all, return an empty ingredients array, empty instructions array, and include "recipe_content_unavailable" in missingFields.
            """.trimIndent()
        )
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = recipeSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; failing over to gemini-3.5-flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model transient error; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun extractRecipe(
        sourceUrl: String,
        sourcePlatform: String,
        fetchedTitle: String,
        fetchedDescription: String,
        fetchedCreator: String,
        fetchedImageUrl: String,
        structuredJsonLd: String,
        pageTextSnippet: String,
        userCaptionOrText: String,
        images: List<Bitmap> = emptyList(),
        mediaBytes: ByteArray? = null,
        mediaMimeType: String? = null,
        onStageChange: (ImportStage) -> Unit
    ): Result<ExtractedRecipeDraft> {
        return try {
            onStageChange(ImportStage.IDENTIFYING_INGREDIENTS)

            val promptText = buildString {
                appendLine("Extract the recipe from the available sources below.")
                if (sourceUrl.isNotBlank()) appendLine("Source URL: $sourceUrl")
                appendLine("Platform: $sourcePlatform")
                if (fetchedTitle.isNotBlank()) appendLine("Page/Video Title: $fetchedTitle")
                if (fetchedCreator.isNotBlank()) appendLine("Creator: $fetchedCreator")
                if (fetchedDescription.isNotBlank()) appendLine("Meta Description: $fetchedDescription")
                if (userCaptionOrText.isNotBlank()) {
                    appendLine("--- USER PROVIDED CAPTION / TEXT ---")
                    appendLine(userCaptionOrText.take(8000))
                }
                if (structuredJsonLd.isNotBlank()) {
                    appendLine("--- WEBSITE JSON-LD RECIPE DATA ---")
                    appendLine(structuredJsonLd.take(7000))
                }
                if (pageTextSnippet.isNotBlank()) {
                    appendLine("--- WEBSITE TEXT CONTENT ---")
                    appendLine(pageTextSnippet.take(6000))
                }
                if (images.isNotEmpty()) {
                    appendLine("Also analyze the attached screenshot(s)/photo(s) for recipe text, ingredients, and instructions (OCR + visual understanding).")
                }
                if (mediaBytes != null && !mediaMimeType.isNullOrBlank()) {
                    appendLine("Also transcribe audio and read on-screen text from the attached video/audio clip.")
                }
            }

            val promptContent = content {
                images.take(4).forEach { bmp ->
                    image(bmp)
                }
                if (mediaBytes != null && !mediaMimeType.isNullOrBlank()) {
                    inlineData(mediaBytes, mediaMimeType)
                }
                text(promptText)
            }

            var stageAdvancedToInstructions = false
            val jsonString = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(promptContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                        if (!stageAdvancedToInstructions && buffer.length > 180) {
                            stageAdvancedToInstructions = true
                            onStageChange(ImportStage.CREATING_INSTRUCTIONS)
                        }
                    }
                }
                buffer.toString()
            }

            if (jsonString.isBlank()) {
                return Result.failure(IllegalStateException("AI extraction returned an empty response."))
            }

            onStageChange(ImportStage.PREPARING_RECIPE)
            val draft = parseDraft(
                jsonString = jsonString,
                sourceUrl = sourceUrl,
                sourcePlatform = sourcePlatform,
                fallbackImageUrl = fetchedImageUrl,
                fallbackCreator = fetchedCreator,
                fallbackTitle = fetchedTitle
            )
            Result.success(draft)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI extraction timed out", e)
            Result.failure(Exception("Recipe extraction timed out. Please retry or edit manually."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI extraction failed", e)
            Result.failure(e)
        }
    }

    private fun parseDraft(
        jsonString: String,
        sourceUrl: String,
        sourcePlatform: String,
        fallbackImageUrl: String,
        fallbackCreator: String,
        fallbackTitle: String
    ): ExtractedRecipeDraft {
        val json = JSONObject(jsonString)

        val title = json.optString("title", "").ifBlank { fallbackTitle.ifBlank { "Untitled Recipe" } }
        val description = json.optString("description", "")
        val creator = json.optString("creator", "").ifBlank { fallbackCreator }
        val prep = json.optInt("prepTimeMinutes", 0).coerceAtLeast(0)
        val cook = json.optInt("cookTimeMinutes", 0).coerceAtLeast(0)
        val totalRaw = json.optInt("totalTimeMinutes", 0).coerceAtLeast(0)
        val total = if (totalRaw > 0) totalRaw else (prep + cook)
        val servings = json.optInt("servings", 2).coerceIn(1, 100)
        val difficulty = json.optString("difficulty", "unspecified")
            .lowercase()
            .takeIf { it in listOf("easy", "medium", "hard", "unspecified") }
            ?: "unspecified"
        val temp = json.optString("cookingTemperature", "")
        val nutrition = json.optString("nutritionSummary", "")

        val ingredientsArr = json.optJSONArray("ingredients")
        val ingredients = mutableListOf<Ingredient>()
        if (ingredientsArr != null) {
            for (i in 0 until ingredientsArr.length()) {
                val obj = ingredientsArr.optJSONObject(i) ?: continue
                val name = obj.optString("name", "").trim()
                if (name.isBlank()) continue
                val specified = obj.optBoolean("quantitySpecified", false)
                val qty = if (specified && obj.has("quantity")) obj.optDouble("quantity", 0.0) else null
                val unit = if (specified) obj.optString("unit", "").trim() else ""
                val cat = obj.optString("category", "")
                    .takeIf { it in RecipeMath.GROCERY_CATEGORIES }
                    ?: RecipeMath.inferGroceryCategory(name)
                ingredients.add(
                    Ingredient(
                        name = name,
                        quantity = qty?.takeIf { it > 0.0 },
                        quantitySpecified = specified && (qty != null && qty > 0.0),
                        unit = unit,
                        category = cat
                    )
                )
            }
        }

        val stepsArr = json.optJSONArray("instructions")
        val instructions = mutableListOf<String>()
        if (stepsArr != null) {
            for (i in 0 until stepsArr.length()) {
                val step = stepsArr.optString(i, "").trim()
                if (step.isNotBlank()) instructions.add(step)
            }
        }

        val catsArr = json.optJSONArray("categories")
        val categories = mutableListOf<String>()
        if (catsArr != null) {
            for (i in 0 until catsArr.length()) {
                val c = catsArr.optString(i, "").trim()
                if (c.isNotBlank()) categories.add(c)
            }
        }

        val tagsArr = json.optJSONArray("tags")
        val tags = mutableListOf<String>()
        if (tagsArr != null) {
            for (i in 0 until tagsArr.length()) {
                val t = tagsArr.optString(i, "").trim().lowercase()
                if (t.isNotBlank() && t !in tags) tags.add(t)
            }
        }

        val missingArr = json.optJSONArray("missingFields")
        val missingFields = mutableListOf<String>()
        if (missingArr != null) {
            for (i in 0 until missingArr.length()) {
                val m = missingArr.optString(i, "").trim()
                if (m.isNotBlank()) missingFields.add(m)
            }
        }

        return ExtractedRecipeDraft(
            title = title,
            description = description,
            imageUrl = fallbackImageUrl,
            sourceUrl = sourceUrl,
            sourcePlatform = sourcePlatform,
            creator = creator,
            prepTimeMinutes = prep,
            cookTimeMinutes = cook,
            totalTimeMinutes = total,
            servings = servings,
            difficulty = difficulty,
            cookingTemperature = temp,
            nutritionSummary = nutrition,
            ingredients = ingredients,
            instructions = instructions,
            categories = categories.distinct().take(15),
            tags = tags.distinct().take(25),
            missingFields = missingFields
        )
    }
}
