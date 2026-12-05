package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.DocumentEntity
import com.example.pdf.PageSizePreset
import com.example.pdf.PdfRenderManager
import com.example.pdf.SignatureOutcome
import com.example.pdf.SignatureVerificationItem
import com.example.pdf.SignatureVerificationReport
import com.example.ui.OperationProgress
import com.example.ui.formatBytes
import com.example.ui.theme.StatusInvalidRed
import com.example.ui.theme.StatusVerifiedGreen
import com.example.ui.theme.StatusWarningAmber
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DocumentListCard(
    doc: DocumentEntity,
    renderManager: PdfRenderManager,
    selected: Boolean = false,
    selectionMode: Boolean = false,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fileExists = remember(doc.filePath) { File(doc.filePath).exists() }
    var thumb by remember(doc.filePath, doc.lastModifiedAt) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(doc.filePath, doc.lastModifiedAt) {
        if (fileExists && !doc.isPasswordProtected) {
            thumb = renderManager.renderStandaloneThumbnail(doc.filePath, 160)
        }
    }

    val dateLabel = remember(doc.lastOpenedAt) {
        SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(doc.lastOpenedAt))
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("document_card_${doc.id}"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 52.dp, height = 68.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (thumb != null) {
                    Image(
                        bitmap = thumb!!.asImageBitmap(),
                        contentDescription = "Preview of ${doc.displayName}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = if (doc.isPasswordProtected) Icons.Filled.Lock else Icons.Outlined.Description,
                        contentDescription = "PDF file icon",
                        tint = if (!fileExists) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Spacer(Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = doc.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (fileExists) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                val subtitle = buildString {
                    if (!fileExists) {
                        append("Missing or moved • ")
                    } else {
                        if (doc.pageCount > 0) append("${doc.pageCount} pg • ")
                        append("${formatBytes(doc.fileSizeBytes)} • ")
                    }
                    append(dateLabel)
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SmallTagBadge(doc.sourceType.lowercase().replaceFirstChar { it.uppercase() })
                    if (doc.lastPageIndex > 0 && doc.pageCount > 1) {
                        SmallTagBadge("Page ${doc.lastPageIndex + 1}/${doc.pageCount}")
                    }
                    if (doc.isPasswordProtected) {
                        SmallTagBadge("Locked", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.error)
                    }
                    if (doc.hasSignatures) {
                        SmallTagBadge("Signed", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                    if (!doc.hasSearchableText && fileExists && !doc.isPasswordProtected) {
                        SmallTagBadge("Scan / OCR")
                    }
                }
            }

            if (!selectionMode) {
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.testTag("favorite_btn_${doc.id}")
                ) {
                    Icon(
                        imageVector = if (doc.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        contentDescription = if (doc.isFavorite) "Remove from favorites" else "Add to favorites",
                        tint = if (doc.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onMoreClick,
                    modifier = Modifier.testTag("doc_more_btn_${doc.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = "Document actions",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun SmallTagBadge(
    label: String,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = containerColor
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
fun OperationProgressDialog(
    progress: OperationProgress,
    onCancel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(progress.title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (progress.detail.isNotBlank()) {
                    Text(progress.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (progress.progress != null) {
                    LinearProgressIndicator(
                        progress = { progress.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = {
            if (progress.isCancellable) {
                TextButton(onClick = onCancel) { Text("Cancel") }
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreatePdfDialog(
    onDismiss: () -> Unit,
    onCreateBlank: (title: String, pages: Int, preset: PageSizePreset, landscape: Boolean) -> Unit,
    onCreateText: (title: String, body: String, preset: PageSizePreset) -> Unit
) {
    var tab by remember { mutableIntStateOf(0) }
    var title by remember { mutableStateOf("Untitled Document") }
    var pageCount by remember { mutableStateOf("1") }
    var selectedPreset by remember { mutableStateOf(PageSizePreset.A4) }
    var landscape by remember { mutableStateOf(false) }
    var textBody by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create New PDF", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TabRow(selectedTabIndex = tab) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Blank PDF") })
                    Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Text to PDF") })
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Document Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Page Size", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(PageSizePreset.A4, PageSizePreset.A5, PageSizePreset.LETTER, PageSizePreset.LEGAL).forEach { preset ->
                        FilterChip(
                            selected = selectedPreset == preset,
                            onClick = { selectedPreset = preset },
                            label = { Text(preset.name) }
                        )
                    }
                }

                if (tab == 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = pageCount,
                            onValueChange = { pageCount = it.filter { ch -> ch.isDigit() }.take(2) },
                            label = { Text("Pages (1-50)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Landscape", style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.width(6.dp))
                            Switch(checked = landscape, onCheckedChange = { landscape = it })
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = textBody,
                        onValueChange = { textBody = it },
                        label = { Text("Document Content (English / Hindi supported)") },
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (tab == 0) {
                        onCreateBlank(title, (pageCount.toIntOrNull() ?: 1).coerceIn(1, 50), selectedPreset, landscape)
                    } else {
                        onCreateText(title, textBody, selectedPreset)
                    }
                    onDismiss()
                },
                modifier = Modifier.testTag("confirm_create_pdf_btn")
            ) {
                Text("Create PDF")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun SignatureVerificationDialog(
    report: SignatureVerificationReport,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Digital Signature Report", style = MaterialTheme.typography.titleLarge)
                Text(
                    "${report.fileName} • ${report.totalSignatures} signature(s)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            if (report.items.isEmpty()) {
                Text(
                    "No cryptographic digital signatures were found in this PDF. Note: Drawn or stamped visual signatures are graphic layers and not cryptographic signatures.",
                    style = MaterialTheme.typography.bodyMedium
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(report.items) { item ->
                        SignatureVerificationCard(item)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun SignatureVerificationCard(item: SignatureVerificationItem) {
    val (badgeColor, badgeIcon) = when (item.outcome) {
        SignatureOutcome.VALID_AND_TRUSTED -> StatusVerifiedGreen to Icons.Filled.VerifiedUser
        SignatureOutcome.VALID_BUT_UNTRUSTED,
        SignatureOutcome.EXPIRED_CERTIFICATE,
        SignatureOutcome.UNABLE_TO_VERIFY -> StatusWarningAmber to Icons.Filled.Warning
        SignatureOutcome.INVALID,
        SignatureOutcome.DOCUMENT_MODIFIED,
        SignatureOutcome.REVOKED_CERTIFICATE -> StatusInvalidRed to Icons.Filled.Error
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(badgeIcon, contentDescription = item.outcome.label, tint = badgeColor, modifier = Modifier.size(20.dp))
                Text(
                    text = item.outcome.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = badgeColor,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(item.summaryExplanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            KeyValueLine("Signer", item.signerName)
            KeyValueLine("Issuer", item.issuerName)
            KeyValueLine("Cryptographic Math", if (item.cryptographicValid) "Valid" else "Invalid / Failed")
            KeyValueLine("Document Integrity", if (item.coversWholeDocument) "Unchanged since signing" else "Modified / bytes appended after signing")
            KeyValueLine("Certificate Trust", if (item.trustedBySystemStore) "Trusted (${item.trustPolicyName})" else "Not trusted (${item.trustPolicyName})")
            KeyValueLine("Certificate Expiry", if (item.certificateExpired) "Expired (${item.validUntil ?: "Unknown"})" else "Valid until ${item.validUntil ?: "Unknown"}")
            KeyValueLine("Timestamp", item.timestampDetails)
            KeyValueLine("Revocation (OCSP/CRL)", item.revocationStatus)
            KeyValueLine("Long-Term Validation", item.ltvDetails)
            if (!item.reason.isNullOrBlank()) KeyValueLine("Reason", item.reason)
            if (!item.location.isNullOrBlank()) KeyValueLine("Location", item.location)
            KeyValueLine("Serial", item.serialNumber)
        }
    }
}

@Composable
private fun KeyValueLine(key: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(key, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun DrawVisualSignatureDialog(
    onDismiss: () -> Unit,
    onSaveSignature: (label: String, bitmap: Bitmap) -> Unit
) {
    var modeTab by remember { mutableIntStateOf(0) }
    var label by remember { mutableStateOf("My Signature") }
    var typedName by remember { mutableStateOf("") }
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Create Visual Signature", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Visual appearance only — not a cryptographic digital certificate.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TabRow(selectedTabIndex = modeTab) {
                    Tab(selected = modeTab == 0, onClick = { modeTab = 0 }, text = { Text("Draw") })
                    Tab(selected = modeTab == 1, onClick = { modeTab = 1 }, text = { Text("Type") })
                }
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (modeTab == 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White)
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragStart = { offset -> currentStroke = listOf(offset) },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        currentStroke = currentStroke + change.position
                                    },
                                    onDragEnd = {
                                        if (currentStroke.size > 1) strokes.add(currentStroke)
                                        currentStroke = emptyList()
                                    }
                                )
                            }
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val drawList = strokes + listOf(currentStroke)
                            drawList.forEach { pts ->
                                if (pts.size >= 2) {
                                    val path = Path().apply {
                                        moveTo(pts.first().x, pts.first().y)
                                        pts.drop(1).forEach { lineTo(it.x, it.y) }
                                    }
                                    drawPath(
                                        path = path,
                                        color = Color(0xFF141923),
                                        style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                    )
                                }
                            }
                        }
                        if (strokes.isEmpty() && currentStroke.isEmpty()) {
                            Text(
                                "Sign here with finger or stylus",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.Gray,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = { strokes.clear(); currentStroke = emptyList() }) {
                            Text("Clear")
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = typedName,
                        onValueChange = { typedName = it },
                        label = { Text("Full Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Surface(
                        color = Color.White,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(96.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = typedName.ifBlank { "Preview Signature" },
                                style = MaterialTheme.typography.headlineMedium.copy(fontStyle = FontStyle.Italic),
                                color = Color(0xFF141923)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val bmp = Bitmap.createBitmap(600, 220, Bitmap.Config.ARGB_8888)
                    val canvas = AndroidCanvas(bmp)
                    canvas.drawColor(AndroidColor.TRANSPARENT)
                    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                        color = AndroidColor.rgb(20, 25, 35)
                        strokeWidth = 7f
                        style = AndroidPaint.Style.STROKE
                        strokeCap = AndroidPaint.Cap.ROUND
                        strokeJoin = AndroidPaint.Join.ROUND
                    }
                    if (modeTab == 0) {
                        val allPts = strokes.flatten()
                        if (allPts.isNotEmpty()) {
                            val minX = allPts.minOf { it.x }
                            val maxX = allPts.maxOf { it.x }.coerceAtLeast(minX + 10f)
                            val minY = allPts.minOf { it.y }
                            val maxY = allPts.maxOf { it.y }.coerceAtLeast(minY + 10f)
                            val scale = minOf(540f / (maxX - minX), 170f / (maxY - minY))
                            for (stroke in strokes) {
                                if (stroke.size < 2) continue
                                val path = AndroidPath()
                                path.moveTo((stroke.first().x - minX) * scale + 30f, (stroke.first().y - minY) * scale + 25f)
                                stroke.drop(1).forEach { pt ->
                                    path.lineTo((pt.x - minX) * scale + 30f, (pt.y - minY) * scale + 25f)
                                }
                                canvas.drawPath(path, paint)
                            }
                        }
                    } else {
                        paint.style = AndroidPaint.Style.FILL
                        paint.textSize = 68f
                        paint.typeface = android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.ITALIC)
                        canvas.drawText(typedName.ifBlank { label }, 32f, 138f, paint)
                    }
                    onSaveSignature(label, bmp)
                    onDismiss()
                },
                enabled = (modeTab == 0 && strokes.isNotEmpty()) || (modeTab == 1 && typedName.isNotBlank())
            ) {
                Text("Save Signature")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
