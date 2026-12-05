package com.offlinepdf.studio.feature.tools

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.BrandingWatermark
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.offlinepdf.studio.core.imageprocessing.ExportPageSize
import com.offlinepdf.studio.core.pdf.PdfCompressPreset
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Checkbox
import com.offlinepdf.studio.core.pdf.SignatureTrustStatus
import kotlinx.coroutines.delay

private val ToolAccentBlue = Color(0xFF1A73E8)

@Composable
fun ToolsScreen(
    onOpenDocument: (String) -> Unit = {},
    onOpenEditor: (String) -> Unit = {},
    initialToolName: String? = null,
    initialPdfUri: String? = null,
    onBack: (() -> Unit)? = null,
    viewModel: ToolsViewModel = hiltViewModel()
) {
    LaunchedEffect(initialToolName, initialPdfUri) {
        val parsed = initialToolName?.let { name -> PdfToolType.entries.firstOrNull { it.name == name } }
        if (parsed != null) viewModel.openTool(parsed, preloadPdfUri = initialPdfUri)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var toastMessage by remember { mutableStateOf<String?>(null) }
    var toastIsError by remember { mutableStateOf(false) }

    LaunchedEffect(state.statusMessage, state.errorMessage) {
        val err = state.errorMessage
        val msg = err ?: state.statusMessage ?: return@LaunchedEffect
        toastIsError = err != null
        toastMessage = msg
        viewModel.clearMessages()
        delay(if (err != null) 2200L else 1500L)
        if (toastMessage == msg) toastMessage = null
    }

    BackHandler(enabled = state.activeTool != null) {
        viewModel.closeTool()
    }

    // SAF Pickers & Savers
    val pickMultiPdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> if (uris.isNotEmpty()) viewModel.addMergePdfs(uris) }

    val pickSinglePdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.selectSinglePdf(uri) }

    val pickImagesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(50)
    ) { uris -> if (uris.isNotEmpty()) viewModel.addGalleryImages(uris) }

    val savePdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri -> if (uri != null) viewModel.executeActiveToolToUri(uri) }

    val saveZipLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> if (uri != null) viewModel.executeActiveToolToUri(uri) }

    val savePngLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("image/png")
    ) { uri -> if (uri != null) viewModel.executeActiveToolToUri(uri) }

    val saveJpgLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("image/jpeg")
    ) { uri -> if (uri != null) viewModel.executeActiveToolToUri(uri) }

    val pickCertLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.importTrustedCaCert(uri) }

    val saveTxtLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            if (state.activeTool == PdfToolType.PDF_TO_TEXT) viewModel.executeActiveToolToUri(uri)
            else viewModel.exportOcrTextToUri(uri)
        }
    }

    fun launchSaveForActiveTool() {
        val name = viewModel.suggestedOutputFileName()
        when (viewModel.suggestedOutputMimeType()) {
            "application/zip" -> saveZipLauncher.launch(name)
            "image/png" -> savePngLauncher.launch(name)
            "image/jpeg" -> saveJpgLauncher.launch(name)
            "text/plain" -> saveTxtLauncher.launch(name)
            else -> savePdfLauncher.launch(name)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (state.activeTool == null) {
            ToolsHubGrid(onSelectTool = viewModel::openTool, onBack = onBack)
        } else {
            ActiveToolWorkspace(
                state = state,
                viewModel = viewModel,
                onPickSinglePdf = { pickSinglePdfLauncher.launch(arrayOf("application/pdf")) },
                onPickMultiPdfs = { pickMultiPdfLauncher.launch(arrayOf("application/pdf")) },
                onPickImages = {
                    pickImagesLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onSaveOutput = ::launchSaveForActiveTool,
                onSaveOcrTxt = {
                    val base = state.selectedPdf?.displayName?.removeSuffix(".pdf") ?: "ocr_text"
                    saveTxtLauncher.launch("${base}_ocr.txt")
                },
                onCopyOcrText = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("OCR Text", state.ocrExtractedText))
                },
                onCopyPlainText = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("PDF Text", state.extractedPlainText))
                },
                onImportCaCert = { pickCertLauncher.launch(arrayOf("*/*")) },
                onOpenDocument = onOpenDocument,
                onOpenEditor = onOpenEditor
            )
        }

        if (state.isBusy) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.5f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                        Text(state.busyMessage.ifBlank { "Working..." }, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        // Non-blocking compact top floating toast pill
        AnimatedVisibility(
            visible = toastMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 12.dp, start = 20.dp, end = 20.dp)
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
}

@Composable
private fun ToolsHubGrid(onSelectTool: (PdfToolType) -> Unit, onBack: (() -> Unit)? = null) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                }
            }
            Column(modifier = Modifier.padding(horizontal = 8.dp)) {
                Text("PDF Toolkit", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "100% offline tools powered by MuPDF & Tesseract. Originals are never overwritten.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(PdfToolType.entries.size) { idx ->
                val tool = PdfToolType.entries[idx]
                Card(
                    onClick = { onSelectTool(tool) },
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = toolColor(tool).copy(alpha = 0.16f)
                            ) {
                                Icon(
                                    imageVector = toolIcon(tool),
                                    contentDescription = null,
                                    tint = toolColor(tool),
                                    modifier = Modifier.padding(8.dp).size(22.dp)
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Text(
                                    tool.badge,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            tool.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            tool.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveToolWorkspace(
    state: ToolsUiState,
    viewModel: ToolsViewModel,
    onPickSinglePdf: () -> Unit,
    onPickMultiPdfs: () -> Unit,
    onPickImages: () -> Unit,
    onSaveOutput: () -> Unit,
    onSaveOcrTxt: () -> Unit,
    onCopyOcrText: () -> Unit,
    onCopyPlainText: () -> Unit,
    onImportCaCert: () -> Unit,
    onOpenDocument: (String) -> Unit,
    onOpenEditor: (String) -> Unit
) {
    val tool = state.activeTool ?: return
    Column(modifier = Modifier.fillMaxSize()) {
        // Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = viewModel::closeTool) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(tool.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(tool.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }

        // Result Banner (when an output was just created)
        if (state.lastOutputSummary != null) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1B5E20).copy(alpha = 0.14f)),
                shape = RoundedCornerShape(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = Color(0xFF2E7D32))
                        Text(state.lastOutputSummary, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    }
                    if (state.lastOutputIsPdf && state.lastOutputUri != null) {
                        TextButton(onClick = { onOpenDocument(state.lastOutputUri) }) {
                            Text("Open", maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // Workspace Body
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (tool) {
                PdfToolType.MERGE -> MergeWorkspace(state, viewModel, onPickMultiPdfs, onSaveOutput)
                PdfToolType.SPLIT -> SplitWorkspace(state, viewModel, onPickSinglePdf, onSaveOutput)
                PdfToolType.ORGANIZE -> OrganizeWorkspace(state, viewModel, onPickSinglePdf, onSaveOutput)
                PdfToolType.COMPRESS -> CompressWorkspace(state, viewModel, onPickSinglePdf, onSaveOutput)
                PdfToolType.PROTECT -> ProtectWorkspace(state, viewModel, onPickSinglePdf, onSaveOutput)
                PdfToolType.UNLOCK -> UnlockWorkspace(state, viewModel, onPickSinglePdf, onSaveOutput)
                PdfToolType.WATERMARK -> WatermarkWorkspace(state, viewModel, onPickSinglePdf, onSaveOutput)
                PdfToolType.PDF_TO_IMAGES -> PdfToImagesWorkspace(state, viewModel, onPickSinglePdf, onSaveOutput)
                PdfToolType.IMAGES_TO_PDF -> ImagesToPdfWorkspace(state, viewModel, onPickImages, onOpenEditor, onSaveOutput)
                PdfToolType.OCR_PDF -> OcrWorkspace(state, viewModel, onPickSinglePdf, onCopyOcrText, onSaveOcrTxt, onSaveOutput)
                PdfToolType.VERIFY_SIGNATURE -> VerifySignatureWorkspace(state, viewModel, onPickSinglePdf, onImportCaCert)
                PdfToolType.PDF_TO_TEXT -> PdfToTextWorkspace(state, onPickSinglePdf, onCopyPlainText, onSaveOutput)
                PdfToolType.PAGE_NUMBERS -> PageNumbersWorkspace(state, viewModel, onPickSinglePdf, onSaveOutput)
                PdfToolType.METADATA -> MetadataWorkspace(state, viewModel, onPickSinglePdf, onSaveOutput)
            }
        }
    }
}

@Composable
private fun SelectedPdfPickerCard(
    selected: PickedPdfFile?,
    onPick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, tint = Color(0xFFD32F2F))
                Column {
                    Text(
                        selected?.displayName ?: "No PDF selected",
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        if (selected != null) {
                            if (selected.pageCount > 0) "${selected.pageCount} pages" else "Password-protected PDF"
                        } else "Tap Choose to select a PDF file",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            OutlinedButton(
                onClick = onPick,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(if (selected == null) "Choose" else "Change", maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun MergeWorkspace(
    state: ToolsUiState,
    viewModel: ToolsViewModel,
    onPickMultiPdfs: () -> Unit,
    onSaveOutput: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("${state.mergeFiles.size} PDF(s) queued", style = MaterialTheme.typography.titleSmall)
            OutlinedButton(onClick = onPickMultiPdfs) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add PDFs", maxLines = 1, softWrap = false)
            }
        }
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(state.mergeFiles, key = { _, f -> f.id }) { idx, file ->
                Card(shape = RoundedCornerShape(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${idx + 1}.", fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(file.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                            Text("${file.pageCount} pages", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { viewModel.moveMergeFile(idx, -1) }, enabled = idx > 0, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Outlined.ArrowUpward, contentDescription = "Move Up", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { viewModel.moveMergeFile(idx, 1) }, enabled = idx < state.mergeFiles.lastIndex, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Outlined.ArrowDownward, contentDescription = "Move Down", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { viewModel.removeMergeFile(file.id) }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Remove", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
        Button(
            onClick = onSaveOutput,
            enabled = state.mergeFiles.size >= 2,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ToolAccentBlue)
        ) {
            Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Merge & Save PDF", maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun SplitWorkspace(
    state: ToolsUiState,
    viewModel: ToolsViewModel,
    onPickSinglePdf: () -> Unit,
    onSaveOutput: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SelectedPdfPickerCard(state.selectedPdf, onPickSinglePdf)
        if (state.selectedPdf != null) {
            val total = state.selectedPdf.pageCount
            OutlinedTextField(
                value = state.splitRangeText,
                onValueChange = viewModel::updateSplitRange,
                label = { Text("Pages to extract (e.g. 1-3, 5, 8-10)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val half = (total / 2).coerceAtLeast(1)
                FilterChip(selected = false, onClick = { viewModel.updateSplitRange("1-$half") }, label = { Text("First Half", maxLines = 1, softWrap = false) })
                if (total > 1) {
                    FilterChip(selected = false, onClick = { viewModel.updateSplitRange("${half + 1}-$total") }, label = { Text("Second Half", maxLines = 1, softWrap = false) })
                    FilterChip(selected = false, onClick = { viewModel.updateSplitRange((1..total step 2).joinToString(",")) }, label = { Text("Odd Pages", maxLines = 1, softWrap = false) })
                    FilterChip(selected = false, onClick = { viewModel.updateSplitRange((2..total step 2).joinToString(",")) }, label = { Text("Even Pages", maxLines = 1, softWrap = false) })
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Button(
            onClick = onSaveOutput,
            enabled = state.selectedPdf != null && state.splitRangeText.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ToolAccentBlue)
        ) {
            Text("Extract & Save PDF", maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun OrganizeWorkspace(
    state: ToolsUiState,
    viewModel: ToolsViewModel,
    onPickSinglePdf: () -> Unit,
    onSaveOutput: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SelectedPdfPickerCard(state.selectedPdf, onPickSinglePdf)
        if (state.organizerPages.isNotEmpty()) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                itemsIndexed(state.organizerPages, key = { _, item -> item.id }) { idx, item ->
                    Card(shape = RoundedCornerShape(12.dp)) {
                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(0.75f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.White),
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
                                    color = Color.Black.copy(alpha = 0.7f),
                                    modifier = Modifier.align(Alignment.TopStart).padding(4.dp)
                                ) {
                                    Text(
                                        "${idx + 1}",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = { viewModel.moveOrganizerPage(idx, -1) }, enabled = idx > 0, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Outlined.ArrowUpward, contentDescription = "Move Earlier", modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = { viewModel.moveOrganizerPage(idx, 1) }, enabled = idx < state.organizerPages.lastIndex, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Outlined.ArrowDownward, contentDescription = "Move Later", modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = { viewModel.rotateOrganizerPage(item.id) }, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Outlined.RotateRight, contentDescription = "Rotate 90", modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = { viewModel.duplicateOrganizerPage(idx) }, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Duplicate", modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = { viewModel.deleteOrganizerPage(item.id) }, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Outlined.Delete, contentDescription = "Delete", tint = Color(0xFFD32F2F), modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
        }
        Button(
            onClick = onSaveOutput,
            enabled = state.organizerPages.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ToolAccentBlue)
        ) {
            Text("Save Organized PDF (${state.organizerPages.size} pages)", maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun CompressWorkspace(
    state: ToolsUiState,
    viewModel: ToolsViewModel,
    onPickSinglePdf: () -> Unit,
    onSaveOutput: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SelectedPdfPickerCard(state.selectedPdf, onPickSinglePdf)
        Text("Compression Level", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        PdfCompressPreset.entries.forEach { preset ->
            val selected = state.compressPreset == preset
            Card(
                onClick = { viewModel.setCompressPreset(preset) },
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (selected) ToolAccentBlue.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                )
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(preset.label, fontWeight = FontWeight.SemiBold)
                    Text(preset.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Button(
            onClick = onSaveOutput,
            enabled = state.selectedPdf != null,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ToolAccentBlue)
        ) {
            Text("Compress & Save PDF", maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun ProtectWorkspace(
    state: ToolsUiState,
    viewModel: ToolsViewModel,
    onPickSinglePdf: () -> Unit,
    onSaveOutput: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SelectedPdfPickerCard(state.selectedPdf, onPickSinglePdf)
        OutlinedTextField(
            value = state.userPassword,
            onValueChange = viewModel::updateUserPassword,
            label = { Text("Open Password (AES-256)") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = state.ownerPassword,
            onValueChange = viewModel::updateOwnerPassword,
            label = { Text("Owner Password (optional)") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.weight(1f))
        Button(
            onClick = onSaveOutput,
            enabled = state.selectedPdf != null && state.userPassword.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ToolAccentBlue)
        ) {
            Text("Encrypt & Save PDF", maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun UnlockWorkspace(
    state: ToolsUiState,
    viewModel: ToolsViewModel,
    onPickSinglePdf: () -> Unit,
    onSaveOutput: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SelectedPdfPickerCard(state.selectedPdf, onPickSinglePdf)
        OutlinedTextField(
            value = state.unlockPassword,
            onValueChange = viewModel::updateUnlockPassword,
            label = { Text("Current PDF Password") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.weight(1f))
        Button(
            onClick = onSaveOutput,
            enabled = state.selectedPdf != null && state.unlockPassword.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ToolAccentBlue)
        ) {
            Text("Unlock & Save Copy", maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun WatermarkWorkspace(
    state: ToolsUiState,
    viewModel: ToolsViewModel,
    onPickSinglePdf: () -> Unit,
    onSaveOutput: () -> Unit
) {
    val swatches = listOf(
        android.graphics.Color.parseColor("#D32F2F"),
        android.graphics.Color.parseColor("#1976D2"),
        android.graphics.Color.parseColor("#424242"),
        android.graphics.Color.parseColor("#2E7D32")
    )
    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SelectedPdfPickerCard(state.selectedPdf, onPickSinglePdf)
        OutlinedTextField(
            value = state.watermarkText,
            onValueChange = viewModel::updateWatermarkText,
            label = { Text("Diagonal Watermark Text") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Color:", style = MaterialTheme.typography.bodyMedium)
            swatches.forEach { argb ->
                val selected = state.watermarkColorArgb == argb
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(argb))
                        .border(if (selected) 2.5.dp else 1.dp, if (selected) ToolAccentBlue else Color.Gray, CircleShape)
                        .clickable { viewModel.updateWatermarkColor(argb) }
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Opacity (${state.watermarkAlphaPercent}%)", style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(104.dp))
            Slider(
                value = state.watermarkAlphaPercent.toFloat(),
                onValueChange = { viewModel.updateWatermarkAlpha(it.toInt()) },
                valueRange = 10f..70f,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.weight(1f))
        Button(
            onClick = onSaveOutput,
            enabled = state.selectedPdf != null && state.watermarkText.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ToolAccentBlue)
        ) {
            Text("Stamp Watermark & Save", maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun PdfToImagesWorkspace(
    state: ToolsUiState,
    viewModel: ToolsViewModel,
    onPickSinglePdf: () -> Unit,
    onSaveOutput: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SelectedPdfPickerCard(state.selectedPdf, onPickSinglePdf)
        Text("Format", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !state.exportAsPng, onClick = { viewModel.setExportAsPng(false) }, label = { Text("JPEG (Smaller)", maxLines = 1, softWrap = false) })
            FilterChip(selected = state.exportAsPng, onClick = { viewModel.setExportAsPng(true) }, label = { Text("PNG (Lossless)", maxLines = 1, softWrap = false) })
        }
        Text("Resolution", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(150, 180, 240).forEach { dpi ->
                FilterChip(selected = state.exportDpi == dpi, onClick = { viewModel.setExportDpi(dpi) }, label = { Text("$dpi DPI", maxLines = 1, softWrap = false) })
            }
        }
        Spacer(Modifier.weight(1f))
        Button(
            onClick = onSaveOutput,
            enabled = state.selectedPdf != null,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ToolAccentBlue)
        ) {
            val multi = (state.selectedPdf?.pageCount ?: 0) > 1
            Text(if (multi) "Export Images (.ZIP)" else "Export Image", maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun ImagesToPdfWorkspace(
    state: ToolsUiState,
    viewModel: ToolsViewModel,
    onPickImages: () -> Unit,
    onOpenEditor: (String) -> Unit,
    onSaveOutput: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("${state.pickedImages.size} photo(s) selected", style = MaterialTheme.typography.titleSmall)
            OutlinedButton(onClick = onPickImages) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add Photos", maxLines = 1, softWrap = false)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            listOf(ExportPageSize.A4, ExportPageSize.LETTER, ExportPageSize.ORIGINAL).forEach { sz ->
                FilterChip(selected = state.imagesPageSize == sz, onClick = { viewModel.setImagesPageSize(sz) }, label = { Text(sz.displayName, maxLines = 1, softWrap = false) })
            }
        }
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(state.pickedImages, key = { _, img -> img.id }) { idx, img ->
                Card(shape = RoundedCornerShape(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${idx + 1}.", fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
                        Text(img.displayName, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { viewModel.movePickedImage(idx, -1) }, enabled = idx > 0, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Outlined.ArrowUpward, contentDescription = "Move Up", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { viewModel.movePickedImage(idx, 1) }, enabled = idx < state.pickedImages.lastIndex, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Outlined.ArrowDownward, contentDescription = "Move Down", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { viewModel.removePickedImage(img.id) }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Remove", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onSaveOutput,
                enabled = state.pickedImages.isNotEmpty(),
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Text("Save Copy", maxLines = 1, softWrap = false)
            }
            Button(
                onClick = { viewModel.createImagesPdfDraftAndEdit(onOpenEditor) },
                enabled = state.pickedImages.isNotEmpty(),
                modifier = Modifier.weight(1.4f).height(48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ToolAccentBlue)
            ) {
                Text("Open in Workspace", maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun OcrWorkspace(
    state: ToolsUiState,
    viewModel: ToolsViewModel,
    onPickSinglePdf: () -> Unit,
    onCopyOcrText: () -> Unit,
    onSaveOcrTxt: () -> Unit,
    onSaveSearchablePdf: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SelectedPdfPickerCard(state.selectedPdf, onPickSinglePdf)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("eng" to "English", "hin" to "Hindi", "eng+hin" to "EN + HI").forEach { (code, label) ->
                FilterChip(
                    selected = state.ocrLangCode == code,
                    onClick = { viewModel.setOcrLangCode(code) },
                    label = { Text(label, maxLines = 1, softWrap = false) }
                )
            }
        }
        Button(
            onClick = viewModel::runOfflineOcrOnSelectedPdf,
            enabled = state.selectedPdf != null,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = ToolAccentBlue)
        ) {
            Text("Run Offline OCR", maxLines = 1, softWrap = false)
        }
        if (state.ocrExtractedText.isNotBlank()) {
            Surface(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            ) {
                Text(
                    text = state.ocrExtractedText,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.verticalScroll(rememberScrollState()).padding(12.dp)
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onCopyOcrText, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text("Copy", maxLines = 1, softWrap = false)
                }
                OutlinedButton(onClick = onSaveOcrTxt, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text("Save .TXT", maxLines = 1, softWrap = false)
                }
                Button(
                    onClick = onSaveSearchablePdf,
                    modifier = Modifier.weight(1.4f),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ToolAccentBlue)
                ) {
                    Text("Searchable PDF", maxLines = 1, softWrap = false)
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun VerifySignatureWorkspace(
    state: ToolsUiState,
    viewModel: ToolsViewModel,
    onPickSinglePdf: () -> Unit,
    onImportCaCert: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SelectedPdfPickerCard(state.selectedPdf, onPickSinglePdf)

        val report = state.signatureReport
        if (report != null) {
            val (badgeColor, badgeIcon) = when (report.overallStatus) {
                SignatureTrustStatus.VERIFIED_TRUSTED -> Color(0xFF2E7D32) to Icons.Outlined.VerifiedUser
                SignatureTrustStatus.VERIFIED_REVISED_AFTER_SIGNING -> Color(0xFF0288D1) to Icons.Outlined.VerifiedUser
                SignatureTrustStatus.INTACT_UNTRUSTED_CA -> Color(0xFFED6C02) to Icons.Outlined.WarningAmber
                SignatureTrustStatus.MODIFIED_OR_EXPIRED -> Color(0xFFD32F2F) to Icons.Outlined.ErrorOutline
                SignatureTrustStatus.UNSIGNED -> Color(0xFF607D8B) to Icons.Outlined.Info
            }
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = badgeColor.copy(alpha = 0.14f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(badgeIcon, contentDescription = null, tint = badgeColor, modifier = Modifier.size(28.dp))
                    Column {
                        Text(report.overallStatus.badgeLabel, fontWeight = FontWeight.Bold, color = badgeColor)
                        Text(
                            if (report.signatures.isEmpty()) "No PKCS#7 digital signature dictionary found in this PDF."
                            else "${report.signatures.size} cryptographic signature(s) inspected offline.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            report.signatures.forEach { sig ->
                Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("Signature #${sig.signatureIndex}: ${sig.signerName}", fontWeight = FontWeight.Bold)
                        Text("Issuer CA: ${sig.issuerName}", style = MaterialTheme.typography.bodySmall)
                        Text("Validity: ${sig.validFrom} → ${sig.validUntil}", style = MaterialTheme.typography.bodySmall)
                        Text(
                            "Document Integrity: ${if (sig.coversWholeDocument) "Intact (Unmodified)" else "Modified after signing"}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (sig.coversWholeDocument) Color(0xFF2E7D32) else Color(0xFFD32F2F)
                        )
                        Text(sig.explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // Offline Trusted Root CA Manager (for Indian e-PAN / CCA / NSDL / UIDAI certificates)
        Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Offline Trusted Root CA Store", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Works for ALL digitally signed PDFs (contracts, bank statements, certificates, tax/government PDFs, e-PAN, e-Aadhaar, and DSC). Globally trusted CAs verify automatically; for regional or private Root CAs, import the issuer .cer / .crt / .pem file once to trust offline. Never edit a signed PDF directly or its cryptographic hash will break.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(onClick = onImportCaCert, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Import Root CA Certificate (.cer / .crt)", maxLines = 1, softWrap = false)
                }
                if (state.importedCaNames.isNotEmpty()) {
                    Text("Imported Local Root CAs (${state.importedCaNames.size}):", style = MaterialTheme.typography.labelMedium)
                    state.importedCaNames.forEach { name ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(name, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            IconButton(onClick = { viewModel.removeTrustedCaCert(name) }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Remove CA", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfToTextWorkspace(
    state: ToolsUiState,
    onPickSinglePdf: () -> Unit,
    onCopyPlainText: () -> Unit,
    onSaveTxt: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SelectedPdfPickerCard(state.selectedPdf, onPickSinglePdf)
        if (state.extractedPlainText.isNotBlank()) {
            Surface(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            ) {
                Text(
                    text = state.extractedPlainText,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.verticalScroll(rememberScrollState()).padding(12.dp)
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onCopyPlainText, modifier = Modifier.weight(1f)) {
                    Text("Copy Text", maxLines = 1, softWrap = false)
                }
                Button(
                    onClick = onSaveTxt,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = ToolAccentBlue)
                ) {
                    Text("Save .TXT", maxLines = 1, softWrap = false)
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun PageNumbersWorkspace(
    state: ToolsUiState,
    viewModel: ToolsViewModel,
    onPickSinglePdf: () -> Unit,
    onSaveOutput: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SelectedPdfPickerCard(state.selectedPdf, onPickSinglePdf)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = state.includePageNumbers, onCheckedChange = viewModel::setIncludePageNumbers)
            Text("Include Page Numbers (Page 1 of N)")
        }
        OutlinedTextField(
            value = state.headerText,
            onValueChange = viewModel::updateHeaderText,
            label = { Text("Header Text (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = state.footerText,
            onValueChange = viewModel::updateFooterText,
            label = { Text("Footer Text (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.weight(1f))
        Button(
            onClick = onSaveOutput,
            enabled = state.selectedPdf != null && (state.includePageNumbers || state.headerText.isNotBlank() || state.footerText.isNotBlank()),
            modifier = Modifier.fillMaxWidth().height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ToolAccentBlue)
        ) {
            Text("Apply & Save PDF", maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun MetadataWorkspace(
    state: ToolsUiState,
    viewModel: ToolsViewModel,
    onPickSinglePdf: () -> Unit,
    onSaveOutput: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SelectedPdfPickerCard(state.selectedPdf, onPickSinglePdf)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = state.metadataStripAll, onCheckedChange = viewModel::setMetadataStripAll)
            Text("Strip all metadata (Title, Author, Creator, Producer)")
        }
        if (!state.metadataStripAll) {
            OutlinedTextField(value = state.metadataTitle, onValueChange = viewModel::updateMetadataTitle, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = state.metadataAuthor, onValueChange = viewModel::updateMetadataAuthor, label = { Text("Author") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = state.metadataSubject, onValueChange = viewModel::updateMetadataSubject, label = { Text("Subject") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = state.metadataKeywords, onValueChange = viewModel::updateMetadataKeywords, label = { Text("Keywords") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = onSaveOutput,
            enabled = state.selectedPdf != null,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ToolAccentBlue)
        ) {
            Text(if (state.metadataStripAll) "Strip Metadata & Save Copy" else "Save Metadata Copy", maxLines = 1, softWrap = false)
        }
    }
}

private fun toolIcon(tool: PdfToolType): ImageVector = when (tool) {
    PdfToolType.VERIFY_SIGNATURE -> Icons.Outlined.VerifiedUser
    PdfToolType.MERGE -> Icons.Outlined.Layers
    PdfToolType.SPLIT -> Icons.Outlined.ContentCut
    PdfToolType.ORGANIZE -> Icons.Outlined.GridView
    PdfToolType.PAGE_NUMBERS -> Icons.Outlined.FormatListNumbered
    PdfToolType.COMPRESS -> Icons.Outlined.Compress
    PdfToolType.PROTECT -> Icons.Outlined.Lock
    PdfToolType.UNLOCK -> Icons.Outlined.LockOpen
    PdfToolType.WATERMARK -> Icons.Outlined.BrandingWatermark
    PdfToolType.METADATA -> Icons.Outlined.Info
    PdfToolType.PDF_TO_IMAGES -> Icons.Outlined.Image
    PdfToolType.PDF_TO_TEXT -> Icons.Outlined.Description
    PdfToolType.IMAGES_TO_PDF -> Icons.Outlined.Collections
    PdfToolType.OCR_PDF -> Icons.Outlined.TextFields
}

private fun toolColor(tool: PdfToolType): Color = when (tool) {
    PdfToolType.VERIFY_SIGNATURE -> Color(0xFF2E7D32)
    PdfToolType.MERGE, PdfToolType.SPLIT, PdfToolType.ORGANIZE, PdfToolType.PAGE_NUMBERS -> Color(0xFF1A73E8)
    PdfToolType.COMPRESS -> Color(0xFF00897B)
    PdfToolType.PROTECT, PdfToolType.UNLOCK, PdfToolType.WATERMARK, PdfToolType.METADATA -> Color(0xFFD32F2F)
    PdfToolType.PDF_TO_IMAGES, PdfToolType.PDF_TO_TEXT, PdfToolType.IMAGES_TO_PDF -> Color(0xFFF57C00)
    PdfToolType.OCR_PDF -> Color(0xFF7B1FA2)
}
