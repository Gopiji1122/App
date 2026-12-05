package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Output
import androidx.compose.material.icons.filled.TextSnippet
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.db.AppThemeMode
import com.example.data.db.DocumentEntity
import com.example.data.db.OcrLanguage
import com.example.pdf.CompressionPreset
import com.example.pdf.ExportImageFormat
import com.example.pdf.HeaderFooterConfig
import com.example.pdf.PageSizePreset
import com.example.pdf.SignatureVerificationReport
import com.example.pdf.WatermarkConfig
import com.example.ui.StudioViewModel
import com.example.ui.components.CreatePdfDialog
import com.example.ui.components.SignatureVerificationDialog
import com.example.ui.theme.StatusInvalidRed
import com.example.ui.theme.StatusVerifiedGreen

private enum class ActiveToolModal {
    NONE, MERGE, SPLIT, EXPORT, COMPRESS, OCR, COMPARE, PROTECT, SANITIZE, WATERMARK_BATES, VERIFY_SIG, CREATE_PDF
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ToolsScreen(
    viewModel: StudioViewModel,
    onOpenReader: () -> Unit,
    modifier: Modifier = Modifier
) {
    val documents by viewModel.documents.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val ocrResult by viewModel.ocrResult.collectAsStateWithLifecycle()
    val comparisonResult by viewModel.comparisonResult.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current

    var activeModal by remember { mutableStateOf(ActiveToolModal.NONE) }
    var sigReportDialog by remember { mutableStateOf<SignatureVerificationReport?>(null) }
    var showOcrTranscriptDialog by remember { mutableStateOf(false) }
    var showCompareResultDialog by remember { mutableStateOf(false) }

    val pickImagesLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(25)) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importImagesToPdf(uris, "Images_${System.currentTimeMillis() % 10000}", PageSizePreset.A4) {
                onOpenReader()
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text("Document Tools", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Every tool runs on real PDF files and preserves originals by default.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item { SectionHeading("Organize & Convert") }
        item {
            ToolActionRow(
                icon = Icons.Filled.CallMerge,
                title = "Merge PDFs",
                subtitle = "Combine multiple documents into one ordered PDF",
                onClick = { activeModal = ActiveToolModal.MERGE },
                tag = "tool_merge"
            )
        }
        item {
            ToolActionRow(
                icon = Icons.Filled.CallSplit,
                title = "Split & Extract Pages",
                subtitle = "Extract ranges like 1-5, 8, 10-12 into a new PDF",
                onClick = { activeModal = ActiveToolModal.SPLIT },
                tag = "tool_split"
            )
        }
        item {
            ToolActionRow(
                icon = Icons.Filled.Image,
                title = "Images to PDF",
                subtitle = "Combine photos into a multi-page PDF via Photo Picker",
                onClick = {
                    pickImagesLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                tag = "tool_img_to_pdf"
            )
        }
        item {
            ToolActionRow(
                icon = Icons.Filled.NoteAdd,
                title = "Create Blank or Text PDF",
                subtitle = "A4, A5, Letter, Legal blank sheets or formatted text",
                onClick = { activeModal = ActiveToolModal.CREATE_PDF },
                tag = "tool_create_pdf"
            )
        }
        item {
            ToolActionRow(
                icon = Icons.Filled.Output,
                title = "Export PDF (PNG / JPG / Text)",
                subtitle = "Render selected pages at custom DPI or extract plain text",
                onClick = { activeModal = ActiveToolModal.EXPORT },
                tag = "tool_export"
            )
        }

        item { SectionHeading("OCR, Optimize & Compare") }
        item {
            ToolActionRow(
                icon = Icons.Filled.DocumentScanner,
                title = "On-Device OCR (Hindi & English)",
                subtitle = "Recognize English, Hindi (Devanagari), or mixed pages & create searchable PDFs",
                onClick = { activeModal = ActiveToolModal.OCR },
                tag = "tool_ocr"
            )
        }
        item {
            ToolActionRow(
                icon = Icons.Filled.Compress,
                title = "Compress & Optimize PDF",
                subtitle = "Control DPI & image quality with real before/after file size comparison",
                onClick = { activeModal = ActiveToolModal.COMPRESS },
                tag = "tool_compress"
            )
        }
        item {
            ToolActionRow(
                icon = Icons.Filled.CompareArrows,
                title = "Compare Two PDFs",
                subtitle = "Highlight page-by-page text additions and removals between revisions",
                onClick = { activeModal = ActiveToolModal.COMPARE },
                tag = "tool_compare"
            )
        }
        item {
            ToolActionRow(
                icon = Icons.Filled.WaterDrop,
                title = "Watermark, Headers, Footers & Bates",
                subtitle = "Add diagonal watermarks, page numbers, and sequential Bates stamps",
                onClick = { activeModal = ActiveToolModal.WATERMARK_BATES },
                tag = "tool_watermark"
            )
        }

        item { SectionHeading("Security & Digital Trust") }
        item {
            ToolActionRow(
                icon = Icons.Filled.VerifiedUser,
                title = "Verify Digital Signatures",
                subtitle = "Inspect cryptographic integrity, CA trust, expiry, timestamps & modifications",
                onClick = { activeModal = ActiveToolModal.VERIFY_SIG },
                tag = "tool_verify_sig"
            )
        }
        item {
            ToolActionRow(
                icon = Icons.Filled.Lock,
                title = "Password Protect & Permissions",
                subtitle = "Encrypt a PDF copy with open password and print/copy/edit controls",
                onClick = { activeModal = ActiveToolModal.PROTECT },
                tag = "tool_protect"
            )
        }
        item {
            ToolActionRow(
                icon = Icons.Filled.CleaningServices,
                title = "Sanitize Document Before Sharing",
                subtitle = "Strip author metadata, comments, and embedded attachments",
                onClick = { activeModal = ActiveToolModal.SANITIZE },
                tag = "tool_sanitize"
            )
        }

        // Preferences & Privacy Card
        item { SectionHeading("Workspace Preferences & Privacy") }
        item {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("App Theme", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { viewModel.setThemeMode(mode) },
                                label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text("Default OCR Language", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OcrLanguage.entries.forEach { lang ->
                            FilterChip(
                                selected = settings.defaultOcrLanguage == lang,
                                onClick = { viewModel.setDefaultOcrLanguage(lang) },
                                label = { Text(lang.label) }
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Optional Document AI Assistance", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Local PDFs stay on-device unless you explicitly send a prompt in Reader → AI.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.aiAssistanceEnabled,
                            onCheckedChange = { viewModel.setAiAssistanceEnabled(it) }
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text("Read-Aloud Speed: ${String.format("%.1f×", settings.ttsSpeed)}", style = MaterialTheme.typography.titleSmall)
                    Slider(
                        value = settings.ttsSpeed,
                        onValueChange = { viewModel.setTtsSpeed(it) },
                        valueRange = 0.5f..2.0f
                    )
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    // ---- Real Working Tool Dialogs ----
    when (activeModal) {
        ActiveToolModal.NONE -> Unit

        ActiveToolModal.CREATE_PDF -> CreatePdfDialog(
            onDismiss = { activeModal = ActiveToolModal.NONE },
            onCreateBlank = { title, pages, preset, landscape ->
                viewModel.createBlankPdf(title, pages, preset, landscape) { onOpenReader() }
            },
            onCreateText = { title, body, preset ->
                viewModel.createTextPdf(title, body, preset) { onOpenReader() }
            }
        )

        ActiveToolModal.MERGE -> {
            val selected = remember { mutableStateListOf<Long>() }
            var outName by remember { mutableStateOf("Merged_${System.currentTimeMillis() % 10000}") }
            AlertDialog(
                onDismissRequest = { activeModal = ActiveToolModal.NONE },
                title = { Text("Merge PDFs") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (documents.size < 2) {
                            Text("Import or create at least 2 PDFs in your workspace to merge them.")
                        } else {
                            OutlinedTextField(value = outName, onValueChange = { outName = it }, label = { Text("Output Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            LazyColumn(modifier = Modifier.heightIn(max = 220.dp)) {
                                items(documents, key = { it.id }) { doc ->
                                    val checked = doc.id in selected
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { if (checked) selected.remove(doc.id) else selected.add(doc.id) }
                                    ) {
                                        Checkbox(checked = checked, onCheckedChange = { if (it) selected.add(doc.id) else selected.remove(doc.id) })
                                        Text(doc.displayName, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val ids = selected.toList()
                            activeModal = ActiveToolModal.NONE
                            viewModel.mergeDocuments(ids, outName) { onOpenReader() }
                        },
                        enabled = selected.size >= 2
                    ) { Text("Merge (${selected.size})") }
                },
                dismissButton = { TextButton(onClick = { activeModal = ActiveToolModal.NONE }) { Text("Cancel") } }
            )
        }

        ActiveToolModal.SPLIT -> {
            var targetId by remember { mutableStateOf(documents.firstOrNull()?.id) }
            var rangeExpr by remember { mutableStateOf("1") }
            var outName by remember { mutableStateOf("Extracted_Pages") }
            AlertDialog(
                onDismissRequest = { activeModal = ActiveToolModal.NONE },
                title = { Text("Split / Extract Pages") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DocumentSelectorList(documents, targetId) { targetId = it }
                        OutlinedTextField(value = rangeExpr, onValueChange = { rangeExpr = it }, label = { Text("Pages (e.g. 1-3, 5, 7-9)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = outName, onValueChange = { outName = it }, label = { Text("Output Filename") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val id = targetId ?: return@Button
                            activeModal = ActiveToolModal.NONE
                            viewModel.splitDocument(id, rangeExpr, outName) { onOpenReader() }
                        },
                        enabled = targetId != null
                    ) { Text("Extract") }
                },
                dismissButton = { TextButton(onClick = { activeModal = ActiveToolModal.NONE }) { Text("Cancel") } }
            )
        }

        ActiveToolModal.EXPORT -> {
            var targetId by remember { mutableStateOf(documents.firstOrNull()?.id) }
            var rangeExpr by remember { mutableStateOf("") }
            var format by remember { mutableStateOf(ExportImageFormat.PNG) }
            var exportTextOnly by remember { mutableStateOf(false) }
            var dpi by remember { mutableFloatStateOf(150f) }
            AlertDialog(
                onDismissRequest = { activeModal = ActiveToolModal.NONE },
                title = { Text("Export PDF") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DocumentSelectorList(documents, targetId) { targetId = it }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(selected = !exportTextOnly && format == ExportImageFormat.PNG, onClick = { exportTextOnly = false; format = ExportImageFormat.PNG }, label = { Text("PNG") })
                            FilterChip(selected = !exportTextOnly && format == ExportImageFormat.JPG, onClick = { exportTextOnly = false; format = ExportImageFormat.JPG }, label = { Text("JPG") })
                            FilterChip(selected = exportTextOnly, onClick = { exportTextOnly = true }, label = { Text("Plain Text (.txt)") })
                        }
                        if (!exportTextOnly) {
                            OutlinedTextField(value = rangeExpr, onValueChange = { rangeExpr = it }, label = { Text("Page Range (blank = all)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Text("Resolution: ${dpi.toInt()} DPI", style = MaterialTheme.typography.labelLarge)
                            Slider(value = dpi, onValueChange = { dpi = it }, valueRange = 72f..240f)
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val id = targetId ?: return@Button
                            activeModal = ActiveToolModal.NONE
                            if (exportTextOnly) viewModel.exportToText(id)
                            else viewModel.exportToImages(id, rangeExpr, format, dpi.toInt(), 90)
                        },
                        enabled = targetId != null
                    ) { Text("Export") }
                },
                dismissButton = { TextButton(onClick = { activeModal = ActiveToolModal.NONE }) { Text("Cancel") } }
            )
        }

        ActiveToolModal.COMPRESS -> {
            var targetId by remember { mutableStateOf(documents.firstOrNull()?.id) }
            var preset by remember { mutableStateOf(CompressionPreset.BALANCED) }
            AlertDialog(
                onDismissRequest = { activeModal = ActiveToolModal.NONE },
                title = { Text("Compress & Optimize PDF") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DocumentSelectorList(documents, targetId) { targetId = it }
                        Text("Compression Level (Original preserved)", style = MaterialTheme.typography.labelLarge)
                        CompressionPreset.entries.forEach { p ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { preset = p }
                            ) {
                                RadioButton(selected = preset == p, onClick = { preset = p })
                                Column {
                                    Text(p.label, style = MaterialTheme.typography.bodyMedium)
                                    Text(p.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val id = targetId ?: return@Button
                            activeModal = ActiveToolModal.NONE
                            viewModel.compressDocument(id, preset.targetDpi, preset.jpegQuality) { onOpenReader() }
                        },
                        enabled = targetId != null
                    ) { Text("Optimize") }
                },
                dismissButton = { TextButton(onClick = { activeModal = ActiveToolModal.NONE }) { Text("Cancel") } }
            )
        }

        ActiveToolModal.OCR -> {
            var targetId by remember { mutableStateOf(documents.firstOrNull()?.id) }
            var rangeExpr by remember { mutableStateOf("") }
            var lang by remember { mutableStateOf(settings.defaultOcrLanguage) }
            var makeSearchable by remember { mutableStateOf(true) }
            AlertDialog(
                onDismissRequest = { activeModal = ActiveToolModal.NONE },
                title = { Text("On-Device OCR (Hindi & English)") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DocumentSelectorList(documents, targetId) { targetId = it }
                        OutlinedTextField(value = rangeExpr, onValueChange = { rangeExpr = it }, label = { Text("Pages (blank = all)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Text("Recognition Language", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OcrLanguage.entries.forEach { l ->
                                FilterChip(selected = lang == l, onClick = { lang = l }, label = { Text(l.label) })
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = makeSearchable, onCheckedChange = { makeSearchable = it })
                            Text("Save Searchable PDF copy (preserves scan appearance)", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val id = targetId ?: return@Button
                            activeModal = ActiveToolModal.NONE
                            viewModel.runOcrOnDocument(id, rangeExpr, lang, makeSearchable) {
                                showOcrTranscriptDialog = true
                            }
                        },
                        enabled = targetId != null
                    ) { Text("Run OCR") }
                },
                dismissButton = { TextButton(onClick = { activeModal = ActiveToolModal.NONE }) { Text("Cancel") } }
            )
        }

        ActiveToolModal.COMPARE -> {
            var docA by remember { mutableStateOf(documents.getOrNull(0)?.id) }
            var docB by remember { mutableStateOf(documents.getOrNull(1)?.id) }
            AlertDialog(
                onDismissRequest = { activeModal = ActiveToolModal.NONE },
                title = { Text("Compare Two PDFs") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (documents.size < 2) {
                            Text("Add at least two PDFs to compare revisions.")
                        } else {
                            Text("Version A (Baseline)", style = MaterialTheme.typography.labelLarge)
                            DocumentSelectorList(documents, docA, maxHeight = 110) { docA = it }
                            Text("Version B (Revised)", style = MaterialTheme.typography.labelLarge)
                            DocumentSelectorList(documents, docB, maxHeight = 110) { docB = it }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val a = docA ?: return@Button
                            val b = docB ?: return@Button
                            activeModal = ActiveToolModal.NONE
                            viewModel.compareDocuments(a, b)
                            showCompareResultDialog = true
                        },
                        enabled = docA != null && docB != null && docA != docB
                    ) { Text("Compare") }
                },
                dismissButton = { TextButton(onClick = { activeModal = ActiveToolModal.NONE }) { Text("Cancel") } }
            )
        }

        ActiveToolModal.VERIFY_SIG -> {
            var targetId by remember { mutableStateOf(documents.firstOrNull()?.id) }
            AlertDialog(
                onDismissRequest = { activeModal = ActiveToolModal.NONE },
                title = { Text("Inspect Digital Signatures") },
                text = { DocumentSelectorList(documents, targetId) { targetId = it } },
                confirmButton = {
                    Button(
                        onClick = {
                            val id = targetId ?: return@Button
                            activeModal = ActiveToolModal.NONE
                            viewModel.verifyDocumentSignatures(id) { report -> sigReportDialog = report }
                        },
                        enabled = targetId != null
                    ) { Text("Verify") }
                },
                dismissButton = { TextButton(onClick = { activeModal = ActiveToolModal.NONE }) { Text("Cancel") } }
            )
        }

        ActiveToolModal.PROTECT -> {
            var targetId by remember { mutableStateOf(documents.firstOrNull()?.id) }
            var userPass by remember { mutableStateOf("") }
            var allowPrint by remember { mutableStateOf(true) }
            var allowCopy by remember { mutableStateOf(false) }
            var allowModify by remember { mutableStateOf(false) }
            AlertDialog(
                onDismissRequest = { activeModal = ActiveToolModal.NONE },
                title = { Text("Password Protection") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DocumentSelectorList(documents, targetId, maxHeight = 120) { targetId = it }
                        OutlinedTextField(value = userPass, onValueChange = { userPass = it }, label = { Text("Open Password") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = allowPrint, onCheckedChange = { allowPrint = it }); Text("Allow printing", style = MaterialTheme.typography.bodySmall) }
                        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = allowCopy, onCheckedChange = { allowCopy = it }); Text("Allow copying text", style = MaterialTheme.typography.bodySmall) }
                        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = allowModify, onCheckedChange = { allowModify = it }); Text("Allow editing", style = MaterialTheme.typography.bodySmall) }
                        Text("Note: PDF permissions depend on reader compliance; use strong open passwords for confidentiality.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val id = targetId ?: return@Button
                            activeModal = ActiveToolModal.NONE
                            viewModel.protectDocument(id, userPass, userPass, allowPrint, allowCopy, allowModify)
                        },
                        enabled = targetId != null && userPass.isNotBlank()
                    ) { Text("Encrypt Copy") }
                },
                dismissButton = { TextButton(onClick = { activeModal = ActiveToolModal.NONE }) { Text("Cancel") } }
            )
        }

        ActiveToolModal.SANITIZE -> {
            var targetId by remember { mutableStateOf(documents.firstOrNull()?.id) }
            var rmMeta by remember { mutableStateOf(true) }
            var rmAnn by remember { mutableStateOf(true) }
            var rmAttach by remember { mutableStateOf(true) }
            AlertDialog(
                onDismissRequest = { activeModal = ActiveToolModal.NONE },
                title = { Text("Sanitize Document") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        DocumentSelectorList(documents, targetId, maxHeight = 130) { targetId = it }
                        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = rmMeta, onCheckedChange = { rmMeta = it }); Text("Remove author, title & XMP metadata", style = MaterialTheme.typography.bodySmall) }
                        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = rmAnn, onCheckedChange = { rmAnn = it }); Text("Remove embedded annotations/comments", style = MaterialTheme.typography.bodySmall) }
                        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = rmAttach, onCheckedChange = { rmAttach = it }); Text("Remove embedded file attachments", style = MaterialTheme.typography.bodySmall) }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val id = targetId ?: return@Button
                            activeModal = ActiveToolModal.NONE
                            viewModel.sanitizeDocument(id, rmMeta, rmAnn, rmAttach) { onOpenReader() }
                        },
                        enabled = targetId != null
                    ) { Text("Sanitize Copy") }
                },
                dismissButton = { TextButton(onClick = { activeModal = ActiveToolModal.NONE }) { Text("Cancel") } }
            )
        }

        ActiveToolModal.WATERMARK_BATES -> {
            var targetId by remember { mutableStateOf(documents.firstOrNull()?.id) }
            var wmText by remember { mutableStateOf("CONFIDENTIAL") }
            var headerCenter by remember { mutableStateOf("") }
            var batesPrefix by remember { mutableStateOf("") }
            var includePageNums by remember { mutableStateOf(true) }
            AlertDialog(
                onDismissRequest = { activeModal = ActiveToolModal.NONE },
                title = { Text("Watermark, Headers & Bates") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DocumentSelectorList(documents, targetId, maxHeight = 110) { targetId = it }
                        OutlinedTextField(value = wmText, onValueChange = { wmText = it }, label = { Text("Diagonal Watermark (Optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = headerCenter, onValueChange = { headerCenter = it }, label = { Text("Header Center Text (Optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = batesPrefix, onValueChange = { batesPrefix = it }, label = { Text("Bates Prefix e.g. EXH- (Optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = includePageNums, onCheckedChange = { includePageNums = it })
                            Text("Include footer page numbers (Page X of Y)", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val id = targetId ?: return@Button
                            activeModal = ActiveToolModal.NONE
                            viewModel.applyWatermarkAndHeaders(
                                docId = id,
                                watermark = wmText.takeIf { it.isNotBlank() }?.let { WatermarkConfig(text = it) },
                                headerFooter = HeaderFooterConfig(
                                    headerCenter = headerCenter,
                                    includePageNumbers = includePageNums,
                                    batesPrefix = batesPrefix
                                ),
                                pageRangeExpr = ""
                            ) { onOpenReader() }
                        },
                        enabled = targetId != null
                    ) { Text("Apply to Copy") }
                },
                dismissButton = { TextButton(onClick = { activeModal = ActiveToolModal.NONE }) { Text("Cancel") } }
            )
        }
    }

    sigReportDialog?.let { report ->
        SignatureVerificationDialog(report = report, onDismiss = { sigReportDialog = null })
    }

    // OCR Editable Transcript Viewer
    if (showOcrTranscriptDialog && ocrResult != null) {
        val res = ocrResult!!
        var editableTranscript by remember(res) {
            mutableStateOf(
                res.pages.joinToString("\n\n") { p ->
                    "--- Page ${p.pageIndex + 1} ---\n" +
                        (if (p.warningNote != null) "[Notice: ${p.warningNote}]\n" else "") +
                        p.recognizedText
                }
            )
        }
        AlertDialog(
            onDismissRequest = { showOcrTranscriptDialog = false },
            title = { Text("OCR Transcript (${res.language.label})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Review or correct recognized text below. OCR text is kept separate from the original scanned image.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = editableTranscript,
                        onValueChange = { editableTranscript = it },
                        minLines = 6,
                        maxLines = 12,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    clipboard.setText(AnnotatedString(editableTranscript))
                    viewModel.postMessage("Copied OCR transcript to clipboard.")
                    showOcrTranscriptDialog = false
                }) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy Text")
                }
            },
            dismissButton = { TextButton(onClick = { showOcrTranscriptDialog = false }) { Text("Close") } }
        )
    }

    // PDF Comparison Result Viewer
    if (showCompareResultDialog && comparisonResult != null) {
        val diff = comparisonResult!!
        AlertDialog(
            onDismissRequest = { showCompareResultDialog = false },
            title = { Text("Comparison Summary") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${diff.fileAName} (${diff.pagesA} pg) vs ${diff.fileBName} (${diff.pagesB} pg)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "+${diff.totalAdditions} additions • -${diff.totalRemovals} removals",
                        style = MaterialTheme.typography.titleSmall
                    )
                    LazyColumn(modifier = Modifier.heightIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(diff.pageDiffs) { page ->
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Page ${page.pageNumber}", style = MaterialTheme.typography.labelLarge)
                                    if (page.isIdentical) {
                                        Text("No text differences detected.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    } else {
                                        page.addedLines.take(6).forEach { line ->
                                            Text("+ $line", style = MaterialTheme.typography.bodySmall, color = StatusVerifiedGreen)
                                        }
                                        page.removedLines.take(6).forEach { line ->
                                            Text("- $line", style = MaterialTheme.typography.bodySmall, color = StatusInvalidRed)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { Button(onClick = { showCompareResultDialog = false }) { Text("Close") } }
        )
    }
}

@Composable
private fun SectionHeading(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 6.dp)
    )
}

@Composable
private fun ToolActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    tag: String
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(40.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun DocumentSelectorList(
    documents: List<DocumentEntity>,
    selectedId: Long?,
    maxHeight: Int = 180,
    onSelect: (Long) -> Unit
) {
    if (documents.isEmpty()) {
        Text("No documents in workspace yet. Open or create a PDF first.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    } else {
        LazyColumn(modifier = Modifier.heightIn(max = maxHeight.dp)) {
            items(documents, key = { it.id }) { doc ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(doc.id) }
                ) {
                    RadioButton(selected = selectedId == doc.id, onClick = { onSelect(doc.id) })
                    Text("${doc.displayName} (${doc.pageCount} pg)", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
