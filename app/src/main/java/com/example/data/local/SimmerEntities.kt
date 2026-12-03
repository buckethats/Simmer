package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.Folder
import com.example.model.GroceryItem
import com.example.model.GroceryList
import com.example.model.ImportJob
import com.example.model.Ingredient
import com.example.model.Recipe
import com.example.model.RecipeUserState
import com.example.model.UserProfile
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "user_profile")
data class LocalUserProfileEntity(
    @PrimaryKey val id: String = "local_user",
    val name: String = "Home Cook",
    val avatarUrl: String = "",
    val measurementSystem: String = "metric",
    val themeMode: String = "system",
    val language: String = "English",
    val notificationsEnabled: Boolean = true,
    val recentSearchesJson: String = "[]",
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
) {
    fun toDomain(): UserProfile = UserProfile(
        id = id,
        name = name,
        avatarUrl = avatarUrl,
        measurementSystem = measurementSystem,
        themeMode = themeMode,
        language = language,
        notificationsEnabled = notificationsEnabled,
        recentSearches = LocalJsonCodec.decodeStringList(recentSearchesJson),
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )
}

@Entity(tableName = "recipes")
data class RecipeEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String,
    val imageUrl: String,
    val sourceUrl: String,
    val sourcePlatform: String,
    val creator: String,
    val prepTimeMinutes: Int,
    val cookTimeMinutes: Int,
    val totalTimeMinutes: Int,
    val servings: Int,
    val difficulty: String,
    val cookingTemperature: String,
    val nutritionSummary: String,
    val ingredientsJson: String,
    val instructionsJson: String,
    val categoriesJson: String,
    val tagsJson: String,
    val folderIdsJson: String,
    val favorite: Boolean = false,
    val checkedIngredientsJson: String = "[]",
    val completedStepsJson: String = "[]",
    val lastViewedAtMillis: Long? = null,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
) {
    fun toRecipe(): Recipe = Recipe(
        id = id,
        title = title,
        description = description,
        imageUrl = imageUrl,
        sourceUrl = sourceUrl,
        sourcePlatform = sourcePlatform,
        creator = creator,
        prepTimeMinutes = prepTimeMinutes,
        cookTimeMinutes = cookTimeMinutes,
        totalTimeMinutes = totalTimeMinutes,
        servings = servings,
        difficulty = difficulty,
        cookingTemperature = cookingTemperature,
        nutritionSummary = nutritionSummary,
        ingredients = LocalJsonCodec.decodeIngredients(ingredientsJson),
        instructions = LocalJsonCodec.decodeStringList(instructionsJson),
        categories = LocalJsonCodec.decodeStringList(categoriesJson),
        tags = LocalJsonCodec.decodeStringList(tagsJson),
        folderIds = LocalJsonCodec.decodeStringList(folderIdsJson),
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )

    fun toUserState(): RecipeUserState = RecipeUserState(
        id = id,
        recipeId = id,
        favorite = favorite,
        checkedIngredients = LocalJsonCodec.decodeIntList(checkedIngredientsJson),
        completedSteps = LocalJsonCodec.decodeIntList(completedStepsJson),
        lastViewedAtMillis = lastViewedAtMillis,
        updatedAtMillis = updatedAtMillis
    )
}

@Entity(tableName = "folders")
data class FolderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val coverImageUrl: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
) {
    fun toDomain(): Folder = Folder(
        id = id,
        name = name,
        description = description,
        coverImageUrl = coverImageUrl,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )
}

@Entity(tableName = "grocery_lists")
data class GroceryListEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
) {
    fun toDomain(): GroceryList = GroceryList(
        id = id,
        name = name,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )
}

@Entity(tableName = "grocery_items")
data class GroceryItemEntity(
    @PrimaryKey val id: String,
    val listId: String,
    val name: String,
    val quantity: Double?,
    val quantitySpecified: Boolean,
    val unit: String,
    val category: String,
    val completed: Boolean,
    val sourceRecipeTitle: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
) {
    fun toDomain(): GroceryItem = GroceryItem(
        id = id,
        listId = listId,
        name = name,
        quantity = quantity,
        quantitySpecified = quantitySpecified,
        unit = unit,
        category = category,
        completed = completed,
        sourceRecipeTitle = sourceRecipeTitle,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )
}

@Entity(tableName = "import_jobs")
data class ImportJobEntity(
    @PrimaryKey val id: String,
    val sourceUrl: String,
    val sourcePlatform: String,
    val rawCaption: String,
    val status: String,
    val extractedTitle: String,
    val errorMessage: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

object LocalJsonCodec {
    fun encodeStringList(list: List<String>): String {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        return arr.toString()
    }

    fun decodeStringList(json: String): List<String> {
        if (json.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    add(arr.optString(i, ""))
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun encodeIntList(list: List<Int>): String {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        return arr.toString()
    }

    fun decodeIntList(json: String): List<Int> {
        if (json.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    add(arr.optInt(i))
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun encodeIngredients(list: List<Ingredient>): String {
        val arr = JSONArray()
        list.forEach { ing ->
            val obj = JSONObject()
            obj.put("name", ing.name)
            obj.put("quantitySpecified", ing.quantitySpecified)
            if (ing.quantitySpecified && ing.quantity != null) {
                obj.put("quantity", ing.quantity)
            }
            obj.put("unit", ing.unit)
            obj.put("category", ing.category)
            arr.put(obj)
        }
        return arr.toString()
    }

    fun decodeIngredients(json: String): List<Ingredient> {
        if (json.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val specified = obj.optBoolean("quantitySpecified", false)
                    val qty = if (specified && obj.has("quantity")) obj.optDouble("quantity") else null
                    add(
                        Ingredient(
                            name = obj.optString("name", ""),
                            quantity = qty,
                            quantitySpecified = specified && qty != null,
                            unit = obj.optString("unit", ""),
                            category = obj.optString("category", "Other").ifBlank { "Other" }
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
