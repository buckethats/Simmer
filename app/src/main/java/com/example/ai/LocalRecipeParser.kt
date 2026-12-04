package com.example.ai

import com.example.model.ExtractedRecipeDraft
import com.example.model.Ingredient
import com.example.util.RecipeMath
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types

/**
 * Deterministic on-device recipe parser for Schema.org Recipe JSON-LD and pasted recipe captions.
 * Uses Moshi so all logic runs in both Android runtime and pure JVM unit tests.
 */
object LocalRecipeParser {

    private val moshi = Moshi.Builder().build()
    private val mapType = Types.newParameterizedType(
        Map::class.java,
        String::class.java,
        Any::class.java
    )
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(mapType)

    private val unicodeFractions = mapOf(
        '¼' to 0.25,
        '½' to 0.5,
        '¾' to 0.75,
        '⅐' to 1.0 / 7.0,
        '⅑' to 1.0 / 9.0,
        '⅒' to 0.1,
        '⅓' to 1.0 / 3.0,
        '⅔' to 2.0 / 3.0,
        '⅕' to 0.2,
        '⅖' to 0.4,
        '⅗' to 0.6,
        '⅘' to 0.8,
        '⅙' to 1.0 / 6.0,
        '⅚' to 5.0 / 6.0,
        '⅛' to 0.125,
        '⅜' to 0.375,
        '⅝' to 0.625,
        '⅞' to 0.875
    )

    private val knownUnits = setOf(
        "g", "gr", "gram", "grams",
        "kg", "kgs", "kilogram", "kilograms",
        "mg", "milligram", "milligrams",
        "ml", "mls", "milliliter", "milliliters", "millilitre", "millilitres",
        "l", "liter", "liters", "litre", "litres",
        "cup", "cups", "c",
        "tbsp", "tbsps", "tbs", "tablespoon", "tablespoons",
        "tsp", "tsps", "teaspoon", "teaspoons",
        "oz", "ounce", "ounces", "fl oz",
        "lb", "lbs", "pound", "pounds",
        "clove", "cloves",
        "can", "cans",
        "jar", "jars",
        "slice", "slices",
        "piece", "pieces", "pc", "pcs",
        "bunch", "bunches",
        "sprig", "sprigs",
        "stalk", "stalks",
        "stick", "sticks",
        "head", "heads",
        "pinch", "dash", "handful", "drop", "drops",
        "bottle", "bottles", "packet", "packets", "pack", "packs",
        "bag", "bags", "box", "boxes",
        "large", "medium", "small"
    )

    private val nonNumericSpecifiers = listOf(
        "to taste", "a pinch", "pinch of", "a little", "a dash", "dash of",
        "a splash", "splash of", "as needed", "for garnish", "for serving",
        "handful of", "some "
    )

    private val temperatureRegex = Regex(
        """\b(\d{2,3}\s*°?\s*[FC]|gas\s*mark\s*\d+)\b""",
        RegexOption.IGNORE_CASE
    )
    private val isoDurationRegex = Regex(
        """^P(?:(\d+)D)?(?:T(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?)?$""",
        RegexOption.IGNORE_CASE
    )
    private val hashtagRegex = Regex("""#([A-Za-z0-9_]{2,25})""")

    fun parse(request: RecipeExtractionRequest): ExtractedRecipeDraft? {
        if (request.structuredJsonLd.isNotBlank()) {
            val fromJsonLd = parseJsonLd(request)
            if (fromJsonLd != null && (fromJsonLd.ingredients.isNotEmpty() || fromJsonLd.instructions.isNotEmpty())) {
                return fromJsonLd
            }
        }

        val combinedText = buildString {
            if (request.userCaptionOrText.isNotBlank()) {
                appendLine(request.userCaptionOrText)
            } else if (request.fetchedDescription.isNotBlank()) {
                appendLine(request.fetchedDescription)
            }
        }.trim()

        if (combinedText.isNotBlank()) {
            val fromText = parseCaptionText(
                text = combinedText,
                sourceUrl = request.sourceUrl,
                sourcePlatform = request.sourcePlatform,
                fallbackTitle = request.fetchedTitle,
                fallbackCreator = request.fetchedCreator,
                fallbackImageUrl = request.fetchedImageUrl
            )
            if (fromText != null && (fromText.ingredients.isNotEmpty() || fromText.instructions.isNotEmpty())) {
                return fromText
            }
        }

        return null
    }

    fun parseJsonLd(request: RecipeExtractionRequest): ExtractedRecipeDraft? {
        val map = try {
            mapAdapter.fromJson(request.structuredJsonLd)
        } catch (_: Exception) {
            null
        } ?: return null

        val title = (map["name"] as? String)?.trim().orEmpty()
            .ifBlank { request.fetchedTitle.trim() }
            .ifBlank { "Untitled Recipe" }
        val description = (map["description"] as? String)?.trim().orEmpty()
            .ifBlank { request.fetchedDescription.trim() }
        val creator = extractAuthor(map["author"]).ifBlank { request.fetchedCreator.trim() }
        val imageUrl = extractImageUrl(map["image"]).ifBlank { request.fetchedImageUrl.trim() }

        val prepMinutes = parseDurationMinutes(map["prepTime"])
        val cookMinutes = parseDurationMinutes(map["cookTime"])
        val totalRaw = parseDurationMinutes(map["totalTime"])
        val totalMinutes = if (totalRaw > 0) totalRaw else (prepMinutes + cookMinutes)
        val servings = parseServings(map["recipeYield"]).coerceIn(1, 100)

        val rawIngredients = extractStringList(map["recipeIngredient"])
        val ingredients = rawIngredients.mapNotNull(::parseIngredientLine)

        val instructions = extractInstructions(map["recipeInstructions"])
        val temperature = findTemperature(instructions.joinToString(" ") + " " + description)
        val nutrition = extractNutrition(map["nutrition"])

        val categories = extractStringList(map["recipeCategory"])
            .flatMap { it.split(",") }
            .mapNotNull { normalizeCategory(it.trim()) }
            .distinct()
            .take(5)

        val tags = extractStringList(map["keywords"])
            .flatMap { it.split(",") }
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(6)

        val missing = buildList {
            if (prepMinutes == 0 && cookMinutes == 0) add("prepTime")
            if (temperature == "unspecified") add("cookingTemperature")
            if (ingredients.isEmpty()) add("ingredients")
            if (instructions.isEmpty()) add("instructions")
        }

        return ExtractedRecipeDraft(
            title = title,
            description = description.take(280),
            imageUrl = imageUrl,
            sourceUrl = request.sourceUrl,
            sourcePlatform = request.sourcePlatform,
            creator = creator,
            prepTimeMinutes = prepMinutes,
            cookTimeMinutes = cookMinutes,
            totalTimeMinutes = totalMinutes,
            servings = servings,
            difficulty = inferDifficulty(ingredients.size, instructions.size, totalMinutes),
            cookingTemperature = temperature,
            nutritionSummary = nutrition,
            ingredients = ingredients,
            instructions = instructions,
            categories = categories,
            tags = tags,
            missingFields = missing
        )
    }

    fun parseCaptionText(
        text: String,
        sourceUrl: String = "",
        sourcePlatform: String = "manual",
        fallbackTitle: String = "",
        fallbackCreator: String = "",
        fallbackImageUrl: String = ""
    ): ExtractedRecipeDraft? {
        val rawLines = text
            .replace("\r\n", "\n")
            .split("\n")
            .map { it.trim() }
            .filter { it.isNotBlank() }

        if (rawLines.isEmpty()) return null

        var inIngredients = false
        var inInstructions = false
        val ingredients = mutableListOf<Ingredient>()
        val instructions = mutableListOf<String>()
        val descriptionLines = mutableListOf<String>()
        var detectedTitle = ""

        val tags = hashtagRegex.findAll(text)
            .map { it.groupValues[1].lowercase() }
            .filter { it !in setOf("fyp", "foryou", "viral", "reels", "tiktok", "foodtok") }
            .distinct()
            .take(6)
            .toList()

        for (line in rawLines) {
            val cleaned = line.replace(hashtagRegex, "").trim()
            if (cleaned.isBlank()) continue
            if (cleaned.startsWith("http://", true) || cleaned.startsWith("https://", true)) continue

            val lower = cleaned.lowercase().trimEnd(':', '-')
            when {
                lower in setOf("ingredients", "what you need", "you'll need", "you will need", "for the sauce", "shopping list") -> {
                    inIngredients = true
                    inInstructions = false
                    continue
                }
                lower in setOf("instructions", "directions", "method", "steps", "preparation", "how to make", "recipe") -> {
                    inInstructions = true
                    inIngredients = false
                    continue
                }
            }

            if (inIngredients) {
                if (looksLikeNumberedStep(cleaned) && !looksLikeIngredientLine(cleaned)) {
                    inIngredients = false
                    inInstructions = true
                    instructions.add(stripStepPrefix(cleaned))
                } else {
                    parseIngredientLine(cleaned)?.let { ingredients.add(it) }
                }
                continue
            }

            if (inInstructions) {
                val step = stripStepPrefix(cleaned)
                if (step.isNotBlank()) instructions.add(step)
                continue
            }

            // Auto-detect without explicit headers
            when {
                looksLikeNumberedStep(cleaned) -> {
                    inInstructions = true
                    instructions.add(stripStepPrefix(cleaned))
                }
                looksLikeIngredientLine(cleaned) -> {
                    parseIngredientLine(cleaned)?.let { ingredients.add(it) }
                }
                detectedTitle.isBlank() && cleaned.length in 3..80 && !cleaned.endsWith(".") -> {
                    detectedTitle = cleaned.trimEnd(':')
                }
                else -> {
                    descriptionLines.add(cleaned)
                }
            }
        }

        // If lines after instructions were split inside a single paragraph, leave as extracted
        if (ingredients.isEmpty() && instructions.isEmpty()) return null

        val title = fallbackTitle.trim()
            .takeIf { it.isNotBlank() && !it.equals("Instagram", true) && !it.equals("TikTok", true) }
            ?: detectedTitle.ifBlank { "Imported Recipe" }

        val prepMinutes = extractMinutesForLabel(text, "prep")
        val cookMinutes = extractMinutesForLabel(text, "cook|bake")
        val totalMinutes = extractMinutesForLabel(text, "total").let { if (it > 0) it else prepMinutes + cookMinutes }
        val servings = extractServingsFromText(text).coerceIn(1, 100)
        val temp = findTemperature(text)
        val categories = RecipeMath.RECIPE_CATEGORIES.filter { cat ->
            text.contains(cat, ignoreCase = true)
        }

        val missing = buildList {
            if (prepMinutes == 0 && cookMinutes == 0) add("prepTime")
            if (temp == "unspecified") add("cookingTemperature")
            if (ingredients.isEmpty()) add("ingredients")
            if (instructions.isEmpty()) add("instructions")
        }

        return ExtractedRecipeDraft(
            title = title,
            description = descriptionLines.joinToString(" ").take(240),
            imageUrl = fallbackImageUrl,
            sourceUrl = sourceUrl,
            sourcePlatform = sourcePlatform,
            creator = fallbackCreator,
            prepTimeMinutes = prepMinutes,
            cookTimeMinutes = cookMinutes,
            totalTimeMinutes = totalMinutes,
            servings = servings,
            difficulty = inferDifficulty(ingredients.size, instructions.size, totalMinutes),
            cookingTemperature = temp,
            ingredients = ingredients,
            instructions = instructions,
            categories = categories,
            tags = tags,
            missingFields = missing
        )
    }

    fun parseIngredientLine(rawLine: String): Ingredient? {
        var line = rawLine
            .replace(Regex("^[•\\-*▪◦]\\s*"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (line.isBlank() || line.length < 2) return null

        // Check non-numeric qualifiers ("a pinch of salt", "salt to taste")
        val lower = line.lowercase()
        if (nonNumericSpecifiers.any { it in lower } && !line.first().isDigit() && line.first() !in unicodeFractions) {
            return Ingredient(
                name = line,
                quantity = null,
                quantitySpecified = false,
                unit = "",
                category = RecipeMath.inferGroceryCategory(line)
            )
        }

        // Convert leading unicode fractions into standard ASCII form for uniform parsing
        unicodeFractions.forEach { (ch, value) ->
            if (line.contains(ch)) {
                val idx = line.indexOf(ch)
                val before = line.substring(0, idx).trim()
                val after = line.substring(idx + 1).trim()
                val whole = before.toDoubleOrNull()
                if (before.isEmpty() || whole != null) {
                    val total = (whole ?: 0.0) + value
                    val totalStr = if (total % 1.0 == 0.0) total.toInt().toString() else String.format("%.3f", total).trimEnd('0').trimEnd('.')
                    line = "$totalStr $after".trim()
                }
            }
        }

        // Match quantity at start: e.g. "1 1/2", "1/2", "2.5", "2-3", "2"
        val qtyRegex = Regex("""^(\d+\s+\d+/\d+|\d+/\d+|\d+(?:[.,]\d+)?(?:\s*[-–]\s*\d+(?:[.,]\d+)?)?)\s+(.*)$""")
        val qtyMatch = qtyRegex.find(line)
        if (qtyMatch == null) {
            return Ingredient(
                name = line,
                quantity = null,
                quantitySpecified = false,
                unit = "",
                category = RecipeMath.inferGroceryCategory(line)
            )
        }

        val rawQty = qtyMatch.groupValues[1]
        var remainder = qtyMatch.groupValues[2].trim()
        val parsedQty = parseNumericQuantity(rawQty)

        if (remainder.isBlank() || parsedQty == null || parsedQty <= 0.0) {
            return Ingredient(
                name = line,
                quantity = null,
                quantitySpecified = false,
                unit = "",
                category = RecipeMath.inferGroceryCategory(line)
            )
        }

        // Check for "fl oz" or single-word unit
        var detectedUnit = ""
        if (remainder.startsWith("fl oz", ignoreCase = true) || remainder.startsWith("fl. oz", ignoreCase = true)) {
            detectedUnit = "fl oz"
            remainder = remainder.replaceFirst(Regex("^fl\\.?\\s*oz\\.?", RegexOption.IGNORE_CASE), "").trim()
        } else {
            val parts = remainder.split(Regex("\\s+"), limit = 2)
            val candidate = parts[0].trimEnd('.', ',').lowercase()
            if (candidate in knownUnits && parts.size > 1) {
                detectedUnit = RecipeMath.normalizeUnit(candidate)
                remainder = parts[1].trim()
            }
        }

        // Strip leading "of " after unit (e.g., "1 cup of flour" -> "flour")
        if (detectedUnit.isNotEmpty() && remainder.startsWith("of ", ignoreCase = true)) {
            remainder = remainder.substring(3).trim()
        }

        val finalName = remainder.ifBlank { line }
        return Ingredient(
            name = finalName,
            quantity = parsedQty,
            quantitySpecified = true,
            unit = detectedUnit,
            category = RecipeMath.inferGroceryCategory(finalName)
        )
    }

    private fun parseNumericQuantity(raw: String): Double? {
        val normalized = raw.replace(',', '.').trim()
        return when {
            normalized.contains('-') || normalized.contains('–') -> {
                val first = normalized.split('-', '–').firstOrNull()?.trim() ?: return null
                parseNumericQuantity(first)
            }
            normalized.contains(' ') && normalized.contains('/') -> {
                val pieces = normalized.split(Regex("\\s+"), limit = 2)
                val whole = pieces[0].toDoubleOrNull() ?: return null
                val frac = parseFraction(pieces[1]) ?: return null
                whole + frac
            }
            normalized.contains('/') -> parseFraction(normalized)
            else -> normalized.toDoubleOrNull()
        }
    }

    private fun parseFraction(raw: String): Double? {
        val parts = raw.split('/')
        if (parts.size != 2) return null
        val num = parts[0].trim().toDoubleOrNull() ?: return null
        val den = parts[1].trim().toDoubleOrNull() ?: return null
        if (den == 0.0) return null
        return num / den
    }

    private fun looksLikeIngredientLine(line: String): Boolean {
        if (line.startsWith("•") || line.startsWith("- ") || line.startsWith("* ")) return true
        val startsWithQty = line.firstOrNull()?.let { it.isDigit() || it in unicodeFractions } == true
        if (startsWithQty && line.length < 90) return true
        val lower = line.lowercase()
        return nonNumericSpecifiers.any { it in lower } && line.length < 70
    }

    private fun looksLikeNumberedStep(line: String): Boolean {
        return Regex("""^(?:step\s*\d+[:.)]|\d+[.)])\s+""", RegexOption.IGNORE_CASE).containsMatchIn(line)
    }

    private fun stripStepPrefix(line: String): String {
        return line.replaceFirst(Regex("""^(?:step\s*\d+[:.)]?|\d+[.)]|[•\-*])\s*""", RegexOption.IGNORE_CASE), "").trim()
    }

    private fun parseDurationMinutes(raw: Any?): Int {
        return when (raw) {
            is Number -> raw.toInt().coerceAtLeast(0)
            is String -> {
                val trimmed = raw.trim()
                val m = isoDurationRegex.find(trimmed)
                if (m != null) {
                    val days = m.groupValues[1].toIntOrNull() ?: 0
                    val hours = m.groupValues[2].toIntOrNull() ?: 0
                    val mins = m.groupValues[3].toIntOrNull() ?: 0
                    days * 1440 + hours * 60 + mins
                } else {
                    trimmed.filter { it.isDigit() }.toIntOrNull() ?: 0
                }
            }
            else -> 0
        }
    }

    private fun parseServings(raw: Any?): Int {
        val str = when (raw) {
            is Number -> return raw.toInt().coerceAtLeast(1)
            is String -> raw
            is List<*> -> raw.firstOrNull()?.toString().orEmpty()
            else -> ""
        }
        return Regex("""(\d+)""").find(str)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 2
    }

    private fun extractAuthor(raw: Any?): String {
        return when (raw) {
            is String -> raw.trim()
            is Map<*, *> -> (raw["name"] as? String)?.trim().orEmpty()
            is List<*> -> raw.firstOrNull()?.let(::extractAuthor).orEmpty()
            else -> ""
        }
    }

    private fun extractImageUrl(raw: Any?): String {
        return when (raw) {
            is String -> raw.trim()
            is Map<*, *> -> (raw["url"] as? String)?.trim().orEmpty()
            is List<*> -> raw.firstOrNull()?.let(::extractImageUrl).orEmpty()
            else -> ""
        }
    }

    private fun extractStringList(raw: Any?): List<String> {
        return when (raw) {
            is String -> listOf(raw.trim()).filter { it.isNotBlank() }
            is List<*> -> raw.mapNotNull { it?.toString()?.trim() }.filter { it.isNotBlank() }
            else -> emptyList()
        }
    }

    private fun extractInstructions(raw: Any?): List<String> {
        return when (raw) {
            is String -> raw.split(Regex("\\r?\\n"))
                .map { stripStepPrefix(it) }
                .filter { it.isNotBlank() }
            is List<*> -> raw.flatMap { item ->
                when (item) {
                    is String -> listOf(stripStepPrefix(item)).filter { it.isNotBlank() }
                    is Map<*, *> -> {
                        val sub = item["itemListElement"]
                        if (sub != null) {
                            extractInstructions(sub)
                        } else {
                            val text = (item["text"] as? String)
                                ?: (item["name"] as? String)
                                ?: ""
                            listOf(stripStepPrefix(text)).filter { it.isNotBlank() }
                        }
                    }
                    else -> emptyList()
                }
            }
            else -> emptyList()
        }
    }

    private fun extractNutrition(raw: Any?): String {
        val map = raw as? Map<*, *> ?: return ""
        val parts = listOfNotNull(
            (map["calories"] as? String)?.takeIf { it.isNotBlank() },
            (map["proteinContent"] as? String)?.takeIf { it.isNotBlank() }?.let { "Protein $it" },
            (map["carbohydrateContent"] as? String)?.takeIf { it.isNotBlank() }?.let { "Carbs $it" },
            (map["fatContent"] as? String)?.takeIf { it.isNotBlank() }?.let { "Fat $it" }
        )
        return parts.joinToString(" • ")
    }

    private fun findTemperature(text: String): String {
        return temperatureRegex.find(text)?.value?.trim() ?: "unspecified"
    }

    private fun extractMinutesForLabel(text: String, labelPattern: String): Int {
        val match = Regex(
            """(?:$labelPattern)(?:\s+time)?[:\s]+(?:(\d+)\s*h(?:ours?|rs?)?\s*)?(?:(\d+)\s*m(?:in(?:utes?)?)?)?""",
            RegexOption.IGNORE_CASE
        ).find(text) ?: return 0
        val hrs = match.groupValues[1].toIntOrNull() ?: 0
        val mins = match.groupValues[2].toIntOrNull() ?: 0
        return hrs * 60 + mins
    }

    private fun extractServingsFromText(text: String): Int {
        val match = Regex("""(?:serves|servings|yield|makes)[:\s]+(\d+)|(\d+)\s+servings""", RegexOption.IGNORE_CASE)
            .find(text) ?: return 2
        return (match.groupValues[1].ifBlank { match.groupValues[2] }).toIntOrNull() ?: 2
    }

    private fun normalizeCategory(raw: String): String? {
        return RecipeMath.RECIPE_CATEGORIES.firstOrNull { it.equals(raw, ignoreCase = true) }
            ?: when (raw.lowercase()) {
                "main course", "entree", "main", "supper" -> "Dinner"
                "appetizer", "snack" -> "Snacks"
                "beverage", "drink", "smoothie", "cocktail" -> "Drinks"
                "vegan" -> "Vegetarian"
                else -> null
            }
    }

    private fun inferDifficulty(ingredientCount: Int, stepCount: Int, totalMinutes: Int): String {
        return when {
            ingredientCount == 0 && stepCount == 0 -> "unspecified"
            ingredientCount <= 7 && stepCount <= 5 && totalMinutes in 0..35 -> "easy"
            ingredientCount >= 14 || stepCount >= 10 || totalMinutes >= 90 -> "hard"
            else -> "medium"
        }
    }
}
