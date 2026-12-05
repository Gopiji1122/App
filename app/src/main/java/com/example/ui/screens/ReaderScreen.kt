package com.example.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.db.AnnotationEntity
import com.example.data.db.PageAppearanceMode
import com.example.data.db.ReaderViewMode
import com.example.pdf.AnnotationGeometry
import com.example.pdf.NormalizedPoint
import com.example.pdf.PageRenderResult
import com.example.pdf.RedactionRect
import com.example.ui.StudioViewModel
import java.io.File
import java.util.Locale
import kotlin.math.hypot

private enum class ReaderToolMode(val label: String) {
    READ("Read"),
    ANNOTATE("Annotate"),
    REDACT("Redact")
}

private enum class AnnotationBrush(val label: String, val typeKey: String) {
    HIGHLIGHT("Highlight", "HIGHLIGHT"),
    UNDERLINE("Underline", "UNDERLINE"),
    STRIKETHROUGH("Strike", "STRIKETHROUGH"),
    PEN("Pen", "FREEHAND"),
    RECT("Box", "RECT"),
    CIRCLE("Circle", "CIRCLE"),
    ARROW("Arrow", "ARROW"),
    NOTE("Note", "NOTE"),
    TEXTBOX("Text", "TEXTBOX"),
    STAMP("Stamp", "STAMP"),
    MEASURE("Measure", "MEASUREMENT")
}

@Composable
fun ReaderScreen(
    viewModel: StudioViewModel,
    onBack: () -> Unit,
    onOpenOrganizer: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val active by viewModel.activeDocument.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val annotations by viewModel.activeAnnotations.collectAsStateWithLifecycle()
    val bookmarks by viewModel.activeBookmarks.collectAsStateWithLifecycle()
    val savedSignatures by viewModel.savedSignatures.collectAsStateWithLifecycle()
    val undoRedo by viewModel.canUndoRedo.collectAsStateWithLifecycle()

    BackHandler { onBack() }

    val docState = active
    if (docState == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("No document open", style = MaterialTheme.typography.titleMedium)
                Button(onClick = onBack) { Text("Return to Workspace") }
            }
        }
        return
    }

    if (docState.needsPassword) {
        var passInput by remember { mutableStateOf("") }
        Box(
            modifier = modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Password Protected PDF", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Enter the password to unlock '${docState.entity.displayName}'. Password protection encrypts file access locally.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = passInput,
                        onValueChange = { passInput = it },
                        label = { Text("Document Password") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f)) { Text("Cancel") }
                        Button(
                            onClick = { viewModel.openDocument(docState.entity.id, passInput) },
                            modifier = Modifier.weight(1f)
                        ) { Text("Unlock") }
                    }
                }
            }
        }
        return
    }

    var toolMode by remember { mutableStateOf(ReaderToolMode.READ) }
    var activeBrush by remember { mutableStateOf(AnnotationBrush.HIGHLIGHT) }
    var activeColorHex by remember { mutableStateOf(0xFFFFD54FL) }
    var activeStampLabel by remember { mutableStateOf("APPROVED") }
    var showSearchBar by remember { mutableStateOf(false) }
    var searchText by remember { mutableStateOf(docState.searchQuery) }
    var reflowMode by remember { mutableStateOf(false) }

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }

    var showOverflowMenu by remember { mutableStateOf(false) }
    var showNavSheet by remember { mutableStateOf(false) }
    var showInfoSheet by remember { mutableStateOf(false) }
    var showFormSheet by remember { mutableStateOf(false) }
    var showSignSheet by remember { mutableStateOf(false) }
    var showAiSheet by remember { mutableStateOf(false) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var showAppearanceDialog by remember { mutableStateOf(false) }
    var showRedactConfirmDialog by remember { mutableStateOf(false) }
    var pendingTextNotePlacement by remember { mutableStateOf<Pair<AnnotationBrush, AnnotationGeometry>?>(null) }

    val pageCount = (docState.info?.pageCount ?: docState.entity.pageCount).coerceAtLeast(1)

    val pageColorFilter = remember(settings.pageAppearance) {
        when (settings.pageAppearance) {
            PageAppearanceMode.ORIGINAL -> null
            PageAppearanceMode.WARM_PAPER -> ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        1f, 0f, 0f, 0f, 0f,
                        0f, 0.97f, 0f, 0f, 0f,
                        0f, 0f, 0.90f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
            PageAppearanceMode.SEPIA -> ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        0.96f, 0.04f, 0f, 0f, 0f,
                        0.02f, 0.90f, 0f, 0f, 0f,
                        0f, 0.02f, 0.78f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
            PageAppearanceMode.NIGHT_INVERT -> ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        -0.92f, 0f, 0f, 0f, 240f,
                        0f, -0.92f, 0f, 0f, 240f,
                        0f, 0f, -0.92f, 0f, 245f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // Top Contextual Reader Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("reader_back_btn")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to workspace")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = docState.entity.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Page ${docState.currentPage + 1} of $pageCount • ${(zoomScale * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (docState.pageHistory.isNotEmpty()) {
                    IconButton(onClick = { viewModel.navigateBackInPageHistory() }) {
                        Icon(Icons.Filled.History, contentDescription = "Previous visited page")
                    }
                }
                IconButton(onClick = { showSearchBar = !showSearchBar }, modifier = Modifier.testTag("reader_search_btn")) {
                    Icon(Icons.Filled.Search, contentDescription = "Search inside PDF")
                }
                IconButton(
                    onClick = { onOpenOrganizer(docState.entity.id) },
                    modifier = Modifier.testTag("reader_organize_btn")
                ) {
                    Icon(Icons.Filled.GridView, contentDescription = "Organize pages")
                }
                IconButton(
                    onClick = { showSaveDialog = true },
                    modifier = Modifier.testTag("reader_save_btn")
                ) {
                    BadgedBox(
                        badge = {
                            if (annotations.isNotEmpty()) {
                                Badge { Text("${annotations.size}") }
                            }
                        }
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = "Save document")
                    }
                }
                Box {
                    IconButton(onClick = { showOverflowMenu = true }, modifier = Modifier.testTag("reader_more_btn")) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "More reader tools")
                    }
                    DropdownMenu(expanded = showOverflowMenu, onDismissRequest = { showOverflowMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(if (reflowMode) "Standard Page View" else "Text Reflow View") },
                            leadingIcon = { Icon(Icons.Filled.TextFields, contentDescription = null) },
                            onClick = { reflowMode = !reflowMode; showOverflowMenu = false }
                        )
                        DropdownMenuItem(
                            text = { Text(if (docState.isTtsSpeaking) "Stop Read Aloud" else "Read Page Aloud") },
                            leadingIcon = { Icon(if (docState.isTtsSpeaking) Icons.Filled.Stop else Icons.Filled.RecordVoiceOver, contentDescription = null) },
                            onClick = { viewModel.toggleReadAloud(); showOverflowMenu = false }
                        )
                        DropdownMenuItem(
                            text = { Text("View Mode & Appearance") },
                            onClick = { showAppearanceDialog = true; showOverflowMenu = false }
                        )
                        DropdownMenuItem(
                            text = { Text("Rotate View 90° (Temporary)") },
                            leadingIcon = { Icon(Icons.Filled.RotateRight, contentDescription = null) },
                            onClick = { viewModel.rotateViewOnly(); showOverflowMenu = false }
                        )
                        DropdownMenuItem(
                            text = { Text("Document Info & Metadata") },
                            leadingIcon = { Icon(Icons.Filled.Info, contentDescription = null) },
                            onClick = { showInfoSheet = true; showOverflowMenu = false }
                        )
                        DropdownMenuItem(
                            text = { Text("Print PDF") },
                            leadingIcon = { Icon(Icons.Filled.Print, contentDescription = null) },
                            onClick = {
                                showOverflowMenu = false
                                val realPath = docState.info?.filePath ?: docState.entity.filePath
                                viewModel.pdfEngine.printPdf(context, realPath, docState.entity.displayName)
                                    .onFailure { viewModel.postMessage(it.localizedMessage ?: "Print failed.", isError = true) }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Share PDF") },
                            leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                            onClick = {
                                showOverflowMenu = false
                                val realPath = docState.info?.filePath ?: docState.entity.filePath
                                viewModel.buildShareIntent(realPath)?.let { intent ->
                                    context.startActivity(Intent.createChooser(intent, "Share ${docState.entity.displayName}"))
                                }
                            }
                        )
                    }
                }
            }
        }

        // In-Document Search Bar
        if (showSearchBar) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = searchText,
                        onValueChange = { searchText = it },
                        placeholder = { Text("Find text in PDF...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = { viewModel.searchActiveDocument(searchText) }) { Text("Find") }
                    if (docState.searchMatches.isNotEmpty()) {
                        Text(
                            "${docState.activeSearchMatchIndex + 1}/${docState.searchMatches.size}",
                            style = MaterialTheme.typography.labelSmall
                        )
                        IconButton(onClick = { viewModel.stepSearchMatch(-1) }) {
                            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Previous match")
                        }
                        IconButton(onClick = { viewModel.stepSearchMatch(1) }) {
                            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Next match")
                        }
                    }
                    IconButton(onClick = { showSearchBar = false; viewModel.searchActiveDocument("") }) {
                        Icon(Icons.Filled.Close, contentDescription = "Close search")
                    }
                }
            }
        }

        // Contextual Annotate or Redact Sub-bar
        if (toolMode == ReaderToolMode.ANNOTATE) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LazyRow(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(AnnotationBrush.entries) { brush ->
                                FilterChip(
                                    selected = activeBrush == brush,
                                    onClick = { activeBrush = brush },
                                    label = { Text(brush.label) }
                                )
                            }
                        }
                        IconButton(onClick = { viewModel.undoAnnotation() }, enabled = undoRedo.first) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo annotation")
                        }
                        IconButton(onClick = { viewModel.redoAnnotation() }, enabled = undoRedo.second) {
                            Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo annotation")
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val palette = listOf(0xFFFFD54FL, 0xFFC84735L, 0xFF1F7A4DL, 0xFF2563EBL, 0xFF141923L)
                        palette.forEach { hex ->
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color(hex))
                                    .border(
                                        width = if (activeColorHex == hex) 2.5.dp else 1.dp,
                                        color = if (activeColorHex == hex) MaterialTheme.colorScheme.onSurface else Color.White,
                                        shape = CircleShape
                                    )
                                    .clickable { activeColorHex = hex }
                            )
                        }
                        if (activeBrush == AnnotationBrush.STAMP) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                items(listOf("APPROVED", "REVIEWED", "DRAFT", "REJECTED")) { st ->
                                    FilterChip(
                                        selected = activeStampLabel == st,
                                        onClick = { activeStampLabel = st },
                                        label = { Text(st) }
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = "Drag on page ${docState.currentPage + 1} to place ${activeBrush.label.lowercase()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        } else if (toolMode == ReaderToolMode.REDACT) {
            Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Permanent Redaction Mode", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
                        Text(
                            "Drag rectangles over sensitive areas (${docState.pendingRedactions.size} marked). Applying permanently strips underlying text.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (docState.pendingRedactions.isNotEmpty()) {
                        TextButton(onClick = { viewModel.clearPendingRedactions() }) { Text("Clear") }
                        Button(onClick = { showRedactConfirmDialog = true }) { Text("Apply") }
                    }
                }
            }
        }

        // Main PDF Viewport
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (reflowMode) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "Text Reflow — Page ${docState.currentPage + 1}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        "Note: Reflow displays extracted reading-order text for comfort; complex tables and graphics remain in standard Page View.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HorizontalDivider()
                    Text(
                        text = docState.currentPageText.ifBlank {
                            "No selectable text on page ${docState.currentPage + 1}. This page appears to be a scanned image — use Tools → On-Device OCR to extract Hindi/English text."
                        },
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            } else if (settings.readerViewMode == ReaderViewMode.CONTINUOUS && toolMode == ReaderToolMode.READ && zoomScale <= 1.02f) {
                val listState = rememberLazyListState(initialFirstVisibleItemIndex = docState.currentPage)
                LaunchedEffect(docState.currentPage) {
                    if (listState.firstVisibleItemIndex != docState.currentPage) {
                        listState.scrollToItem(docState.currentPage)
                    }
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTransformGestures { _, _, zoom, _ ->
                                if (zoom > 1.05f) {
                                    zoomScale = (zoomScale * zoom).coerceIn(1f, 4f)
                                }
                            }
                        },
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(pageCount) { idx ->
                        val pageAnns = remember(annotations, idx) { annotations.filter { it.pageIndex == idx } }
                        PdfRenderedPageCard(
                            viewModel = viewModel,
                            filePath = docState.entity.filePath,
                            pageIndex = idx,
                            rotationDegrees = docState.viewRotationDegrees,
                            colorFilter = pageColorFilter,
                            annotations = pageAnns,
                            redactions = docState.pendingRedactions.filter { it.pageIndex == idx },
                            toolMode = ReaderToolMode.READ,
                            activeBrush = activeBrush,
                            activeColorHex = activeColorHex,
                            onAnnotationGestureComplete = {},
                            onRedactionDrawn = {}
                        )
                    }
                }
            } else {
                // Single-page interactive canvas (zoomable, pannable, annotatable, redactable)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(toolMode) {
                            if (toolMode == ReaderToolMode.READ) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val newScale = (zoomScale * zoom).coerceIn(1f, 4.5f)
                                    zoomScale = newScale
                                    panOffset = if (newScale > 1.02f) {
                                        Offset(
                                            (panOffset.x + pan.x).coerceIn(-900f, 900f),
                                            (panOffset.y + pan.y).coerceIn(-1200f, 1200f)
                                        )
                                    } else Offset.Zero
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    val pageAnns = remember(annotations, docState.currentPage) {
                        annotations.filter { it.pageIndex == docState.currentPage }
                    }
                    Box(
                        modifier = Modifier
                            .padding(12.dp)
                            .graphicsLayer(
                                scaleX = zoomScale,
                                scaleY = zoomScale,
                                translationX = panOffset.x,
                                translationY = panOffset.y
                            )
                    ) {
                        PdfRenderedPageCard(
                            viewModel = viewModel,
                            filePath = docState.entity.filePath,
                            pageIndex = docState.currentPage,
                            rotationDegrees = docState.viewRotationDegrees,
                            colorFilter = pageColorFilter,
                            annotations = pageAnns,
                            redactions = docState.pendingRedactions.filter { it.pageIndex == docState.currentPage },
                            toolMode = toolMode,
                            activeBrush = activeBrush,
                            activeColorHex = activeColorHex,
                            onAnnotationGestureComplete = { geom ->
                                if (activeBrush == AnnotationBrush.NOTE || activeBrush == AnnotationBrush.TEXTBOX) {
                                    pendingTextNotePlacement = activeBrush to geom
                                } else {
                                    val textContent = when (activeBrush) {
                                        AnnotationBrush.STAMP -> activeStampLabel
                                        AnnotationBrush.MEASURE -> {
                                            val distNorm = hypot(geom.right - geom.left, geom.bottom - geom.top)
                                            val pageWmm = docState.info?.pages?.getOrNull(docState.currentPage)?.widthMm ?: 210
                                            val estMm = distNorm * pageWmm
                                            String.format(Locale.US, "~%.1f mm (est.)", estMm)
                                        }
                                        else -> ""
                                    }
                                    viewModel.addAnnotation(
                                        AnnotationEntity(
                                            documentId = docState.entity.id,
                                            pageIndex = docState.currentPage,
                                            type = activeBrush.typeKey,
                                            colorHex = activeColorHex,
                                            opacity = if (activeBrush == AnnotationBrush.HIGHLIGHT) 0.38f else 0.92f,
                                            strokeWidth = if (activeBrush == AnnotationBrush.PEN) 3.5f else 2.5f,
                                            normalizedGeometryJson = geom.toJson(),
                                            textContent = textContent
                                        )
                                    )
                                }
                            },
                            onRedactionDrawn = { rect ->
                                viewModel.addPendingRedaction(rect)
                            }
                        )
                    }

                    if (zoomScale > 1.05f) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(12.dp)
                                .clickable { zoomScale = 1f; panOffset = Offset.Zero }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Filled.ZoomOutMap, contentDescription = "Reset zoom", modifier = Modifier.size(16.dp))
                                Text("Fit Page", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }

        // Page Slider Strip
        if (pageCount > 1) {
            Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("${docState.currentPage + 1}", style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = docState.currentPage.toFloat(),
                        onValueChange = { viewModel.goToPage(it.toInt()) },
                        valueRange = 0f..(pageCount - 1).toFloat(),
                        modifier = Modifier.weight(1f)
                    )
                    Text("$pageCount", style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        // Bottom Contextual Studio Dock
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
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically
            ) {
                DockToolButton(
                    icon = Icons.Filled.Bookmarks,
                    label = "Navigate",
                    selected = false,
                    onClick = { showNavSheet = true }
                )
                DockToolButton(
                    icon = Icons.Filled.Edit,
                    label = "Annotate",
                    selected = toolMode == ReaderToolMode.ANNOTATE,
                    onClick = {
                        toolMode = if (toolMode == ReaderToolMode.ANNOTATE) ReaderToolMode.READ else ReaderToolMode.ANNOTATE
                        zoomScale = 1f; panOffset = Offset.Zero; reflowMode = false
                    }
                )
                DockToolButton(
                    icon = Icons.Filled.ListAlt,
                    label = "Forms",
                    selected = false,
                    onClick = { showFormSheet = true }
                )
                DockToolButton(
                    icon = Icons.Filled.VerifiedUser,
                    label = "Sign",
                    selected = false,
                    onClick = { showSignSheet = true }
                )
                DockToolButton(
                    icon = Icons.Filled.Block,
                    label = "Redact",
                    selected = toolMode == ReaderToolMode.REDACT,
                    onClick = {
                        toolMode = if (toolMode == ReaderToolMode.REDACT) ReaderToolMode.READ else ReaderToolMode.REDACT
                        zoomScale = 1f; panOffset = Offset.Zero; reflowMode = false
                    }
                )
                if (settings.aiAssistanceEnabled) {
                    DockToolButton(
                        icon = Icons.Filled.AutoAwesome,
                        label = "AI",
                        selected = false,
                        onClick = { showAiSheet = true },
                        modifier = Modifier.testTag("reader_ai_btn")
                    )
                }
            }
        }
    }

    // ---- Sheets & Dialogs ----
    if (showNavSheet) {
        ReaderNavigationSheet(
            active = docState,
            bookmarks = bookmarks,
            annotations = annotations,
            onJumpToPage = { viewModel.goToPage(it) },
            onAddBookmark = { t, p -> viewModel.addBookmark(t, p) },
            onDeleteBookmark = { viewModel.deleteBookmark(it) },
            onToggleResolveAnnotation = { viewModel.toggleAnnotationResolved(it) },
            onDeleteAnnotation = { viewModel.deleteAnnotation(it) },
            onDismiss = { showNavSheet = false }
        )
    }

    if (showInfoSheet) {
        DocumentInfoAndMetadataSheet(
            active = docState,
            onSaveMetadata = { meta, replace -> viewModel.saveMetadata(meta, replace) },
            onDismiss = { showInfoSheet = false }
        )
    }

    if (showFormSheet) {
        FormFillerSheet(
            fields = docState.formFields,
            onSaveForm = { updated, replace -> viewModel.saveFormFields(updated, replace) },
            onDismiss = { showFormSheet = false }
        )
    }

    if (showSignSheet) {
        SigningAndVerificationSheet(
            viewModel = viewModel,
            active = docState,
            savedSignatures = savedSignatures,
            onPlaceVisualSignature = { sig ->
                val geom = AnnotationGeometry(left = 0.55f, top = 0.78f, right = 0.88f, bottom = 0.88f, imagePath = sig.imagePath)
                viewModel.addAnnotation(
                    AnnotationEntity(
                        documentId = docState.entity.id,
                        pageIndex = docState.currentPage,
                        type = "SIGNATURE",
                        colorHex = 0xFF141923L,
                        opacity = 1f,
                        normalizedGeometryJson = geom.toJson(),
                        textContent = sig.label
                    )
                )
                viewModel.postMessage("Placed visual signature on page ${docState.currentPage + 1}. Tap Save to bake into PDF.")
            },
            onDismiss = { showSignSheet = false }
        )
    }

    if (showAiSheet) {
        DocumentAiAssistantSheet(
            viewModel = viewModel,
            active = docState,
            onDismiss = { showAiSheet = false }
        )
    }

    if (showSaveDialog) {
        var customName by remember { mutableStateOf("${File(docState.entity.displayName).nameWithoutExtension}_edited") }
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("Save Document (Non-Destructive)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        if (annotations.isEmpty()) "No pending annotations to bake. You can still save a copy."
                        else "${annotations.size} annotation(s) will be embedded into the saved PDF.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (docState.info?.hasSignatures == true) {
                        Text(
                            "Warning: This PDF contains digital signatures. Saving edits or replacing the original will invalidate existing cryptographic signatures.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    OutlinedTextField(
                        value = customName,
                        onValueChange = { customName = it },
                        label = { Text("Save Copy As") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    showSaveDialog = false
                    viewModel.saveAnnotationsToPdf(replaceOriginal = false, customName = customName)
                }) { Text("Save as Copy") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        showSaveDialog = false
                        viewModel.saveAnnotationsToPdf(replaceOriginal = true)
                    }) { Text("Replace Original", color = MaterialTheme.colorScheme.error) }
                    TextButton(onClick = { showSaveDialog = false }) { Text("Cancel") }
                }
            }
        )
    }

    if (showAppearanceDialog) {
        AlertDialog(
            onDismissRequest = { showAppearanceDialog = false },
            title = { Text("Reading Mode & Appearance") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Page Scroll Mode", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(ReaderViewMode.CONTINUOUS to "Continuous", ReaderViewMode.SINGLE_PAGE to "Single Page").forEach { (m, lbl) ->
                            FilterChip(
                                selected = settings.readerViewMode == m,
                                onClick = { viewModel.setReaderViewMode(m) },
                                label = { Text(lbl) }
                            )
                        }
                    }
                    Text("Page Viewing Theme (Does NOT alter original PDF)", style = MaterialTheme.typography.labelLarge)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        PageAppearanceMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.pageAppearance == mode,
                                onClick = { viewModel.setPageAppearance(mode) },
                                label = { Text(mode.name.replace("_", " ").lowercase().replaceFirstChar { it.uppercase() }) }
                            )
                        }
                    }
                }
            },
            confirmButton = { Button(onClick = { showAppearanceDialog = false }) { Text("Done") } }
        )
    }

    if (showRedactConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showRedactConfirmDialog = false },
            title = { Text("Apply Permanent Redaction?") },
            text = {
                Text(
                    "Redacted pages will be rasterized with opaque black masks and their underlying text streams permanently removed so redacted content cannot be searched, selected, or copied. A new redacted copy will be saved so your original stays untouched."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showRedactConfirmDialog = false
                    toolMode = ReaderToolMode.READ
                    viewModel.commitPermanentRedactions()
                }) { Text("Permanently Redact") }
            },
            dismissButton = { TextButton(onClick = { showRedactConfirmDialog = false }) { Text("Cancel") } }
        )
    }

    pendingTextNotePlacement?.let { (brush, geom) ->
        var noteText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pendingTextNotePlacement = null },
            title = { Text(if (brush == AnnotationBrush.NOTE) "Add Sticky Note" else "Insert Text Box") },
            text = {
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("Content") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.addAnnotation(
                            AnnotationEntity(
                                documentId = docState.entity.id,
                                pageIndex = docState.currentPage,
                                type = brush.typeKey,
                                colorHex = activeColorHex,
                                opacity = 0.96f,
                                normalizedGeometryJson = geom.toJson(),
                                textContent = noteText.trim()
                            )
                        )
                        pendingTextNotePlacement = null
                    },
                    enabled = noteText.isNotBlank()
                ) { Text("Place") }
            },
            dismissButton = { TextButton(onClick = { pendingTextNotePlacement = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun PdfRenderedPageCard(
    viewModel: StudioViewModel,
    filePath: String,
    pageIndex: Int,
    rotationDegrees: Int,
    colorFilter: ColorFilter?,
    annotations: List<AnnotationEntity>,
    redactions: List<RedactionRect>,
    toolMode: ReaderToolMode,
    activeBrush: AnnotationBrush,
    activeColorHex: Long,
    onAnnotationGestureComplete: (AnnotationGeometry) -> Unit,
    onRedactionDrawn: (RedactionRect) -> Unit
) {
    var renderResult by remember(filePath, pageIndex, rotationDegrees) { mutableStateOf<PageRenderResult?>(null) }
    var dragStart by remember { mutableStateOf<Offset?>(null) }
    var dragCurrent by remember { mutableStateOf<Offset?>(null) }
    var freehandPoints by remember { mutableStateOf<List<Offset>>(emptyList()) }

    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(Color.White)
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp))
    ) {
        val targetWidthPx = with(density) { (maxWidth.toPx() * 1.6f).toInt().coerceIn(720, 2000) }

        LaunchedEffect(filePath, pageIndex, targetWidthPx, rotationDegrees) {
            renderResult = viewModel.renderManager.renderPage(filePath, pageIndex, targetWidthPx, rotationDegrees)
        }

        when (val res = renderResult) {
            null -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.71f),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                }
            }
            is PageRenderResult.Error -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(res.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
            }
            is PageRenderResult.Success -> {
                val aspect = (res.bitmap.width.toFloat() / res.bitmap.height.coerceAtLeast(1)).coerceIn(0.4f, 2.5f)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(aspect)
                        .pointerInput(toolMode, activeBrush, pageIndex) {
                            if (toolMode != ReaderToolMode.READ) {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        dragStart = start
                                        dragCurrent = start
                                        if (toolMode == ReaderToolMode.ANNOTATE && activeBrush == AnnotationBrush.PEN) {
                                            freehandPoints = listOf(start)
                                        }
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        dragCurrent = change.position
                                        if (toolMode == ReaderToolMode.ANNOTATE && activeBrush == AnnotationBrush.PEN) {
                                            freehandPoints = freehandPoints + change.position
                                        }
                                    },
                                    onDragEnd = {
                                        val w = size.width.coerceAtLeast(1).toFloat()
                                        val h = size.height.coerceAtLeast(1).toFloat()
                                        val s = dragStart
                                        val e = dragCurrent
                                        if (s != null && e != null) {
                                            if (toolMode == ReaderToolMode.REDACT) {
                                                onRedactionDrawn(
                                                    RedactionRect(
                                                        pageIndex = pageIndex,
                                                        leftNorm = (minOf(s.x, e.x) / w).coerceIn(0f, 1f),
                                                        topNorm = (minOf(s.y, e.y) / h).coerceIn(0f, 1f),
                                                        rightNorm = (maxOf(s.x, e.x) / w).coerceIn(0f, 1f),
                                                        bottomNorm = (maxOf(s.y, e.y) / h).coerceIn(0f, 1f)
                                                    )
                                                )
                                            } else if (activeBrush == AnnotationBrush.PEN) {
                                                val normPts = freehandPoints.map {
                                                    NormalizedPoint((it.x / w).coerceIn(0f, 1f), (it.y / h).coerceIn(0f, 1f))
                                                }
                                                onAnnotationGestureComplete(AnnotationGeometry(points = normPts))
                                            } else {
                                                onAnnotationGestureComplete(
                                                    AnnotationGeometry(
                                                        left = (s.x / w).coerceIn(0f, 1f),
                                                        top = (s.y / h).coerceIn(0f, 1f),
                                                        right = (e.x / w).coerceIn(0f, 1f),
                                                        bottom = (e.y / h).coerceIn(0f, 1f)
                                                    )
                                                )
                                            }
                                        }
                                        dragStart = null
                                        dragCurrent = null
                                        freehandPoints = emptyList()
                                    }
                                )
                            }
                        }
                ) {
                    Image(
                        bitmap = res.bitmap.asImageBitmap(),
                        contentDescription = "PDF Page ${pageIndex + 1}",
                        contentScale = ContentScale.FillBounds,
                        colorFilter = colorFilter,
                        modifier = Modifier.fillMaxSize()
                    )

                    // Render stored visual signatures, annotations, pending redactions, and active drag stroke
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cw = size.width
                        val ch = size.height

                        for (ann in annotations) {
                            val geom = AnnotationGeometry.fromJson(ann.normalizedGeometryJson)
                            val c = Color(ann.colorHex).copy(alpha = ann.opacity.coerceIn(0.15f, 1f))
                            val l = minOf(geom.left, geom.right) * cw
                            val t = minOf(geom.top, geom.bottom) * ch
                            val r = maxOf(geom.left, geom.right) * cw
                            val b = maxOf(geom.top, geom.bottom) * ch
                            val rw = (r - l).coerceAtLeast(24f)
                            val rh = (b - t).coerceAtLeast(18f)

                            when (ann.type) {
                                "HIGHLIGHT" -> drawRect(color = c, topLeft = Offset(l, t), size = Size(rw, rh))
                                "UNDERLINE" -> drawLine(color = c, start = Offset(l, b), end = Offset(r, b), strokeWidth = 4f)
                                "STRIKETHROUGH" -> drawLine(color = c, start = Offset(l, (t + b) / 2f), end = Offset(r, (t + b) / 2f), strokeWidth = 4f)
                                "RECT" -> drawRect(color = c, topLeft = Offset(l, t), size = Size(rw, rh), style = Stroke(width = 4f))
                                "CIRCLE" -> drawOval(color = c, topLeft = Offset(l, t), size = Size(rw, rh), style = Stroke(width = 4f))
                                "ARROW", "MEASUREMENT" -> drawLine(
                                    color = c,
                                    start = Offset(geom.left * cw, geom.top * ch),
                                    end = Offset(geom.right * cw, geom.bottom * ch),
                                    strokeWidth = 4.5f,
                                    cap = StrokeCap.Round
                                )
                                "FREEHAND" -> if (geom.points.size >= 2) {
                                    val path = Path().apply {
                                        moveTo(geom.points.first().x * cw, geom.points.first().y * ch)
                                        geom.points.drop(1).forEach { pt -> lineTo(pt.x * cw, pt.y * ch) }
                                    }
                                    drawPath(path, color = c, style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                                }
                                "NOTE", "TEXTBOX" -> {
                                    drawRect(color = Color(0xFFFFF8DC).copy(alpha = 0.92f), topLeft = Offset(l, t), size = Size(rw.coerceAtLeast(120f), rh.coerceAtLeast(36f)))
                                    drawRect(color = c, topLeft = Offset(l, t), size = Size(rw.coerceAtLeast(120f), rh.coerceAtLeast(36f)), style = Stroke(width = 2.5f))
                                }
                                "STAMP" -> {
                                    drawRect(color = c, topLeft = Offset(l, t), size = Size(rw.coerceAtLeast(140f), rh.coerceAtLeast(42f)), style = Stroke(width = 4f))
                                }
                                "SIGNATURE" -> {
                                    drawRect(color = Color(0xFF141923).copy(alpha = 0.25f), topLeft = Offset(l, t), size = Size(rw, rh), style = Stroke(width = 2f))
                                }
                            }
                        }

                        // Pending redaction preview overlays
                        for (reg in redactions) {
                            val l = reg.leftNorm * cw
                            val t = reg.topNorm * ch
                            val rw = ((reg.rightNorm - reg.leftNorm) * cw).coerceAtLeast(12f)
                            val rh = ((reg.bottomNorm - reg.topNorm) * ch).coerceAtLeast(12f)
                            drawRect(color = Color.Black.copy(alpha = 0.72f), topLeft = Offset(l, t), size = Size(rw, rh))
                            drawRect(
                                color = Color(0xFFE53935),
                                topLeft = Offset(l, t),
                                size = Size(rw, rh),
                                style = Stroke(width = 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
                            )
                        }

                        // Active live stroke / box preview
                        val ds = dragStart
                        val dc = dragCurrent
                        if (ds != null && dc != null) {
                            if (toolMode == ReaderToolMode.ANNOTATE && activeBrush == AnnotationBrush.PEN && freehandPoints.size >= 2) {
                                val path = Path().apply {
                                    moveTo(freehandPoints.first().x, freehandPoints.first().y)
                                    freehandPoints.drop(1).forEach { lineTo(it.x, it.y) }
                                }
                                drawPath(path, color = Color(activeColorHex), style = Stroke(width = 5f, cap = StrokeCap.Round))
                            } else {
                                val previewColor = if (toolMode == ReaderToolMode.REDACT) Color.Red else Color(activeColorHex)
                                drawRect(
                                    color = previewColor.copy(alpha = 0.35f),
                                    topLeft = Offset(minOf(ds.x, dc.x), minOf(ds.y, dc.y)),
                                    size = Size(kotlin.math.abs(dc.x - ds.x), kotlin.math.abs(dc.y - ds.y))
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DockToolButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(21.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = tint)
    }
}
