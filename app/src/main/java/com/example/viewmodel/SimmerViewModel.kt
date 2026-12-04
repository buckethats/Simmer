package com.example.viewmodel

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.ExtractionSourceMode
import com.example.ai.RecipeAiExtractor
import com.example.ai.RecipeExtractionRequest
import com.example.ai.RecipeExtractor
import com.example.ai.SamplePlaceholderRecipes
import com.example.data.FolderRepository
import com.example.data.GroceryAndUserRepository
import com.example.data.RecipeRepository
import com.example.data.WebContentFetcher
import com.example.model.ExtractedRecipeDraft
import com.example.model.Folder
import com.example.model.GroceryItem
import com.example.model.GroceryList
import com.example.model.ImportJob
import com.example.model.ImportStage
import com.example.model.Ingredient
import com.example.model.Recipe
import com.example.model.RecipeUserState
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.util.RecipeMath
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
    private val recipeRepo: RecipeRepository,
    private val folderRepo: FolderRepository,
    private val groceryUserRepo: GroceryAndUserRepository,
    private val webFetcher: WebContentFetcher = WebContentFetcher(),
    private val aiExtractor: RecipeExtractor = RecipeAiExtractor()
) : ViewModel() {

    private companion object {
        const val TAG = "SimmerVM"
        const val STOP_TIMEOUT_MS = 5000L
    }

    private fun handleError(error: Throwable, fallbackMsg: String): UiState.Error {
        if (error is CancellationException) throw error
        Log.w(TAG, fallbackMsg, error)
        return UiState.Error(error.localizedMessage ?: fallbackMsg)
    }

    val userProfile: StateFlow<UserProfile?> = groceryUserRepo.observeUserProfile()
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing profile", error)
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    val recipesState: StateFlow<UiState<List<Recipe>>> = recipeRepo.observeRecipes()
        .map<List<Recipe>, UiState<List<Recipe>>> { UiState.Success(it) }
        .catch { emit(handleError(it, "Failed to load recipes")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val recipeStates: StateFlow<Map<String, RecipeUserState>> = recipeRepo.observeRecipeStates()
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing recipe states", error)
            emit(emptyMap())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyMap())

    val foldersState: StateFlow<UiState<List<Folder>>> = folderRepo.observeFolders()
        .map<List<Folder>, UiState<List<Folder>>> { UiState.Success(it) }
        .catch { emit(handleError(it, "Failed to load folders")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val groceryListsState: StateFlow<UiState<List<GroceryList>>> = groceryUserRepo.observeGroceryLists()
        .map<List<GroceryList>, UiState<List<GroceryList>>> { UiState.Success(it) }
        .catch { emit(handleError(it, "Failed to load grocery lists")) }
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
            else groceryUserRepo.observeGroceryItems(listId)
                .catch { error ->
                    if (error is CancellationException) throw error
                    emit(emptyList())
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    private val _importState = MutableStateFlow(ImportUiState())
    val importState: StateFlow<ImportUiState> = _importState.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private var creatingDefaultList = false

    init {
        viewModelScope.launch {
            groceryUserRepo.ensureUserProfile()
        }
        viewModelScope.launch {
            groceryListsState.collect { state ->
                if (state is UiState.Success && state.data.isEmpty() && !creatingDefaultList) {
                    creatingDefaultList = true
                    groceryUserRepo.createGroceryList("Weekly Groceries")
                    creatingDefaultList = false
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

    fun startManualDraft(existingRecipe: Recipe? = null, preserveCurrentSource: Boolean = false) {
        val currentState = _importState.value
        val keptUrl = if (existingRecipe == null && preserveCurrentSource) currentState.sourceUrl.trim() else ""
        val keptPlatform = if (existingRecipe == null && preserveCurrentSource && keptUrl.isNotBlank()) {
            RecipeMath.detectPlatform(keptUrl)
        } else {
            "manual"
        }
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
                sourceUrl = keptUrl,
                sourcePlatform = keptPlatform,
                servings = 2,
                ingredients = listOf(Ingredient(name = "", quantitySpecified = false)),
                instructions = listOf("")
            )
        }
        _importState.value = ImportUiState(
            sourceUrl = existingRecipe?.sourceUrl.orEmpty().ifBlank { keptUrl },
            detectedPlatform = existingRecipe?.sourcePlatform ?: keptPlatform,
            draft = draft
        )
    }

    fun startSamplePlaceholderDraft() {
        val currentState = _importState.value
        val url = currentState.sourceUrl.trim()
        val platform = if (url.isNotBlank()) RecipeMath.detectPlatform(url) else "manual"
        _importState.value = ImportUiState(
            sourceUrl = url,
            rawCaption = currentState.rawCaption,
            detectedPlatform = platform,
            draft = SamplePlaceholderRecipes.buildDraft(
                sourceUrl = url,
                sourcePlatform = platform
            ),
            warningMessage = SamplePlaceholderRecipes.PLACEHOLDER_NOTICE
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
                request = RecipeExtractionRequest(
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
                    mediaMimeType = mediaMimeType
                ),
                onStageChange = { stage ->
                    _importState.value = _importState.value.copy(stage = stage)
                }
            )

            result.fold(
                onSuccess = { extraction ->
                    val draft = extraction.draft
                    val missingWarning = buildList {
                        extraction.noticeMessage?.let { add(it) }
                        if (extraction.mode == ExtractionSourceMode.CLOUD_AI) {
                            fetchWarning?.let { add(it) }
                        }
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
        val existingRecipes = (recipesState.value as? UiState.Success)?.data.orEmpty()
        val existing = editingRecipeId?.let { id -> existingRecipes.firstOrNull { it.id == id } }

        viewModelScope.launch {
            _importState.value = _importState.value.copy(isSaving = true, errorMessage = null)
            val cleanIngredients = draft.ingredients.filter { it.name.isNotBlank() }
            val cleanInstructions = draft.instructions.map { it.trim() }.filter { it.isNotBlank() }

            if (existing == null) {
                val newRecipe = Recipe(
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
                recipeRepo.saveNewRecipe(newRecipe).fold(
                    onSuccess = { newId ->
                        if (_importState.value.lastJobId.isNotBlank()) {
                            recipeRepo.saveImportJob(
                                ImportJob(
                                    id = _importState.value.lastJobId,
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
                    folderIds = folderIds
                )
                recipeRepo.updateRecipe(updated).fold(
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
            recipeRepo.toggleFavorite(recipeId, newFav)
                .onFailure { _snackbarMessage.value = "Could not update favorite" }
        }
    }

    fun recordViewed(recipeId: String) {
        viewModelScope.launch {
            recipeRepo.recordRecipeViewed(recipeId)
        }
    }

    fun toggleIngredientChecked(recipeId: String, index: Int) {
        val currentState = recipeStates.value[recipeId]
        val current = currentState?.checkedIngredients.orEmpty().toMutableList()
        if (index in current) current.remove(index) else current.add(index)
        viewModelScope.launch {
            recipeRepo.updateCookingProgress(
                recipeId = recipeId,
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
                recipeId = recipeId,
                checkedIngredients = currentState?.checkedIngredients.orEmpty(),
                completedSteps = current
            )
        }
    }

    fun resetCookingProgress(recipeId: String) {
        viewModelScope.launch {
            recipeRepo.updateCookingProgress(
                recipeId = recipeId,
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

    fun formatRecipeShareText(
        recipe: Recipe,
        servings: Int = recipe.servings,
        measurementSystem: String = userProfile.value?.measurementSystem ?: "metric"
    ): String {
        val baseServings = recipe.servings.coerceAtLeast(1)
        val scaleFactor = servings.coerceAtLeast(1).toDouble() / baseServings.toDouble()
        return buildString {
            appendLine(recipe.title)
            if (recipe.description.isNotBlank()) {
                appendLine(recipe.description)
            }
            appendLine("Servings: $servings | Prep: ${RecipeMath.formatDuration(recipe.prepTimeMinutes)} | Cook: ${RecipeMath.formatDuration(recipe.cookTimeMinutes)}")
            if (recipe.cookingTemperature.isNotBlank() && !recipe.cookingTemperature.equals("unspecified", ignoreCase = true)) {
                appendLine("Temperature: ${recipe.cookingTemperature}")
            }
            if (recipe.ingredients.isNotEmpty()) {
                appendLine()
                appendLine("Ingredients:")
                recipe.ingredients.forEach { ing ->
                    val (qtyPrefix, name) = RecipeMath.scaleAndConvertIngredient(ing, scaleFactor, measurementSystem)
                    val line = if (qtyPrefix.isNotBlank()) "$qtyPrefix $name" else name
                    appendLine("- $line")
                }
            }
            if (recipe.instructions.isNotEmpty()) {
                appendLine()
                appendLine("Instructions:")
                recipe.instructions.forEachIndexed { idx, step ->
                    appendLine("${idx + 1}. $step")
                }
            }
            if (recipe.sourceUrl.isNotBlank()) {
                appendLine()
                appendLine("Source: ${recipe.sourceUrl}")
            }
        }.trim()
    }

    // --- FOLDERS ---

    fun createFolder(name: String, description: String, coverImageUrl: String) {
        viewModelScope.launch {
            folderRepo.createFolder(name, description, coverImageUrl).fold(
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
        viewModelScope.launch {
            folderRepo.deleteFolder(folderId).fold(
                onSuccess = {
                    _snackbarMessage.value = "Folder deleted (recipes kept in library)"
                    onDeleted()
                },
                onFailure = { _snackbarMessage.value = it.localizedMessage ?: "Failed to delete folder" }
            )
        }
    }

    fun addRecipesToFolder(recipeIds: List<String>, folder: Folder) {
        viewModelScope.launch {
            folderRepo.assignRecipesToFolder(recipeIds, folder.id).fold(
                onSuccess = { _snackbarMessage.value = "Added to \"${folder.name}\"" },
                onFailure = { _snackbarMessage.value = it.localizedMessage ?: "Could not add recipes" }
            )
        }
    }

    fun removeRecipeFromFolder(recipe: Recipe, folderId: String) {
        viewModelScope.launch {
            folderRepo.removeRecipeFromFolder(recipe, folderId).fold(
                onSuccess = { _snackbarMessage.value = "Removed from folder" },
                onFailure = { _snackbarMessage.value = it.localizedMessage ?: "Could not remove recipe" }
            )
        }
    }

    fun moveRecipeBetweenFolders(recipe: Recipe, fromFolderId: String, toFolder: Folder) {
        viewModelScope.launch {
            folderRepo.moveRecipeBetweenFolders(recipe, fromFolderId, toFolder.id).fold(
                onSuccess = { _snackbarMessage.value = "Moved to \"${toFolder.name}\"" },
                onFailure = { _snackbarMessage.value = it.localizedMessage ?: "Could not move recipe" }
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
        viewModelScope.launch {
            groceryUserRepo.toggleGroceryItem(item.id, !item.completed)
        }
    }

    fun updateGroceryItem(item: GroceryItem, name: String, quantity: Double?, unit: String, category: String) {
        viewModelScope.launch {
            groceryUserRepo.updateGroceryItem(item.id, name, quantity, unit, category)
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Could not update item" }
        }
    }

    fun deleteGroceryItem(item: GroceryItem) {
        viewModelScope.launch {
            groceryUserRepo.deleteGroceryItem(item.id)
        }
    }

    fun clearCompletedGroceryItems() {
        val listId = selectedGroceryListId.value ?: return
        viewModelScope.launch {
            groceryUserRepo.clearCompletedGroceryItems(listId)
                .onSuccess { _snackbarMessage.value = "Cleared completed items" }
        }
    }

    // --- SEARCH & PROFILE ---

    fun recordSearchQuery(query: String) {
        val current = userProfile.value?.recentSearches.orEmpty()
        viewModelScope.launch {
            groceryUserRepo.saveRecentSearch(current, query)
        }
    }

    fun clearRecentSearches() {
        viewModelScope.launch {
            groceryUserRepo.clearRecentSearches()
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

    fun clearAllLocalData() {
        viewModelScope.launch {
            groceryUserRepo.clearAllLocalData().fold(
                onSuccess = {
                    _selectedGroceryListId.value = null
                    _importState.value = ImportUiState()
                    _snackbarMessage.value = "All local data cleared"
                },
                onFailure = {
                    _snackbarMessage.value = it.localizedMessage ?: "Failed to clear data"
                }
            )
        }
    }
}
