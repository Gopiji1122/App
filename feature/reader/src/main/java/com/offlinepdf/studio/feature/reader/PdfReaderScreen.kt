package com.offlinepdf.studio.feature.reader

import android.content.Intent
import java.io.File
import androidx.core.content.FileProvider
import android.content.ClipData
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsets
import com.offlinepdf.studio.core.pdf.PdfAnnotationTool
import com.offlinepdf.studio.core.pdf.PdfEditAnnotation
import com.offlinepdf.studio.core.pdf.PdfNormPoint
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.offlinepdf.studio.core.ocr.ScannedEditableTextBlock
import com.offlinepdf.studio.core.pdf.ExistingPdfImageBlock
import com.offlinepdf.studio.core.pdf.ExistingPdfTextBlock
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import com.offlinepdf.studio.core.pdf.DetectedSignatureWidget
import com.offlinepdf.studio.core.pdf.SignatureTrustStatus
import com.offlinepdf.studio.core.pdf.VerifiedSignatureWidgetPlacement
import kotlin.math.max
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.offlinepdf.studio.core.common.Formatters
import androidx.compose.runtime.produceState
import com.offlinepdf.studio.core.pdf.PdfPageLink
import com.offlinepdf.studio.core.pdf.PdfSearchBox
import com.offlinepdf.studio.core.pdf.ReadingCanvasTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfReaderScreen(
    uriString: String,
    onBack: () -> Unit,
    initialEditOpen: Boolean = false,
    initialAction: String? = null,
    viewModel: PdfReaderViewModel = hiltViewModel(),
    editorViewModel: PdfEditorViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val editorState by editorViewModel.uiState.collectAsStateWithLifecycle()
    var isEditOverlayOpen by remember(uriString, initialEditOpen) { mutableStateOf(initialEditOpen) }
    var initialActionDispatched by remember(uriString, initialAction) { mutableStateOf(false) }

    BackHandler(enabled = isEditOverlayOpen || editorState.isSaving || editorState.isBusyTool) {
        if (editorState.isSaving || editorState.isBusyTool) return@BackHandler
        editorViewModel.requestExit { isEditOverlayOpen = false }
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var isSearchMode by remember { mutableStateOf(false) }
    val latestActiveValidateWidget by rememberUpdatedState(state.activeValidateWidget)
    val latestIsSearchMode by rememberUpdatedState(isSearchMode)
    val latestIsEditOverlayOpen by rememberUpdatedState(isEditOverlayOpen)
    val latestAllowZoomedSingleFingerPan by rememberUpdatedState(
        !isEditOverlayOpen || (editorState.activeTool == PdfAnnotationTool.PAN && editorState.selectedAnnotationId == null && editorState.inlineEditingTextId == null)
    )

    LaunchedEffect(isEditOverlayOpen) {
        if (isEditOverlayOpen && (initialAction.isNullOrBlank() || initialActionDispatched)) {
            editorViewModel.resetEditMenuSelection()
        }
    }

    LaunchedEffect(isEditOverlayOpen, state.currentPage, editorState.activeCategory, editorState.isEditExistingTextMode, editorState.workingDraftPath) {
        viewModel.dismissValidatePill()
        if (isEditOverlayOpen) {
            editorViewModel.syncCurrentPage(state.currentPage)
            if (editorState.isEditExistingTextMode && editorState.activeCategory == EditorCategory.EDIT) {
                editorViewModel.loadExistingTextBlocksForPage(state.currentPage)
            }
        }
    }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showThumbnailsSheet by remember { mutableStateOf(false) }
    var showBookmarksSheet by remember { mutableStateOf(false) }
    var pendingExternalLinkUrl by remember { mutableStateOf<String?>(null) }
    var showSignedEditWarning by remember(uriString) { mutableStateOf(false) }
    var signedWarningShownForDoc by remember(uriString) { mutableStateOf(false) }

    LaunchedEffect(isEditOverlayOpen, state.detectedSignatureWidgets.size, editorState.detectedSignatureWidgets.size) {
        val hasDigitalSig = state.detectedSignatureWidgets.isNotEmpty() || editorState.detectedSignatureWidgets.isNotEmpty()
        if (isEditOverlayOpen && hasDigitalSig && !signedWarningShownForDoc) {
            signedWarningShownForDoc = true
            showSignedEditWarning = true
        }
    }
    var showInfoDialog by remember { mutableStateOf(false) }
    var passwordInput by remember { mutableStateOf("") }

    // Smooth pinch-zoom & pan state (increased max zoom to 7.0x)
    val scaleAnim = remember { Animatable(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    // Google Drive-style right-side scrubber visibility (auto-hides after 2.4s)
    var isDraggingScrollbar by remember { mutableStateOf(false) }
    var scrollbarVisible by remember { mutableStateOf(false) }

    val isScrolling by remember { derivedStateOf { listState.isScrollInProgress } }



    // Editor Overlay Launchers (Save, Insert Image, Merge PDF, Export TXT, Export JPG)
    val saveEditedPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { destUri ->
        if (destUri != null) editorViewModel.saveAnnotatedCopyToUri(destUri)
    }
    val insertImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { imgUri ->
        if (imgUri != null) editorViewModel.insertImageOntoCurrentPage(imgUri)
    }
    val replaceImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { imgUri ->
        if (imgUri != null) editorViewModel.replaceSelectedImageFromUri(imgUri)
    }
    val importSignatureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { imgUri ->
        if (imgUri != null) editorViewModel.importSignatureImageFromUri(imgUri)
    }
    val pickWatermarkImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { imgUri ->
        if (imgUri != null) editorViewModel.pickWatermarkImageFromUri(imgUri)
    }
    val mergePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) editorViewModel.mergeExternalPdfIntoDraft(uri)
    }
    val replacePagePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) editorViewModel.replaceOrganizerThumbWithPdfUri(uri)
    }
    val addPageImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { imgUri ->
        if (imgUri != null) editorViewModel.insertImagePageAtPendingPosition(imgUri)
    }
    val addPagePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) editorViewModel.insertPdfPagesAtPendingPosition(uri)
    }
    val exportTxtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) editorViewModel.exportExtractedTextToUri(uri)
    }
    val exportImgLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/jpeg")
    ) { uri ->
        if (uri != null) editorViewModel.exportDraftImagesToUri(uri)
    }
    val exportProtectedLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) editorViewModel.exportProtectedCopyToUri(uri)
    }

    LaunchedEffect(editorState.statusMessage, editorState.errorMessage) {
        val msg = editorState.errorMessage ?: editorState.statusMessage ?: return@LaunchedEffect
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        editorViewModel.clearMessages()
    }
    LaunchedEffect(editorState.pendingPrintFilePath) {
        val printPath = editorState.pendingPrintFilePath ?: return@LaunchedEffect
        editorViewModel.consumePendingPrintFile()
        PdfPrintHelper.printPdfFile(context, File(printPath), editorState.documentTitle.ifBlank { state.documentTitle })
    }
    LaunchedEffect(editorState.pendingShareFilePath) {
        val sharePath = editorState.pendingShareFilePath ?: return@LaunchedEffect
        editorViewModel.consumePendingShareFile()
        sharePdfUri(context, sharePath, editorState.documentTitle.ifBlank { state.documentTitle })
    }
    LaunchedEffect(editorState.draftRevision) {
        val draftPath = editorState.workingDraftPath ?: return@LaunchedEffect
        if (editorState.draftRevision > 0) {
            viewModel.reloadFromLocalFile(draftPath, keepPage = state.currentPage)
        }
    }

    // SAF Save / Download launcher
    val saveDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { destUri ->
        if (destUri != null) {
            viewModel.exportToDestination(destUri)
        }
    }

    val pickCaCertLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importTrustedCaCert(uri)
        }
    }

    LaunchedEffect(state.pendingPrintFilePath) {
        val printPath = state.pendingPrintFilePath ?: return@LaunchedEffect
        viewModel.consumePendingPrintFile()
        PdfPrintHelper.printPdfFile(context, File(printPath), state.documentTitle.ifBlank { "Verified_Document.pdf" })
    }

    LaunchedEffect(state.statusToast) {
        val msg = state.statusToast ?: return@LaunchedEffect
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        viewModel.clearStatusToast()
    }

    LaunchedEffect(isScrolling, isDraggingScrollbar) {
        if (isScrolling || isDraggingScrollbar) {
            scrollbarVisible = true
        } else {
            delay(2400)
            scrollbarVisible = false
        }
    }

    fun clampOffsets(newScale: Float, rawX: Float, rawY: Float): Pair<Float, Float> {
        if (newScale <= 1.01f || viewportSize.width == 0 || viewportSize.height == 0) {
            return 0f to 0f
        }
        val maxX = (viewportSize.width * (newScale - 1f)) / 2f
        val maxY = (viewportSize.height * (newScale - 1f)) / 2f
        return rawX.coerceIn(-maxX, maxX) to rawY.coerceIn(-maxY, maxY)
    }

    fun jumpToPage(pageIndex: Int) {
        val target = pageIndex.coerceIn(0, (state.pageCount - 1).coerceAtLeast(0))
        viewModel.onPageChanged(target)
        scope.launch { listState.scrollToItem(target) }
    }

    suspend fun scrubToFractionSuspend(fraction: Float) {
        if (state.pageCount <= 1) return
        val clamped = fraction.coerceIn(0f, 1f)
        val exactPos = clamped * (state.pageCount - 1).toFloat()
        val pageIdx = exactPos.toInt().coerceIn(0, state.pageCount - 1)
        val subFrac = (exactPos - pageIdx.toFloat()).coerceIn(0f, 0.999f)
        val info = listState.layoutInfo
        val itemStep = ((info.visibleItemsInfo.firstOrNull()?.size ?: 1200) + info.mainAxisItemSpacing).coerceAtLeast(1)
        val offsetPx = (subFrac * itemStep).roundToInt()
        listState.scrollToItem(pageIdx, offsetPx)
    }

    LaunchedEffect(uriString) {
        viewModel.openUri(uriString)
        if (initialEditOpen) {
            editorViewModel.openDocumentIfNeeded(uriString, 0, viewModel.getActivePassword())
        }
    }

    // Direct-open the exact Editor tool/sheet requested from Home Screen once the Editor draft is ready
    LaunchedEffect(initialAction, editorState.workingDraftPath, editorState.pageCount, state.pageCount) {
        val action = initialAction
        if (!initialEditOpen || action.isNullOrBlank() || initialActionDispatched) return@LaunchedEffect
        if (action == "VERIFY_SIGNATURE") {
            if (state.pageCount > 0 || editorState.pageCount > 0) {
                initialActionDispatched = true
                editorViewModel.selectCategory(EditorCategory.PROTECT)
                viewModel.openSignatureVerifySheet()
            }
            return@LaunchedEffect
        }
        if (editorState.workingDraftPath == null || editorState.pageCount <= 0) return@LaunchedEffect
        initialActionDispatched = true
        when (action) {
            "ORGANIZE" -> {
                editorViewModel.selectCategory(EditorCategory.PAGES)
                editorViewModel.openPagesOrganizer()
            }
            "MERGE" -> {
                editorViewModel.selectCategory(EditorCategory.PAGES)
                mergePdfLauncher.launch(arrayOf("application/pdf"))
            }
            "SPLIT" -> {
                editorViewModel.selectCategory(EditorCategory.PAGES)
                editorViewModel.showSplitDialog(true)
            }
            "PAGE_NUMBERS" -> {
                editorViewModel.selectCategory(EditorCategory.PAGES)
                editorViewModel.showPageNumbersDialog(true)
            }
            "PDF_TO_IMAGES", "PDF_TO_TEXT" -> {
                editorViewModel.selectCategory(EditorCategory.TOOLS)
                editorViewModel.showConvertSheet(true)
            }
            "COMPRESS" -> {
                editorViewModel.selectCategory(EditorCategory.TOOLS)
                editorViewModel.showCompressDialog(true)
            }
            "REMOVE_LINKS" -> {
                editorViewModel.selectCategory(EditorCategory.TOOLS)
                editorViewModel.showLinkRemoverDialog(true)
            }
            "REMOVE_WATERMARK" -> {
                editorViewModel.selectCategory(EditorCategory.TOOLS)
                editorViewModel.showWatermarkRemoverDialog(true)
            }
            "PROTECT" -> {
                editorViewModel.selectCategory(EditorCategory.PROTECT)
                editorViewModel.showProtectDialog(true)
            }
            "UNLOCK" -> {
                editorViewModel.selectCategory(EditorCategory.PROTECT)
                editorViewModel.showUnlockDialog(true)
            }
            "WATERMARK" -> {
                editorViewModel.selectCategory(EditorCategory.INSERT)
                editorViewModel.showWatermarkDialog(true)
            }
            "METADATA" -> {
                editorViewModel.selectCategory(EditorCategory.PROTECT)
                editorViewModel.openMetadataDialog()
            }
            "OCR_PDF" -> {
                editorViewModel.selectCategory(EditorCategory.TOOLS)
                editorViewModel.openTextAndOcrSheet(autoRunOcr = false)
            }
        }
    }

    LaunchedEffect(state.pageCount, state.initialResumePage) {
        if (state.pageCount > 0 && state.initialResumePage > 0) {
            jumpToPage(state.initialResumePage)
        }
    }

    val prefetchWidthPx = with(LocalDensity.current) {
        (LocalConfiguration.current.screenWidthDp.dp.toPx() * 1.45f).toInt().coerceIn(800, 1600)
    }
    LaunchedEffect(isScrolling, isDraggingScrollbar, state.pageCount) {
        if (state.pageCount > 0 && !isScrolling && !isDraggingScrollbar) {
            delay(140)
            val idx = findDominantVisiblePage(listState, state.pageCount)
            viewModel.onPageChanged(idx)
            viewModel.schedulePredictivePrefetch(idx, prefetchWidthPx)
        }
    }

    val canvasBackground = when (state.canvasTheme) {
        ReadingCanvasTheme.LIGHT -> Color(0xFFE5E7EB)
        ReadingCanvasTheme.DARK_CANVAS -> Color(0xFF101216)
        ReadingCanvasTheme.NIGHT_INVERTED -> Color(0xFF07080A)
    }

    val headerBg = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)
    val headerFg = MaterialTheme.colorScheme.onSurface
    val isCurrentBookmarked = state.bookmarkedPages.contains(state.currentPage)

    // Root full-screen Box: PDF viewport NEVER resizes when header hides/shows -> zero layout lag!
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(canvasBackground)
            .onSizeChanged { viewportSize = it }
    ) {
        // 1. Full-Screen Edge-to-Edge PDF Canvas
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = {
                            if (latestIsEditOverlayOpen) return@detectTapGestures
                            if (latestActiveValidateWidget != null) {
                                viewModel.dismissValidatePill()
                            } else if (!latestIsSearchMode) {
                                viewModel.toggleControlsVisibility()
                            }
                        },
                        onDoubleTap = { tapOffset ->
                            if (latestIsEditOverlayOpen) return@detectTapGestures
                            scope.launch {
                                val startScale = scaleAnim.value
                                val startX = offsetX
                                val startY = offsetY
                                val target = if (startScale > 1.35f) 1.0f else 1.85f
                                val (endX, endY) = if (target <= 1.01f) {
                                    0f to 0f
                                } else {
                                    val cx = (viewportSize.width / 2f - tapOffset.x) * (target - 1f)
                                    val cy = (viewportSize.height / 2f - tapOffset.y) * (target - 1f)
                                    clampOffsets(target, cx, cy)
                                }
                                scaleAnim.animateTo(target, tween(240, easing = FastOutSlowInEasing)) {
                                    val frac = if (kotlin.math.abs(target - startScale) > 0.001f) {
                                        ((value - startScale) / (target - startScale)).coerceIn(0f, 1f)
                                    } else 1f
                                    offsetX = startX + (endX - startX) * frac
                                    offsetY = startY + (endY - startY) * frac
                                }
                            }
                        }
                    )
                }
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent()
                                val activePointers = event.changes.count { it.pressed }
                                if (activePointers >= 2) {
                                    val rawZoom = event.calculateZoom()
                                    // Smoothly damp noisy single-frame finger spikes so pinch never jumps suddenly
                                    val zoomChange = if (rawZoom.isFinite()) rawZoom.coerceIn(0.90f, 1.12f) else 1f
                                    val panChange = event.calculatePan()
                                    val centroid = event.calculateCentroid(useCurrent = true)
                                    val oldScale = scaleAnim.value
                                    val newScale = (oldScale * zoomChange).coerceIn(1f, 5.0f)
                                    val factor = if (oldScale > 0f) newScale / oldScale else 1f

                                    val focalX = centroid.x - viewportSize.width / 2f
                                    val focalY = centroid.y - viewportSize.height / 2f
                                    val rawX = (offsetX - focalX) * factor + focalX + panChange.x
                                    val rawY = (offsetY - focalY) * factor + focalY + panChange.y
                                    val (cx, cy) = clampOffsets(newScale, rawX, rawY)

                                    scope.launch { scaleAnim.snapTo(newScale) }
                                    offsetX = cx
                                    offsetY = cy

                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                } else if (activePointers == 1 && scaleAnim.value > 1.03f && latestAllowZoomedSingleFingerPan && event.changes.none { it.isConsumed }) {
                                    val panChange = event.calculatePan()
                                    val maxX = (viewportSize.width * (scaleAnim.value - 1f)) / 2f
                                    val maxY = (viewportSize.height * (scaleAnim.value - 1f)) / 2f
                                    val nextX = (offsetX + panChange.x).coerceIn(-maxX, maxX)
                                    val nextY = (offsetY + panChange.y).coerceIn(-maxY, maxY)
                                    val movedX = abs(nextX - offsetX) > 0.5f
                                    val movedY = abs(nextY - offsetY) > 0.5f
                                    offsetX = nextX
                                    offsetY = nextY
                                    if (movedX || movedY) {
                                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            when {
                state.isLoading -> CircularProgressIndicator()
                state.errorMessage != null -> {
                    Text(
                        text = state.errorMessage ?: "Error loading PDF",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(24.dp)
                    )
                }
                state.pageCount > 0 -> {
                    val density = LocalDensity.current
                    val imeBottomPx = WindowInsets.ime.getBottom(density)
                    val imeBottomDp = with(density) { imeBottomPx.toDp() }
                    val screenWidthPx = with(density) {
                        LocalConfiguration.current.screenWidthDp.dp.toPx().toInt()
                    }

                    // Keep inline-edited or newly inserted text smoothly above the keyboard & Adobe text bar
                    LaunchedEffect(editorState.inlineEditingTextId, imeBottomPx) {
                        val activeId = editorState.inlineEditingTextId ?: return@LaunchedEffect
                        val activeAnnot = editorState.annotations.firstOrNull { it.id == activeId } as? PdfEditAnnotation.FreeText
                            ?: return@LaunchedEffect
                        if (imeBottomPx <= 0) return@LaunchedEffect
                        val itemInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == activeAnnot.pageIndex }
                        if (itemInfo == null) {
                            listState.animateScrollToItem(activeAnnot.pageIndex, 0)
                            return@LaunchedEffect
                        }
                        val annotScreenY = itemInfo.offset + (activeAnnot.yNorm.coerceIn(0f, 0.96f) * itemInfo.size)
                        val toolbarReservePx = with(density) { 128.dp.toPx() }
                        val topSafeY = with(density) { 96.dp.toPx() }
                        val safeBottomY = (listState.layoutInfo.viewportEndOffset - imeBottomPx - toolbarReservePx)
                            .coerceAtLeast(topSafeY + with(density) { 48.dp.toPx() })
                        if (annotScreenY > safeBottomY) {
                            val targetY = (topSafeY + (safeBottomY - topSafeY) * 0.55f)
                            listState.animateScrollBy(annotScreenY - targetY)
                        } else if (annotScreenY < topSafeY) {
                            listState.animateScrollBy(annotScreenY - topSafeY)
                        }
                    }
                    // Smoothness-first two-stage resolution with slightly sharper crisp cap for 7x zoom
                    val crispWidthPx = (screenWidthPx * 1.5f).toInt().coerceIn(800, 1680)
                    val fastPreviewWidthPx = (screenWidthPx * 0.55f).toInt().coerceIn(320, 540)
                    val activeMotion = isScrolling || isDraggingScrollbar

                    LazyColumn(
                        state = listState,
                        userScrollEnabled = !isEditOverlayOpen || editorState.activeTool == PdfAnnotationTool.PAN,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = scaleAnim.value,
                                scaleY = scaleAnim.value,
                                translationX = offsetX,
                                translationY = offsetY
                            ),
                        // Fixed top padding keeps page 1 cleanly below floating header with zero reflow on toggle
                        contentPadding = PaddingValues(top = 84.dp, bottom = if (isEditOverlayOpen) (210.dp + imeBottomDp) else 24.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(state.pageCount, key = { it }) { pageIndex ->
                            SmoothPdfPageItem(
                                pageIndex = pageIndex,
                                fastWidthPx = fastPreviewWidthPx,
                                crispWidthPx = crispWidthPx,
                                currentZoomScale = scaleAnim.value,
                                isActivelyMoving = activeMotion,
                                canvasTheme = state.canvasTheme,
                                highlightBoxes = state.searchBoxesByPage[pageIndex].orEmpty(),
                                detectedSigWidgets = state.detectedSignatureWidgets.filter { it.pageIndex == pageIndex },
                                verifiedWidgets = state.verifiedSignatureWidgets.filter { it.pageIndex == pageIndex },
                                onSignatureWidgetTapped = { viewModel.onSignatureWidgetTapped(it) },
                                linksProvider = { viewModel.getPageLinks(pageIndex) },
                                onLinkTapped = { link ->
                                    if (link.uri.isNotBlank()) {
                                        pendingExternalLinkUrl = link.uri
                                    } else if (link.targetPageIndex in 0 until state.pageCount) {
                                        scope.launch { listState.animateScrollToItem(link.targetPageIndex) }
                                    }
                                },
                                draftRenderVersion = state.draftRenderVersion,
                                isEditMode = isEditOverlayOpen,
                                pageAnnotations = editorState.annotations.filter { it.pageIndex == pageIndex },
                                imageBitmaps = editorState.imageBitmaps,
                                selectedAnnotationId = editorState.selectedAnnotationId,
                                inlineEditingTextId = editorState.inlineEditingTextId,
                                existingTextBlocks = if (isEditOverlayOpen && editorState.isEditExistingTextMode) editorState.pageTextBlocksByPage[pageIndex].orEmpty() else emptyList(),
                                existingImageBlocks = if (isEditOverlayOpen && editorState.isEditExistingTextMode) editorState.pageImageBlocksByPage[pageIndex].orEmpty() else emptyList(),
                                scannedTextBlocks = if (isEditOverlayOpen && editorState.isEditExistingTextMode) editorState.scannedTextBlocksByPage[pageIndex].orEmpty() else emptyList(),
                                activeEditTool = if (isEditOverlayOpen) editorState.activeTool else PdfAnnotationTool.PAN,
                                activeEditColorArgb = editorState.activeColorArgb,
                                activeEditStrokePt = editorState.strokeWidthPt,
                                onEditTap = { pt ->
                                    if (editorState.activeTool == PdfAnnotationTool.TEXT || editorState.activeTool == PdfAnnotationTool.FILL_TEXT) {
                                        editorViewModel.startInlineTextAt(pageIndex, pt)
                                    } else {
                                        editorViewModel.onCanvasTapOnPage(pageIndex, pt)
                                    }
                                },
                                onSelectLayer = { id -> if (id != null) editorViewModel.syncCurrentPage(pageIndex); editorViewModel.selectObjectById(id) },
                                onDoubleTapTextLayer = { id -> editorViewModel.syncCurrentPage(pageIndex); editorViewModel.startInlineEditOnAnnotation(id) },
                                onInlineTextChange = { id, txt -> editorViewModel.updateInlineTextLive(id, txt) },
                                onFinishInlineText = { editorViewModel.finishInlineTextEdit() },
                                onBeginLayerDrag = { editorViewModel.beginObjectDragUndoSnapshot() },
                                onMoveLayer = { dx, dy -> editorViewModel.moveSelectedObjectLive(dx, dy) },
                                onResizeLayer = { dx, dy -> editorViewModel.resizeSelectedObjectLive(dx, dy) },
                                onTapExistingTextBlock = { blk -> editorViewModel.syncCurrentPage(pageIndex); editorViewModel.convertExistingTextBlockToInlineLayer(blk) },
                                onTapExistingImageBlock = { blk -> editorViewModel.syncCurrentPage(pageIndex); editorViewModel.convertExistingImageBlockToLayer(blk) },
                                onTapScannedTextBlock = { blk -> editorViewModel.syncCurrentPage(pageIndex); editorViewModel.convertScannedTextBlockToInlineLayer(blk) },
                                resolveTypeface = { fam, b, i -> editorViewModel.resolveFontTypeface(fam, b, i) },
                                onEditMarkupDrag = { s, e -> editorViewModel.addMarkupDragOnPage(pageIndex, s, e) },
                                onEditShapeDrag = { s, e -> editorViewModel.addShapeDragOnPage(pageIndex, s, e) },
                                onEditInkStroke = { pts -> editorViewModel.addInkStrokeOnPage(pageIndex, pts) },
                                initialAspectRatio = viewModel.getCachedAspectRatio(pageIndex),
                                aspectRatioProvider = { viewModel.getPageAspectRatio(pageIndex) },
                                renderProvider = { width -> viewModel.renderPage(pageIndex, width) },
                                tileProvider = { l, t, r, b, fullW ->
                                    viewModel.renderHighZoomTile(pageIndex, l, t, r, b, fullW)
                                }
                            )
                        }
                    }
                }
            }
        }

        // 2. Floating Premium Single-Row Header (slides & fades smoothly over PDF with zero layout jump)
        androidx.compose.animation.AnimatedVisibility(
            visible = !isEditOverlayOpen && (state.controlsVisible || isSearchMode),
            enter = slideInVertically(tween(240, easing = FastOutSlowInEasing)) { -it } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(210, easing = FastOutSlowInEasing)) { -it } + fadeOut(tween(170)),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Surface(
                color = headerBg,
                contentColor = headerFg,
                shadowElevation = 6.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.statusBarsPadding()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isSearchMode) {
                            IconButton(
                                onClick = {
                                    isSearchMode = false
                                    viewModel.clearSearch()
                                },
                                modifier = Modifier.size(42.dp)
                            ) {
                                Icon(Icons.Outlined.Close, contentDescription = "Close search", tint = headerFg, modifier = Modifier.size(22.dp))
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0x1FFFFFFF),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .padding(end = 4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 10.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    if (state.searchQuery.isEmpty()) {
                                        Text(
                                            text = "Search in PDF...",
                                            color = Color(0xFF9CA3AF),
                                            fontSize = 14.sp
                                        )
                                    }
                                    BasicTextField(
                                        value = state.searchQuery,
                                        onValueChange = { q ->
                                            viewModel.searchText(q)
                                        },
                                        singleLine = true,
                                        textStyle = TextStyle(color = headerFg, fontSize = 14.sp),
                                        cursorBrush = SolidColor(Color(0xFFA5B4FC)),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }

                            if (state.searchQuery.isNotBlank()) {
                                val matchText = if (state.searchHits.isNotEmpty()) {
                                    val shown = if (state.activeHitIndex >= 0) state.activeHitIndex + 1 else 0
                                    "$shown/${state.searchHits.size}"
                                } else if (state.isSearching) {
                                    "..."
                                } else {
                                    "0"
                                }
                                Text(
                                    text = matchText,
                                    color = Color(0xFFE5E7EB),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                            }

                            IconButton(
                                onClick = { viewModel.selectPreviousHit()?.let(::jumpToPage) },
                                enabled = state.searchHits.isNotEmpty(),
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.KeyboardArrowUp,
                                    contentDescription = "Previous match",
                                    tint = if (state.searchHits.isNotEmpty()) headerFg else Color(0xFF6B7280),
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            IconButton(
                                onClick = { viewModel.selectNextHit()?.let(::jumpToPage) },
                                enabled = state.searchHits.isNotEmpty(),
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.KeyboardArrowDown,
                                    contentDescription = "Next match",
                                    tint = if (state.searchHits.isNotEmpty()) headerFg else Color(0xFF6B7280),
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        } else {
                            // Normal Header: Back + Filename + [Search, Thumbnails, Bookmark, 3-dot Menu]
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.size(42.dp)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.ArrowBack,
                                    contentDescription = "Back",
                                    tint = headerFg,
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            Text(
                                text = state.documentTitle.ifBlank { "Document.pdf" },
                                color = headerFg,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 4.dp)
                            )

                            IconButton(
                                onClick = {
                                    isSearchMode = true
                                    viewModel.onSearchOpened()
                                },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(Icons.Outlined.Search, contentDescription = "Search", tint = headerFg, modifier = Modifier.size(21.dp))
                            }

                            IconButton(
                                onClick = { showThumbnailsSheet = true },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(Icons.Outlined.GridView, contentDescription = "Thumbnails", tint = headerFg, modifier = Modifier.size(21.dp))
                            }

                            // Bookmark icon directly between Thumbnails and Three-dot menu
                            IconButton(
                                onClick = viewModel::toggleCurrentPageBookmark,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = if (isCurrentBookmarked) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder,
                                    contentDescription = "Bookmark page",
                                    tint = if (isCurrentBookmarked) MaterialTheme.colorScheme.primary else headerFg,
                                    modifier = Modifier.size(21.dp)
                                )
                            }

                            Box {
                                IconButton(
                                    onClick = { showOverflowMenu = true },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(Icons.Outlined.MoreVert, contentDescription = "Menu", tint = headerFg, modifier = Modifier.size(21.dp))
                                }
                                DropdownMenu(
                                    expanded = showOverflowMenu,
                                    onDismissRequest = { showOverflowMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Save to file") },
                                        leadingIcon = { Icon(Icons.Outlined.Download, null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            val suggested = state.documentTitle.ifBlank { "Document.pdf" }
                                            saveDocumentLauncher.launch(suggested)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Print") },
                                        leadingIcon = { Icon(Icons.Outlined.Print, null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            viewModel.requestPrintCurrentPdf()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            val label = when (state.canvasTheme) {
                                                ReadingCanvasTheme.DARK_CANVAS -> "Theme: Dark"
                                                ReadingCanvasTheme.LIGHT -> "Theme: Light"
                                                ReadingCanvasTheme.NIGHT_INVERTED -> "Theme: Night"
                                            }
                                            Text(label)
                                        },
                                        leadingIcon = { Icon(Icons.Outlined.DarkMode, null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            viewModel.cycleCanvasTheme()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Bookmark") },
                                        leadingIcon = { Icon(Icons.Outlined.Bookmarks, null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            showBookmarksSheet = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Verify Digital Sign") },
                                        leadingIcon = { Icon(Icons.Outlined.VerifiedUser, null) },
                                        onClick = { showOverflowMenu = false; viewModel.openSignatureVerifySheet() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Share") },
                                        leadingIcon = { Icon(Icons.Outlined.Share, null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            val activeDraft = editorState.workingDraftPath?.takeIf { editorState.draftRevision > 0 }
                                            scope.launch { sharePdfUri(context, activeDraft ?: uriString, state.documentTitle) }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Info") },
                                        leadingIcon = { Icon(Icons.Outlined.Info, null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            showInfoDialog = true
                                        }
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = Color(0x26FFFFFF))
                }
            }
        }

        // Foxit-style floating "Validate Signature" pill when user taps dotted signature widget in Reader
        if (!isEditOverlayOpen && state.activeValidateWidget != null) {
            Surface(
                onClick = { viewModel.openSignatureVerifySheet() },
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFF1F242D),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 66.dp)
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

        if (state.isBusySignature) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                shadowElevation = 8.dp,
                modifier = Modifier.align(Alignment.Center)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.2.dp, color = Color(0xFF22C55E))
                    Text("Verifying signature...", color = Color.White, fontSize = 13.sp)
                }
            }
        }

        // 2B. Seamless In-Place 48dp Editor Top Bar (swaps in over Reader header without reloading PDF!)
        androidx.compose.animation.AnimatedVisibility(
            visible = isEditOverlayOpen,
            enter = slideInVertically(tween(200, easing = FastOutSlowInEasing)) { -it } + fadeIn(tween(180)),
            exit = slideOutVertically(tween(180, easing = FastOutSlowInEasing)) { -it } + fadeOut(tween(150)),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            var signedWarningDismissed by remember(uriString) { mutableStateOf(false) }
            Column(modifier = Modifier.fillMaxWidth()) {
                ReaderEditTopBar(
                    state = editorState,
                    currentPage = state.currentPage,
                    pageCount = state.pageCount,
                    onCloseEditMode = { editorViewModel.requestExit { isEditOverlayOpen = false } },
                    onUndo = { editorViewModel.undo() },
                    onRedo = { editorViewModel.redo() },
                    onSave = { saveEditedPdfLauncher.launch(editorViewModel.suggestedSaveFileName()) },
                    onShare = { editorViewModel.prepareShareCurrentPdf() },
                    onShowInfo = { showInfoDialog = true }
                )
                // Signed-PDF Edit Warning Banner (non-destructive: warns that editing a copy may invalidate signatures)
                if (state.detectedSignatureWidgets.isNotEmpty() && !signedWarningDismissed) {
                    Surface(
                        color = Color(0xEB3B2608),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Digitally signed PDF — editing a copy may invalidate signatures. Original stays untouched.",
                                color = Color(0xFFFDE68A),
                                fontSize = 11.5.sp,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { signedWarningDismissed = true }) {
                                Text("OK", color = Color(0xFFFBBF24), fontSize = 11.5.sp)
                            }
                        }
                    }
                }

            }
        }

        // 3. Continuous 90Hz Right-Side Vertical Scrubber (zero page-by-page stutter!)
        if (state.pageCount > 1) {
            GoogleDriveVerticalScrubber(
                visible = isEditOverlayOpen || scrollbarVisible || isDraggingScrollbar,
                listState = listState,
                currentPage = state.currentPage,
                pageCount = state.pageCount,
                isDragging = isDraggingScrollbar,
                onDragStateChanged = { isDraggingScrollbar = it },
                onScrubFraction = { frac -> scrubToFractionSuspend(frac) },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(top = 64.dp, bottom = if (isEditOverlayOpen) 196.dp else 84.dp)
            )
        }

        // 4. Bottom-Right Floating Edit Button (opens 5-Tab Edit Overlay directly on THIS Reader screen!)
        androidx.compose.animation.AnimatedVisibility(
            visible = !isEditOverlayOpen && state.controlsVisible && !isSearchMode && state.pageCount > 0,
            enter = scaleIn(tween(200, easing = FastOutSlowInEasing)) + fadeIn(tween(180)),
            exit = scaleOut(tween(170, easing = FastOutSlowInEasing)) + fadeOut(tween(150)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 16.dp, bottom = 20.dp)
        ) {
            FloatingActionButton(
                onClick = {
                    editorViewModel.openDocumentIfNeeded(uriString, state.currentPage, viewModel.getActivePassword())
                    isEditOverlayOpen = true
                },
                shape = RoundedCornerShape(16.dp),
                containerColor = Color(0xFFE8DEF8),
                contentColor = Color(0xFF1D192B),
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp),
                modifier = Modifier.size(52.dp)
            ) {
                Icon(Icons.Outlined.Edit, contentDescription = "Edit PDF", modifier = Modifier.size(22.dp))
            }
        }

        // 5. Seamless 5-Tab Bottom Editor Dock (slides up 200ms over the same Reader page!)
        androidx.compose.animation.AnimatedVisibility(
            visible = isEditOverlayOpen,
            enter = slideInVertically(tween(200, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(180)),
            exit = slideOutVertically(tween(180, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(150)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            ReaderEditBottomDock(
                state = editorState,
                viewModel = editorViewModel,
                onPickImage = { insertImageLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onReplaceImage = { replaceImageLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onPickMergePdf = { mergePdfLauncher.launch(arrayOf("application/pdf")) },
                onVerifySignature = { viewModel.openSignatureVerifySheet() }
            )
        }


        // Unsaved Edit Changes Warning Dialog (Save / Discard / Cancel)
        if (isEditOverlayOpen && editorState.showDiscardDialog) {
            AlertDialog(
                onDismissRequest = { editorViewModel.dismissDiscardDialog() },
                title = { Text("Unsaved changes") },
                text = { Text("You have unsaved edits in this PDF. Do you want to save your changes, or discard them without saving?") },
                confirmButton = {
                    Button(
                        onClick = {
                            editorViewModel.dismissDiscardDialog()
                            saveEditedPdfLauncher.launch(editorViewModel.suggestedSaveFileName())
                        }
                    ) {
                        Text("Save")
                    }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { editorViewModel.dismissDiscardDialog() }) {
                            Text("Cancel")
                        }
                        TextButton(
                            onClick = {
                                editorViewModel.discardAllUnsavedEditsAndResetDraft {
                                    isEditOverlayOpen = false
                                }
                            }
                        ) {
                            Text("Discard", color = Color(0xFFEF4444))
                        }
                    }
                }
            )
        }

        if (editorState.isSaving || editorState.isBusyTool) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.42f))
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent().changes.forEach { it.consume() }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                shadowElevation = 8.dp
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.2.dp, color = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (editorState.isSaving) "Saving PDF copy..." else editorState.busyMessage.ifBlank { "Updating draft..." },
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 13.sp
                    )
                    if (!editorState.isSaving && (editorState.busyMessage.contains("OCR", ignoreCase = true) || editorState.busyMessage.contains("scan", ignoreCase = true))) {
                        TextButton(onClick = { editorViewModel.cancelActiveOcr() }) {
                            Text("Cancel", color = Color(0xFFFF8A80), fontSize = 12.sp)
                        }
                    }
                }
            }
            }
        }
    }

    // TC-002: Digital Signature Invalidation Warning Dialog when entering Edit mode on a signed PDF
    if (showSignedEditWarning) {
        AlertDialog(
            onDismissRequest = { showSignedEditWarning = false },
            title = { Text("Digitally Signed PDF") },
            text = {
                Text("This PDF contains a cryptographic digital signature. Editing and saving this document will invalidate its digital signature. Continue editing a copy?")
            },
            confirmButton = {
                TextButton(onClick = { showSignedEditWarning = false }) {
                    Text("Continue Editing")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showSignedEditWarning = false
                    isEditOverlayOpen = false
                }) {
                    Text("View Only")
                }
            }
        )
    }

    // TC-018: External Hyperlink Confirmation Dialog in Reader mode
    pendingExternalLinkUrl?.let { url ->
        AlertDialog(
            onDismissRequest = { pendingExternalLinkUrl = null },
            title = { Text("Open External Link?") },
            text = { Text(url, maxLines = 4, overflow = TextOverflow.Ellipsis) },
            confirmButton = {
                TextButton(onClick = {
                    pendingExternalLinkUrl = null
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    }
                }) {
                    Text("Open")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingExternalLinkUrl = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // In-Place Editor Dialogs & Bottom Sheets (reusing untouched editing engines)
    if (isEditOverlayOpen) {
        ReaderEditOverlayDialogs(
            state = editorState,
            viewModel = editorViewModel,
            onExportTextUri = { exportTxtLauncher.launch("${editorState.documentTitle.substringBeforeLast('.')}.txt") },
            onExportImagesUri = { exportImgLauncher.launch("${editorState.documentTitle.substringBeforeLast('.')}_page_${state.currentPage + 1}.jpg") },
            onExportProtectedUri = { exportProtectedLauncher.launch("${editorState.documentTitle.substringBeforeLast('.')}_Protected.pdf") },
            onImportSignatureImage = { importSignatureLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            onPickWatermarkImage = { pickWatermarkImageLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            onPickReplacePagePdf = { replacePagePdfLauncher.launch(arrayOf("application/pdf")) },
            onPickAddPageImage = { addPageImageLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            onPickAddPagePdf = { addPagePdfLauncher.launch(arrayOf("application/pdf")) }
        )
    }

    // Thumbnails Sheet
    if (showThumbnailsSheet && state.pageCount > 0) {
        ModalBottomSheet(onDismissRequest = { showThumbnailsSheet = false }) {
            Text(
                text = "Pages (${state.pageCount})",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 104.dp),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.height(420.dp)
            ) {
                items(state.pageCount, key = { "thumb_$it" }) { idx ->
                    ThumbnailGridItem(
                        pageIndex = idx,
                        isSelected = idx == state.currentPage,
                        renderThumbnail = { viewModel.renderThumbnail(idx) },
                        onClick = {
                            showThumbnailsSheet = false
                            jumpToPage(idx)
                        }
                    )
                }
            }
        }
    }

    // Bookmarks & Table of Contents (TOC) Editor Sheet
    if (showBookmarksSheet) {
        var bmTab by remember { mutableIntStateOf(if (state.outlineEntries.isNotEmpty() && state.bookmarks.isEmpty()) 1 else 0) }
        var newBmLabel by remember(state.currentPage) { mutableStateOf("Page ${state.currentPage + 1}") }
        var editingPageIdx by remember { mutableStateOf<Int?>(null) }
        var editingLabel by remember { mutableStateOf("") }

        ModalBottomSheet(onDismissRequest = { showBookmarksSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Bookmarks & Table of Contents", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = bmTab == 0,
                            onClick = { bmTab = 0 },
                            label = { Text("Bookmarks (${state.bookmarks.size})") }
                        )
                        FilterChip(
                            selected = bmTab == 1,
                            onClick = { bmTab = 1 },
                            label = { Text("TOC (${state.outlineEntries.size})") }
                        )
                    }
                }

                if (bmTab == 0) {
                    // Add / Update Bookmark at Current Page
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = newBmLabel,
                            onValueChange = { newBmLabel = it },
                            label = { Text("Bookmark title (Page ${state.currentPage + 1})") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = {
                            viewModel.upsertCustomBookmark(state.currentPage, newBmLabel)
                        }) {
                            Text("Add")
                        }
                    }

                    if (state.bookmarks.isEmpty()) {
                        Text(
                            "No custom bookmarks yet. Add one above or import from the PDF's Table of Contents tab.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LazyColumn(modifier = Modifier.height(280.dp)) {
                            items(state.bookmarks, key = { it.pageIndex }) { bm ->
                                if (editingPageIdx == bm.pageIndex) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedTextField(
                                            value = editingLabel,
                                            onValueChange = { editingLabel = it },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(onClick = {
                                            viewModel.upsertCustomBookmark(bm.pageIndex, editingLabel)
                                            editingPageIdx = null
                                        }) { Text("Save") }
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                showBookmarksSheet = false
                                                jumpToPage(bm.pageIndex)
                                            }
                                            .padding(vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(bm.label, fontWeight = FontWeight.Medium)
                                            Text(
                                                "Page ${bm.pageIndex + 1}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(onClick = {
                                            editingPageIdx = bm.pageIndex
                                            editingLabel = bm.label
                                        }) {
                                            Icon(Icons.Outlined.Edit, contentDescription = "Rename bookmark")
                                        }
                                        IconButton(onClick = { viewModel.deleteBookmark(bm.pageIndex) }) {
                                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete bookmark")
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    if (state.outlineEntries.isEmpty()) {
                        Text(
                            "This PDF has no embedded Table of Contents. Use the Bookmarks tab to create your own chapters.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        OutlinedButton(
                            onClick = {
                                viewModel.importOutlineAsBookmarks()
                                bmTab = 0
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Import All TOC Headings to Editable Bookmarks")
                        }
                        LazyColumn(modifier = Modifier.height(280.dp)) {
                            items(state.outlineEntries.size, key = { idx -> "toc_${idx}_${state.outlineEntries[idx].pageIndex}" }) { idx ->
                                val entry = state.outlineEntries[idx]
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            showBookmarksSheet = false
                                            jumpToPage(entry.pageIndex)
                                        }
                                        .padding(
                                            start = (entry.depth.coerceAtMost(4) * 14).dp,
                                            top = 8.dp,
                                            bottom = 8.dp
                                        ),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(entry.title, modifier = Modifier.weight(1f), maxLines = 2)
                                    Text(
                                        "p.${entry.pageIndex + 1}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // PDF Info Dialog
    if (showInfoDialog) {
        val m = state.metadata
        AlertDialog(
            onDismissRequest = { showInfoDialog = false },
            title = { Text("PDF Information") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Name: ${state.documentTitle.ifBlank { m.title }}")
                    Text("Size: ${Formatters.formatFileSize(state.fileSizeBytes)}")
                    Text("Pages: ${m.pageCount}")
                    Text("Format: ${m.format}")
                    Text("Encryption: ${m.encryption}")
                    if (m.author.isNotBlank()) Text("Author: ${m.author}")
                }
            },
            confirmButton = {
                TextButton(onClick = { showInfoDialog = false }) { Text("Close") }
            }
        )
    }

    // In-Place Digital Signature Verification Bottom Sheet (shared composable — direct inside Reader)
    if (state.showSignatureVerifySheet) {
        DigitalSignatureVerifyBottomSheet(
            report = state.signatureReport,
            containerColor = MaterialTheme.colorScheme.surface,
            accentColor = Color(0xFF2563EB),
            onDismiss = { viewModel.closeSignatureVerifySheet() },
            onPrintVerified = { sig -> viewModel.printVerifiedPdfCopy(sig) },
            onTrustEmbeddedCa = { viewModel.trustEmbeddedIssuerCaAndReverify() },
            onImportRootCa = { pickCaCertLauncher.launch(arrayOf("*/*")) },
            importedCaNames = state.importedCaNames,
            onRemoveTrustedCa = { viewModel.removeImportedCa(it) }
        )
    }

    // Password Dialog
    if (state.needsPassword) {
        AlertDialog(
            onDismissRequest = onBack,
            title = { Text("Password Protected PDF") },
            text = {
                Column {
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        label = { Text("Document Password") }
                    )
                    state.passwordError?.let { err ->
                        Spacer(Modifier.height(6.dp))
                        Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.submitPassword(passwordInput) }) { Text("Unlock") }
            },
            dismissButton = {
                TextButton(onClick = onBack) { Text("Cancel") }
            }
        )
    }
}

/**
 * Premium slim right-edge vertical fast-scroll thumb + dark glass page pill.
 * Uses rememberUpdatedState so subsequent drags ALWAYS start from the exact current page
 * under the user's thumb—never jumping back to page 1.
 */
private fun findDominantVisiblePage(listState: LazyListState, pageCount: Int): Int {
    if (pageCount <= 1) return 0
    val info = listState.layoutInfo
    val items = info.visibleItemsInfo
    if (items.isEmpty()) return listState.firstVisibleItemIndex.coerceIn(0, pageCount - 1)
    val vpStart = info.viewportStartOffset
    val vpEnd = info.viewportEndOffset
    var bestPage = items.first().index
    var bestVisiblePx = -1
    for (item in items) {
        val visTop = maxOf(item.offset, vpStart)
        val visBot = minOf(item.offset + item.size, vpEnd)
        val visH = (visBot - visTop).coerceAtLeast(0)
        if (visH > bestVisiblePx) {
            bestVisiblePx = visH
            bestPage = item.index
        }
    }
    return bestPage.coerceIn(0, pageCount - 1)
}

@Composable
private fun ScrubberPagePill(
    listState: LazyListState,
    isDragging: Boolean,
    dragFractionProvider: () -> Float,
    pageCount: Int
) {
    val livePage by remember(listState, pageCount) {
        derivedStateOf { findDominantVisiblePage(listState, pageCount) }
    }
    val displayedPage = if (isDragging) {
        (dragFractionProvider() * (pageCount - 1).coerceAtLeast(1)).roundToInt().coerceIn(0, (pageCount - 1).coerceAtLeast(0))
    } else {
        livePage
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xEB1D1F26),
        contentColor = Color(0xFFF9FAFB),
        shadowElevation = 5.dp,
        modifier = Modifier
            .padding(end = 6.dp)
            .border(0.8.dp, Color(0x33FFFFFF), RoundedCornerShape(14.dp))
    ) {
        Text(
            text = "${displayedPage + 1}/$pageCount",
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun GoogleDriveVerticalScrubber(
    visible: Boolean,
    listState: LazyListState,
    currentPage: Int,
    pageCount: Int,
    isDragging: Boolean,
    onDragStateChanged: (Boolean) -> Unit,
    onScrubFraction: suspend (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    androidx.compose.animation.AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(140)),
        exit = fadeOut(tween(260)),
        modifier = modifier
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxHeight()
                .width(108.dp),
            contentAlignment = Alignment.TopEnd
        ) {
            val density = LocalDensity.current
            val thumbHeightDp = 44.dp
            val thumbHeightPx = with(density) { thumbHeightDp.toPx() }
            val trackHeightPx = (constraints.maxHeight.toFloat() - thumbHeightPx).coerceAtLeast(1f)

            val latestOnScrub by rememberUpdatedState(onScrubFraction)
            val latestOnDragState by rememberUpdatedState(onDragStateChanged)
            var dragFraction by remember { mutableFloatStateOf(0f) }

            LaunchedEffect(isDragging) {
                if (isDragging) {
                    snapshotFlow { dragFraction }.collectLatest { frac ->
                        latestOnScrub(frac)
                    }
                }
            }

            fun computeLiveScrollFraction(): Float {
                if (pageCount <= 1) return 0f
                val info = listState.layoutInfo
                val firstItem = info.visibleItemsInfo.firstOrNull()
                    ?: return (currentPage.toFloat() / (pageCount - 1).toFloat()).coerceIn(0f, 1f)
                val itemStep = (firstItem.size + info.mainAxisItemSpacing).coerceAtLeast(1).toFloat()
                val rawScroll = (-firstItem.offset).coerceAtLeast(0).toFloat()
                val exactIdx = firstItem.index.toFloat() + (rawScroll / itemStep).coerceIn(0f, 1f)
                return (exactIdx / (pageCount - 1).toFloat()).coerceIn(0f, 1f)
            }

            // ZERO recomposition on page boundary crossing: translationY runs strictly on GPU layer!
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.graphicsLayer {
                    val frac = if (isDragging) dragFraction else computeLiveScrollFraction()
                    translationY = frac * trackHeightPx
                }
            ) {
                ScrubberPagePill(
                    listState = listState,
                    isDragging = isDragging,
                    dragFractionProvider = { dragFraction },
                    pageCount = pageCount
                )

                val thumbShape = RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp)
                Surface(
                    shape = thumbShape,
                    color = Color(0xF522252E),
                    contentColor = Color(0xFFF3F4F6),
                    modifier = Modifier
                        .width(28.dp)
                        .height(thumbHeightDp)
                        .shadow(5.dp, thumbShape)
                        .border(0.8.dp, Color(0x38FFFFFF), thumbShape)
                        .pointerInput(pageCount, trackHeightPx) {
                            detectVerticalDragGestures(
                                onDragStart = {
                                    dragFraction = computeLiveScrollFraction()
                                    latestOnDragState(true)
                                },
                                onDragEnd = { latestOnDragState(false) },
                                onDragCancel = { latestOnDragState(false) },
                                onVerticalDrag = { change, dragAmount ->
                                    change.consume()
                                    dragFraction = (dragFraction + (dragAmount / trackHeightPx)).coerceIn(0f, 1f)
                                }
                            )
                        }
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.KeyboardArrowUp,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp)
                        )
                        Icon(
                            imageVector = Icons.Outlined.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Coordinated single-state-machine PDF page renderer:
 * NotLoaded -> PreviewReady -> SharpReady -> HighZoomTileReady
 * Strict monotonic resolution guard ensures a slower low-res pass can NEVER replace a sharper bitmap.
 */
@Composable
private fun SmoothPdfPageItem(
    pageIndex: Int,
    fastWidthPx: Int,
    crispWidthPx: Int,
    currentZoomScale: Float,
    isActivelyMoving: Boolean,
    canvasTheme: ReadingCanvasTheme,
    highlightBoxes: List<PdfSearchBox>,
    detectedSigWidgets: List<DetectedSignatureWidget> = emptyList(),
    verifiedWidgets: List<VerifiedSignatureWidgetPlacement> = emptyList(),
    onSignatureWidgetTapped: (DetectedSignatureWidget) -> Unit = {},
    linksProvider: suspend () -> List<PdfPageLink> = { emptyList() },
    onLinkTapped: (PdfPageLink) -> Unit = {},
    draftRenderVersion: Int = 0,
    isEditMode: Boolean = false,
    pageAnnotations: List<PdfEditAnnotation> = emptyList(),
    imageBitmaps: Map<String, Bitmap> = emptyMap(),
    selectedAnnotationId: String? = null,
    inlineEditingTextId: String? = null,
    existingTextBlocks: List<ExistingPdfTextBlock> = emptyList(),
    existingImageBlocks: List<ExistingPdfImageBlock> = emptyList(),
    scannedTextBlocks: List<ScannedEditableTextBlock> = emptyList(),
    activeEditTool: PdfAnnotationTool = PdfAnnotationTool.PAN,
    activeEditColorArgb: Int = android.graphics.Color.YELLOW,
    activeEditStrokePt: Float = 2.6f,
    onEditTap: (PdfNormPoint) -> Unit = {},
    onSelectLayer: (String?) -> Unit = {},
    onDoubleTapTextLayer: (String) -> Unit = {},
    onInlineTextChange: (String, String) -> Unit = { _, _ -> },
    onFinishInlineText: () -> Unit = {},
    onBeginLayerDrag: () -> Unit = {},
    onMoveLayer: (Float, Float) -> Unit = { _, _ -> },
    onResizeLayer: (Float, Float) -> Unit = { _, _ -> },
    onTapExistingTextBlock: (ExistingPdfTextBlock) -> Unit = {},
    onTapExistingImageBlock: (ExistingPdfImageBlock) -> Unit = {},
    onTapScannedTextBlock: (ScannedEditableTextBlock) -> Unit = {},
    resolveTypeface: (String, Boolean, Boolean) -> android.graphics.Typeface = { _, b, i ->
        android.graphics.Typeface.create(
            android.graphics.Typeface.SANS_SERIF,
            when {
                b && i -> android.graphics.Typeface.BOLD_ITALIC
                b -> android.graphics.Typeface.BOLD
                i -> android.graphics.Typeface.ITALIC
                else -> android.graphics.Typeface.NORMAL
            }
        )
    },
    onEditMarkupDrag: (PdfNormPoint, PdfNormPoint) -> Unit = { _, _ -> },
    onEditShapeDrag: (PdfNormPoint, PdfNormPoint) -> Unit = { _, _ -> },
    onEditInkStroke: (List<PdfNormPoint>) -> Unit = {},
    initialAspectRatio: Float = 0.707f,
    aspectRatioProvider: suspend () -> Float,
    renderProvider: suspend (Int) -> Bitmap?,
    tileProvider: suspend (Float, Float, Float, Float, Int) -> Bitmap?
) {
    var aspectRatio by remember(pageIndex, initialAspectRatio) { mutableFloatStateOf(initialAspectRatio) }
    var bitmap by remember(pageIndex, canvasTheme) { mutableStateOf<Bitmap?>(null) }
    var loadedWidthPx by remember(pageIndex, canvasTheme, draftRenderVersion) { mutableStateOf(0) }
    var zoomedTile by remember(pageIndex, canvasTheme, draftRenderVersion) { mutableStateOf<Bitmap?>(null) }
    var liveDragStart by remember { mutableStateOf<PdfNormPoint?>(null) }
    var liveDragEnd by remember { mutableStateOf<PdfNormPoint?>(null) }
    var liveInkPoints by remember { mutableStateOf<List<PdfNormPoint>>(emptyList()) }

    LaunchedEffect(pageIndex, draftRenderVersion) {
        aspectRatio = aspectRatioProvider()
    }

    // Single coordinated render state machine (zero concurrent race conditions)
    LaunchedEffect(pageIndex, canvasTheme, draftRenderVersion, isActivelyMoving, currentZoomScale) {
        if (loadedWidthPx < fastWidthPx) {
            val preview = renderProvider(fastWidthPx)
            if (preview != null && fastWidthPx > loadedWidthPx) {
                bitmap = preview
                loadedWidthPx = fastWidthPx
            }
        }
        if (!isActivelyMoving && loadedWidthPx < crispWidthPx) {
            val crisp = renderProvider(crispWidthPx)
            if (crisp != null && crispWidthPx > loadedWidthPx) {
                bitmap = crisp
                loadedWidthPx = crispWidthPx
            }
        }
        // High-zoom crisp upgrade when user zooms past 2.2x (up to 7x) and pauses
        if (!isActivelyMoving && currentZoomScale >= 2.2f) {
            delay(180)
            val targetZoomedFullW = (crispWidthPx * currentZoomScale.coerceAtMost(4.5f)).toInt().coerceAtMost(6400)
            val tile = tileProvider(0f, 0f, 1f, 1f, targetZoomedFullW)
            if (tile != null) {
                zoomedTile = tile
            }
        } else if (currentZoomScale < 1.8f) {
            zoomedTile = null
        }
    }

    val displayBmp = zoomedTile ?: bitmap
    val effectiveAspectRatio = if (displayBmp != null && !displayBmp.isRecycled && displayBmp.height > 0) {
        (displayBmp.width.toFloat() / displayBmp.height.toFloat()).coerceIn(0.05f, 20f)
    } else {
        aspectRatio.coerceIn(0.05f, 20f)
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(effectiveAspectRatio)
            .background(if (canvasTheme == ReadingCanvasTheme.NIGHT_INVERTED) Color(0xFF14161A) else Color.White)
    ) {
        val pageWidthDp = maxWidth
        val pageHeightDp = maxHeight
        if (displayBmp != null && !displayBmp.isRecycled) {
            val imageBmp = remember(displayBmp) { displayBmp.asImageBitmap() }
            Image(
                bitmap = imageBmp,
                contentDescription = "Page ${pageIndex + 1}",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
            if (highlightBoxes.isNotEmpty() || detectedSigWidgets.isNotEmpty() || verifiedWidgets.isNotEmpty() || pageAnnotations.isNotEmpty() || liveDragStart != null || liveInkPoints.isNotEmpty()) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    highlightBoxes.forEach { box ->
                        val left = box.leftNorm * size.width
                        val top = box.topNorm * size.height
                        val width = ((box.rightNorm - box.leftNorm) * size.width).coerceAtLeast(6f)
                        val height = ((box.bottomNorm - box.topNorm) * size.height).coerceAtLeast(6f)
                        drawRect(
                            color = Color(0x66FFCA28),
                            topLeft = Offset(left, top),
                            size = Size(width, height)
                        )
                    }
                    // Foxit-style dotted boxes around detected signature widgets
                    detectedSigWidgets.forEach { dw ->
                        val wl = dw.leftNorm * size.width
                        val wt = dw.topNorm * size.height
                        val ww = max(20f, (dw.rightNorm - dw.leftNorm) * size.width)
                        val wh = max(14f, (dw.bottomNorm - dw.topNorm) * size.height)
                        drawRect(
                            color = Color(0xFF64748B),
                            topLeft = Offset(wl, wt),
                            size = Size(ww, wh),
                            style = Stroke(
                                width = 2.2f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 7f), 0f)
                            )
                        )
                    }
                    // Official Adobe/Foxit Green ✓ ("Signature valid") or Red ✕ ("Signature invalid") overlays
                    verifiedWidgets.forEach { w ->
                        val wl = w.leftNorm * size.width
                        val wt = w.topNorm * size.height
                        val ww = max(20f, (w.rightNorm - w.leftNorm) * size.width)
                        val wh = max(14f, (w.bottomNorm - w.topNorm) * size.height)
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
                    // Render all in-place editor annotations directly on this continuous-scroll page
                    if (pageAnnotations.isNotEmpty()) {
                        drawPageAnnotationsOverlay(pageAnnotations, imageBitmaps, selectedAnnotationId, inlineEditingTextId, skipFreeText = (isEditMode && activeEditTool == PdfAnnotationTool.PAN), resolveTypeface = resolveTypeface)
                    }
                    // Live preview while drawing/marking on this page
                    val ds = liveDragStart
                    val de = liveDragEnd
                    if (ds != null && de != null) {
                        val l = kotlin.math.min(ds.x, de.x) * size.width
                        val t = kotlin.math.min(ds.y, de.y) * size.height
                        val w = max(4f, kotlin.math.abs(de.x - ds.x) * size.width)
                        val h = max(4f, kotlin.math.abs(de.y - ds.y) * size.height)
                        drawRect(Color(activeEditColorArgb).copy(alpha = 0.35f), Offset(l, t), Size(w, h))
                    }
                    if (liveInkPoints.size >= 2) {
                        val p = Path().apply {
                            moveTo(liveInkPoints.first().x * size.width, liveInkPoints.first().y * size.height)
                            for (i in 1 until liveInkPoints.size) lineTo(liveInkPoints[i].x * size.width, liveInkPoints[i].y * size.height)
                        }
                        drawPath(p, Color(activeEditColorArgb), style = Stroke(activeEditStrokePt.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
            }
            // Active Edit Tool Gesture Layer (ONLY active when user selects a tool != PAN; PAN keeps native Reader scroll/zoom!)
            if (activeEditTool != PdfAnnotationTool.PAN) {
                val latestTool by rememberUpdatedState(activeEditTool)
                val isTapTool = latestTool in setOf(
                    PdfAnnotationTool.TEXT, PdfAnnotationTool.FILL_TEXT, PdfAnnotationTool.NOTE,
                    PdfAnnotationTool.SIGNATURE, PdfAnnotationTool.CHECKMARK, PdfAnnotationTool.CROSS, PdfAnnotationTool.ERASER
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(pageIndex, latestTool) {
                            if (isTapTool) {
                                detectTapGestures { offset ->
                                    val pt = PdfNormPoint(
                                        (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                                        (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    )
                                    onEditTap(pt)
                                }
                            } else {
                                detectDragGestures(
                                    onDragStart = { offset ->
                                        val pt = PdfNormPoint(
                                            (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                                            (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        )
                                        if (latestTool == PdfAnnotationTool.PEN) {
                                            liveInkPoints = listOf(pt)
                                        } else {
                                            liveDragStart = pt
                                            liveDragEnd = pt
                                        }
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val pt = PdfNormPoint(
                                            (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                                            (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        )
                                        if (latestTool == PdfAnnotationTool.PEN) {
                                            liveInkPoints = liveInkPoints + pt
                                        } else {
                                            liveDragEnd = pt
                                        }
                                    },
                                    onDragEnd = {
                                        if (latestTool == PdfAnnotationTool.PEN) {
                                            if (liveInkPoints.size >= 2) onEditInkStroke(liveInkPoints)
                                            liveInkPoints = emptyList()
                                        } else {
                                            val s = liveDragStart; val e = liveDragEnd
                                            if (s != null && e != null) {
                                                if (latestTool in setOf(PdfAnnotationTool.HIGHLIGHT, PdfAnnotationTool.UNDERLINE, PdfAnnotationTool.STRIKETHROUGH)) {
                                                    onEditMarkupDrag(s, e)
                                                } else {
                                                    onEditShapeDrag(s, e)
                                                }
                                            }
                                            liveDragStart = null; liveDragEnd = null
                                        }
                                    },
                                    onDragCancel = {
                                        liveDragStart = null; liveDragEnd = null; liveInkPoints = emptyList()
                                    }
                                )
                            }
                        }
                )
            }
            // Embedded Native PDF Image / Shape Boxes (rendered BELOW native text so text on cards/banners is always tappable first!)
            if (isEditMode && activeEditTool == PdfAnnotationTool.PAN && existingImageBlocks.isNotEmpty() && scannedTextBlocks.isEmpty()) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    existingImageBlocks.forEach { blk ->
                        val l = blk.leftNorm * size.width
                        val t = blk.topNorm * size.height
                        val w = max(16f, (blk.rightNorm - blk.leftNorm) * size.width)
                        val h = max(16f, (blk.bottomNorm - blk.topNorm) * size.height)
                        drawRect(
                            color = Color(0x14F59E0B),
                            topLeft = Offset(l, t),
                            size = Size(w, h)
                        )
                        drawRect(
                            color = Color(0xFFF59E0B),
                            topLeft = Offset(l, t),
                            size = Size(w, h),
                            style = Stroke(
                                width = 2.0f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 6f), 0f)
                            )
                        )
                    }
                }
                existingImageBlocks.forEach { blk ->
                    Box(
                        modifier = Modifier
                            .offset(x = pageWidthDp * blk.leftNorm, y = pageHeightDp * blk.topNorm)
                            .width(pageWidthDp * (blk.rightNorm - blk.leftNorm).coerceAtLeast(0.04f))
                            .height(pageHeightDp * (blk.bottomNorm - blk.topNorm).coerceAtLeast(0.03f))
                            .clickable { onTapExistingImageBlock(blk) }
                    )
                }
            }

            // Adobe/Foxit-style editable PDF text boxes (ABOVE image/shape boxes, shown ONLY when activeEditTool == PAN)
            if (isEditMode && activeEditTool == PdfAnnotationTool.PAN && existingTextBlocks.isNotEmpty()) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    existingTextBlocks.forEach { blk ->
                        val l = blk.leftNorm * size.width
                        val t = blk.topNorm * size.height
                        val w = max(12f, (blk.rightNorm - blk.leftNorm) * size.width)
                        val h = max(10f, (blk.bottomNorm - blk.topNorm) * size.height)
                        drawRect(
                            color = Color(0x1838BDF8),
                            topLeft = Offset(l, t),
                            size = Size(w, h)
                        )
                        drawRect(
                            color = Color(0xFF38BDF8),
                            topLeft = Offset(l, t),
                            size = Size(w, h),
                            style = Stroke(
                                width = 1.6f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 5f), 0f)
                            )
                        )
                    }
                }
                existingTextBlocks.forEach { blk ->
                    Box(
                        modifier = Modifier
                            .offset(x = pageWidthDp * blk.leftNorm, y = pageHeightDp * blk.topNorm)
                            .width(pageWidthDp * (blk.rightNorm - blk.leftNorm).coerceAtLeast(0.03f))
                            .height(pageHeightDp * (blk.bottomNorm - blk.topNorm).coerceAtLeast(0.018f))
                            .clickable { onTapExistingTextBlock(blk) }
                    )
                }
            }




            // Scanned-Page OCR Editable Text Boxes (rendered BELOW active edited layers so edited layers stay draggable!)
            if (isEditMode && activeEditTool == PdfAnnotationTool.PAN && scannedTextBlocks.isNotEmpty()) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    scannedTextBlocks.forEach { blk ->
                        val l = blk.leftNorm * size.width
                        val t = blk.topNorm * size.height
                        val w = max(14f, (blk.rightNorm - blk.leftNorm) * size.width)
                        val h = max(10f, (blk.bottomNorm - blk.topNorm) * size.height)
                        drawRect(
                            color = Color(0x1C10B981),
                            topLeft = Offset(l, t),
                            size = Size(w, h)
                        )
                        drawRect(
                            color = Color(0xFF10B981),
                            topLeft = Offset(l, t),
                            size = Size(w, h),
                            style = Stroke(
                                width = 1.8f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 5f), 0f)
                            )
                        )
                    }
                }
                scannedTextBlocks.forEach { blk ->
                    Box(
                        modifier = Modifier
                            .offset(x = pageWidthDp * blk.leftNorm, y = pageHeightDp * blk.topNorm)
                            .width(pageWidthDp * (blk.rightNorm - blk.leftNorm).coerceAtLeast(0.03f))
                            .height(pageHeightDp * (blk.bottomNorm - blk.topNorm).coerceAtLeast(0.018f))
                            .clickable { onTapScannedTextBlock(blk) }
                    )
                }
            }

            // Interactive Movable, Resizable & Double-Tap-Editable Layers (FreeText & ImageStamp) in Edit Mode
            if (isEditMode && activeEditTool == PdfAnnotationTool.PAN) {
                val density = LocalDensity.current
                val focusManager = LocalFocusManager.current
                val keyboardController = LocalSoftwareKeyboardController.current
                val pageWpx = with(density) { pageWidthDp.toPx().coerceAtLeast(1f) }
                val pageHpx = with(density) { pageHeightDp.toPx().coerceAtLeast(1f) }

                // Tap anywhere outside the active box on empty page space -> auto-finish typing & deselect box!
                if (selectedAnnotationId != null || inlineEditingTextId != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(selectedAnnotationId, inlineEditingTextId) {
                                detectTapGestures {
                                    if (inlineEditingTextId != null) {
                                        onFinishInlineText()
                                    }
                                    onSelectLayer(null)
                                    focusManager.clearFocus(force = true)
                                    keyboardController?.hide()
                                }
                            }
                    )
                }

                pageAnnotations.forEach { annot ->
                    when (annot) {
                        is PdfEditAnnotation.FreeText -> {
                            val isSelected = annot.id == selectedAnnotationId
                            val isInlineEditing = annot.id == inlineEditingTextId
                            val scaledTextPx = (annot.fontSizePt * (pageWpx / 595f)).coerceIn(8f, 64f)
                            val scaledFontSp = with(density) { scaledTextPx.toSp() }
                            val boxLeftDp = (pageWidthDp * annot.xNorm.coerceIn(0f, 0.94f)).coerceAtLeast(0.dp)
                            val boxTopDp = (pageHeightDp * annot.yNorm.coerceIn(0f, 0.96f)).coerceAtLeast(0.dp)
                            val boxWidthDp = (pageWidthDp * annot.widthNorm.coerceIn(0.08f, 0.96f)).coerceAtLeast(44.dp)
                            val resolvedFontFamily = remember(annot.fontFamily, annot.isBold, annot.isItalic) {
                                FontFamily(resolveTypeface(annot.fontFamily, annot.isBold, annot.isItalic))
                            }
                            val unifiedStyle = TextStyle(
                                color = Color(annot.colorArgb),
                                fontSize = scaledFontSp,
                                lineHeight = scaledFontSp * 1.2f,
                                fontFamily = resolvedFontFamily,
                                fontWeight = if (annot.isBold) FontWeight.Bold else FontWeight.Normal,
                                fontStyle = if (annot.isItalic) FontStyle.Italic else FontStyle.Normal,
                                textDecoration = if (annot.isUnderline) TextDecoration.Underline else TextDecoration.None,
                                textAlign = when (annot.alignment) {
                                    1 -> TextAlign.Center
                                    2 -> TextAlign.End
                                    else -> TextAlign.Start
                                }
                            )
                            val boxBgColor = when {
                                annot.bgColorArgb != 0 -> Color(annot.bgColorArgb)
                                isInlineEditing -> Color(0x102B84F6)
                                else -> Color.Transparent
                            }

                            var dragDeltaPx by remember(annot.id) { mutableStateOf(Offset.Zero) }
                            Box(
                                modifier = Modifier
                                    .offset(x = boxLeftDp, y = boxTopDp)
                                    .graphicsLayer {
                                        translationX = dragDeltaPx.x
                                        translationY = dragDeltaPx.y
                                        rotationZ = annot.rotationDeg
                                    }
                                    .width(boxWidthDp)
                                    .wrapContentHeight()
                                    .background(boxBgColor, RoundedCornerShape(2.dp))
                                    .then(
                                        if (isSelected || isInlineEditing) {
                                            Modifier.border(
                                                width = 0.85.dp,
                                                color = Color(0x992B84F6),
                                                shape = RoundedCornerShape(2.dp)
                                            )
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .pointerInput(annot.id, isInlineEditing) {
                                        if (!isInlineEditing) {
                                            detectTapGestures(
                                                onTap = { onSelectLayer(annot.id) },
                                                onDoubleTap = { onDoubleTapTextLayer(annot.id) }
                                            )
                                        }
                                    }
                                    .pointerInput(annot.id, isInlineEditing, pageWpx, pageHpx) {
                                        if (!isInlineEditing) {
                                            detectDragGestures(
                                                onDragStart = {
                                                    dragDeltaPx = Offset.Zero
                                                    onSelectLayer(annot.id)
                                                    onBeginLayerDrag()
                                                },
                                                onDrag = { change, dragAmount ->
                                                    change.consume()
                                                    val rad = Math.toRadians(annot.rotationDeg.toDouble())
                                                    val cosA = kotlin.math.cos(rad).toFloat()
                                                    val sinA = kotlin.math.sin(rad).toFloat()
                                                    dragDeltaPx += Offset(
                                                        dragAmount.x * cosA - dragAmount.y * sinA,
                                                        dragAmount.x * sinA + dragAmount.y * cosA
                                                    )
                                                },
                                                onDragEnd = {
                                                    if (dragDeltaPx != Offset.Zero) {
                                                        onMoveLayer(dragDeltaPx.x / pageWpx, dragDeltaPx.y / pageHpx)
                                                        dragDeltaPx = Offset.Zero
                                                    }
                                                },
                                                onDragCancel = { dragDeltaPx = Offset.Zero }
                                            )
                                        }
                                    }
                            ) {
                                if (isInlineEditing) {
                                    val focusRequester = remember(annot.id) { FocusRequester() }
                                    LaunchedEffect(annot.id) {
                                        runCatching { focusRequester.requestFocus() }
                                    }
                                    BasicTextField(
                                        value = annot.text,
                                        onValueChange = { onInlineTextChange(annot.id, it) },
                                        textStyle = unifiedStyle,
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 2.dp, vertical = 1.dp)
                                            .focusRequester(focusRequester)
                                    )
                                } else {
                                    Text(
                                        text = annot.text,
                                        style = unifiedStyle,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 2.dp, vertical = 1.dp)
                                    )
                                    if (isSelected) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .size(11.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xCC2B84F6))
                                                .border(1.dp, Color.White, CircleShape)
                                                .pointerInput(annot.id, pageWpx, pageHpx) {
                                                    detectDragGestures(
                                                        onDragStart = { onBeginLayerDrag() },
                                                        onDrag = { change, dragAmount ->
                                                            change.consume()
                                                            onResizeLayer(dragAmount.x / pageWpx, dragAmount.y / pageHpx)
                                                        }
                                                    )
                                                }
                                        )
                                    }
                                }
                            }
                        }
                        is PdfEditAnnotation.ImageStamp -> {
                            val isSelected = annot.id == selectedAnnotationId
                            val boxLeftDp = pageWidthDp * annot.leftNorm.coerceIn(0f, 0.95f)
                            val boxTopDp = pageHeightDp * annot.topNorm.coerceIn(0f, 0.95f)
                            val boxWidthDp = (pageWidthDp * (annot.rightNorm - annot.leftNorm).coerceAtLeast(0.08f)).coerceAtLeast(44.dp)
                            val boxHeightDp = (pageHeightDp * (annot.bottomNorm - annot.topNorm).coerceAtLeast(0.06f)).coerceAtLeast(44.dp)

                            var imgDragDeltaPx by remember(annot.id) { mutableStateOf(Offset.Zero) }
                            Box(
                                modifier = Modifier
                                    .offset(x = boxLeftDp, y = boxTopDp)
                                    .graphicsLayer {
                                        translationX = imgDragDeltaPx.x
                                        translationY = imgDragDeltaPx.y
                                        rotationZ = annot.rotationDeg
                                    }
                                    .width(boxWidthDp)
                                    .height(boxHeightDp)
                                    .then(
                                        if (isSelected) {
                                            Modifier.border(
                                                width = 1.25.dp,
                                                color = MaterialTheme.colorScheme.primary,
                                                shape = RoundedCornerShape(4.dp)
                                            )
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .pointerInput(annot.id) {
                                        detectTapGestures(onTap = { onSelectLayer(annot.id) })
                                    }
                                    .pointerInput(annot.id, pageWpx, pageHpx) {
                                        detectDragGestures(
                                            onDragStart = {
                                                imgDragDeltaPx = Offset.Zero
                                                onSelectLayer(annot.id)
                                                onBeginLayerDrag()
                                            },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                val rad = Math.toRadians(annot.rotationDeg.toDouble())
                                                val cosA = kotlin.math.cos(rad).toFloat()
                                                val sinA = kotlin.math.sin(rad).toFloat()
                                                imgDragDeltaPx += Offset(
                                                    dragAmount.x * cosA - dragAmount.y * sinA,
                                                    dragAmount.x * sinA + dragAmount.y * cosA
                                                )
                                            },
                                            onDragEnd = {
                                                if (imgDragDeltaPx != Offset.Zero) {
                                                    onMoveLayer(imgDragDeltaPx.x / pageWpx, imgDragDeltaPx.y / pageHpx)
                                                    imgDragDeltaPx = Offset.Zero
                                                }
                                            },
                                            onDragCancel = { imgDragDeltaPx = Offset.Zero }
                                        )
                                    }
                            ) {
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                            .border(2.dp, Color.White, CircleShape)
                                            .pointerInput(annot.id, pageWpx, pageHpx) {
                                                detectDragGestures(
                                                    onDragStart = { onBeginLayerDrag() },
                                                    onDrag = { change, dragAmount ->
                                                        change.consume()
                                                        onResizeLayer(dragAmount.x / pageWpx, dragAmount.y / pageHpx)
                                                    }
                                                )
                                            }
                                    )
                                }
                            }
                        }
                        else -> Unit
                    }
                }
            }

            // Load & render clickable PDF hyperlink hotspots in Reader mode
            val pageLinks by produceState<List<PdfPageLink>>(emptyList(), pageIndex, draftRenderVersion, isEditMode) {
                value = if (!isEditMode) runCatching { linksProvider() }.getOrDefault(emptyList()) else emptyList()
            }
            if (!isEditMode) pageLinks.forEach { link ->
                Box(
                    modifier = Modifier
                        .offset(x = pageWidthDp * link.leftNorm, y = pageHeightDp * link.topNorm)
                        .width(pageWidthDp * (link.rightNorm - link.leftNorm).coerceAtLeast(0.04f))
                        .height(pageHeightDp * (link.bottomNorm - link.topNorm).coerceAtLeast(0.03f))
                        .clickable { onLinkTapped(link) }
                )
            }

            // Transparent tap targets directly over each detected signature widget (Reader mode only)
            if (!isEditMode) detectedSigWidgets.forEach { dw ->
                Box(
                    modifier = Modifier
                        .offset(x = pageWidthDp * dw.leftNorm, y = pageHeightDp * dw.topNorm)
                        .width(pageWidthDp * (dw.rightNorm - dw.leftNorm).coerceAtLeast(0.06f))
                        .height(pageHeightDp * (dw.bottomNorm - dw.topNorm).coerceAtLeast(0.04f))
                        .clickable { onSignatureWidgetTapped(dw) }
                )
            }
        }
    }
}

@Composable
private fun ThumbnailGridItem(
    pageIndex: Int,
    isSelected: Boolean,
    renderThumbnail: suspend () -> Bitmap?,
    onClick: () -> Unit
) {
    var thumb by remember(pageIndex) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(pageIndex) { thumb = renderThumbnail() }

    Column(
        modifier = Modifier
            .clickable(onClick = onClick)
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = MaterialTheme.shapes.small
            )
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val bmp = thumb
        if (bmp != null && !bmp.isRecycled) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Thumbnail page ${pageIndex + 1}",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.height(4.dp))
        Text("Page ${pageIndex + 1}", style = MaterialTheme.typography.labelSmall)
    }
}

private suspend fun sharePdfUri(context: android.content.Context, uriString: String, title: String = "Document.pdf") {
    runCatching {
        val parsed = Uri.parse(uriString)
        val shareUri: Uri = if (parsed.scheme.equals("file", ignoreCase = true) || parsed.scheme.isNullOrBlank()) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val rawFile = File(parsed.path ?: uriString)
                val shareDir = File(context.cacheDir, "shared_pdfs").apply { mkdirs() }
                val safeName = title.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "Document.pdf" }
                val finalName = if (safeName.endsWith(".pdf", ignoreCase = true)) safeName else "$safeName.pdf"
                val cachedCopy = File(shareDir, finalName)
                if (rawFile.exists()) {
                    rawFile.copyTo(cachedCopy, overwrite = true)
                }
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cachedCopy)
            }
        } else {
            parsed
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, shareUri)
            clipData = ClipData.newRawUri("PDF", shareUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share PDF"))
    }
}
