package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.ScannedPageEntity
import com.example.ui.theme.OpticalCyan
import com.example.ui.theme.StudioAmber
import com.example.viewmodel.ScannerViewModel
import com.example.viewmodel.StudioRoute
import com.example.vision.CaptureMode
import com.example.vision.ColorFilterMode
import com.example.vision.PageAdjustments
import java.io.File
import kotlin.math.roundToInt

private enum class StudioPanelTab {
    COLOR, TUNE, PAGES
}

@Composable
fun DocumentStudioScreen(
    viewModel: ScannerViewModel,
    documentId: Long,
    initialPageIndex: Int
) {
    BackHandler { viewModel.navigateBack() }

    val docWithPages by remember(documentId) {
        viewModel.repository.observeDocument(documentId)
    }.collectAsStateWithLifecycle(initialValue = null)

    val pages = remember(docWithPages) { docWithPages?.orderedPages() ?: emptyList() }
    var currentIndex by remember(documentId) { mutableIntStateOf(initialPageIndex) }

    LaunchedEffect(pages.size) {
        if (pages.isNotEmpty() && currentIndex >= pages.size) {
            currentIndex = pages.lastIndex
        }
    }

    val activePage: ScannedPageEntity? = pages.getOrNull(currentIndex)
    var activeTab by remember { mutableStateOf(StudioPanelTab.COLOR) }
    var compareOriginal by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }

    // Fine-tune local sliders synced to active page
    var brightness by remember(activePage?.id, activePage?.adjustmentsSerialized) {
        mutableFloatStateOf(activePage?.adjustments()?.brightness ?: 0f)
    }
    var contrast by remember(activePage?.id, activePage?.adjustmentsSerialized) {
        mutableFloatStateOf(activePage?.adjustments()?.contrast ?: 0f)
    }
    var sharpness by remember(activePage?.id, activePage?.adjustmentsSerialized) {
        mutableFloatStateOf(activePage?.adjustments()?.sharpness ?: 0.35f)
    }
    var shadowCleanup by remember(activePage?.id, activePage?.adjustmentsSerialized) {
        mutableFloatStateOf(activePage?.adjustments()?.shadowCleanup ?: 0.70f)
    }

    val galleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 15)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importGalleryPhotos(uris, targetDocumentId = documentId)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { viewModel.navigateBack() },
                modifier = Modifier.size(48.dp).testTag("studio_back_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { showRenameDialog = true }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = docWithPages?.document?.title ?: "PDF Scan",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Rename",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                }
                if (activePage != null) {
                    Text(
                        text = "PAGE ${currentIndex + 1}/${pages.size} · ${activePage.paperProfile().displayName.uppercase()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }

            Button(
                onClick = { viewModel.navigateTo(StudioRoute.PdfExport(documentId)) },
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .height(44.dp)
                    .padding(end = 6.dp)
                    .testTag("studio_export_pdf_button")
            ) {
                Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Save PDF", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }

        // Main Document Preview Stage
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            if (activePage != null) {
                val displayPath = if (compareOriginal) activePage.rawImagePath else activePage.processedImagePath
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shadowElevation = 8.dp,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(Modifier.fillMaxSize()) {
                        AsyncImage(
                            model = File(displayPath),
                            contentDescription = "Scanned page ${currentIndex + 1}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(8.dp)
                        )

                        // Active Filter / Compare Badge
                        Surface(
                            color = Color.Black.copy(alpha = 0.72f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (compareOriginal) StudioAmber else OpticalCyan.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp)
                        ) {
                            Text(
                                text = if (compareOriginal) {
                                    "ORIGINAL RAW CAPTURE"
                                } else {
                                    "${activePage.filter().label.uppercase()} · ${activePage.pageSize().label.uppercase()}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (compareOriginal) StudioAmber else OpticalCyan,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }

                        // Press & Hold Compare Original Button
                        Surface(
                            color = Color.Black.copy(alpha = 0.72f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(10.dp)
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onPress = {
                                            compareOriginal = true
                                            tryAwaitRelease()
                                            compareOriginal = false
                                        }
                                    )
                                }
                                .testTag("studio_compare_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Compare,
                                    contentDescription = "Hold to compare with original",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Hold Original",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White
                                )
                            }
                        }

                        // Page Nav Arrows when multi-page
                        if (pages.size > 1) {
                            if (currentIndex > 0) {
                                IconButton(
                                    onClick = { currentIndex-- },
                                    modifier = Modifier
                                        .align(Alignment.CenterStart)
                                        .padding(4.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color.Black.copy(alpha = 0.5f))
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                        contentDescription = "Previous page",
                                        tint = Color.White
                                    )
                                }
                            }
                            if (currentIndex < pages.lastIndex) {
                                IconButton(
                                    onClick = { currentIndex++ },
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        .padding(4.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color.Black.copy(alpha = 0.5f))
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = "Next page",
                                        tint = Color.White
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Dynamic Bottom Tool Panel
        if (activePage != null) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(top = 12.dp, bottom = 10.dp)) {
                    when (activeTab) {
                        StudioPanelTab.COLOR -> {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(ColorFilterMode.entries) { mode ->
                                    val selected = activePage.filter() == mode
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            viewModel.applyColorAndAdjustments(
                                                pageId = activePage.id,
                                                filterMode = mode
                                            )
                                        },
                                        modifier = Modifier.testTag("filter_chip_${mode.name.lowercase()}"),
                                        label = {
                                            Text(mode.label, style = MaterialTheme.typography.labelLarge)
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                            selectedLabelColor = MaterialTheme.colorScheme.primary,
                                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    )
                                }
                            }
                        }

                        StudioPanelTab.TUNE -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                            ) {
                                StudioTuningSlider(
                                    label = "Shadow Cleanup",
                                    valueText = "${(shadowCleanup * 100).roundToInt()}%",
                                    value = shadowCleanup,
                                    range = 0f..1f,
                                    onValueChange = { shadowCleanup = it }
                                )
                                StudioTuningSlider(
                                    label = "Brightness",
                                    valueText = "${(brightness * 100).roundToInt()}",
                                    value = brightness,
                                    range = -0.35f..0.35f,
                                    onValueChange = { brightness = it }
                                )
                                StudioTuningSlider(
                                    label = "Contrast",
                                    valueText = "${(contrast * 100).roundToInt()}",
                                    value = contrast,
                                    range = -0.35f..0.5f,
                                    onValueChange = { contrast = it }
                                )
                                StudioTuningSlider(
                                    label = "Text Sharpness",
                                    valueText = "${(sharpness * 100).roundToInt()}%",
                                    value = sharpness,
                                    range = 0f..1f,
                                    onValueChange = { sharpness = it }
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(onClick = {
                                        val defaults = PageAdjustments()
                                        brightness = defaults.brightness
                                        contrast = defaults.contrast
                                        sharpness = defaults.sharpness
                                        shadowCleanup = defaults.shadowCleanup
                                        viewModel.applyColorAndAdjustments(activePage.id, adjustments = defaults)
                                    }) {
                                        Text("Reset")
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Button(
                                        onClick = {
                                            viewModel.applyColorAndAdjustments(
                                                pageId = activePage.id,
                                                adjustments = PageAdjustments(
                                                    brightness = brightness,
                                                    contrast = contrast,
                                                    sharpness = sharpness,
                                                    shadowCleanup = shadowCleanup
                                                )
                                            )
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.testTag("tune_apply_button")
                                    ) {
                                        Text("Apply Tune")
                                    }
                                }
                            }
                        }

                        StudioPanelTab.PAGES -> {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                // Page filmstrip with reorder & duplicate/delete
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    itemsIndexed(pages, key = { _, p -> p.id }) { idx, page ->
                                        val selected = idx == currentIndex
                                        Box(
                                            modifier = Modifier
                                                .size(width = 62.dp, height = 82.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .border(
                                                    width = if (selected) 2.dp else 1.dp,
                                                    color = if (selected) OpticalCyan else MaterialTheme.colorScheme.outlineVariant,
                                                    shape = RoundedCornerShape(10.dp)
                                                )
                                                .clickable { currentIndex = idx }
                                        ) {
                                            AsyncImage(
                                                model = File(page.processedImagePath),
                                                contentDescription = "Page ${idx + 1}",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                            Surface(
                                                color = Color.Black.copy(alpha = 0.72f),
                                                shape = RoundedCornerShape(4.dp),
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .padding(4.dp)
                                            ) {
                                                Text(
                                                    text = "${idx + 1}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (selected) OpticalCyan else Color.White,
                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(Modifier.height(10.dp))

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceEvenly
                                ) {
                                    CompactPageAction(
                                        icon = Icons.Default.AddAPhoto,
                                        label = "Add Scan",
                                        onClick = {
                                            viewModel.navigateTo(
                                                StudioRoute.Camera(
                                                    targetDocumentId = documentId,
                                                    initialMode = CaptureMode.DOCUMENT
                                                )
                                            )
                                        }
                                    )
                                    CompactPageAction(
                                        icon = Icons.Default.PhotoLibrary,
                                        label = "Import",
                                        onClick = {
                                            galleryPicker.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        }
                                    )
                                    CompactPageAction(
                                        icon = Icons.AutoMirrored.Filled.CompareArrows,
                                        label = "Move Left",
                                        enabled = currentIndex > 0,
                                        onClick = {
                                            viewModel.movePage(documentId, currentIndex, currentIndex - 1)
                                            currentIndex = (currentIndex - 1).coerceAtLeast(0)
                                        }
                                    )
                                    CompactPageAction(
                                        icon = Icons.Default.ContentCopy,
                                        label = "Duplicate",
                                        onClick = { viewModel.duplicatePage(activePage.id) }
                                    )
                                    CompactPageAction(
                                        icon = Icons.Default.DeleteOutline,
                                        label = "Delete",
                                        tint = MaterialTheme.colorScheme.error,
                                        onClick = { viewModel.deletePage(activePage.id) }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    // Bottom 6-Tool Adobe-Class Action Dock
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        StudioToolButton(
                            icon = Icons.Default.AutoFixHigh,
                            label = "Color",
                            selected = activeTab == StudioPanelTab.COLOR,
                            testTag = "tool_color",
                            onClick = { activeTab = StudioPanelTab.COLOR }
                        )
                        StudioToolButton(
                            icon = Icons.Default.Crop,
                            label = "Crop",
                            selected = false,
                            testTag = "tool_crop",
                            onClick = {
                                viewModel.navigateTo(
                                    StudioRoute.CropStudio(documentId, activePage.id, isCopyCrop = false)
                                )
                            }
                        )
                        StudioToolButton(
                            icon = Icons.Default.CleaningServices,
                            label = "Cleanup",
                            selected = false,
                            testTag = "tool_cleanup",
                            onClick = {
                                viewModel.navigateTo(StudioRoute.SmudgeEraser(documentId, activePage.id))
                            }
                        )
                        StudioToolButton(
                            icon = Icons.Default.Tune,
                            label = "Tune",
                            selected = activeTab == StudioPanelTab.TUNE,
                            testTag = "tool_tune",
                            onClick = { activeTab = StudioPanelTab.TUNE }
                        )
                        StudioToolButton(
                            icon = Icons.AutoMirrored.Filled.RotateRight,
                            label = "Rotate",
                            selected = false,
                            testTag = "tool_rotate",
                            onClick = {
                                viewModel.applyColorAndAdjustments(activePage.id, rotationDelta = 90)
                            }
                        )
                        StudioToolButton(
                            icon = Icons.Default.ContentCopy,
                            label = "Pages",
                            selected = activeTab == StudioPanelTab.PAGES,
                            testTag = "tool_pages",
                            onClick = { activeTab = StudioPanelTab.PAGES }
                        )
                    }
                }
            }
        }
    }

    if (showRenameDialog && docWithPages != null) {
        var titleText by remember(docWithPages!!.document.title) {
            mutableStateOf(docWithPages!!.document.title)
        }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Rename Document") },
            text = {
                OutlinedTextField(
                    value = titleText,
                    onValueChange = { titleText = it },
                    singleLine = true,
                    label = { Text("Title") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.renameDocument(documentId, titleText)
                    showRenameDialog = false
                }) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun StudioToolButton(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val tint = if (selected) OpticalCyan else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag(testTag)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(3.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = tint)
    }
}

@Composable
private fun CompactPageAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    val effectiveTint = if (enabled) tint else tint.copy(alpha = 0.35f)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = effectiveTint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(3.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = effectiveTint)
    }
}

@Composable
private fun StudioTuningSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(106.dp)
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = OpticalCyan,
                activeTrackColor = OpticalCyan
            ),
            modifier = Modifier.weight(1f)
        )
        Text(
            text = valueText,
            style = MaterialTheme.typography.labelSmall,
            color = OpticalCyan,
            modifier = Modifier.width(42.dp)
        )
    }
}
