package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val email: String = "",
    val avatarUrl: String = "",
    val measurementSystem: String = "metric",
    val themeMode: String = "system",
    val language: String = "English",
    val notificationsEnabled: Boolean = true,
    val recentSearches: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Ingredient(
    val name: String = "",
    val quantity: Double? = null,
    val quantitySpecified: Boolean = false,
    val unit: String = "",
    val category: String = "Other"
) {
    fun toFirestoreMap(): Map<String, Any> {
        val map = mutableMapOf<String, Any>(
            "name" to name.take(120),
            "quantitySpecified" to quantitySpecified,
            "unit" to unit.take(40),
            "category" to category.take(40)
        )
        if (quantitySpecified && quantity != null) {
            map["quantity"] = quantity
        }
        return map
    }

    companion object {
        fun fromMap(map: Map<*, *>): Ingredient {
            val qty = (map["quantity"] as? Number)?.toDouble()
            val specified = (map["quantitySpecified"] as? Boolean) ?: (qty != null)
            return Ingredient(
                name = (map["name"] as? String).orEmpty(),
                quantity = qty,
                quantitySpecified = specified,
                unit = (map["unit"] as? String).orEmpty(),
                category = (map["category"] as? String).orEmpty().ifBlank { "Other" }
            )
        }
    }
}

@Keep
@IgnoreExtraProperties
data class Recipe(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val title: String = "",
    val description: String = "",
    val imageUrl: String = "",
    val sourceUrl: String = "",
    val sourcePlatform: String = "manual",
    val creator: String = "",
    val prepTimeMinutes: Int = 0,
    val cookTimeMinutes: Int = 0,
    val totalTimeMinutes: Int = 0,
    val servings: Int = 2,
    val difficulty: String = "unspecified",
    val cookingTemperature: String = "",
    val nutritionSummary: String = "",
    val ingredients: List<Ingredient> = emptyList(),
    val instructions: List<String> = emptyList(),
    val categories: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val folderIds: List<String> = emptyList(),
    val viewerUids: List<String> = emptyList(),
    val editorUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RecipeUserState(
    @DocumentId val id: String = "",
    val userId: String = "",
    val recipeId: String = "",
    val favorite: Boolean = false,
    val checkedIngredients: List<Int> = emptyList(),
    val completedSteps: List<Int> = emptyList(),
    val lastViewedAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SharedRecipeSnapshot(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val recipeId: String = "",
    val title: String = "",
    val description: String = "",
    val imageUrl: String = "",
    val sourceUrl: String = "",
    val sourcePlatform: String = "manual",
    val creator: String = "",
    val prepTimeMinutes: Int = 0,
    val cookTimeMinutes: Int = 0,
    val totalTimeMinutes: Int = 0,
    val servings: Int = 2,
    val difficulty: String = "unspecified",
    val cookingTemperature: String = "",
    val nutritionSummary: String = "",
    val ingredients: List<Ingredient> = emptyList(),
    val instructions: List<String> = emptyList(),
    val categories: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Folder(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val name: String = "",
    val description: String = "",
    val coverImageUrl: String = "",
    val shared: Boolean = false,
    val memberUids: List<String> = emptyList(),
    val editorUids: List<String> = emptyList(),
    val lastInviteCode: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FolderMember(
    @DocumentId val id: String = "",
    val folderId: String = "",
    val userId: String = "",
    val displayName: String = "",
    val avatarUrl: String = "",
    val role: String = "viewer",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val joinedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FolderInvite(
    @DocumentId val id: String = "",
    val folderId: String = "",
    val folderName: String = "",
    val ownerId: String = "",
    val ownerName: String = "",
    val defaultRole: String = "viewer",
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GroceryList(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val name: String = "",
    val memberUids: List<String> = emptyList(),
    val lastInviteCode: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GroceryItem(
    @DocumentId val id: String = "",
    val listId: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String = "",
    val quantity: Double? = null,
    val quantitySpecified: Boolean = false,
    val unit: String = "",
    val category: String = "Other",
    val completed: Boolean = false,
    val sourceRecipeTitle: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GroceryInvite(
    @DocumentId val id: String = "",
    val listId: String = "",
    val listName: String = "",
    val ownerId: String = "",
    val ownerName: String = "",
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ImportJob(
    @DocumentId val id: String = "",
    val userId: String = "",
    val sourceUrl: String = "",
    val sourcePlatform: String = "website",
    val rawCaption: String = "",
    val status: String = "pending",
    val extractedTitle: String = "",
    val errorMessage: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

enum class ImportStage(val label: String, val progress: Float) {
    READING_SOURCE("Reading source", 0.2f),
    EXTRACTING_INFO("Extracting available information", 0.42f),
    IDENTIFYING_INGREDIENTS("Identifying ingredients", 0.65f),
    CREATING_INSTRUCTIONS("Creating cooking instructions", 0.85f),
    PREPARING_RECIPE("Preparing recipe", 0.96f)
}

data class ExtractedRecipeDraft(
    val title: String = "",
    val description: String = "",
    val imageUrl: String = "",
    val sourceUrl: String = "",
    val sourcePlatform: String = "website",
    val creator: String = "",
    val prepTimeMinutes: Int = 0,
    val cookTimeMinutes: Int = 0,
    val totalTimeMinutes: Int = 0,
    val servings: Int = 2,
    val difficulty: String = "unspecified",
    val cookingTemperature: String = "",
    val nutritionSummary: String = "",
    val ingredients: List<Ingredient> = emptyList(),
    val instructions: List<String> = emptyList(),
    val categories: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val missingFields: List<String> = emptyList()
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
