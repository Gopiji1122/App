package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.theme.EmeraldLock
import com.example.ui.theme.OpticalCyan
import com.example.ui.theme.StudioAmber
import com.example.viewmodel.FlashSetting
import com.example.viewmodel.LiveCameraUiState
import com.example.viewmodel.ScannerViewModel
import com.example.viewmodel.StudioRoute
import com.example.vision.CaptureMode
import com.example.vision.DocumentQuad
import com.example.vision.QuadEdgeDetector
import java.io.File
import java.util.concurrent.Executors

@Composable
fun CameraScannerScreen(
    viewModel: ScannerViewModel
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val camState by viewModel.cameraState.collectAsStateWithLifecycle()

    BackHandler { viewModel.navigateBack() }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    val galleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importGalleryPhotos(
                uris = uris,
                targetDocumentId = camState.activeDocumentId,
                openCropIfSingle = camState.captureMode == CaptureMode.COPY_CROP
            )
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    if (!hasCameraPermission) {
        CameraPermissionGate(
            onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
            onImportGallery = {
                galleryPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onClose = { viewModel.navigateBack() }
        )
        return
    }

    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var lastAutoCaptureMs by remember { mutableLongStateOf(0L) }

    DisposableEffect(Unit) {
        onDispose {
            analysisExecutor.shutdown()
        }
    }

    // Apply Flash / Torch mode updates immediately
    LaunchedEffect(camState.flashSetting, boundCamera, imageCapture) {
        val cap = imageCapture
        val cam = boundCamera
        when (camState.flashSetting) {
            FlashSetting.AUTO -> {
                cam?.cameraControl?.enableTorch(false)
                cap?.flashMode = ImageCapture.FLASH_MODE_AUTO
            }
            FlashSetting.ON -> {
                cam?.cameraControl?.enableTorch(false)
                cap?.flashMode = ImageCapture.FLASH_MODE_ON
            }
            FlashSetting.OFF -> {
                cam?.cameraControl?.enableTorch(false)
                cap?.flashMode = ImageCapture.FLASH_MODE_OFF
            }
            FlashSetting.TORCH -> {
                cap?.flashMode = ImageCapture.FLASH_MODE_OFF
                cam?.cameraControl?.enableTorch(true)
            }
        }
    }

    fun triggerShutter() {
        val cap = imageCapture ?: return
        if (camState.isCapturing) return
        viewModel.setCapturing(true)
        val outFile = viewModel.repository.fileStorage.createRawImageFile("cam")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(outFile).build()
        cap.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    viewModel.handleCapturedPhoto(outFile)
                }

                override fun onError(exception: ImageCaptureException) {
                    viewModel.setCapturing(false)
                    viewModel.showToast("Camera capture error: ${exception.message}")
                }
            }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Live CameraX PreviewView
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val previewView = PreviewView(ctx).apply {
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                }
                val providerFuture = ProcessCameraProvider.getInstance(ctx)
                providerFuture.addListener({
                    runCatching {
                        val cameraProvider = providerFuture.get()
                        val preview = Preview.Builder().build().also {
                            it.surfaceProvider = previewView.surfaceProvider
                        }
                        val capture = ImageCapture.Builder()
                            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                            .build()

                        val analysis = ImageAnalysis.Builder()
                            .setTargetResolution(Size(640, 480))
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()

                        var lastAnalyzedMs = 0L
                        analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                            val now = System.currentTimeMillis()
                            if (now - lastAnalyzedMs >= 75L) {
                                lastAnalyzedMs = now
                                try {
                                    val yPlane = imageProxy.planes[0]
                                    val buf = yPlane.buffer
                                    val bytes = ByteArray(buf.remaining())
                                    buf.get(bytes)
                                    val result = QuadEdgeDetector.detectFromYPlane(
                                        yBytes = bytes,
                                        rowStride = yPlane.rowStride,
                                        pixelStride = yPlane.pixelStride,
                                        frameWidth = imageProxy.width,
                                        frameHeight = imageProxy.height,
                                        rotationDegrees = imageProxy.imageInfo.rotationDegrees
                                    )
                                    val autoFire = viewModel.onLiveQuadDetected(result)
                                    if (autoFire && now - lastAutoCaptureMs > 2200L) {
                                        lastAutoCaptureMs = now
                                        ContextCompat.getMainExecutor(ctx).execute {
                                            triggerShutter()
                                        }
                                    }
                                } catch (_: Throwable) {
                                }
                            }
                            imageProxy.close()
                        }

                        cameraProvider.unbindAll()
                        val selector = if (cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                            CameraSelector.DEFAULT_BACK_CAMERA
                        } else {
                            CameraSelector.DEFAULT_FRONT_CAMERA
                        }
                        val camera = cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            selector,
                            preview,
                            capture,
                            analysis
                        )
                        imageCapture = capture
                        boundCamera = camera
                        cameraError = null
                    }.onFailure { err ->
                        cameraError = err.message ?: "Camera unavailable on this device"
                    }
                }, ContextCompat.getMainExecutor(ctx))
                previewView
            }
        )

        // Real-Time Document Quadrilateral & Mode Guide Overlay
        LiveQuadOverlayCanvas(
            camState = camState,
            modifier = Modifier.fillMaxSize()
        )

        // Camera unavailable fallback banner
        cameraError?.let { err ->
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Camera Stream Unavailable",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = {
                            galleryPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Import Photo to Scan")
                    }
                }
            }
        }

        // Top HUD Controls
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(
                    Color.Black.copy(alpha = 0.52f)
                )
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { viewModel.navigateBack() },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("camera_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close scanner",
                        tint = Color.White
                    )
                }

                // Live Detection Status Pill
                val statusText = when {
                    camState.captureMode == CaptureMode.ID_CARD && camState.idCardFrontFilePath == null ->
                        stringResource(R.string.id_step_front)
                    camState.captureMode == CaptureMode.ID_CARD ->
                        stringResource(R.string.id_step_back)
                    camState.stabilityProgress > 0.45f && camState.autoCaptureEnabled ->
                        stringResource(R.string.status_hold_steady)
                    camState.detectedQuad != null ->
                        "${stringResource(R.string.status_edge_locked)} · ${camState.detectedPageSize.label}"
                    else ->
                        stringResource(R.string.status_searching_edges)
                }

                val pillAccent = when {
                    camState.captureMode == CaptureMode.ID_CARD -> StudioAmber
                    camState.stabilityProgress > 0.45f -> EmeraldLock
                    camState.detectedQuad != null -> OpticalCyan
                    else -> Color.White.copy(alpha = 0.7f)
                }

                Surface(
                    color = Color.Black.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, pillAccent.copy(alpha = 0.6f))
                ) {
                    Text(
                        text = statusText.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = pillAccent,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Auto-Capture Toggle
                    Surface(
                        onClick = { viewModel.toggleAutoCapture() },
                        shape = RoundedCornerShape(14.dp),
                        color = if (camState.autoCaptureEnabled) {
                            OpticalCyan.copy(alpha = 0.22f)
                        } else {
                            Color.White.copy(alpha = 0.12f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (camState.autoCaptureEnabled) OpticalCyan else Color.White.copy(alpha = 0.3f)
                        ),
                        modifier = Modifier.testTag("camera_auto_capture_toggle")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = "Toggle auto capture",
                                tint = if (camState.autoCaptureEnabled) OpticalCyan else Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (camState.autoCaptureEnabled) "AUTO" else "MAN",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (camState.autoCaptureEnabled) OpticalCyan else Color.White
                            )
                        }
                    }

                    Spacer(Modifier.width(4.dp))

                    IconButton(
                        onClick = { viewModel.cycleFlash() },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("camera_flash_button")
                    ) {
                        val flashIcon = when (camState.flashSetting) {
                            FlashSetting.AUTO -> Icons.Default.FlashAuto
                            FlashSetting.ON -> Icons.Default.FlashOn
                            FlashSetting.OFF -> Icons.Default.FlashOff
                            FlashSetting.TORCH -> Icons.Default.FlashlightOn
                        }
                        Icon(
                            imageVector = flashIcon,
                            contentDescription = "Flash mode: ${camState.flashSetting.label}",
                            tint = if (camState.flashSetting == FlashSetting.OFF) Color.White.copy(alpha = 0.6f) else StudioAmber
                        )
                    }
                }
            }
        }

        // Bottom Studio Control Deck
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.78f))
                .navigationBarsPadding()
                .padding(top = 12.dp, bottom = 18.dp, start = 16.dp, end = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Capture Mode Selector Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                CaptureMode.entries.forEach { mode ->
                    val selected = camState.captureMode == mode
                    val accent = when (mode) {
                        CaptureMode.BOOK_SPLIT -> StudioAmber
                        CaptureMode.ID_CARD -> EmeraldLock
                        else -> OpticalCyan
                    }
                    Surface(
                        onClick = { viewModel.setCaptureMode(mode) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) accent.copy(alpha = 0.2f) else Color.Transparent,
                        border = if (selected) BorderStroke(1.dp, accent.copy(alpha = 0.7f)) else null,
                        modifier = Modifier.testTag("camera_mode_${mode.name.lowercase()}")
                    ) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) accent else Color.White.copy(alpha = 0.68f),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // Shutter Row: Gallery Import | Precision Shutter Button | Batch Review Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Gallery Import
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            galleryPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                        .padding(8.dp)
                        .testTag("camera_gallery_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.14f))
                            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PhotoLibrary,
                            contentDescription = "Import from gallery",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Gallery",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                }

                // Studio Shutter Button with Live Auto-Lock Progress Ring
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(82.dp)
                        .clip(CircleShape)
                        .clickable(enabled = !camState.isCapturing) { triggerShutter() }
                        .testTag("camera_shutter_button")
                ) {
                    val animatedProgress by animateFloatAsState(
                        targetValue = camState.stabilityProgress,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "lock_progress"
                    )
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawCircle(
                            color = Color.White.copy(alpha = 0.28f),
                            style = Stroke(width = 4.dp.toPx())
                        )
                        if (animatedProgress > 0.02f) {
                            drawArc(
                                color = EmeraldLock,
                                startAngle = -90f,
                                sweepAngle = 360f * animatedProgress,
                                useCenter = false,
                                style = Stroke(width = 4.5.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(
                                if (camState.isCapturing) OpticalCyan.copy(alpha = 0.5f) else Color.White
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .border(2.dp, Color.Black.copy(alpha = 0.18f), CircleShape)
                        )
                    }
                }

                // Batch Counter / Review Pill
                val docId = camState.activeDocumentId
                if (docId != null && camState.sessionPageCount > 0) {
                    Surface(
                        onClick = {
                            viewModel.navigateTo(
                                StudioRoute.DocumentStudio(
                                    documentId = docId,
                                    initialPageIndex = (camState.sessionPageCount - 1).coerceAtLeast(0)
                                )
                            )
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = OpticalCyan,
                        modifier = Modifier.testTag("camera_review_batch_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val thumb = camState.lastCapturedThumbnailPath?.let { File(it) }?.takeIf { it.exists() }
                            if (thumb != null) {
                                AsyncImage(
                                    model = thumb,
                                    contentDescription = "Latest scanned page",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(
                                text = "${camState.sessionPageCount}",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = "Review scanned pages",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                } else {
                    Spacer(Modifier.width(64.dp))
                }
            }
        }
    }
}

@Composable
private fun LiveQuadOverlayCanvas(
    camState: LiveCameraUiState,
    modifier: Modifier = Modifier
) {
    val quad = camState.detectedQuad
    val animSpec = spring<Float>(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.85f)

    val tlX by animateFloatAsState(quad?.topLeft?.x ?: 0.12f, animSpec, label = "tlX")
    val tlY by animateFloatAsState(quad?.topLeft?.y ?: 0.16f, animSpec, label = "tlY")
    val trX by animateFloatAsState(quad?.topRight?.x ?: 0.88f, animSpec, label = "trX")
    val trY by animateFloatAsState(quad?.topRight?.y ?: 0.16f, animSpec, label = "trY")
    val brX by animateFloatAsState(quad?.bottomRight?.x ?: 0.88f, animSpec, label = "brX")
    val brY by animateFloatAsState(quad?.bottomRight?.y ?: 0.80f, animSpec, label = "brY")
    val blX by animateFloatAsState(quad?.bottomLeft?.x ?: 0.12f, animSpec, label = "blX")
    val blY by animateFloatAsState(quad?.bottomLeft?.y ?: 0.80f, animSpec, label = "blY")

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        // Mode-specific optical framing guide
        when (camState.captureMode) {
            CaptureMode.ID_CARD -> {
                val cardW = w * 0.82f
                val cardH = cardW / (85.6f / 53.98f)
                val left = (w - cardW) * 0.5f
                val top = (h - cardH) * 0.48f
                drawRoundRect(
                    color = StudioAmber.copy(alpha = 0.10f),
                    topLeft = Offset(left, top),
                    size = androidx.compose.ui.geometry.Size(cardW, cardH),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(16.dp.toPx())
                )
                drawRoundRect(
                    color = StudioAmber,
                    topLeft = Offset(left, top),
                    size = androidx.compose.ui.geometry.Size(cardW, cardH),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(16.dp.toPx()),
                    style = Stroke(
                        width = 2.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f))
                    )
                )
            }

            CaptureMode.BOOK_SPLIT -> {
                val splitX = w * camState.bookSplitRatio
                drawLine(
                    color = StudioAmber,
                    start = Offset(splitX, h * 0.12f),
                    end = Offset(splitX, h * 0.80f),
                    strokeWidth = 2.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 12f))
                )
            }

            CaptureMode.COPY_CROP -> {
                // Rule-of-thirds drafting grid
                val gridColor = Color.White.copy(alpha = 0.16f)
                for (i in 1..2) {
                    drawLine(gridColor, Offset(w * i / 3f, h * 0.12f), Offset(w * i / 3f, h * 0.82f), 1.dp.toPx())
                    drawLine(gridColor, Offset(0f, h * (0.12f + 0.70f * i / 3f)), Offset(w, h * (0.12f + 0.70f * i / 3f)), 1.dp.toPx())
                }
            }

            CaptureMode.DOCUMENT -> Unit
        }

        // Real-Time Detected Document Quadrilateral
        if (quad != null) {
            val p0 = Offset(tlX * w, tlY * h)
            val p1 = Offset(trX * w, trY * h)
            val p2 = Offset(brX * w, brY * h)
            val p3 = Offset(blX * w, blY * h)

            val quadPath = Path().apply {
                moveTo(p0.x, p0.y)
                lineTo(p1.x, p1.y)
                lineTo(p2.x, p2.y)
                lineTo(p3.x, p3.y)
                close()
            }

            val lineColor = if (camState.stabilityProgress > 0.45f) EmeraldLock else OpticalCyan
            drawPath(quadPath, color = lineColor.copy(alpha = 0.14f))
            drawPath(quadPath, color = lineColor, style = Stroke(width = 3.dp.toPx()))

            // Precision corner reticles
            listOf(p0, p1, p2, p3).forEach { pt ->
                drawCircle(color = Color.Black.copy(alpha = 0.55f), radius = 10.dp.toPx(), center = pt)
                drawCircle(color = lineColor, radius = 6.dp.toPx(), center = pt)
                drawCircle(color = Color.White, radius = 2.5.dp.toPx(), center = pt)
            }
        }
    }
}

@Composable
private fun CameraPermissionGate(
    onRequestPermission: () -> Unit,
    onImportGallery: () -> Unit,
    onClose: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp)
    ) {
        IconButton(
            onClick = onClose,
            modifier = Modifier.align(Alignment.TopStart)
        ) {
            Icon(Icons.Default.Close, contentDescription = "Back", tint = MaterialTheme.colorScheme.onBackground)
        }

        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.CameraAlt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp)
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = stringResource(R.string.camera_permission_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.camera_permission_rationale),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = onRequestPermission,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("grant_camera_permission_button"),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text(stringResource(R.string.camera_permission_grant), fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = onImportGallery,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("permission_gate_import_button"),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.camera_permission_import_fallback))
            }
        }
    }
}
