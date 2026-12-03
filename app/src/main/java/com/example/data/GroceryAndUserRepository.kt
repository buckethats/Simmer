package com.example.data

import android.content.Context
import com.example.R
import com.example.model.GroceryInvite
import com.example.model.GroceryItem
import com.example.model.GroceryList
import com.example.model.Ingredient
import com.example.model.UserProfile
import com.example.util.RecipeMath
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class GroceryAndUserRepository(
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
            ?: throw IllegalStateException("User must be signed in with Google before accessing data.")
    }

    // --- USER PROFILE & SETTINGS ---

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        require(userId.isNotBlank())
        val path = "users/$userId"
        emitAll(
            db.document(path)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureUserProfile(user: FirebaseUser): Result<Unit> {
        val docPath = "users/${user.uid}"
        return try {
            val uid = requireUserId()
            check(uid == user.uid)
            val docRef = db.document(docPath)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val displayName = (user.displayName?.takeIf { it.isNotBlank() }
                    ?: user.email?.substringBefore("@")
                    ?: "Chef").take(80)
                val payload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "name" to displayName,
                    "email" to user.email.orEmpty().take(160),
                    "measurementSystem" to "metric",
                    "themeMode" to "system",
                    "language" to "English",
                    "notificationsEnabled" to true,
                    "recentSearches" to emptyList<String>(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                val avatar = user.photoUrl?.toString().orEmpty()
                if (avatar.isNotBlank()) payload["avatarUrl"] = avatar.take(500)
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateUserProfile(
        userId: String,
        name: String,
        avatarUrl: String,
        measurementSystem: String,
        themeMode: String,
        language: String,
        notificationsEnabled: Boolean
    ): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val cleanName = name.trim().take(80).ifBlank { "Chef" }
            val cleanMeasure = if (measurementSystem == "imperial") "imperial" else "metric"
            val cleanTheme = themeMode.takeIf { it in listOf("system", "light", "dark") } ?: "system"
            db.document(docPath).update(
                mapOf(
                    "name" to cleanName,
                    "avatarUrl" to avatarUrl.trim().take(500),
                    "measurementSystem" to cleanMeasure,
                    "themeMode" to cleanTheme,
                    "language" to language.trim().take(40).ifBlank { "English" },
                    "notificationsEnabled" to notificationsEnabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveRecentSearch(userId: String, current: List<String>, query: String): Result<Unit> {
        val clean = query.trim().take(60)
        if (clean.isBlank()) return Result.success(Unit)
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val updated = (listOf(clean) + current.filter { !it.equals(clean, ignoreCase = true) }).take(10)
            db.document(docPath).update(
                mapOf(
                    "recentSearches" to updated,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearRecentSearches(userId: String): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            db.document(docPath).update(
                mapOf(
                    "recentSearches" to emptyList<String>(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteUserData(userId: String): Result<Unit> {
        return try {
            val uid = requireUserId()
            check(uid == userId)
            db.collection("users").document(uid).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$userId")
            Result.failure(e)
        }
    }

    // --- GROCERY LISTS & ITEMS ---

    fun observeGroceryLists(userId: String): Flow<List<GroceryList>> = flow {
        require(userId.isNotBlank())
        val path = "grocery_lists"
        emitAll(
            db.collection(path)
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        GroceryList::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt?.seconds ?: Long.MAX_VALUE }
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

    fun observeGroceryItems(listId: String, userId: String): Flow<List<GroceryItem>> = flow {
        require(listId.isNotBlank() && userId.isNotBlank())
        val path = "grocery_lists/$listId/items"
        emitAll(
            db.collection("grocery_lists").document(listId).collection("items")
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        GroceryItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(compareBy<GroceryItem> { it.completed }.thenBy { it.name.lowercase() })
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

    suspend fun createGroceryList(name: String): Result<String> {
        var docPath = "grocery_lists"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(80).ifBlank { "Groceries" }
            val ref = db.collection("grocery_lists").document()
            docPath = ref.path
            ref.set(
                mapOf(
                    "ownerId" to uid,
                    "name" to cleanName,
                    "memberUids" to listOf(uid),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun renameGroceryList(listId: String, name: String): Result<Unit> {
        val docPath = "grocery_lists/$listId"
        return try {
            requireUserId()
            val cleanName = name.trim().take(80)
            require(cleanName.isNotBlank())
            db.document(docPath).update(
                mapOf(
                    "name" to cleanName,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteGroceryList(listId: String): Result<Unit> {
        val docPath = "grocery_lists/$listId"
        return try {
            requireUserId()
            db.document(docPath).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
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
        val docPath = "grocery_lists/${list.id}/items"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(120)
            require(cleanName.isNotBlank()) { "Item name cannot be blank" }
            val cleanCat = category.takeIf { it in RecipeMath.GROCERY_CATEGORIES }
                ?: RecipeMath.inferGroceryCategory(cleanName)
            val qtySpecified = quantity != null && quantity > 0.0
            val payload = mutableMapOf<String, Any>(
                "listId" to list.id,
                "ownerId" to uid,
                "memberUids" to list.memberUids.take(50),
                "name" to cleanName,
                "quantitySpecified" to qtySpecified,
                "unit" to unit.trim().take(40),
                "category" to cleanCat,
                "completed" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (qtySpecified && quantity != null) payload["quantity"] = quantity
            if (sourceRecipeTitle.isNotBlank()) payload["sourceRecipeTitle"] = sourceRecipeTitle.take(160)

            db.collection("grocery_lists").document(list.id).collection("items")
                .document().set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    /**
     * Smart grocery list merge: combines compatible duplicate ingredients (same normalized name + compatible unit),
     * keeps uncertain/incompatible units separate, and preserves quantities and categories.
     */
    suspend fun addIngredientsToGroceryList(
        list: GroceryList,
        recipeTitle: String,
        ingredients: List<Ingredient>,
        existingItems: List<GroceryItem>
    ): Result<Int> {
        return try {
            val uid = requireUserId()
            val itemsCol = db.collection("grocery_lists").document(list.id).collection("items")
            var addedOrMerged = 0

            val workingExisting = existingItems.filter { !it.completed }.toMutableList()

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
                        itemsCol.document(match.id).update(
                            mapOf(
                                "quantity" to combinedQty,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                        workingExisting[matchIndex] = match.copy(quantity = combinedQty)
                    }
                    // If both are unspecified, keeping the single item avoids duplicate noise
                    addedOrMerged++
                } else {
                    val cleanCat = ing.category.takeIf { it in RecipeMath.GROCERY_CATEGORIES }
                        ?: RecipeMath.inferGroceryCategory(ingName)
                    val qtySpecified = ing.quantitySpecified && ing.quantity != null && ing.quantity > 0.0
                    val payload = mutableMapOf<String, Any>(
                        "listId" to list.id,
                        "ownerId" to uid,
                        "memberUids" to list.memberUids.take(50),
                        "name" to ingName,
                        "quantitySpecified" to qtySpecified,
                        "unit" to ing.unit.trim().take(40),
                        "category" to cleanCat,
                        "completed" to false,
                        "sourceRecipeTitle" to recipeTitle.take(160),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (qtySpecified && ing.quantity != null) {
                        payload["quantity"] = ing.quantity
                    }
                    val docRef = itemsCol.document()
                    docRef.set(payload).await()
                    workingExisting.add(
                        GroceryItem(
                            id = docRef.id,
                            listId = list.id,
                            ownerId = uid,
                            memberUids = list.memberUids,
                            name = ingName,
                            quantity = ing.quantity,
                            quantitySpecified = qtySpecified,
                            unit = ing.unit.trim(),
                            category = cleanCat,
                            completed = false,
                            sourceRecipeTitle = recipeTitle
                        )
                    )
                    addedOrMerged++
                }
            }
            Result.success(addedOrMerged)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "grocery_lists/${list.id}/items")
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

    suspend fun toggleGroceryItem(listId: String, itemId: String, completed: Boolean): Result<Unit> {
        val docPath = "grocery_lists/$listId/items/$itemId"
        return try {
            requireUserId()
            db.document(docPath).update(
                mapOf(
                    "completed" to completed,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateGroceryItem(
        listId: String,
        itemId: String,
        name: String,
        quantity: Double?,
        unit: String,
        category: String
    ): Result<Unit> {
        val docPath = "grocery_lists/$listId/items/$itemId"
        return try {
            requireUserId()
            val cleanName = name.trim().take(120)
            require(cleanName.isNotBlank())
            val qtySpecified = quantity != null && quantity > 0.0
            val updateMap = mutableMapOf<String, Any>(
                "name" to cleanName,
                "quantitySpecified" to qtySpecified,
                "unit" to unit.trim().take(40),
                "category" to (category.takeIf { it in RecipeMath.GROCERY_CATEGORIES } ?: "Other"),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (qtySpecified && quantity != null) {
                updateMap["quantity"] = quantity
            }
            db.document(docPath).update(updateMap).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteGroceryItem(listId: String, itemId: String): Result<Unit> {
        val docPath = "grocery_lists/$listId/items/$itemId"
        return try {
            requireUserId()
            db.document(docPath).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearCompletedGroceryItems(listId: String, items: List<GroceryItem>): Result<Unit> {
        return try {
            requireUserId()
            items.filter { it.completed }.forEach { item ->
                db.collection("grocery_lists").document(listId)
                    .collection("items").document(item.id).delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "grocery_lists/$listId/items")
            Result.failure(e)
        }
    }

    suspend fun createGroceryInvite(list: GroceryList, ownerName: String): Result<String> {
        val code = "grc_" + UUID.randomUUID().toString().replace("-", "").take(10)
        val docPath = "grocery_invites/$code"
        return try {
            val uid = requireUserId()
            check(list.ownerId == uid)
            db.document(docPath).set(
                mapOf(
                    "listId" to list.id,
                    "listName" to list.name.take(80),
                    "ownerId" to uid,
                    "ownerName" to ownerName.ifBlank { "Chef" }.take(80),
                    "active" to true,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            db.collection("grocery_lists").document(list.id).update(
                mapOf(
                    "lastInviteCode" to code,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun joinGroceryByInvite(inviteCode: String): Result<GroceryList> {
        val cleanCode = inviteCode.trim()
        val invitePath = "grocery_invites/$cleanCode"
        return try {
            val uid = requireUserId()
            val snap = db.document(invitePath).get().await()
            val invite = snap.toObject(GroceryInvite::class.java)
                ?: return Result.failure(IllegalArgumentException("Grocery list invite not found."))
            if (!invite.active) {
                return Result.failure(IllegalStateException("This grocery invite is no longer active."))
            }
            val listRef = db.collection("grocery_lists").document(invite.listId)
            listRef.update(
                mapOf(
                    "memberUids" to FieldValue.arrayUnion(uid),
                    "lastInviteCode" to cleanCode,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            val joined = listRef.get().await().toObject(
                GroceryList::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: return Result.failure(IllegalStateException("Unable to open grocery list."))
            Result.success(joined)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, invitePath)
            Result.failure(e)
        }
    }
}
