package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pdf.PagePlanEntry
import com.example.pdf.PageRangeParser
import com.example.pdf.PageSizePreset
import com.example.pdf.PageRenderResult
import com.example.ui.StudioViewModel
import java.io.File
import java.io.FileOutputStream

private data class OrganizerTile(
    val key: String,
    val entry: PagePlanEntry
)

@Composable
fun OrganizerScreen(
    viewModel: StudioViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val active by viewModel.activeDocument.collectAsStateWithLifecycle()
    BackHandler { onBack() }

    val docState = active ?: run {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Button(onClick = onBack) { Text("Back") }
        }
        return
    }

    val initialCount = (docState.info?.pageCount ?: docState.entity.pageCount).coerceAtLeast(1)
    val tiles = remember(docState.entity.id, initialCount) {
        mutableStateListOf<OrganizerTile>().apply {
            for (i in 0 until initialCount) {
                add(OrganizerTile("orig_$i", PagePlanEntry.Existing(sourceIndex = i)))
            }
        }
    }
    val undoSnapshots = remember { mutableStateListOf<List<OrganizerTile>>() }
    val selectedKeys = remember { mutableStateListOf<String>() }
    var rangeInput by remember { mutableStateOf("") }
    var showSaveConfirm by remember { mutableStateOf(false) }

    fun pushUndo() {
        undoSnapshots.add(tiles.toList())
        if (undoSnapshots.size > 15) undoSnapshots.removeAt(0)
    }

    val pickImageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val tmp = File(context.cacheDir, "org_img_${System.currentTimeMillis()}.jpg")
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tmp).use { output -> input.copyTo(output) }
                }
                pushUndo()
                tiles.add(OrganizerTile("img_${System.currentTimeMillis()}", PagePlanEntry.ImagePage(tmp.absolutePath)))
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // Header
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Page Organizer", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${tiles.size} page(s) • ${selectedKeys.size} selected",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = {
                        val prev = undoSnapshots.removeLastOrNull() ?: return@IconButton
                        tiles.clear()
                        tiles.addAll(prev)
                        selectedKeys.clear()
                    },
                    enabled = undoSnapshots.isNotEmpty()
                ) {
                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo page edit")
                }
                Button(
                    onClick = { showSaveConfirm = true },
                    enabled = tiles.isNotEmpty(),
                    modifier = Modifier.testTag("organizer_apply_btn")
                ) {
                    Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Apply")
                }
            }
        }

        // Range Selection Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = rangeInput,
                onValueChange = { rangeInput = it },
                placeholder = { Text("Select range e.g. 1-3, 5") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(onClick = {
                val parsed = PageRangeParser.parse(rangeInput, tiles.size)
                selectedKeys.clear()
                parsed.forEach { idx -> tiles.getOrNull(idx)?.let { selectedKeys.add(it.key) } }
            }) { Text("Select") }
            TextButton(onClick = {
                if (selectedKeys.size == tiles.size) selectedKeys.clear()
                else {
                    selectedKeys.clear()
                    selectedKeys.addAll(tiles.map { it.key })
                }
            }) { Text(if (selectedKeys.size == tiles.size) "None" else "All") }
        }

        // Thumbnail Grid
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 112.dp),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f)
        ) {
            itemsIndexed(tiles, key = { _, item -> item.key }) { index, tile ->
                val isSelected = tile.key in selectedKeys
                OrganizerPageCard(
                    viewModel = viewModel,
                    filePath = docState.entity.filePath,
                    displayNumber = index + 1,
                    entry = tile.entry,
                    selected = isSelected,
                    onClick = {
                        if (isSelected) selectedKeys.remove(tile.key) else selectedKeys.add(tile.key)
                    }
                )
            }
        }

        // Bottom Organizer Actions Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                IconButton(
                    onClick = {
                        val firstIdx = tiles.indexOfFirst { it.key in selectedKeys }
                        if (firstIdx > 0) {
                            pushUndo()
                            val item = tiles.removeAt(firstIdx)
                            tiles.add(firstIdx - 1, item)
                        }
                    },
                    enabled = selectedKeys.size == 1
                ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Move page earlier") }

                IconButton(
                    onClick = {
                        val firstIdx = tiles.indexOfFirst { it.key in selectedKeys }
                        if (firstIdx in 0 until tiles.lastIndex) {
                            pushUndo()
                            val item = tiles.removeAt(firstIdx)
                            tiles.add(firstIdx + 1, item)
                        }
                    },
                    enabled = selectedKeys.size == 1
                ) { Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Move page later") }

                IconButton(
                    onClick = {
                        pushUndo()
                        for (i in tiles.indices) {
                            val t = tiles[i]
                            if (t.key in selectedKeys && t.entry is PagePlanEntry.Existing) {
                                tiles[i] = t.copy(entry = t.entry.copy(addedRotation = (t.entry.addedRotation + 90) % 360))
                            }
                        }
                    },
                    enabled = selectedKeys.isNotEmpty()
                ) { Icon(Icons.Filled.RotateRight, contentDescription = "Rotate selected 90 degrees") }

                IconButton(
                    onClick = {
                        pushUndo()
                        for (i in tiles.indices) {
                            val t = tiles[i]
                            if (t.key in selectedKeys && t.entry is PagePlanEntry.Existing) {
                                val nextCrop = if (t.entry.cropMarginPercent >= 0.1f) 0f else t.entry.cropMarginPercent + 0.05f
                                tiles[i] = t.copy(entry = t.entry.copy(cropMarginPercent = nextCrop))
                            }
                        }
                    },
                    enabled = selectedKeys.isNotEmpty()
                ) { Icon(Icons.Filled.Crop, contentDescription = "Toggle margin crop") }

                IconButton(
                    onClick = {
                        pushUndo()
                        val toDup = tiles.filter { it.key in selectedKeys }
                        toDup.forEach { d ->
                            tiles.add(d.copy(key = "dup_${System.currentTimeMillis()}_${tiles.size}"))
                        }
                    },
                    enabled = selectedKeys.isNotEmpty()
                ) { Icon(Icons.Filled.ContentCopy, contentDescription = "Duplicate selected") }

                IconButton(
                    onClick = {
                        pushUndo()
                        tiles.add(OrganizerTile("blank_${System.currentTimeMillis()}", PagePlanEntry.Blank(PageSizePreset.A4)))
                    }
                ) { Icon(Icons.Filled.AddBox, contentDescription = "Insert blank A4 page") }

                IconButton(
                    onClick = {
                        pickImageLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                ) { Icon(Icons.Filled.Image, contentDescription = "Insert image page") }

                IconButton(
                    onClick = {
                        if (tiles.size - selectedKeys.size < 1) {
                            viewModel.postMessage("A PDF must keep at least one page.", isError = true)
                            return@IconButton
                        }
                        pushUndo()
                        tiles.removeAll { it.key in selectedKeys }
                        selectedKeys.clear()
                    },
                    enabled = selectedKeys.isNotEmpty()
                ) { Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete selected pages", tint = MaterialTheme.colorScheme.error) }
            }
        }
    }

    if (showSaveConfirm) {
        AlertDialog(
            onDismissRequest = { showSaveConfirm = false },
            title = { Text("Save Organized Document (${tiles.size} pages)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Choose whether to save as a new copy (recommended) or replace the workspace original.")
                    if (docState.info?.hasSignatures == true) {
                        Text(
                            "Warning: Structural page changes invalidate existing cryptographic signatures.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    showSaveConfirm = false
                    viewModel.applyPageOrganization(tiles.map { it.entry }, replaceOriginal = false) { onBack() }
                }) { Text("Save as Copy") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        showSaveConfirm = false
                        viewModel.applyPageOrganization(tiles.map { it.entry }, replaceOriginal = true) { onBack() }
                    }) { Text("Replace Original", color = MaterialTheme.colorScheme.error) }
                    TextButton(onClick = { showSaveConfirm = false }) { Text("Cancel") }
                }
            }
        )
    }
}

@Composable
private fun OrganizerPageCard(
    viewModel: StudioViewModel,
    filePath: String,
    displayNumber: Int,
    entry: PagePlanEntry,
    selected: Boolean,
    onClick: () -> Unit
) {
    var bmp by remember(entry) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(entry, filePath) {
        bmp = when (entry) {
            is PagePlanEntry.Existing -> {
                val res = viewModel.renderManager.renderPage(filePath, entry.sourceIndex, 240, entry.addedRotation)
                (res as? PageRenderResult.Success)?.bitmap
            }
            is PagePlanEntry.ImagePage -> android.graphics.BitmapFactory.decodeFile(entry.imagePath)
            is PagePlanEntry.Blank -> null
        }
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.74f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                if (bmp != null) {
                    Image(
                        bitmap = bmp!!.asImageBitmap(),
                        contentDescription = "Page $displayNumber preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = if (entry is PagePlanEntry.Blank) "Blank\n${entry.preset.name}" else "Page $displayNumber",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.Gray
                    )
                }
                if (selected) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .size(20.dp)
                    )
                }
            }
            Spacer(Modifier.size(6.dp))
            val tag = when (entry) {
                is PagePlanEntry.Existing -> buildString {
                    append("$displayNumber")
                    if (entry.addedRotation != 0) append(" • ${entry.addedRotation}°")
                    if (entry.cropMarginPercent > 0f) append(" • Crop")
                }
                is PagePlanEntry.Blank -> "$displayNumber • Blank"
                is PagePlanEntry.ImagePage -> "$displayNumber • Image"
            }
            Text(tag, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
