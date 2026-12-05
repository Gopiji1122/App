package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.PointF
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.db.OcrLanguage
import com.example.pdf.PageSizePreset
import com.example.scanner.DocumentQuad
import com.example.scanner.EnhancementMode
import com.example.scanner.ScannedPageItem
import com.example.ui.StudioViewModel
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.hypot

private enum class ScannerStage { CAPTURE, REVIEW }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScannerScreen(
    viewModel: StudioViewModel,
    onSavedPdfOpenReader: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scanPages by viewModel.scanPages.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }

    val requestCameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCameraPermission = granted
    }

    val pickPhotosLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(25)) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importImagesIntoScanner(uris)
        }
    }

    var stage by remember { mutableStateOf(ScannerStage.CAPTURE) }
    var selectedReviewIndex by remember { mutableIntStateOf(0) }
    var flashEnabled by remember { mutableStateOf(false) }
    var useFrontCamera by remember { mutableStateOf(false) }
    var showGuideFrame by remember { mutableStateOf(true) }
    var showExportDialog by remember { mutableStateOf(false) }
    var cameraControlRef by remember { mutableStateOf<Camera?>(null) }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }

    LaunchedEffect(scanPages.size) {
        if (scanPages.isEmpty() && stage == ScannerStage.REVIEW) {
            stage = ScannerStage.CAPTURE
        } else if (selectedReviewIndex >= scanPages.size && scanPages.isNotEmpty()) {
            selectedReviewIndex = scanPages.lastIndex
        }
    }

    if (stage == ScannerStage.CAPTURE) {
        Column(modifier = modifier.fillMaxSize()) {
            // Top Scanner Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Document Scanner", style = MaterialTheme.typography.titleLarge)
                    Text(
                        if (scanPages.isEmpty()) "Capture or import pages to build a crisp PDF"
                        else "${scanPages.size} page(s) in current session",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = {
                        flashEnabled = !flashEnabled
                        cameraControlRef?.cameraControl?.enableTorch(flashEnabled)
                    }) {
                        Icon(
                            if (flashEnabled) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                            contentDescription = "Toggle flash"
                        )
                    }
                    IconButton(onClick = { useFrontCamera = !useFrontCamera }) {
                        Icon(Icons.Filled.Cameraswitch, contentDescription = "Switch camera")
                    }
                }
            }

            // Camera Preview or Permission Card
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(MaterialTheme.shapes.large)
                    .background(Color(0xFF141923))
            ) {
                if (hasCameraPermission) {
                    AndroidView(
                        factory = { ctx ->
                            PreviewView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                scaleType = PreviewView.ScaleType.FILL_CENTER
                            }
                        },
                        update = { previewView ->
                            val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
                            cameraProviderFuture.addListener({
                                runCatching {
                                    val provider = cameraProviderFuture.get()
                                    val preview = Preview.Builder().build().also {
                                        it.surfaceProvider = previewView.surfaceProvider
                                    }
                                    val capture = ImageCapture.Builder()
                                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                        .setFlashMode(if (flashEnabled) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF)
                                        .build()
                                    imageCaptureRef = capture
                                    val selector = if (useFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                                    provider.unbindAll()
                                    cameraControlRef = provider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
                                    cameraControlRef?.cameraControl?.enableTorch(flashEnabled)
                                }
                            }, ContextCompat.getMainExecutor(context))
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    // Calm document framing boundary guide
                    if (showGuideFrame) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val padX = size.width * 0.08f
                            val padY = size.height * 0.10f
                            val w = size.width - padX * 2
                            val h = size.height - padY * 2
                            val corner = 34f
                            val stroke = Stroke(width = 5f)
                            val guideColor = Color(0xFFF7F6F2).copy(alpha = 0.85f)

                            // Subtle full frame
                            drawRect(
                                color = Color.White.copy(alpha = 0.28f),
                                topLeft = Offset(padX, padY),
                                size = androidx.compose.ui.geometry.Size(w, h),
                                style = Stroke(width = 2f)
                            )
                            // Crisp architectural L-corners
                            val corners = Path().apply {
                                moveTo(padX, padY + corner); lineTo(padX, padY); lineTo(padX + corner, padY)
                                moveTo(padX + w - corner, padY); lineTo(padX + w, padY); lineTo(padX + w, padY + corner)
                                moveTo(padX + w, padY + h - corner); lineTo(padX + w, padY + h); lineTo(padX + w - corner, padY + h)
                                moveTo(padX + corner, padY + h); lineTo(padX, padY + h); lineTo(padX, padY + h - corner)
                            }
                            drawPath(corners, color = guideColor, style = stroke)
                        }
                    }

                    // Guidance Pill
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0xAA141923),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 14.dp)
                    ) {
                        Text(
                            text = if (showGuideFrame) "Align document within frame • Auto edge crop applied" else "Manual full-frame capture",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = null, tint = Color.White, modifier = Modifier.size(44.dp))
                        Spacer(Modifier.height(12.dp))
                        Text("Camera permission enables live scanning", style = MaterialTheme.typography.titleMedium, color = Color.White)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Grant camera access to scan paper documents directly, or import existing photos from your gallery.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.78f)
                        )
                        Spacer(Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { requestCameraPermission.launch(Manifest.permission.CAMERA) },
                                modifier = Modifier.testTag("scanner_grant_camera_btn")
                            ) { Text("Allow Camera") }
                            OutlinedButton(
                                onClick = {
                                    pickPhotosLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                }
                            ) { Text("Import Photos", color = Color.White) }
                        }
                    }
                }
            }

            // Multi-Page Session Filmstrip
            if (scanPages.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(scanPages, key = { _, p -> p.id }) { idx, page ->
                        val thumb = remember(page.processedPath) { BitmapFactory.decodeFile(page.processedPath) }
                        Box(
                            modifier = Modifier
                                .size(width = 56.dp, height = 74.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                                .clickable {
                                    selectedReviewIndex = idx
                                    stage = ScannerStage.REVIEW
                                }
                        ) {
                            if (thumb != null) {
                                Image(
                                    bitmap = thumb.asImageBitmap(),
                                    contentDescription = "Scan page ${idx + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Surface(
                                color = Color(0xCC141923),
                                shape = RoundedCornerShape(4.dp),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(3.dp)
                            ) {
                                Text(
                                    "${idx + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Bottom Capture Controls
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        pickPhotosLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.testTag("scanner_import_photos_btn")
                ) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import")
                }

                // Primary Shutter Button
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    border = BorderStroke(3.dp, MaterialTheme.colorScheme.onBackground.copy(alpha = 0.2f)),
                    modifier = Modifier
                        .size(66.dp)
                        .clip(CircleShape)
                        .clickable(enabled = hasCameraPermission) {
                            val capture = imageCaptureRef ?: return@clickable
                            capture.takePicture(
                                ContextCompat.getMainExecutor(context),
                                object : ImageCapture.OnImageCapturedCallback() {
                                    override fun onCaptureSuccess(image: ImageProxy) {
                                        val bmp = imageProxyToBitmap(image)
                                        image.close()
                                        if (bmp != null) {
                                            viewModel.addCapturedScanBitmap(bmp)
                                            viewModel.postMessage("Captured page ${scanPages.size + 1}")
                                        }
                                    }

                                    override fun onError(exception: ImageCaptureException) {
                                        viewModel.postMessage(exception.localizedMessage ?: "Capture failed.", isError = true)
                                    }
                                }
                            )
                        }
                        .testTag("scanner_shutter_btn")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = "Capture document page", tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                }

                Button(
                    onClick = {
                        selectedReviewIndex = scanPages.lastIndex.coerceAtLeast(0)
                        stage = ScannerStage.REVIEW
                    },
                    enabled = scanPages.isNotEmpty(),
                    modifier = Modifier.testTag("scanner_review_btn")
                ) {
                    Text("Review (${scanPages.size})")
                }
            }
        }
    } else {
        // ---- Review, 4-Corner Perspective Crop & Enhancement Studio ----
        val activePage = scanPages.getOrNull(selectedReviewIndex) ?: scanPages.firstOrNull()
        if (activePage == null) {
            stage = ScannerStage.CAPTURE
            return
        }

        var cropMode by remember(activePage.id) { mutableStateOf(false) }
        var compareOriginal by remember(activePage.id) { mutableStateOf(false) }
        var editableQuad by remember(activePage.id, activePage.quad) { mutableStateOf(activePage.quad) }
        var brightness by remember(activePage.id, activePage.brightnessOffset) { mutableFloatStateOf(activePage.brightnessOffset) }
        var contrast by remember(activePage.id, activePage.contrastMultiplier) { mutableFloatStateOf(activePage.contrastMultiplier) }

        val previewBitmap = remember(activePage.processedPath, activePage.originalPath, compareOriginal, cropMode) {
            val path = if (compareOriginal || cropMode) activePage.originalPath else activePage.processedPath
            if (File(path).exists()) BitmapFactory.decodeFile(path) else null
        }

        Column(modifier = modifier.fillMaxSize()) {
            // Review Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { stage = ScannerStage.CAPTURE }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to camera")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Scan Studio (${selectedReviewIndex + 1}/${scanPages.size})", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (cropMode) "Drag any corner handle to adjust perspective"
                        else if (compareOriginal) "Showing ORIGINAL capture"
                        else "Mode: ${activePage.mode.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = { showExportDialog = true },
                    modifier = Modifier.testTag("scanner_save_pdf_btn")
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save PDF")
                }
            }

            // Quality check warnings (honest guidance without auto-rejecting evidence)
            val quality = activePage.quality
            if (quality != null && quality.warnings.isNotEmpty() && !cropMode) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    shape = MaterialTheme.shapes.small
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Text(
                            quality.warnings.first() + " You can keep this page or retake.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Main Scan Preview + Interactive 4-Corner Perspective Handles
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(16.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .background(Color(0xFF1A202C)),
                contentAlignment = Alignment.Center
            ) {
                if (previewBitmap != null) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Image(
                            bitmap = previewBitmap.asImageBitmap(),
                            contentDescription = "Scanned page preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (cropMode) {
                            CornerQuadOverlay(
                                quad = editableQuad,
                                onQuadChange = { editableQuad = it },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }

            // Controls Panel
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (cropMode) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { cropMode = false; editableQuad = activePage.quad }, modifier = Modifier.weight(1f)) {
                            Text("Cancel Crop")
                        }
                        Button(
                            onClick = {
                                viewModel.updateScanPage(activePage.id, quad = editableQuad)
                                cropMode = false
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Apply Perspective") }
                    }
                } else {
                    // Page action strip
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            IconButton(
                                onClick = {
                                    if (selectedReviewIndex > 0) {
                                        viewModel.moveScanPage(selectedReviewIndex, selectedReviewIndex - 1)
                                        selectedReviewIndex--
                                    }
                                },
                                enabled = selectedReviewIndex > 0
                            ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Move page earlier") }

                            IconButton(
                                onClick = {
                                    if (selectedReviewIndex < scanPages.lastIndex) {
                                        viewModel.moveScanPage(selectedReviewIndex, selectedReviewIndex + 1)
                                        selectedReviewIndex++
                                    }
                                },
                                enabled = selectedReviewIndex < scanPages.lastIndex
                            ) { Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Move page later") }

                            IconButton(onClick = { cropMode = true }) {
                                Icon(Icons.Filled.Crop, contentDescription = "Adjust 4-corner perspective crop")
                            }
                            IconButton(onClick = {
                                viewModel.updateScanPage(activePage.id, rotationDegrees = (activePage.rotationDegrees + 90) % 360)
                            }) {
                                Icon(Icons.Filled.RotateRight, contentDescription = "Rotate page 90 degrees")
                            }
                            IconButton(onClick = { compareOriginal = !compareOriginal }) {
                                Icon(
                                    Icons.Filled.Compare,
                                    contentDescription = "Compare original vs enhanced",
                                    tint = if (compareOriginal) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                            IconButton(onClick = { viewModel.deleteScanPage(activePage.id) }) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete page", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }

                    // 6 Distinct Enhancement Profiles
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        itemsIndexed(EnhancementMode.entries) { _, mode ->
                            FilterChip(
                                selected = activePage.mode == mode,
                                onClick = { viewModel.updateScanPage(activePage.id, mode = mode) },
                                label = { Text(mode.label) }
                            )
                        }
                    }

                    // Fine Brightness / Contrast adjustments
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("Bright", style = MaterialTheme.typography.labelSmall)
                        Slider(
                            value = brightness,
                            onValueChange = { brightness = it },
                            onValueChangeFinished = { viewModel.updateScanPage(activePage.id, brightnessOffset = brightness) },
                            valueRange = -35f..35f,
                            modifier = Modifier.weight(1f)
                        )
                        Text("Contrast", style = MaterialTheme.typography.labelSmall)
                        Slider(
                            value = contrast,
                            onValueChange = { contrast = it },
                            onValueChangeFinished = { viewModel.updateScanPage(activePage.id, contrastMultiplier = contrast) },
                            valueRange = 0.75f..1.45f,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }

    // Output PDF Settings Dialog
    if (showExportDialog) {
        var outName by remember { mutableStateOf("Scan_${System.currentTimeMillis() % 10000}") }
        var pageSize by remember { mutableStateOf(PageSizePreset.A4) }
        var quality by remember { mutableFloatStateOf(88f) }
        var runOcr by remember { mutableStateOf(true) }
        var ocrLang by remember { mutableStateOf(settings.defaultOcrLanguage) }

        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            title = { Text("Save Scanned PDF (${scanPages.size} pages)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = outName,
                        onValueChange = { outName = it },
                        label = { Text("Filename") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Page Size", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PageSizePreset.entries.forEach { preset ->
                            FilterChip(
                                selected = pageSize == preset,
                                onClick = { pageSize = preset },
                                label = { Text(preset.name) }
                            )
                        }
                    }
                    Text("Image Quality: ${quality.toInt()}%", style = MaterialTheme.typography.labelLarge)
                    Slider(value = quality, onValueChange = { quality = it }, valueRange = 55f..98f)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Searchable PDF (On-Device OCR)", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Embeds an invisible selectable text layer over original scans.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = runOcr, onCheckedChange = { runOcr = it })
                    }
                    if (runOcr) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OcrLanguage.entries.forEach { lang ->
                                FilterChip(
                                    selected = ocrLang == lang,
                                    onClick = { ocrLang = lang },
                                    label = { Text(lang.label) }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    showExportDialog = false
                    viewModel.saveScanSessionToPdf(
                        outputName = outName,
                        pageSize = pageSize,
                        jpegQuality = quality.toInt(),
                        runOcrForSearchablePdf = runOcr,
                        ocrLanguage = ocrLang
                    ) { onSavedPdfOpenReader() }
                }) { Text("Save PDF") }
            },
            dismissButton = { TextButton(onClick = { showExportDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun CornerQuadOverlay(
    quad: DocumentQuad,
    onQuadChange: (DocumentQuad) -> Unit,
    modifier: Modifier = Modifier
) {
    var activeHandle by remember { mutableIntStateOf(-1) }

    Canvas(
        modifier = modifier.pointerInput(quad) {
            detectDragGestures(
                onDragStart = { start ->
                    val w = size.width.coerceAtLeast(1).toFloat()
                    val h = size.height.coerceAtLeast(1).toFloat()
                    val corners = listOf(
                        Offset(quad.topLeft.x * w, quad.topLeft.y * h),
                        Offset(quad.topRight.x * w, quad.topRight.y * h),
                        Offset(quad.bottomRight.x * w, quad.bottomRight.y * h),
                        Offset(quad.bottomLeft.x * w, quad.bottomLeft.y * h)
                    )
                    activeHandle = corners.indices.minByOrNull { idx ->
                        hypot(corners[idx].x - start.x, corners[idx].y - start.y)
                    } ?: -1
                },
                onDrag = { change, _ ->
                    change.consume()
                    val w = size.width.coerceAtLeast(1).toFloat()
                    val h = size.height.coerceAtLeast(1).toFloat()
                    val nx = (change.position.x / w).coerceIn(0.01f, 0.99f)
                    val ny = (change.position.y / h).coerceIn(0.01f, 0.99f)
                    val next = when (activeHandle) {
                        0 -> quad.copy(topLeft = PointF(nx, ny))
                        1 -> quad.copy(topRight = PointF(nx, ny))
                        2 -> quad.copy(bottomRight = PointF(nx, ny))
                        3 -> quad.copy(bottomLeft = PointF(nx, ny))
                        else -> quad
                    }
                    onQuadChange(next)
                },
                onDragEnd = { activeHandle = -1 }
            )
        }
    ) {
        val w = size.width
        val h = size.height
        val p0 = Offset(quad.topLeft.x * w, quad.topLeft.y * h)
        val p1 = Offset(quad.topRight.x * w, quad.topRight.y * h)
        val p2 = Offset(quad.bottomRight.x * w, quad.bottomRight.y * h)
        val p3 = Offset(quad.bottomLeft.x * w, quad.bottomLeft.y * h)

        val poly = Path().apply {
            moveTo(p0.x, p0.y)
            lineTo(p1.x, p1.y)
            lineTo(p2.x, p2.y)
            lineTo(p3.x, p3.y)
            close()
        }
        drawPath(poly, color = Color(0xFFC84735).copy(alpha = 0.16f))
        drawPath(poly, color = Color(0xFFC84735), style = Stroke(width = 4f))

        listOf(p0, p1, p2, p3).forEach { pt ->
            drawCircle(color = Color.White, radius = 16f, center = pt)
            drawCircle(color = Color(0xFFC84735), radius = 16f, center = pt, style = Stroke(width = 4f))
        }
    }
}

private fun imageProxyToBitmap(image: ImageProxy): Bitmap? {
    return runCatching {
        val buffer: ByteBuffer = image.planes[0].buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val rot = image.imageInfo.rotationDegrees
        if (rot != 0) {
            val m = Matrix().apply { postRotate(rot.toFloat()) }
            val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
            if (rotated != raw) raw.recycle()
            rotated
        } else raw
    }.getOrNull()
}
