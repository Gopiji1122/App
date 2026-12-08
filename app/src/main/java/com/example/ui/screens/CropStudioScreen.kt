package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.ui.theme.OpticalCyan
import com.example.ui.theme.StudioAmber
import com.example.viewmodel.ScannerViewModel
import com.example.vision.DocumentQuad
import com.example.vision.NormalizedPoint
import com.example.vision.PageSizePreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun CropStudioScreen(
    viewModel: ScannerViewModel,
    documentId: Long,
    pageId: Long,
    isCopyCrop: Boolean
) {
    BackHandler { viewModel.navigateBack() }

    val scope = rememberCoroutineScope()
    var rawBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var quad by remember { mutableStateOf(DocumentQuad.defaultCentered()) }
    var selectedPageSize by remember { mutableStateOf(PageSizePreset.AUTO) }
    var rotationDegrees by remember { mutableIntStateOf(0) }
    var activeCornerIndex by remember { mutableIntStateOf(-1) } // 0..3 corners, 4..7 edge midpoints

    LaunchedEffect(pageId) {
        val page = viewModel.repository.getPage(pageId) ?: return@LaunchedEffect
        quad = page.quad()
        selectedPageSize = if (isCopyCrop) PageSizePreset.FREE_COPY else page.pageSize()
        rotationDegrees = page.rotationDegrees
        rawBitmap = withContext(Dispatchers.IO) {
            viewModel.repository.fileStorage.decodeSampledBitmap(page.rawImagePath, 1600)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = { viewModel.navigateBack() },
                modifier = Modifier.size(48.dp).testTag("crop_back_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (isCopyCrop) "Copy Crop Studio" else "Perspective Crop",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "DRAG CORNERS OR EDGES FOR PIXEL LOCK",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            IconButton(
                onClick = { rotationDegrees = (rotationDegrees + 90) % 360 },
                modifier = Modifier.size(48.dp).testTag("crop_rotate_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.RotateRight,
                    contentDescription = "Rotate 90 degrees",
                    tint = Color.White
                )
            }
        }

        // Interactive Perspective Crop Stage + Magnified Corner Loupe
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            val bmp = rawBitmap
            if (bmp != null) {
                val density = LocalDensity.current
                val maxW = with(density) { maxWidth.toPx() }
                val maxH = with(density) { maxHeight.toPx() }
                val scale = min(maxW / bmp.width.toFloat(), maxH / bmp.height.toFloat())
                val drawW = bmp.width * scale
                val drawH = bmp.height * scale
                val offsetX = (maxW - drawW) * 0.5f
                val offsetY = (maxH - drawH) * 0.5f
                val imgRect = Rect(offsetX, offsetY, offsetX + drawW, offsetY + drawH)
                val imgBitmap = remember(bmp) { bmp.asImageBitmap() }

                Box(modifier = Modifier.fillMaxSize()) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(bmp, imgRect) {
                                detectDragGestures(
                                    onDragStart = { pos ->
                                        val pts = quad.asList().map {
                                            Offset(
                                                imgRect.left + it.x * imgRect.width,
                                                imgRect.top + it.y * imgRect.height
                                            )
                                        }
                                        val midPts = (0 until 4).map { i ->
                                            val a = pts[i]
                                            val b = pts[(i + 1) % 4]
                                            Offset((a.x + b.x) * 0.5f, (a.y + b.y) * 0.5f)
                                        }
                                        val allHandles = pts + midPts
                                        val nearest = allHandles.indices.minByOrNull { i ->
                                            hypot(allHandles[i].x - pos.x, allHandles[i].y - pos.y)
                                        } ?: -1
                                        val dist = if (nearest >= 0) {
                                            hypot(allHandles[nearest].x - pos.x, allHandles[nearest].y - pos.y)
                                        } else Float.MAX_VALUE
                                        activeCornerIndex = if (dist < 110f) nearest else -1
                                    },
                                    onDragEnd = { activeCornerIndex = -1 },
                                    onDragCancel = { activeCornerIndex = -1 },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        if (activeCornerIndex < 0) return@detectDragGestures
                                        val dx = dragAmount.x / imgRect.width
                                        val dy = dragAmount.y / imgRect.height
                                        quad = when (activeCornerIndex) {
                                            0 -> quad.copy(topLeft = NormalizedPoint(quad.topLeft.x + dx, quad.topLeft.y + dy).clamped())
                                            1 -> quad.copy(topRight = NormalizedPoint(quad.topRight.x + dx, quad.topRight.y + dy).clamped())
                                            2 -> quad.copy(bottomRight = NormalizedPoint(quad.bottomRight.x + dx, quad.bottomRight.y + dy).clamped())
                                            3 -> quad.copy(bottomLeft = NormalizedPoint(quad.bottomLeft.x + dx, quad.bottomLeft.y + dy).clamped())
                                            4 -> quad.copy(
                                                topLeft = NormalizedPoint(quad.topLeft.x, quad.topLeft.y + dy).clamped(),
                                                topRight = NormalizedPoint(quad.topRight.x, quad.topRight.y + dy).clamped()
                                            )
                                            5 -> quad.copy(
                                                topRight = NormalizedPoint(quad.topRight.x + dx, quad.topRight.y).clamped(),
                                                bottomRight = NormalizedPoint(quad.bottomRight.x + dx, quad.bottomRight.y).clamped()
                                            )
                                            6 -> quad.copy(
                                                bottomRight = NormalizedPoint(quad.bottomRight.x, quad.bottomRight.y + dy).clamped(),
                                                bottomLeft = NormalizedPoint(quad.bottomLeft.x, quad.bottomLeft.y + dy).clamped()
                                            )
                                            7 -> quad.copy(
                                                topLeft = NormalizedPoint(quad.topLeft.x + dx, quad.topLeft.y).clamped(),
                                                bottomLeft = NormalizedPoint(quad.bottomLeft.x + dx, quad.bottomLeft.y).clamped()
                                            )
                                            else -> quad
                                        }
                                    }
                                )
                            }
                            .testTag("crop_interactive_canvas")
                    ) {
                        // Draw raw photo
                        drawImage(
                            image = imgBitmap,
                            dstOffset = IntOffset(imgRect.left.roundToInt(), imgRect.top.roundToInt()),
                            dstSize = IntSize(imgRect.width.roundToInt(), imgRect.height.roundToInt())
                        )

                        val p0 = Offset(imgRect.left + quad.topLeft.x * imgRect.width, imgRect.top + quad.topLeft.y * imgRect.height)
                        val p1 = Offset(imgRect.left + quad.topRight.x * imgRect.width, imgRect.top + quad.topRight.y * imgRect.height)
                        val p2 = Offset(imgRect.left + quad.bottomRight.x * imgRect.width, imgRect.top + quad.bottomRight.y * imgRect.height)
                        val p3 = Offset(imgRect.left + quad.bottomLeft.x * imgRect.width, imgRect.top + quad.bottomLeft.y * imgRect.height)

                        val poly = Path().apply {
                            moveTo(p0.x, p0.y)
                            lineTo(p1.x, p1.y)
                            lineTo(p2.x, p2.y)
                            lineTo(p3.x, p3.y)
                            close()
                        }

                        // Dark scrim outside selected crop quad
                        clipPath(poly, clipOp = ClipOp.Difference) {
                            drawRect(
                                color = Color.Black.copy(alpha = 0.62f),
                                topLeft = imgRect.topLeft,
                                size = imgRect.size
                            )
                        }

                        // Quad border
                        drawPath(poly, color = OpticalCyan, style = Stroke(width = 2.5.dp.toPx()))

                        // Edge midpoint handles
                        val pts = listOf(p0, p1, p2, p3)
                        for (i in 0 until 4) {
                            val a = pts[i]
                            val b = pts[(i + 1) % 4]
                            val mid = Offset((a.x + b.x) * 0.5f, (a.y + b.y) * 0.5f)
                            val active = activeCornerIndex == i + 4
                            drawCircle(
                                color = if (active) StudioAmber else Color.Black.copy(alpha = 0.7f),
                                radius = 9.dp.toPx(),
                                center = mid
                            )
                            drawCircle(
                                color = if (active) Color.White else OpticalCyan,
                                radius = 5.dp.toPx(),
                                center = mid
                            )
                        }

                        // 4 primary corner handles
                        pts.forEachIndexed { idx, pt ->
                            val isActive = activeCornerIndex == idx
                            drawCircle(
                                color = if (isActive) StudioAmber.copy(alpha = 0.35f) else OpticalCyan.copy(alpha = 0.25f),
                                radius = if (isActive) 22.dp.toPx() else 16.dp.toPx(),
                                center = pt
                            )
                            drawCircle(
                                color = if (isActive) StudioAmber else OpticalCyan,
                                radius = 10.dp.toPx(),
                                center = pt
                            )
                            drawCircle(color = Color.White, radius = 4.dp.toPx(), center = pt)
                        }
                    }

                    // Magnified Optical Corner Loupe when dragging any corner!
                    if (activeCornerIndex in 0..3) {
                        val cornerNorm = quad.asList()[activeCornerIndex]
                        val loupeAlign = if (cornerNorm.x < 0.5f) Alignment.TopEnd else Alignment.TopStart
                        CornerMagnifierLoupe(
                            bitmap = bmp,
                            targetPoint = cornerNorm,
                            modifier = Modifier
                                .align(loupeAlign)
                                .padding(12.dp)
                        )
                    }
                }
            }
        }

        // Page Size Aspect Ratio Presets
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(PageSizePreset.entries) { preset ->
                val selected = selectedPageSize == preset
                FilterChip(
                    selected = selected,
                    onClick = { selectedPageSize = preset },
                    label = { Text(preset.label, style = MaterialTheme.typography.labelLarge) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.primary,
                        containerColor = MaterialTheme.colorScheme.surface,
                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Bottom Controls: Auto Detect | Full Page | Apply Crop
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = {
                    scope.launch {
                        viewModel.repository.autoDetectPageQuad(pageId)?.let { (detected, size) ->
                            quad = detected
                            selectedPageSize = size
                            viewModel.showToast("Auto-detected 4 document corners")
                        }
                    }
                },
                modifier = Modifier
                    .height(50.dp)
                    .testTag("crop_auto_detect_button"),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Auto")
            }

            OutlinedButton(
                onClick = { quad = DocumentQuad.fullFrame() },
                modifier = Modifier
                    .height(50.dp)
                    .testTag("crop_full_frame_button"),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Icon(Icons.Default.CropFree, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Full")
            }

            Button(
                onClick = {
                    viewModel.applyCropUpdate(
                        documentId = documentId,
                        pageId = pageId,
                        quad = quad,
                        pageSizePreset = selectedPageSize,
                        rotationDegrees = rotationDegrees
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("crop_apply_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text("Apply Crop", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun CornerMagnifierLoupe(
    bitmap: Bitmap,
    targetPoint: NormalizedPoint,
    modifier: Modifier = Modifier
) {
    val cropBmp = remember(bitmap, targetPoint) {
        val patchRadius = (min(bitmap.width, bitmap.height) * 0.09f).roundToInt().coerceAtLeast(36)
        val cx = (targetPoint.x * bitmap.width).roundToInt().coerceIn(0, bitmap.width - 1)
        val cy = (targetPoint.y * bitmap.height).roundToInt().coerceIn(0, bitmap.height - 1)
        val left = (cx - patchRadius).coerceIn(0, (bitmap.width - 1).coerceAtLeast(0))
        val top = (cy - patchRadius).coerceIn(0, (bitmap.height - 1).coerceAtLeast(0))
        val right = (cx + patchRadius).coerceAtMost(bitmap.width)
        val bottom = (cy + patchRadius).coerceAtMost(bitmap.height)
        val w = (right - left).coerceAtLeast(1)
        val h = (bottom - top).coerceAtLeast(1)
        Bitmap.createBitmap(bitmap, left, top, w, h).asImageBitmap()
    }

    Box(
        modifier = modifier
            .size(108.dp)
            .clip(CircleShape)
            .border(2.5.dp, StudioAmber, CircleShape)
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        Image(
            bitmap = cropBmp,
            contentDescription = "Magnified corner loupe",
            modifier = Modifier.fillMaxSize()
        )
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            drawLine(OpticalCyan, Offset(cx - 18.dp.toPx(), cy), Offset(cx + 18.dp.toPx(), cy), 1.8.dp.toPx())
            drawLine(OpticalCyan, Offset(cx, cy - 18.dp.toPx()), Offset(cx, cy + 18.dp.toPx()), 1.8.dp.toPx())
            drawCircle(StudioAmber, radius = 3.dp.toPx(), center = Offset(cx, cy))
        }
    }
}
