package com.example.ai

import android.graphics.Bitmap
import com.example.model.ExtractedRecipeDraft
import com.example.model.ImportStage
import com.example.model.Ingredient

enum class ExtractionSourceMode {
    CLOUD_AI,
    ON_DEVICE_PARSER,
    PLACEHOLDER_SAMPLE
}

data class RecipeExtractionRequest(
    val sourceUrl: String,
    val sourcePlatform: String,
    val fetchedTitle: String = "",
    val fetchedDescription: String = "",
    val fetchedCreator: String = "",
    val fetchedImageUrl: String = "",
    val structuredJsonLd: String = "",
    val pageTextSnippet: String = "",
    val userCaptionOrText: String = "",
    val images: List<Bitmap> = emptyList(),
    val mediaBytes: ByteArray? = null,
    val mediaMimeType: String? = null
)

data class RecipeExtractionResult(
    val draft: ExtractedRecipeDraft,
    val mode: ExtractionSourceMode,
    val noticeMessage: String? = null
)

interface RecipeExtractor {
    suspend fun extractRecipe(
        request: RecipeExtractionRequest,
        onStageChange: (ImportStage) -> Unit
    ): Result<RecipeExtractionResult>
}

object SamplePlaceholderRecipes {
    const val PLACEHOLDER_NOTICE =
        "Sample Placeholder Draft — AI recipe extraction requires Firebase AI Logic. Replace or customize these sample details before saving."

    fun buildDraft(
        sourceUrl: String = "",
        sourcePlatform: String = "manual"
    ): ExtractedRecipeDraft {
        return ExtractedRecipeDraft(
            title = "Sample Creamy Garlic Pasta (Placeholder)",
            description = "Sample placeholder recipe generated because cloud AI extraction requires Firebase setup.",
            imageUrl = "",
            sourceUrl = sourceUrl,
            sourcePlatform = sourcePlatform.ifBlank { "manual" },
            creator = "Sample Placeholder",
            prepTimeMinutes = 10,
            cookTimeMinutes = 15,
            totalTimeMinutes = 25,
            servings = 2,
            difficulty = "easy",
            cookingTemperature = "Medium heat",
            ingredients = listOf(
                Ingredient(name = "rigatoni or spaghetti", quantity = 220.0, quantitySpecified = true, unit = "g", category = "Pantry"),
                Ingredient(name = "olive oil", quantity = 2.0, quantitySpecified = true, unit = "tbsp", category = "Pantry"),
                Ingredient(name = "garlic cloves, minced", quantity = 3.0, quantitySpecified = true, unit = "clove", category = "Fruits & Vegetables"),
                Ingredient(name = "heavy cream", quantity = 120.0, quantitySpecified = true, unit = "ml", category = "Dairy"),
                Ingredient(name = "grated parmesan cheese", quantity = 50.0, quantitySpecified = true, unit = "g", category = "Dairy"),
                Ingredient(name = "salt & black pepper to taste", quantity = null, quantitySpecified = false, unit = "", category = "Pantry")
            ),
            instructions = listOf(
                "Cook pasta in salted boiling water until al dente, reserving 1/2 cup of pasta water.",
                "Saute minced garlic in olive oil over medium heat for 1 minute until fragrant.",
                "Stir in heavy cream and parmesan, then toss with cooked pasta and reserved water until glossy."
            ),
            categories = listOf("Dinner"),
            tags = listOf("sample", "pasta", "quick")
        )
    }
}
