package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.DocumentAiQuickAction
import com.example.data.db.AnnotationEntity
import com.example.data.db.BookmarkEntity
import com.example.data.db.SavedSignatureEntity
import com.example.pdf.FormFieldType
import com.example.pdf.PdfFormFieldModel
import com.example.pdf.PdfMetadata
import com.example.ui.ActiveDocumentState
import com.example.ui.StudioViewModel
import com.example.ui.components.DrawVisualSignatureDialog
import com.example.ui.components.SignatureVerificationCard
import com.example.ui.formatBytes
import android.graphics.BitmapFactory
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderNavigationSheet(
    active: ActiveDocumentState,
    bookmarks: List<BookmarkEntity>,
    annotations: List<AnnotationEntity>,
    onJumpToPage: (Int) -> Unit,
    onAddBookmark: (String, Int) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onToggleResolveAnnotation: (AnnotationEntity) -> Unit,
    onDeleteAnnotation: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    var tab by remember { mutableIntStateOf(0) }
    var newBookmarkTitle by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Navigation & Comments", style = MaterialTheme.typography.titleLarge)
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Outline") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Bookmarks (${bookmarks.size})") })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Comments (${annotations.size})") })
            }

            when (tab) {
                0 -> {
                    val outline = active.info?.outlineItems.orEmpty()
                    if (outline.isEmpty()) {
                        Text(
                            "This PDF does not include an embedded Table of Contents. You can create custom bookmarks in the Bookmarks tab.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                            items(outline) { node ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onJumpToPage(node.pageIndex)
                                            onDismiss()
                                        }
                                        .padding(start = (node.level * 14).dp, top = 10.dp, bottom = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(node.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                    Text("p.${node.pageIndex + 1}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }
                }
                1 -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = newBookmarkTitle,
                            onValueChange = { newBookmarkTitle = it },
                            placeholder = { Text("Bookmark page ${active.currentPage + 1}...") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = {
                            onAddBookmark(newBookmarkTitle, active.currentPage)
                            newBookmarkTitle = ""
                        }) {
                            Icon(Icons.Filled.Add, contentDescription = "Add bookmark")
                        }
                    }
                    LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                        items(bookmarks, key = { it.id }) { bm ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onJumpToPage(bm.pageIndex)
                                        onDismiss()
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.Bookmark, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(bm.title, style = MaterialTheme.typography.bodyMedium)
                                    Text("Page ${bm.pageIndex + 1}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { onDeleteBookmark(bm.id) }) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete bookmark")
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
                2 -> {
                    if (annotations.isEmpty()) {
                        Text(
                            "No annotations yet. Switch to Annotate mode to highlight, draw, stamp, or add sticky notes.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(annotations, key = { it.id }) { ann ->
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onJumpToPage(ann.pageIndex)
                                            onDismiss()
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                "${ann.type} • Page ${ann.pageIndex + 1} • ${ann.status}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            if (ann.textContent.isNotBlank()) {
                                                Text(ann.textContent, style = MaterialTheme.typography.bodyMedium)
                                            }
                                            Text("By ${ann.author}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        IconButton(onClick = { onToggleResolveAnnotation(ann) }) {
                                            Icon(
                                                Icons.Filled.CheckCircle,
                                                contentDescription = "Resolve or reopen",
                                                tint = if (ann.status == "RESOLVED") MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(onClick = { onDeleteAnnotation(ann.id) }) {
                                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete annotation")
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentInfoAndMetadataSheet(
    active: ActiveDocumentState,
    onSaveMetadata: (PdfMetadata, replaceOriginal: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val info = active.info
    var title by remember(info) { mutableStateOf(info?.metadata?.title.orEmpty()) }
    var author by remember(info) { mutableStateOf(info?.metadata?.author.orEmpty()) }
    var subject by remember(info) { mutableStateOf(info?.metadata?.subject.orEmpty()) }
    var keywords by remember(info) { mutableStateOf(info?.metadata?.keywords.orEmpty()) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { Text("Document Information & Metadata", style = MaterialTheme.typography.titleLarge) }
            if (info != null) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Filename: ${info.fileName}", style = MaterialTheme.typography.bodySmall)
                            Text("Size: ${formatBytes(info.fileSizeBytes)} • Pages: ${info.pageCount}", style = MaterialTheme.typography.bodySmall)
                            val firstDim = info.pages.firstOrNull()
                            if (firstDim != null) {
                                Text("Page 1 Dimensions: ${firstDim.widthMm} × ${firstDim.heightMm} mm", style = MaterialTheme.typography.bodySmall)
                            }
                            Text(
                                "Security: ${if (info.isEncrypted) "Encrypted" else "Unencrypted"} • Print: ${info.canPrint} • Copy: ${info.canCopy}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                "Searchable Text: ${if (info.hasSearchableText) "Detected" else "Not detected (scanned/image-only)"} • Forms: ${info.formFieldCount} • Signatures: ${info.signatureCount}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                "Created: ${info.metadata.creationDate ?: "Not recorded"} • Producer: ${info.metadata.producer ?: "Not recorded"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            item {
                Text("Edit Supported Metadata", style = MaterialTheme.typography.titleMedium)
            }
            item {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            item {
                OutlinedTextField(value = author, onValueChange = { author = it }, label = { Text("Author") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            item {
                OutlinedTextField(value = subject, onValueChange = { subject = it }, label = { Text("Subject") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            item {
                OutlinedTextField(value = keywords, onValueChange = { keywords = it }, label = { Text("Keywords") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            onSaveMetadata(
                                PdfMetadata(title = title.ifBlank { null }, author = author.ifBlank { null }, subject = subject.ifBlank { null }, keywords = keywords.ifBlank { null }),
                                false
                            )
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Save as Copy") }
                    Button(
                        onClick = {
                            onSaveMetadata(
                                PdfMetadata(title = title.ifBlank { null }, author = author.ifBlank { null }, subject = subject.ifBlank { null }, keywords = keywords.ifBlank { null }),
                                true
                            )
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Replace Original") }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormFillerSheet(
    fields: List<PdfFormFieldModel>,
    onSaveForm: (List<PdfFormFieldModel>, replaceOriginal: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val editable = remember(fields) { mutableStateListOf(*fields.toTypedArray()) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Interactive PDF Form Fields (${editable.size})", style = MaterialTheme.typography.titleLarge)
            if (editable.isEmpty()) {
                Text(
                    "No interactive AcroForm fields were detected in this PDF. For flat/scanned forms, use the Annotate → Text Box tool to fill values non-destructively.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 340.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(editable.size) { index ->
                        val field = editable[index]
                        when (field.type) {
                            FormFieldType.TEXT -> {
                                OutlinedTextField(
                                    value = field.value,
                                    onValueChange = { editable[index] = field.copy(value = it) },
                                    label = { Text(field.label + if (field.isRequired) " *" else "") },
                                    enabled = !field.isReadOnly,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            FormFieldType.CHECKBOX -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Checkbox(
                                        checked = field.isChecked,
                                        enabled = !field.isReadOnly,
                                        onCheckedChange = { editable[index] = field.copy(isChecked = it, value = if (it) "Yes" else "Off") }
                                    )
                                    Text(field.label, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            FormFieldType.RADIO, FormFieldType.DROPDOWN -> {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(field.label, style = MaterialTheme.typography.labelLarge)
                                    field.options.forEach { opt ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.clickable(enabled = !field.isReadOnly) {
                                                editable[index] = field.copy(value = opt)
                                            }
                                        ) {
                                            RadioButton(
                                                selected = field.value == opt,
                                                onClick = { if (!field.isReadOnly) editable[index] = field.copy(value = opt) }
                                            )
                                            Text(opt, style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                }
                            }
                            FormFieldType.UNKNOWN -> {
                                Text("${field.label}: Unsupported field type", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { onSaveForm(editable.toList(), false); onDismiss() },
                        modifier = Modifier.weight(1f)
                    ) { Text("Save Filled Copy") }
                    Button(
                        onClick = { onSaveForm(editable.toList(), true); onDismiss() },
                        modifier = Modifier.weight(1f)
                    ) { Text("Save Original") }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SigningAndVerificationSheet(
    viewModel: StudioViewModel,
    active: ActiveDocumentState,
    savedSignatures: List<SavedSignatureEntity>,
    onPlaceVisualSignature: (SavedSignatureEntity) -> Unit,
    onDismiss: () -> Unit
) {
    var tab by remember { mutableIntStateOf(0) }
    var showDrawDialog by remember { mutableStateOf(false) }

    var p12Uri by remember { mutableStateOf<Uri?>(null) }
    var useLocalSelfSigned by remember { mutableStateOf(true) }
    var p12Password by remember { mutableStateOf("") }
    var signerName by remember { mutableStateOf("") }
    var orgName by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("Approved and reviewed") }
    var location by remember { mutableStateOf("") }

    val pickP12Launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            p12Uri = uri
            useLocalSelfSigned = false
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Signatures & Verification", style = MaterialTheme.typography.titleLarge)
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Visual") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Certificate") })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Verify") })
            }

            when (tab) {
                0 -> {
                    Text(
                        "Visual signatures add your handwritten or typed mark to the page. They are NOT cryptographic digital signatures.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = { showDrawDialog = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Draw, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Create New Visual Signature")
                    }
                    if (savedSignatures.isNotEmpty()) {
                        Text("Tap a saved signature to place on Page ${active.currentPage + 1}:", style = MaterialTheme.typography.labelLarge)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(savedSignatures, key = { it.id }) { sig ->
                                val bmp = remember(sig.imagePath) {
                                    if (File(sig.imagePath).exists()) BitmapFactory.decodeFile(sig.imagePath) else null
                                }
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier
                                        .width(150.dp)
                                        .clickable {
                                            onPlaceVisualSignature(sig)
                                            onDismiss()
                                        }
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        if (bmp != null) {
                                            Image(
                                                bitmap = bmp.asImageBitmap(),
                                                contentDescription = sig.label,
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(48.dp)
                                            )
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(sig.label, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                                            IconButton(onClick = { viewModel.deleteVisualSignature(sig) }, modifier = Modifier.size(28.dp)) {
                                                Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete", modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                1 -> {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            Text(
                                "Cryptographically sign this PDF using PKCS#12 (.p12/.pfx) via incremental PDF signing. Preserves prior signatures and creates a new signed copy.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = !useLocalSelfSigned,
                                    onClick = { pickP12Launcher.launch(arrayOf("application/x-pkcs12", "*/*")) },
                                    label = { Text(if (p12Uri != null) "PKCS#12 Selected" else "Import .p12/.pfx") }
                                )
                                FilterChip(
                                    selected = useLocalSelfSigned,
                                    onClick = { useLocalSelfSigned = true },
                                    label = { Text("Local Self-Signed") }
                                )
                            }
                        }
                        if (useLocalSelfSigned) {
                            item {
                                Text(
                                    "Self-signed certificates produce mathematically valid RSA-2048 signatures that will honestly verify as 'Valid but untrusted' (not issued by a public CA).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        item {
                            OutlinedTextField(value = signerName, onValueChange = { signerName = it }, label = { Text("Signer Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        if (useLocalSelfSigned) {
                            item {
                                OutlinedTextField(value = orgName, onValueChange = { orgName = it }, label = { Text("Organization (Optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            }
                        }
                        item {
                            OutlinedTextField(value = p12Password, onValueChange = { p12Password = it }, label = { Text(if (useLocalSelfSigned) "Keystore Passphrase (Optional)" else "Certificate Password") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        item {
                            OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Signing Reason") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        item {
                            OutlinedTextField(value = location, onValueChange = { location = it }, label = { Text("Location (Optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        item {
                            Button(
                                onClick = {
                                    viewModel.signPdfCryptographically(
                                        docId = active.entity.id,
                                        p12Uri = p12Uri,
                                        p12Password = p12Password,
                                        useGeneratedSelfSignedCert = useLocalSelfSigned,
                                        signerName = signerName.ifBlank { "PDF Studio User" },
                                        organization = orgName,
                                        reason = reason,
                                        location = location
                                    )
                                    onDismiss()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Sign & Save Signed Copy")
                            }
                        }
                    }
                }
                2 -> {
                    val report = active.signatureReport
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (report == null) "Run cryptographic inspection"
                            else "${report.totalSignatures} signature(s) inspected",
                            style = MaterialTheme.typography.labelLarge
                        )
                        OutlinedButton(onClick = { viewModel.verifyDocumentSignatures(active.entity.id) }) {
                            Icon(Icons.Filled.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Re-Verify")
                        }
                    }
                    if (report == null || report.items.isEmpty()) {
                        Text(
                            "No cryptographic digital signatures found in this PDF.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 340.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(report.items) { item ->
                                SignatureVerificationCard(item)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDrawDialog) {
        DrawVisualSignatureDialog(
            onDismiss = { showDrawDialog = false },
            onSaveSignature = { label, bmp -> viewModel.saveVisualSignatureBitmap(label, bmp) }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DocumentAiAssistantSheet(
    viewModel: StudioViewModel,
    active: ActiveDocumentState,
    onDismiss: () -> Unit
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val messages by viewModel.aiMessages.collectAsStateWithLifecycle()
    var input by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Document AI Assistant", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Optional cloud assistance • Never modifies your PDF",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (messages.isNotEmpty()) {
                    TextButton(onClick = { viewModel.clearAiChat() }) { Text("Clear") }
                }
            }

            if (!settings.aiAssistanceEnabled) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Document AI is currently disabled", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Your documents stay 100% on-device. Enable Document AI if you want optional summaries, Q&A, or fact extraction.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = { viewModel.setAiAssistanceEnabled(true) }) {
                            Text("Enable Document AI")
                        }
                    }
                }
            } else if (!settings.aiPrivacyAcknowledged) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Privacy Notice (External Service)", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            "Local documents stay private on your device by default. When you run a Document AI action, extracted text from '${active.entity.displayName}' is sent to cloud AI for analysis. Answers separate extracted facts from generated summaries and cite page numbers.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                viewModel.setAiAssistanceEnabled(false)
                                onDismiss()
                            }) { Text("Keep Offline") }
                            Button(
                                onClick = { viewModel.acknowledgeAiPrivacy() },
                                modifier = Modifier.testTag("ai_privacy_accept_btn")
                            ) { Text("Continue with AI") }
                        }
                    }
                }
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    DocumentAiQuickAction.entries.forEach { action ->
                        FilterChip(
                            selected = false,
                            onClick = { viewModel.triggerQuickAiAction(action) },
                            label = { Text(action.label) }
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 300.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (messages.isEmpty()) {
                        item {
                            Text(
                                "Ask a question about '${active.entity.displayName}' or pick a quick action above.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    } else {
                        items(messages, key = { it.id }) { msg ->
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = when {
                                    msg.isError -> MaterialTheme.colorScheme.errorContainer
                                    msg.isUser -> MaterialTheme.colorScheme.secondaryContainer
                                    else -> MaterialTheme.colorScheme.surfaceContainer
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = if (msg.isUser) "You" else "Document Assistant",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (msg.isStreaming && msg.text.isEmpty()) {
                                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    } else {
                                        Text(
                                            text = msg.text,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (msg.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        placeholder = { Text("Ask about dates, clauses, pages...") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ai_question_input")
                    )
                    IconButton(
                        onClick = {
                            if (input.isNotBlank()) {
                                viewModel.askDocumentAi(input)
                                input = ""
                            }
                        },
                        enabled = input.isNotBlank(),
                        modifier = Modifier.testTag("ai_send_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send question")
                    }
                }
            }
        }
    }
}
