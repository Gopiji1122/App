package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.StudioViewModel
import com.example.ui.components.DocumentListCard

private enum class FileSortOption(val label: String) {
    RECENT("Recent"),
    NAME("Name"),
    SIZE("Size"),
    PAGES("Pages")
}

@Composable
fun FilesScreen(
    viewModel: StudioViewModel,
    onOpenReader: () -> Unit,
    modifier: Modifier = Modifier
) {
    val documents by viewModel.documents.collectAsStateWithLifecycle()
    val collections by viewModel.collections.collectAsStateWithLifecycle()

    var sortBy by remember { mutableStateOf(FileSortOption.RECENT) }
    var selectedCollectionId by remember { mutableStateOf<Long?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    val selectedIds = remember { mutableStateListOf<Long>() }

    var showNewCollectionDialog by remember { mutableStateOf(false) }
    var showMergeDialog by remember { mutableStateOf(false) }
    var showAssignCollectionDialog by remember { mutableStateOf(false) }

    val openMultiplePdfs = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEachIndexed { idx, uri ->
            viewModel.importPdfFromUri(uri) {
                if (idx == uris.lastIndex && uris.size == 1) onOpenReader()
            }
        }
    }

    val sortedDocs = remember(documents, sortBy, selectedCollectionId) {
        val base = if (selectedCollectionId == null) documents else documents.filter { it.collectionId == selectedCollectionId }
        when (sortBy) {
            FileSortOption.RECENT -> base.sortedByDescending { it.lastOpenedAt }
            FileSortOption.NAME -> base.sortedBy { it.displayName.lowercase() }
            FileSortOption.SIZE -> base.sortedByDescending { it.fileSizeBytes }
            FileSortOption.PAGES -> base.sortedByDescending { it.pageCount }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Files & Collections", style = MaterialTheme.typography.headlineMedium)
                Text(
                    if (selectionMode) "${selectedIds.size} selected for batch actions"
                    else "${sortedDocs.size} document(s) in workspace",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                IconButton(
                    onClick = {
                        selectionMode = !selectionMode
                        if (!selectionMode) selectedIds.clear()
                    },
                    modifier = Modifier.testTag("files_toggle_select_btn")
                ) {
                    Icon(
                        if (selectionMode) Icons.Filled.Close else Icons.Filled.CheckBox,
                        contentDescription = "Batch selection mode"
                    )
                }
                IconButton(
                    onClick = { showNewCollectionDialog = true },
                    modifier = Modifier.testTag("files_new_collection_btn")
                ) {
                    Icon(Icons.Filled.CreateNewFolder, contentDescription = "Create collection")
                }
                OutlinedButton(
                    onClick = { openMultiplePdfs.launch(arrayOf("application/pdf")) },
                    modifier = Modifier.testTag("files_import_btn")
                ) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import")
                }
            }
        }

        // Batch Actions Toolbar
        if (selectionMode) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { showMergeDialog = true },
                        enabled = selectedIds.size >= 2,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Filled.CallMerge, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Merge (${selectedIds.size})")
                    }
                    OutlinedButton(
                        onClick = { showAssignCollectionDialog = true },
                        enabled = selectedIds.isNotEmpty() && collections.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("Collection")
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(
                        onClick = {
                            val toRemove = documents.filter { it.id in selectedIds }
                            toRemove.forEach { viewModel.removeFromWorkspace(it, deleteLocalFile = false) }
                            selectedIds.clear()
                            selectionMode = false
                        },
                        enabled = selectedIds.isNotEmpty()
                    ) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove selected from list")
                    }
                }
            }
        }

        // Collections & Sort Row
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = selectedCollectionId == null,
                    onClick = { selectedCollectionId = null },
                    label = { Text("All Files") }
                )
            }
            items(collections) { col ->
                FilterChip(
                    selected = selectedCollectionId == col.id,
                    onClick = { selectedCollectionId = if (selectedCollectionId == col.id) null else col.id },
                    label = { Text(col.name) }
                )
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            item {
                Icon(Icons.Filled.Sort, contentDescription = "Sort", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
            items(FileSortOption.entries) { opt ->
                FilterChip(
                    selected = sortBy == opt,
                    onClick = { sortBy = opt },
                    label = { Text(opt.label) }
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (sortedDocs.isEmpty()) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("No files here yet", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Tap Import to browse device storage using Android's secure document picker.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(sortedDocs, key = { it.id }) { doc ->
                    val isSelected = doc.id in selectedIds
                    DocumentListCard(
                        doc = doc,
                        renderManager = viewModel.renderManager,
                        selected = isSelected,
                        selectionMode = selectionMode,
                        onClick = {
                            if (selectionMode) {
                                if (isSelected) selectedIds.remove(doc.id) else selectedIds.add(doc.id)
                            } else {
                                viewModel.openDocument(doc.id)
                                onOpenReader()
                            }
                        },
                        onToggleFavorite = { viewModel.toggleFavorite(doc) },
                        onMoreClick = {
                            selectionMode = true
                            if (!isSelected) selectedIds.add(doc.id)
                        }
                    )
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (showNewCollectionDialog) {
        var colName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewCollectionDialog = false },
            title = { Text("New Collection") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Collections organize workspace entries without moving or duplicating source files.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = colName,
                        onValueChange = { colName = it },
                        label = { Text("Collection Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.createCollection(colName, 0xFFC84735L)
                        showNewCollectionDialog = false
                    },
                    enabled = colName.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNewCollectionDialog = false }) { Text("Cancel") } }
        )
    }

    if (showMergeDialog) {
        var mergeName by remember { mutableStateOf("Merged_${System.currentTimeMillis() % 10000}") }
        AlertDialog(
            onDismissRequest = { showMergeDialog = false },
            title = { Text("Merge ${selectedIds.size} PDFs") },
            text = {
                OutlinedTextField(
                    value = mergeName,
                    onValueChange = { mergeName = it },
                    label = { Text("Output Filename") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val ids = selectedIds.toList()
                    showMergeDialog = false
                    selectionMode = false
                    selectedIds.clear()
                    viewModel.mergeDocuments(ids, mergeName) { onOpenReader() }
                }) { Text("Merge") }
            },
            dismissButton = { TextButton(onClick = { showMergeDialog = false }) { Text("Cancel") } }
        )
    }

    if (showAssignCollectionDialog) {
        AlertDialog(
            onDismissRequest = { showAssignCollectionDialog = false },
            title = { Text("Assign to Collection") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = {
                        selectedIds.forEach { viewModel.assignCollection(it, null) }
                        showAssignCollectionDialog = false
                        selectionMode = false
                        selectedIds.clear()
                    }) { Text("None (Remove from collection)") }
                    collections.forEach { col ->
                        TextButton(onClick = {
                            selectedIds.forEach { viewModel.assignCollection(it, col.id) }
                            showAssignCollectionDialog = false
                            selectionMode = false
                            selectedIds.clear()
                        }) { Text(col.name) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showAssignCollectionDialog = false }) { Text("Cancel") } }
        )
    }
}
