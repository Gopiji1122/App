package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.db.DocumentEntity
import com.example.pdf.PageSizePreset
import com.example.ui.StudioViewModel
import com.example.ui.components.CreatePdfDialog
import com.example.ui.components.DocumentListCard

@Composable
fun HomeScreen(
    viewModel: StudioViewModel,
    onOpenReader: () -> Unit,
    onOpenScanner: () -> Unit,
    onOpenOrganizer: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val documents by viewModel.documents.collectAsStateWithLifecycle()
    val collections by viewModel.collections.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var filterFavoritesOnly by remember { mutableStateOf(false) }
    var selectedCollectionId by remember { mutableStateOf<Long?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var actionTargetDoc by remember { mutableStateOf<DocumentEntity?>(null) }
    var deleteConfirmDoc by remember { mutableStateOf<DocumentEntity?>(null) }

    val openPdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.importPdfFromUri(uri) { onOpenReader() }
        }
    }

    val pickImagesLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(25)) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importImagesToPdf(uris, "Images_${System.currentTimeMillis() % 10000}", PageSizePreset.A4) {
                onOpenReader()
            }
        }
    }

    val filteredDocs = remember(documents, searchQuery, filterFavoritesOnly, selectedCollectionId) {
        documents.filter { doc ->
            val matchesQuery = searchQuery.isBlank() || doc.displayName.contains(searchQuery, ignoreCase = true)
            val matchesFav = !filterFavoritesOnly || doc.isFavorite
            val matchesCol = selectedCollectionId == null || doc.collectionId == selectedCollectionId
            matchesQuery && matchesFav && matchesCol
        }
    }

    val recoveryDocs = remember(documents) { documents.filter { it.hasUnsavedRecovery } }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "PDF Studio",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Local-first document workspace",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = { openPdfLauncher.launch(arrayOf("application/pdf")) },
                    modifier = Modifier.testTag("home_open_pdf_top_btn")
                ) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open")
                }
            }
        }

        // Recovery Notice if any document has pending unsaved annotations
        if (recoveryDocs.isNotEmpty()) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Filled.Warning, contentDescription = "Recovery available", tint = MaterialTheme.colorScheme.primary)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Unsaved edits preserved", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text(
                                "${recoveryDocs.first().displayName} has pending annotations ready to resume or save.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        TextButton(onClick = {
                            viewModel.openDocument(recoveryDocs.first().id)
                            onOpenReader()
                        }) {
                            Text("Resume")
                        }
                    }
                }
            }
        }

        // Editorial Workspace Hero Banner
        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(152.dp)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Image(
                        painter = painterResource(id = R.drawable.img_workspace_hero_1796451420942),
                        contentDescription = "Minimal paper workspace graphic",
                        contentScale = ContentScale.Crop,
                        alpha = 0.85f,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                                        MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.fillMaxWidth(0.72f)) {
                            Text(
                                text = "Read, edit, scan & verify.",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Non-destructive editing, Hindi & English OCR, and cryptographic signature inspection.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onOpenScanner,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("hero_scan_btn")
                            ) {
                                Icon(Icons.Filled.DocumentScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Scan Document")
                            }
                            OutlinedButton(
                                onClick = { showCreateDialog = true },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("hero_new_pdf_btn")
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("New")
                            }
                        }
                    }
                }
            }
        }

        // Quick Action Tiles
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickActionTile(
                    icon = Icons.Filled.FolderOpen,
                    label = "Open PDF",
                    onClick = { openPdfLauncher.launch(arrayOf("application/pdf")) },
                    modifier = Modifier.weight(1f).testTag("quick_open_pdf")
                )
                QuickActionTile(
                    icon = Icons.Filled.DocumentScanner,
                    label = "Scanner",
                    onClick = onOpenScanner,
                    modifier = Modifier.weight(1f).testTag("quick_scanner")
                )
                QuickActionTile(
                    icon = Icons.Filled.Image,
                    label = "Images→PDF",
                    onClick = {
                        pickImagesLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.weight(1f).testTag("quick_images_to_pdf")
                )
                QuickActionTile(
                    icon = Icons.Filled.NoteAdd,
                    label = "Blank PDF",
                    onClick = { showCreateDialog = true },
                    modifier = Modifier.weight(1f).testTag("quick_blank_pdf")
                )
            }
        }

        // Search & Filter Bar
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search recent documents by name...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search") },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_search_input")
            )
        }

        // Filter Chips (All, Favorites, Custom Collections)
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = !filterFavoritesOnly && selectedCollectionId == null,
                        onClick = { filterFavoritesOnly = false; selectedCollectionId = null },
                        label = { Text("All (${documents.size})") }
                    )
                }
                item {
                    FilterChip(
                        selected = filterFavoritesOnly,
                        onClick = { filterFavoritesOnly = !filterFavoritesOnly; selectedCollectionId = null },
                        label = { Text("Favorites") }
                    )
                }
                items(collections) { col ->
                    FilterChip(
                        selected = selectedCollectionId == col.id,
                        onClick = {
                            selectedCollectionId = if (selectedCollectionId == col.id) null else col.id
                            filterFavoritesOnly = false
                        },
                        label = { Text(col.name) }
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (filterFavoritesOnly) "Favorite Documents" else "Recent Documents",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "${filteredDocs.size} item(s)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (filteredDocs.isEmpty()) {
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
                        Icon(
                            imageVector = Icons.Filled.FolderOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = if (documents.isEmpty()) "Your document studio is ready" else "No matching documents",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = if (documents.isEmpty()) {
                                "Open a PDF from your device, scan paper pages with automatic edge detection, or create a new document."
                            } else {
                                "Try clearing your search or filter selection."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(filteredDocs, key = { it.id }) { doc ->
                Box {
                    DocumentListCard(
                        doc = doc,
                        renderManager = viewModel.renderManager,
                        onClick = {
                            viewModel.openDocument(doc.id)
                            onOpenReader()
                        },
                        onToggleFavorite = { viewModel.toggleFavorite(doc) },
                        onMoreClick = { actionTargetDoc = doc }
                    )

                    DropdownMenu(
                        expanded = actionTargetDoc?.id == doc.id,
                        onDismissRequest = { actionTargetDoc = null }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Open in Reader") },
                            onClick = {
                                actionTargetDoc = null
                                viewModel.openDocument(doc.id)
                                onOpenReader()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Organize Pages") },
                            onClick = {
                                actionTargetDoc = null
                                viewModel.openDocument(doc.id)
                                onOpenOrganizer(doc.id)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Share PDF") },
                            onClick = {
                                actionTargetDoc = null
                                viewModel.buildShareIntent(doc.filePath)?.let { intent ->
                                    context.startActivity(Intent.createChooser(intent, "Share ${doc.displayName}"))
                                } ?: viewModel.postMessage("File unavailable for sharing.", isError = true)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Remove from Recents (Keep File)") },
                            onClick = {
                                actionTargetDoc = null
                                viewModel.removeFromWorkspace(doc, deleteLocalFile = false)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete Local Copy", color = MaterialTheme.colorScheme.error) },
                            onClick = {
                                actionTargetDoc = null
                                deleteConfirmDoc = doc
                            }
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }

    if (showCreateDialog) {
        CreatePdfDialog(
            onDismiss = { showCreateDialog = false },
            onCreateBlank = { title, pages, preset, landscape ->
                viewModel.createBlankPdf(title, pages, preset, landscape) { onOpenReader() }
            },
            onCreateText = { title, body, preset ->
                viewModel.createTextPdf(title, body, preset) { onOpenReader() }
            }
        )
    }

    deleteConfirmDoc?.let { doc ->
        AlertDialog(
            onDismissRequest = { deleteConfirmDoc = null },
            title = { Text("Delete local copy?") },
            text = {
                Text("This permanently deletes '${doc.displayName}' from PDF Studio's workspace storage. External original files on your device are not affected.")
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.removeFromWorkspace(doc, deleteLocalFile = true)
                    deleteConfirmDoc = null
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmDoc = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun QuickActionTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .height(78.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
