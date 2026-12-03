package com.example

import com.example.model.Ingredient
import com.example.util.RecipeMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecipeMathTest {

    @Test
    fun detectPlatform_recognizesSocialAndWebSources() {
        assertEquals("tiktok", RecipeMath.detectPlatform("https://www.tiktok.com/@chef/video/123"))
        assertEquals("instagram", RecipeMath.detectPlatform("https://www.instagram.com/reel/abc/"))
        assertEquals("youtube", RecipeMath.detectPlatform("https://youtu.be/xyz"))
        assertEquals("pinterest", RecipeMath.detectPlatform("https://pin.it/12345"))
        assertEquals("facebook", RecipeMath.detectPlatform("https://fb.watch/9876/"))
        assertEquals("website", RecipeMath.detectPlatform("https://seriouseats.com/pasta"))
        assertEquals("manual", RecipeMath.detectPlatform(""))
    }

    @Test
    fun extractFirstUrl_parsesUrlFromShareCaption() {
        val shared = "Try this creamy garlic pasta! https://www.tiktok.com/@cook/video/999 #dinner"
        assertEquals("https://www.tiktok.com/@cook/video/999", RecipeMath.extractFirstUrl(shared))
        assertNull(RecipeMath.extractFirstUrl("Just plain ingredients with no link"))
    }

    @Test
    fun scaleAndConvertIngredient_preservesUnspecifiedAndConvertsUnits() {
        val unspecified = Ingredient(name = "salt", quantity = null, quantitySpecified = false, unit = "")
        val (prefixUnspec, nameUnspec) = RecipeMath.scaleAndConvertIngredient(unspecified, 2.0, "metric")
        assertEquals("", prefixUnspec)
        assertEquals("salt", nameUnspec)

        val flourCups = Ingredient(name = "flour", quantity = 1.0, quantitySpecified = true, unit = "cup")
        val (metricPrefix, _) = RecipeMath.scaleAndConvertIngredient(flourCups, 1.5, "metric")
        assertEquals("360 ml", metricPrefix)

        val butterGrams = Ingredient(name = "butter", quantity = 200.0, quantitySpecified = true, unit = "g")
        val (impPrefix, _) = RecipeMath.scaleAndConvertIngredient(butterGrams, 1.0, "imperial")
        assertEquals("7.1 oz", impPrefix)
    }

    @Test
    fun formatQuantity_formatsUnicodeFractions() {
        assertEquals("½", RecipeMath.formatQuantity(0.5))
        assertEquals("1½", RecipeMath.formatQuantity(1.5))
        assertEquals("¼", RecipeMath.formatQuantity(0.25))
        assertEquals("3", RecipeMath.formatQuantity(3.0))
    }

    @Test
    fun inferGroceryCategory_categorizesCommonIngredients() {
        assertEquals("Fruits & Vegetables", RecipeMath.inferGroceryCategory("Fresh basil leaves"))
        assertEquals("Meat & Fish", RecipeMath.inferGroceryCategory("Chicken thighs"))
        assertEquals("Dairy", RecipeMath.inferGroceryCategory("Unsalted butter"))
        assertEquals("Pantry", RecipeMath.inferGroceryCategory("San Marzano canned tomatoes"))
    }
}
