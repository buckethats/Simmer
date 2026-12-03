package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.PersonRemove
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.model.Folder
import com.example.model.FolderMember
import com.example.model.Recipe
import com.example.model.RecipeUserState
import com.example.ui.components.RecipeListCard
import com.example.ui.components.SimmerFolderCover

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderDetailScreen(
    folder: Folder?,
    allFolders: List<Folder>,
    allRecipes: List<Recipe>,
    recipeStates: Map<String, RecipeUserState>,
    members: List<FolderMember>,
    currentUserId: String,
    onBack: () -> Unit,
    onObserveMembers: (String) -> Unit,
    onOpenRecipe: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onUpdateFolder: (String, String, String, String) -> Unit,
    onDeleteFolder: (String) -> Unit,
    onAddRecipesToFolder: (List<String>, Folder) -> Unit,
    onRemoveRecipeFromFolder: (Recipe, String) -> Unit,
    onMoveRecipeBetweenFolders: (Recipe, String, Folder) -> Unit,
    onCreateInvite: (Folder, String, (String) -> Unit) -> Unit,
    onUpdateMemberRole: (Folder, String, String) -> Unit,
    onRemoveMember: (Folder, String) -> Unit,
    onLeaveFolder: (Folder) -> Unit,
    onShowMessage: (String) -> Unit
) {
    if (folder == null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                        }
                    },
                    title = { Text("Folder") }
                )
            }
        ) { pad ->
            Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
                Text("Folder not found")
            }
        }
        return
    }

    LaunchedEffect(folder.id) {
        onObserveMembers(folder.id)
    }

    val context = LocalContext.current
    val isOwner = folder.ownerId == currentUserId
    val canEditFolder = isOwner || currentUserId in folder.editorUids

    var searchQuery by remember { mutableStateOf("") }
    var sortAlphabetical by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var multiSelectMode by remember { mutableStateOf(false) }
    val selectedRecipeIds = remember { mutableStateListOf<String>() }

    var showEditDialog by remember { mutableStateOf(false) }
    var showAddRecipesDialog by remember { mutableStateOf(false) }
    var showShareMembersDialog by remember { mutableStateOf(false) }
    var showMoveTargetDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var generatedInviteCode by remember { mutableStateOf<String?>(null) }

    val folderRecipes = remember(allRecipes, folder.id, searchQuery, sortAlphabetical) {
        val q = searchQuery.trim().lowercase()
        val list = allRecipes.filter { r ->
            folder.id in r.folderIds &&
                (q.isBlank() || r.title.lowercase().contains(q) || r.ingredients.any { it.name.lowercase().contains(q) })
        }
        if (sortAlphabetical) list.sortedBy { it.title.lowercase() }
        else list.sortedByDescending { it.createdAt?.seconds ?: 0L }
    }

    val availableToAdd = remember(allRecipes, folder.id, currentUserId) {
        allRecipes.filter { it.ownerId == currentUserId && folder.id !in it.folderIds }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Text(
                        text = if (multiSelectMode) "${selectedRecipeIds.size} selected" else folder.name,
                        maxLines = 1
                    )
                },
                actions = {
                    if (multiSelectMode) {
                        if (selectedRecipeIds.isNotEmpty() && allFolders.size > 1) {
                            IconButton(onClick = { showMoveTargetDialog = true }) {
                                Icon(Icons.Outlined.DriveFileMove, contentDescription = "Move selected")
                            }
                        }
                        if (selectedRecipeIds.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    folderRecipes
                                        .filter { it.id in selectedRecipeIds && it.ownerId == currentUserId }
                                        .forEach { onRemoveRecipeFromFolder(it, folder.id) }
                                    selectedRecipeIds.clear()
                                    multiSelectMode = false
                                }
                            ) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove from folder")
                            }
                        }
                        TextButton(onClick = {
                            selectedRecipeIds.clear()
                            multiSelectMode = false
                        }) { Text("Done") }
                    } else {
                        IconButton(onClick = { sortAlphabetical = !sortAlphabetical }) {
                            Icon(Icons.AutoMirrored.Outlined.Sort, contentDescription = "Sort")
                        }
                        IconButton(onClick = { showShareMembersDialog = true }) {
                            Icon(Icons.Outlined.People, contentDescription = "Sharing & members")
                        }
                        Box {
                            IconButton(onClick = { menuExpanded = true }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "Folder options")
                            }
                            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                if (canEditFolder) {
                                    DropdownMenuItem(
                                        text = { Text("Rename & edit folder") },
                                        leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            showEditDialog = true
                                        }
                                    )
                                }
                                if (availableToAdd.isNotEmpty()) {
                                    DropdownMenuItem(
                                        text = { Text("Add recipes") },
                                        leadingIcon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            showAddRecipesDialog = true
                                        }
                                    )
                                }
                                if (folderRecipes.isNotEmpty()) {
                                    DropdownMenuItem(
                                        text = { Text("Select multiple") },
                                        leadingIcon = { Icon(Icons.Outlined.CheckBox, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            multiSelectMode = true
                                        }
                                    )
                                }
                                if (!isOwner) {
                                    DropdownMenuItem(
                                        text = { Text("Leave folder", color = MaterialTheme.colorScheme.error) },
                                        leadingIcon = {
                                            Icon(Icons.AutoMirrored.Outlined.ExitToApp, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            onLeaveFolder(folder)
                                        }
                                    )
                                }
                                if (isOwner) {
                                    DropdownMenuItem(
                                        text = { Text("Delete folder", color = MaterialTheme.colorScheme.error) },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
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
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column {
                        SimmerFolderCover(
                            folder = folder,
                            recipes = allRecipes,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                        )
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(folder.name, style = MaterialTheme.typography.headlineSmall)
                                if (folder.shared || folder.memberUids.size > 1) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            text = "Shared • ${folder.memberUids.size}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                            if (folder.description.isNotBlank()) {
                                Text(
                                    text = folder.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(top = 4.dp)
                            ) {
                                if (availableToAdd.isNotEmpty()) {
                                    OutlinedButton(
                                        onClick = { showAddRecipesDialog = true },
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Add recipes")
                                    }
                                }
                                OutlinedButton(
                                    onClick = { showShareMembersDialog = true },
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Share")
                                }
                            }
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search inside ${folder.name}...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (folderRecipes.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No recipes in this folder yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(folderRecipes, key = { it.id }) { recipe ->
                    if (multiSelectMode) {
                        val isSel = recipe.id in selectedRecipeIds
                        Surface(
                            onClick = {
                                if (isSel) selectedRecipeIds.remove(recipe.id) else selectedRecipeIds.add(recipe.id)
                            },
                            shape = RoundedCornerShape(16.dp),
                            color = if (isSel) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (isSel) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(recipe.title, style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    } else {
                        RecipeListCard(
                            recipe = recipe,
                            isFavorite = recipeStates[recipe.id]?.favorite == true,
                            onClick = { onOpenRecipe(recipe.id) },
                            onToggleFavorite = { onToggleFavorite(recipe.id) }
                        )
                    }
                }
            }
        }
    }

    if (showEditDialog) {
        var name by remember { mutableStateOf(folder.name) }
        var desc by remember { mutableStateOf(folder.description) }
        var cover by remember { mutableStateOf(folder.coverImageUrl) }
        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            title = { Text("Edit folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = desc,
                        onValueChange = { desc = it },
                        label = { Text("Description") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = cover,
                        onValueChange = { cover = it },
                        label = { Text("Cover URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isNotBlank()) {
                            onUpdateFolder(folder.id, name, desc, cover)
                            showEditDialog = false
                        }
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showAddRecipesDialog) {
        val pickedIds = remember { mutableStateListOf<String>() }
        AlertDialog(
            onDismissRequest = { showAddRecipesDialog = false },
            title = { Text("Add recipes to ${folder.name}") },
            text = {
                LazyColumn(
                    modifier = Modifier.height(280.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(availableToAdd, key = { it.id }) { r ->
                        val checked = r.id in pickedIds
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    if (checked) pickedIds.remove(r.id) else pickedIds.add(r.id)
                                }
                            )
                            Text(r.title, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddRecipesToFolder(pickedIds.toList(), folder)
                        showAddRecipesDialog = false
                    },
                    enabled = pickedIds.isNotEmpty()
                ) { Text("Add (${pickedIds.size})") }
            },
            dismissButton = {
                TextButton(onClick = { showAddRecipesDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showMoveTargetDialog) {
        val otherFolders = allFolders.filter { it.id != folder.id }
        AlertDialog(
            onDismissRequest = { showMoveTargetDialog = false },
            title = { Text("Move ${selectedRecipeIds.size} recipes to") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    otherFolders.forEach { target ->
                        Surface(
                            onClick = {
                                folderRecipes
                                    .filter { it.id in selectedRecipeIds && it.ownerId == currentUserId }
                                    .forEach { onMoveRecipeBetweenFolders(it, folder.id, target) }
                                selectedRecipeIds.clear()
                                multiSelectMode = false
                                showMoveTargetDialog = false
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = target.name,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMoveTargetDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showShareMembersDialog) {
        var inviteRole by remember { mutableStateOf("viewer") }
        AlertDialog(
            onDismissRequest = {
                showShareMembersDialog = false
                generatedInviteCode = null
            },
            title = { Text("Share & Members") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (isOwner) {
                        Text("Invite link permission", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = inviteRole == "viewer",
                                onClick = { inviteRole = "viewer" },
                                label = { Text("Read-only") }
                            )
                            FilterChip(
                                selected = inviteRole == "editor",
                                onClick = { inviteRole = "editor" },
                                label = { Text("Can edit") }
                            )
                        }
                        Button(
                            onClick = {
                                onCreateInvite(folder, inviteRole) { code ->
                                    generatedInviteCode = code
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Generate invite link")
                        }
                        if (!generatedInviteCode.isNullOrBlank()) {
                            val link = "simmer://invite/$generatedInviteCode"
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = link,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            cm?.setPrimaryClip(ClipData.newPlainText("Folder invite", link))
                                            onShowMessage("Invite link copied")
                                        }
                                    ) {
                                        Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy invite")
                                    }
                                    IconButton(
                                        onClick = {
                                            val send = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, "Join my recipe folder \"${folder.name}\" on Simmer:\n$link")
                                            }
                                            context.startActivity(Intent.createChooser(send, "Share folder invite"))
                                        }
                                    ) {
                                        Icon(Icons.Outlined.Share, contentDescription = "Share invite")
                                    }
                                }
                            }
                        }
                    }

                    Text("Members (${members.size.coerceAtLeast(folder.memberUids.size)})", style = MaterialTheme.typography.titleSmall)
                    if (members.isEmpty()) {
                        Text(
                            text = if (isOwner) "You (Owner)" else "Shared collection",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        members.forEach { member ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(member.displayName, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = member.role.replaceFirstChar { it.uppercase() },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                if (isOwner && member.userId != folder.ownerId) {
                                    Row {
                                        TextButton(
                                            onClick = {
                                                val nextRole = if (member.role == "editor") "viewer" else "editor"
                                                onUpdateMemberRole(folder, member.userId, nextRole)
                                            }
                                        ) {
                                            Text(if (member.role == "editor") "Set Viewer" else "Set Editor")
                                        }
                                        IconButton(onClick = { onRemoveMember(folder, member.userId) }) {
                                            Icon(Icons.Outlined.PersonRemove, contentDescription = "Remove member")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showShareMembersDialog = false
                        generatedInviteCode = null
                    }
                ) { Text("Done") }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete \"${folder.name}\"?") },
            text = { Text("The folder will be removed, and all recipes inside it will stay safely in your library.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteFolder(folder.id)
                    }
                ) {
                    Text("Delete folder", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }
}
