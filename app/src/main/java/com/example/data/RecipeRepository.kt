package com.example.data

import android.content.Context
import com.example.R
import com.example.model.Folder
import com.example.model.ImportJob
import com.example.model.Recipe
import com.example.model.RecipeUserState
import com.example.model.SharedRecipeSnapshot
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class RecipeRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing recipes.")
    }

    fun observeRecipes(userId: String): Flow<List<Recipe>> = flow {
        require(userId.isNotBlank()) { "userId must not be blank" }
        val path = "recipes"
        emitAll(
            db.collection(path)
                .whereArrayContains("viewerUids", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Recipe::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeRecipeStates(userId: String): Flow<Map<String, RecipeUserState>> = flow {
        require(userId.isNotBlank()) { "userId must not be blank" }
        val path = "users/$userId/recipe_states"
        emitAll(
            db.collection("users").document(userId).collection("recipe_states")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        RecipeUserState::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).associateBy { it.recipeId.ifBlank { it.id } }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveNewRecipe(
        recipe: Recipe,
        allFolders: List<Folder>
    ): Result<String> {
        var docPath = "recipes"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("recipes").document()
            docPath = docRef.path

            val linkedFolders = allFolders.filter { it.id in recipe.folderIds }
            val viewerUids = (listOf(uid) + linkedFolders.flatMap { it.memberUids }).distinct().take(50)
            val editorUids = (listOf(uid) + linkedFolders.flatMap { it.editorUids }).distinct().take(50)

            val payload = buildRecipeMap(
                ownerId = uid,
                recipe = recipe.copy(viewerUids = viewerUids, editorUids = editorUids),
                isCreate = true
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateRecipe(
        recipe: Recipe,
        allFolders: List<Folder>,
        isOwner: Boolean
    ): Result<Unit> {
        var docPath = "recipes/${recipe.id}"
        return try {
            val uid = requireUserId()
            require(recipe.id.isNotBlank()) { "Recipe ID must not be blank" }
            val docRef = db.collection("recipes").document(recipe.id)
            docPath = docRef.path

            val updateMap = if (isOwner) {
                val linkedFolders = allFolders.filter { it.id in recipe.folderIds }
                val viewerUids = (listOf(recipe.ownerId) + linkedFolders.flatMap { it.memberUids }).distinct().take(50)
                val editorUids = (listOf(recipe.ownerId) + linkedFolders.flatMap { it.editorUids }).distinct().take(50)
                buildRecipeMap(
                    ownerId = recipe.ownerId.ifBlank { uid },
                    recipe = recipe.copy(viewerUids = viewerUids, editorUids = editorUids),
                    isCreate = false
                )
            } else {
                buildEditorRecipeUpdateMap(recipe)
            }
            docRef.update(updateMap).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteRecipe(recipeId: String): Result<Unit> {
        var docPath = "recipes/$recipeId"
        return try {
            requireUserId()
            require(recipeId.isNotBlank()) { "Recipe ID must not be blank" }
            val docRef = db.collection("recipes").document(recipeId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleFavorite(
        userId: String,
        recipeId: String,
        existingState: RecipeUserState?,
        newFavorite: Boolean
    ): Result<Unit> {
        val docPath = "users/$userId/recipe_states/$recipeId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user write rejected" }
            val docRef = db.document(docPath)
            if (existingState == null) {
                val payload = mapOf(
                    "userId" to uid,
                    "recipeId" to recipeId,
                    "favorite" to newFavorite,
                    "checkedIngredients" to emptyList<Int>(),
                    "completedSteps" to emptyList<Int>(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                docRef.update(
                    mapOf(
                        "favorite" to newFavorite,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordRecipeViewed(
        userId: String,
        recipeId: String,
        existingState: RecipeUserState?
    ): Result<Unit> {
        val docPath = "users/$userId/recipe_states/$recipeId"
        return try {
            val uid = requireUserId()
            if (uid != userId) return Result.success(Unit)
            val docRef = db.document(docPath)
            if (existingState == null) {
                val payload = mapOf(
                    "userId" to uid,
                    "recipeId" to recipeId,
                    "favorite" to false,
                    "checkedIngredients" to emptyList<Int>(),
                    "completedSteps" to emptyList<Int>(),
                    "lastViewedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                docRef.update(
                    mapOf(
                        "lastViewedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateCookingProgress(
        userId: String,
        recipeId: String,
        existingState: RecipeUserState?,
        checkedIngredients: List<Int>,
        completedSteps: List<Int>
    ): Result<Unit> {
        val docPath = "users/$userId/recipe_states/$recipeId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user write rejected" }
            val docRef = db.document(docPath)
            if (existingState == null) {
                val payload = mapOf(
                    "userId" to uid,
                    "recipeId" to recipeId,
                    "favorite" to false,
                    "checkedIngredients" to checkedIngredients.distinct().take(100),
                    "completedSteps" to completedSteps.distinct().take(100),
                    "lastViewedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                docRef.update(
                    mapOf(
                        "checkedIngredients" to checkedIngredients.distinct().take(100),
                        "completedSteps" to completedSteps.distinct().take(100),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createSharedRecipeSnapshot(recipe: Recipe): Result<String> {
        val shareId = "shr_" + UUID.randomUUID().toString().replace("-", "").take(12)
        val docPath = "shared_recipes/$shareId"
        return try {
            val uid = requireUserId()
            val payload = mutableMapOf<String, Any>(
                "ownerId" to uid,
                "recipeId" to recipe.id,
                "title" to recipe.title.trim().take(160).ifBlank { "Untitled Recipe" },
                "sourcePlatform" to recipe.sourcePlatform.ifBlank { "manual" },
                "servings" to recipe.servings.coerceIn(1, 100),
                "difficulty" to recipe.difficulty.ifBlank { "unspecified" },
                "ingredients" to recipe.ingredients.take(100).map { it.toFirestoreMap() },
                "instructions" to recipe.instructions.take(100).map { it.take(1000) },
                "categories" to recipe.categories.take(15),
                "tags" to recipe.tags.take(25),
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (recipe.description.isNotBlank()) payload["description"] = recipe.description.take(1000)
            if (recipe.imageUrl.isNotBlank()) payload["imageUrl"] = recipe.imageUrl.take(1000)
            if (recipe.sourceUrl.isNotBlank()) payload["sourceUrl"] = recipe.sourceUrl.take(1000)
            if (recipe.creator.isNotBlank()) payload["creator"] = recipe.creator.take(120)
            if (recipe.prepTimeMinutes > 0) payload["prepTimeMinutes"] = recipe.prepTimeMinutes.coerceIn(0, 10000)
            if (recipe.cookTimeMinutes > 0) payload["cookTimeMinutes"] = recipe.cookTimeMinutes.coerceIn(0, 10000)
            if (recipe.totalTimeMinutes > 0) payload["totalTimeMinutes"] = recipe.totalTimeMinutes.coerceIn(0, 20000)
            if (recipe.cookingTemperature.isNotBlank()) payload["cookingTemperature"] = recipe.cookingTemperature.take(100)
            if (recipe.nutritionSummary.isNotBlank()) payload["nutritionSummary"] = recipe.nutritionSummary.take(500)

            db.document(docPath).set(payload).await()
            Result.success(shareId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun fetchSharedRecipe(shareId: String): Result<SharedRecipeSnapshot> {
        val docPath = "shared_recipes/$shareId"
        return try {
            requireUserId()
            val snap = db.document(docPath).get().await()
            val model = snap.toObject(SharedRecipeSnapshot::class.java)
                ?: return Result.failure(IllegalStateException("Shared recipe not found or expired."))
            Result.success(model)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveImportJob(job: ImportJob): Result<String> {
        return try {
            val uid = requireUserId()
            val docRef = if (job.id.isNotBlank()) {
                db.collection("users").document(uid).collection("import_jobs").document(job.id)
            } else {
                db.collection("users").document(uid).collection("import_jobs").document()
            }
            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "sourcePlatform" to job.sourcePlatform.ifBlank { "website" }.take(40),
                "status" to job.status,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (job.sourceUrl.isNotBlank()) payload["sourceUrl"] = job.sourceUrl.take(1000)
            if (job.rawCaption.isNotBlank()) payload["rawCaption"] = job.rawCaption.take(5000)
            if (job.extractedTitle.isNotBlank()) payload["extractedTitle"] = job.extractedTitle.take(160)
            if (job.errorMessage.isNotBlank()) payload["errorMessage"] = job.errorMessage.take(500)

            if (job.id.isBlank()) {
                payload["createdAt"] = FieldValue.serverTimestamp()
                docRef.set(payload).await()
            } else {
                docRef.set(payload, SetOptions.merge()).await()
            }
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/${auth.currentUser?.uid}/import_jobs")
            Result.failure(e)
        }
    }

    private fun buildRecipeMap(
        ownerId: String,
        recipe: Recipe,
        isCreate: Boolean
    ): Map<String, Any> {
        val validPlatforms = setOf("tiktok", "instagram", "youtube", "pinterest", "facebook", "website", "screenshot", "manual")
        val validDiff = setOf("easy", "medium", "hard", "unspecified")
        val map = mutableMapOf<String, Any>(
            "title" to recipe.title.trim().take(160).ifBlank { "Untitled Recipe" },
            "description" to recipe.description.trim().take(1000),
            "imageUrl" to recipe.imageUrl.trim().take(1000),
            "sourceUrl" to recipe.sourceUrl.trim().take(1000),
            "sourcePlatform" to recipe.sourcePlatform.lowercase().takeIf { it in validPlatforms }.orEmpty().ifBlank { "manual" },
            "creator" to recipe.creator.trim().take(120),
            "prepTimeMinutes" to recipe.prepTimeMinutes.coerceIn(0, 10000),
            "cookTimeMinutes" to recipe.cookTimeMinutes.coerceIn(0, 10000),
            "totalTimeMinutes" to recipe.totalTimeMinutes.coerceIn(0, 20000),
            "servings" to recipe.servings.coerceIn(1, 100),
            "difficulty" to recipe.difficulty.lowercase().takeIf { it in validDiff }.orEmpty().ifBlank { "unspecified" },
            "cookingTemperature" to recipe.cookingTemperature.trim().take(100),
            "nutritionSummary" to recipe.nutritionSummary.trim().take(500),
            "ingredients" to recipe.ingredients.take(100).map { it.toFirestoreMap() },
            "instructions" to recipe.instructions.map { it.trim().take(1000) }.filter { it.isNotBlank() }.take(100),
            "categories" to recipe.categories.map { it.trim().take(40) }.filter { it.isNotBlank() }.distinct().take(15),
            "tags" to recipe.tags.map { it.trim().lowercase().take(40) }.filter { it.isNotBlank() }.distinct().take(25),
            "folderIds" to recipe.folderIds.distinct().take(30),
            "viewerUids" to (listOf(ownerId) + recipe.viewerUids).distinct().take(50),
            "editorUids" to (listOf(ownerId) + recipe.editorUids).distinct().take(50),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (isCreate) {
            map["ownerId"] = ownerId
            map["createdAt"] = FieldValue.serverTimestamp()
        }
        return map
    }

    private fun buildEditorRecipeUpdateMap(recipe: Recipe): Map<String, Any> {
        val validDiff = setOf("easy", "medium", "hard", "unspecified")
        return mapOf(
            "title" to recipe.title.trim().take(160).ifBlank { "Untitled Recipe" },
            "description" to recipe.description.trim().take(1000),
            "imageUrl" to recipe.imageUrl.trim().take(1000),
            "prepTimeMinutes" to recipe.prepTimeMinutes.coerceIn(0, 10000),
            "cookTimeMinutes" to recipe.cookTimeMinutes.coerceIn(0, 10000),
            "totalTimeMinutes" to recipe.totalTimeMinutes.coerceIn(0, 20000),
            "servings" to recipe.servings.coerceIn(1, 100),
            "difficulty" to recipe.difficulty.lowercase().takeIf { it in validDiff }.orEmpty().ifBlank { "unspecified" },
            "cookingTemperature" to recipe.cookingTemperature.trim().take(100),
            "nutritionSummary" to recipe.nutritionSummary.trim().take(500),
            "ingredients" to recipe.ingredients.take(100).map { it.toFirestoreMap() },
            "instructions" to recipe.instructions.map { it.trim().take(1000) }.filter { it.isNotBlank() }.take(100),
            "categories" to recipe.categories.map { it.trim().take(40) }.filter { it.isNotBlank() }.distinct().take(15),
            "tags" to recipe.tags.map { it.trim().lowercase().take(40) }.filter { it.isNotBlank() }.distinct().take(25),
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }
}
