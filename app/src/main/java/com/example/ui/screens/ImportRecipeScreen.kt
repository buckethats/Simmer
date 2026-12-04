package com.example.ui.screens

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.model.ExtractedRecipeDraft
import com.example.model.Folder
import com.example.model.ImportStage
import com.example.model.Ingredient
import com.example.ui.components.SimmerRecipeImage
import com.example.util.RecipeMath
import com.example.viewmodel.ImportUiState
import kotlin.math.min

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ImportRecipeScreen(
    importState: ImportUiState,
    folders: List<Folder>,
    editingRecipeId: String?,
    initialSelectedFolderIds: List<String>,
    pendingSharedImageUri: Uri? = null,
    onConsumeSharedImageUri: () -> Unit = {},
    onBack: () -> Unit,
    onUrlChange: (String) -> Unit,
    onCaptionChange: (String) -> Unit,
    onStartAiImport: (List<Bitmap>, ByteArray?, String?) -> Unit,
    onStartManual: () -> Unit,
    onStartSamplePlaceholder: () -> Unit = {},
    onUpdateDraft: ((ExtractedRecipeDraft) -> ExtractedRecipeDraft) -> Unit,
    onSaveRecipe: (List<String>) -> Unit,
    onClearDraft: () -> Unit
) {
    val context = LocalContext.current
    val selectedImages = remember { mutableStateListOf<Bitmap>() }
    var selectedMediaBytes by remember { mutableStateOf<ByteArray?>(null) }
    var selectedMediaMime by remember { mutableStateOf<String?>(null) }
    var selectedMediaName by remember { mutableStateOf<String?>(null) }
    var mediaSizeWarning by remember { mutableStateOf<String?>(null) }
    var clipboardUrlHint by remember { mutableStateOf<String?>(null) }

    val selectedFolderIds = remember(editingRecipeId, initialSelectedFolderIds) {
        mutableStateListOf<String>().apply { addAll(initialSelectedFolderIds) }
    }

    // Check clipboard gently on screen open for a copied recipe URL
    LaunchedEffect(Unit) {
        if (importState.sourceUrl.isBlank() && importState.draft == null) {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clipText = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
            val found = RecipeMath.extractFirstUrl(clipText)
            if (!found.isNullOrBlank()) {
                clipboardUrlHint = found
            }
        }
    }

    LaunchedEffect(pendingSharedImageUri) {
        if (pendingSharedImageUri != null) {
            decodeScaledBitmap(context, pendingSharedImageUri)?.let { bmp ->
                if (selectedImages.size < 4) selectedImages.add(bmp)
            }
            onConsumeSharedImageUri()
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 4)
    ) { uris: List<Uri> ->
        uris.forEach { uri ->
            decodeScaledBitmap(context, uri)?.let { bmp ->
                if (selectedImages.size < 4) selectedImages.add(bmp)
            }
        }
    }

    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val mime = context.contentResolver.getType(uri) ?: "video/mp4"
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                if (bytes != null) {
                    if (bytes.size > 18 * 1024 * 1024) {
                        mediaSizeWarning = "Selected clip exceeds 18 MB limit. Trim it or paste the recipe caption instead."
                        selectedMediaBytes = null
                        selectedMediaMime = null
                        selectedMediaName = null
                    } else {
                        mediaSizeWarning = null
                        selectedMediaBytes = bytes
                        selectedMediaMime = mime
                        selectedMediaName = "Clip ready (${bytes.size / 1024} KB)"
                    }
                }
            } catch (e: Exception) {
                mediaSizeWarning = "Could not read selected file: ${e.localizedMessage}"
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                title = {
                    Text(
                        text = when {
                            editingRecipeId != null -> "Edit Recipe"
                            importState.draft != null -> "Review Recipe"
                            else -> "Import Recipe"
                        },
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                actions = {
                    if (importState.draft != null && editingRecipeId == null) {
                        TextButton(onClick = onClearDraft) {
                            Text("Start over")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        when {
            importState.isExtracting -> {
                ExtractionProgressContent(
                    stage = importState.stage,
                    platform = importState.detectedPlatform,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                )
            }

            importState.draft != null -> {
                RecipeReviewEditor(
                    draft = importState.draft,
                    warningMessage = importState.warningMessage,
                    errorMessage = importState.errorMessage,
                    isSaving = importState.isSaving,
                    folders = folders,
                    selectedFolderIds = selectedFolderIds,
                    onToggleFolder = { id ->
                        if (id in selectedFolderIds) selectedFolderIds.remove(id)
                        else selectedFolderIds.add(id)
                    },
                    onUpdateDraft = onUpdateDraft,
                    onSave = { onSaveRecipe(selectedFolderIds.toList()) },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                )
            }

            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Clipboard URL detection banner
                    if (!clipboardUrlHint.isNullOrBlank() && importState.sourceUrl.isBlank()) {
                        item {
                            Surface(
                                onClick = {
                                    onUrlChange(clipboardUrlHint!!)
                                    clipboardUrlHint = null
                                },
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.ContentPaste,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Link detected on clipboard",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        Text(
                                            text = clipboardUrlHint!!,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            maxLines = 1
                                        )
                                    }
                                    Text(
                                        text = "Use",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }

                    // Error recovery banner (never loses URL or caption!)
                    if (!importState.errorMessage.isNullOrBlank()) {
                        item {
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.WarningAmber,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                        Text(
                                            text = importState.errorMessage,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        TextButton(
                                            onClick = {
                                                onStartAiImport(
                                                    selectedImages.toList(),
                                                    selectedMediaBytes,
                                                    selectedMediaMime
                                                )
                                            }
                                        ) {
                                            Text("Retry extraction")
                                        }
                                        TextButton(onClick = onStartManual) {
                                            Text("Enter manually")
                                        }
                                        TextButton(
                                            onClick = onStartSamplePlaceholder,
                                            modifier = Modifier.testTag("load_sample_placeholder_button")
                                        ) {
                                            Text("Load sample draft (Placeholder)")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Section 1: Paste a recipe link
                    item {
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Link,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "Paste a recipe link",
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                    }
                                    if (importState.sourceUrl.isNotBlank()) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Text(
                                                text = RecipeMath.platformDisplayName(importState.detectedPlatform),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }

                                OutlinedTextField(
                                    value = importState.sourceUrl,
                                    onValueChange = onUrlChange,
                                    placeholder = { Text("TikTok, Instagram, YouTube, Pinterest, or web URL") },
                                    singleLine = true,
                                    trailingIcon = {
                                        if (importState.sourceUrl.isNotBlank()) {
                                            IconButton(onClick = { onUrlChange("") }) {
                                                Icon(Icons.Outlined.Close, contentDescription = "Clear URL")
                                            }
                                        } else {
                                            IconButton(onClick = {
                                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                val clipText = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                                val url = RecipeMath.extractFirstUrl(clipText) ?: clipText.trim()
                                                if (url.isNotBlank()) onUrlChange(url)
                                            }) {
                                                Icon(Icons.Outlined.ContentPaste, contentDescription = "Paste link")
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("import_url_input")
                                )

                                Text(
                                    text = "Supports TikTok, Instagram, YouTube, Pinterest, Facebook, and recipe websites. You can also share directly to Simmer from any app.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Section 2: Caption, Screenshots, or Video Clip
                    item {
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = "Caption, screenshots, or video",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "For private or caption-rich social posts, paste the caption or attach screenshots/video clips.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                OutlinedTextField(
                                    value = importState.rawCaption,
                                    onValueChange = onCaptionChange,
                                    placeholder = { Text("Paste copied caption, ingredient list, or recipe notes...") },
                                    minLines = 3,
                                    maxLines = 7,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("import_caption_input")
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            photoPicker.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("pick_screenshots_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Image,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Screenshots")
                                    }

                                    OutlinedButton(
                                        onClick = { mediaPicker.launch("video/*") },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.VideoLibrary,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Video clip")
                                    }
                                }

                                if (selectedImages.isNotEmpty()) {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        itemsIndexed(selectedImages) { idx, bmp ->
                                            Box {
                                                Image(
                                                    bitmap = bmp.asImageBitmap(),
                                                    contentDescription = "Uploaded screenshot ${idx + 1}",
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier
                                                        .size(72.dp)
                                                        .clip(RoundedCornerShape(12.dp))
                                                )
                                                Surface(
                                                    onClick = { selectedImages.removeAt(idx) },
                                                    shape = RoundedCornerShape(50),
                                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(4.dp)
                                                        .size(22.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Outlined.Close,
                                                        contentDescription = "Remove image",
                                                        modifier = Modifier.padding(3.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                if (!selectedMediaName.isNullOrBlank()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = selectedMediaName!!,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        IconButton(
                                            onClick = {
                                                selectedMediaBytes = null
                                                selectedMediaMime = null
                                                selectedMediaName = null
                                            },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(Icons.Outlined.Close, contentDescription = "Remove clip")
                                        }
                                    }
                                }

                                if (!mediaSizeWarning.isNullOrBlank()) {
                                    Text(
                                        text = mediaSizeWarning!!,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }

                    // Primary Extract Button + Manual Option
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    onStartAiImport(
                                        selectedImages.toList(),
                                        selectedMediaBytes,
                                        selectedMediaMime
                                    )
                                },
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .testTag("extract_recipe_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Import recipe",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }

                            OutlinedButton(
                                onClick = onStartManual,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("manual_entry_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Add recipe manually")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExtractionProgressContent(
    stage: ImportStage,
    platform: String,
    modifier: Modifier = Modifier
) {
    val stages = ImportStage.entries
    Box(
        modifier = modifier.padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(44.dp)
                )

                Text(
                    text = "Extracting from ${RecipeMath.platformDisplayName(platform)}",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )

                LinearProgressIndicator(
                    progress = { stage.progress },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(8.dp))
                )

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    stages.forEachIndexed { idx, s ->
                        val active = s == stage
                        val done = idx < stage.ordinal
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = when {
                                    done || active -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.outline
                                },
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = s.label,
                                style = if (active) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                                color = when {
                                    active -> MaterialTheme.colorScheme.onSurface
                                    done -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecipeReviewEditor(
    draft: ExtractedRecipeDraft,
    warningMessage: String?,
    errorMessage: String?,
    isSaving: Boolean,
    folders: List<Folder>,
    selectedFolderIds: List<String>,
    onToggleFolder: (String) -> Unit,
    onUpdateDraft: ((ExtractedRecipeDraft) -> ExtractedRecipeDraft) -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    var newTagInput by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (!warningMessage.isNullOrBlank()) {
            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = warningMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }

        if (!errorMessage.isNullOrBlank()) {
            item {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }

        // Image preview & URL
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SimmerRecipeImage(
                    imageUrl = draft.imageUrl,
                    contentDescription = draft.title,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(18.dp))
                )
                OutlinedTextField(
                    value = draft.title,
                    onValueChange = { v -> onUpdateDraft { it.copy(title = v) } },
                    label = { Text("Recipe title") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("review_title_input")
                )
                OutlinedTextField(
                    value = draft.description,
                    onValueChange = { v -> onUpdateDraft { it.copy(description = v) } },
                    label = { Text("Short description") },
                    minLines = 2,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = draft.imageUrl,
                    onValueChange = { v -> onUpdateDraft { it.copy(imageUrl = v) } },
                    label = { Text("Image URL (optional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Servings, Times & Temperature
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Details", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = draft.servings.toString(),
                            onValueChange = { v ->
                                val num = v.filter { it.isDigit() }.toIntOrNull() ?: 1
                                onUpdateDraft { it.copy(servings = num.coerceIn(1, 100)) }
                            },
                            label = { Text("Servings") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = if (draft.prepTimeMinutes > 0) draft.prepTimeMinutes.toString() else "",
                            onValueChange = { v ->
                                val num = v.filter { it.isDigit() }.toIntOrNull() ?: 0
                                onUpdateDraft { it.copy(prepTimeMinutes = num, totalTimeMinutes = num + it.cookTimeMinutes) }
                            },
                            label = { Text("Prep (min)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = if (draft.cookTimeMinutes > 0) draft.cookTimeMinutes.toString() else "",
                            onValueChange = { v ->
                                val num = v.filter { it.isDigit() }.toIntOrNull() ?: 0
                                onUpdateDraft { it.copy(cookTimeMinutes = num, totalTimeMinutes = it.prepTimeMinutes + num) }
                            },
                            label = { Text("Cook (min)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = draft.cookingTemperature,
                        onValueChange = { v -> onUpdateDraft { it.copy(cookingTemperature = v) } },
                        label = { Text("Cooking temperature (or 'unspecified')") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Ingredients Editor
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Ingredients (${draft.ingredients.size})", style = MaterialTheme.typography.titleLarge)
                TextButton(
                    onClick = {
                        onUpdateDraft {
                            it.copy(ingredients = it.ingredients + Ingredient(name = "", quantitySpecified = false))
                        }
                    }
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add")
                }
            }
        }

        itemsIndexed(draft.ingredients) { idx, ing ->
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = ing.name,
                            onValueChange = { v ->
                                onUpdateDraft {
                                    val list = it.ingredients.toMutableList()
                                    list[idx] = ing.copy(name = v, category = RecipeMath.inferGroceryCategory(v))
                                    it.copy(ingredients = list)
                                }
                            },
                            label = { Text("Ingredient") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                onUpdateDraft {
                                    val list = it.ingredients.toMutableList()
                                    list.removeAt(idx)
                                    it.copy(ingredients = list)
                                }
                            }
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove ingredient")
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = if (ing.quantitySpecified && ing.quantity != null) {
                                if (ing.quantity % 1.0 == 0.0) ing.quantity.toInt().toString() else ing.quantity.toString()
                            } else "",
                            onValueChange = { v ->
                                val parsed = v.toDoubleOrNull()
                                onUpdateDraft {
                                    val list = it.ingredients.toMutableList()
                                    list[idx] = ing.copy(
                                        quantity = parsed,
                                        quantitySpecified = parsed != null && parsed > 0.0
                                    )
                                    it.copy(ingredients = list)
                                }
                            },
                            label = { Text("Qty") },
                            placeholder = { Text("Unspec.") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = ing.unit,
                            onValueChange = { v ->
                                onUpdateDraft {
                                    val list = it.ingredients.toMutableList()
                                    list[idx] = ing.copy(unit = v)
                                    it.copy(ingredients = list)
                                }
                            },
                            label = { Text("Unit") },
                            placeholder = { Text("g, cup...") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Cooking Steps Editor
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Instructions (${draft.instructions.size})", style = MaterialTheme.typography.titleLarge)
                TextButton(
                    onClick = {
                        onUpdateDraft { it.copy(instructions = it.instructions + "") }
                    }
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add step")
                }
            }
        }

        itemsIndexed(draft.instructions) { idx, step ->
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.padding(top = 12.dp)
                ) {
                    Text(
                        text = "${idx + 1}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                OutlinedTextField(
                    value = step,
                    onValueChange = { v ->
                        onUpdateDraft {
                            val list = it.instructions.toMutableList()
                            list[idx] = v
                            it.copy(instructions = list)
                        }
                    },
                    placeholder = { Text("Describe step ${idx + 1}") },
                    minLines = 2,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        onUpdateDraft {
                            val list = it.instructions.toMutableList()
                            list.removeAt(idx)
                            it.copy(instructions = list)
                        }
                    }
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove step")
                }
            }
        }

        // Categories & Tags
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Categories", style = MaterialTheme.typography.titleMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    RecipeMath.RECIPE_CATEGORIES.forEach { cat ->
                        val selected = cat in draft.categories
                        FilterChip(
                            selected = selected,
                            onClick = {
                                onUpdateDraft {
                                    val next = if (selected) it.categories - cat else it.categories + cat
                                    it.copy(categories = next)
                                }
                            },
                            label = { Text(cat) }
                        )
                    }
                }

                Text("Tags", style = MaterialTheme.typography.titleMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    draft.tags.forEach { tag ->
                        FilterChip(
                            selected = true,
                            onClick = {
                                onUpdateDraft { it.copy(tags = it.tags - tag) }
                            },
                            label = { Text("#$tag ×") }
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newTagInput,
                        onValueChange = { newTagInput = it },
                        placeholder = { Text("Add tag (e.g. pasta)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = {
                            val clean = newTagInput.trim().lowercase()
                            if (clean.isNotBlank() && clean !in draft.tags) {
                                onUpdateDraft { it.copy(tags = it.tags + clean) }
                                newTagInput = ""
                            }
                        }
                    ) {
                        Text("Add")
                    }
                }
            }
        }

        // Folder Selection
        if (folders.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Save to folders", style = MaterialTheme.typography.titleMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        folders.forEach { folder ->
                            val selected = folder.id in selectedFolderIds
                            FilterChip(
                                selected = selected,
                                onClick = { onToggleFolder(folder.id) },
                                label = { Text(folder.name) }
                            )
                        }
                    }
                }
            }
        }

        // Save CTA
        item {
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onSave,
                enabled = !isSaving && draft.title.isNotBlank(),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("save_reviewed_recipe_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text("Save Recipe", style = MaterialTheme.typography.labelLarge)
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

private fun decodeScaledBitmap(context: Context, uri: Uri): Bitmap? {
    return try {
        val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                decoder.isMutableRequired = false
            }
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
        }
        val maxDim = 1280
        val scale = min(maxDim.toFloat() / raw.width, maxDim.toFloat() / raw.height)
        if (scale < 1f) {
            Bitmap.createScaledBitmap(
                raw,
                (raw.width * scale).toInt().coerceAtLeast(1),
                (raw.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else raw
    } catch (_: Exception) {
        null
    }
}
