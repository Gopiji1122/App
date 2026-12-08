package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.example.vision.CleanupStroke
import com.example.vision.EraserBrushMode
import com.example.vision.NormalizedPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun SmudgeEraserScreen(
    viewModel: ScannerViewModel,
    documentId: Long,
    pageId: Long
) {
    BackHandler { viewModel.navigateBack() }

    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    val committedStrokes = remember { mutableStateListOf<CleanupStroke>() }
    val redoStack = remember { mutableStateListOf<CleanupStroke>() }
    var activePoints by remember { mutableStateOf<List<NormalizedPoint>>(emptyList()) }
    var brushMode by remember { mutableStateOf(EraserBrushMode.SMART_PAPER_MATCH) }
    var brushRadiusNorm by remember { mutableFloatStateOf(0.032f) }
    var shadowStrength by remember { mutableFloatStateOf(0.70f) }

    LaunchedEffect(pageId) {
        val page = viewModel.repository.getPage(pageId) ?: return@LaunchedEffect
        committedStrokes.clear()
        committedStrokes.addAll(page.cleanupStrokes())
        shadowStrength = page.adjustments().shadowCleanup
        previewBitmap = withContext(Dispatchers.IO) {
            viewModel.repository.fileStorage.decodeSampledBitmap(page.processedImagePath, 1600)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header Bar with Undo / Redo / Clear
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { viewModel.navigateBack() },
                modifier = Modifier.size(48.dp).testTag("eraser_back_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Shadow & Smudge Cleanup",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "PAINT OVER STAINS, FINGERS OR SHADOWS",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            IconButton(
                enabled = committedStrokes.isNotEmpty(),
                onClick = {
                    val last = committedStrokes.removeAt(committedStrokes.lastIndex)
                    redoStack.add(last)
                },
                modifier = Modifier.size(48.dp).testTag("eraser_undo_button")
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Undo,
                    contentDescription = "Undo stroke",
                    tint = if (committedStrokes.isNotEmpty()) Color.White else Color.White.copy(alpha = 0.3f)
                )
            }

            IconButton(
                enabled = redoStack.isNotEmpty(),
                onClick = {
                    val restored = redoStack.removeAt(redoStack.lastIndex)
                    committedStrokes.add(restored)
                },
                modifier = Modifier.size(48.dp).testTag("eraser_redo_button")
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Redo,
                    contentDescription = "Redo stroke",
                    tint = if (redoStack.isNotEmpty()) Color.White else Color.White.copy(alpha = 0.3f)
                )
            }

            IconButton(
                enabled = committedStrokes.isNotEmpty(),
                onClick = {
                    committedStrokes.clear()
                    redoStack.clear()
                },
                modifier = Modifier.size(48.dp).testTag("eraser_clear_button")
            ) {
                Icon(
                    Icons.Default.DeleteSweep,
                    contentDescription = "Clear all cleanup strokes",
                    tint = if (committedStrokes.isNotEmpty()) MaterialTheme.colorScheme.error else Color.White.copy(alpha = 0.3f)
                )
            }
        }

        // Interactive Cleanup Canvas
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            val bmp = previewBitmap
            if (bmp != null) {
                val density = LocalDensity.current
                val maxW = with(density) { maxWidth.toPx() }
                val maxH = with(density) { maxHeight.toPx() }
                val scale = min(maxW / bmp.width.toFloat(), maxH / bmp.height.toFloat())
                val drawW = bmp.width * scale
                val drawH = bmp.height * scale
                val left = (maxW - drawW) * 0.5f
                val top = (maxH - drawH) * 0.5f
                val imgRect = Rect(left, top, left + drawW, top + drawH)
                val imgBmp = remember(bmp) { bmp.asImageBitmap() }

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(imgRect, brushMode, brushRadiusNorm) {
                            detectDragGestures(
                                onDragStart = { pos ->
                                    if (imgRect.contains(pos)) {
                                        val norm = NormalizedPoint(
                                            (pos.x - imgRect.left) / imgRect.width,
                                            (pos.y - imgRect.top) / imgRect.height
                                        ).clamped()
                                        activePoints = listOf(norm)
                                    }
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val pos = change.position
                                    if (imgRect.contains(pos)) {
                                        val norm = NormalizedPoint(
                                            (pos.x - imgRect.left) / imgRect.width,
                                            (pos.y - imgRect.top) / imgRect.height
                                        ).clamped()
                                        activePoints = activePoints + norm
                                    }
                                },
                                onDragEnd = {
                                    if (activePoints.isNotEmpty()) {
                                        committedStrokes.add(
                                            CleanupStroke(
                                                points = activePoints,
                                                radiusNorm = brushRadiusNorm,
                                                mode = brushMode
                                            )
                                        )
                                        redoStack.clear()
                                    }
                                    activePoints = emptyList()
                                },
                                onDragCancel = { activePoints = emptyList() }
                            )
                        }
                        .testTag("eraser_canvas")
                ) {
                    drawImage(
                        image = imgBmp,
                        dstOffset = IntOffset(imgRect.left.roundToInt(), imgRect.top.roundToInt()),
                        dstSize = IntSize(imgRect.width.roundToInt(), imgRect.height.roundToInt())
                    )

                    val minSide = min(imgRect.width, imgRect.height)

                    fun drawStrokePreview(stroke: CleanupStroke, strokeColor: Color) {
                        if (stroke.points.isEmpty()) return
                        val rPx = (stroke.radiusNorm * minSide).coerceAtLeast(6f)
                        if (stroke.points.size == 1) {
                            val pt = stroke.points.first()
                            drawCircle(
                                color = strokeColor,
                                radius = rPx,
                                center = androidx.compose.ui.geometry.Offset(
                                    imgRect.left + pt.x * imgRect.width,
                                    imgRect.top + pt.y * imgRect.height
                                )
                            )
                        } else {
                            val path = Path().apply {
                                val f = stroke.points.first()
                                moveTo(imgRect.left + f.x * imgRect.width, imgRect.top + f.y * imgRect.height)
                                for (i in 1 until stroke.points.size) {
                                    val p = stroke.points[i]
                                    lineTo(imgRect.left + p.x * imgRect.width, imgRect.top + p.y * imgRect.height)
                                }
                            }
                            drawPath(
                                path = path,
                                color = strokeColor,
                                style = Stroke(
                                    width = rPx * 2f,
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }
                    }

                    committedStrokes.forEach { st ->
                        val previewColor = if (st.mode == EraserBrushMode.PURE_WHITE) {
                            Color.White.copy(alpha = 0.88f)
                        } else {
                            OpticalCyan.copy(alpha = 0.42f)
                        }
                        drawStrokePreview(st, previewColor)
                    }

                    if (activePoints.isNotEmpty()) {
                        drawStrokePreview(
                            CleanupStroke(activePoints, brushRadiusNorm, brushMode),
                            StudioAmber.copy(alpha = 0.55f)
                        )
                    }
                }
            }
        }

        // Bottom Controls Surface
        Surface(
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EraserBrushMode.entries.forEach { mode ->
                        val selected = brushMode == mode
                        FilterChip(
                            selected = selected,
                            onClick = { brushMode = mode },
                            label = { Text(mode.label, style = MaterialTheme.typography.labelLarge) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.primary,
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Brush Size",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(106.dp)
                    )
                    Slider(
                        value = brushRadiusNorm,
                        onValueChange = { brushRadiusNorm = it },
                        valueRange = 0.012f..0.085f,
                        colors = SliderDefaults.colors(thumbColor = StudioAmber, activeTrackColor = StudioAmber),
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Auto Shadow",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(106.dp)
                    )
                    Slider(
                        value = shadowStrength,
                        onValueChange = { shadowStrength = it },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(thumbColor = OpticalCyan, activeTrackColor = OpticalCyan),
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${(shadowStrength * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = OpticalCyan,
                        modifier = Modifier.width(38.dp)
                    )
                }

                Spacer(Modifier.height(8.dp))

                Button(
                    onClick = {
                        viewModel.saveCleanupStrokes(
                            pageId = pageId,
                            strokes = committedStrokes.toList(),
                            shadowStrength = shadowStrength
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("eraser_save_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.Default.Check, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Save Cleanup (${committedStrokes.size} strokes)", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
