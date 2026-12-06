package com.offlinepdf.studio.feature.reader

import android.graphics.Paint as AndroidPaint
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Slider
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.offlinepdf.studio.core.pdf.PdfCompressPreset
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.offlinepdf.studio.core.pdf.AcroFieldKind
import com.offlinepdf.studio.core.pdf.SignatureTrustStatus
import com.offlinepdf.studio.core.pdf.VerifiedSignatureWidgetPlacement
import com.offlinepdf.studio.core.pdf.DetectedSignatureWidget
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.ui.graphics.PathEffect
import androidx.core.content.FileProvider
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.outlined.AutoFixOff
import androidx.compose.material.icons.outlined.BorderColor
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CropSquare
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.FormatUnderlined
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material.icons.outlined.HorizontalRule
import androidx.compose.material.icons.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.BrandingWatermark
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.outlined.StrikethroughS
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.offlinepdf.studio.core.pdf.PdfAnnotationCoordinateMath
import com.offlinepdf.studio.core.pdf.PdfAnnotationTool
import com.offlinepdf.studio.core.pdf.PdfEditAnnotation
import com.offlinepdf.studio.core.pdf.PdfEditorMode
import com.offlinepdf.studio.core.pdf.PdfMarkupKind
import com.offlinepdf.studio.core.pdf.PdfNormPoint
import com.offlinepdf.studio.core.pdf.PdfShapeKind
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private val EditorAccent = Color(0xFF2B84F6)
private val EditorStageBg = Color(0xFF1E1F23)
private val EditorBarBg = Color(0xFF0E0F12)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfEditorScreen(
    uriString: String,
    initialAction: String? = null,
    startInReadMode: Boolean = false,
    onBackToViewer: () -> Unit,
    viewModel: PdfEditorViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var toastMessage by remember { mutableStateOf<String?>(null) }
    var toastIsError by remember { mutableStateOf(false) }
    var editorToolsMenuExpanded by remember { mutableStateOf(false) }

    val savePdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri -> if (uri != null) viewModel.saveAnnotatedCopyToUri(uri) }

    val insertImageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) viewModel.insertImageOntoCurrentPage(uri) }

    val context = LocalContext.current
    var handledInitialAction by remember(uriString, initialAction) { mutableStateOf(false) }

    val mergePdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.mergeExternalPdfIntoDraft(uri) }

    val saveProtectedLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri -> if (uri != null) viewModel.exportProtectedCopyToUri(uri) }

    val pickCaCertLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.importTrustedCaCert(uri) }

    var pendingTessLang by remember { mutableStateOf("eng") }
    val pickTessDataLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.importOcrTrainedData(uri, pendingTessLang) }

    val saveExtractedTxtLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri -> if (uri != null) viewModel.exportExtractedTextToUri(uri) }

    val exportImagesZipLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> if (uri != null) viewModel.exportDraftImagesToUri(uri) }

    val exportSingleImageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("image/jpeg")
    ) { uri -> if (uri != null) viewModel.exportDraftImagesToUri(uri) }

    val ttsHelper = remember {
        PdfReadAloudHelper(context) { reading -> viewModel.setReadingAloudState(reading) }
    }
    DisposableEffect(Unit) {
        onDispose { ttsHelper.shutdown() }
    }
    LaunchedEffect(state.pendingReadAloudText) {
        val txt = state.pendingReadAloudText ?: return@LaunchedEffect
        if (txt.isEmpty()) ttsHelper.stop() else ttsHelper.speak(txt)
    }

    LaunchedEffect(uriString, startInReadMode) {
        viewModel.setReadMode(startInReadMode)
    }

    LaunchedEffect(state.pendingShareFilePath) {
        val path = state.pendingShareFilePath ?: return@LaunchedEffect
        runCatching {
            val file = java.io.File(path)
            if (file.exists()) {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri("PDF", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Share PDF"))
            }
        }
        viewModel.consumePendingShareFile()
    }

    LaunchedEffect(state.pendingPrintFilePath) {
        val path = state.pendingPrintFilePath ?: return@LaunchedEffect
        PdfPrintHelper.printPdfFile(context, java.io.File(path), state.documentTitle)
        viewModel.consumePendingPrintFile()
    }

    LaunchedEffect(state.isLoading, initialAction) {
        if (!state.isLoading && !handledInitialAction && !initialAction.isNullOrBlank()) {
            handledInitialAction = true
            when (initialAction) {
                "ORGANIZE" -> viewModel.openPagesOrganizer()
                "SPLIT" -> viewModel.showSplitDialog(true)
                "MERGE" -> mergePdfLauncher.launch(arrayOf("application/pdf"))
                "WATERMARK" -> viewModel.showWatermarkDialog(true)
                "PAGE_NUMBERS" -> viewModel.showPageNumbersDialog(true)
                "COMPRESS" -> viewModel.showCompressDialog(true)
                "VERIFY_SIGNATURE" -> viewModel.openSignatureVerifySheet()
                "PROTECT" -> viewModel.showProtectDialog(true)
                "UNLOCK" -> viewModel.showUnlockDialog(true)
                "METADATA" -> viewModel.openMetadataDialog()
                "PDF_TO_TEXT" -> viewModel.openTextAndOcrSheet(autoRunOcr = false)
                "OCR_PDF" -> viewModel.openTextAndOcrSheet(autoRunOcr = true)
                "PDF_TO_IMAGES" -> viewModel.showExportImagesDialog(true)
            }
        }
    }

    LaunchedEffect(uriString) {
        if (uriString.isNotBlank()) viewModel.openDocument(uriString)
    }

    LaunchedEffect(state.statusMessage, state.errorMessage) {
        val err = state.errorMessage
        val msg = err ?: state.statusMessage ?: return@LaunchedEffect
        toastIsError = err != null
        toastMessage = msg
        viewModel.clearMessages()
        delay(if (err != null) 2200L else 1500L)
        if (toastMessage == msg) toastMessage = null
    }

    BackHandler {
        viewModel.requestExit(onBackToViewer)
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // 1. Unified Desktop-Class Editor Header: Close | Title+Page | Undo/Redo | Save | ⋮ In-Place Tools
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EditorBarBg)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { viewModel.requestExit(onBackToViewer) }, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Outlined.Close, contentDescription = "Close Editor", tint = Color.White)
                    }
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                        Text(
                            text = state.documentTitle,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val statusTag = if (state.hasUnsavedChanges || state.hasDraftEdits) "Draft • Unsaved" else "Ready"
                        Text(
                            text = "$statusTag • ${state.currentPage + 1}/${state.pageCount.coerceAtLeast(1)}",
                            color = if (state.hasUnsavedChanges || state.hasDraftEdits) Color(0xFF4ADE80) else Color(0xFF9CA3AF),
                            fontSize = 11.sp,
                            maxLines = 1
                        )
                    }
                    IconButton(onClick = { viewModel.toggleReadAloud() }, modifier = Modifier.size(34.dp)) {
                        Icon(
                            if (state.isReadingAloud) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp,
                            contentDescription = "Read Aloud",
                            tint = if (state.isReadingAloud) Color(0xFF38BDF8) else Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    if (state.isReadMode) {
                        Surface(
                            onClick = { viewModel.setReadMode(false) },
                            shape = RoundedCornerShape(16.dp),
                            color = EditorAccent,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Outlined.Edit, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                                Text("Edit", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                            }
                        }
                    } else {
                        IconButton(onClick = { viewModel.undo() }, enabled = state.canUndo, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "Undo", tint = if (state.canUndo) Color.White else Color.DarkGray, modifier = Modifier.size(19.dp))
                        }
                        IconButton(onClick = { viewModel.redo() }, enabled = state.canRedo, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.AutoMirrored.Outlined.Redo, contentDescription = "Redo", tint = if (state.canRedo) Color.White else Color.DarkGray, modifier = Modifier.size(19.dp))
                        }
                        Surface(
                            onClick = { savePdfLauncher.launch(viewModel.suggestedSaveFileName()) },
                            shape = RoundedCornerShape(16.dp),
                            color = EditorAccent,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Outlined.Save, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                                Text("Save", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                    Box {
                        IconButton(onClick = { editorToolsMenuExpanded = true }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "Integrated Tools", tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                        DropdownMenu(
                            expanded = editorToolsMenuExpanded,
                            onDismissRequest = { editorToolsMenuExpanded = false }
                        ) {
                            if (state.isReadMode) {
                                DropdownMenuItem(
                                    text = { Text("Save to file") },
                                    leadingIcon = { Icon(Icons.Outlined.Save, null) },
                                    onClick = { editorToolsMenuExpanded = false; savePdfLauncher.launch(viewModel.suggestedSaveFileName()) }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (state.invertPdfColors) "Theme: Night On" else "Theme") },
                                    leadingIcon = { Icon(Icons.Outlined.DarkMode, null) },
                                    onClick = { editorToolsMenuExpanded = false; viewModel.toggleInvertPdfTheme() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Bookmark") },
                                    leadingIcon = { Icon(Icons.Outlined.BookmarkBorder, null) },
                                    onClick = { editorToolsMenuExpanded = false; viewModel.openBookmarksSheet(true) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Verify Digital Sign") },
                                    leadingIcon = { Icon(Icons.Outlined.VerifiedUser, null) },
                                    onClick = { editorToolsMenuExpanded = false; viewModel.openSignatureVerifySheet() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Share") },
                                    leadingIcon = { Icon(Icons.Outlined.Share, null) },
                                    onClick = { editorToolsMenuExpanded = false; viewModel.prepareShareCurrentPdf() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Info") },
                                    leadingIcon = { Icon(Icons.Outlined.Info, null) },
                                    onClick = { editorToolsMenuExpanded = false; viewModel.showInfoDialog(true) }
                                )
                            } else {
                            DropdownMenuItem(
                                text = { Text("Organize Pages (In-Place)") },
                                leadingIcon = { Icon(Icons.Outlined.GridView, null) },
                                onClick = { editorToolsMenuExpanded = false; viewModel.openPagesOrganizer() }
                            )
                            DropdownMenuItem(
                                text = { Text("Split / Extract Pages (In-Place)") },
                                leadingIcon = { Icon(Icons.Outlined.ContentCut, null) },
                                onClick = { editorToolsMenuExpanded = false; viewModel.showSplitDialog(true) }
                            )
                            DropdownMenuItem(
                                text = { Text("Add Blank Page") },
                                leadingIcon = { Icon(Icons.Outlined.NoteAdd, null) },
                                onClick = { editorToolsMenuExpanded = false; viewModel.appendBlankPageToDraft() }
                            )
                            DropdownMenuItem(
                                text = { Text("Merge Another PDF (In-Place)") },
                                leadingIcon = { Icon(Icons.Outlined.Layers, null) },
                                onClick = { editorToolsMenuExpanded = false; mergePdfLauncher.launch(arrayOf("application/pdf")) }
                            )
                            DropdownMenuItem(
                                text = { Text("Add Watermark (In-Place)") },
                                leadingIcon = { Icon(Icons.Outlined.BrandingWatermark, null) },
                                onClick = { editorToolsMenuExpanded = false; viewModel.showWatermarkDialog(true) }
                            )
                            DropdownMenuItem(
                                text = { Text("Page Numbers & Header (In-Place)") },
                                leadingIcon = { Icon(Icons.Outlined.FormatListNumbered, null) },
                                onClick = { editorToolsMenuExpanded = false; viewModel.showPageNumbersDialog(true) }
                            )
                            DropdownMenuItem(
                                text = { Text("Compress Draft (In-Place)") },
                                leadingIcon = { Icon(Icons.Outlined.Compress, null) },
                                onClick = { editorToolsMenuExpanded = false; viewModel.showCompressDialog(true) }
                            )
                            DropdownMenuItem(
                                text = { Text("Comments & Objects (${state.annotations.size})") },
                                leadingIcon = { Icon(Icons.Outlined.ChatBubbleOutline, null) },
                                onClick = { editorToolsMenuExpanded = false; viewModel.openCommentsSheet(true) }
                            )
                            DropdownMenuItem(
                                text = { Text("Fill Interactive Forms (AcroForm)") },
                                leadingIcon = { Icon(Icons.Outlined.Description, null) },
                                onClick = { editorToolsMenuExpanded = false; viewModel.openAcroFormSheet() }
                            )
                            DropdownMenuItem(
                                text = { Text("Permanent Redaction (Remove Content)") },
                                leadingIcon = { Icon(Icons.Outlined.AutoFixOff, null) },
                                onClick = { editorToolsMenuExpanded = false; viewModel.showPermanentRedactDialog(true) }
                            )
                            DropdownMenuItem(
                                text = { Text("Verify Digital Signature") },
                                leadingIcon = { Icon(Icons.Outlined.VerifiedUser, null) },
                                onClick = { editorToolsMenuExpanded = false; viewModel.openSignatureVerifySheet() }
                            )
                            DropdownMenuItem(
                                text = { Text("Protect PDF (AES-256)") },
                                leadingIcon = { Icon(Icons.Outlined.Lock, null) },
                                onClick = { editorToolsMenuExpanded = false; viewModel.showProtectDialog(true) }
                            )
                            DropdownMenuItem(
                                text = { Text("Edit Metadata") },
                                leadingIcon = { Icon(Icons.Outlined.Info, null) },
                                onClick = { editorToolsMenuExpanded = false; viewModel.openMetadataDialog() }
                            )
                            DropdownMenuItem(
                                text = { Text("Unlock PDF (Remove Password)") },
                                leadingIcon = { Icon(Icons.Outlined.LockOpen, null) },
                                onClick = { editorToolsMenuExpanded = false; viewModel.showUnlockDialog(true) }
                            )
                            DropdownMenuItem(
                                text = { Text("PDF to Text (.TXT)") },
                                leadingIcon = { Icon(Icons.Outlined.Description, null) },
                                onClick = { editorToolsMenuExpanded = false; viewModel.openTextAndOcrSheet(autoRunOcr = false) }
                            )
                            DropdownMenuItem(
                                text = { Text("Offline OCR (EN + HI)") },
                                leadingIcon = { Icon(Icons.Outlined.TextFields, null) },
                                onClick = { editorToolsMenuExpanded = false; viewModel.openTextAndOcrSheet(autoRunOcr = true) }
                            )
                            DropdownMenuItem(
                                text = { Text("Export Pages to Images") },
                                leadingIcon = { Icon(Icons.Outlined.Image, null) },
                                onClick = { editorToolsMenuExpanded = false; viewModel.showExportImagesDialog(true) }
                            )
                            }
                        }
                    }
                }

                // 8-Category Horizontal Strip: Select | Text | Image | Annotate | Draw | Signature | Forms | Pages
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF15171D))
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EditorCategory.entries.forEach { cat ->
                        val selected = state.activeCategory == cat
                        Surface(
                            onClick = { viewModel.selectCategory(cat) },
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) EditorAccent else Color(0xFF23252F)
                        ) {
                            Text(
                                text = cat.label,
                                color = if (selected) Color.White else Color(0xFFB8BCC6),
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            // 2. Main Interactive PDF Page Stage
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(EditorStageBg),
                contentAlignment = Alignment.Center
            ) {
                when {
                    state.isLoading -> CircularProgressIndicator(color = EditorAccent)
                    state.currentPageBitmap != null -> {
                        InteractivePdfAnnotationCanvas(
                            bitmap = state.currentPageBitmap!!,
                            annotations = state.currentPageAnnotations,
                            selectedAnnotationId = state.selectedAnnotationId,
                            imageBitmaps = state.imageBitmaps,
                        verifiedWidgets = state.verifiedSignatureWidgets.filter { it.pageIndex == state.currentPage },
                        detectedSigWidgets = state.detectedSignatureWidgets.filter { it.pageIndex == state.currentPage },
                            activeTool = state.activeTool,
                            activeColorArgb = state.activeColorArgb,
                            strokeWidthPt = state.strokeWidthPt,
                            onTap = viewModel::onCanvasTap,
                            onSelectObject = viewModel::selectObjectById,
                            onBeginObjectDrag = viewModel::beginObjectDragUndoSnapshot,
                            onMoveObject = viewModel::moveSelectedObjectLive,
                            onResizeObject = viewModel::resizeSelectedObjectLive,
                            onMarkupDrag = viewModel::addMarkupDrag,
                            onInkStroke = viewModel::addInkStroke,
                            onShapeDrag = viewModel::addShapeDrag
                        )
                    }
                    else -> Text(state.errorMessage ?: "Unable to render PDF", color = Color.LightGray)
                }

                // Foxit-style floating "Validate Signature" pill when user taps dotted signature widget
                if (state.activeValidateWidget != null) {
                    Surface(
                        onClick = { viewModel.openSignatureVerifySheet() },
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFF1F242D),
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 18.dp)
                    ) {
                        Text(
                            text = "Validate Signature",
                            color = Color.White,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                        )
                    }
                }

                // Floating Page Switcher Pill (< Page X / N >)
                if (state.pageCount > 1) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 10.dp),
                        shape = RoundedCornerShape(20.dp),
                        color = Color.Black.copy(alpha = 0.72f)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            IconButton(
                                onClick = { viewModel.previousPage() },
                                enabled = state.currentPage > 0,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.KeyboardArrowLeft,
                                    contentDescription = "Previous Page",
                                    tint = if (state.currentPage > 0) Color.White else Color.Gray
                                )
                            }
                            Text(
                                text = "Page ${state.currentPage + 1} / ${state.pageCount}",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                            IconButton(
                                onClick = { viewModel.nextPage() },
                                enabled = state.currentPage < state.pageCount - 1,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.KeyboardArrowRight,
                                    contentDescription = "Next Page",
                                    tint = if (state.currentPage < state.pageCount - 1) Color.White else Color.Gray
                                )
                            }
                        }
                    }
                }
            }

            // 2.5 Adobe-Style Selected Object 2-Row Formatting Bar (Text: B|I|U|TT|Ag|Align|BG; Image: ↺|↻|Opacity|Copy|Delete)
            val selObj = state.selectedAnnotation
            var showAlignRow by remember { mutableStateOf(false) }
            if (selObj is PdfEditAnnotation.FreeText || selObj is PdfEditAnnotation.ImageStamp) {
                Column(modifier = Modifier.fillMaxWidth().background(Color(0xFF141820))) {
                    if (selObj is PdfEditAnnotation.FreeText && showAlignRow) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
                        ) {
                            ProMiniPill("Left", selObj.alignment == 0) { viewModel.setSelectedTextAlignment(0) }
                            ProMiniPill("Center", selObj.alignment == 1) { viewModel.setSelectedTextAlignment(1) }
                            ProMiniPill("Right", selObj.alignment == 2) { viewModel.setSelectedTextAlignment(2) }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (selObj is PdfEditAnnotation.FreeText) {
                            ProMiniPill("Edit", true) { viewModel.startEditingSelectedText() }
                            ProMiniPill("B", selObj.isBold) { viewModel.toggleSelectedTextBold() }
                            ProMiniPill("I", selObj.isItalic) { viewModel.toggleSelectedTextItalic() }
                            ProMiniPill("U", selObj.isUnderline) { viewModel.toggleSelectedTextUnderline() }
                            ProMiniPill("A-", false) { viewModel.adjustSelectedTextFontSize(-2f) }
                            ProMiniPill("${selObj.fontSizePt.toInt()}pt", false) { viewModel.adjustSelectedTextFontSize(2f) }
                            ProMiniPill("A+", false) { viewModel.adjustSelectedTextFontSize(2f) }
                            ProMiniPill("Ag: ${selObj.fontFamily}", false) { viewModel.cycleSelectedTextFontFamily() }
                            ProMiniPill("Align", showAlignRow) { showAlignRow = !showAlignRow }
                            ProMiniPill(if (selObj.bgColorArgb == 0) "BG: Off" else "BG: On", selObj.bgColorArgb != 0) { viewModel.cycleSelectedTextBg() }
                        } else if (selObj is PdfEditAnnotation.ImageStamp) {
                            ProMiniPill("↺ -90°", false) { viewModel.rotateSelectedObject(-90f) }
                            ProMiniPill("↻ +90°", false) { viewModel.rotateSelectedObject(90f) }
                            ProMiniPill("100%", selObj.opacity >= 0.95f) { viewModel.setSelectedObjectOpacity(1.0f) }
                            ProMiniPill("70%", selObj.opacity in 0.6f..0.85f) { viewModel.setSelectedObjectOpacity(0.70f) }
                            ProMiniPill("40%", selObj.opacity < 0.6f) { viewModel.setSelectedObjectOpacity(0.40f) }
                        }
                        ProMiniPill("Duplicate", false) { viewModel.duplicateSelectedObject() }
                        ProMiniPill("Delete", false, isDanger = true) { viewModel.deleteSelectedObject() }
                    }
                }
            }

            if (!state.isReadMode) {
            // 3. Contextual Property Strip (Colors + Stroke/Font Size + Re-draw Signature)
            val showColorBar = state.activeTool != PdfAnnotationTool.PAN && state.activeTool != PdfAnnotationTool.ERASER
            if (showColorBar) {
                val palette = listOf(
                    android.graphics.Color.parseColor("#FFEB3B"),
                    android.graphics.Color.parseColor("#FF5252"),
                    android.graphics.Color.parseColor("#2B84F6"),
                    android.graphics.Color.parseColor("#4CAF50"),
                    android.graphics.Color.parseColor("#FF9800"),
                    android.graphics.Color.parseColor("#9C27B0"),
                    android.graphics.Color.parseColor("#111827")
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF16171C))
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    palette.forEach { argb ->
                        val sel = state.activeColorArgb == argb
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(if (sel) 2.5.dp else 1.dp, if (sel) Color.White else Color.Gray, CircleShape)
                                .clickable { viewModel.selectColor(argb) }
                        )
                    }

                    if (state.activeTool in setOf(PdfAnnotationTool.PEN, PdfAnnotationTool.RECTANGLE, PdfAnnotationTool.CIRCLE, PdfAnnotationTool.LINE, PdfAnnotationTool.ARROW, PdfAnnotationTool.REDACT)) {
                        Spacer(Modifier.width(6.dp))
                        listOf("S" to 1.8f, "M" to 3.0f, "L" to 5.2f).forEach { (lbl, w) ->
                            val sel = kotlin.math.abs(state.strokeWidthPt - w) < 0.5f
                            Surface(
                                onClick = { viewModel.setStrokeWidth(w) },
                                shape = RoundedCornerShape(12.dp),
                                color = if (sel) EditorAccent else Color(0xFF282A32)
                            ) {
                                Text(lbl, color = Color.White, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                            }
                        }
                    }

                    if (state.activeTool in setOf(PdfAnnotationTool.TEXT, PdfAnnotationTool.FILL_TEXT)) {
                        Spacer(Modifier.width(6.dp))
                        listOf("A-" to 11f, "A" to 14f, "A+" to 20f).forEach { (lbl, sz) ->
                            val sel = kotlin.math.abs(state.fontSizePt - sz) < 1f
                            Surface(
                                onClick = { viewModel.setFontSize(sz) },
                                shape = RoundedCornerShape(12.dp),
                                color = if (sel) EditorAccent else Color(0xFF282A32)
                            ) {
                                Text(lbl, color = Color.White, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                            }
                        }
                    }

                    if (state.activeTool == PdfAnnotationTool.SIGNATURE) {
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            onClick = { viewModel.openSignaturePad(true) },
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFF282A32)
                        ) {
                            Text(
                                text = if (state.hasSavedSignature) "Change Signature" else "Draw Signature",
                                color = EditorAccent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            // 4. Contextual Bottom Tool Strip driven by active 8-Category tab
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EditorBarBg)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (state.activeCategory) {
                    EditorCategory.SELECT -> {
                        EditorToolChip(Icons.Outlined.OpenWith, "Pan / Select", state.activeTool == PdfAnnotationTool.PAN) { viewModel.selectTool(PdfAnnotationTool.PAN) }
                        EditorToolChip(Icons.Outlined.ChatBubbleOutline, "Objects (${state.annotations.size})", false) { viewModel.openCommentsSheet(true) }
                        EditorToolChip(Icons.Outlined.AutoFixOff, "Erase Item", state.activeTool == PdfAnnotationTool.ERASER) { viewModel.selectTool(PdfAnnotationTool.ERASER) }
                    }
                    EditorCategory.TEXT -> {
                        EditorToolChip(Icons.Outlined.TextFields, "Add Text", state.activeTool == PdfAnnotationTool.TEXT) { viewModel.selectTool(PdfAnnotationTool.TEXT) }
                        EditorToolChip(Icons.Outlined.Title, "Form Text", state.activeTool == PdfAnnotationTool.FILL_TEXT) { viewModel.selectTool(PdfAnnotationTool.FILL_TEXT) }
                        EditorToolChip(Icons.Outlined.AutoFixOff, "Erase", state.activeTool == PdfAnnotationTool.ERASER) { viewModel.selectTool(PdfAnnotationTool.ERASER) }
                    }
                    EditorCategory.IMAGE -> {
                        EditorToolChip(Icons.Outlined.Image, "Insert Image", false) {
                            insertImageLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                        EditorToolChip(Icons.Outlined.OpenWith, "Pan", state.activeTool == PdfAnnotationTool.PAN) { viewModel.selectTool(PdfAnnotationTool.PAN) }
                    }
                    EditorCategory.ANNOTATE -> {
                        EditorToolChip(Icons.Outlined.BorderColor, "Highlight", state.activeTool == PdfAnnotationTool.HIGHLIGHT) { viewModel.selectTool(PdfAnnotationTool.HIGHLIGHT) }
                        EditorToolChip(Icons.Outlined.FormatUnderlined, "Underline", state.activeTool == PdfAnnotationTool.UNDERLINE) { viewModel.selectTool(PdfAnnotationTool.UNDERLINE) }
                        EditorToolChip(Icons.Outlined.StrikethroughS, "Strike", state.activeTool == PdfAnnotationTool.STRIKETHROUGH) { viewModel.selectTool(PdfAnnotationTool.STRIKETHROUGH) }
                        EditorToolChip(Icons.Outlined.StickyNote2, "Note", state.activeTool == PdfAnnotationTool.NOTE) { viewModel.selectTool(PdfAnnotationTool.NOTE) }
                        EditorToolChip(Icons.Outlined.CropSquare, "Box", state.activeTool == PdfAnnotationTool.RECTANGLE) { viewModel.selectTool(PdfAnnotationTool.RECTANGLE) }
                        EditorToolChip(Icons.Outlined.Circle, "Circle", state.activeTool == PdfAnnotationTool.CIRCLE) { viewModel.selectTool(PdfAnnotationTool.CIRCLE) }
                        EditorToolChip(Icons.AutoMirrored.Outlined.ArrowForward, "Arrow", state.activeTool == PdfAnnotationTool.ARROW) { viewModel.selectTool(PdfAnnotationTool.ARROW) }
                        EditorToolChip(Icons.Outlined.HorizontalRule, "Line", state.activeTool == PdfAnnotationTool.LINE) { viewModel.selectTool(PdfAnnotationTool.LINE) }
                    }
                    EditorCategory.DRAW -> {
                        EditorToolChip(Icons.Outlined.Draw, "Pen", state.activeTool == PdfAnnotationTool.PEN) { viewModel.selectTool(PdfAnnotationTool.PEN) }
                        EditorToolChip(Icons.Outlined.BorderColor, "Highlighter", state.activeTool == PdfAnnotationTool.HIGHLIGHT) { viewModel.selectTool(PdfAnnotationTool.HIGHLIGHT) }
                        EditorToolChip(Icons.Outlined.HorizontalRule, "Line", state.activeTool == PdfAnnotationTool.LINE) { viewModel.selectTool(PdfAnnotationTool.LINE) }
                        EditorToolChip(Icons.Outlined.AutoFixOff, "Eraser", state.activeTool == PdfAnnotationTool.ERASER) { viewModel.selectTool(PdfAnnotationTool.ERASER) }
                    }
                    EditorCategory.SIGNATURE -> {
                        EditorToolChip(Icons.Outlined.Gesture, "Visual Sign", state.activeTool == PdfAnnotationTool.SIGNATURE) { viewModel.selectTool(PdfAnnotationTool.SIGNATURE) }
                        EditorToolChip(Icons.Outlined.DateRange, "Insert Date", false) { viewModel.insertTodayDateStamp() }
                        EditorToolChip(Icons.Outlined.Check, "Check ✓", state.activeTool == PdfAnnotationTool.CHECKMARK) { viewModel.selectTool(PdfAnnotationTool.CHECKMARK) }
                        EditorToolChip(Icons.Outlined.Close, "Cross ✕", state.activeTool == PdfAnnotationTool.CROSS) { viewModel.selectTool(PdfAnnotationTool.CROSS) }
                    }
                    EditorCategory.FORMS -> {
                        EditorToolChip(Icons.Outlined.Description, "AcroForms", false) { viewModel.openAcroFormSheet() }
                        EditorToolChip(Icons.Outlined.Title, "Overlay Text", state.activeTool == PdfAnnotationTool.FILL_TEXT) { viewModel.selectTool(PdfAnnotationTool.FILL_TEXT) }
                        EditorToolChip(Icons.Outlined.Check, "Checkbox ✓", state.activeTool == PdfAnnotationTool.CHECKMARK) { viewModel.selectTool(PdfAnnotationTool.CHECKMARK) }
                        EditorToolChip(Icons.Outlined.Close, "Cross ✕", state.activeTool == PdfAnnotationTool.CROSS) { viewModel.selectTool(PdfAnnotationTool.CROSS) }
                        EditorToolChip(Icons.Outlined.AutoFixOff, "Erase", state.activeTool == PdfAnnotationTool.ERASER) { viewModel.selectTool(PdfAnnotationTool.ERASER) }
                    }
                    EditorCategory.PAGES -> {
                        EditorToolChip(Icons.Outlined.GridView, "Organize Grid", false) { viewModel.openPagesOrganizer() }
                        EditorToolChip(Icons.Outlined.NoteAdd, "+ Blank Page", false) { viewModel.appendBlankPageToDraft() }
                        EditorToolChip(Icons.Outlined.Layers, "+ Merge PDF", false) { mergePdfLauncher.launch(arrayOf("application/pdf")) }
                    }
                }
            }
            }
        }

        if (state.isSaving || state.isBusyTool) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(shape = RoundedCornerShape(16.dp), color = EditorBarBg) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp, color = EditorAccent)
                        Text(if (state.isSaving) "Saving PDF copy..." else state.busyMessage.ifBlank { "Updating draft..." }, color = Color.White, fontSize = 14.sp)
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = toastMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 96.dp, start = 20.dp, end = 20.dp)
        ) {
            toastMessage?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (toastIsError) Color(0xE6B3261E) else Color(0xE61F2229),
                    shadowElevation = 4.dp
                ) {
                    Text(
                        text = msg,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }
    }

    // Add / Edit Text Dialog
    if (state.pendingTextTap != null) {
        var textInput by remember(state.editingTextId, state.pendingTextTap) { mutableStateOf(state.editingInitialText) }
        AlertDialog(
            onDismissRequest = { viewModel.dismissTextDialog() },
            title = {
                Text(
                    when {
                        state.editingTextId != null -> "Edit Text"
                        state.editorMode == PdfEditorMode.FILL_AND_SIGN -> "Fill Form Field"
                        else -> "Add Text"
                    }
                )
            },
            text = {
                OutlinedTextField(
                    value = textInput,
                    onValueChange = { textInput = it },
                    label = { Text("Enter text") },
                    singleLine = false,
                    maxLines = 3
                )
            },
            confirmButton = { TextButton(onClick = { viewModel.confirmAddText(textInput) }) { Text("Place") } },
            dismissButton = { TextButton(onClick = { viewModel.dismissTextDialog() }) { Text("Cancel") } }
        )
    }

    // Add Sticky Note Dialog
    if (state.pendingNoteTap != null) {
        var noteInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { viewModel.dismissNoteDialog() },
            title = { Text("Add Sticky Note") },
            text = {
                OutlinedTextField(
                    value = noteInput,
                    onValueChange = { noteInput = it },
                    label = { Text("Comment text") },
                    maxLines = 4
                )
            },
            confirmButton = { TextButton(onClick = { viewModel.confirmAddNote(noteInput) }) { Text("Add Note") } },
            dismissButton = { TextButton(onClick = { viewModel.dismissNoteDialog() }) { Text("Cancel") } }
        )
    }

    // View Existing Sticky Note Dialog
    state.activeStickyNote?.let { note ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissNoteDialog() },
            title = { Text("Sticky Note (Page ${note.pageIndex + 1})") },
            text = { Text(note.text) },
            confirmButton = { TextButton(onClick = { viewModel.dismissNoteDialog() }) { Text("Close") } },
            dismissButton = {
                TextButton(onClick = { viewModel.deleteAnnotationById(note.id) }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            }
        )
    }

    // Reusable Signature Drawing Pad Dialog
    if (state.showSignaturePad) {
        SignaturePadDialog(
            onDismiss = { viewModel.openSignaturePad(false) },
            onSave = viewModel::saveReusableSignature
        )
    }

    // Comments & Annotations List Bottom Sheet
    if (state.showCommentsSheet) {
        ModalBottomSheet(
            onDismissRequest = { viewModel.openCommentsSheet(false) },
            containerColor = EditorBarBg,
            contentColor = Color.White
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).navigationBarsPadding()
            ) {
                Text("Annotations (${state.annotations.size})", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Spacer(Modifier.height(10.dp))
                if (state.annotations.isEmpty()) {
                    Text("No annotations yet. Pick a tool below to start marking up this PDF.", color = Color.Gray, fontSize = 13.sp)
                    Spacer(Modifier.height(16.dp))
                } else {
                    LazyColumn(
                        modifier = Modifier.height(300.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(state.annotations, key = { it.id }) { item ->
                            val desc = when (item) {
                                is PdfEditAnnotation.Markup -> "${item.kind.name.lowercase().replaceFirstChar { it.uppercase() }} markup"
                                is PdfEditAnnotation.Ink -> if (item.isSignature) "Signature" else "Freehand drawing"
                                is PdfEditAnnotation.StickyNote -> "Note: ${item.text}"
                                is PdfEditAnnotation.FreeText -> "Text: ${item.text}"
                                is PdfEditAnnotation.Shape -> "${item.kind.name.lowercase().replaceFirstChar { it.uppercase() }} shape"
                                is PdfEditAnnotation.ImageStamp -> "Image stamp"
                            }
                            Surface(
                                onClick = {
                                    viewModel.goToPage(item.pageIndex)
                                    viewModel.openCommentsSheet(false)
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFF1C1E24)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Page ${item.pageIndex + 1}", color = EditorAccent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        Text(desc, color = Color.White, fontSize = 13.sp, maxLines = 2)
                                    }
                                    IconButton(onClick = { viewModel.deleteAnnotationById(item.id) }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete", tint = Color(0xFFFF6B6B))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Unsaved Annotations Discard Warning
    if (state.showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissDiscardDialog() },
            title = { Text("Save or Keep Draft?") },
            text = {
                Text("Your work is in a live local draft. Save a copy to storage, Keep this draft in Recent PDFs and exit, or Discard changes.")
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = {
                        viewModel.clearActiveCheckpoint()
                        viewModel.dismissDiscardDialog()
                        onBackToViewer()
                    }) { Text("Discard", color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false) }
                    TextButton(onClick = {
                        viewModel.keepDraftInRecentAndExit(onBackToViewer)
                    }) { Text("Keep Draft", maxLines = 1, softWrap = false) }
                    Button(
                        onClick = {
                            viewModel.dismissDiscardDialog()
                            savePdfLauncher.launch(viewModel.suggestedSaveFileName())
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = EditorAccent)
                    ) { Text("Save", maxLines = 1, softWrap = false) }
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissDiscardDialog() }) { Text("Cancel") }
            }
        )
    }

    // In-Place Page Organizer Sheet (Zero Save Dialogs — Applies Directly to Working Draft!)
    if (state.showPagesOrganizerSheet) {
        ModalBottomSheet(
            onDismissRequest = { viewModel.closePagesOrganizer() },
            containerColor = EditorBarBg
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Organize Pages (${state.organizerThumbs.size})", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { viewModel.appendBlankPageToDraft() }) {
                            Text("+ Blank", color = EditorAccent, maxLines = 1, softWrap = false)
                        }
                        Button(
                            onClick = { viewModel.applyPagesOrganizerToDraft() },
                            colors = ButtonDefaults.buttonColors(containerColor = EditorAccent)
                        ) {
                            Text("Apply", maxLines = 1, softWrap = false)
                        }
                    }
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth().height(390.dp)
                ) {
                    itemsIndexed(state.organizerThumbs, key = { _, t -> t.id }) { idx, item ->
                        Surface(shape = RoundedCornerShape(12.dp), color = Color(0xFF20222A)) {
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(
                                    modifier = Modifier.fillMaxWidth().aspectRatio(0.75f).clip(RoundedCornerShape(8.dp)).background(Color.White),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Image(
                                        bitmap = item.bitmap.asImageBitmap(),
                                        contentDescription = "Page ${idx + 1}",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize().rotate(item.extraRotationDeg.toFloat())
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = Color.Black.copy(alpha = 0.72f),
                                        modifier = Modifier.align(Alignment.TopStart).padding(4.dp)
                                    ) {
                                        Text("${idx + 1}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                    }
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    IconButton(onClick = { viewModel.moveOrganizerThumb(idx, -1) }, enabled = idx > 0, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Outlined.ArrowUpward, null, tint = if (idx > 0) Color.White else Color.Gray, modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(onClick = { viewModel.moveOrganizerThumb(idx, 1) }, enabled = idx < state.organizerThumbs.lastIndex, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Outlined.ArrowDownward, null, tint = if (idx < state.organizerThumbs.lastIndex) Color.White else Color.Gray, modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(onClick = { viewModel.rotateOrganizerThumb(item.id) }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Outlined.RotateRight, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(onClick = { viewModel.duplicateOrganizerThumb(idx) }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Outlined.ContentCopy, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(onClick = { viewModel.deleteOrganizerThumb(item.id) }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Outlined.Delete, null, tint = Color(0xFFFF5252), modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // In-Place Watermark Dialog
    if (state.showWatermarkDialog) {
        var wmText by remember { mutableStateOf("CONFIDENTIAL") }
        var wmAlpha by remember { mutableStateOf(24f) }
        AlertDialog(
            onDismissRequest = { viewModel.showWatermarkDialog(false) },
            title = { Text("Add Watermark (In-Place)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = wmText, onValueChange = { wmText = it }, label = { Text("Watermark Text") }, singleLine = true)
                    Text("Opacity: ${wmAlpha.toInt()}%", fontSize = 12.sp)
                    Slider(value = wmAlpha, onValueChange = { wmAlpha = it }, valueRange = 10f..65f)
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.applyWatermarkInPlace(wmText, android.graphics.Color.parseColor("#D32F2F"), wmAlpha.toInt()) }) {
                    Text("Apply to Draft")
                }
            },
            dismissButton = { TextButton(onClick = { viewModel.showWatermarkDialog(false) }) { Text("Cancel") } }
        )
    }

    // In-Place Page Numbers & Header/Footer Dialog
    if (state.showPageNumbersDialog) {
        var includeNums by remember { mutableStateOf(true) }
        var hdr by remember { mutableStateOf("") }
        var ftr by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { viewModel.showPageNumbersDialog(false) },
            title = { Text("Page Numbers & Header/Footer") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = includeNums, onCheckedChange = { includeNums = it })
                        Text("Page Numbers (Page 1 of N)")
                    }
                    OutlinedTextField(value = hdr, onValueChange = { hdr = it }, label = { Text("Header (optional)") }, singleLine = true)
                    OutlinedTextField(value = ftr, onValueChange = { ftr = it }, label = { Text("Footer (optional)") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.applyPageNumbersInPlace(includeNums, hdr, ftr) }) { Text("Apply to Draft") }
            },
            dismissButton = { TextButton(onClick = { viewModel.showPageNumbersDialog(false) }) { Text("Cancel") } }
        )
    }

    // In-Place Compress Draft Dialog
    if (state.showCompressDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.showCompressDialog(false) },
            title = { Text("Optimize / Compress Draft") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PdfCompressPreset.entries.forEach { preset ->
                        Surface(
                            onClick = { viewModel.applyCompressInPlace(preset) },
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFF23252F),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(preset.label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Text(preset.description, color = Color.LightGray, fontSize = 12.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { viewModel.showCompressDialog(false) }) { Text("Cancel") } }
        )
    }

    // In-Place Split / Extract Pages Dialog
    if (state.showSplitDialog) {
        var rangeText by remember { mutableStateOf(if (state.pageCount > 1) "1-${state.pageCount}" else "1") }
        AlertDialog(
            onDismissRequest = { viewModel.showSplitDialog(false) },
            title = { Text("Split / Extract Pages (In-Place)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Keep only selected pages in this working draft (1..${state.pageCount}).", fontSize = 12.sp)
                    OutlinedTextField(value = rangeText, onValueChange = { rangeText = it }, label = { Text("e.g. 1-3, 5") }, singleLine = true)
                }
            },
            confirmButton = { Button(onClick = { viewModel.applySplitInPlace(rangeText) }) { Text("Apply to Draft") } },
            dismissButton = { TextButton(onClick = { viewModel.showSplitDialog(false) }) { Text("Cancel") } }
        )
    }

    // In-Place Edit / Strip Metadata Dialog
    if (state.showMetadataDialog) {
        var mTitle by remember(state.metadataInfo) { mutableStateOf(state.metadataInfo.title) }
        var mAuthor by remember(state.metadataInfo) { mutableStateOf(state.metadataInfo.author) }
        var mSubject by remember(state.metadataInfo) { mutableStateOf(state.metadataInfo.subject) }
        var mKeys by remember(state.metadataInfo) { mutableStateOf(state.metadataInfo.keywords) }
        var stripAll by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { viewModel.closeMetadataDialog() },
            title = { Text("Edit / Strip Metadata") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = stripAll, onCheckedChange = { stripAll = it })
                        Text("Strip all metadata", fontSize = 13.sp)
                    }
                    if (!stripAll) {
                        OutlinedTextField(value = mTitle, onValueChange = { mTitle = it }, label = { Text("Title") }, singleLine = true)
                        OutlinedTextField(value = mAuthor, onValueChange = { mAuthor = it }, label = { Text("Author") }, singleLine = true)
                        OutlinedTextField(value = mSubject, onValueChange = { mSubject = it }, label = { Text("Subject") }, singleLine = true)
                        OutlinedTextField(value = mKeys, onValueChange = { mKeys = it }, label = { Text("Keywords") }, singleLine = true)
                    }
                }
            },
            confirmButton = { Button(onClick = { viewModel.applyMetadataInPlace(mTitle, mAuthor, mSubject, mKeys, stripAll) }) { Text("Apply to Draft") } },
            dismissButton = { TextButton(onClick = { viewModel.closeMetadataDialog() }) { Text("Cancel") } }
        )
    }

    // In-Place Protect PDF (AES-256) Dialog
    if (state.showProtectDialog) {
        var uPwd by remember { mutableStateOf("") }
        var oPwd by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { viewModel.showProtectDialog(false) },
            title = { Text("Protect PDF (AES-256)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = uPwd, onValueChange = { uPwd = it }, label = { Text("Open Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                    OutlinedTextField(value = oPwd, onValueChange = { oPwd = it }, label = { Text("Owner Password (optional)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    enabled = uPwd.isNotBlank(),
                    onClick = {
                        viewModel.prepareProtectExport(uPwd, oPwd)
                        saveProtectedLauncher.launch("${state.documentTitle.removeSuffix(".pdf")}_protected.pdf")
                    }
                ) { Text("Save Protected Copy") }
            },
            dismissButton = { TextButton(onClick = { viewModel.showProtectDialog(false) }) { Text("Cancel") } }
        )
    }

    // In-Place Unlock PDF Dialog
    if (state.showUnlockDialog) {
        var curPwd by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { viewModel.showUnlockDialog(false) },
            title = { Text("Unlock PDF (In-Place)") },
            text = {
                OutlinedTextField(value = curPwd, onValueChange = { curPwd = it }, label = { Text("Current Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
            },
            confirmButton = { Button(enabled = curPwd.isNotBlank(), onClick = { viewModel.applyUnlockInPlace(curPwd) }) { Text("Unlock Draft") } },
            dismissButton = { TextButton(onClick = { viewModel.showUnlockDialog(false) }) { Text("Cancel") } }
        )
    }

    // In-Place Universal Digital Signature Verification Sheet
    if (state.showSignatureVerifySheet) {
        ModalBottomSheet(
            onDismissRequest = { viewModel.closeSignatureVerifySheet() },
            containerColor = EditorBarBg
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Digital Signature Verification", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                val rep = state.signatureReport
                if (rep != null) {
                    val col = when (rep.overallStatus) {
                        SignatureTrustStatus.VERIFIED_TRUSTED -> Color(0xFF38BDF8)
                        SignatureTrustStatus.VERIFIED_REVISED_AFTER_SIGNING -> Color(0xFF60A5FA)
                        SignatureTrustStatus.INTACT_UNTRUSTED_CA -> Color(0xFF38BDF8)
                        SignatureTrustStatus.MODIFIED_OR_EXPIRED -> Color(0xFFFF5252)
                        SignatureTrustStatus.UNSIGNED -> Color(0xFF94A3B8)
                    }
                    val firstValidSig = rep.signatures.firstOrNull { it.cryptographicHashValid }
                    Surface(shape = RoundedCornerShape(12.dp), color = col.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = if (firstValidSig != null) "✓ ${rep.overallStatus.badgeLabel}" else rep.overallStatus.badgeLabel,
                                color = col,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text(
                                if (rep.signatures.isEmpty()) "No cryptographic PKCS#7 digital signature found in this PDF."
                                else "${rep.signatures.size} signature(s) inspected offline via BouncyCastle CMS.",
                                color = Color.LightGray, fontSize = 12.sp
                            )
                        }
                    }
                    if (firstValidSig != null) {
                        Button(
                            onClick = { viewModel.printVerifiedPdfCopy(firstValidSig) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A)),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("✓ Print Verified PDF", maxLines = 1, softWrap = false) }
                        Text(
                            "Signature verified cryptographically — official verified checkmark is active in viewer & print without altering your original signed PDF.",
                            color = Color(0xFF86EFAC),
                            fontSize = 11.sp
                        )
                    }
                    rep.signatures.forEach { sig ->
                        Surface(shape = RoundedCornerShape(12.dp), color = Color(0xFF20222A), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Signer #${sig.signatureIndex}: ${sig.signerName}", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Text("Issuer CA: ${sig.issuerName}", color = Color.LightGray, fontSize = 12.sp)
                                Text("Signed On: ${sig.signingTime}", color = Color.LightGray, fontSize = 11.5.sp)
                                Text("Cert Validity: ${sig.validFrom} → ${sig.validUntil}", color = Color.LightGray, fontSize = 11.5.sp)
                                Text(
                                    "Crypto Hash & Signature: ${if (sig.cryptographicHashValid) "✓ VALID (Unmodified)" else "✕ FAILED (Tampered)"}",
                                    color = if (sig.cryptographicHashValid) Color(0xFF38BDF8) else Color(0xFFFF5252),
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp
                                )
                                Text("Revocation (CRL/OCSP): ${sig.revocationStatus}", color = Color(0xFF94A3B8), fontSize = 11.sp)
                                Text(sig.explanation, color = Color(0xFFB8BCC6), fontSize = 11.5.sp)
                            }
                        }
                    }
                }
                if (rep?.overallStatus == SignatureTrustStatus.INTACT_UNTRUSTED_CA) {
                    Button(
                        onClick = { viewModel.trustEmbeddedIssuerCaAndReverify() },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A)),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("✓ Trust Issuer CA Offline (Official Green Tick)", maxLines = 1, softWrap = false) }
                }
                Button(
                    onClick = { pickCaCertLauncher.launch(arrayOf("*/*")) },
                    colors = ButtonDefaults.buttonColors(containerColor = EditorAccent),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Import Root CA Certificate (.cer / .crt)", maxLines = 1, softWrap = false) }
            }
        }
    }

    // In-Place PDF to Text & Offline OCR (EN + HI) Sheet
    if (state.showTextOcrSheet) {
        ModalBottomSheet(
            onDismissRequest = { viewModel.closeTextAndOcrSheet() },
            containerColor = EditorBarBg
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Extract Text & Offline OCR", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    "Installed: EN=${if (state.ocrLangStatus.engAvailable) "Ready" else "Missing"} • HI=${if (state.ocrLangStatus.hinAvailable) "Ready" else "Missing"}",
                    color = Color(0xFF94A3B8),
                    fontSize = 11.5.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { pendingTessLang = "eng"; pickTessDataLauncher.launch(arrayOf("*/*")) }) {
                        Text("Import eng.traineddata", fontSize = 11.sp)
                    }
                    TextButton(onClick = { pendingTessLang = "hin"; pickTessDataLauncher.launch(arrayOf("*/*")) }) {
                        Text("Import hin.traineddata", fontSize = 11.sp)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("eng" to "English", "hin" to "Hindi", "eng+hin" to "EN + HI").forEach { (code, lbl) ->
                        FilterChip(
                            selected = state.ocrLangCode == code,
                            onClick = { viewModel.runOfflineOcrInPlace(code) },
                            label = { Text(lbl, maxLines = 1, softWrap = false) }
                        )
                    }
                }
                Surface(shape = RoundedCornerShape(12.dp), color = Color(0xFF1A1C22), modifier = Modifier.fillMaxWidth().height(230.dp)) {
                    Text(
                        text = state.extractedTextOutput.ifBlank { "Tap a language above to run offline OCR." },
                        color = Color.White,
                        fontSize = 12.5.sp,
                        modifier = Modifier.verticalScroll(rememberScrollState()).padding(12.dp)
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("PDF Text", state.extractedTextOutput))
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Copy Text", color = Color.White) }
                    Button(
                        onClick = { saveExtractedTxtLauncher.launch("${state.documentTitle.removeSuffix(".pdf")}.txt") },
                        colors = ButtonDefaults.buttonColors(containerColor = EditorAccent),
                        modifier = Modifier.weight(1f)
                    ) { Text("Save .TXT", maxLines = 1, softWrap = false) }
                }
            }
        }
    }

    // In-Place Export Pages to Images Dialog
    if (state.showExportImagesDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.showExportImagesDialog(false) },
            title = { Text("Export Pages to Images") },
            text = { Text("Choose format to export all ${state.pageCount} page(s) at 180 DPI.") },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        viewModel.prepareExportImages(asPng = false)
                        if (state.pageCount > 1) exportImagesZipLauncher.launch("${state.documentTitle.removeSuffix(".pdf")}_jpg.zip")
                        else exportSingleImageLauncher.launch("${state.documentTitle.removeSuffix(".pdf")}_p1.jpg")
                    }) { Text("JPEG") }
                    Button(onClick = {
                        viewModel.prepareExportImages(asPng = true)
                        exportImagesZipLauncher.launch("${state.documentTitle.removeSuffix(".pdf")}_png.zip")
                    }) { Text("PNG") }
                }
            },
            dismissButton = { TextButton(onClick = { viewModel.showExportImagesDialog(false) }) { Text("Cancel") } }
        )
    }

    // Stage 4: Crash Recovery Prompt
    if (state.showRecoveryDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.discardRecoveredSession() },
            title = { Text("Recover Unsaved Session?") },
            text = { Text("Found ${state.recoveredAnnotations.size} auto-saved edit(s) from an earlier session on this PDF. Resume where you left off?") },
            confirmButton = {
                Button(onClick = { viewModel.resumeRecoveredSession() }, colors = ButtonDefaults.buttonColors(containerColor = EditorAccent)) {
                    Text("Resume Edits")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.discardRecoveredSession() }) { Text("Discard", color = Color(0xFFFF5252)) }
            }
        )
    }

    // Stage 5A: Real Interactive AcroForm Editor Sheet (MuPDF PDFWidget)
    if (state.showAcroFormSheet) {
        var flattenForms by remember { mutableStateOf(false) }
        ModalBottomSheet(
            onDismissRequest = { viewModel.closeAcroFormSheet() },
            containerColor = EditorBarBg
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Interactive PDF Form Fields (AcroForm)", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                if (state.acroFormFields.isEmpty()) {
                    Text(
                        "This PDF has no native AcroForm widgets. Use the Forms visual overlay tools (Overlay Text, Checkbox ✓, Cross ✕) to fill static/scanned forms.",
                        color = Color.LightGray, fontSize = 13.sp
                    )
                } else {
                    state.acroFormFields.forEach { f ->
                        Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFF1F212A), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("${f.label} (${f.kind.label} • p.${f.pageIndex + 1})", color = Color(0xFF94A3B8), fontSize = 11.5.sp)
                                when (f.kind) {
                                    AcroFieldKind.CHECKBOX, AcroFieldKind.RADIO -> {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Checkbox(
                                                checked = f.isChecked,
                                                enabled = !f.isReadOnly,
                                                onCheckedChange = { isOn ->
                                                    viewModel.toggleAcroFormCheck(f.pageIndex, f.widgetIndex, isOn)
                                                }
                                            )
                                            Text(if (f.isChecked) "Checked" else "Unchecked", color = Color.White, fontSize = 13.sp)
                                        }
                                    }
                                    AcroFieldKind.COMBOBOX, AcroFieldKind.LISTBOX -> {
                                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            f.options.forEach { opt ->
                                                FilterChip(
                                                    selected = f.value == opt,
                                                    onClick = { if (!f.isReadOnly) viewModel.updateAcroFormFieldValue(f.pageIndex, f.widgetIndex, opt) },
                                                    label = { Text(opt, maxLines = 1, softWrap = false) }
                                                )
                                            }
                                        }
                                    }
                                    else -> {
                                        OutlinedTextField(
                                            value = f.value,
                                            enabled = !f.isReadOnly,
                                            onValueChange = { v -> viewModel.updateAcroFormFieldValue(f.pageIndex, f.widgetIndex, v) },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = flattenForms, onCheckedChange = { flattenForms = it })
                        Text("Flatten form fields (makes fields permanently non-editable)", color = Color.LightGray, fontSize = 12.sp)
                    }
                    Button(
                        onClick = { viewModel.applyAcroFormUpdatesToDraft(flattenForms) },
                        colors = ButtonDefaults.buttonColors(containerColor = EditorAccent),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (flattenForms) "Flatten & Apply to Draft" else "Save Form Values to Draft") }
                }
            }
        }
    }

    // Stage 5B: Phone-Friendly Permanent Redaction Sheet (Drag Box on Page + Search & Redact All Pages)
    if (state.showPermanentRedactDialog) {
        var searchQuery by remember { mutableStateOf("") }
        var useRegex by remember { mutableStateOf(false) }
        var stripMeta by remember { mutableStateOf(true) }
        ModalBottomSheet(
            onDismissRequest = { viewModel.showPermanentRedactDialog(false) },
            containerColor = EditorBarBg
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Permanent Redaction (True Content Removal)", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    "Uses MuPDF applyRedactions() to permanently strip underlying text & graphics — cannot be copied or searched underneath.",
                    color = Color(0xFFFF8A80),
                    fontSize = 12.sp
                )
                Button(
                    onClick = { viewModel.startDragRedactionMode() },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F)),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Draw Redaction Box on Page ${state.currentPage + 1}") }

                HorizontalDivider(color = Color(0xFF2B2F3A))
                Text("Or Search & Redact Across All Pages", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val presets = listOf(
                        "PAN" to "[A-Z]{5}[0-9]{4}[A-Z]",
                        "Aadhaar" to "\\b\\d{4}\\s?\\d{4}\\s?\\d{4}\\b",
                        "Phone" to "(?:\\+91[-\\s]?)?[6-9]\\d{9}",
                        "Email" to "[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"
                    )
                    presets.forEach { (label, pat) ->
                        FilterChip(
                            selected = useRegex && searchQuery == pat,
                            onClick = { searchQuery = pat; useRegex = true },
                            label = { Text(label, maxLines = 1, softWrap = false) }
                        )
                    }
                }
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text(if (useRegex) "Regex pattern" else "Exact text to redact") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = useRegex, onCheckedChange = { useRegex = it })
                    Text("Use Regex pattern", color = Color.LightGray, fontSize = 12.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = stripMeta, onCheckedChange = { stripMeta = it })
                    Text("Also strip PDF metadata (Author, Title, Creator)", color = Color.LightGray, fontSize = 12.sp)
                }
                Button(
                    onClick = { viewModel.runSearchAndRedactAllPages(searchQuery, useRegex, stripMeta) },
                    enabled = searchQuery.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB91C1C)),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Redact All Matches & Verify") }
            }
        }
    }

    // In-Editor Password Unlock Dialog (for e-PAN, e-Aadhaar, encrypted bank statements)
    if (state.showOpenPasswordDialog) {
        var openPw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { viewModel.dismissOpenPasswordDialog() },
            title = { Text("Unlock Protected PDF") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Enter the password to open ${state.documentTitle} (for Indian e-PAN, enter DOB as DDMMYYYY). Original signature stays intact for verification.",
                        fontSize = 12.5.sp
                    )
                    OutlinedTextField(
                        value = openPw,
                        onValueChange = { openPw = it },
                        label = { Text("PDF Password") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!state.openPasswordError.isNullOrBlank()) {
                        Text(state.openPasswordError!!, color = Color(0xFFFF5252), fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.submitOpenPassword(openPw) },
                    enabled = openPw.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = EditorAccent)
                ) { Text("Unlock") }
            },
            dismissButton = { TextButton(onClick = { viewModel.dismissOpenPasswordDialog() }) { Text("Cancel") } }
        )
    }

    // v10.3: Adobe-Style Edit Existing PDF Paragraph Dialog (replaces old text cleanly via MuPDF)
    val editBlk = state.editingExistingBlock
    if (editBlk != null) {
        var editedText by remember(editBlk.id) { mutableStateOf(editBlk.text) }
        var blkBold by remember(editBlk.id) { mutableStateOf(false) }
        var blkItalic by remember(editBlk.id) { mutableStateOf(false) }
        var blkFont by remember(editBlk.id) { mutableStateOf("Sans") }
        var blkSize by remember(editBlk.id) { mutableStateOf(editBlk.estimatedFontPt) }
        var blkAlign by remember(editBlk.id) { mutableStateOf(0) }
        AlertDialog(
            onDismissRequest = { viewModel.dismissExistingTextEdit() },
            title = { Text("Edit Existing PDF Text") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editedText,
                        onValueChange = { editedText = it },
                        label = { Text("Paragraph text (leave blank to delete)") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(selected = blkBold, onClick = { blkBold = !blkBold }, label = { Text("B") })
                        FilterChip(selected = blkItalic, onClick = { blkItalic = !blkItalic }, label = { Text("I") })
                        FilterChip(
                            selected = false,
                            onClick = {
                                val f = listOf("Sans", "Serif", "Mono")
                                blkFont = f[(f.indexOf(blkFont) + 1) % f.size]
                            },
                            label = { Text("Ag: $blkFont") }
                        )
                        FilterChip(selected = blkAlign == 0, onClick = { blkAlign = 0 }, label = { Text("Left") })
                        FilterChip(selected = blkAlign == 1, onClick = { blkAlign = 1 }, label = { Text("Center") })
                        FilterChip(selected = blkAlign == 2, onClick = { blkAlign = 2 }, label = { Text("Right") })
                    }
                    Text("Font Size: ${blkSize.toInt()} pt", fontSize = 12.sp)
                    Slider(value = blkSize, onValueChange = { blkSize = it }, valueRange = 8f..36f)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.commitExistingTextEdit(
                            newText = editedText,
                            fontFamily = blkFont,
                            fontSizePt = blkSize,
                            isBold = blkBold,
                            isItalic = blkItalic,
                            colorArgb = state.activeColorArgb,
                            alignment = blkAlign
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EditorAccent)
                ) { Text("Done") }
            },
            dismissButton = { TextButton(onClick = { viewModel.dismissExistingTextEdit() }) { Text("Cancel") } }
        )
    }

    // v11.0: Bookmarks / Table of Contents Sheet
    if (state.showBookmarksSheet) {
        ModalBottomSheet(
            onDismissRequest = { viewModel.openBookmarksSheet(false) },
            containerColor = EditorBarBg
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Bookmarks & Outline", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                if (state.outlineEntries.isEmpty()) {
                    Text("This PDF has no embedded bookmarks.", color = Color.Gray, fontSize = 13.sp)
                } else {
                    LazyColumn(modifier = Modifier.height(280.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(state.outlineEntries) { entry ->
                            Surface(
                                onClick = {
                                    viewModel.goToPage(entry.pageIndex)
                                    viewModel.openBookmarksSheet(false)
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFF1C1E24),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(entry.title, color = Color.White, fontSize = 13.sp, maxLines = 1, modifier = Modifier.weight(1f))
                                    Text("p.${entry.pageIndex + 1}", color = EditorAccent, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // v11.0: Clean Document Info Dialog
    if (state.showInfoDialog) {
        val sizeKb = (state.fileSizeBytes / 1024L).coerceAtLeast(1L)
        val sizeLabel = if (sizeKb >= 1024L) String.format("%.2f MB", sizeKb / 1024.0) else "$sizeKb KB"
        AlertDialog(
            onDismissRequest = { viewModel.showInfoDialog(false) },
            title = { Text("Document Info") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("File: ${state.documentTitle}", fontSize = 13.sp)
                    Text("Pages: ${state.pageCount}", fontSize = 13.sp)
                    Text("Size: $sizeLabel", fontSize = 13.sp)
                    if (state.metadataInfo.title.isNotBlank()) Text("Title: ${state.metadataInfo.title}", fontSize = 12.5.sp)
                    if (state.metadataInfo.author.isNotBlank()) Text("Author: ${state.metadataInfo.author}", fontSize = 12.5.sp)
                    if (state.metadataInfo.creator.isNotBlank()) Text("Creator: ${state.metadataInfo.creator}", fontSize = 12.5.sp)
                }
            },
            confirmButton = { TextButton(onClick = { viewModel.showInfoDialog(false) }) { Text("Close") } }
        )
    }

    // Confirm Drawn Redaction Box Dialog
    if (state.pendingRedactBox != null) {
        var stripMetaBox by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { viewModel.dismissPendingBoxRedaction() },
            title = { Text("Burn Permanent Redaction?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Underlying text and pixels inside the red box on Page ${state.currentPage + 1} will be permanently stripped from the PDF content stream.",
                        fontSize = 12.5.sp
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = stripMetaBox, onCheckedChange = { stripMetaBox = it })
                        Text("Also strip PDF metadata", fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.confirmPendingBoxRedaction(stripMetaBox) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F))
                ) { Text("Burn Redaction") }
            },
            dismissButton = { TextButton(onClick = { viewModel.dismissPendingBoxRedaction() }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun EditorToolChip(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) EditorAccent else Color.Transparent
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(20.dp))
            Text(label, color = if (selected) Color.White else Color(0xFFC4C7D0), fontSize = 10.sp, maxLines = 1)
        }
    }
}

@Composable
private fun ProMiniPill(label: String, active: Boolean, isDanger: Boolean = false, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = when {
            isDanger -> Color(0xFF3B1519)
            active -> EditorAccent
            else -> Color(0xFF282C38)
        }
    ) {
        Text(
            text = label,
            color = if (isDanger) Color(0xFFFF6B6B) else Color.White,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

private enum class ObjectDragMode { NONE, MOVE, RESIZE }

@Composable
private fun InteractivePdfAnnotationCanvas(
    bitmap: android.graphics.Bitmap,
    annotations: List<PdfEditAnnotation>,
    selectedAnnotationId: String?,
    imageBitmaps: Map<String, android.graphics.Bitmap>,
    verifiedWidgets: List<VerifiedSignatureWidgetPlacement> = emptyList(),
    detectedSigWidgets: List<DetectedSignatureWidget> = emptyList(),
    activeTool: PdfAnnotationTool,
    activeColorArgb: Int,
    strokeWidthPt: Float,
    onTap: (PdfNormPoint) -> Unit,
    onSelectObject: (String?) -> Unit,
    onBeginObjectDrag: () -> Unit,
    onMoveObject: (Float, Float) -> Unit,
    onResizeObject: (Float, Float) -> Unit,
    onMarkupDrag: (PdfNormPoint, PdfNormPoint) -> Unit,
    onInkStroke: (List<PdfNormPoint>) -> Unit,
    onShapeDrag: (PdfNormPoint, PdfNormPoint) -> Unit
) {
    val latestTool by rememberUpdatedState(activeTool)
    val latestAnnotations by rememberUpdatedState(annotations)
    val latestSelectedId by rememberUpdatedState(selectedAnnotationId)
    val latestOnTap by rememberUpdatedState(onTap)
    val latestOnSelect by rememberUpdatedState(onSelectObject)
    val latestOnBeginDrag by rememberUpdatedState(onBeginObjectDrag)
    val latestOnMove by rememberUpdatedState(onMoveObject)
    val latestOnResize by rememberUpdatedState(onResizeObject)
    val latestOnMarkup by rememberUpdatedState(onMarkupDrag)
    val latestOnInk by rememberUpdatedState(onInkStroke)
    val latestOnShape by rememberUpdatedState(onShapeDrag)

    var dragStart by remember { mutableStateOf<PdfNormPoint?>(null) }
    var dragCurrent by remember { mutableStateOf<PdfNormPoint?>(null) }
    var liveInkPoints by remember { mutableStateOf<List<PdfNormPoint>>(emptyList()) }
    var objDragMode by remember { mutableStateOf(ObjectDragMode.NONE) }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().padding(10.dp),
        contentAlignment = Alignment.Center
    ) {
        val boxW = constraints.maxWidth.toFloat()
        val boxH = constraints.maxHeight.toFloat()
        val scale = min(boxW / bitmap.width.toFloat(), boxH / bitmap.height.toFloat())
        val imgW = bitmap.width * scale
        val imgH = bitmap.height * scale
        val left = (boxW - imgW) / 2f
        val top = (boxH - imgH) / 2f
        val imgRect = Rect(left, top, left + imgW, top + imgH)

        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "PDF Page",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(imgRect) {
                    detectTapGestures { offset ->
                        if (offset.x in imgRect.left..imgRect.right && offset.y in imgRect.top..imgRect.bottom) {
                            val pt = PdfNormPoint(
                                (offset.x - imgRect.left) / imgRect.width,
                                (offset.y - imgRect.top) / imgRect.height
                            ).clamped()
                            latestOnTap(pt)
                        }
                    }
                }
                .pointerInput(imgRect) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            val pt = PdfNormPoint(
                                (offset.x - imgRect.left) / imgRect.width,
                                (offset.y - imgRect.top) / imgRect.height
                            ).clamped()
                            objDragMode = ObjectDragMode.NONE

                            val sel = latestAnnotations.firstOrNull { it.id == latestSelectedId }
                            if (sel != null) {
                                val handlePt = when (sel) {
                                    is PdfEditAnnotation.FreeText -> PdfNormPoint(sel.xNorm + sel.widthNorm, sel.yNorm + sel.heightNorm)
                                    is PdfEditAnnotation.ImageStamp -> PdfNormPoint(sel.rightNorm, sel.bottomNorm)
                                    else -> null
                                }
                                if (handlePt != null) {
                                    val dist = kotlin.math.hypot((pt.x - handlePt.x).toDouble(), (pt.y - handlePt.y).toDouble())
                                    if (dist <= 0.065) {
                                        objDragMode = ObjectDragMode.RESIZE
                                        latestOnBeginDrag()
                                        return@detectDragGestures
                                    }
                                }
                            }

                            val tool = latestTool
                            if (tool in setOf(PdfAnnotationTool.PAN, PdfAnnotationTool.TEXT, PdfAnnotationTool.FILL_TEXT)) {
                                val hitObj = latestAnnotations
                                    .filter { it is PdfEditAnnotation.FreeText || it is PdfEditAnnotation.ImageStamp }
                                    .lastOrNull { PdfAnnotationCoordinateMath.hitTest(it, pt.x, pt.y, tolerance = 0.035f) }
                                if (hitObj != null) {
                                    latestOnSelect(hitObj.id)
                                    objDragMode = ObjectDragMode.MOVE
                                    latestOnBeginDrag()
                                    return@detectDragGestures
                                }
                            }

                            if (tool == PdfAnnotationTool.PAN || tool == PdfAnnotationTool.ERASER) return@detectDragGestures
                            if (tool == PdfAnnotationTool.PEN) {
                                liveInkPoints = listOf(pt)
                            } else if (tool in setOf(
                                    PdfAnnotationTool.HIGHLIGHT, PdfAnnotationTool.UNDERLINE, PdfAnnotationTool.STRIKETHROUGH,
                                    PdfAnnotationTool.RECTANGLE, PdfAnnotationTool.CIRCLE, PdfAnnotationTool.LINE, PdfAnnotationTool.ARROW
                                )
                            ) {
                                dragStart = pt
                                dragCurrent = pt
                            }
                        },
                        onDragEnd = {
                            if (objDragMode != ObjectDragMode.NONE) {
                                objDragMode = ObjectDragMode.NONE
                                return@detectDragGestures
                            }
                            val tool = latestTool
                            if (tool == PdfAnnotationTool.PEN && liveInkPoints.size >= 2) {
                                latestOnInk(liveInkPoints)
                            } else if (dragStart != null && dragCurrent != null) {
                                if (tool in setOf(PdfAnnotationTool.HIGHLIGHT, PdfAnnotationTool.UNDERLINE, PdfAnnotationTool.STRIKETHROUGH)) {
                                    latestOnMarkup(dragStart!!, dragCurrent!!)
                                } else {
                                    latestOnShape(dragStart!!, dragCurrent!!)
                                }
                            }
                            liveInkPoints = emptyList()
                            dragStart = null
                            dragCurrent = null
                        },
                        onDragCancel = {
                            objDragMode = ObjectDragMode.NONE
                            liveInkPoints = emptyList()
                            dragStart = null
                            dragCurrent = null
                        },
                        onDrag = { change, dragAmount ->
                            if (objDragMode == ObjectDragMode.MOVE) {
                                change.consume()
                                latestOnMove(dragAmount.x / imgRect.width, dragAmount.y / imgRect.height)
                                return@detectDragGestures
                            }
                            if (objDragMode == ObjectDragMode.RESIZE) {
                                change.consume()
                                latestOnResize(dragAmount.x / imgRect.width, dragAmount.y / imgRect.height)
                                return@detectDragGestures
                            }
                            val tool = latestTool
                            if (tool == PdfAnnotationTool.PAN || tool == PdfAnnotationTool.ERASER) return@detectDragGestures
                            change.consume()
                            val p = change.position
                            val pt = PdfNormPoint(
                                (p.x - imgRect.left) / imgRect.width,
                                (p.y - imgRect.top) / imgRect.height
                            ).clamped()
                            if (tool == PdfAnnotationTool.PEN) {
                                liveInkPoints = liveInkPoints + pt
                            } else if (dragStart != null) {
                                dragCurrent = pt
                            }
                        }
                    )
                }
        ) {
            fun px(nx: Float) = imgRect.left + nx * imgRect.width
            fun py(ny: Float) = imgRect.top + ny * imgRect.height

            // Foxit-style subtle 1px dotted border around auto-detected signature widgets
            detectedSigWidgets.forEach { sw ->
                val sl = px(sw.leftNorm)
                val st = py(sw.topNorm)
                val swW = max(16f, (sw.rightNorm - sw.leftNorm) * imgRect.width)
                val swH = max(12f, (sw.bottomNorm - sw.topNorm) * imgRect.height)
                drawRect(
                    color = Color(0xAA475569),
                    topLeft = Offset(sl, st),
                    size = Size(swW, swH),
                    style = Stroke(
                        width = 1.4.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                    )
                )
            }

            // Official 4-state verified/invalid signature widget appearance (matches Adobe/Foxit green ✓ & red ✕)
            verifiedWidgets.forEach { w ->
                val wl = px(w.leftNorm)
                val wt = py(w.topNorm)
                val ww = max(20f, (w.rightNorm - w.leftNorm) * imgRect.width)
                val wh = max(14f, (w.bottomNorm - w.topNorm) * imgRect.height)
                drawRect(Color(0xFFE6EEF8), Offset(wl, wt), Size(ww, wh))
                val isInvalid = w.status == SignatureTrustStatus.MODIFIED_OR_EXPIRED
                if (isInvalid) {
                    val x1 = wl + ww * 0.32f; val x2 = wl + ww * 0.68f
                    val y1 = wt + wh * 0.22f; val y2 = wt + wh * 0.78f
                    drawLine(Color(0xCC111827), Offset(x1, y1), Offset(x2, y2), strokeWidth = max(6f, wh * 0.14f), cap = StrokeCap.Square)
                    drawLine(Color(0xCC111827), Offset(x2, y1), Offset(x1, y2), strokeWidth = max(6f, wh * 0.14f), cap = StrokeCap.Square)
                    drawLine(Color(0xFFEF4444), Offset(x1, y1), Offset(x2, y2), strokeWidth = max(4f, wh * 0.095f), cap = StrokeCap.Square)
                    drawLine(Color(0xFFEF4444), Offset(x2, y1), Offset(x1, y2), strokeWidth = max(4f, wh * 0.095f), cap = StrokeCap.Square)
                } else {
                    val tickPath = Path().apply {
                        moveTo(wl + ww * 0.30f, wt + wh * 0.52f)
                        lineTo(wl + ww * 0.44f, wt + wh * 0.78f)
                        lineTo(wl + ww * 0.72f, wt + wh * 0.20f)
                    }
                    drawPath(tickPath, Color(0xCC111827), style = Stroke(width = max(6f, wh * 0.135f), cap = StrokeCap.Square, join = StrokeJoin.Miter))
                    drawPath(tickPath, Color(0xFF22C55E), style = Stroke(width = max(4f, wh * 0.095f), cap = StrokeCap.Square, join = StrokeJoin.Miter))
                }
                drawContext.canvas.nativeCanvas.apply {
                    val tp = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.parseColor("#0F172A")
                        textSize = (wh * 0.16f).coerceIn(10f, 34f)
                    }
                    val bp = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.parseColor("#111827")
                        textSize = (wh * 0.095f).coerceIn(8f, 22f)
                    }
                    drawText(if (isInvalid) "Signature invalid" else "Signature valid", wl + ww * 0.04f, wt + wh * 0.26f, tp)
                    drawText("Digitally signed by", wl + ww * 0.04f, wt + wh * 0.48f, bp)
                    drawText(w.signerName.take(34), wl + ww * 0.04f, wt + wh * 0.62f, bp)
                    val cleanDate = w.signingTime.substringBefore(" (").take(32)
                    drawText("Date: $cleanDate", wl + ww * 0.04f, wt + wh * 0.76f, bp)
                }
            }

            // Draw committed annotations on this page
            annotations.forEach { annot ->
                val color = Color(annot.colorArgb)
                when (annot) {
                    is PdfEditAnnotation.Markup -> {
                        val l = px(annot.leftNorm); val r = px(annot.rightNorm)
                        val t = py(annot.topNorm); val b = py(annot.bottomNorm)
                        when (annot.kind) {
                            PdfMarkupKind.HIGHLIGHT -> drawRect(color.copy(alpha = 0.36f), Offset(l, t), Size(r - l, b - t))
                            PdfMarkupKind.UNDERLINE -> drawLine(color, Offset(l, b), Offset(r, b), strokeWidth = 2.6.dp.toPx(), cap = StrokeCap.Round)
                            PdfMarkupKind.STRIKETHROUGH -> {
                                val midY = (t + b) / 2f
                                drawLine(color, Offset(l, midY), Offset(r, midY), strokeWidth = 2.4.dp.toPx(), cap = StrokeCap.Round)
                            }
                        }
                    }
                    is PdfEditAnnotation.Ink -> {
                        val sw = (annot.strokeWidthPt * (imgRect.width / 595f)).coerceAtLeast(2.2f)
                        annot.strokes.forEach { s ->
                            if (s.size >= 2) {
                                val path = Path().apply {
                                    moveTo(px(s.first().x), py(s.first().y))
                                    for (i in 1 until s.size) lineTo(px(s[i].x), py(s[i].y))
                                }
                                drawPath(path, color.copy(alpha = annot.opacity), style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
                            }
                        }
                    }
                    is PdfEditAnnotation.StickyNote -> {
                        val c = Offset(px(annot.xNorm), py(annot.yNorm))
                        drawCircle(color, radius = 12.dp.toPx(), center = c)
                        drawCircle(Color.Black.copy(alpha = 0.55f), radius = 12.dp.toPx(), center = c, style = Stroke(1.5.dp.toPx()))
                    }
                    is PdfEditAnnotation.FreeText -> {
                        val l = px(annot.xNorm)
                        val t = py(annot.yNorm)
                        val w = annot.widthNorm * imgRect.width
                        val h = max(annot.heightNorm * imgRect.height, annot.fontSizePt * (imgRect.width / 595f) * 1.4f)
                        val alphaByte = (annot.opacity.coerceIn(0.1f, 1f) * 255f).toInt()
                        val tfStyle = when {
                            annot.isBold && annot.isItalic -> android.graphics.Typeface.BOLD_ITALIC
                            annot.isBold -> android.graphics.Typeface.BOLD
                            annot.isItalic -> android.graphics.Typeface.ITALIC
                            else -> android.graphics.Typeface.NORMAL
                        }
                        val textPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                            this.color = annot.colorArgb
                            this.alpha = alphaByte
                            this.textSize = (annot.fontSizePt * (imgRect.width / 595f) * 1.15f).coerceIn(14f, 96f)
                            this.typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, tfStyle)
                            this.isFakeBoldText = annot.isBold || annot.text == "✓" || annot.text == "✕"
                        }
                        val nc = drawContext.canvas.nativeCanvas
                        nc.save()
                        if (annot.rotationDeg != 0f) {
                            nc.rotate(annot.rotationDeg, l + w / 2f, t + h / 2f)
                        }
                        if (annot.bgColorArgb != 0) {
                            val bgPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                                this.color = annot.bgColorArgb
                                this.alpha = alphaByte
                            }
                            nc.drawRoundRect(android.graphics.RectF(l - 6f, t - 4f, l + w + 6f, t + h + 4f), 8f, 8f, bgPaint)
                        }
                        var ty = t + textPaint.textSize
                        for (line in annot.text.split("\n")) {
                            nc.drawText(line, l, ty, textPaint)
                            ty += textPaint.textSize * 1.25f
                        }
                        nc.restore()

                        if (annot.id == selectedAnnotationId) {
                            drawRect(EditorAccent, Offset(l - 4f, t - 4f), Size(w + 8f, h + 8f), style = Stroke(2.dp.toPx()))
                            drawCircle(EditorAccent, radius = 9.dp.toPx(), center = Offset(l + w + 4f, t + h + 4f))
                            drawCircle(Color.White, radius = 4.dp.toPx(), center = Offset(l + w + 4f, t + h + 4f))
                        }
                    }
                    is PdfEditAnnotation.ImageStamp -> {
                        val l = px(min(annot.leftNorm, annot.rightNorm))
                        val r = px(max(annot.leftNorm, annot.rightNorm))
                        val t = py(min(annot.topNorm, annot.bottomNorm))
                        val b = py(max(annot.topNorm, annot.bottomNorm))
                        val imgBmp = imageBitmaps[annot.imagePath]
                        if (imgBmp != null && !imgBmp.isRecycled) {
                            val nc = drawContext.canvas.nativeCanvas
                            val p = AndroidPaint(AndroidPaint.FILTER_BITMAP_FLAG).apply {
                                alpha = (annot.opacity.coerceIn(0.1f, 1f) * 255f).toInt()
                            }
                            nc.save()
                            if (annot.rotationDeg != 0f) {
                                nc.rotate(annot.rotationDeg, (l + r) / 2f, (t + b) / 2f)
                            }
                            nc.drawBitmap(imgBmp, null, android.graphics.RectF(l, t, r, b), p)
                            nc.restore()
                        } else {
                            drawRect(Color.Gray.copy(alpha = 0.3f), Offset(l, t), Size(r - l, b - t))
                        }
                        if (annot.id == selectedAnnotationId) {
                            drawRect(EditorAccent, Offset(l - 2f, t - 2f), Size(r - l + 4f, b - t + 4f), style = Stroke(2.dp.toPx()))
                            drawCircle(EditorAccent, radius = 9.dp.toPx(), center = Offset(r + 2f, b + 2f))
                            drawCircle(Color.White, radius = 4.dp.toPx(), center = Offset(r + 2f, b + 2f))
                        }
                    }
                    is PdfEditAnnotation.Shape -> {
                        val sx = px(annot.startXNorm); val sy = py(annot.startYNorm)
                        val ex = px(annot.endXNorm); val ey = py(annot.endYNorm)
                        val sw = (annot.strokeWidthPt * (imgRect.width / 595f)).coerceAtLeast(2.2f)
                        when (annot.kind) {
                            PdfShapeKind.RECTANGLE -> drawRect(color, Offset(min(sx, ex), min(sy, ey)), Size(max(2f, kotlin.math.abs(ex - sx)), max(2f, kotlin.math.abs(ey - sy))), style = Stroke(sw))
                            PdfShapeKind.CIRCLE -> drawOval(color, Offset(min(sx, ex), min(sy, ey)), Size(max(2f, kotlin.math.abs(ex - sx)), max(2f, kotlin.math.abs(ey - sy))), style = Stroke(sw))
                            PdfShapeKind.LINE -> drawLine(color, Offset(sx, sy), Offset(ex, ey), strokeWidth = sw, cap = StrokeCap.Round)
                            PdfShapeKind.ARROW -> {
                                drawLine(color, Offset(sx, sy), Offset(ex, ey), strokeWidth = sw, cap = StrokeCap.Round)
                                val angle = atan2((ey - sy).toDouble(), (ex - sx).toDouble())
                                val headLen = 14.dp.toPx()
                                val p1 = Offset((ex - headLen * cos(angle - 0.45)).toFloat(), (ey - headLen * sin(angle - 0.45)).toFloat())
                                val p2 = Offset((ex - headLen * cos(angle + 0.45)).toFloat(), (ey - headLen * sin(angle + 0.45)).toFloat())
                                drawLine(color, Offset(ex, ey), p1, strokeWidth = sw, cap = StrokeCap.Round)
                                drawLine(color, Offset(ex, ey), p2, strokeWidth = sw, cap = StrokeCap.Round)
                            }
                        }
                    }
                }
            }

            // Live rubber-band preview while dragging
            val previewColor = Color(activeColorArgb)
            if (liveInkPoints.size >= 2) {
                val path = Path().apply {
                    moveTo(px(liveInkPoints.first().x), py(liveInkPoints.first().y))
                    for (i in 1 until liveInkPoints.size) lineTo(px(liveInkPoints[i].x), py(liveInkPoints[i].y))
                }
                drawPath(path, previewColor, style = Stroke((strokeWidthPt * (imgRect.width / 595f)).coerceAtLeast(2.5f), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            if (dragStart != null && dragCurrent != null) {
                val sx = px(dragStart!!.x); val sy = py(dragStart!!.y)
                val ex = px(dragCurrent!!.x); val ey = py(dragCurrent!!.y)
                when (activeTool) {
                    PdfAnnotationTool.HIGHLIGHT -> drawRect(previewColor.copy(alpha = 0.36f), Offset(min(sx, ex), min(sy, ey)), Size(max(4f, kotlin.math.abs(ex - sx)), max(16f, kotlin.math.abs(ey - sy))))
                    PdfAnnotationTool.UNDERLINE, PdfAnnotationTool.STRIKETHROUGH, PdfAnnotationTool.LINE, PdfAnnotationTool.ARROW -> drawLine(previewColor, Offset(sx, sy), Offset(ex, ey), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
                    PdfAnnotationTool.RECTANGLE -> drawRect(previewColor, Offset(min(sx, ex), min(sy, ey)), Size(max(4f, kotlin.math.abs(ex - sx)), max(4f, kotlin.math.abs(ey - sy))), style = Stroke(2.5.dp.toPx()))
                    PdfAnnotationTool.REDACT -> {
                        val tl = Offset(min(sx, ex), min(sy, ey))
                        val sz = Size(max(6f, kotlin.math.abs(ex - sx)), max(6f, kotlin.math.abs(ey - sy)))
                        drawRect(Color(0x66EF4444), tl, sz)
                        drawRect(Color(0xFFEF4444), tl, sz, style = Stroke(2.5.dp.toPx()))
                    }
                    PdfAnnotationTool.CIRCLE -> drawOval(previewColor, Offset(min(sx, ex), min(sy, ey)), Size(max(4f, kotlin.math.abs(ex - sx)), max(4f, kotlin.math.abs(ey - sy))), style = Stroke(2.5.dp.toPx()))
                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun SignaturePadDialog(
    onDismiss: () -> Unit,
    onSave: (List<List<PdfNormPoint>>) -> Unit
) {
    var strokes by remember { mutableStateOf<List<List<PdfNormPoint>>>(emptyList()) }
    var currentStroke by remember { mutableStateOf<List<PdfNormPoint>>(emptyList()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Draw Your Signature") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Sign inside the box below. Saved locally for reuse on any PDF.", fontSize = 12.sp, color = Color.Gray)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White)
                        .border(1.dp, Color.LightGray, RoundedCornerShape(10.dp))
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragStart = { o ->
                                        currentStroke = listOf(PdfNormPoint((o.x / size.width).coerceIn(0f, 1f), (o.y / size.height).coerceIn(0f, 1f)))
                                    },
                                    onDragEnd = {
                                        if (currentStroke.size >= 2) strokes = strokes + listOf(currentStroke)
                                        currentStroke = emptyList()
                                    },
                                    onDragCancel = { currentStroke = emptyList() },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val p = change.position
                                        currentStroke = currentStroke + PdfNormPoint((p.x / size.width).coerceIn(0f, 1f), (p.y / size.height).coerceIn(0f, 1f))
                                    }
                                )
                            }
                    ) {
                        val all = if (currentStroke.size >= 2) strokes + listOf(currentStroke) else strokes
                        all.forEach { s ->
                            val path = Path().apply {
                                moveTo(s.first().x * size.width, s.first().y * size.height)
                                for (i in 1 until s.size) lineTo(s[i].x * size.width, s[i].y * size.height)
                            }
                            drawPath(path, Color(0xFF111827), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(strokes) },
                enabled = strokes.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = EditorAccent)
            ) { Text("Save Signature") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { strokes = emptyList() }) { Text("Clear") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}
