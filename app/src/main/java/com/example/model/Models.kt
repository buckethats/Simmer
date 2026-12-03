package com.example.model

data class UserProfile(
    val id: String = "local_user",
    val name: String = "Home Cook",
    val avatarUrl: String = "",
    val measurementSystem: String = "metric",
    val themeMode: String = "system",
    val language: String = "English",
    val notificationsEnabled: Boolean = true,
    val recentSearches: List<String> = emptyList(),
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
)

data class Ingredient(
    val name: String = "",
    val quantity: Double? = null,
    val quantitySpecified: Boolean = false,
    val unit: String = "",
    val category: String = "Other"
)

data class Recipe(
    val id: String = "",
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
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
)

data class RecipeUserState(
    val id: String = "",
    val recipeId: String = "",
    val favorite: Boolean = false,
    val checkedIngredients: List<Int> = emptyList(),
    val completedSteps: List<Int> = emptyList(),
    val lastViewedAtMillis: Long? = null,
    val updatedAtMillis: Long = 0L
)

data class Folder(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    val coverImageUrl: String = "",
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
)

data class GroceryList(
    val id: String = "",
    val name: String = "",
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
)

data class GroceryItem(
    val id: String = "",
    val listId: String = "",
    val name: String = "",
    val quantity: Double? = null,
    val quantitySpecified: Boolean = false,
    val unit: String = "",
    val category: String = "Other",
    val completed: Boolean = false,
    val sourceRecipeTitle: String = "",
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
)

data class ImportJob(
    val id: String = "",
    val sourceUrl: String = "",
    val sourcePlatform: String = "website",
    val rawCaption: String = "",
    val status: String = "pending",
    val extractedTitle: String = "",
    val errorMessage: String = "",
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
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
