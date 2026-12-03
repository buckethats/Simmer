package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.model.Folder
import com.example.model.Recipe
import com.example.model.RecipeUserState
import com.example.ui.components.RecipeListCard

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    recipes: List<Recipe>,
    folders: List<Folder>,
    recipeStates: Map<String, RecipeUserState>,
    recentSearches: List<String>,
    onBack: () -> Unit,
    onSubmitSearch: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    onOpenRecipe: (String) -> Unit,
    onOpenFolder: (String) -> Unit,
    onToggleFavorite: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val cleanQuery = query.trim().lowercase()
    val folderMap = remember(folders) { folders.associateBy { it.id } }

    val matchingFolders = remember(folders, cleanQuery) {
        if (cleanQuery.isBlank()) emptyList()
        else folders.filter {
            it.name.lowercase().contains(cleanQuery) || it.description.lowercase().contains(cleanQuery)
        }
    }

    val matchingRecipes = remember(recipes, folderMap, cleanQuery) {
        if (cleanQuery.isBlank()) emptyList()
        else recipes.filter { r ->
            r.title.lowercase().contains(cleanQuery) ||
                r.description.lowercase().contains(cleanQuery) ||
                r.ingredients.any { it.name.lowercase().contains(cleanQuery) } ||
                r.categories.any { it.lowercase().contains(cleanQuery) } ||
                r.tags.any { it.lowercase().contains(cleanQuery) } ||
                r.folderIds.any { folderMap[it]?.name?.lowercase()?.contains(cleanQuery) == true }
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
                    Text("Search", style = MaterialTheme.typography.titleLarge)
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search recipes, ingredients, folders, tags...") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotBlank()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    if (query.isNotBlank()) onSubmitSearch(query)
                }),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .testTag("global_search_input")
            )

            Spacer(modifier = Modifier.height(12.dp))

            if (cleanQuery.isBlank()) {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (recentSearches.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Recent searches", style = MaterialTheme.typography.titleMedium)
                                TextButton(onClick = onClearRecentSearches) {
                                    Text("Clear")
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                recentSearches.forEach { term ->
                                    FilterChip(
                                        selected = false,
                                        onClick = { query = term },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Outlined.History,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        label = { Text(term) }
                                    )
                                }
                            }
                        }
                    }

                    val allTags = recipes.flatMap { it.tags }.distinct().take(12)
                    if (allTags.isNotEmpty()) {
                        item {
                            Text("Popular tags", style = MaterialTheme.typography.titleMedium)
                            Spacer(modifier = Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                allTags.forEach { tag ->
                                    FilterChip(
                                        selected = false,
                                        onClick = {
                                            query = tag
                                            onSubmitSearch(tag)
                                        },
                                        label = { Text("#$tag") }
                                    )
                                }
                            }
                        }
                    }

                    if (recentSearches.isEmpty() && allTags.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 40.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Type a recipe name, ingredient, folder, or tag to search.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            } else if (matchingFolders.isEmpty() && matchingRecipes.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(44.dp)
                        )
                        Text("No results for \"$query\"", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Try a simpler ingredient name like \"garlic\" or \"pasta\".",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (matchingFolders.isNotEmpty()) {
                        item {
                            Text("Folders", style = MaterialTheme.typography.titleMedium)
                        }
                        items(matchingFolders, key = { it.id }) { folder ->
                            Surface(
                                onClick = {
                                    onSubmitSearch(query)
                                    onOpenFolder(folder.id)
                                },
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Folder,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = folder.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "${recipes.count { folder.id in it.folderIds }} recipes",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    if (matchingRecipes.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text("Recipes (${matchingRecipes.size})", style = MaterialTheme.typography.titleMedium)
                        }
                        items(matchingRecipes, key = { it.id }) { recipe ->
                            val folderLabel = recipe.folderIds.firstOrNull()?.let { folderMap[it]?.name }
                            RecipeListCard(
                                recipe = recipe,
                                isFavorite = recipeStates[recipe.id]?.favorite == true,
                                folderLabel = folderLabel,
                                onClick = {
                                    onSubmitSearch(query)
                                    onOpenRecipe(recipe.id)
                                },
                                onToggleFavorite = { onToggleFavorite(recipe.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}
