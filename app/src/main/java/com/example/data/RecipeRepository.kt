package com.example.data

import com.example.data.local.ImportJobDao
import com.example.data.local.ImportJobEntity
import com.example.data.local.LocalJsonCodec
import com.example.data.local.RecipeDao
import com.example.data.local.RecipeEntity
import com.example.model.ImportJob
import com.example.model.Recipe
import com.example.model.RecipeUserState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class RecipeRepository(
    private val recipeDao: RecipeDao,
    private val importJobDao: ImportJobDao
) {
    fun observeRecipes(): Flow<List<Recipe>> =
        recipeDao.observeAll().map { entities -> entities.map { it.toRecipe() } }

    fun observeRecipeStates(): Flow<Map<String, RecipeUserState>> =
        recipeDao.observeAll().map { entities ->
            entities.associate { it.id to it.toUserState() }
        }

    suspend fun saveNewRecipe(recipe: Recipe): Result<String> {
        return try {
            val now = System.currentTimeMillis()
            val id = recipe.id.ifBlank { "rec_" + UUID.randomUUID().toString().replace("-", "").take(12) }
            val entity = toEntity(recipe.copy(id = id), existing = null, now = now)
            recipeDao.upsert(entity)
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateRecipe(recipe: Recipe): Result<Unit> {
        return try {
            require(recipe.id.isNotBlank()) { "Recipe ID must not be blank" }
            val now = System.currentTimeMillis()
            val existing = recipeDao.getById(recipe.id)
            val entity = toEntity(recipe, existing = existing, now = now)
            recipeDao.upsert(entity)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteRecipe(recipeId: String): Result<Unit> {
        return try {
            require(recipeId.isNotBlank()) { "Recipe ID must not be blank" }
            recipeDao.deleteById(recipeId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun toggleFavorite(recipeId: String, newFavorite: Boolean): Result<Unit> {
        return try {
            val existing = recipeDao.getById(recipeId) ?: return Result.success(Unit)
            recipeDao.upsert(existing.copy(favorite = newFavorite, updatedAtMillis = System.currentTimeMillis()))
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun recordRecipeViewed(recipeId: String): Result<Unit> {
        return try {
            val existing = recipeDao.getById(recipeId) ?: return Result.success(Unit)
            val now = System.currentTimeMillis()
            recipeDao.upsert(existing.copy(lastViewedAtMillis = now, updatedAtMillis = now))
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateCookingProgress(
        recipeId: String,
        checkedIngredients: List<Int>,
        completedSteps: List<Int>
    ): Result<Unit> {
        return try {
            val existing = recipeDao.getById(recipeId) ?: return Result.success(Unit)
            val now = System.currentTimeMillis()
            recipeDao.upsert(
                existing.copy(
                    checkedIngredientsJson = LocalJsonCodec.encodeIntList(checkedIngredients.distinct()),
                    completedStepsJson = LocalJsonCodec.encodeIntList(completedSteps.distinct()),
                    updatedAtMillis = now
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveImportJob(job: ImportJob): Result<String> {
        return try {
            val now = System.currentTimeMillis()
            val id = job.id.ifBlank { "job_" + UUID.randomUUID().toString().replace("-", "").take(10) }
            importJobDao.upsert(
                ImportJobEntity(
                    id = id,
                    sourceUrl = job.sourceUrl.take(1000),
                    sourcePlatform = job.sourcePlatform.ifBlank { "website" }.take(40),
                    rawCaption = job.rawCaption.take(5000),
                    status = job.status,
                    extractedTitle = job.extractedTitle.take(160),
                    errorMessage = job.errorMessage.take(500),
                    createdAtMillis = if (job.createdAtMillis > 0L) job.createdAtMillis else now,
                    updatedAtMillis = now
                )
            )
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun toEntity(recipe: Recipe, existing: RecipeEntity?, now: Long): RecipeEntity {
        val cleanIngredients = recipe.ingredients.take(100)
        val cleanInstructions = recipe.instructions.map { it.trim().take(1000) }.filter { it.isNotBlank() }.take(100)
        val cleanCategories = recipe.categories.map { it.trim().take(40) }.filter { it.isNotBlank() }.distinct().take(15)
        val cleanTags = recipe.tags.map { it.trim().lowercase().take(40) }.filter { it.isNotBlank() }.distinct().take(25)
        val cleanFolders = recipe.folderIds.distinct().take(30)

        return RecipeEntity(
            id = recipe.id,
            title = recipe.title.trim().take(160).ifBlank { "Untitled Recipe" },
            description = recipe.description.trim().take(1000),
            imageUrl = recipe.imageUrl.trim().take(1000),
            sourceUrl = recipe.sourceUrl.trim().take(1000),
            sourcePlatform = recipe.sourcePlatform.ifBlank { "manual" },
            creator = recipe.creator.trim().take(120),
            prepTimeMinutes = recipe.prepTimeMinutes.coerceIn(0, 10000),
            cookTimeMinutes = recipe.cookTimeMinutes.coerceIn(0, 10000),
            totalTimeMinutes = recipe.totalTimeMinutes.coerceIn(0, 20000),
            servings = recipe.servings.coerceIn(1, 100),
            difficulty = recipe.difficulty.ifBlank { "unspecified" },
            cookingTemperature = recipe.cookingTemperature.trim().take(100),
            nutritionSummary = recipe.nutritionSummary.trim().take(500),
            ingredientsJson = LocalJsonCodec.encodeIngredients(cleanIngredients),
            instructionsJson = LocalJsonCodec.encodeStringList(cleanInstructions),
            categoriesJson = LocalJsonCodec.encodeStringList(cleanCategories),
            tagsJson = LocalJsonCodec.encodeStringList(cleanTags),
            folderIdsJson = LocalJsonCodec.encodeStringList(cleanFolders),
            favorite = existing?.favorite ?: false,
            checkedIngredientsJson = existing?.checkedIngredientsJson ?: "[]",
            completedStepsJson = existing?.completedStepsJson ?: "[]",
            lastViewedAtMillis = existing?.lastViewedAtMillis,
            createdAtMillis = existing?.createdAtMillis ?: now,
            updatedAtMillis = now
        )
    }
}
