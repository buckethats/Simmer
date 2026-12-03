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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.model.GroceryItem
import com.example.model.GroceryList
import com.example.model.UiState
import com.example.util.RecipeMath

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroceryScreen(
    listsState: UiState<List<GroceryList>>,
    activeListId: String?,
    items: List<GroceryItem>,
    onSelectList: (String) -> Unit,
    onCreateList: (String) -> Unit,
    onRenameList: (String, String) -> Unit,
    onAddCustomItem: (String, Double?, String, String) -> Unit,
    onUpdateItem: (GroceryItem, String, Double?, String, String) -> Unit,
    onToggleItem: (GroceryItem) -> Unit,
    onDeleteItem: (GroceryItem) -> Unit,
    onClearCompleted: () -> Unit,
    onCreateInvite: (GroceryList, (String) -> Unit) -> Unit,
    onJoinByCode: (String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val lists = (listsState as? UiState.Success)?.data.orEmpty()
    val activeList = lists.firstOrNull { it.id == activeListId } ?: lists.firstOrNull()

    var showNewListDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showAddItemDialog by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<GroceryItem?>(null) }
    var showShareDialog by remember { mutableStateOf(false) }
    var showJoinDialog by remember { mutableStateOf(false) }
    var generatedCode by remember { mutableStateOf<String?>(null) }

    val groupedItems = remember(items) {
        val order = RecipeMath.GROCERY_CATEGORIES
        items.groupBy { it.category }
            .toSortedMap(compareBy { cat -> order.indexOf(cat).let { if (it >= 0) it else 99 } })
    }
    val completedCount = items.count { it.completed }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(top = 12.dp)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("Grocery", style = MaterialTheme.typography.headlineLarge)
                Text(
                    text = "${items.size - completedCount} left • $completedCount checked",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(onClick = { showJoinDialog = true }) {
                    Icon(Icons.Outlined.GroupAdd, contentDescription = "Join shared list")
                }
                if (activeList != null) {
                    IconButton(onClick = { showShareDialog = true }) {
                        Icon(Icons.Outlined.Share, contentDescription = "Share list")
                    }
                    IconButton(onClick = { showRenameDialog = true }) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Rename list")
                    }
                }
                Button(
                    onClick = { showAddItemDialog = true },
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("add_grocery_item_button")
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Item")
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // List switcher pills
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(lists, key = { it.id }) { list ->
                FilterChip(
                    selected = list.id == activeList?.id,
                    onClick = { onSelectList(list.id) },
                    label = { Text(list.name) }
                )
            }
            item {
                OutlinedButton(
                    onClick = { showNewListDialog = true },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("New list")
                }
            }
        }

        if (completedCount > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onClearCompleted) {
                    Icon(Icons.Outlined.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Clear completed ($completedCount)")
                }
            }
        } else {
            Spacer(modifier = Modifier.height(8.dp))
        }

        if (items.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ShoppingBag,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp)
                    )
                    Text("Your grocery list is clear", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "Add ingredients directly from any recipe or tap + Item above.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                groupedItems.forEach { (category, catItems) ->
                    item(key = "header_$category") {
                        Text(
                            text = category,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                        )
                    }
                    items(catItems, key = { it.id }) { item ->
                        val qtyText = if (item.quantitySpecified && item.quantity != null) {
                            listOf(RecipeMath.formatQuantity(item.quantity), item.unit)
                                .filter { it.isNotBlank() }
                                .joinToString(" ")
                        } else ""

                        Surface(
                            onClick = { onToggleItem(item) },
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
                                    checked = item.completed,
                                    onCheckedChange = { onToggleItem(item) }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (qtyText.isNotBlank()) "$qtyText ${item.name}" else item.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        textDecoration = if (item.completed) TextDecoration.LineThrough else TextDecoration.None,
                                        color = if (item.completed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                                    )
                                    if (item.sourceRecipeTitle.isNotBlank()) {
                                        Text(
                                            text = "From ${item.sourceRecipeTitle}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                IconButton(onClick = { editingItem = item }) {
                                    Icon(Icons.Outlined.Edit, contentDescription = "Edit item", modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onDeleteItem(item) }) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete item", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddItemDialog || editingItem != null) {
        val current = editingItem
        var name by remember(current) { mutableStateOf(current?.name.orEmpty()) }
        var qtyStr by remember(current) {
            mutableStateOf(
                if (current?.quantitySpecified == true && current.quantity != null) {
                    if (current.quantity % 1.0 == 0.0) current.quantity.toInt().toString() else current.quantity.toString()
                } else ""
            )
        }
        var unit by remember(current) { mutableStateOf(current?.unit.orEmpty()) }
        var category by remember(current) { mutableStateOf(current?.category ?: "Fruits & Vegetables") }
        var catExpanded by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = {
                showAddItemDialog = false
                editingItem = null
            },
            title = { Text(if (current == null) "Add grocery item" else "Edit item") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = {
                            name = it
                            if (current == null) {
                                category = RecipeMath.inferGroceryCategory(it)
                            }
                        },
                        label = { Text("Item name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = qtyStr,
                            onValueChange = { qtyStr = it },
                            label = { Text("Qty") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = unit,
                            onValueChange = { unit = it },
                            label = { Text("Unit") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    ExposedDropdownMenuBox(
                        expanded = catExpanded,
                        onExpandedChange = { catExpanded = !catExpanded }
                    ) {
                        OutlinedTextField(
                            value = category,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Category") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = catExpanded) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor()
                        )
                        ExposedDropdownMenu(
                            expanded = catExpanded,
                            onDismissRequest = { catExpanded = false }
                        ) {
                            RecipeMath.GROCERY_CATEGORIES.forEach { cat ->
                                DropdownMenuItem(
                                    text = { Text(cat) },
                                    onClick = {
                                        category = cat
                                        catExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val qty = qtyStr.toDoubleOrNull()
                        if (name.isNotBlank()) {
                            if (current == null) {
                                onAddCustomItem(name, qty, unit, category)
                            } else {
                                onUpdateItem(current, name, qty, unit, category)
                            }
                            showAddItemDialog = false
                            editingItem = null
                        }
                    },
                    enabled = name.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showAddItemDialog = false
                    editingItem = null
                }) { Text("Cancel") }
            }
        )
    }

    if (showNewListDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewListDialog = false },
            title = { Text("Create grocery list") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("List name") },
                    placeholder = { Text("e.g. Weekend Dinner Party") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isNotBlank()) {
                            onCreateList(name)
                            showNewListDialog = false
                        }
                    },
                    enabled = name.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewListDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showRenameDialog && activeList != null) {
        var name by remember { mutableStateOf(activeList.name) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename list") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("List name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isNotBlank()) {
                            onRenameList(activeList.id, name)
                            showRenameDialog = false
                        }
                    },
                    enabled = name.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showShareDialog && activeList != null) {
        AlertDialog(
            onDismissRequest = {
                showShareDialog = false
                generatedCode = null
            },
            title = { Text("Share \"${activeList.name}\"") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Collaborate in real time or send the list as text.")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val textSummary = buildString {
                                    appendLine("${activeList.name}:")
                                    items.filter { !it.completed }.forEach { i ->
                                        val qty = if (i.quantitySpecified && i.quantity != null) {
                                            "${RecipeMath.formatQuantity(i.quantity)} ${i.unit}".trim()
                                        } else ""
                                        appendLine("- ${if (qty.isNotBlank()) "$qty " else ""}${i.name}")
                                    }
                                }
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, textSummary)
                                }
                                context.startActivity(Intent.createChooser(send, "Share grocery list"))
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Send text") }

                        Button(
                            onClick = {
                                onCreateInvite(activeList) { code -> generatedCode = code }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Live invite") }
                    }
                    if (!generatedCode.isNullOrBlank()) {
                        val link = "simmer://grocery/$generatedCode"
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
                                Text(link, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                IconButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("Grocery invite", link))
                                        onShowMessage("Invite link copied")
                                    }
                                ) { Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy") }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showShareDialog = false
                    generatedCode = null
                }) { Text("Done") }
            }
        )
    }

    if (showJoinDialog) {
        var code by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showJoinDialog = false },
            title = { Text("Join grocery list") },
            text = {
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    label = { Text("Invite code or simmer://grocery/...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (code.isNotBlank()) {
                            onJoinByCode(code)
                            showJoinDialog = false
                        }
                    },
                    enabled = code.isNotBlank()
                ) { Text("Join") }
            },
            dismissButton = {
                TextButton(onClick = { showJoinDialog = false }) { Text("Cancel") }
            }
        )
    }
}
