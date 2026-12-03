package com.example.viewmodel

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.RecipeAiExtractor
import com.example.data.FolderRepository
import com.example.data.GroceryAndUserRepository
import com.example.data.RecipeRepository
import com.example.data.WebContentFetcher
import com.example.model.ExtractedRecipeDraft
import com.example.model.Folder
import com.example.model.FolderMember
import com.example.model.GroceryItem
import com.example.model.GroceryList
import com.example.model.ImportJob
import com.example.model.ImportStage
import com.example.model.Ingredient
import com.example.model.Recipe
import com.example.model.RecipeUserState
import com.example.model.SharedRecipeSnapshot
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.util.RecipeMath
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ImportUiState(
    val sourceUrl: String = "",
    val rawCaption: String = "",
    val detectedPlatform: String = "website",
    val isExtracting: Boolean = false,
    val stage: ImportStage = ImportStage.READING_SOURCE,
    val draft: ExtractedRecipeDraft? = null,
    val warningMessage: String? = null,
    val errorMessage: String? = null,
    val isSaving: Boolean = false,
    val lastJobId: String = ""
)

class SimmerViewModel(
    private val currentUserId: String,
    private val recipeRepo: RecipeRepository,
    private val folderRepo: FolderRepository,
    private val groceryUserRepo: GroceryAndUserRepository,
    private val webFetcher: WebContentFetcher = WebContentFetcher(),
    private val aiExtractor: RecipeAiExtractor = RecipeAiExtractor()
) : ViewModel() {

    private companion object {
        const val TAG = "SimmerVM"
        const val STOP_TIMEOUT_MS = 5000L
    }

    private fun unwrapFirestoreError(error: Throwable, fallbackMsg: String): UiState.Error {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, fallbackMsg, rootError)
        return UiState.Error(rootError.localizedMessage ?: fallbackMsg)
    }

    val userProfile: StateFlow<UserProfile?> = groceryUserRepo.observeUserProfile(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing profile", firestoreError ?: error)
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    val recipesState: StateFlow<UiState<List<Recipe>>> = recipeRepo.observeRecipes(currentUserId)
        .map<List<Recipe>, UiState<List<Recipe>>> { UiState.Success(it) }
        .catch { emit(unwrapFirestoreError(it, "Failed to load recipes")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val recipeStates: StateFlow<Map<String, RecipeUserState>> = recipeRepo.observeRecipeStates(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing recipe states", firestoreError ?: error)
            emit(emptyMap())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyMap())

    val foldersState: StateFlow<UiState<List<Folder>>> = folderRepo.observeFolders(currentUserId)
        .map<List<Folder>, UiState<List<Folder>>> { UiState.Success(it) }
        .catch { emit(unwrapFirestoreError(it, "Failed to load folders")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val groceryListsState: StateFlow<UiState<List<GroceryList>>> = groceryUserRepo.observeGroceryLists(currentUserId)
        .map<List<GroceryList>, UiState<List<GroceryList>>> { UiState.Success(it) }
        .catch { emit(unwrapFirestoreError(it, "Failed to load grocery lists")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    private val _selectedGroceryListId = MutableStateFlow<String?>(null)
    val selectedGroceryListId: StateFlow<String?> = combine(
        _selectedGroceryListId,
        groceryListsState
    ) { selected, state ->
        val lists = (state as? UiState.Success)?.data.orEmpty()
        when {
            selected != null && lists.any { it.id == selected } -> selected
            else -> lists.firstOrNull()?.id
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val activeGroceryItems: StateFlow<List<GroceryItem>> = selectedGroceryListId
        .flatMapLatest { listId ->
            if (listId.isNullOrBlank()) flowOf(emptyList())
            else groceryUserRepo.observeGroceryItems(listId, currentUserId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    emit(emptyList())
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    private val _selectedFolderId = MutableStateFlow<String?>(null)
    @OptIn(ExperimentalCoroutinesApi::class)
    val activeFolderMembers: StateFlow<List<FolderMember>> = _selectedFolderId
        .flatMapLatest { folderId ->
            if (folderId.isNullOrBlank()) flowOf(emptyList())
            else folderRepo.observeFolderMembers(folderId, currentUserId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    emit(emptyList())
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    private val _importState = MutableStateFlow(ImportUiState())
    val importState: StateFlow<ImportUiState> = _importState.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _sharedRecipePreview = MutableStateFlow<SharedRecipeSnapshot?>(null)
    val sharedRecipePreview: StateFlow<SharedRecipeSnapshot?> = _sharedRecipePreview.asStateFlow()

    private var ensuredBootstrap = false

    init {
        viewModelScope.launch {
            val user = Firebase.auth.currentUser
            if (user != null && user.uid == currentUserId && !ensuredBootstrap) {
                ensuredBootstrap = true
                groceryUserRepo.ensureUserProfile(user)
            }
        }
        // Automatically ensure at least one grocery list exists once lists load
        viewModelScope.launch {
            groceryListsState.collect { state ->
                if (state is UiState.Success && state.data.isEmpty()) {
                    groceryUserRepo.createGroceryList("Weekly Groceries")
                }
            }
        }
        // Keep recipe viewerUids/editorUids synced when shared folder members change
        viewModelScope.launch {
            combine(recipesState, foldersState) { recState, foldState ->
                val recipes = (recState as? UiState.Success)?.data.orEmpty()
                val folders = (foldState as? UiState.Success)?.data.orEmpty()
                recipes to folders
            }.collect { (recipes, folders) ->
                if (recipes.isNotEmpty() && folders.any { it.shared }) {
                    folderRepo.syncOwnedRecipesWithSharedFolders(recipes, folders)
                }
            }
        }
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(message: String) {
        _snackbarMessage.value = message
    }

    fun selectGroceryList(listId: String) {
        _selectedGroceryListId.value = listId
    }

    fun observeMembersForFolder(folderId: String) {
        _selectedFolderId.value = folderId
    }

    // --- IMPORT WORKFLOW ---

    fun prefillImport(url: String, caption: String) {
        val cleanUrl = url.trim()
        _importState.value = _importState.value.copy(
            sourceUrl = cleanUrl,
            rawCaption = caption,
            detectedPlatform = RecipeMath.detectPlatform(cleanUrl),
            errorMessage = null,
            warningMessage = null
        )
    }

    fun updateImportUrl(url: String) {
        _importState.value = _importState.value.copy(
            sourceUrl = url,
            detectedPlatform = RecipeMath.detectPlatform(url),
            errorMessage = null
        )
    }

    fun updateImportCaption(caption: String) {
        _importState.value = _importState.value.copy(
            rawCaption = caption,
            errorMessage = null
        )
    }

    fun startManualDraft(existingRecipe: Recipe? = null) {
        val draft = if (existingRecipe != null) {
            ExtractedRecipeDraft(
                title = existingRecipe.title,
                description = existingRecipe.description,
                imageUrl = existingRecipe.imageUrl,
                sourceUrl = existingRecipe.sourceUrl,
                sourcePlatform = existingRecipe.sourcePlatform,
                creator = existingRecipe.creator,
                prepTimeMinutes = existingRecipe.prepTimeMinutes,
                cookTimeMinutes = existingRecipe.cookTimeMinutes,
                totalTimeMinutes = existingRecipe.totalTimeMinutes,
                servings = existingRecipe.servings,
                difficulty = existingRecipe.difficulty,
                cookingTemperature = existingRecipe.cookingTemperature,
                nutritionSummary = existingRecipe.nutritionSummary,
                ingredients = existingRecipe.ingredients,
                instructions = existingRecipe.instructions,
                categories = existingRecipe.categories,
                tags = existingRecipe.tags
            )
        } else {
            ExtractedRecipeDraft(
                sourcePlatform = "manual",
                servings = 2,
                ingredients = listOf(Ingredient(name = "", quantitySpecified = false)),
                instructions = listOf("")
            )
        }
        _importState.value = ImportUiState(
            sourceUrl = existingRecipe?.sourceUrl.orEmpty(),
            detectedPlatform = existingRecipe?.sourcePlatform ?: "manual",
            draft = draft
        )
    }

    fun clearImportDraft() {
        _importState.value = ImportUiState()
    }

    fun updateDraft(transform: (ExtractedRecipeDraft) -> ExtractedRecipeDraft) {
        val current = _importState.value.draft ?: return
        _importState.value = _importState.value.copy(draft = transform(current))
    }

    fun runAiImport(
        images: List<Bitmap> = emptyList(),
        mediaBytes: ByteArray? = null,
        mediaMimeType: String? = null
    ) {
        val state = _importState.value
        val url = state.sourceUrl.trim()
        val caption = state.rawCaption.trim()

        if (url.isBlank() && caption.isBlank() && images.isEmpty() && mediaBytes == null) {
            _importState.value = state.copy(
                errorMessage = "Please paste a recipe link, enter a caption/text, or attach a screenshot or video."
            )
            return
        }

        // Duplicate URL check warning (non-blocking)
        val existingRecipes = (recipesState.value as? UiState.Success)?.data.orEmpty()
        val duplicate = if (url.isNotBlank()) {
            existingRecipes.firstOrNull { it.sourceUrl.equals(url, ignoreCase = true) }
        } else null

        viewModelScope.launch {
            _importState.value = _importState.value.copy(
                isExtracting = true,
                stage = ImportStage.READING_SOURCE,
                errorMessage = null,
                warningMessage = if (duplicate != null) "Note: You already saved \"${duplicate.title}\" from this link." else null
            )

            val platform = when {
                url.isNotBlank() -> RecipeMath.detectPlatform(url)
                images.isNotEmpty() -> "screenshot"
                else -> "manual"
            }

            var jobId = state.lastJobId
            recipeRepo.saveImportJob(
                ImportJob(
                    id = jobId,
                    userId = currentUserId,
                    sourceUrl = url,
                    sourcePlatform = platform,
                    rawCaption = caption,
                    status = "extracting"
                )
            ).onSuccess { jobId = it }

            var fetchedTitle = ""
            var fetchedDesc = ""
            var fetchedCreator = ""
            var fetchedImage = ""
            var jsonLd = ""
            var snippet = ""
            var fetchWarning: String? = null

            if (url.isNotBlank()) {
                _importState.value = _importState.value.copy(stage = ImportStage.EXTRACTING_INFO)
                val meta = webFetcher.fetchMetadata(url)
                fetchedTitle = meta.title
                fetchedDesc = meta.description
                fetchedCreator = meta.creator
                fetchedImage = meta.imageUrl
                jsonLd = meta.structuredJsonLd
                snippet = meta.pageTextSnippet
                fetchWarning = meta.warningMessage
            } else {
                _importState.value = _importState.value.copy(stage = ImportStage.EXTRACTING_INFO)
            }

            // Check if there is truly no extractable signal at all (e.g. blocked social link with no caption/media)
            val hasTextSignal = caption.isNotBlank() ||
                jsonLd.isNotBlank() ||
                fetchedDesc.length > 15 ||
                snippet.length > 80 ||
                images.isNotEmpty() ||
                mediaBytes != null

            if (!hasTextSignal && fetchWarning != null) {
                recipeRepo.saveImportJob(
                    ImportJob(
                        id = jobId,
                        userId = currentUserId,
                        sourceUrl = url,
                        sourcePlatform = platform,
                        rawCaption = caption,
                        status = "failed",
                        errorMessage = fetchWarning
                    )
                )
                _importState.value = _importState.value.copy(
                    isExtracting = false,
                    lastJobId = jobId,
                    errorMessage = fetchWarning
                )
                return@launch
            }

            val result = aiExtractor.extractRecipe(
                sourceUrl = url,
                sourcePlatform = platform,
                fetchedTitle = fetchedTitle,
                fetchedDescription = fetchedDesc,
                fetchedCreator = fetchedCreator,
                fetchedImageUrl = fetchedImage,
                structuredJsonLd = jsonLd,
                pageTextSnippet = snippet,
                userCaptionOrText = caption,
                images = images,
                mediaBytes = mediaBytes,
                mediaMimeType = mediaMimeType,
                onStageChange = { stage ->
                    _importState.value = _importState.value.copy(stage = stage)
                }
            )

            result.fold(
                onSuccess = { draft ->
                    val missingWarning = buildList {
                        fetchWarning?.let { add(it) }
                        if ("recipe_content_unavailable" in draft.missingFields ||
                            (draft.ingredients.isEmpty() && draft.instructions.isEmpty())
                        ) {
                            add("Limited recipe details were found. Please review and add any missing ingredients or steps.")
                        } else if (draft.missingFields.isNotEmpty()) {
                            add("Missing or unspecified: ${draft.missingFields.joinToString(", ")}. Review before saving.")
                        }
                        if (duplicate != null) {
                            add("Duplicate source detected: already saved as \"${duplicate.title}\".")
                        }
                    }.joinToString("\n").takeIf { it.isNotBlank() }

                    recipeRepo.saveImportJob(
                        ImportJob(
                            id = jobId,
                            userId = currentUserId,
                            sourceUrl = url,
                            sourcePlatform = platform,
                            rawCaption = caption,
                            status = "review",
                            extractedTitle = draft.title
                        )
                    )

                    _importState.value = _importState.value.copy(
                        isExtracting = false,
                        draft = draft,
                        lastJobId = jobId,
                        warningMessage = missingWarning,
                        errorMessage = null
                    )
                },
                onFailure = { err ->
                    val msg = err.localizedMessage ?: "AI extraction failed. Your link and text are preserved—please retry or enter manually."
                    recipeRepo.saveImportJob(
                        ImportJob(
                            id = jobId,
                            userId = currentUserId,
                            sourceUrl = url,
                            sourcePlatform = platform,
                            rawCaption = caption,
                            status = "failed",
                            errorMessage = msg
                        )
                    )
                    _importState.value = _importState.value.copy(
                        isExtracting = false,
                        lastJobId = jobId,
                        errorMessage = msg
                    )
                }
            )
        }
    }

    fun saveDraftAsRecipe(
        folderIds: List<String>,
        editingRecipeId: String? = null,
        onSaved: (String) -> Unit
    ) {
        val draft = _importState.value.draft ?: return
        val folders = (foldersState.value as? UiState.Success)?.data.orEmpty()
        val existingRecipes = (recipesState.value as? UiState.Success)?.data.orEmpty()
        val existing = editingRecipeId?.let { id -> existingRecipes.firstOrNull { it.id == id } }

        viewModelScope.launch {
            _importState.value = _importState.value.copy(isSaving = true, errorMessage = null)
            val cleanIngredients = draft.ingredients.filter { it.name.isNotBlank() }
            val cleanInstructions = draft.instructions.map { it.trim() }.filter { it.isNotBlank() }

            if (existing == null) {
                val newRecipe = Recipe(
                    ownerId = currentUserId,
                    title = draft.title.trim().ifBlank { "Untitled Recipe" },
                    description = draft.description.trim(),
                    imageUrl = draft.imageUrl.trim(),
                    sourceUrl = draft.sourceUrl.trim(),
                    sourcePlatform = draft.sourcePlatform.ifBlank { "manual" },
                    creator = draft.creator.trim(),
                    prepTimeMinutes = draft.prepTimeMinutes,
                    cookTimeMinutes = draft.cookTimeMinutes,
                    totalTimeMinutes = if (draft.totalTimeMinutes > 0) draft.totalTimeMinutes else (draft.prepTimeMinutes + draft.cookTimeMinutes),
                    servings = draft.servings.coerceIn(1, 100),
                    difficulty = draft.difficulty,
                    cookingTemperature = draft.cookingTemperature,
                    nutritionSummary = draft.nutritionSummary,
                    ingredients = cleanIngredients,
                    instructions = cleanInstructions,
                    categories = draft.categories,
                    tags = draft.tags,
                    folderIds = folderIds
                )
                recipeRepo.saveNewRecipe(newRecipe, folders).fold(
                    onSuccess = { newId ->
                        if (_importState.value.lastJobId.isNotBlank()) {
                            recipeRepo.saveImportJob(
                                ImportJob(
                                    id = _importState.value.lastJobId,
                                    userId = currentUserId,
                                    sourceUrl = draft.sourceUrl,
                                    sourcePlatform = draft.sourcePlatform,
                                    rawCaption = _importState.value.rawCaption,
                                    status = "saved",
                                    extractedTitle = newRecipe.title
                                )
                            )
                        }
                        _importState.value = ImportUiState()
                        _snackbarMessage.value = "Saved \"${newRecipe.title}\""
                        onSaved(newId)
                    },
                    onFailure = { e ->
                        _importState.value = _importState.value.copy(
                            isSaving = false,
                            errorMessage = e.localizedMessage ?: "Failed to save recipe"
                        )
                    }
                )
            } else {
                val updated = existing.copy(
                    title = draft.title.trim().ifBlank { existing.title },
                    description = draft.description.trim(),
                    imageUrl = draft.imageUrl.trim(),
                    sourceUrl = draft.sourceUrl.trim(),
                    sourcePlatform = draft.sourcePlatform.ifBlank { existing.sourcePlatform },
                    creator = draft.creator.trim(),
                    prepTimeMinutes = draft.prepTimeMinutes,
                    cookTimeMinutes = draft.cookTimeMinutes,
                    totalTimeMinutes = if (draft.totalTimeMinutes > 0) draft.totalTimeMinutes else (draft.prepTimeMinutes + draft.cookTimeMinutes),
                    servings = draft.servings.coerceIn(1, 100),
                    difficulty = draft.difficulty,
                    cookingTemperature = draft.cookingTemperature,
                    nutritionSummary = draft.nutritionSummary,
                    ingredients = cleanIngredients,
                    instructions = cleanInstructions,
                    categories = draft.categories,
                    tags = draft.tags,
                    folderIds = if (existing.ownerId == currentUserId) folderIds else existing.folderIds
                )
                recipeRepo.updateRecipe(updated, folders, isOwner = existing.ownerId == currentUserId).fold(
                    onSuccess = {
                        _importState.value = ImportUiState()
                        _snackbarMessage.value = "Updated \"${updated.title}\""
                        onSaved(updated.id)
                    },
                    onFailure = { e ->
                        _importState.value = _importState.value.copy(
                            isSaving = false,
                            errorMessage = e.localizedMessage ?: "Failed to update recipe"
                        )
                    }
                )
            }
        }
    }

    // --- RECIPE ACTIONS ---

    fun toggleFavorite(recipeId: String) {
        val currentState = recipeStates.value[recipeId]
        val newFav = !(currentState?.favorite ?: false)
        viewModelScope.launch {
            recipeRepo.toggleFavorite(currentUserId, recipeId, currentState, newFav)
                .onFailure { _snackbarMessage.value = "Could not update favorite" }
        }
    }

    fun recordViewed(recipeId: String) {
        val currentState = recipeStates.value[recipeId]
        viewModelScope.launch {
            recipeRepo.recordRecipeViewed(currentUserId, recipeId, currentState)
        }
    }

    fun toggleIngredientChecked(recipeId: String, index: Int) {
        val currentState = recipeStates.value[recipeId]
        val current = currentState?.checkedIngredients.orEmpty().toMutableList()
        if (index in current) current.remove(index) else current.add(index)
        viewModelScope.launch {
            recipeRepo.updateCookingProgress(
                currentUserId,
                recipeId,
                currentState,
                checkedIngredients = current,
                completedSteps = currentState?.completedSteps.orEmpty()
            )
        }
    }

    fun toggleStepCompleted(recipeId: String, index: Int) {
        val currentState = recipeStates.value[recipeId]
        val current = currentState?.completedSteps.orEmpty().toMutableList()
        if (index in current) current.remove(index) else current.add(index)
        viewModelScope.launch {
            recipeRepo.updateCookingProgress(
                currentUserId,
                recipeId,
                currentState,
                checkedIngredients = currentState?.checkedIngredients.orEmpty(),
                completedSteps = current
            )
        }
    }

    fun resetCookingProgress(recipeId: String) {
        val currentState = recipeStates.value[recipeId]
        viewModelScope.launch {
            recipeRepo.updateCookingProgress(
                currentUserId,
                recipeId,
                currentState,
                checkedIngredients = emptyList(),
                completedSteps = emptyList()
            )
            _snackbarMessage.value = "Cooking progress reset"
        }
    }

    fun deleteRecipe(recipeId: String, onDeleted: () -> Unit) {
        viewModelScope.launch {
            recipeRepo.deleteRecipe(recipeId).fold(
                onSuccess = {
                    _snackbarMessage.value = "Recipe deleted"
                    onDeleted()
                },
                onFailure = { _snackbarMessage.value = it.localizedMessage ?: "Failed to delete recipe" }
            )
        }
    }

    fun shareRecipeLink(recipe: Recipe, onShareReady: (String) -> Unit) {
        viewModelScope.launch {
            recipeRepo.createSharedRecipeSnapshot(recipe).fold(
                onSuccess = { shareId ->
                    onShareReady("simmer://recipe/$shareId")
                },
                onFailure = {
                    _snackbarMessage.value = it.localizedMessage ?: "Failed to generate share link"
                }
            )
        }
    }

    fun loadSharedRecipe(shareId: String) {
        viewModelScope.launch {
            recipeRepo.fetchSharedRecipe(shareId).fold(
                onSuccess = { _sharedRecipePreview.value = it },
                onFailure = { _snackbarMessage.value = it.localizedMessage ?: "Shared recipe not found" }
            )
        }
    }

    fun dismissSharedRecipePreview() {
        _sharedRecipePreview.value = null
    }

    fun saveSharedRecipeToMyLibrary(snapshot: SharedRecipeSnapshot) {
        val folders = (foldersState.value as? UiState.Success)?.data.orEmpty()
        viewModelScope.launch {
            val copy = Recipe(
                ownerId = currentUserId,
                title = snapshot.title,
                description = snapshot.description,
                imageUrl = snapshot.imageUrl,
                sourceUrl = snapshot.sourceUrl,
                sourcePlatform = snapshot.sourcePlatform,
                creator = snapshot.creator,
                prepTimeMinutes = snapshot.prepTimeMinutes,
                cookTimeMinutes = snapshot.cookTimeMinutes,
                totalTimeMinutes = snapshot.totalTimeMinutes,
                servings = snapshot.servings,
                difficulty = snapshot.difficulty,
                cookingTemperature = snapshot.cookingTemperature,
                nutritionSummary = snapshot.nutritionSummary,
                ingredients = snapshot.ingredients,
                instructions = snapshot.instructions,
                categories = snapshot.categories,
                tags = snapshot.tags
            )
            recipeRepo.saveNewRecipe(copy, folders).fold(
                onSuccess = {
                    _sharedRecipePreview.value = null
                    _snackbarMessage.value = "Saved \"${snapshot.title}\" to your library"
                },
                onFailure = { _snackbarMessage.value = it.localizedMessage ?: "Failed to save recipe" }
            )
        }
    }

    // --- FOLDERS ---

    fun createFolder(name: String, description: String, coverImageUrl: String) {
        val profile = userProfile.value
        val displayName = profile?.name ?: Firebase.auth.currentUser?.displayName ?: "Chef"
        val avatar = profile?.avatarUrl ?: Firebase.auth.currentUser?.photoUrl?.toString().orEmpty()
        viewModelScope.launch {
            folderRepo.createFolder(name, description, coverImageUrl, displayName, avatar).fold(
                onSuccess = { _snackbarMessage.value = "Folder \"$name\" created" },
                onFailure = { _snackbarMessage.value = it.localizedMessage ?: "Could not create folder" }
            )
        }
    }

    fun updateFolder(folderId: String, name: String, description: String, coverImageUrl: String) {
        viewModelScope.launch {
            folderRepo.updateFolder(folderId, name, description, coverImageUrl).fold(
                onSuccess = { _snackbarMessage.value = "Folder updated" },
                onFailure = { _snackbarMessage.value = it.localizedMessage ?: "Failed to update folder" }
            )
        }
    }

    fun deleteFolder(folderId: String, onDeleted: () -> Unit) {
        val recipes = (recipesState.value as? UiState.Success)?.data.orEmpty().filter { folderId in it.folderIds }
        val folders = (foldersState.value as? UiState.Success)?.data.orEmpty()
        viewModelScope.launch {
            folderRepo.deleteFolder(folderId, recipes, folders).fold(
                onSuccess = {
                    _snackbarMessage.value = "Folder deleted (recipes kept in library)"
                    onDeleted()
                },
                onFailure = { _snackbarMessage.value = it.localizedMessage ?: "Failed to delete folder" }
            )
        }
    }

    fun addRecipesToFolder(recipeIds: List<String>, folder: Folder) {
        val recipes = (recipesState.value as? UiState.Success)?.data.orEmpty().filter { it.id in recipeIds }
        val folders = (foldersState.value as? UiState.Success)?.data.orEmpty()
        viewModelScope.launch {
            folderRepo.assignRecipesToFolder(recipes, folder, folders).fold(
                onSuccess = { _snackbarMessage.value = "Added to \"${folder.name}\"" },
                onFailure = { _snackbarMessage.value = it.localizedMessage ?: "Could not add recipes" }
            )
        }
    }

    fun removeRecipeFromFolder(recipe: Recipe, folderId: String) {
        val folders = (foldersState.value as? UiState.Success)?.data.orEmpty()
        viewModelScope.launch {
            folderRepo.removeRecipeFromFolder(recipe, folderId, folders).fold(
                onSuccess = { _snackbarMessage.value = "Removed from folder" },
                onFailure = { _snackbarMessage.value = it.localizedMessage ?: "Could not remove recipe" }
            )
        }
    }

    fun moveRecipeBetweenFolders(recipe: Recipe, fromFolderId: String, toFolder: Folder) {
        val folders = (foldersState.value as? UiState.Success)?.data.orEmpty()
        viewModelScope.launch {
            folderRepo.moveRecipeBetweenFolders(recipe, fromFolderId, toFolder.id, folders).fold(
                onSuccess = { _snackbarMessage.value = "Moved to \"${toFolder.name}\"" },
                onFailure = { _snackbarMessage.value = it.localizedMessage ?: "Could not move recipe" }
            )
        }
    }

    fun createFolderInviteLink(folder: Folder, role: String, onInviteReady: (String) -> Unit) {
        val ownerName = userProfile.value?.name ?: Firebase.auth.currentUser?.displayName ?: "Chef"
        viewModelScope.launch {
            folderRepo.createFolderInvite(folder, ownerName, role).fold(
                onSuccess = { code -> onInviteReady(code) },
                onFailure = { _snackbarMessage.value = it.localizedMessage ?: "Failed to create invite" }
            )
        }
    }

    fun joinFolderByCode(codeOrLink: String) {
        val user = Firebase.auth.currentUser ?: return
        val cleanCode = codeOrLink.trim().substringAfterLast("/").substringAfterLast("invite/")
        viewModelScope.launch {
            folderRepo.joinFolderByInvite(cleanCode, user).fold(
                onSuccess = { folder ->
                    _snackbarMessage.value = "Joined folder \"${folder.name}\""
                },
                onFailure = { _snackbarMessage.value = it.localizedMessage ?: "Could not join folder" }
            )
        }
    }

    fun updateFolderMemberRole(folder: Folder, memberId: String, role: String) {
        viewModelScope.launch {
            folderRepo.updateMemberRole(folder, memberId, role).fold(
                onSuccess = { _snackbarMessage.value = "Updated member role to $role" },
                onFailure = { _snackbarMessage.value = it.localizedMessage ?: "Failed to update role" }
            )
        }
    }

    fun removeFolderMember(folder: Folder, memberId: String) {
        viewModelScope.launch {
            folderRepo.removeFolderMember(folder, memberId).fold(
                onSuccess = { _snackbarMessage.value = "Member removed" },
                onFailure = { _snackbarMessage.value = it.localizedMessage ?: "Failed to remove member" }
            )
        }
    }

    fun leaveFolder(folder: Folder, onLeft: () -> Unit) {
        viewModelScope.launch {
            folderRepo.leaveFolder(folder).fold(
                onSuccess = {
                    _snackbarMessage.value = "Left \"${folder.name}\""
                    onLeft()
                },
                onFailure = { _snackbarMessage.value = it.localizedMessage ?: "Failed to leave folder" }
            )
        }
    }

    // --- GROCERY LISTS ---

    fun createGroceryList(name: String) {
        viewModelScope.launch {
            groceryUserRepo.createGroceryList(name).fold(
                onSuccess = { id ->
                    _selectedGroceryListId.value = id
                    _snackbarMessage.value = "Created list \"$name\""
                },
                onFailure = { _snackbarMessage.value = it.localizedMessage ?: "Could not create list" }
            )
        }
    }

    fun renameGroceryList(listId: String, name: String) {
        viewModelScope.launch {
            groceryUserRepo.renameGroceryList(listId, name).fold(
                onSuccess = { _snackbarMessage.value = "List renamed" },
                onFailure = { _snackbarMessage.value = it.localizedMessage ?: "Could not rename list" }
            )
        }
    }

    fun addIngredientsToGroceryList(recipe: Recipe, scaleFactor: Double, measurementSystem: String) {
        val lists = (groceryListsState.value as? UiState.Success)?.data.orEmpty()
        val targetList = lists.firstOrNull { it.id == selectedGroceryListId.value } ?: lists.firstOrNull()
        if (targetList == null) {
            _snackbarMessage.value = "Please wait for your grocery list to initialize"
            return
        }
        val scaledIngredients = recipe.ingredients.map { ing ->
            if (ing.quantitySpecified && ing.quantity != null) {
                ing.copy(quantity = ing.quantity * scaleFactor)
            } else ing
        }
        viewModelScope.launch {
            groceryUserRepo.addIngredientsToGroceryList(
                list = targetList,
                recipeTitle = recipe.title,
                ingredients = scaledIngredients,
                existingItems = activeGroceryItems.value
            ).fold(
                onSuccess = { count ->
                    _snackbarMessage.value = "Added $count ingredients to ${targetList.name}"
                },
                onFailure = { _snackbarMessage.value = it.localizedMessage ?: "Failed to add ingredients" }
            )
        }
    }

    fun addCustomGroceryItem(name: String, quantity: Double?, unit: String, category: String) {
        val lists = (groceryListsState.value as? UiState.Success)?.data.orEmpty()
        val targetList = lists.firstOrNull { it.id == selectedGroceryListId.value } ?: lists.firstOrNull() ?: return
        viewModelScope.launch {
            groceryUserRepo.addCustomGroceryItem(targetList, name, quantity, unit, category)
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Could not add item" }
        }
    }

    fun toggleGroceryItem(item: GroceryItem) {
        val listId = selectedGroceryListId.value ?: item.listId
        viewModelScope.launch {
            groceryUserRepo.toggleGroceryItem(listId, item.id, !item.completed)
        }
    }

    fun updateGroceryItem(item: GroceryItem, name: String, quantity: Double?, unit: String, category: String) {
        val listId = selectedGroceryListId.value ?: item.listId
        viewModelScope.launch {
            groceryUserRepo.updateGroceryItem(listId, item.id, name, quantity, unit, category)
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Could not update item" }
        }
    }

    fun deleteGroceryItem(item: GroceryItem) {
        val listId = selectedGroceryListId.value ?: item.listId
        viewModelScope.launch {
            groceryUserRepo.deleteGroceryItem(listId, item.id)
        }
    }

    fun clearCompletedGroceryItems() {
        val listId = selectedGroceryListId.value ?: return
        viewModelScope.launch {
            groceryUserRepo.clearCompletedGroceryItems(listId, activeGroceryItems.value)
                .onSuccess { _snackbarMessage.value = "Cleared completed items" }
        }
    }

    fun createGroceryInvite(list: GroceryList, onCodeReady: (String) -> Unit) {
        val ownerName = userProfile.value?.name ?: Firebase.auth.currentUser?.displayName ?: "Chef"
        viewModelScope.launch {
            groceryUserRepo.createGroceryInvite(list, ownerName).fold(
                onSuccess = { onCodeReady(it) },
                onFailure = { _snackbarMessage.value = it.localizedMessage ?: "Failed to create invite" }
            )
        }
    }

    fun joinGroceryListByCode(codeOrLink: String) {
        val clean = codeOrLink.trim().substringAfterLast("/").substringAfterLast("grocery/")
        viewModelScope.launch {
            groceryUserRepo.joinGroceryByInvite(clean).fold(
                onSuccess = { list ->
                    _selectedGroceryListId.value = list.id
                    _snackbarMessage.value = "Joined grocery list \"${list.name}\""
                },
                onFailure = { _snackbarMessage.value = it.localizedMessage ?: "Could not join grocery list" }
            )
        }
    }

    // --- SEARCH & PROFILE ---

    fun recordSearchQuery(query: String) {
        val current = userProfile.value?.recentSearches.orEmpty()
        viewModelScope.launch {
            groceryUserRepo.saveRecentSearch(currentUserId, current, query)
        }
    }

    fun clearRecentSearches() {
        viewModelScope.launch {
            groceryUserRepo.clearRecentSearches(currentUserId)
        }
    }

    fun updateProfileSettings(
        name: String,
        avatarUrl: String,
        measurementSystem: String,
        themeMode: String,
        language: String,
        notificationsEnabled: Boolean
    ) {
        viewModelScope.launch {
            groceryUserRepo.updateUserProfile(
                currentUserId,
                name,
                avatarUrl,
                measurementSystem,
                themeMode,
                language,
                notificationsEnabled
            ).fold(
                onSuccess = { _snackbarMessage.value = "Settings saved" },
                onFailure = { _snackbarMessage.value = it.localizedMessage ?: "Failed to save settings" }
            )
        }
    }

    fun exportRecipesText(): String {
        val recipes = (recipesState.value as? UiState.Success)?.data.orEmpty()
        if (recipes.isEmpty()) return "No recipes saved in Simmer yet."
        return buildString {
            appendLine("# Simmer Cookbook Export (${recipes.size} recipes)")
            appendLine()
            recipes.forEach { r ->
                appendLine("## ${r.title}")
                if (r.description.isNotBlank()) appendLine(r.description)
                appendLine("Servings: ${r.servings} | Prep: ${RecipeMath.formatDuration(r.prepTimeMinutes)} | Cook: ${RecipeMath.formatDuration(r.cookTimeMinutes)}")
                if (r.sourceUrl.isNotBlank()) appendLine("Source: ${r.sourceUrl}")
                appendLine("### Ingredients")
                r.ingredients.forEach { ing ->
                    val qtyPrefix = if (ing.quantitySpecified && ing.quantity != null) {
                        listOf(RecipeMath.formatQuantity(ing.quantity), ing.unit).filter { it.isNotBlank() }.joinToString(" ")
                    } else ""
                    appendLine("- ${if (qtyPrefix.isNotBlank()) "$qtyPrefix " else ""}${ing.name}${if (!ing.quantitySpecified) " (quantity unspecified)" else ""}")
                }
                appendLine("### Instructions")
                r.instructions.forEachIndexed { idx, step ->
                    appendLine("${idx + 1}. $step")
                }
                appendLine()
            }
        }
    }

    fun deleteAccount(onComplete: () -> Unit) {
        viewModelScope.launch {
            val recipes = (recipesState.value as? UiState.Success)?.data.orEmpty()
            recipes.filter { it.ownerId == currentUserId }.forEach { recipeRepo.deleteRecipe(it.id) }
            groceryUserRepo.deleteUserData(currentUserId)
            onComplete()
        }
    }
}
