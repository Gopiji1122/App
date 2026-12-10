package com.offlinepdf.studio.feature.scanner

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.util.Size as AndroidSize
import android.view.OrientationEventListener
import android.view.Surface as AndroidSurface
import androidx.camera.core.TorchState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Observer
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.ScreenRotation
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Colorize
import androidx.compose.material.icons.outlined.Compare
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Filter
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.LibraryAdd
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Reorder
import androidx.compose.material.icons.outlined.RotateLeft
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.offlinepdf.studio.core.imageprocessing.CleanupBrushMode
import com.offlinepdf.studio.core.imageprocessing.CustomAdjustments
import com.offlinepdf.studio.core.imageprocessing.DocumentQuad
import com.offlinepdf.studio.core.imageprocessing.ExportFormat
import com.offlinepdf.studio.core.imageprocessing.ExportOrientation
import com.offlinepdf.studio.core.imageprocessing.ExportPageSize
import com.offlinepdf.studio.core.imageprocessing.NormalizedPoint
import com.offlinepdf.studio.core.imageprocessing.ScanFilterMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

private val AccentBlue: Color
    @Composable get() = MaterialTheme.colorScheme.primary
private val StageCharcoal: Color
    @Composable get() = MaterialTheme.colorScheme.surfaceVariant
private val SurfaceDark: Color
    @Composable get() = MaterialTheme.colorScheme.surface
private val ScannerBg: Color
    @Composable get() = MaterialTheme.colorScheme.background
private val ScannerFg: Color
    @Composable get() = MaterialTheme.colorScheme.onSurface
private val ScannerMuted: Color
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScannerScreen(
    onOpenExportedPdf: (String) -> Unit,
    onNavigateHome: () -> Unit = {},
    viewModel: ScannerViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var toastMessage by remember { mutableStateOf<String?>(null) }
    var toastIsError by remember { mutableStateOf(false) }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasCameraPermission = granted }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(25)
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.importImagesFromGallery(uris)
    }

    var pendingExportFormat by remember { mutableStateOf(ExportFormat.PDF) }
    val exportPdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri -> if (uri != null) viewModel.exportToUri(uri, ExportFormat.PDF) }

    val exportZipLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> if (uri != null) viewModel.exportToUri(uri, pendingExportFormat) }

    val exportJpgLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("image/jpeg")
    ) { uri -> if (uri != null) viewModel.exportToUri(uri, ExportFormat.JPEG) }

    val exportPngLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("image/png")
    ) { uri -> if (uri != null) viewModel.exportToUri(uri, ExportFormat.PNG) }

    val rootLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(rootLifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasCameraPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
            }
        }
        rootLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { rootLifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun launchExport(format: ExportFormat) {
        if (state.isProcessing) return
        pendingExportFormat = format
        val name = viewModel.suggestedExportFileName(format)
        val mime = viewModel.suggestedExportMimeType(format)
        when (mime) {
            "application/pdf" -> exportPdfLauncher.launch(name)
            "application/zip" -> exportZipLauncher.launch(name)
            "image/jpeg" -> exportJpgLauncher.launch(name)
            else -> exportPngLauncher.launch(name)
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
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
        if (state.isProcessing || state.isCapturing) return@BackHandler
        when {
            state.stage == ScannerStage.REVIEW && state.activeTool != ReviewTool.NONE -> {
                viewModel.cancelActiveTool()
            }
            state.stage == ScannerStage.REVIEW -> {
                viewModel.requestExitScanner(onNavigateHome)
            }
            else -> viewModel.requestExitScanner(onNavigateHome)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        when (state.stage) {
            ScannerStage.CAMERA -> {
                if (hasCameraPermission) {
                    LiveCameraScannerView(
                        state = state,
                        viewModel = viewModel,
                        onRequestExit = { viewModel.requestExitScanner(onNavigateHome) },
                        onOpenGallery = {
                            galleryLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    )
                } else {
                    CameraPermissionPrompt(
                        onGrant = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        onHome = onNavigateHome
                    )
                }
            }

            ScannerStage.REVIEW -> {
                ReviewAndEditScreen(
                    state = state,
                    viewModel = viewModel,
                    onRequestExit = { viewModel.requestExitScanner(onNavigateHome) },
                    onImportGallery = {
                        galleryLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onQuickSavePdf = { launchExport(ExportFormat.PDF) },
                    onSharePdf = {
                        viewModel.buildSharePdfIntent { intent ->
                            if (intent != null) {
                                context.startActivity(android.content.Intent.createChooser(intent, "Share PDF"))
                            }
                        }
                    }
                )
            }
        }

        if (state.isProcessing) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent().changes.forEach { it.consume() }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Surface(shape = RoundedCornerShape(16.dp), color = SurfaceDark) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp, color = AccentBlue)
                        Text(state.processingMessage ?: "Processing...", color = ScannerFg, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        if (state.lastExportedPdfUri != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 56.dp, start = 16.dp, end = 16.dp),
                shape = RoundedCornerShape(24.dp),
                color = AccentBlue
            ) {
                Row(
                    modifier = Modifier
                        .clickable {
                            val uri = state.lastExportedPdfUri ?: return@clickable
                            onOpenExportedPdf(uri)
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Text("PDF Saved — Tap to Open in Reader", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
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
                .padding(top = if (state.lastExportedPdfUri != null) 104.dp else 56.dp, start = 20.dp, end = 20.dp)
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

    // Unsaved Scan Discard Warning Dialog
    if (state.showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissDiscardDialog() },
            title = { Text("Discard unsaved scan?") },
            text = {
                Text("You have ${state.pages.size} unsaved page(s). Leaving now will clear all scanned pages.")
            },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmDiscardAndExit(onNavigateHome) }) {
                    Text("Discard & Clear", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissDiscardDialog() }) {
                    Text("Keep Editing")
                }
            }
        )
    }

    if (state.showRenameDialog) {
        var draft by remember(state.documentTitle) { mutableStateOf(state.documentTitle) }
        AlertDialog(
            onDismissRequest = { viewModel.openRenameDialog(false) },
            title = { Text("Rename Scan") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    label = { Text("Document name") }
                )
            },
            confirmButton = { TextButton(onClick = { viewModel.updateDocumentTitle(draft) }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { viewModel.openRenameDialog(false) }) { Text("Cancel") } }
        )
    }

    if (state.showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { viewModel.confirmDeleteActivePage(false) },
            title = { Text("Delete Page ${state.activePageIndex + 1}?") },
            text = { Text("This removes the page from your current scan session.") },
            confirmButton = {
                TextButton(onClick = { viewModel.deleteActivePage() }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { viewModel.confirmDeleteActivePage(false) }) { Text("Cancel") } }
        )
    }

    if (state.showIdCardLayoutDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissIdCardLayoutDialog() },
            containerColor = SurfaceDark,
            titleContentColor = ScannerFg,
            textContentColor = ScannerFg,
            icon = {
                Icon(
                    imageVector = Icons.Outlined.Badge,
                    contentDescription = null,
                    tint = AccentBlue,
                    modifier = Modifier.size(28.dp)
                )
            },
            title = {
                Text("ID Card Scan Layout", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Choose how Front & Back of the ID card should be saved:",
                        color = ScannerMuted,
                        fontSize = 13.sp
                    )
                    IdCardLayoutMode.entries.forEach { layout ->
                        val selected = state.idCardLayout == layout
                        Surface(
                            onClick = { viewModel.selectIdCardLayout(layout) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) AccentBlue.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) AccentBlue else Color.White.copy(alpha = 0.12f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = { viewModel.selectIdCardLayout(layout) },
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = AccentBlue,
                                        unselectedColor = Color.Gray
                                    )
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = layout.label,
                                        color = ScannerFg,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        text = layout.subtitle,
                                        color = ScannerMuted,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.dismissIdCardLayoutDialog() }) {
                    Text("Close", color = AccentBlue)
                }
            }
        )
    }

    if (state.showExportSheet) {
        ModalBottomSheet(
            onDismissRequest = { viewModel.openExportSheet(false) },
            containerColor = SurfaceDark,
            contentColor = ScannerFg
        ) {
            val opts = state.exportOptions
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Export Document (${state.pages.size} page(s))", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = opts.format == ExportFormat.PDF,
                        onClick = { viewModel.updateExportOptions(opts.copy(format = ExportFormat.PDF)) },
                        label = { Text("PDF") }
                    )
                    FilterChip(
                        selected = opts.format == ExportFormat.JPEG,
                        onClick = { viewModel.updateExportOptions(opts.copy(format = ExportFormat.JPEG)) },
                        label = { Text(if (state.pages.size > 1) "JPEG (ZIP)" else "JPEG") }
                    )
                    FilterChip(
                        selected = opts.format == ExportFormat.PNG,
                        onClick = { viewModel.updateExportOptions(opts.copy(format = ExportFormat.PNG)) },
                        label = { Text(if (state.pages.size > 1) "PNG (ZIP)" else "PNG") }
                    )
                }
                if (opts.format != ExportFormat.PNG) {
                    val reduceFileSize = opts.jpegQuality < 100
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = "Reduce File Size",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = ScannerFg
                            )
                            Text(
                                text = if (reduceFileSize) {
                                    "Compressed (${opts.jpegQuality}%) · Lighter file"
                                } else {
                                    "Off · Best original quality (100%)"
                                },
                                fontSize = 12.sp,
                                color = ScannerMuted
                            )
                        }
                        Switch(
                            checked = reduceFileSize,
                            onCheckedChange = { enabled ->
                                viewModel.updateExportOptions(
                                    opts.copy(jpegQuality = if (enabled) 80 else 100)
                                )
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = AccentBlue
                            )
                        )
                    }
                    AnimatedVisibility(visible = reduceFileSize) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Slider(
                                value = opts.jpegQuality.coerceIn(50, 92).toFloat(),
                                onValueChange = { viewModel.updateExportOptions(opts.copy(jpegQuality = it.roundToInt())) },
                                valueRange = 50f..92f
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Smaller file (50%)", fontSize = 11.sp, color = ScannerMuted)
                                Text("Higher quality (92%)", fontSize = 11.sp, color = ScannerMuted)
                            }
                        }
                    }
                } else {
                    Text(
                        text = "Lossless PNG · Best original quality",
                        fontSize = 12.sp,
                        color = ScannerMuted
                    )
                }
                Button(
                    onClick = { launchExport(opts.format) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Text("Save ${opts.format.displayName}", fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun CameraPermissionPrompt(onGrant: () -> Unit, onHome: () -> Unit) {
    val context = LocalContext.current
    Column(
        modifier = Modifier.fillMaxSize().background(Color.Black).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Outlined.DocumentScanner, contentDescription = null, tint = AccentBlue, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(16.dp))
        Text("Camera Permission Required", color = Color.White, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onHome) { Text("Home", color = Color.White) }
            Button(onClick = onGrant, colors = ButtonDefaults.buttonColors(containerColor = AccentBlue)) { Text("Allow Camera") }
        }
        Spacer(Modifier.height(10.dp))
        TextButton(
            onClick = {
                runCatching {
                    val intent = android.content.Intent(
                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.fromParts("package", context.packageName, null)
                    )
                    context.startActivity(intent)
                }
            }
        ) {
            Text("Open App Settings", color = AccentBlue, fontSize = 13.sp)
        }
    }
}

@Composable
private fun LiveCameraScannerView(
    state: ScannerUiState,
    viewModel: ScannerViewModel,
    onRequestExit: () -> Unit,
    onOpenGallery: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }
    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var focusIndicator by remember { mutableStateOf<Offset?>(null) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    val latestCapturing by rememberUpdatedState(state.isCapturing)
    val latestProcessing by rememberUpdatedState(state.isProcessing)
    val latestPreset by rememberUpdatedState(state.capturePreset)
    val isPhotoMode = state.capturePreset == CapturePresetMode.PHOTO

    fun triggerCapture() {
        val capture = imageCaptureRef ?: return
        if (latestCapturing || latestProcessing) return
        viewModel.setCapturing(true)
        val outFile = viewModel.createCaptureOutputFile()
        val outputOptions = ImageCapture.OutputFileOptions.Builder(outFile).build()
        capture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    viewModel.onPhotoCaptured(outFile)
                }
                override fun onError(exception: ImageCaptureException) {
                    viewModel.setCapturing(false)
                }
            }
        )
    }

    var hasFlashUnit by remember { mutableStateOf(true) }

    // Sync hardware torch state back to UI (handles lock/unlock, phone calls, and hardware failures)
    DisposableEffect(cameraRef) {
        val cam = cameraRef
        if (cam != null) {
            hasFlashUnit = cam.cameraInfo.hasFlashUnit()
            val torchObserver = Observer<Int> { torchState ->
                viewModel.setFlashState(torchState == TorchState.ON)
            }
            cam.cameraInfo.torchState.observeForever(torchObserver)
            onDispose {
                cam.cameraInfo.torchState.removeObserver(torchObserver)
            }
        } else {
            onDispose {}
        }
    }

    // Dynamically update ImageCapture.targetRotation on device rotation (essential for Landscape Book mode!)
    DisposableEffect(context) {
        val orientationListener = object : OrientationEventListener(context) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == ORIENTATION_UNKNOWN) return
                val targetRot = when {
                    orientation in 45..134 -> AndroidSurface.ROTATION_270
                    orientation in 135..224 -> AndroidSurface.ROTATION_180
                    orientation in 225..314 -> AndroidSurface.ROTATION_90
                    else -> AndroidSurface.ROTATION_0
                }
                imageCaptureRef?.targetRotation = targetRot
            }
        }
        if (orientationListener.canDetectOrientation()) {
            orientationListener.enable()
        }
        onDispose {
            orientationListener.disable()
        }
    }

    LaunchedEffect(state.flashEnabled, cameraRef) {
        val cam = cameraRef ?: return@LaunchedEffect
        if (!cam.cameraInfo.hasFlashUnit()) {
            if (state.flashEnabled) viewModel.setFlashState(false)
            return@LaunchedEffect
        }
        val future = cam.cameraControl.enableTorch(state.flashEnabled)
        future.addListener({
            runCatching { future.get() }.onFailure {
                val actualOn = cam.cameraInfo.torchState.value == TorchState.ON
                viewModel.setFlashState(actualOn)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    // Rebind camera only when switching between Photo (max quality) and Document/Book/ID (fast HD)
    LaunchedEffect(previewViewRef, isPhotoMode) {
        val pv = previewViewRef ?: return@LaunchedEffect
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            val provider = runCatching { providerFuture.get() }.getOrNull() ?: return@addListener
            pv.post {
                val rotation = pv.display?.rotation ?: android.view.Surface.ROTATION_0
                val preview = Preview.Builder()
                    .setTargetRotation(rotation)
                    .build()
                    .also { it.surfaceProvider = pv.surfaceProvider }

                // Photo mode: absolute maximum quality (JPEG 100); Docs/Book/ID: crisp HD with low shutter lag
                val captureMode = if (isPhotoMode) {
                    ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
                } else {
                    ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
                }

                val capture = ImageCapture.Builder()
                    .setCaptureMode(captureMode)
                    .setJpegQuality(100)
                    .setTargetRotation(rotation)
                    .build()

                val resSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            AndroidSize(480, 640),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                        )
                    )
                    .build()

                val analyzer = ImageAnalysis.Builder()
                    .setResolutionSelector(resSelector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .build()

                var lastAnalyzedMs = 0L
                analyzer.setAnalyzer(analysisExecutor) { imageProxy ->
                    try {
                        val now = System.currentTimeMillis()
                        if (latestPreset == CapturePresetMode.PHOTO || now - lastAnalyzedMs < 130L || latestCapturing || latestProcessing) {
                            return@setAnalyzer
                        }
                        lastAnalyzedMs = now
                        val rawBmp = imageProxy.toBitmap()
                        val rotDeg = imageProxy.imageInfo.rotationDegrees
                        val uprightBmp = if (rotDeg != 0) {
                            val m = Matrix().apply { postRotate(rotDeg.toFloat()) }
                            Bitmap.createBitmap(rawBmp, 0, 0, rawBmp.width, rawBmp.height, m, false).also {
                                if (it !== rawBmp) rawBmp.recycle()
                            }
                        } else {
                            rawBmp
                        }
                        val frameResult = try {
                            viewModel.edgeDetector.analyzeCameraBitmap(uprightBmp)
                        } finally {
                            uprightBmp.recycle()
                        }
                        ContextCompat.getMainExecutor(context).execute {
                            viewModel.updateLiveDetection(
                                quad = frameResult.quad,
                                confidence = frameResult.confidence,
                                hint = null
                            )
                        }
                    } finally {
                        imageProxy.close()
                    }
                }

                val useCaseGroup = UseCaseGroup.Builder()
                    .addUseCase(preview)
                    .addUseCase(capture)
                    .addUseCase(analyzer)
                    .apply { pv.viewPort?.let { setViewPort(it) } }
                    .build()

                runCatching {
                    provider.unbindAll()
                    val cam = provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, useCaseGroup)
                    cameraRef = cam
                    imageCaptureRef = capture
                    cam.cameraControl.enableTorch(state.flashEnabled)
                }
            }
        }, ContextCompat.getMainExecutor(context))
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { cameraRef?.cameraControl?.enableTorch(false) }
            viewModel.turnOffFlash()
            runCatching { analysisExecutor.shutdown() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // 1. Clean pure-black Top Bar (Home left | Flash right)
        Row(
            modifier = Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onRequestExit) {
                Icon(Icons.Outlined.Home, contentDescription = "Home", tint = Color.White, modifier = Modifier.size(26.dp))
            }

            if (state.capturePreset == CapturePresetMode.ID_CARD) {
                Surface(
                    onClick = { viewModel.openIdCardLayoutDialog() },
                    shape = RoundedCornerShape(18.dp),
                    color = AccentBlue.copy(alpha = 0.22f),
                    border = BorderStroke(1.dp, AccentBlue)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = state.idCardLayout.label,
                            color = AccentBlue,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                        Icon(
                            imageVector = Icons.Outlined.KeyboardArrowDown,
                            contentDescription = "Change ID Card Layout",
                            tint = AccentBlue,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            } else {
                Spacer(Modifier.width(1.dp))
            }

            IconButton(
                onClick = { viewModel.toggleFlash() },
                enabled = hasFlashUnit
            ) {
                Icon(
                    imageVector = if (state.flashEnabled && hasFlashUnit) Icons.Outlined.FlashOn else Icons.Outlined.FlashOff,
                    contentDescription = "Flash",
                    tint = when {
                        !hasFlashUnit -> Color.Gray
                        state.flashEnabled -> Color(0xFFFFD54F)
                        else -> Color.White
                    },
                    modifier = Modifier.size(26.dp)
                )
            }
        }

        // 2. Full-bleed Live Camera Preview + Mode-Specific Visual Guides
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .pointerInput(cameraRef) {
                    detectTransformGestures { _, _, zoom, _ ->
                        val cam = cameraRef ?: return@detectTransformGestures
                        val cur = cam.cameraInfo.zoomState.value?.zoomRatio ?: 1f
                        val minZ = cam.cameraInfo.zoomState.value?.minZoomRatio ?: 1f
                        val maxZ = cam.cameraInfo.zoomState.value?.maxZoomRatio ?: 6f
                        cam.cameraControl.setZoomRatio((cur * zoom).coerceIn(minZ, maxZ))
                    }
                }
                .pointerInput(cameraRef, previewViewRef) {
                    detectTapGestures { offset ->
                        val pv = previewViewRef ?: return@detectTapGestures
                        val cam = cameraRef ?: return@detectTapGestures
                        focusIndicator = offset
                        val pt = pv.meteringPointFactory.createPoint(offset.x, offset.y)
                        cam.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(pt).build())
                    }
                }
        ) {
            AndroidView(
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        scaleType = PreviewView.ScaleType.FIT_CENTER
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        previewViewRef = this
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            // Mode-specific framing guides + Live Neural 4-Corner overlay (for auto-crop, disabled in Photo mode)
            val canvasAccent = AccentBlue
            Canvas(modifier = Modifier.fillMaxSize()) {
                when (state.capturePreset) {
                    CapturePresetMode.BOOK -> {
                        // Landscape 2-page book spread frame (rotate phone horizontally to frame both pages)
                        val padX = size.width * 0.06f
                        val padY = size.height * 0.08f
                        val frameW = size.width - padX * 2f
                        val frameH = size.height - padY * 2f
                        drawRoundRect(
                            color = canvasAccent.copy(alpha = 0.85f),
                            topLeft = Offset(padX, padY),
                            size = Size(frameW, frameH),
                            cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                            style = Stroke(width = 2.dp.toPx())
                        )
                        // Horizontal dashed center spine line (matches phone rotated horizontally for 2-page spread)
                        drawLine(
                            color = canvasAccent.copy(alpha = 0.95f),
                            start = Offset(padX, size.height / 2f),
                            end = Offset(size.width - padX, size.height / 2f),
                            strokeWidth = 2.5.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f), 0f)
                        )
                    }
                    CapturePresetMode.ID_CARD -> {
                        val cardW = size.width * 0.84f
                        val cardH = (cardW / 1.586f).coerceAtMost(size.height * 0.55f)
                        val left = (size.width - cardW) / 2f
                        val top = (size.height - cardH) / 2f
                        drawRoundRect(
                            color = canvasAccent.copy(alpha = 0.9f),
                            topLeft = Offset(left, top),
                            size = Size(cardW, cardH),
                            cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                            style = Stroke(width = 2.5.dp.toPx())
                        )
                    }
                    else -> Unit
                }

                // Live neural 4-corner framing guide for auto-cropping (skipped in Photo mode)
                if (state.capturePreset != CapturePresetMode.PHOTO) {
                    state.liveDetectedQuad?.let { q ->
                        val tl = Offset(q.topLeft.x * size.width, q.topLeft.y * size.height)
                        val tr = Offset(q.topRight.x * size.width, q.topRight.y * size.height)
                        val br = Offset(q.bottomRight.x * size.width, q.bottomRight.y * size.height)
                        val bl = Offset(q.bottomLeft.x * size.width, q.bottomLeft.y * size.height)

                        val path = Path().apply {
                            moveTo(tl.x, tl.y); lineTo(tr.x, tr.y); lineTo(br.x, br.y); lineTo(bl.x, bl.y); close()
                        }
                        drawPath(path, canvasAccent.copy(alpha = 0.14f))
                        drawPath(path, canvasAccent, style = Stroke(width = 3.dp.toPx(), join = StrokeJoin.Round))

                        listOf(tl, tr, br, bl).forEach { pt ->
                            drawCircle(Color.White, radius = 10.dp.toPx(), center = pt)
                            drawCircle(canvasAccent, radius = 7.5.dp.toPx(), center = pt)
                        }
                    }
                }

                focusIndicator?.let { pt ->
                    drawCircle(Color.White.copy(alpha = 0.85f), radius = 26.dp.toPx(), center = pt, style = Stroke(2.dp.toPx()))
                }
            }

            // Mode-aware instruction pill (top-center in Book/Photo so viewfinder stays clear, center in ID card)
            val pillText = when {
                state.idCardFrontPendingPath != null -> "Step 2/2: Flip & scan Back of ID card"
                state.capturePreset == CapturePresetMode.BOOK -> "Rotate phone horizontally — align spine on center line"
                state.capturePreset == CapturePresetMode.ID_CARD -> "Step 1/2: Align Front of ID card"
                state.capturePreset == CapturePresetMode.PHOTO -> "Original Photo · Max Quality"
                state.liveDetectedQuad != null -> "Document detected · Tap shutter"
                else -> "Align document · Tap shutter"
            }
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp, start = 16.dp, end = 16.dp),
                shape = RoundedCornerShape(20.dp),
                color = Color.Black.copy(alpha = 0.62f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (state.capturePreset == CapturePresetMode.BOOK) {
                        Icon(
                            imageVector = Icons.Outlined.ScreenRotation,
                            contentDescription = null,
                            tint = AccentBlue,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = pillText,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // 3. Horizontal 4-Mode Strip (Book | Document | ID card | Photo)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CapturePresetMode.entries.forEach { preset ->
                val selected = state.capturePreset == preset
                Text(
                    text = preset.label,
                    color = if (selected) AccentBlue else Color(0xFFB8B8C0),
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .clickable { viewModel.selectCapturePreset(preset) }
                        .padding(vertical = 4.dp, horizontal = 6.dp)
                )
            }
        }

        // 4. Clean 3-Slot Bottom Control Bar (Gallery | Shutter | Captured Pages Thumbnail)
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onOpenGallery) {
                Icon(Icons.Outlined.PhotoLibrary, contentDescription = "Gallery", tint = Color.White, modifier = Modifier.size(28.dp))
            }

            // Center Shutter Ring
            Box(
                modifier = Modifier.size(72.dp).clickable { triggerCapture() },
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = 4.dp.toPx()
                    drawCircle(color = Color.White, style = Stroke(width = stroke))
                }
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(if (state.isCapturing) AccentBlue else Color.White.copy(alpha = 0.2f))
                )
            }

            Box(
                modifier = Modifier.size(48.dp).clickable(enabled = state.pages.isNotEmpty()) { viewModel.openReviewScreen() },
                contentAlignment = Alignment.Center
            ) {
                val lastPage = state.pages.lastOrNull()
                if (lastPage != null) {
                    PageThumbnailImage(
                        path = lastPage.enhancedImagePath,
                        revision = state.previewRevision,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .border(1.5.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                    )
                    Box(
                        modifier = Modifier.align(Alignment.BottomEnd).size(22.dp).clip(CircleShape).background(AccentBlue),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("${state.pages.size}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Box(modifier = Modifier.size(42.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF26262A)))
                }
            }
        }
    }
}

// =====================================================================
// REVIEW & EDIT SCREEN (Inline Multi-Page Crop/Rotate + Live Cleanup/Adjust/Rotate + Working Resize)
// =====================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReviewAndEditScreen(
    state: ScannerUiState,
    viewModel: ScannerViewModel,
    onRequestExit: () -> Unit,
    onImportGallery: () -> Unit,
    onQuickSavePdf: () -> Unit,
    onSharePdf: () -> Unit
) {
    val activePage = state.activePage
    val isInlineCrop = state.activeTool == ReviewTool.CROP

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ScannerBg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // 1. Pure-Black Top Bar
        Row(
            modifier = Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onRequestExit) {
                Icon(Icons.Outlined.Home, contentDescription = "Home", tint = ScannerFg, modifier = Modifier.size(26.dp))
            }

            Column(
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp).clickable { viewModel.openRenameDialog(true) },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = state.documentTitle,
                    color = ScannerFg,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val titleUnderlineColor = ScannerMuted.copy(alpha = 0.55f)
                Canvas(modifier = Modifier.fillMaxWidth(0.75f).height(2.dp).padding(top = 1.dp)) {
                    drawLine(
                        color = titleUnderlineColor,
                        start = Offset(0f, 0f),
                        end = Offset(size.width, 0f),
                        strokeWidth = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                    )
                }
            }

            Spacer(Modifier.size(48.dp))
        }

        // 2. Dark Charcoal Page Stage + Inline Auto-Detect/Full Pills (when Crop active) + Page Nav Bar
        Column(
            modifier = Modifier.fillMaxWidth().weight(1f).background(StageCharcoal)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clipToBounds()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                if (activePage != null) {
                    when (state.activeTool) {
                        ReviewTool.CROP -> {
                            InteractiveCropCanvas(
                                imagePath = activePage.rawImagePath,
                                revision = state.previewRevision,
                                quad = state.pendingCropQuad,
                                onQuadChange = viewModel::updatePendingCropQuad
                            )
                        }
                        ReviewTool.CLEANUP -> {
                            InteractiveLiveCleanupCanvas(
                                imagePath = activePage.enhancedImagePath,
                                revision = state.previewRevision,
                                currentMode = state.cleanupMode,
                                customColorArgb = state.cleanupCustomColorArgb,
                                brushRadiusNorm = state.cleanupBrushRadiusNorm,
                                eyedropperActive = state.cleanupEyedropperActive,
                                onEyedropperTap = viewModel::sampleCleanupColorFromPage,
                                onStrokeComplete = viewModel::applySingleCleanupStrokeLive
                            )
                        }
                        ReviewTool.MARKUP -> {
                            InteractiveMarkupCanvas(
                                imagePath = activePage.enhancedImagePath,
                                revision = state.previewRevision,
                                strokes = state.pendingMarkupStrokes,
                                colorArgb = state.markupColorArgb,
                                isHighlighter = state.markupIsHighlighter,
                                strokeWidthNorm = state.markupStrokeWidthNorm,
                                onStrokeComplete = viewModel::addMarkupStroke
                            )
                        }
                        else -> {
                            val showPath = if (state.compareOriginal) activePage.warpedImagePath else activePage.enhancedImagePath
                            val liveRot = if (state.activeTool == ReviewTool.ROTATE) state.pendingRotation90.toFloat() + state.pendingFineRotation else 0f
                            val liveFilter = if (state.activeTool == ReviewTool.ADJUST) {
                                buildLiveColorFilter(state.liveAdjustBrightness, state.liveAdjustContrast)
                            } else {
                                null
                            }
                            PagePreviewImage(
                                path = showPath,
                                revision = state.previewRevision,
                                liveRotationDeg = liveRot,
                                colorFilter = liveFilter,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }

            // Inline Crop Quick Pills (Auto-detect & Full Frame) right above page nav bar (like 1000430154.jpg!)
            if (isInlineCrop) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
                ) {
                    Surface(
                        onClick = { viewModel.autoDetectActivePageCrop() },
                        shape = RoundedCornerShape(8.dp),
                        color = Color.White
                    ) {
                        Text(
                            text = "Auto-detect",
                            color = Color.Black,
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                    Surface(
                        onClick = { viewModel.resetCropToFull() },
                        shape = RoundedCornerShape(8.dp),
                        color = Color.White
                    ) {
                        Text(
                            text = "Full Frame",
                            color = Color.Black,
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            // Page Navigation Bar stays visible across ALL tools so user can switch pages seamlessly (auto-saves edits!)
            if (state.activeTool != ReviewTool.REORDER) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        onClick = { viewModel.previousPage() },
                        enabled = state.activePageIndex > 0,
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = if (state.activePageIndex > 0) 0.55f else 0.25f)
                    ) {
                        Icon(
                            Icons.Outlined.KeyboardArrowLeft,
                            contentDescription = "Previous",
                            tint = if (state.activePageIndex > 0) Color.White else Color.Gray,
                            modifier = Modifier.padding(8.dp).size(20.dp)
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            onClick = onImportGallery,
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.65f)
                        ) {
                            Icon(
                                Icons.Outlined.LibraryAdd,
                                contentDescription = "Insert Page",
                                tint = ScannerFg,
                                modifier = Modifier.padding(9.dp).size(19.dp)
                            )
                        }

                        Surface(
                            onClick = { viewModel.toggleFilmstrip() },
                            shape = RoundedCornerShape(20.dp),
                            color = Color.Black.copy(alpha = 0.72f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Page ${state.activePageIndex + 1} of ${state.pages.size}",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Icon(
                                    imageVector = if (state.filmstripExpanded) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.KeyboardArrowUp,
                                    contentDescription = "Toggle Thumbnails",
                                    tint = ScannerFg,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = { viewModel.nextPage() },
                        enabled = state.activePageIndex < state.pages.lastIndex,
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = if (state.activePageIndex < state.pages.lastIndex) 0.55f else 0.25f)
                    ) {
                        Icon(
                            Icons.Outlined.KeyboardArrowRight,
                            contentDescription = "Next",
                            tint = if (state.activePageIndex < state.pages.lastIndex) Color.White else Color.Gray,
                            modifier = Modifier.padding(8.dp).size(20.dp)
                        )
                    }
                }
            }
        }

        // 3. Collapsible Horizontal Thumbnail Filmstrip (stays usable across all editing tools!)
        AnimatedVisibility(
            visible = state.filmstripExpanded && state.activeTool != ReviewTool.REORDER,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            LazyRow(
                modifier = Modifier.fillMaxWidth().background(ScannerBg).padding(vertical = 10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(state.pages, key = { _, p -> p.id }) { idx, page ->
                    val selected = idx == state.activePageIndex
                    Box(
                        modifier = Modifier
                            .size(width = 86.dp, height = 104.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFF1E1E22))
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) AccentBlue else Color.White.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(4.dp)
                            )
                            .clickable { viewModel.selectPage(idx) }
                    ) {
                        PageThumbnailImage(
                            path = page.enhancedImagePath,
                            revision = state.previewRevision,
                            modifier = Modifier.fillMaxSize()
                        )
                        Surface(
                            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp),
                            shape = RoundedCornerShape(4.dp),
                            color = Color.Black.copy(alpha = 0.72f)
                        ) {
                            Text("${idx + 1}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
                        }
                    }
                }
            }
        }

        // 4. Contextual Tool Panels vs Default/Inline-Crop Tool Strip + Bottom Action Bar
        when (state.activeTool) {
            ReviewTool.ROTATE -> RotateToolPanel(state, viewModel)
            ReviewTool.FILTERS -> FiltersToolPanel(state, viewModel)
            ReviewTool.ADJUST -> AdjustToolPanel(state, viewModel)
            ReviewTool.CLEANUP -> CleanupToolPanel(state, viewModel)
            ReviewTool.MARKUP -> MarkupToolPanel(state, viewModel)
            ReviewTool.RESIZE -> ResizeToolPanel(state, viewModel)
            else -> {
                // Tool strip STAYS visible in both NONE and CROP (with Crop highlighted blue & Rotate right next to it!)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ScannerBg)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ToolStripItem(Icons.Outlined.CameraAlt, "Retake", false) { viewModel.startRetakeActivePage() }
                    ToolStripItem(Icons.Outlined.Crop, "Crop", isInlineCrop) { viewModel.selectReviewTool(ReviewTool.CROP) }
                    ToolStripItem(Icons.Outlined.Refresh, "Rotate", false) {
                        if (isInlineCrop) {
                            viewModel.rotateActivePage90(clockwise = true)
                        } else {
                            viewModel.selectReviewTool(ReviewTool.ROTATE)
                        }
                    }
                    ToolStripItem(Icons.Outlined.Filter, "Filters", false) { viewModel.selectReviewTool(ReviewTool.FILTERS) }
                    ToolStripItem(Icons.Outlined.Tune, "Adjust", false) { viewModel.selectReviewTool(ReviewTool.ADJUST) }
                    ToolStripItem(Icons.Outlined.CleaningServices, "Cleanup", false) { viewModel.selectReviewTool(ReviewTool.CLEANUP) }
                    ToolStripItem(Icons.Outlined.Draw, "Markup", false) { viewModel.selectReviewTool(ReviewTool.MARKUP) }
                    ToolStripItem(Icons.Outlined.AspectRatio, "Resize", false) { viewModel.selectReviewTool(ReviewTool.RESIZE) }
                    ToolStripItem(Icons.Outlined.Reorder, "Reorder", false) { viewModel.selectReviewTool(ReviewTool.REORDER) }
                    ToolStripItem(Icons.Outlined.DeleteOutline, "Delete", false) { viewModel.confirmDeleteActivePage(true) }
                }

                // Bottom Action Row: Camera+ | Share | Save PDF | ^
                Row(
                    modifier = Modifier.fillMaxWidth().background(ScannerBg).padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        onClick = { viewModel.openCameraToAddPage() },
                        shape = CircleShape,
                        color = Color.Transparent,
                        border = BorderStroke(1.5.dp, ScannerFg.copy(alpha = 0.65f))
                    ) {
                        Icon(Icons.Outlined.AddAPhoto, contentDescription = "Add Page", tint = ScannerFg, modifier = Modifier.padding(10.dp).size(22.dp))
                    }

                    Surface(
                        onClick = onSharePdf,
                        shape = CircleShape,
                        color = Color.Transparent,
                        border = BorderStroke(1.5.dp, ScannerFg.copy(alpha = 0.65f))
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = "Share", tint = ScannerFg, modifier = Modifier.padding(10.dp).size(22.dp))
                    }

                    Spacer(Modifier.weight(1f))

                    Surface(shape = RoundedCornerShape(26.dp), color = AccentBlue) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Save PDF",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                modifier = Modifier
                                    .clickable {
                                        viewModel.commitPendingEditsThen { onQuickSavePdf() }
                                    }
                                    .padding(start = 22.dp, end = 14.dp, top = 12.dp, bottom = 12.dp)
                            )
                            Box(modifier = Modifier.width(1.dp).height(22.dp).background(Color.White.copy(alpha = 0.35f)))
                            Box(
                                modifier = Modifier
                                    .clickable {
                                        viewModel.commitPendingEditsThen { viewModel.openExportSheet(true) }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = "More Export Options", tint = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.activeTool == ReviewTool.REORDER) {
        ModalBottomSheet(
            onDismissRequest = { viewModel.selectReviewTool(ReviewTool.NONE) },
            containerColor = SurfaceDark,
            contentColor = ScannerFg
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Reorder & Manage Pages (${state.pages.size})", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    TextButton(onClick = { viewModel.selectReviewTool(ReviewTool.NONE) }) { Text("Done", color = AccentBlue) }
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.height(380.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(state.pages, key = { _, p -> p.id }) { idx, page ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, if (idx == state.activePageIndex) AccentBlue else Color.White.copy(alpha = 0.12f))
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                PageThumbnailImage(
                                    path = page.enhancedImagePath,
                                    revision = state.previewRevision,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(0.75f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable {
                                            viewModel.selectPage(idx)
                                            viewModel.selectReviewTool(ReviewTool.NONE)
                                        }
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("P${idx + 1}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Row {
                                        IconButton(onClick = { viewModel.movePage(idx, idx - 1) }, enabled = idx > 0, modifier = Modifier.size(28.dp)) {
                                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Move Left", modifier = Modifier.size(16.dp))
                                        }
                                        IconButton(onClick = { viewModel.movePage(idx, idx + 1) }, enabled = idx < state.pages.lastIndex, modifier = Modifier.size(28.dp)) {
                                            Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = "Move Right", modifier = Modifier.size(16.dp))
                                        }
                                        IconButton(onClick = { viewModel.duplicatePage(idx) }, modifier = Modifier.size(28.dp)) {
                                            Icon(Icons.Outlined.ContentCopy, contentDescription = "Duplicate", modifier = Modifier.size(16.dp))
                                        }
                                        IconButton(onClick = { viewModel.deletePageAt(idx) }, modifier = Modifier.size(28.dp)) {
                                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete", tint = Color(0xFFFF6B6B), modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolStripItem(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (active) AccentBlue else Color.Transparent
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = label, tint = if (active) Color.White else ScannerFg, modifier = Modifier.size(22.dp))
            Text(label, color = if (active) Color.White else Color(0xFFD0D0D8), fontSize = 11.sp, maxLines = 1)
        }
    }
}

// =====================================================================
// TOOL PANELS (Live Rotate Dial, Filters, Live Adjust, Live Cleanup + Eyedropper, Markup, Working Resize)
// =====================================================================
@Composable
private fun RotateToolPanel(state: ScannerUiState, viewModel: ScannerViewModel) {
    Column(
        modifier = Modifier.fillMaxWidth().background(ScannerBg).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = { viewModel.rotateActivePage90(clockwise = false) }) {
                Icon(Icons.Outlined.RotateLeft, contentDescription = "Rotate Left 90", tint = ScannerFg)
            }
            Text(String.format("%+.1f°", state.pendingRotation90.toFloat() + state.pendingFineRotation), color = AccentBlue, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            IconButton(onClick = { viewModel.rotateActivePage90(clockwise = true) }) {
                Icon(Icons.Outlined.RotateRight, contentDescription = "Rotate Right 90", tint = ScannerFg)
            }
        }
        CurvedRotationDial(
            degrees = state.pendingFineRotation,
            onDegreesChange = viewModel::updatePendingFineRotation
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { viewModel.cancelActiveTool() }) {
                Text("Cancel", color = ScannerMuted, maxLines = 1, softWrap = false)
            }
            TextButton(onClick = { viewModel.resetPendingRotation() }) {
                Text("Reset 0°", color = ScannerFg, maxLines = 1, softWrap = false)
            }
            Button(
                onClick = { viewModel.applyFineRotation() },
                colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp)
            ) {
                Text("Done", maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun CurvedRotationDial(degrees: Float, onDegreesChange: (Float) -> Unit) {
    val latestDeg by rememberUpdatedState(degrees)
    val dialAccent = AccentBlue
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDegreesChange((latestDeg + dragAmount.x * 0.22f).coerceIn(-45f, 45f))
                }
            }
    ) {
        val cx = size.width / 2f
        val baseY = size.height * 0.78f
        for (tick in -45..45 step 3) {
            val rel = tick - degrees
            if (abs(rel) > 36f) continue
            val norm = rel / 36f
            val x = cx + norm * (size.width * 0.44f)
            val curveDrop = norm * norm * 16.dp.toPx()
            val isMajor = tick % 15 == 0
            val len = if (isMajor) 16.dp.toPx() else 9.dp.toPx()
            val alpha = (1f - abs(norm) * 0.78f).coerceIn(0.15f, 1f)
            drawLine(
                color = Color.White.copy(alpha = alpha),
                start = Offset(x, baseY + curveDrop),
                end = Offset(x, baseY + curveDrop - len),
                strokeWidth = if (isMajor) 2.dp.toPx() else 1.2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
        drawLine(
            color = dialAccent,
            start = Offset(cx, baseY + 4.dp.toPx()),
            end = Offset(cx, baseY - 22.dp.toPx()),
            strokeWidth = 2.5.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun FiltersToolPanel(state: ScannerUiState, viewModel: ScannerViewModel) {
    val current = state.activePage?.filterMode ?: ScanFilterMode.AUTO_COLOR
    val proFilters = listOf(
        ScanFilterMode.ORIGINAL,
        ScanFilterMode.AUTO_COLOR,
        ScanFilterMode.DOCUMENT,
        ScanFilterMode.GRAYSCALE,
        ScanFilterMode.ENHANCED_DOCUMENT,
        ScanFilterMode.COLOR,
        ScanFilterMode.BLACK_AND_WHITE,
        ScanFilterMode.HIGH_CONTRAST,
        ScanFilterMode.PHOTO,
        ScanFilterMode.SOFT_COLOR
    )
    Column(
        modifier = Modifier.fillMaxWidth().background(ScannerBg).padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            proFilters.forEach { mode ->
                val label = if (mode == ScanFilterMode.ENHANCED_DOCUMENT) "Whiteboard" else mode.displayName
                FilterChip(
                    selected = current == mode,
                    onClick = { viewModel.applyFilterToActivePage(mode) },
                    label = { Text(label, fontSize = 12.sp) }
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { viewModel.cancelActiveTool() }) {
                Text("Cancel", color = ScannerMuted, maxLines = 1, softWrap = false)
            }
            TextButton(onClick = { viewModel.applyFilterToAllPages(current) }) {
                Text("Apply All", color = AccentBlue, maxLines = 1, softWrap = false)
            }
            Button(
                onClick = { viewModel.commitActiveTool() },
                colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp)
            ) { Text("Done", maxLines = 1, softWrap = false) }
        }
    }
}

@Composable
private fun AdjustToolPanel(state: ScannerUiState, viewModel: ScannerViewModel) {
    val pageId = state.activePage?.id
    val adj = state.activePage?.customAdjustments ?: CustomAdjustments()
    var brightness by remember(pageId, adj) { mutableFloatStateOf(adj.brightness) }
    var contrast by remember(pageId, adj) { mutableFloatStateOf(adj.contrast) }
    var sharpness by remember(pageId, adj) { mutableFloatStateOf(adj.sharpness) }
    var strength by remember(pageId, adj) { mutableFloatStateOf(adj.filterStrength) }

    Column(
        modifier = Modifier.fillMaxWidth().background(ScannerBg).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { viewModel.undoActivePageEdit() }, enabled = state.canUndo, modifier = Modifier.size(38.dp)) {
                    Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "Undo", tint = if (state.canUndo) Color.White else Color.Gray)
                }
                IconButton(onClick = { viewModel.redoActivePageEdit() }, enabled = state.canRedo, modifier = Modifier.size(38.dp)) {
                    Icon(Icons.AutoMirrored.Outlined.Redo, contentDescription = "Redo", tint = if (state.canRedo) Color.White else Color.Gray)
                }
                TextButton(onClick = { viewModel.resetActivePageEdits() }, contentPadding = PaddingValues(horizontal = 10.dp)) {
                    Text("Reset", color = ScannerFg, fontSize = 13.sp, maxLines = 1, softWrap = false)
                }
            }
            OutlinedButton(
                onClick = { viewModel.toggleCompareOriginal(!state.compareOriginal) },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Icon(Icons.Outlined.Compare, contentDescription = null, tint = ScannerFg, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    if (state.compareOriginal) "Original" else "Compare",
                    color = ScannerFg,
                    fontSize = 12.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        CompactSliderRow("Strength", strength, 0f..1f, { strength = it }) {
            viewModel.updateCustomAdjustments(adj.copy(filterStrength = strength))
        }
        CompactSliderRow("Brightness", brightness, -0.35f..0.35f, {
            brightness = it
            viewModel.setLiveAdjustPreview(brightness, contrast)
        }) {
            viewModel.updateCustomAdjustments(adj.copy(brightness = brightness))
        }
        CompactSliderRow("Contrast", contrast, 0.7f..1.6f, {
            contrast = it
            viewModel.setLiveAdjustPreview(brightness, contrast)
        }) {
            viewModel.updateCustomAdjustments(adj.copy(contrast = contrast))
        }
        CompactSliderRow("Sharpness", sharpness, 0f..1f, { sharpness = it }) {
            viewModel.updateCustomAdjustments(adj.copy(sharpness = sharpness))
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { viewModel.cancelActiveTool() }) {
                Text("Cancel", color = ScannerMuted, fontSize = 13.sp, maxLines = 1, softWrap = false)
            }
            Button(
                onClick = { viewModel.commitActiveTool() },
                colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 6.dp)
            ) {
                Text("Done", fontSize = 13.sp, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun CompactSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    onFinished: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, color = ScannerMuted, fontSize = 12.sp, modifier = Modifier.width(74.dp))
        Slider(
            value = value,
            onValueChange = onChange,
            onValueChangeFinished = onFinished,
            valueRange = range,
            modifier = Modifier.weight(1f).height(30.dp)
        )
    }
}

@Composable
private fun CleanupToolPanel(state: ScannerUiState, viewModel: ScannerViewModel) {
    // Rich Custom Color palette (neutral papers + vivid colors) + Eyedropper!
    val swatches = listOf(
        android.graphics.Color.WHITE,
        android.graphics.Color.parseColor("#FAF6EC"),
        android.graphics.Color.parseColor("#EFE9DA"),
        android.graphics.Color.parseColor("#DCDCDC"),
        android.graphics.Color.BLACK,
        android.graphics.Color.parseColor("#E53935"),
        android.graphics.Color.parseColor("#1E88E5"),
        android.graphics.Color.parseColor("#43A047"),
        android.graphics.Color.parseColor("#FDD835")
    )
    Column(
        modifier = Modifier.fillMaxWidth().background(ScannerBg).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = state.cleanupMode == CleanupBrushMode.SURROUNDING_COLOR,
                onClick = { viewModel.setCleanupMode(CleanupBrushMode.SURROUNDING_COLOR) },
                label = { Text("Surrounding Color", fontSize = 12.sp) }
            )
            FilterChip(
                selected = state.cleanupMode == CleanupBrushMode.CUSTOM_COLOR,
                onClick = { viewModel.setCleanupMode(CleanupBrushMode.CUSTOM_COLOR) },
                label = { Text("Custom Color", fontSize = 12.sp) }
            )
        }

        if (state.cleanupMode == CleanupBrushMode.CUSTOM_COLOR) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Eyedropper button (pick exact color straight from page!)
                Surface(
                    onClick = { viewModel.toggleCleanupEyedropper() },
                    shape = CircleShape,
                    color = if (state.cleanupEyedropperActive) AccentBlue else Color(0xFF28282E),
                    border = BorderStroke(1.dp, if (state.cleanupEyedropperActive) Color.White else Color.Gray)
                ) {
                    Icon(
                        Icons.Outlined.Colorize,
                        contentDescription = "Pick from page",
                        tint = ScannerFg,
                        modifier = Modifier.padding(6.dp).size(18.dp)
                    )
                }
                swatches.forEach { argb ->
                    val selected = !state.cleanupEyedropperActive && state.cleanupCustomColorArgb == argb
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(if (selected) 2.5.dp else 1.dp, if (selected) AccentBlue else Color.Gray, CircleShape)
                            .clickable { viewModel.setCleanupCustomColor(argb) }
                    )
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Brush", color = ScannerMuted, fontSize = 12.sp, modifier = Modifier.width(48.dp))
            Slider(
                value = state.cleanupBrushRadiusNorm,
                onValueChange = viewModel::setCleanupBrushRadius,
                valueRange = 0.014f..0.080f,
                modifier = Modifier.weight(1f).height(28.dp)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { viewModel.cancelActiveTool() }) {
                Text("Cancel", color = ScannerMuted, maxLines = 1, softWrap = false)
            }
            TextButton(
                onClick = { viewModel.undoLiveCleanup() },
                enabled = state.cleanupUndoCount > 0
            ) {
                Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Undo (${state.cleanupUndoCount})", maxLines = 1, softWrap = false)
            }
            Button(
                onClick = { viewModel.commitActiveTool() },
                colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp)
            ) { Text("Done", maxLines = 1, softWrap = false) }
        }
    }
}

@Composable
private fun MarkupToolPanel(state: ScannerUiState, viewModel: ScannerViewModel) {
    val colors = listOf(
        android.graphics.Color.parseColor("#E53935"),
        android.graphics.Color.parseColor("#1E88E5"),
        android.graphics.Color.parseColor("#43A047"),
        android.graphics.Color.parseColor("#FDD835"),
        android.graphics.Color.BLACK
    )
    Column(
        modifier = Modifier.fillMaxWidth().background(ScannerBg).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !state.markupIsHighlighter, onClick = { viewModel.setMarkupHighlighter(false) }, label = { Text("Pen", fontSize = 12.sp) })
                FilterChip(selected = state.markupIsHighlighter, onClick = { viewModel.setMarkupHighlighter(true) }, label = { Text("Highlighter", fontSize = 12.sp) })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                colors.forEach { argb ->
                    val selected = state.markupColorArgb == argb
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(if (selected) 2.5.dp else 1.dp, if (selected) Color.White else Color.Gray, CircleShape)
                            .clickable { viewModel.setMarkupColor(argb) }
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { viewModel.cancelActiveTool() }) {
                Text("Cancel", color = ScannerMuted, maxLines = 1, softWrap = false)
            }
            TextButton(onClick = { viewModel.undoMarkupStroke() }, enabled = state.pendingMarkupStrokes.isNotEmpty()) {
                Text("Undo", color = Color.White, maxLines = 1, softWrap = false)
            }
            Button(
                onClick = { viewModel.applyMarkupStrokes() },
                colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp)
            ) {
                Text("Save Markup", maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun ResizeToolPanel(state: ScannerUiState, viewModel: ScannerViewModel) {
    val opts = state.exportOptions
    Column(
        modifier = Modifier.fillMaxWidth().background(ScannerBg).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            ExportPageSize.entries.forEach { sz ->
                FilterChip(
                    selected = opts.pageSize == sz,
                    onClick = { viewModel.applyResize(sz, opts.orientation, applyToAll = false) },
                    label = { Text(sz.displayName, fontSize = 12.sp) }
                )
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
        ) {
            ExportOrientation.entries.forEach { ori ->
                FilterChip(
                    selected = opts.orientation == ori,
                    onClick = { viewModel.applyResize(opts.pageSize, ori, applyToAll = false) },
                    label = { Text(ori.displayName, fontSize = 12.sp, maxLines = 1, softWrap = false) }
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { viewModel.cancelActiveTool() }) {
                Text("Cancel", color = ScannerMuted, fontSize = 13.sp, maxLines = 1, softWrap = false)
            }
            TextButton(onClick = { viewModel.applyResize(opts.pageSize, opts.orientation, applyToAll = true) }) {
                Text("Apply All", color = AccentBlue, fontSize = 13.sp, maxLines = 1, softWrap = false)
            }
            Button(
                onClick = { viewModel.commitActiveTool() },
                colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 6.dp)
            ) { Text("Done", fontSize = 13.sp, maxLines = 1, softWrap = false) }
        }
    }
}

// =====================================================================
// INTERACTIVE CANVASES (See-Through Crop Rings + Live Cleanup + Markup)
// =====================================================================
@Composable
private fun InteractiveCropCanvas(
    imagePath: String,
    revision: Int,
    quad: DocumentQuad,
    onQuadChange: (DocumentQuad) -> Unit
) {
    val bmp by produceState<Bitmap?>(initialValue = null, imagePath, revision) {
        value = withContext(Dispatchers.IO) { decodeForUi(imagePath, 1400) }
    }
    val latestQuad by rememberUpdatedState(quad)
    var activeHandle by remember { mutableIntStateOf(-1) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val loaded = bmp
        if (loaded == null) {
            CircularProgressIndicator(color = cropAccent)
            return@BoxWithConstraints
        }
        val imgRect = computeFitRect(loaded.width.toFloat(), loaded.height.toFloat(), constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())

        Image(
            bitmap = loaded.asImageBitmap(),
            contentDescription = "Crop Preview",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )

        val cropAccent = AccentBlue
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(imgRect) {
                    detectDragGestures(
                        onDragStart = { start ->
                            val q = latestQuad
                            val handles = listOf(
                                Offset(imgRect.left + q.topLeft.x * imgRect.width, imgRect.top + q.topLeft.y * imgRect.height),
                                Offset(imgRect.left + q.topRight.x * imgRect.width, imgRect.top + q.topRight.y * imgRect.height),
                                Offset(imgRect.left + q.bottomRight.x * imgRect.width, imgRect.top + q.bottomRight.y * imgRect.height),
                                Offset(imgRect.left + q.bottomLeft.x * imgRect.width, imgRect.top + q.bottomLeft.y * imgRect.height),
                                Offset(imgRect.left + (q.topLeft.x + q.topRight.x) * 0.5f * imgRect.width, imgRect.top + (q.topLeft.y + q.topRight.y) * 0.5f * imgRect.height),
                                Offset(imgRect.left + (q.topRight.x + q.bottomRight.x) * 0.5f * imgRect.width, imgRect.top + (q.topRight.y + q.bottomRight.y) * 0.5f * imgRect.height),
                                Offset(imgRect.left + (q.bottomLeft.x + q.bottomRight.x) * 0.5f * imgRect.width, imgRect.top + (q.bottomLeft.y + q.bottomRight.y) * 0.5f * imgRect.height),
                                Offset(imgRect.left + (q.topLeft.x + q.bottomLeft.x) * 0.5f * imgRect.width, imgRect.top + (q.topLeft.y + q.bottomLeft.y) * 0.5f * imgRect.height)
                            )
                            var best = -1
                            var bestDist = 115f
                            handles.forEachIndexed { idx, pt ->
                                val d = hypot(pt.x - start.x, pt.y - start.y)
                                if (d < bestDist) { bestDist = d; best = idx }
                            }
                            activeHandle = best
                        },
                        onDragEnd = { activeHandle = -1 },
                        onDragCancel = { activeHandle = -1 },
                        onDrag = { change, drag ->
                            if (activeHandle < 0) return@detectDragGestures
                            change.consume()
                            val dx = drag.x / imgRect.width
                            val dy = drag.y / imgRect.height
                            val q = latestQuad
                            fun shift(p: NormalizedPoint) = NormalizedPoint((p.x + dx).coerceIn(0f, 1f), (p.y + dy).coerceIn(0f, 1f))
                            val next = when (activeHandle) {
                                0 -> q.copy(topLeft = shift(q.topLeft))
                                1 -> q.copy(topRight = shift(q.topRight))
                                2 -> q.copy(bottomRight = shift(q.bottomRight))
                                3 -> q.copy(bottomLeft = shift(q.bottomLeft))
                                4 -> q.copy(topLeft = shift(q.topLeft), topRight = shift(q.topRight))
                                5 -> q.copy(topRight = shift(q.topRight), bottomRight = shift(q.bottomRight))
                                6 -> q.copy(bottomLeft = shift(q.bottomLeft), bottomRight = shift(q.bottomRight))
                                7 -> q.copy(topLeft = shift(q.topLeft), bottomLeft = shift(q.bottomLeft))
                                else -> q
                            }
                            onQuadChange(next)
                        }
                    )
                }
        ) {
            val tl = Offset(imgRect.left + quad.topLeft.x * imgRect.width, imgRect.top + quad.topLeft.y * imgRect.height)
            val tr = Offset(imgRect.left + quad.topRight.x * imgRect.width, imgRect.top + quad.topRight.y * imgRect.height)
            val br = Offset(imgRect.left + quad.bottomRight.x * imgRect.width, imgRect.top + quad.bottomRight.y * imgRect.height)
            val bl = Offset(imgRect.left + quad.bottomLeft.x * imgRect.width, imgRect.top + quad.bottomLeft.y * imgRect.height)

            val path = Path().apply { moveTo(tl.x, tl.y); lineTo(tr.x, tr.y); lineTo(br.x, br.y); lineTo(bl.x, bl.y); close() }
            drawPath(path, cropAccent, style = Stroke(2.5.dp.toPx()))

            // See-through circular corner rings (so you see the exact paper corner inside!)
            listOf(tl, tr, br, bl).forEachIndexed { i, pt ->
                val r = if (activeHandle == i) 15.dp.toPx() else 12.dp.toPx()
                drawCircle(cropAccent.copy(alpha = 0.22f), radius = r, center = pt)
                drawCircle(cropAccent, radius = r, center = pt, style = Stroke(2.8.dp.toPx()))
            }

            // Rectangular midpoint handles
            val topMid = Offset((tl.x + tr.x) / 2f, (tl.y + tr.y) / 2f)
            val botMid = Offset((bl.x + br.x) / 2f, (bl.y + br.y) / 2f)
            val leftMid = Offset((tl.x + bl.x) / 2f, (tl.y + bl.y) / 2f)
            val rightMid = Offset((tr.x + br.x) / 2f, (tr.y + br.y) / 2f)
            val pillLong = 24.dp.toPx()
            val pillShort = 7.dp.toPx()
            listOf(topMid, botMid).forEach { pt ->
                drawRoundRect(cropAccent, Offset(pt.x - pillLong / 2f, pt.y - pillShort / 2f), Size(pillLong, pillShort), CornerRadius(3.dp.toPx()))
            }
            listOf(leftMid, rightMid).forEach { pt ->
                drawRoundRect(cropAccent, Offset(pt.x - pillShort / 2f, pt.y - pillLong / 2f), Size(pillShort, pillLong), CornerRadius(3.dp.toPx()))
            }

            // Live Corner Magnifier Loupe
            if (activeHandle in 0..3) {
                val activeNorm = when (activeHandle) {
                    0 -> quad.topLeft; 1 -> quad.topRight; 2 -> quad.bottomRight; else -> quad.bottomLeft
                }
                val loupeSize = 110.dp.toPx().roundToInt()
                val loupeX = if (activeNorm.x > 0.5f) 16.dp.toPx().roundToInt() else (size.width - loupeSize - 16.dp.toPx()).roundToInt()
                val loupeY = 16.dp.toPx().roundToInt()
                val cropRad = (min(loaded.width, loaded.height) * 0.08f).roundToInt().coerceAtLeast(32)
                val cx = (activeNorm.x * loaded.width).roundToInt().coerceIn(cropRad, (loaded.width - cropRad).coerceAtLeast(cropRad))
                val cy = (activeNorm.y * loaded.height).roundToInt().coerceIn(cropRad, (loaded.height - cropRad).coerceAtLeast(cropRad))
                drawImage(
                    image = loaded.asImageBitmap(),
                    srcOffset = IntOffset((cx - cropRad).coerceAtLeast(0), (cy - cropRad).coerceAtLeast(0)),
                    srcSize = IntSize((cropRad * 2).coerceAtMost(loaded.width), (cropRad * 2).coerceAtMost(loaded.height)),
                    dstOffset = IntOffset(loupeX, loupeY),
                    dstSize = IntSize(loupeSize, loupeSize)
                )
                drawRect(cropAccent, topLeft = Offset(loupeX.toFloat(), loupeY.toFloat()), size = Size(loupeSize.toFloat(), loupeSize.toFloat()), style = Stroke(2.dp.toPx()))
                val lc = Offset(loupeX + loupeSize / 2f, loupeY + loupeSize / 2f)
                drawLine(cropAccent, Offset(lc.x - 14f, lc.y), Offset(lc.x + 14f, lc.y), 2f)
                drawLine(cropAccent, Offset(lc.x, lc.y - 14f), Offset(lc.x, lc.y + 14f), 2f)
            }
        }
    }
}

@Composable
private fun InteractiveLiveCleanupCanvas(
    imagePath: String,
    revision: Int,
    currentMode: CleanupBrushMode,
    customColorArgb: Int,
    brushRadiusNorm: Float,
    eyedropperActive: Boolean,
    onEyedropperTap: (Float, Float) -> Unit,
    onStrokeComplete: (List<NormalizedPoint>) -> Unit
) {
    val bmp by produceState<Bitmap?>(initialValue = null, imagePath, revision) {
        value = withContext(Dispatchers.IO) { decodeForUi(imagePath, 1400) }
    }
    var livePoints by remember { mutableStateOf<List<NormalizedPoint>>(emptyList()) }
    val latestOnComplete by rememberUpdatedState(onStrokeComplete)
    val latestOnEyedropper by rememberUpdatedState(onEyedropperTap)
    val latestEyedropperActive by rememberUpdatedState(eyedropperActive)

    BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val loaded = bmp ?: return@BoxWithConstraints
        val imgRect = computeFitRect(loaded.width.toFloat(), loaded.height.toFloat(), constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())

        Image(
            bitmap = loaded.asImageBitmap(),
            contentDescription = "Live Cleanup Preview",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )

        val cleanupAccent = AccentBlue
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(imgRect) {
                    detectTapGestures { offset ->
                        if (latestEyedropperActive) {
                            val nx = ((offset.x - imgRect.left) / imgRect.width).coerceIn(0f, 1f)
                            val ny = ((offset.y - imgRect.top) / imgRect.height).coerceIn(0f, 1f)
                            latestOnEyedropper(nx, ny)
                        }
                    }
                }
                .pointerInput(imgRect) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            if (latestEyedropperActive) return@detectDragGestures
                            val nx = ((offset.x - imgRect.left) / imgRect.width).coerceIn(0f, 1f)
                            val ny = ((offset.y - imgRect.top) / imgRect.height).coerceIn(0f, 1f)
                            livePoints = listOf(NormalizedPoint(nx, ny))
                        },
                        onDragEnd = {
                            if (livePoints.isNotEmpty()) latestOnComplete(livePoints)
                            livePoints = emptyList()
                        },
                        onDragCancel = { livePoints = emptyList() },
                        onDrag = { change, _ ->
                            if (latestEyedropperActive) return@detectDragGestures
                            change.consume()
                            val p = change.position
                            val nx = ((p.x - imgRect.left) / imgRect.width).coerceIn(0f, 1f)
                            val ny = ((p.y - imgRect.top) / imgRect.height).coerceIn(0f, 1f)
                            livePoints = livePoints + NormalizedPoint(nx, ny)
                        }
                    )
                }
        ) {
            if (livePoints.isNotEmpty()) {
                val baseDim = min(imgRect.width, imgRect.height)
                val strokeW = (brushRadiusNorm * 2f * baseDim).coerceAtLeast(10f)
                val color = if (currentMode == CleanupBrushMode.SURROUNDING_COLOR) cleanupAccent.copy(alpha = 0.45f) else Color(customColorArgb)
                if (livePoints.size == 1) {
                    val p = livePoints.first()
                    drawCircle(color, radius = strokeW / 2f, center = Offset(imgRect.left + p.x * imgRect.width, imgRect.top + p.y * imgRect.height))
                } else {
                    val path = Path().apply {
                        moveTo(imgRect.left + livePoints.first().x * imgRect.width, imgRect.top + livePoints.first().y * imgRect.height)
                        for (i in 1 until livePoints.size) {
                            lineTo(imgRect.left + livePoints[i].x * imgRect.width, imgRect.top + livePoints[i].y * imgRect.height)
                        }
                    }
                    drawPath(path, color, style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
        }
    }
}

@Composable
private fun InteractiveMarkupCanvas(
    imagePath: String,
    revision: Int,
    strokes: List<com.offlinepdf.studio.core.imageprocessing.MarkupStroke>,
    colorArgb: Int,
    isHighlighter: Boolean,
    strokeWidthNorm: Float,
    onStrokeComplete: (List<NormalizedPoint>) -> Unit
) {
    val bmp by produceState<Bitmap?>(initialValue = null, imagePath, revision) {
        value = withContext(Dispatchers.IO) { decodeForUi(imagePath, 1400) }
    }
    var livePoints by remember { mutableStateOf<List<NormalizedPoint>>(emptyList()) }
    val latestOnComplete by rememberUpdatedState(onStrokeComplete)

    BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val loaded = bmp ?: return@BoxWithConstraints
        val imgRect = computeFitRect(loaded.width.toFloat(), loaded.height.toFloat(), constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())

        Image(
            bitmap = loaded.asImageBitmap(),
            contentDescription = "Markup Preview",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(imgRect) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            val nx = ((offset.x - imgRect.left) / imgRect.width).coerceIn(0f, 1f)
                            val ny = ((offset.y - imgRect.top) / imgRect.height).coerceIn(0f, 1f)
                            livePoints = listOf(NormalizedPoint(nx, ny))
                        },
                        onDragEnd = {
                            if (livePoints.size >= 2) latestOnComplete(livePoints)
                            livePoints = emptyList()
                        },
                        onDragCancel = { livePoints = emptyList() },
                        onDrag = { change, _ ->
                            change.consume()
                            val p = change.position
                            val nx = ((p.x - imgRect.left) / imgRect.width).coerceIn(0f, 1f)
                            val ny = ((p.y - imgRect.top) / imgRect.height).coerceIn(0f, 1f)
                            livePoints = livePoints + NormalizedPoint(nx, ny)
                        }
                    )
                }
        ) {
            val baseDim = min(imgRect.width, imgRect.height)
            fun drawMarkup(pts: List<NormalizedPoint>, widthNorm: Float, argb: Int, highlighter: Boolean) {
                if (pts.size < 2) return
                val color = Color(argb).copy(alpha = if (highlighter) 0.36f else 0.96f)
                val path = Path().apply {
                    moveTo(imgRect.left + pts.first().x * imgRect.width, imgRect.top + pts.first().y * imgRect.height)
                    for (i in 1 until pts.size) {
                        lineTo(imgRect.left + pts[i].x * imgRect.width, imgRect.top + pts[i].y * imgRect.height)
                    }
                }
                drawPath(
                    path,
                    color,
                    style = Stroke(
                        width = (widthNorm * baseDim).coerceAtLeast(4f),
                        cap = if (highlighter) StrokeCap.Square else StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
            strokes.forEach { drawMarkup(it.points, it.strokeWidthNorm, it.colorArgb, it.isHighlighter) }
            if (livePoints.size >= 2) drawMarkup(livePoints, strokeWidthNorm, colorArgb, isHighlighter)
        }
    }
}

private fun buildLiveColorFilter(brightness: Float, contrast: Float): ColorFilter {
    val c = contrast.coerceIn(0.6f, 1.8f)
    val b = brightness.coerceIn(-0.4f, 0.4f) * 255f
    val translate = (-0.5f * c + 0.5f) * 255f + b
    val matrix = ColorMatrix(
        floatArrayOf(
            c, 0f, 0f, 0f, translate,
            0f, c, 0f, 0f, translate,
            0f, 0f, c, 0f, translate,
            0f, 0f, 0f, 1f, 0f
        )
    )
    return ColorFilter.colorMatrix(matrix)
}

private fun computeFitRect(imgW: Float, imgH: Float, boxW: Float, boxH: Float): Rect {
    if (imgW <= 0f || imgH <= 0f || boxW <= 0f || boxH <= 0f) return Rect(0f, 0f, boxW, boxH)
    val scale = min(boxW / imgW, boxH / imgH)
    val w = imgW * scale
    val h = imgH * scale
    val left = (boxW - w) / 2f
    val top = (boxH - h) / 2f
    return Rect(left, top, left + w, top + h)
}

@Composable
private fun PagePreviewImage(
    path: String,
    revision: Int,
    liveRotationDeg: Float = 0f,
    colorFilter: ColorFilter? = null,
    modifier: Modifier = Modifier
) {
    val bmp by produceState<Bitmap?>(initialValue = null, path, revision) {
        value = withContext(Dispatchers.IO) { decodeForUi(path, 2400) }
    }
    var zoomScale by remember(path) { mutableFloatStateOf(1f) }
    var panOffset by remember(path) { mutableStateOf(Offset.Zero) }

    val loadedBmp = bmp
    if (loadedBmp != null) {
        BoxWithConstraints(
            modifier = modifier.clipToBounds(),
            contentAlignment = Alignment.Center
        ) {
            val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
            val containerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)

            Image(
                bitmap = loadedBmp.asImageBitmap(),
                contentDescription = "Scanned Page",
                contentScale = ContentScale.Fit,
                colorFilter = colorFilter,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(path) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (zoomScale > 1.05f) {
                                    zoomScale = 1f
                                    panOffset = Offset.Zero
                                } else {
                                    zoomScale = 2.5f
                                    panOffset = Offset.Zero
                                }
                            }
                        )
                    }
                    .pointerInput(path, containerW, containerH) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (zoomScale * zoom).coerceIn(1f, 5f)
                            if (nextScale <= 1.01f) {
                                zoomScale = 1f
                                panOffset = Offset.Zero
                            } else {
                                val maxX = (containerW * (nextScale - 1f)) / 2f
                                val maxY = (containerH * (nextScale - 1f)) / 2f
                                zoomScale = nextScale
                                panOffset = Offset(
                                    x = (panOffset.x + pan.x).coerceIn(-maxX, maxX),
                                    y = (panOffset.y + pan.y).coerceIn(-maxY, maxY)
                                )
                            }
                        }
                    }
                    .graphicsLayer {
                        scaleX = zoomScale
                        scaleY = zoomScale
                        translationX = panOffset.x
                        translationY = panOffset.y
                        rotationZ = liveRotationDeg
                    }
            )

            if (zoomScale > 1.05f) {
                Surface(
                    onClick = {
                        zoomScale = 1f
                        panOffset = Offset.Zero
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Black.copy(alpha = 0.68f),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 8.dp)
                ) {
                    Text(
                        text = String.format(java.util.Locale.US, "%.1fx · Tap to reset", zoomScale),
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
        }
    } else {
        CircularProgressIndicator(color = AccentBlue, modifier = Modifier.size(28.dp))
    }
}

@Composable
private fun PageThumbnailImage(path: String, revision: Int, modifier: Modifier = Modifier) {
    val bmp by produceState<Bitmap?>(initialValue = null, path, revision) {
        value = withContext(Dispatchers.IO) { decodeForUi(path, 320) }
    }
    val loadedBmp = bmp
    if (loadedBmp != null) {
        Image(
            bitmap = loadedBmp.asImageBitmap(),
            contentDescription = "Thumbnail",
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    }
}

private fun decodeForUi(path: String, maxSide: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    val maxDim = kotlin.math.max(bounds.outWidth, bounds.outHeight)
    if (maxDim <= 0) return null
    var sample = 1
    while (maxDim / sample > maxSide) sample *= 2
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    return BitmapFactory.decodeFile(path, opts)
}
