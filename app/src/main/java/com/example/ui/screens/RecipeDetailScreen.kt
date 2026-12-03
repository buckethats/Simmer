package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.model.Folder
import com.example.model.Recipe
import com.example.model.RecipeUserState
import com.example.ui.components.SimmerRecipeImage
import com.example.util.RecipeMath

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecipeDetailScreen(
    recipe: Recipe?,
    userState: RecipeUserState?,
    currentUserId: String,
    defaultMeasurementSystem: String,
    folders: List<Folder>,
    onBack: () -> Unit,
    onRecordViewed: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onToggleIngredient: (String, Int) -> Unit,
    onToggleStep: (String, Int) -> Unit,
    onResetProgress: (String) -> Unit,
    onAddIngredientsToGrocery: (Recipe, Double, String) -> Unit,
    onStartCookingMode: (String, Int, String) -> Unit,
    onEditRecipe: (Recipe) -> Unit,
    onDeleteRecipe: (String) -> Unit,
    onMoveToFolder: (Recipe, Folder) -> Unit,
    onShareRecipeLink: (Recipe, (String) -> Unit) -> Unit,
    onShowMessage: (String) -> Unit
) {
    if (recipe == null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                        }
                    },
                    title = { Text("Recipe") }
                )
            }
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text("Recipe not found", style = MaterialTheme.typography.bodyLarge)
            }
        }
        return
    }

    val context = LocalContext.current
    val isFavorite = userState?.favorite == true
    val checkedIngredients = userState?.checkedIngredients.orEmpty()
    val completedSteps = userState?.completedSteps.orEmpty()
    val canEdit = recipe.ownerId == currentUserId || currentUserId in recipe.editorUids
    val isOwner = recipe.ownerId == currentUserId

    var currentServings by remember(recipe.id, recipe.servings) {
        mutableIntStateOf(recipe.servings.coerceAtLeast(1))
    }
    var measurementSystem by remember(defaultMeasurementSystem) {
        mutableStateOf(defaultMeasurementSystem)
    }
    var menuExpanded by remember { mutableStateOf(false) }
    var showMoveFolderDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var shareLinkResult by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(recipe.id) {
        onRecordViewed(recipe.id)
    }

    val scaleFactor = currentServings.toDouble() / recipe.servings.coerceAtLeast(1).toDouble()
    val heartScale by animateFloatAsState(
        targetValue = if (isFavorite) 1.15f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "detailHeart"
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {},
                actions = {
                    IconButton(
                        onClick = { onToggleFavorite(recipe.id) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("detail_favorite_button")
                    ) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = if (isFavorite) "Unfavorite" else "Favorite",
                            tint = if (isFavorite) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.scale(heartScale)
                        )
                    }
                    IconButton(
                        onClick = {
                            onShareRecipeLink(recipe) { link ->
                                shareLinkResult = link
                            }
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("detail_share_button")
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = "Share recipe")
                    }
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "More options")
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            if (canEdit) {
                                DropdownMenuItem(
                                    text = { Text("Edit recipe") },
                                    leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onEditRecipe(recipe)
                                    }
                                )
                            }
                            if (isOwner && folders.isNotEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("Add / Move to folder") },
                                    leadingIcon = { Icon(Icons.Outlined.DriveFileMove, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        showMoveFolderDialog = true
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Reset progress") },
                                leadingIcon = { Icon(Icons.Outlined.Refresh, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onResetProgress(recipe.id)
                                }
                            )
                            if (isOwner) {
                                DropdownMenuItem(
                                    text = { Text("Delete recipe", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Outlined.DeleteOutline,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        showDeleteConfirm = true
                                    }
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Hero Image & Title
            item {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    SimmerRecipeImage(
                        imageUrl = recipe.imageUrl,
                        contentDescription = recipe.title,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(4f / 3f)
                            .clip(RoundedCornerShape(22.dp))
                    )

                    Text(
                        text = recipe.title,
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )

                    if (recipe.description.isNotBlank()) {
                        Text(
                            text = recipe.description,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Source & Creator pill
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = if (recipe.sourceUrl.isNotBlank()) {
                                Modifier.clickable {
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(recipe.sourceUrl)))
                                    } catch (_: Exception) {
                                        onShowMessage("Could not open source URL")
                                    }
                                }
                            } else Modifier
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = buildString {
                                        append(RecipeMath.platformDisplayName(recipe.sourcePlatform))
                                        if (recipe.creator.isNotBlank()) append(" • ${recipe.creator}")
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (recipe.sourceUrl.isNotBlank()) {
                                    Icon(
                                        imageVector = Icons.Outlined.OpenInNew,
                                        contentDescription = "Open original link",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Metadata Grid Card
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 14.dp, horizontal = 12.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            InfoStat("Prep", RecipeMath.formatDuration(recipe.prepTimeMinutes))
                            InfoStat("Cook", RecipeMath.formatDuration(recipe.cookTimeMinutes))
                            InfoStat("Total", RecipeMath.formatDuration(recipe.totalTimeMinutes))
                            InfoStat(
                                "Difficulty",
                                recipe.difficulty.replaceFirstChar { it.uppercase() }
                            )
                        }
                    }

                    if (recipe.cookingTemperature.isNotBlank() && !recipe.cookingTemperature.equals("unspecified", ignoreCase = true)) {
                        Text(
                            text = "Temperature: ${recipe.cookingTemperature}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (recipe.nutritionSummary.isNotBlank()) {
                        Text(
                            text = "Nutrition: ${recipe.nutritionSummary}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Cooking Mode Primary CTA
            item {
                Button(
                    onClick = {
                        onStartCookingMode(recipe.id, currentServings, measurementSystem)
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("start_cooking_mode_button")
                ) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Start Cooking Mode", style = MaterialTheme.typography.labelLarge)
                }
            }

            // Ingredients Section + Servings Scaling + Metric/Imperial Switch
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Ingredients", style = MaterialTheme.typography.headlineSmall)

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = measurementSystem == "metric",
                                onClick = { measurementSystem = "metric" },
                                label = { Text("Metric") }
                            )
                            FilterChip(
                                selected = measurementSystem == "imperial",
                                onClick = { measurementSystem = "imperial" },
                                label = { Text("Imperial") }
                            )
                        }
                    }

                    // Servings Control
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Servings",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                IconButton(
                                    onClick = { if (currentServings > 1) currentServings-- },
                                    enabled = currentServings > 1,
                                    modifier = Modifier.testTag("servings_decrease")
                                ) {
                                    Icon(Icons.Outlined.Remove, contentDescription = "Decrease servings")
                                }
                                Text(
                                    text = "$currentServings",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.testTag("servings_value")
                                )
                                IconButton(
                                    onClick = { if (currentServings < 100) currentServings++ },
                                    modifier = Modifier.testTag("servings_increase")
                                ) {
                                    Icon(Icons.Outlined.Add, contentDescription = "Increase servings")
                                }
                            }
                        }
                    }
                }
            }

            if (recipe.ingredients.isEmpty()) {
                item {
                    Text(
                        text = "No ingredients listed. Tap Edit to add them.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                itemsIndexed(recipe.ingredients) { idx, ing ->
                    val checked = idx in checkedIngredients
                    val (qtyPrefix, name) = RecipeMath.scaleAndConvertIngredient(
                        ingredient = ing,
                        scaleFactor = scaleFactor,
                        measurementSystem = measurementSystem
                    )
                    Surface(
                        onClick = { onToggleIngredient(recipe.id, idx) },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { onToggleIngredient(recipe.id, idx) }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (qtyPrefix.isNotBlank()) "$qtyPrefix $name" else name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    textDecoration = if (checked) TextDecoration.LineThrough else TextDecoration.None,
                                    color = if (checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                                )
                                if (!ing.quantitySpecified) {
                                    Text(
                                        text = "Quantity unspecified",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    OutlinedButton(
                        onClick = {
                            onAddIngredientsToGrocery(recipe, scaleFactor, measurementSystem)
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("add_to_grocery_button")
                    ) {
                        Icon(Icons.Outlined.ShoppingBag, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Add ingredients to grocery list")
                    }
                }
            }

            // Instructions Section
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Instructions", style = MaterialTheme.typography.headlineSmall)
                        if (recipe.instructions.isNotEmpty()) {
                            Text(
                                text = "${completedSteps.size}/${recipe.instructions.size} done",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (recipe.instructions.isNotEmpty()) {
                        LinearProgressIndicator(
                            progress = { completedSteps.size.toFloat() / recipe.instructions.size.toFloat() },
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(6.dp))
                        )
                    }
                }
            }

            if (recipe.instructions.isEmpty()) {
                item {
                    Text(
                        text = "No steps listed yet. Tap Edit to add cooking steps.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                itemsIndexed(recipe.instructions) { idx, step ->
                    val done = idx in completedSteps
                    Card(
                        onClick = { onToggleStep(recipe.id, idx) },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (done) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            else MaterialTheme.colorScheme.surface
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                if (done) {
                                    Icon(
                                        imageVector = Icons.Outlined.CheckCircle,
                                        contentDescription = "Completed",
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier
                                            .padding(6.dp)
                                            .size(18.dp)
                                    )
                                } else {
                                    Text(
                                        text = "${idx + 1}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                            Text(
                                text = step,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Categories & Tags
            if (recipe.categories.isNotEmpty() || recipe.tags.isNotEmpty()) {
                item {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        recipe.categories.forEach { cat ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = cat,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                        recipe.tags.forEach { tag ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = "#$tag",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(36.dp))
                }
            } else {
                item { Spacer(modifier = Modifier.height(36.dp)) }
            }
        }
    }

    if (showMoveFolderDialog) {
        AlertDialog(
            onDismissRequest = { showMoveFolderDialog = false },
            title = { Text("Add to folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    folders.forEach { folder ->
                        val inFolder = folder.id in recipe.folderIds
                        Surface(
                            onClick = {
                                onMoveToFolder(recipe, folder)
                                showMoveFolderDialog = false
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (inFolder) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(folder.name, style = MaterialTheme.typography.bodyLarge)
                                if (inFolder) Text("Added", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMoveFolderDialog = false }) { Text("Done") }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete recipe?") },
            text = { Text("This will permanently remove \"${recipe.title}\" from your cookbook.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteRecipe(recipe.id)
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (!shareLinkResult.isNullOrBlank()) {
        val link = shareLinkResult!!
        AlertDialog(
            onDismissRequest = { shareLinkResult = null },
            title = { Text("Share \"${recipe.title}\"") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Anyone with Simmer can open this private recipe link and save a copy to their cookbook.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = link,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, recipe.title)
                            putExtra(Intent.EXTRA_TEXT, "Check out \"${recipe.title}\" on Simmer:\n$link")
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share recipe"))
                        shareLinkResult = null
                    }
                ) {
                    Text("Share")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("Recipe link", link))
                        onShowMessage("Recipe link copied")
                        shareLinkResult = null
                    }
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Copy link")
                }
            }
        )
    }
}

@Composable
private fun InfoStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
