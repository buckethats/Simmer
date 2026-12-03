package com.example.util

import com.example.model.Ingredient
import kotlin.math.abs
import kotlin.math.roundToInt

object RecipeMath {

    val GROCERY_CATEGORIES = listOf(
        "Fruits & Vegetables",
        "Meat & Fish",
        "Dairy",
        "Bakery",
        "Pantry",
        "Frozen",
        "Drinks",
        "Other"
    )

    val RECIPE_CATEGORIES = listOf(
        "Breakfast",
        "Lunch",
        "Dinner",
        "Dessert",
        "Snacks",
        "Drinks",
        "Vegetarian"
    )

    fun detectPlatform(url: String): String {
        val lower = url.trim().lowercase()
        return when {
            lower.isBlank() -> "manual"
            "tiktok.com" in lower -> "tiktok"
            "instagram.com" in lower || "instagr.am" in lower -> "instagram"
            "youtube.com" in lower || "youtu.be" in lower -> "youtube"
            "pinterest." in lower || "pin.it" in lower -> "pinterest"
            "facebook.com" in lower || "fb.watch" in lower || "fb.com" in lower -> "facebook"
            else -> "website"
        }
    }

    fun platformDisplayName(platform: String): String = when (platform.lowercase()) {
        "tiktok" -> "TikTok"
        "instagram" -> "Instagram"
        "youtube" -> "YouTube"
        "pinterest" -> "Pinterest"
        "facebook" -> "Facebook"
        "screenshot" -> "Photo / OCR"
        "manual" -> "Manual"
        else -> "Website"
    }

    fun extractFirstUrl(text: String): String? {
        val regex = Regex("https?://[^\\s<>\"']+", RegexOption.IGNORE_CASE)
        return regex.find(text)?.value
    }

    fun formatQuantity(value: Double): String {
        if (value <= 0.0) return ""
        val whole = value.toInt()
        val frac = value - whole
        val fractionStr = when {
            abs(frac) < 0.04 -> ""
            abs(frac - 0.125) < 0.03 -> "⅛"
            abs(frac - 0.25) < 0.04 -> "¼"
            abs(frac - 0.333) < 0.05 -> "⅓"
            abs(frac - 0.375) < 0.03 -> "⅜"
            abs(frac - 0.5) < 0.04 -> "½"
            abs(frac - 0.625) < 0.03 -> "⅝"
            abs(frac - 0.667) < 0.05 -> "⅔"
            abs(frac - 0.75) < 0.04 -> "¾"
            abs(frac - 0.875) < 0.03 -> "⅞"
            else -> null
        }
        if (fractionStr != null) {
            return when {
                whole == 0 && fractionStr.isNotEmpty() -> fractionStr
                fractionStr.isEmpty() -> whole.toString()
                else -> "$whole$fractionStr"
            }
        }
        val rounded = (value * 10.0).roundToInt() / 10.0
        return if (rounded % 1.0 == 0.0) {
            rounded.toInt().toString()
        } else {
            rounded.toString()
        }
    }

    fun scaleAndConvertIngredient(
        ingredient: Ingredient,
        scaleFactor: Double,
        measurementSystem: String
    ): Pair<String, String> {
        if (!ingredient.quantitySpecified || ingredient.quantity == null || ingredient.quantity <= 0.0) {
            return "" to ingredient.name
        }
        var qty = ingredient.quantity * scaleFactor
        var unit = ingredient.unit.trim()
        val unitLower = unit.lowercase()

        if (measurementSystem == "imperial") {
            when (unitLower) {
                "g", "gram", "grams" -> {
                    qty *= 0.035274
                    unit = "oz"
                    if (qty >= 16.0) {
                        qty /= 16.0
                        unit = "lb"
                    }
                }
                "kg", "kilogram", "kilograms" -> {
                    qty *= 2.20462
                    unit = "lb"
                }
                "ml", "milliliter", "milliliters" -> {
                    if (qty >= 60.0) {
                        qty /= 236.588
                        unit = "cup"
                    } else {
                        qty *= 0.033814
                        unit = "fl oz"
                    }
                }
                "l", "liter", "liters" -> {
                    qty *= 4.22675
                    unit = "cups"
                }
            }
        } else if (measurementSystem == "metric") {
            when (unitLower) {
                "oz", "ounce", "ounces" -> {
                    qty *= 28.3495
                    unit = "g"
                }
                "lb", "lbs", "pound", "pounds" -> {
                    qty *= 453.592
                    if (qty >= 1000.0) {
                        qty /= 1000.0
                        unit = "kg"
                    } else {
                        unit = "g"
                    }
                }
                "cup", "cups" -> {
                    qty *= 240.0
                    unit = "ml"
                }
                "fl oz" -> {
                    qty *= 29.5735
                    unit = "ml"
                }
            }
        }

        val qtyStr = formatQuantity(qty)
        val prefix = listOf(qtyStr, unit).filter { it.isNotBlank() }.joinToString(" ")
        return prefix to ingredient.name
    }

    fun normalizeUnit(unit: String): String {
        return when (unit.trim().lowercase()) {
            "grams", "gram", "gr" -> "g"
            "kilograms", "kilogram", "kgs" -> "kg"
            "milliliters", "milliliter", "mls" -> "ml"
            "liters", "liter", "litres", "litre" -> "l"
            "tablespoons", "tablespoon", "tbsps", "tbsp." -> "tbsp"
            "teaspoons", "teaspoon", "tsps", "tsp." -> "tsp"
            "cups" -> "cup"
            "ounces", "ounce" -> "oz"
            "pounds", "pound", "lbs" -> "lb"
            "cloves" -> "clove"
            "pieces", "piece", "pcs" -> "pc"
            "cans" -> "can"
            else -> unit.trim().lowercase()
        }
    }

    fun normalizeIngredientName(name: String): String {
        return name.trim().lowercase()
            .replace(Regex("[^a-z0-9\\s]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun inferGroceryCategory(name: String): String {
        val lower = name.lowercase()
        return when {
            listOf("canned", "tomato paste", "tomato sauce", "pasta sauce", "ketchup", "sun-dried").any { it in lower } -> "Pantry"

            listOf(
                "tomato", "onion", "garlic", "basil", "spinach", "lettuce", "avocado",
                "lemon", "lime", "apple", "banana", "berry", "carrot", "potato",
                "pepper", "broccoli", "cucumber", "mushroom", "herb", "parsley",
                "cilantro", "ginger", "scallion", "celery", "zucchini", "kale"
            ).any { it in lower } -> "Fruits & Vegetables"

            listOf(
                "chicken", "beef", "pork", "salmon", "shrimp", "fish", "turkey",
                "bacon", "sausage", "steak", "tuna", "lamb", "tofu"
            ).any { it in lower } -> "Meat & Fish"

            listOf(
                "milk", "cheese", "butter", "cream", "yogurt", "parmesan",
                "mozzarella", "cheddar", "egg", "ricotta", "sour cream"
            ).any { it in lower } -> "Dairy"

            listOf(
                "bread", "sourdough", "baguette", "roll", "bun", "tortilla",
                "croissant", "pita", "brioche"
            ).any { it in lower } -> "Bakery"

            listOf(
                "frozen", "ice cream", "edamame", "peas"
            ).any { it in lower } -> "Frozen"

            listOf(
                "water", "juice", "coffee", "tea", "wine", "broth", "stock",
                "soda", "oat milk", "almond milk"
            ).any { it in lower } -> "Drinks"

            listOf(
                "flour", "sugar", "salt", "pepper", "oil", "vinegar", "pasta",
                "rice", "rigatoni", "spaghetti", "sauce", "honey", "soy",
                "spice", "cumin", "paprika", "oregano", "baking", "yeast",
                "oat", "bean", "lentil", "chickpea", "nut", "canned"
            ).any { it in lower } -> "Pantry"

            else -> "Other"
        }
    }

    fun formatDuration(minutes: Int): String {
        if (minutes <= 0) return "Unspecified"
        val hrs = minutes / 60
        val mins = minutes % 60
        return when {
            hrs > 0 && mins > 0 -> "${hrs}h ${mins}m"
            hrs > 0 -> "${hrs}h"
            else -> "${mins} min"
        }
    }
}
