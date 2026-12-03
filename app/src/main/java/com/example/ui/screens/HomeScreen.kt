package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.Folder
import com.example.model.Recipe
import com.example.model.RecipeUserState
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.ui.components.FolderCarouselCard
import com.example.ui.components.RecipeGridCard
import com.example.ui.components.RecipeListCard
import java.util.Calendar

@Composable
fun HomeScreen(
    userProfile: UserProfile?,
    recipesState: UiState<List<Recipe>>,
    recipeStates: Map<String, RecipeUserState>,
    foldersState: UiState<List<Folder>>,
    onOpenSearch: () -> Unit,
    onOpenImport: () -> Unit,
    onAddManual: () -> Unit,
    onCreateFolder: () -> Unit,
    onOpenGrocery: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenRecipe: (String) -> Unit,
    onOpenFolder: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onViewAllRecipes: () -> Unit,
    onViewAllFolders: () -> Unit
) {
    val greeting = remember {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when {
            hour < 12 -> "Good morning"
            hour < 17 -> "Good afternoon"
            else -> "Good evening"
        }
    }
    val firstName = userProfile?.name?.trim()?.substringBefore(" ")?.takeIf { it.isNotBlank() }

    val recipes = (recipesState as? UiState.Success)?.data.orEmpty()
    val folders = (foldersState as? UiState.Success)?.data.orEmpty()
    val folderMap = remember(folders) { folders.associateBy { it.id } }

    val recentlySaved = remember(recipes) { recipes.take(10) }
    val recentlyViewed = remember(recipes, recipeStates) {
        recipes
            .filter { recipeStates[it.id]?.lastViewedAtMillis != null }
            .sortedByDescending { recipeStates[it.id]?.lastViewedAtMillis ?: 0L }
            .take(10)
    }
    val favorites = remember(recipes, recipeStates) {
        recipes.filter { recipeStates[it.id]?.favorite == true }.take(6)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        // Top Editorial Header
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onOpenProfile)
                            .padding(vertical = 4.dp)
                    ) {
                        ProfileAvatar(
                            avatarUrl = userProfile?.avatarUrl.orEmpty(),
                            name = userProfile?.name.orEmpty(),
                            sizeDp = 42
                        )
                        Column {
                            Text(
                                text = if (firstName != null) "$greeting, $firstName" else greeting,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "What would you like to cook today?",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IconButton(
                            onClick = onOpenSearch,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("home_search_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = "Search recipes",
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        Surface(
                            onClick = onOpenImport,
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("home_add_recipe_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Add,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Add",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        }
                    }
                }

                // Quick Actions Row
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    item {
                        QuickActionPill(
                            icon = Icons.Outlined.Link,
                            label = "Import recipe",
                            onClick = onOpenImport,
                            testTag = "quick_import_recipe"
                        )
                    }
                    item {
                        QuickActionPill(
                            icon = Icons.Outlined.CreateNewFolder,
                            label = "Create folder",
                            onClick = onCreateFolder,
                            testTag = "quick_create_folder"
                        )
                    }
                    item {
                        QuickActionPill(
                            icon = Icons.Outlined.ShoppingBag,
                            label = "Grocery list",
                            onClick = onOpenGrocery,
                            testTag = "quick_grocery_list"
                        )
                    }
                    item {
                        QuickActionPill(
                            icon = Icons.Outlined.EditNote,
                            label = "Add manually",
                            onClick = onAddManual,
                            testTag = "quick_add_manual"
                        )
                    }
                }
            }
        }

        // Loading or Error feedback
        if (recipesState is UiState.Loading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
        } else if (recipesState is UiState.Error) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                ) {
                    Text(
                        text = recipesState.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }

        // Empty Welcome Card if user has no recipes yet
        if (recipesState is UiState.Success && recipes.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_recipe_placeholder),
                            contentDescription = "Start your personal cookbook",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(16.dp))
                        )
                        Text(
                            text = "Start your personal cookbook",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Paste a TikTok, Instagram, YouTube, or recipe website link—or snap a screenshot—and Simmer will organize the ingredients and steps for you.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = onOpenImport,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                            ) {
                                Text("Import first recipe")
                            }
                            OutlinedButton(
                                onClick = onAddManual,
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text("Write recipe")
                            }
                        }
                    }
                }
            }
        }

        // A. Recently Saved
        if (recentlySaved.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Recently saved",
                    actionLabel = "See all",
                    onAction = onViewAllRecipes
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(recentlySaved, key = { it.id }) { recipe ->
                        val folderName = recipe.folderIds.firstOrNull()?.let { folderMap[it]?.name }
                        RecipeGridCard(
                            recipe = recipe,
                            isFavorite = recipeStates[recipe.id]?.favorite == true,
                            folderLabel = folderName,
                            onClick = { onOpenRecipe(recipe.id) },
                            onToggleFavorite = { onToggleFavorite(recipe.id) },
                            modifier = Modifier.width(210.dp)
                        )
                    }
                }
            }
        }

        // B. Your Collections
        item {
            SectionHeader(
                title = "Your collections",
                actionLabel = if (folders.isNotEmpty()) "Manage" else "New folder",
                onAction = if (folders.isNotEmpty()) onViewAllFolders else onCreateFolder
            )
            Spacer(modifier = Modifier.height(10.dp))
            if (folders.isEmpty()) {
                Surface(
                    onClick = onCreateFolder,
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CreateNewFolder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Create your first collection",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Group recipes by meal, cuisine, or mood on this device.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(folders, key = { it.id }) { folder ->
                        FolderCarouselCard(
                            folder = folder,
                            recipes = recipes,
                            onClick = { onOpenFolder(folder.id) }
                        )
                    }
                }
            }
        }

        // C. Recently Viewed
        if (recentlyViewed.isNotEmpty()) {
            item {
                SectionHeader(title = "Recently viewed")
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(recentlyViewed, key = { it.id }) { recipe ->
                        RecipeGridCard(
                            recipe = recipe,
                            isFavorite = recipeStates[recipe.id]?.favorite == true,
                            onClick = { onOpenRecipe(recipe.id) },
                            onToggleFavorite = { onToggleFavorite(recipe.id) },
                            modifier = Modifier.width(190.dp)
                        )
                    }
                }
            }
        }

        // D. Favorites
        if (favorites.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Favorites",
                    actionLabel = "All recipes",
                    onAction = onViewAllRecipes
                )
                Spacer(modifier = Modifier.height(10.dp))
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    favorites.forEach { recipe ->
                        val folderName = recipe.folderIds.firstOrNull()?.let { folderMap[it]?.name }
                        RecipeListCard(
                            recipe = recipe,
                            isFavorite = true,
                            folderLabel = folderName,
                            onClick = { onOpenRecipe(recipe.id) },
                            onToggleFavorite = { onToggleFavorite(recipe.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ProfileAvatar(
    avatarUrl: String,
    name: String,
    sizeDp: Int,
    modifier: Modifier = Modifier
) {
    if (avatarUrl.isNotBlank()) {
        AsyncImage(
            model = avatarUrl,
            contentDescription = "Profile photo",
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(sizeDp.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer)
        )
    } else {
        val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "C"
        Box(
            modifier = modifier
                .size(sizeDp.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initial,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun QuickActionPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
