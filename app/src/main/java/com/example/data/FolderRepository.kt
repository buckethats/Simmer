package com.example.data

import android.content.Context
import com.example.R
import com.example.model.Folder
import com.example.model.FolderInvite
import com.example.model.FolderMember
import com.example.model.Recipe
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

class FolderRepository(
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
            ?: throw IllegalStateException("User must be signed in with Google before accessing folders.")
    }

    fun observeFolders(userId: String): Flow<List<Folder>> = flow {
        require(userId.isNotBlank()) { "userId must not be blank" }
        val path = "folders"
        emitAll(
            db.collection(path)
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Folder::class.java,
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

    fun observeFolderMembers(folderId: String, userId: String): Flow<List<FolderMember>> = flow {
        require(folderId.isNotBlank() && userId.isNotBlank())
        val path = "folders/$folderId/members"
        emitAll(
            db.collection("folders").document(folderId).collection("members")
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FolderMember::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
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

    suspend fun createFolder(
        name: String,
        description: String,
        coverImageUrl: String,
        ownerDisplayName: String,
        ownerAvatarUrl: String
    ): Result<String> {
        var docPath = "folders"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(80)
            require(cleanName.isNotBlank()) { "Folder name cannot be empty" }
            val folderRef = db.collection("folders").document()
            docPath = folderRef.path

            val payload = mutableMapOf<String, Any>(
                "ownerId" to uid,
                "name" to cleanName,
                "description" to description.trim().take(500),
                "shared" to false,
                "memberUids" to listOf(uid),
                "editorUids" to listOf(uid),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (coverImageUrl.isNotBlank()) {
                payload["coverImageUrl"] = coverImageUrl.trim().take(1000)
            }
            folderRef.set(payload).await()

            val memberPayload = mutableMapOf<String, Any>(
                "folderId" to folderRef.id,
                "userId" to uid,
                "displayName" to ownerDisplayName.ifBlank { "Chef" }.take(80),
                "role" to "owner",
                "memberUids" to listOf(uid),
                "joinedAt" to FieldValue.serverTimestamp()
            )
            if (ownerAvatarUrl.isNotBlank()) {
                memberPayload["avatarUrl"] = ownerAvatarUrl.take(500)
            }
            folderRef.collection("members").document(uid).set(memberPayload).await()

            Result.success(folderRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateFolder(
        folderId: String,
        name: String,
        description: String,
        coverImageUrl: String
    ): Result<Unit> {
        val docPath = "folders/$folderId"
        return try {
            requireUserId()
            val cleanName = name.trim().take(80)
            require(cleanName.isNotBlank()) { "Folder name cannot be empty" }
            val updateMap = mutableMapOf<String, Any>(
                "name" to cleanName,
                "description" to description.trim().take(500),
                "coverImageUrl" to coverImageUrl.trim().take(1000),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.document(docPath).update(updateMap).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteFolder(
        folderId: String,
        recipesInFolder: List<Recipe>,
        allFolders: List<Folder>
    ): Result<Unit> {
        val docPath = "folders/$folderId"
        return try {
            val uid = requireUserId()
            // Remove folderId from owner's recipes without deleting the recipes themselves
            recipesInFolder.filter { it.ownerId == uid }.forEach { recipe ->
                val remainingFolders = recipe.folderIds.filter { it != folderId }
                val remainingFolderObjs = allFolders.filter { it.id in remainingFolders && it.id != folderId }
                val viewerUids = (listOf(uid) + remainingFolderObjs.flatMap { it.memberUids }).distinct().take(50)
                val editorUids = (listOf(uid) + remainingFolderObjs.flatMap { it.editorUids }).distinct().take(50)
                db.collection("recipes").document(recipe.id).update(
                    mapOf(
                        "folderIds" to remainingFolders,
                        "viewerUids" to viewerUids,
                        "editorUids" to editorUids,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            db.document(docPath).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun assignRecipesToFolder(
        recipes: List<Recipe>,
        targetFolder: Folder,
        allFolders: List<Folder>
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            recipes.filter { it.ownerId == uid }.forEach { recipe ->
                val updatedFolders = (recipe.folderIds + targetFolder.id).distinct().take(30)
                val folderObjs = allFolders.filter { it.id in updatedFolders }
                val viewerUids = (listOf(uid) + folderObjs.flatMap { it.memberUids }).distinct().take(50)
                val editorUids = (listOf(uid) + folderObjs.flatMap { it.editorUids }).distinct().take(50)
                db.collection("recipes").document(recipe.id).update(
                    mapOf(
                        "folderIds" to updatedFolders,
                        "viewerUids" to viewerUids,
                        "editorUids" to editorUids,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "recipes")
            Result.failure(e)
        }
    }

    suspend fun removeRecipeFromFolder(
        recipe: Recipe,
        folderId: String,
        allFolders: List<Folder>
    ): Result<Unit> {
        val docPath = "recipes/${recipe.id}"
        return try {
            val uid = requireUserId()
            check(recipe.ownerId == uid) { "Only the recipe owner can change folder assignments" }
            val updatedFolders = recipe.folderIds.filter { it != folderId }
            val folderObjs = allFolders.filter { it.id in updatedFolders }
            val viewerUids = (listOf(uid) + folderObjs.flatMap { it.memberUids }).distinct().take(50)
            val editorUids = (listOf(uid) + folderObjs.flatMap { it.editorUids }).distinct().take(50)
            db.document(docPath).update(
                mapOf(
                    "folderIds" to updatedFolders,
                    "viewerUids" to viewerUids,
                    "editorUids" to editorUids,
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

    suspend fun moveRecipeBetweenFolders(
        recipe: Recipe,
        fromFolderId: String,
        toFolderId: String,
        allFolders: List<Folder>
    ): Result<Unit> {
        val docPath = "recipes/${recipe.id}"
        return try {
            val uid = requireUserId()
            check(recipe.ownerId == uid) { "Only the recipe owner can move recipes between folders" }
            val updatedFolders = (recipe.folderIds.filter { it != fromFolderId } + toFolderId).distinct().take(30)
            val folderObjs = allFolders.filter { it.id in updatedFolders }
            val viewerUids = (listOf(uid) + folderObjs.flatMap { it.memberUids }).distinct().take(50)
            val editorUids = (listOf(uid) + folderObjs.flatMap { it.editorUids }).distinct().take(50)
            db.document(docPath).update(
                mapOf(
                    "folderIds" to updatedFolders,
                    "viewerUids" to viewerUids,
                    "editorUids" to editorUids,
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

    suspend fun createFolderInvite(
        folder: Folder,
        ownerName: String,
        defaultRole: String
    ): Result<String> {
        val inviteCode = "inv_" + UUID.randomUUID().toString().replace("-", "").take(10)
        val docPath = "folder_invites/$inviteCode"
        return try {
            val uid = requireUserId()
            check(folder.ownerId == uid) { "Only folder owners can create invites" }
            val cleanRole = if (defaultRole == "editor") "editor" else "viewer"
            val payload = mapOf(
                "folderId" to folder.id,
                "folderName" to folder.name.take(80),
                "ownerId" to uid,
                "ownerName" to ownerName.ifBlank { "Chef" }.take(80),
                "defaultRole" to cleanRole,
                "active" to true,
                "createdAt" to FieldValue.serverTimestamp()
            )
            db.document(docPath).set(payload).await()
            db.collection("folders").document(folder.id).update(
                mapOf(
                    "shared" to true,
                    "lastInviteCode" to inviteCode,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(inviteCode)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun joinFolderByInvite(
        inviteCode: String,
        user: FirebaseUser
    ): Result<Folder> {
        val cleanCode = inviteCode.trim()
        val invitePath = "folder_invites/$cleanCode"
        return try {
            val uid = requireUserId()
            require(cleanCode.isNotBlank()) { "Invite code cannot be empty" }
            val inviteSnap = db.document(invitePath).get().await()
            val invite = inviteSnap.toObject(FolderInvite::class.java)
                ?: return Result.failure(IllegalArgumentException("Invite link not found."))
            if (!invite.active) {
                return Result.failure(IllegalStateException("This invite link is no longer active."))
            }

            val folderRef = db.collection("folders").document(invite.folderId)
            val updateMap = mutableMapOf<String, Any>(
                "shared" to true,
                "memberUids" to FieldValue.arrayUnion(uid),
                "lastInviteCode" to cleanCode,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (invite.defaultRole == "editor") {
                updateMap["editorUids"] = FieldValue.arrayUnion(uid)
            }
            folderRef.update(updateMap).await()

            val joinedFolderSnap = folderRef.get().await()
            val joinedFolder = joinedFolderSnap.toObject(
                Folder::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: return Result.failure(IllegalStateException("Folder could not be loaded after joining."))

            // Register member profile inside subcollection
            val memberPayload = mutableMapOf<String, Any>(
                "folderId" to joinedFolder.id,
                "userId" to uid,
                "displayName" to (user.displayName ?: user.email?.substringBefore("@") ?: "Chef").take(80),
                "role" to invite.defaultRole,
                "memberUids" to joinedFolder.memberUids.take(50),
                "joinedAt" to FieldValue.serverTimestamp()
            )
            val avatar = user.photoUrl?.toString().orEmpty()
            if (avatar.isNotBlank()) memberPayload["avatarUrl"] = avatar.take(500)
            folderRef.collection("members").document(uid).set(memberPayload).await()

            Result.success(joinedFolder)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, invitePath)
            Result.failure(e)
        }
    }

    suspend fun updateMemberRole(
        folder: Folder,
        memberId: String,
        newRole: String
    ): Result<Unit> {
        val docPath = "folders/${folder.id}"
        return try {
            val uid = requireUserId()
            check(folder.ownerId == uid) { "Only the owner can change member roles" }
            check(memberId != folder.ownerId) { "Owner role cannot be downgraded" }
            val cleanRole = if (newRole == "editor") "editor" else "viewer"
            val updatedEditors = if (cleanRole == "editor") {
                (folder.editorUids + memberId).distinct()
            } else {
                folder.editorUids.filter { it != memberId }
            }
            db.document(docPath).update(
                mapOf(
                    "editorUids" to updatedEditors,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            db.document(docPath).collection("members").document(memberId).update(
                mapOf("role" to cleanRole)
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun removeFolderMember(
        folder: Folder,
        memberId: String
    ): Result<Unit> {
        val docPath = "folders/${folder.id}"
        return try {
            val uid = requireUserId()
            check(folder.ownerId == uid) { "Only the owner can remove members" }
            check(memberId != folder.ownerId) { "Owner cannot remove themselves" }
            val updatedMembers = folder.memberUids.filter { it != memberId }
            val updatedEditors = folder.editorUids.filter { it != memberId }
            db.document(docPath).update(
                mapOf(
                    "memberUids" to updatedMembers,
                    "editorUids" to updatedEditors,
                    "shared" to (updatedMembers.size > 1),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            db.document(docPath).collection("members").document(memberId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun leaveFolder(folder: Folder): Result<Unit> {
        val docPath = "folders/${folder.id}"
        return try {
            val uid = requireUserId()
            check(folder.ownerId != uid) { "Owner cannot leave their own folder; delete it instead" }
            val updatedMembers = folder.memberUids.filter { it != uid }
            val updatedEditors = folder.editorUids.filter { it != uid }
            db.document(docPath).update(
                mapOf(
                    "memberUids" to updatedMembers,
                    "editorUids" to updatedEditors,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            db.document(docPath).collection("members").document(uid).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun syncOwnedRecipesWithSharedFolders(
        ownedRecipes: List<Recipe>,
        folders: List<Folder>
    ) {
        val uid = auth.currentUser?.uid ?: return
        val folderMap = folders.associateBy { it.id }
        ownedRecipes.filter { it.ownerId == uid && it.folderIds.isNotEmpty() }.forEach { recipe ->
            val linked = recipe.folderIds.mapNotNull { folderMap[it] }
            val expectedViewers = (listOf(uid) + linked.flatMap { it.memberUids }).distinct().take(50)
            val expectedEditors = (listOf(uid) + linked.flatMap { it.editorUids }).distinct().take(50)
            if (expectedViewers.toSet() != recipe.viewerUids.toSet() || expectedEditors.toSet() != recipe.editorUids.toSet()) {
                try {
                    db.collection("recipes").document(recipe.id).update(
                        mapOf(
                            "viewerUids" to expectedViewers,
                            "editorUids" to expectedEditors,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    handleFirestoreError(e, OperationType.UPDATE, "recipes/${recipe.id}")
                }
            }
        }
    }
}
