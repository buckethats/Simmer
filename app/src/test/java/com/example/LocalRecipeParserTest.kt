package com.example

import com.example.ai.LocalRecipeParser
import com.example.ai.RecipeExtractionRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalRecipeParserTest {

    @Test
    fun parseJsonLd_extractsSchemaOrgRecipeFields() {
        val jsonLd = """
            {
              "@context": "https://schema.org",
              "@type": "Recipe",
              "name": "Crispy Garlic Roasted Potatoes",
              "description": "Golden oven-roasted baby potatoes with rosemary and garlic.",
              "author": { "@type": "Person", "name": "Chef Elena" },
              "image": ["https://example.com/potatoes.jpg"],
              "prepTime": "PT15M",
              "cookTime": "PT40M",
              "recipeYield": "4 servings",
              "recipeCategory": "Dinner",
              "keywords": "potatoes, roasted, side dish",
              "recipeIngredient": [
                "1 1/2 lb baby potatoes",
                "2 tbsp olive oil",
                "3 cloves garlic, minced",
                "Salt to taste"
              ],
              "recipeInstructions": [
                { "@type": "HowToStep", "text": "Preheat oven to 425°F." },
                { "@type": "HowToStep", "text": "Toss potatoes with oil and garlic and roast for 40 minutes." }
              ]
            }
        """.trimIndent()

        val draft = LocalRecipeParser.parse(
            RecipeExtractionRequest(
                sourceUrl = "https://example.com/potatoes",
                sourcePlatform = "website",
                structuredJsonLd = jsonLd
            )
        )

        assertNotNull(draft)
        draft!!
        assertEquals("Crispy Garlic Roasted Potatoes", draft.title)
        assertEquals("Chef Elena", draft.creator)
        assertEquals("https://example.com/potatoes.jpg", draft.imageUrl)
        assertEquals(15, draft.prepTimeMinutes)
        assertEquals(40, draft.cookTimeMinutes)
        assertEquals(55, draft.totalTimeMinutes)
        assertEquals(4, draft.servings)
        assertEquals("425°F", draft.cookingTemperature)
        assertEquals(4, draft.ingredients.size)
        assertEquals(1.5, draft.ingredients[0].quantity!!, 0.001)
        assertEquals("lb", draft.ingredients[0].unit)
        assertFalse(draft.ingredients[3].quantitySpecified)
        assertNull(draft.ingredients[3].quantity)
        assertEquals(2, draft.instructions.size)
        assertTrue("Dinner" in draft.categories)
    }

    @Test
    fun parseCaptionText_extractsSocialCaptionIngredientsAndSteps() {
        val caption = """
            Creamy Lemon Rigatoni
            Prep: 10 min | Cook: 15 min | Serves 2

            Ingredients:
            • 200 g rigatoni pasta
            • ½ cup heavy cream
            • 1 tbsp butter
            • A pinch of black pepper

            Instructions:
            1. Boil pasta in salted water for 10 minutes.
            2. Simmer cream and butter over medium heat, then toss with pasta and lemon zest at 180°C finish.
            #pasta #dinner
        """.trimIndent()

        val draft = LocalRecipeParser.parse(
            RecipeExtractionRequest(
                sourceUrl = "https://www.instagram.com/reel/DeZ123/",
                sourcePlatform = "instagram",
                userCaptionOrText = caption
            )
        )

        assertNotNull(draft)
        draft!!
        assertEquals("Creamy Lemon Rigatoni", draft.title)
        assertEquals(10, draft.prepTimeMinutes)
        assertEquals(15, draft.cookTimeMinutes)
        assertEquals(2, draft.servings)
        assertEquals(4, draft.ingredients.size)
        assertEquals(200.0, draft.ingredients[0].quantity!!, 0.001)
        assertEquals("g", draft.ingredients[0].unit)
        assertEquals(0.5, draft.ingredients[1].quantity!!, 0.001)
        assertEquals("cup", draft.ingredients[1].unit)
        assertFalse(draft.ingredients[3].quantitySpecified)
        assertEquals(2, draft.instructions.size)
        assertTrue("pasta" in draft.tags)
    }

    @Test
    fun parseEmptySocialWall_returnsNullWithoutHallucinating() {
        val draft = LocalRecipeParser.parse(
            RecipeExtractionRequest(
                sourceUrl = "https://www.instagram.com/reel/DeZ123/",
                sourcePlatform = "instagram",
                fetchedTitle = "Instagram",
                fetchedDescription = "Create an account or log in to Instagram."
            )
        )
        assertNull(draft)
    }
}
