package com.example.data

import com.example.data.local.FolderDao
import com.example.data.local.GroceryDao
import com.example.data.local.GroceryItemEntity
import com.example.data.local.GroceryListEntity
import com.example.data.local.ImportJobDao
import com.example.data.local.LocalJsonCodec
import com.example.data.local.LocalUserProfileEntity
import com.example.data.local.RecipeDao
import com.example.data.local.UserProfileDao
import com.example.model.GroceryItem
import com.example.model.GroceryList
import com.example.model.Ingredient
import com.example.model.UserProfile
import com.example.util.RecipeMath
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class GroceryAndUserRepository(
    private val userProfileDao: UserProfileDao,
    private val groceryDao: GroceryDao,
    private val recipeDao: RecipeDao,
    private val folderDao: FolderDao,
    private val importJobDao: ImportJobDao
) {
    fun observeUserProfile(): Flow<UserProfile?> =
        userProfileDao.observeProfile().map { it?.toDomain() }

    suspend fun ensureUserProfile(): Result<Unit> {
        return try {
            if (userProfileDao.getProfile() == null) {
                val now = System.currentTimeMillis()
                userProfileDao.upsert(
                    LocalUserProfileEntity(
                        id = "local_user",
                        name = "Home Cook",
                        avatarUrl = "",
                        measurementSystem = "metric",
                        themeMode = "system",
                        language = "English",
                        notificationsEnabled = true,
                        recentSearchesJson = "[]",
                        createdAtMillis = now,
                        updatedAtMillis = now
                    )
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateUserProfile(
        name: String,
        avatarUrl: String,
        measurementSystem: String,
        themeMode: String,
        language: String,
        notificationsEnabled: Boolean
    ): Result<Unit> {
        return try {
            val now = System.currentTimeMillis()
            val existing = userProfileDao.getProfile()
            val cleanName = name.trim().take(80).ifBlank { "Home Cook" }
            val cleanMeasure = if (measurementSystem == "imperial") "imperial" else "metric"
            val cleanTheme = themeMode.takeIf { it in listOf("system", "light", "dark") } ?: "system"
            userProfileDao.upsert(
                LocalUserProfileEntity(
                    id = "local_user",
                    name = cleanName,
                    avatarUrl = avatarUrl.trim().take(500),
                    measurementSystem = cleanMeasure,
                    themeMode = cleanTheme,
                    language = language.trim().take(40).ifBlank { "English" },
                    notificationsEnabled = notificationsEnabled,
                    recentSearchesJson = existing?.recentSearchesJson ?: "[]",
                    createdAtMillis = existing?.createdAtMillis ?: now,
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

    suspend fun saveRecentSearch(current: List<String>, query: String): Result<Unit> {
        val clean = query.trim().take(60)
        if (clean.isBlank()) return Result.success(Unit)
        return try {
            val existing = userProfileDao.getProfile() ?: run {
                ensureUserProfile()
                userProfileDao.getProfile()
            } ?: return Result.success(Unit)
            val updated = (listOf(clean) + current.filter { !it.equals(clean, ignoreCase = true) }).take(10)
            userProfileDao.upsert(
                existing.copy(
                    recentSearchesJson = LocalJsonCodec.encodeStringList(updated),
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun clearRecentSearches(): Result<Unit> {
        return try {
            val existing = userProfileDao.getProfile() ?: return Result.success(Unit)
            userProfileDao.upsert(
                existing.copy(
                    recentSearchesJson = "[]",
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun clearAllLocalData(): Result<Unit> {
        return try {
            groceryDao.deleteAllItems()
            groceryDao.deleteAllLists()
            recipeDao.deleteAll()
            folderDao.deleteAll()
            importJobDao.deleteAll()
            userProfileDao.deleteAll()
            ensureUserProfile()
            createGroceryList("Weekly Groceries")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- GROCERY LISTS & ITEMS ---

    fun observeGroceryLists(): Flow<List<GroceryList>> =
        groceryDao.observeLists().map { entities -> entities.map { it.toDomain() } }

    fun observeGroceryItems(listId: String): Flow<List<GroceryItem>> =
        groceryDao.observeItems(listId).map { entities -> entities.map { it.toDomain() } }

    suspend fun createGroceryList(name: String): Result<String> {
        return try {
            val cleanName = name.trim().take(80).ifBlank { "Groceries" }
            val now = System.currentTimeMillis()
            val id = "lst_" + UUID.randomUUID().toString().replace("-", "").take(12)
            groceryDao.upsertList(
                GroceryListEntity(
                    id = id,
                    name = cleanName,
                    createdAtMillis = now,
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

    suspend fun renameGroceryList(listId: String, name: String): Result<Unit> {
        return try {
            val cleanName = name.trim().take(80)
            require(cleanName.isNotBlank()) { "List name cannot be empty" }
            val existing = groceryDao.getListById(listId)
                ?: return Result.failure(IllegalArgumentException("List not found"))
            groceryDao.upsertList(
                existing.copy(
                    name = cleanName,
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun addCustomGroceryItem(
        list: GroceryList,
        name: String,
        quantity: Double?,
        unit: String,
        category: String,
        sourceRecipeTitle: String = ""
    ): Result<Unit> {
        return try {
            val cleanName = name.trim().take(120)
            require(cleanName.isNotBlank()) { "Item name cannot be blank" }
            val cleanCat = category.takeIf { it in RecipeMath.GROCERY_CATEGORIES }
                ?: RecipeMath.inferGroceryCategory(cleanName)
            val qtySpecified = quantity != null && quantity > 0.0
            val now = System.currentTimeMillis()
            groceryDao.upsertItem(
                GroceryItemEntity(
                    id = "itm_" + UUID.randomUUID().toString().replace("-", "").take(12),
                    listId = list.id,
                    name = cleanName,
                    quantity = if (qtySpecified) quantity else null,
                    quantitySpecified = qtySpecified,
                    unit = unit.trim().take(40),
                    category = cleanCat,
                    completed = false,
                    sourceRecipeTitle = sourceRecipeTitle.take(160),
                    createdAtMillis = now,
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

    suspend fun addIngredientsToGroceryList(
        list: GroceryList,
        recipeTitle: String,
        ingredients: List<Ingredient>,
        existingItems: List<GroceryItem>
    ): Result<Int> {
        return try {
            var addedOrMerged = 0
            val workingExisting = existingItems.filter { !it.completed }.toMutableList()
            val now = System.currentTimeMillis()

            for (ing in ingredients) {
                val ingName = ing.name.trim().take(120)
                if (ingName.isBlank()) continue
                val normName = RecipeMath.normalizeIngredientName(ingName)
                val normUnit = RecipeMath.normalizeUnit(ing.unit)

                val matchIndex = workingExisting.indexOfFirst { existing ->
                    RecipeMath.normalizeIngredientName(existing.name) == normName &&
                        canCombineUnits(
                            existing.quantitySpecified,
                            RecipeMath.normalizeUnit(existing.unit),
                            ing.quantitySpecified,
                            normUnit
                        )
                }

                if (matchIndex >= 0) {
                    val match = workingExisting[matchIndex]
                    if (match.quantitySpecified && ing.quantitySpecified && match.quantity != null && ing.quantity != null) {
                        val combinedQty = match.quantity + ing.quantity
                        val existingEntity = groceryDao.getItemById(match.id)
                        if (existingEntity != null) {
                            groceryDao.upsertItem(
                                existingEntity.copy(
                                    quantity = combinedQty,
                                    updatedAtMillis = now
                                )
                            )
                        }
                        workingExisting[matchIndex] = match.copy(quantity = combinedQty)
                    }
                    addedOrMerged++
                } else {
                    val cleanCat = ing.category.takeIf { it in RecipeMath.GROCERY_CATEGORIES }
                        ?: RecipeMath.inferGroceryCategory(ingName)
                    val qtySpecified = ing.quantitySpecified && ing.quantity != null && ing.quantity > 0.0
                    val id = "itm_" + UUID.randomUUID().toString().replace("-", "").take(12)
                    val entity = GroceryItemEntity(
                        id = id,
                        listId = list.id,
                        name = ingName,
                        quantity = if (qtySpecified) ing.quantity else null,
                        quantitySpecified = qtySpecified,
                        unit = ing.unit.trim().take(40),
                        category = cleanCat,
                        completed = false,
                        sourceRecipeTitle = recipeTitle.take(160),
                        createdAtMillis = now,
                        updatedAtMillis = now
                    )
                    groceryDao.upsertItem(entity)
                    workingExisting.add(entity.toDomain())
                    addedOrMerged++
                }
            }
            Result.success(addedOrMerged)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun canCombineUnits(
        existingSpecified: Boolean,
        existingUnit: String,
        incomingSpecified: Boolean,
        incomingUnit: String
    ): Boolean {
        if (!existingSpecified && !incomingSpecified) return true
        if (existingSpecified != incomingSpecified) return false
        return existingUnit == incomingUnit
    }

    suspend fun toggleGroceryItem(itemId: String, completed: Boolean): Result<Unit> {
        return try {
            groceryDao.updateItemCompleted(itemId, completed, System.currentTimeMillis())
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateGroceryItem(
        itemId: String,
        name: String,
        quantity: Double?,
        unit: String,
        category: String
    ): Result<Unit> {
        return try {
            val cleanName = name.trim().take(120)
            require(cleanName.isNotBlank())
            val existing = groceryDao.getItemById(itemId)
                ?: return Result.failure(IllegalArgumentException("Item not found"))
            val qtySpecified = quantity != null && quantity > 0.0
            groceryDao.upsertItem(
                existing.copy(
                    name = cleanName,
                    quantity = if (qtySpecified) quantity else null,
                    quantitySpecified = qtySpecified,
                    unit = unit.trim().take(40),
                    category = category.takeIf { it in RecipeMath.GROCERY_CATEGORIES } ?: "Other",
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteGroceryItem(itemId: String): Result<Unit> {
        return try {
            groceryDao.deleteItemById(itemId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun clearCompletedGroceryItems(listId: String): Result<Unit> {
        return try {
            groceryDao.clearCompletedItems(listId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
