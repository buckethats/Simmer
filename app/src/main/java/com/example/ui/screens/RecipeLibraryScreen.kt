package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.Folder
import com.example.model.Recipe
import com.example.model.RecipeUserState
import com.example.model.UiState
import com.example.ui.components.RecipeGridCard
import com.example.ui.components.RecipeListCard

enum class RecipeSortOption(val label: String) {
    RECENTLY_ADDED("Recently added"),
    OLDEST("Oldest"),
    ALPHABETICAL("Alphabetical"),
    COOKING_TIME("Cooking time"),
    RECENTLY_VIEWED("Recently viewed")
}

@Composable
fun RecipeLibraryScreen(
    recipesState: UiState<List<Recipe>>,
    recipeStates: Map<String, RecipeUserState>,
    folders: List<Folder>,
    onOpenRecipe: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onOpenImport: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var isGridView by remember { mutableStateOf(true) }
    var selectedFilter by remember { mutableStateOf("All") }
    var sortOption by remember { mutableStateOf(RecipeSortOption.RECENTLY_ADDED) }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    val allRecipes = (recipesState as? UiState.Success)?.data.orEmpty()
    val folderMap = remember(folders) { folders.associateBy { it.id } }

    val dynamicCategories = remember(allRecipes) {
        val defaults = listOf(
            "All", "Favorites", "Recently added", "Recently viewed",
            "Breakfast", "Lunch", "Dinner", "Dessert", "Snacks", "Drinks", "Vegetarian"
        )
        val extra = allRecipes.flatMap { it.categories }.distinct().filter { it !in defaults }
        defaults + extra
    }

    val filteredRecipes = remember(allRecipes, recipeStates, searchQuery, selectedFilter, sortOption, folderMap) {
        val query = searchQuery.trim().lowercase()
        val base = allRecipes.filter { recipe ->
            val matchesQuery = if (query.isBlank()) true else {
                recipe.title.lowercase().contains(query) ||
                    recipe.ingredients.any { it.name.lowercase().contains(query) } ||
                    recipe.categories.any { it.lowercase().contains(query) } ||
                    recipe.tags.any { it.lowercase().contains(query) } ||
                    recipe.folderIds.any { folderMap[it]?.name?.lowercase()?.contains(query) == true }
            }
            val matchesFilter = when (selectedFilter) {
                "All" -> true
                "Favorites" -> recipeStates[recipe.id]?.favorite == true
                "Recently added" -> true
                "Recently viewed" -> recipeStates[recipe.id]?.lastViewedAtMillis != null
                else -> recipe.categories.any { it.equals(selectedFilter, ignoreCase = true) } ||
                    recipe.tags.any { it.equals(selectedFilter, ignoreCase = true) }
            }
            matchesQuery && matchesFilter
        }

        when (sortOption) {
            RecipeSortOption.RECENTLY_ADDED -> base.sortedByDescending { it.createdAtMillis }
            RecipeSortOption.OLDEST -> base.sortedBy { if (it.createdAtMillis > 0L) it.createdAtMillis else Long.MAX_VALUE }
            RecipeSortOption.ALPHABETICAL -> base.sortedBy { it.title.lowercase() }
            RecipeSortOption.COOKING_TIME -> base.sortedBy {
                val t = if (it.totalTimeMinutes > 0) it.totalTimeMinutes else it.cookTimeMinutes
                if (t > 0) t else Int.MAX_VALUE
            }
            RecipeSortOption.RECENTLY_VIEWED -> base.sortedByDescending {
                recipeStates[it.id]?.lastViewedAtMillis ?: 0L
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(top = 12.dp)
    ) {
        // Header Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "Recipes",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "${filteredRecipes.size} ${if (filteredRecipes.size == 1) "recipe" else "recipes"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    IconButton(
                        onClick = { sortMenuExpanded = true },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Sort,
                            contentDescription = "Sort recipes"
                        )
                    }
                    DropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false }
                    ) {
                        RecipeSortOption.entries.forEach { opt ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = opt.label,
                                        color = if (opt == sortOption) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    sortOption = opt
                                    sortMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                IconButton(
                    onClick = { isGridView = !isGridView },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("toggle_view_button")
                ) {
                    Icon(
                        imageVector = if (isGridView) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView,
                        contentDescription = if (isGridView) "Switch to list view" else "Switch to grid view"
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Search input
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search by title, ingredient, folder, tag...") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotBlank()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .testTag("library_search_input")
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Filter Chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(dynamicCategories) { filter ->
                FilterChip(
                    selected = selectedFilter == filter,
                    onClick = { selectedFilter = filter },
                    label = { Text(filter) }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (filteredRecipes.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.RestaurantMenu,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = if (allRecipes.isEmpty()) "No recipes yet" else "No matching recipes",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = if (allRecipes.isEmpty()) {
                            "Import from TikTok, Instagram, YouTube, or any recipe site."
                        } else {
                            "Try clearing filters or searching another ingredient."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (allRecipes.isEmpty()) {
                        Button(
                            onClick = onOpenImport,
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("Import recipe")
                        }
                    }
                }
            }
        } else if (isGridView) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 165.dp),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 104.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(filteredRecipes, key = { it.id }) { recipe ->
                    val folderLabel = recipe.folderIds.firstOrNull()?.let { folderMap[it]?.name }
                    RecipeGridCard(
                        recipe = recipe,
                        isFavorite = recipeStates[recipe.id]?.favorite == true,
                        folderLabel = folderLabel,
                        onClick = { onOpenRecipe(recipe.id) },
                        onToggleFavorite = { onToggleFavorite(recipe.id) }
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filteredRecipes, key = { it.id }) { recipe ->
                    val folderLabel = recipe.folderIds.firstOrNull()?.let { folderMap[it]?.name }
                    RecipeListCard(
                        recipe = recipe,
                        isFavorite = recipeStates[recipe.id]?.favorite == true,
                        folderLabel = folderLabel,
                        onClick = { onOpenRecipe(recipe.id) },
                        onToggleFavorite = { onToggleFavorite(recipe.id) }
                    )
                }
            }
        }
    }
}
