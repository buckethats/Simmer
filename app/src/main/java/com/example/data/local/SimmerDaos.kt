package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface UserProfileDao {
    @Query("SELECT * FROM user_profile WHERE id = 'local_user' LIMIT 1")
    fun observeProfile(): Flow<LocalUserProfileEntity?>

    @Query("SELECT * FROM user_profile WHERE id = 'local_user' LIMIT 1")
    suspend fun getProfile(): LocalUserProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: LocalUserProfileEntity)

    @Query("DELETE FROM user_profile")
    suspend fun deleteAll()
}

@Dao
interface RecipeDao {
    @Query("SELECT * FROM recipes ORDER BY createdAtMillis DESC")
    fun observeAll(): Flow<List<RecipeEntity>>

    @Query("SELECT * FROM recipes WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): RecipeEntity?

    @Query("SELECT * FROM recipes")
    suspend fun getAllSnapshot(): List<RecipeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(recipe: RecipeEntity)

    @Query("DELETE FROM recipes WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM recipes")
    suspend fun deleteAll()
}

@Dao
interface FolderDao {
    @Query("SELECT * FROM folders ORDER BY createdAtMillis DESC")
    fun observeAll(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): FolderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(folder: FolderEntity)

    @Query("DELETE FROM folders WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM folders")
    suspend fun deleteAll()
}

@Dao
interface GroceryDao {
    @Query("SELECT * FROM grocery_lists ORDER BY createdAtMillis ASC")
    fun observeLists(): Flow<List<GroceryListEntity>>

    @Query("SELECT * FROM grocery_lists WHERE id = :id LIMIT 1")
    suspend fun getListById(id: String): GroceryListEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertList(list: GroceryListEntity)

    @Query("DELETE FROM grocery_lists WHERE id = :id")
    suspend fun deleteListById(id: String)

    @Query("SELECT * FROM grocery_items WHERE listId = :listId ORDER BY completed ASC, name COLLATE NOCASE ASC")
    fun observeItems(listId: String): Flow<List<GroceryItemEntity>>

    @Query("SELECT * FROM grocery_items WHERE id = :id LIMIT 1")
    suspend fun getItemById(id: String): GroceryItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItem(item: GroceryItemEntity)

    @Query("UPDATE grocery_items SET completed = :completed, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun updateItemCompleted(id: String, completed: Boolean, updatedAt: Long)

    @Query("DELETE FROM grocery_items WHERE id = :id")
    suspend fun deleteItemById(id: String)

    @Query("DELETE FROM grocery_items WHERE listId = :listId AND completed = 1")
    suspend fun clearCompletedItems(listId: String)

    @Query("DELETE FROM grocery_items")
    suspend fun deleteAllItems()

    @Query("DELETE FROM grocery_lists")
    suspend fun deleteAllLists()
}

@Dao
interface ImportJobDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(job: ImportJobEntity)

    @Query("DELETE FROM import_jobs")
    suspend fun deleteAll()
}
