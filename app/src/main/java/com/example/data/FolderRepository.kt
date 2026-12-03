package com.example.data

import com.example.data.local.FolderDao
import com.example.data.local.FolderEntity
import com.example.data.local.LocalJsonCodec
import com.example.data.local.RecipeDao
import com.example.model.Folder
import com.example.model.Recipe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class FolderRepository(
    private val folderDao: FolderDao,
    private val recipeDao: RecipeDao
) {
    fun observeFolders(): Flow<List<Folder>> =
        folderDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    suspend fun createFolder(
        name: String,
        description: String,
        coverImageUrl: String
    ): Result<String> {
        return try {
            val cleanName = name.trim().take(80)
            require(cleanName.isNotBlank()) { "Folder name cannot be empty" }
            val now = System.currentTimeMillis()
            val id = "fld_" + UUID.randomUUID().toString().replace("-", "").take(12)
            folderDao.upsert(
                FolderEntity(
                    id = id,
                    name = cleanName,
                    description = description.trim().take(500),
                    coverImageUrl = coverImageUrl.trim().take(1000),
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

    suspend fun updateFolder(
        folderId: String,
        name: String,
        description: String,
        coverImageUrl: String
    ): Result<Unit> {
        return try {
            val cleanName = name.trim().take(80)
            require(cleanName.isNotBlank()) { "Folder name cannot be empty" }
            val existing = folderDao.getById(folderId)
                ?: return Result.failure(IllegalArgumentException("Folder not found"))
            folderDao.upsert(
                existing.copy(
                    name = cleanName,
                    description = description.trim().take(500),
                    coverImageUrl = coverImageUrl.trim().take(1000),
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

    suspend fun deleteFolder(folderId: String): Result<Unit> {
        return try {
            val now = System.currentTimeMillis()
            recipeDao.getAllSnapshot().forEach { entity ->
                val folders = LocalJsonCodec.decodeStringList(entity.folderIdsJson)
                if (folderId in folders) {
                    val remaining = folders.filter { it != folderId }
                    recipeDao.upsert(
                        entity.copy(
                            folderIdsJson = LocalJsonCodec.encodeStringList(remaining),
                            updatedAtMillis = now
                        )
                    )
                }
            }
            folderDao.deleteById(folderId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun assignRecipesToFolder(recipeIds: List<String>, folderId: String): Result<Unit> {
        return try {
            val now = System.currentTimeMillis()
            recipeIds.forEach { id ->
                val entity = recipeDao.getById(id) ?: return@forEach
                val existingFolders = LocalJsonCodec.decodeStringList(entity.folderIdsJson)
                val updated = (existingFolders + folderId).distinct().take(30)
                recipeDao.upsert(
                    entity.copy(
                        folderIdsJson = LocalJsonCodec.encodeStringList(updated),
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

    suspend fun removeRecipeFromFolder(recipe: Recipe, folderId: String): Result<Unit> {
        return try {
            val entity = recipeDao.getById(recipe.id) ?: return Result.success(Unit)
            val updated = LocalJsonCodec.decodeStringList(entity.folderIdsJson).filter { it != folderId }
            recipeDao.upsert(
                entity.copy(
                    folderIdsJson = LocalJsonCodec.encodeStringList(updated),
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

    suspend fun moveRecipeBetweenFolders(
        recipe: Recipe,
        fromFolderId: String,
        toFolderId: String
    ): Result<Unit> {
        return try {
            val entity = recipeDao.getById(recipe.id) ?: return Result.success(Unit)
            val updated = (LocalJsonCodec.decodeStringList(entity.folderIdsJson).filter { it != fromFolderId } + toFolderId)
                .distinct()
                .take(30)
            recipeDao.upsert(
                entity.copy(
                    folderIdsJson = LocalJsonCodec.encodeStringList(updated),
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
}
