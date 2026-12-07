package com.offlinepdf.studio.feature.reader

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.AutoFixOff
import androidx.compose.material.icons.outlined.BorderColor
import androidx.compose.material.icons.outlined.BrandingWatermark
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.CropSquare
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.FormatUnderlined
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.HorizontalRule
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.outlined.StrikethroughS
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.offlinepdf.studio.core.pdf.AcroFieldKind
import com.offlinepdf.studio.core.pdf.PdfAnnotationTool
import com.offlinepdf.studio.core.pdf.PdfCompressPreset
import com.offlinepdf.studio.core.pdf.PdfEditAnnotation
import com.offlinepdf.studio.core.pdf.PdfMarkupKind
import com.offlinepdf.studio.core.pdf.PdfNormPoint
import com.offlinepdf.studio.core.pdf.PdfShapeKind
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private val OverlayBarBg = Color(0xFF14161A)
private val OverlayStripBg = Color(0xFF171A21)
private val OverlayOptionsBg = Color(0xFF151821)
private val OverlayAccent = Color(0xFF2B84F6)

@Composable
internal fun ReaderEditTopBar(
    state: PdfEditorUiState,
    currentPage: Int,
    pageCount: Int,
    onCloseEditMode: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit = {},
    onShowInfo: () -> Unit = {}
) {
    var showMoreMenu by remember { mutableStateOf(false) }

    Surface(
        color = OverlayBarBg,
        shadowElevation = 6.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(48.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onCloseEditMode,
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Done Editing",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(
                    text = state.documentTitle,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val statusTag = if (state.hasUnsavedChanges || state.hasDraftEdits) {
                    "Editing • Unsaved"
                } else {
                    "Editing • Page ${currentPage + 1}/${pageCount.coerceAtLeast(1)}"
                }
                Text(
                    text = statusTag,
                    color = if (state.hasUnsavedChanges || state.hasDraftEdits) Color(0xFF4ADE80) else Color(0xFF9CA3AF),
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }
            IconButton(
                onClick = onUndo,
                enabled = state.canUndo,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.Undo,
                    contentDescription = "Undo",
                    tint = if (state.canUndo) Color.White else Color(0xFF4B5563),
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = onRedo,
                enabled = state.canRedo,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.Redo,
                    contentDescription = "Redo",
                    tint = if (state.canRedo) Color.White else Color(0xFF4B5563),
                    modifier = Modifier.size(20.dp)
                )
            }
            // Compact Save button right before 3-dot overflow menu
            Surface(
                onClick = onSave,
                shape = RoundedCornerShape(10.dp),
                color = OverlayAccent,
                modifier = Modifier.padding(start = 2.dp, end = 2.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(Icons.Outlined.Save, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                    Text("Save", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                }
            }
            Box {
                IconButton(
                    onClick = { showMoreMenu = true },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "More options", tint = Color.White, modifier = Modifier.size(20.dp))
                }
                DropdownMenu(
                    expanded = showMoreMenu,
                    onDismissRequest = { showMoreMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Save As Copy") },
                        leadingIcon = { Icon(Icons.Outlined.Save, null) },
                        onClick = { showMoreMenu = false; onSave() }
                    )
                    DropdownMenuItem(
                        text = { Text("Share PDF") },
                        leadingIcon = { Icon(Icons.Outlined.Share, null) },
                        onClick = { showMoreMenu = false; onShare() }
                    )
                    DropdownMenuItem(
                        text = { Text("Document Info") },
                        leadingIcon = { Icon(Icons.Outlined.Info, null) },
                        onClick = { showMoreMenu = false; onShowInfo() }
                    )
                }
            }
        }
    }
}

private enum class PenOptionGroup { NONE, TYPE, SIZE, COLOR }

@Composable
internal fun ReaderEditBottomDock(
    state: PdfEditorUiState,
    viewModel: PdfEditorViewModel,
    onPickImage: () -> Unit,
    onReplaceImage: () -> Unit,
    onPickMergePdf: () -> Unit,
    onVerifySignature: () -> Unit
) {
    val isTypingInline = state.inlineEditingTextId != null
    var activePenGroup by remember { mutableStateOf(PenOptionGroup.NONE) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(OverlayBarBg)
            .imePadding()
            .navigationBarsPadding()
    ) {
        // 1. Contextual Property / Options Bar (Selected Text/Image formatting OR Pen Type|Size|Color OR Color Palette)
        val selObj = state.selectedAnnotation
        var showAlignRow by remember { mutableStateOf(false) }
        val hasSelectedFormatObj = selObj is PdfEditAnnotation.FreeText || selObj is PdfEditAnnotation.ImageStamp
        val isPenActive = state.activeTool == PdfAnnotationTool.PEN
        val showStandardOptions = !isPenActive && state.activeTool != PdfAnnotationTool.PAN && state.activeTool != PdfAnnotationTool.ERASER

        AnimatedVisibility(
            visible = hasSelectedFormatObj || isPenActive || showStandardOptions,
            enter = slideInVertically(tween(180)) { it / 2 } + fadeIn(tween(180)),
            exit = slideOutVertically(tween(150)) { it / 2 } + fadeOut(tween(150))
        ) {
            Column(modifier = Modifier.fillMaxWidth().background(OverlayOptionsBg)) {
                // Selected Text or Image Layer Formatting Bar
                if (hasSelectedFormatObj) {
                    if (selObj is PdfEditAnnotation.FreeText && showAlignRow) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
                        ) {
                            OverlayMiniPill("Left", selObj.alignment == 0) { viewModel.setSelectedTextAlignment(0) }
                            OverlayMiniPill("Center", selObj.alignment == 1) { viewModel.setSelectedTextAlignment(1) }
                            OverlayMiniPill("Right", selObj.alignment == 2) { viewModel.setSelectedTextAlignment(2) }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (selObj is PdfEditAnnotation.FreeText) {
                            OverlayMiniPill("Edit", true) { viewModel.startInlineEditOnAnnotation(selObj.id) }
                            OverlayMiniPill("B", selObj.isBold) { viewModel.toggleSelectedTextBold() }
                            OverlayMiniPill("I", selObj.isItalic) { viewModel.toggleSelectedTextItalic() }
                            OverlayMiniPill("U", selObj.isUnderline) { viewModel.toggleSelectedTextUnderline() }
                            OverlayMiniPill("A-", false) { viewModel.adjustSelectedTextFontSize(-2f) }
                            OverlayMiniPill("${selObj.fontSizePt.toInt()}pt", false) { viewModel.adjustSelectedTextFontSize(2f) }
                            OverlayMiniPill("A+", false) { viewModel.adjustSelectedTextFontSize(2f) }
                            OverlayMiniPill("Ag: ${selObj.fontFamily}", false) { viewModel.cycleSelectedTextFontFamily() }
                            OverlayMiniPill("Align", showAlignRow) { showAlignRow = !showAlignRow }
                        } else if (selObj is PdfEditAnnotation.ImageStamp) {
                            OverlayMiniPill("Replace", true) { onReplaceImage() }
                            OverlayMiniPill("↺ -90°", false) { viewModel.rotateSelectedObject(-90f) }
                            OverlayMiniPill("↻ +90°", false) { viewModel.rotateSelectedObject(90f) }
                            OverlayMiniPill("100%", selObj.opacity >= 0.95f) { viewModel.setSelectedObjectOpacity(1.0f) }
                            OverlayMiniPill("70%", selObj.opacity in 0.6f..0.85f) { viewModel.setSelectedObjectOpacity(0.70f) }
                            OverlayMiniPill("40%", selObj.opacity < 0.6f) { viewModel.setSelectedObjectOpacity(0.40f) }
                        }
                        OverlayMiniPill("Duplicate", false) { viewModel.duplicateSelectedObject() }
                        OverlayMiniPill("Delete", false, isDanger = true) { viewModel.deleteSelectedObject() }
                    }
                }

                // Pen Expandable 3-Option Sub-Menu: Type | Size | Color (slides siblings smoothly when expanded!)
                if (isPenActive) {
                    val penPalette = listOf(
                        android.graphics.Color.parseColor("#111827"),
                        android.graphics.Color.parseColor("#FF5252"),
                        android.graphics.Color.parseColor("#2B84F6"),
                        android.graphics.Color.parseColor("#4CAF50"),
                        android.graphics.Color.parseColor("#FFEB3B"),
                        android.graphics.Color.parseColor("#FF9800"),
                        android.graphics.Color.parseColor("#9C27B0")
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // 1. TYPE Pill + expandable Pencil | Pen | Marker | Brush
                        OverlayMiniPill(
                            label = "Type: ${state.activePenType.label}",
                            active = activePenGroup == PenOptionGroup.TYPE
                        ) {
                            activePenGroup = if (activePenGroup == PenOptionGroup.TYPE) PenOptionGroup.NONE else PenOptionGroup.TYPE
                        }
                        AnimatedVisibility(visible = activePenGroup == PenOptionGroup.TYPE) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                EditorPenType.entries.forEach { pType ->
                                    OverlayMiniPill(
                                        label = pType.label,
                                        active = state.activePenType == pType
                                    ) {
                                        viewModel.selectPenType(pType)
                                    }
                                }
                            }
                        }

                        // 2. SIZE Pill + expandable S | M | L | XL
                        OverlayMiniPill(
                            label = "Size",
                            active = activePenGroup == PenOptionGroup.SIZE
                        ) {
                            activePenGroup = if (activePenGroup == PenOptionGroup.SIZE) PenOptionGroup.NONE else PenOptionGroup.SIZE
                        }
                        AnimatedVisibility(visible = activePenGroup == PenOptionGroup.SIZE) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                listOf("S" to 1.5f, "M" to 3.0f, "L" to 5.5f, "XL" to 8.0f).forEach { (lbl, w) ->
                                    OverlayMiniPill(
                                        label = lbl,
                                        active = kotlin.math.abs(state.strokeWidthPt - w) < 0.6f
                                    ) {
                                        viewModel.setStrokeWidth(w)
                                    }
                                }
                            }
                        }

                        // 3. COLOR Pill + expandable 7 color dots
                        OverlayMiniPill(
                            label = "Color",
                            active = activePenGroup == PenOptionGroup.COLOR
                        ) {
                            activePenGroup = if (activePenGroup == PenOptionGroup.COLOR) PenOptionGroup.NONE else PenOptionGroup.COLOR
                        }
                        AnimatedVisibility(visible = activePenGroup == PenOptionGroup.COLOR) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                penPalette.forEach { argb ->
                                    val sel = state.activeColorArgb == argb
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(Color(argb))
                                            .border(if (sel) 2.5.dp else 1.dp, if (sel) Color.White else Color(0xFF64748B), CircleShape)
                                            .clickable { viewModel.selectColor(argb) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Standard Color / Size Bar for Highlight, Underline, Strike, Shapes, Text, Signature
                if (showStandardOptions) {
                    val palette = listOf(
                        android.graphics.Color.parseColor("#FFEB3B"),
                        android.graphics.Color.parseColor("#FF5252"),
                        android.graphics.Color.parseColor("#2B84F6"),
                        android.graphics.Color.parseColor("#4CAF50"),
                        android.graphics.Color.parseColor("#FF9800"),
                        android.graphics.Color.parseColor("#9C27B0"),
                        android.graphics.Color.parseColor("#111827")
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        palette.forEach { argb ->
                            val sel = state.activeColorArgb == argb
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(if (sel) 2.5.dp else 1.dp, if (sel) Color.White else Color(0xFF64748B), CircleShape)
                                    .clickable { viewModel.selectColor(argb) }
                            )
                        }
                        if (state.activeTool in setOf(PdfAnnotationTool.RECTANGLE, PdfAnnotationTool.CIRCLE, PdfAnnotationTool.LINE, PdfAnnotationTool.ARROW, PdfAnnotationTool.REDACT)) {
                            Spacer(Modifier.width(4.dp))
                            listOf("S" to 1.8f, "M" to 3.0f, "L" to 5.2f).forEach { (lbl, w) ->
                                val sel = kotlin.math.abs(state.strokeWidthPt - w) < 0.5f
                                Surface(
                                    onClick = { viewModel.setStrokeWidth(w) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (sel) OverlayAccent else Color(0xFF282A32)
                                ) {
                                    Text(lbl, color = Color.White, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                                }
                            }
                        }
                        if (state.activeTool in setOf(PdfAnnotationTool.TEXT, PdfAnnotationTool.FILL_TEXT)) {
                            Spacer(Modifier.width(4.dp))
                            listOf("A-" to 11f, "A" to 14f, "A+" to 20f).forEach { (lbl, sz) ->
                                val sel = kotlin.math.abs(state.fontSizePt - sz) < 1f
                                Surface(
                                    onClick = { viewModel.setFontSize(sz) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (sel) OverlayAccent else Color(0xFF282A32)
                                ) {
                                    Text(lbl, color = Color.White, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                                }
                            }
                        }
                        if (state.activeTool == PdfAnnotationTool.SIGNATURE) {
                            Spacer(Modifier.width(4.dp))
                            Surface(
                                onClick = { viewModel.openSignaturePad(true) },
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0xFF282A32)
                            ) {
                                Text(
                                    text = if (state.hasSavedSignature) "Change Sign" else "Draw Sign",
                                    color = OverlayAccent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Compact Done Bar while inline keyboard is open
        if (isTypingInline) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .background(OverlayBarBg)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Typing directly on page", color = Color(0xFF9CA3AF), fontSize = 12.sp)
                Surface(
                    onClick = { viewModel.finishInlineTextEdit() },
                    shape = RoundedCornerShape(10.dp),
                    color = OverlayAccent
                ) {
                    Text(
                        text = "Done",
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // 2. 72dp Horizontally Scrollable Sub-Menu Tool Strip (auto-hides while inline keyboard is open)
        AnimatedVisibility(visible = !isTypingInline) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .background(OverlayStripBg)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (state.activeCategory) {
                    // Clean 5-Tool Edit Sub-Menu: Highlight | Underline | Strike | Pen | Eraser
                    // (Native PDF text & image boxes are auto-detected automatically in Edit mode!)
                    EditorCategory.EDIT -> {
                        OverlayToolChip(Icons.Outlined.BorderColor, "Highlight", state.activeTool == PdfAnnotationTool.HIGHLIGHT) {
                            activePenGroup = PenOptionGroup.NONE
                            viewModel.selectTool(PdfAnnotationTool.HIGHLIGHT)
                        }
                        OverlayToolChip(Icons.Outlined.FormatUnderlined, "Underline", state.activeTool == PdfAnnotationTool.UNDERLINE) {
                            activePenGroup = PenOptionGroup.NONE
                            viewModel.selectTool(PdfAnnotationTool.UNDERLINE)
                        }
                        OverlayToolChip(Icons.Outlined.StrikethroughS, "Strike", state.activeTool == PdfAnnotationTool.STRIKETHROUGH) {
                            activePenGroup = PenOptionGroup.NONE
                            viewModel.selectTool(PdfAnnotationTool.STRIKETHROUGH)
                        }
                        OverlayToolChip(Icons.Outlined.Draw, "Pen", state.activeTool == PdfAnnotationTool.PEN) {
                            activePenGroup = PenOptionGroup.NONE
                            viewModel.selectTool(PdfAnnotationTool.PEN)
                        }
                        OverlayToolChip(Icons.Outlined.AutoFixOff, "Eraser", state.activeTool == PdfAnnotationTool.ERASER) {
                            activePenGroup = PenOptionGroup.NONE
                            viewModel.selectTool(PdfAnnotationTool.ERASER)
                        }
                    }
                    EditorCategory.PAGES -> {
                        OverlayToolChip(Icons.Outlined.GridView, "Organize", false) { viewModel.openPagesOrganizer() }
                        OverlayToolChip(Icons.Outlined.NoteAdd, "Blank", false) { viewModel.appendBlankPageToDraft() }
                        OverlayToolChip(Icons.Outlined.Layers, "Merge", false, onPickMergePdf)
                        OverlayToolChip(Icons.Outlined.ContentCut, "Split", false) { viewModel.showSplitDialog(true) }
                        OverlayToolChip(Icons.Outlined.FormatListNumbered, "Page Nos", false) { viewModel.showPageNumbersDialog(true) }
                    }
                    EditorCategory.INSERT -> {
                        OverlayToolChip(Icons.Outlined.TextFields, "Text", state.activeTool == PdfAnnotationTool.TEXT) { viewModel.selectTool(PdfAnnotationTool.TEXT) }
                        OverlayToolChip(Icons.Outlined.Image, "Image", false, onPickImage)
                        OverlayToolChip(Icons.Outlined.Gesture, "Sign", state.activeTool == PdfAnnotationTool.SIGNATURE) { viewModel.selectTool(PdfAnnotationTool.SIGNATURE) }
                        OverlayToolChip(Icons.Outlined.DateRange, "Date", false) { viewModel.insertTodayDateStamp() }
                        OverlayToolChip(Icons.Outlined.Check, "Tick", state.activeTool == PdfAnnotationTool.CHECKMARK) { viewModel.selectTool(PdfAnnotationTool.CHECKMARK) }
                        OverlayToolChip(Icons.Outlined.Close, "Cross", state.activeTool == PdfAnnotationTool.CROSS) { viewModel.selectTool(PdfAnnotationTool.CROSS) }
                        OverlayToolChip(Icons.AutoMirrored.Outlined.ArrowForward, "Arrow", state.activeTool == PdfAnnotationTool.ARROW) { viewModel.selectTool(PdfAnnotationTool.ARROW) }
                        OverlayToolChip(Icons.Outlined.HorizontalRule, "Line", state.activeTool == PdfAnnotationTool.LINE) { viewModel.selectTool(PdfAnnotationTool.LINE) }
                        OverlayToolChip(Icons.Outlined.CropSquare, "Box", state.activeTool == PdfAnnotationTool.RECTANGLE) { viewModel.selectTool(PdfAnnotationTool.RECTANGLE) }
                        OverlayToolChip(Icons.Outlined.Circle, "Circle", state.activeTool == PdfAnnotationTool.CIRCLE) { viewModel.selectTool(PdfAnnotationTool.CIRCLE) }
                        OverlayToolChip(Icons.Outlined.StickyNote2, "Note", state.activeTool == PdfAnnotationTool.NOTE) { viewModel.selectTool(PdfAnnotationTool.NOTE) }
                        OverlayToolChip(Icons.Outlined.BrandingWatermark, "Watermark", false) { viewModel.showWatermarkDialog(true) }
                    }
                    EditorCategory.PROTECT -> {
                        OverlayToolChip(Icons.Outlined.VerifiedUser, "Verify", false, onVerifySignature)
                        OverlayToolChip(Icons.Outlined.Title, "Fill Form", false) { viewModel.openAcroFormSheet() }
                        OverlayToolChip(Icons.Outlined.AutoFixOff, "Redact", false) { viewModel.showPermanentRedactDialog(true) }
                        OverlayToolChip(Icons.Outlined.Lock, "Protect", false) { viewModel.showProtectDialog(true) }
                        OverlayToolChip(Icons.Outlined.LockOpen, "Unlock", false) { viewModel.showUnlockDialog(true) }
                        OverlayToolChip(Icons.Outlined.Info, "Metadata", false) { viewModel.openMetadataDialog() }
                    }
                    EditorCategory.TOOLS -> {
                        OverlayToolChip(Icons.Outlined.TextFields, "OCR", false) { viewModel.openTextAndOcrSheet(autoRunOcr = true) }
                        OverlayToolChip(Icons.Outlined.Description, "To Text", false) { viewModel.openTextAndOcrSheet(autoRunOcr = false) }
                        OverlayToolChip(Icons.Outlined.Compress, "Compress", false) { viewModel.showCompressDialog(true) }
                        OverlayToolChip(Icons.Outlined.Image, "To JPG", false) { viewModel.showExportImagesDialog(true) }
                        OverlayToolChip(Icons.Outlined.Print, "Print", false) { viewModel.requestPrintCurrentPdf() }
                    }
                }
            }
        }

        // 3. Fixed 56dp Bottom 5-Tab Bar: Edit | Pages | Insert | Protect | Tools
        AnimatedVisibility(visible = !isTypingInline) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .background(OverlayBarBg)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val tabs = listOf(
                    Triple(EditorCategory.EDIT, Icons.Outlined.Edit, "Edit"),
                    Triple(EditorCategory.PAGES, Icons.Outlined.Layers, "Pages"),
                    Triple(EditorCategory.INSERT, Icons.Outlined.AddCircleOutline, "Insert"),
                    Triple(EditorCategory.PROTECT, Icons.Outlined.VerifiedUser, "Protect"),
                    Triple(EditorCategory.TOOLS, Icons.Outlined.Build, "Tools")
                )
                tabs.forEach { (cat, icon, label) ->
                    val selected = state.activeCategory == cat
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { viewModel.selectCategory(cat) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) OverlayAccent.copy(alpha = 0.22f) else Color.Transparent)
                                .padding(horizontal = 14.dp, vertical = 3.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = label,
                                tint = if (selected) OverlayAccent else Color(0xFF9CA3AF),
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = label,
                            color = if (selected) Color.White else Color(0xFF9CA3AF),
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OverlayToolChip(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) OverlayAccent else Color(0xFF232733),
        modifier = Modifier.size(64.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(24.dp))
            Spacer(Modifier.height(4.dp))
            Text(
                text = label,
                color = if (selected) Color.White else Color(0xFFD1D5DB),
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun OverlayMiniPill(label: String, active: Boolean, isDanger: Boolean = false, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = when {
            isDanger -> Color(0xFF3B1519)
            active -> OverlayAccent
            else -> Color(0xFF282C38)
        }
    ) {
        Text(
            text = label,
            color = if (isDanger) Color(0xFFFF8A80) else Color.White,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

/**
 * Renders all PdfEditAnnotation items directly onto a continuous-scroll Reader page Canvas.
 */
internal fun DrawScope.drawPageAnnotationsOverlay(
    annotations: List<PdfEditAnnotation>,
    imageBitmaps: Map<String, Bitmap>,
    selectedAnnotationId: String?,
    inlineEditingTextId: String? = null
) {
    fun px(x: Float) = x * size.width
    fun py(y: Float) = y * size.height

    annotations.forEach { annot ->
        val color = Color(annot.colorArgb)
        when (annot) {
            is PdfEditAnnotation.Markup -> {
                val l = px(annot.leftNorm); val r = px(annot.rightNorm)
                val t = py(annot.topNorm); val b = py(annot.bottomNorm)
                when (annot.kind) {
                    PdfMarkupKind.HIGHLIGHT -> drawRect(color.copy(alpha = 0.36f), Offset(l, t), Size(max(4f, r - l), max(4f, b - t)))
                    PdfMarkupKind.UNDERLINE -> drawLine(color, Offset(l, b), Offset(r, b), strokeWidth = 2.6.dp.toPx(), cap = StrokeCap.Round)
                    PdfMarkupKind.STRIKETHROUGH -> {
                        val midY = (t + b) / 2f
                        drawLine(color, Offset(l, midY), Offset(r, midY), strokeWidth = 2.4.dp.toPx(), cap = StrokeCap.Round)
                    }
                }
            }
            is PdfEditAnnotation.Ink -> {
                val sw = (annot.strokeWidthPt * (size.width / 595f)).coerceAtLeast(2.2f)
                annot.strokes.forEach { s ->
                    if (s.size >= 2) {
                        val path = Path().apply {
                            moveTo(px(s.first().x), py(s.first().y))
                            for (i in 1 until s.size) lineTo(px(s[i].x), py(s[i].y))
                        }
                        drawPath(path, color.copy(alpha = annot.opacity), style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
            }
            is PdfEditAnnotation.Shape -> {
                val sw = (annot.strokeWidthPt * (size.width / 595f)).coerceAtLeast(2.2f)
                val sx = px(annot.startXNorm); val sy = py(annot.startYNorm)
                val ex = px(annot.endXNorm); val ey = py(annot.endYNorm)
                when (annot.kind) {
                    PdfShapeKind.RECTANGLE -> drawRect(color, Offset(min(sx, ex), min(sy, ey)), Size(max(2f, kotlin.math.abs(ex - sx)), max(2f, kotlin.math.abs(ey - sy))), style = Stroke(sw))
                    PdfShapeKind.CIRCLE -> drawOval(color, Offset(min(sx, ex), min(sy, ey)), Size(max(2f, kotlin.math.abs(ex - sx)), max(2f, kotlin.math.abs(ey - sy))), style = Stroke(sw))
                    PdfShapeKind.LINE -> drawLine(color, Offset(sx, sy), Offset(ex, ey), strokeWidth = sw, cap = StrokeCap.Round)
                    PdfShapeKind.ARROW -> {
                        drawLine(color, Offset(sx, sy), Offset(ex, ey), strokeWidth = sw, cap = StrokeCap.Round)
                        val angle = atan2((ey - sy).toDouble(), (ex - sx).toDouble())
                        val headLen = (14f * (size.width / 595f)).coerceAtLeast(10f)
                        val a1 = angle - Math.PI / 6
                        val a2 = angle + Math.PI / 6
                        drawLine(color, Offset(ex, ey), Offset((ex - headLen * cos(a1)).toFloat(), (ey - headLen * sin(a1)).toFloat()), strokeWidth = sw, cap = StrokeCap.Round)
                        drawLine(color, Offset(ex, ey), Offset((ex - headLen * cos(a2)).toFloat(), (ey - headLen * sin(a2)).toFloat()), strokeWidth = sw, cap = StrokeCap.Round)
                    }
                }
            }
            is PdfEditAnnotation.StickyNote -> {
                val cx = px(annot.xNorm); val cy = py(annot.yNorm)
                val sz = 20.dp.toPx()
                drawRect(color, Offset(cx - sz / 2f, cy - sz / 2f), Size(sz, sz))
                drawRect(Color(0xFF111827), Offset(cx - sz / 2f, cy - sz / 2f), Size(sz, sz), style = Stroke(1.5.dp.toPx()))
            }
            is PdfEditAnnotation.FreeText -> {
                if (annot.id == inlineEditingTextId) return@forEach
                val x = px(annot.xNorm); val y = py(annot.yNorm)
                val textPx = (annot.fontSizePt * (size.width / 595f)).coerceIn(11f, 64f)
                if (annot.bgColorArgb != 0) {
                    val bw = (annot.widthNorm * size.width).coerceAtLeast(textPx * 2f)
                    val bh = (annot.heightNorm * size.height).coerceAtLeast(textPx * 1.4f)
                    drawRect(Color(annot.bgColorArgb), Offset(x, y - textPx), Size(bw, bh))
                }
                drawContext.canvas.nativeCanvas.apply {
                    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        this.color = annot.colorArgb
                        textSize = textPx
                        isFakeBoldText = annot.isBold
                        textSkewX = if (annot.isItalic) -0.2f else 0f
                        isUnderlineText = annot.isUnderline
                    }
                    annot.text.split("\n").forEachIndexed { idx, line ->
                        drawText(line, x, y + idx * (textPx * 1.25f), paint)
                    }
                }
                if (annot.id == selectedAnnotationId) {
                    drawRect(
                        OverlayAccent,
                        Offset(x - 4f, y - textPx),
                        Size((annot.widthNorm * size.width).coerceAtLeast(48f), (annot.heightNorm * size.height).coerceAtLeast(textPx * 1.4f)),
                        style = Stroke(2.dp.toPx())
                    )
                }
            }
            is PdfEditAnnotation.ImageStamp -> {
                val bmp = imageBitmaps[annot.imagePath]
                if (bmp != null && !bmp.isRecycled) {
                    val l = px(annot.leftNorm).roundToInt()
                    val t = py(annot.topNorm).roundToInt()
                    val w = max(12, (px(annot.rightNorm) - l).roundToInt())
                    val h = max(12, (py(annot.bottomNorm) - t).roundToInt())
                    drawImage(
                        image = bmp.asImageBitmap(),
                        dstOffset = IntOffset(l, t),
                        dstSize = IntSize(w, h),
                        alpha = annot.opacity
                    )
                }
            }
        }
    }
}

/**
 * In-place dialogs & bottom sheets for the Reader Edit Overlay (reuses the exact untouched editing engines).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderEditOverlayDialogs(
    state: PdfEditorUiState,
    viewModel: PdfEditorViewModel,
    onExportTextUri: () -> Unit,
    onExportImagesUri: () -> Unit,
    onExportProtectedUri: () -> Unit
) {
    // 1. Add / Edit Text Dialog
    if (state.pendingTextTap != null) {
        var textInput by remember(state.editingTextId, state.pendingTextTap) { mutableStateOf(state.editingInitialText) }
        AlertDialog(
            onDismissRequest = { viewModel.dismissTextDialog() },
            title = { Text(if (state.editingTextId != null) "Edit Text" else "Add Text") },
            text = {
                OutlinedTextField(
                    value = textInput,
                    onValueChange = { textInput = it },
                    label = { Text("Enter text") },
                    maxLines = 4
                )
            },
            confirmButton = { TextButton(onClick = { viewModel.confirmAddText(textInput) }) { Text("Place") } },
            dismissButton = { TextButton(onClick = { viewModel.dismissTextDialog() }) { Text("Cancel") } }
        )
    }

    // 2. Add Sticky Note Dialog
    if (state.pendingNoteTap != null) {
        var noteInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { viewModel.dismissNoteDialog() },
            title = { Text("Add Sticky Note") },
            text = {
                OutlinedTextField(value = noteInput, onValueChange = { noteInput = it }, label = { Text("Comment") }, maxLines = 4)
            },
            confirmButton = { TextButton(onClick = { viewModel.confirmAddNote(noteInput) }) { Text("Add") } },
            dismissButton = { TextButton(onClick = { viewModel.dismissNoteDialog() }) { Text("Cancel") } }
        )
    }

    // 3. View Sticky Note Dialog
    state.activeStickyNote?.let { note ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissNoteDialog() },
            title = { Text("Sticky Note (Page ${note.pageIndex + 1})") },
            text = { Text(note.text) },
            confirmButton = { TextButton(onClick = { viewModel.dismissNoteDialog() }) { Text("Close") } },
            dismissButton = {
                TextButton(onClick = { viewModel.deleteAnnotationById(note.id) }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            }
        )
    }

    // 4. Signature Pad Sheet
    if (state.showSignaturePad) {
        val strokes = remember { mutableStateListOf<List<PdfNormPoint>>() }
        var liveStroke by remember { mutableStateOf<List<PdfNormPoint>>(emptyList()) }
        ModalBottomSheet(
            onDismissRequest = { viewModel.openSignaturePad(false) },
            containerColor = OverlayBarBg
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Draw Signature", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White)
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { pos ->
                                    liveStroke = listOf(PdfNormPoint((pos.x / size.width).coerceIn(0f, 1f), (pos.y / size.height).coerceIn(0f, 1f)))
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val pos = change.position
                                    liveStroke = liveStroke + PdfNormPoint((pos.x / size.width).coerceIn(0f, 1f), (pos.y / size.height).coerceIn(0f, 1f))
                                },
                                onDragEnd = {
                                    if (liveStroke.size >= 2) strokes.add(liveStroke)
                                    liveStroke = emptyList()
                                }
                            )
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        (strokes + listOf(liveStroke)).forEach { s ->
                            if (s.size >= 2) {
                                val p = Path().apply {
                                    moveTo(s.first().x * size.width, s.first().y * size.height)
                                    for (i in 1 until s.size) lineTo(s[i].x * size.width, s[i].y * size.height)
                                }
                                drawPath(p, Color(0xFF111827), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                            }
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(onClick = { strokes.clear(); liveStroke = emptyList() }) { Text("Clear") }
                    Spacer(Modifier.weight(1f))
                    Button(
                        enabled = strokes.isNotEmpty(),
                        onClick = { viewModel.saveReusableSignature(strokes.toList()) },
                        colors = ButtonDefaults.buttonColors(containerColor = OverlayAccent)
                    ) { Text("Done") }
                }
            }
        }
    }

    // 5. Comments & Objects Sheet
    if (state.showCommentsSheet) {
        ModalBottomSheet(
            onDismissRequest = { viewModel.openCommentsSheet(false) },
            containerColor = OverlayBarBg
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Objects (${state.annotations.size})", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                if (state.annotations.isEmpty()) {
                    Text("No objects added yet.", color = Color(0xFF9CA3AF), fontSize = 13.sp)
                } else {
                    state.annotations.forEach { annot ->
                        Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFF20222A), modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(annot::class.simpleName ?: "Object", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text("Page ${annot.pageIndex + 1}", color = Color(0xFF9CA3AF), fontSize = 11.sp)
                                }
                                IconButton(onClick = { viewModel.deleteAnnotationById(annot.id) }) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete", tint = Color(0xFFFF8A80))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // 6. Watermark Dialog
    if (state.showWatermarkDialog) {
        var text by remember { mutableStateOf("CONFIDENTIAL") }
        AlertDialog(
            onDismissRequest = { viewModel.showWatermarkDialog(false) },
            title = { Text("Add Watermark") },
            text = { OutlinedTextField(value = text, onValueChange = { text = it }, label = { Text("Watermark text") }, singleLine = true) },
            confirmButton = { Button(enabled = text.isNotBlank(), onClick = { viewModel.applyWatermarkInPlace(text, android.graphics.Color.parseColor("#64748B"), 25) }) { Text("Apply") } },
            dismissButton = { TextButton(onClick = { viewModel.showWatermarkDialog(false) }) { Text("Cancel") } }
        )
    }

    // 7. Page Numbers Dialog
    if (state.showPageNumbersDialog) {
        var header by remember { mutableStateOf("") }
        var footer by remember { mutableStateOf("Page {page} of {total}") }
        AlertDialog(
            onDismissRequest = { viewModel.showPageNumbersDialog(false) },
            title = { Text("Page Numbers & Header") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = header, onValueChange = { header = it }, label = { Text("Header (optional)") }, singleLine = true)
                    OutlinedTextField(value = footer, onValueChange = { footer = it }, label = { Text("Footer template") }, singleLine = true)
                }
            },
            confirmButton = { Button(onClick = { viewModel.applyPageNumbersInPlace(true, header, footer) }) { Text("Apply") } },
            dismissButton = { TextButton(onClick = { viewModel.showPageNumbersDialog(false) }) { Text("Cancel") } }
        )
    }

    // 8. Split Dialog
    if (state.showSplitDialog) {
        var range by remember { mutableStateOf("1-${state.pageCount.coerceAtLeast(1)}") }
        AlertDialog(
            onDismissRequest = { viewModel.showSplitDialog(false) },
            title = { Text("Split / Extract Pages") },
            text = { OutlinedTextField(value = range, onValueChange = { range = it }, label = { Text("e.g. 1-3, 5") }, singleLine = true) },
            confirmButton = { Button(enabled = range.isNotBlank(), onClick = { viewModel.applySplitInPlace(range) }) { Text("Apply") } },
            dismissButton = { TextButton(onClick = { viewModel.showSplitDialog(false) }) { Text("Cancel") } }
        )
    }

    // 9. Compress Dialog
    if (state.showCompressDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.showCompressDialog(false) },
            title = { Text("Compress PDF") },
            text = { Text("Choose compression level:") },
            confirmButton = { Button(onClick = { viewModel.applyCompressInPlace(PdfCompressPreset.BALANCED) }) { Text("Balanced") } },
            dismissButton = { TextButton(onClick = { viewModel.applyCompressInPlace(PdfCompressPreset.MAXIMUM) }) { Text("Strong") } }
        )
    }

    // 10. Protect Dialog
    if (state.showProtectDialog) {
        var pwd by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { viewModel.showProtectDialog(false) },
            title = { Text("Protect PDF (AES-256)") },
            text = { OutlinedTextField(value = pwd, onValueChange = { pwd = it }, label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true) },
            confirmButton = { Button(enabled = pwd.isNotBlank(), onClick = { viewModel.prepareProtectExport(pwd, pwd); onExportProtectedUri() }) { Text("Protect") } },
            dismissButton = { TextButton(onClick = { viewModel.showProtectDialog(false) }) { Text("Cancel") } }
        )
    }

    // 11. Unlock Dialog
    if (state.showUnlockDialog) {
        var pwd by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { viewModel.showUnlockDialog(false) },
            title = { Text("Unlock PDF") },
            text = { OutlinedTextField(value = pwd, onValueChange = { pwd = it }, label = { Text("Current Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true) },
            confirmButton = { Button(enabled = pwd.isNotBlank(), onClick = { viewModel.applyUnlockInPlace(pwd) }) { Text("Unlock") } },
            dismissButton = { TextButton(onClick = { viewModel.showUnlockDialog(false) }) { Text("Cancel") } }
        )
    }

    // 12. Metadata Dialog
    if (state.showMetadataDialog) {
        var title by remember(state.metadataInfo) { mutableStateOf(state.metadataInfo.title) }
        var author by remember(state.metadataInfo) { mutableStateOf(state.metadataInfo.author) }
        AlertDialog(
            onDismissRequest = { viewModel.closeMetadataDialog() },
            title = { Text("Edit Metadata") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true)
                    OutlinedTextField(value = author, onValueChange = { author = it }, label = { Text("Author") }, singleLine = true)
                }
            },
            confirmButton = { Button(onClick = { viewModel.applyMetadataInPlace(title, author, state.metadataInfo.subject, state.metadataInfo.keywords, false) }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { viewModel.closeMetadataDialog() }) { Text("Cancel") } }
        )
    }

    // 13. Permanent Redaction Dialog
    if (state.showPermanentRedactDialog) {
        var query by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { viewModel.showPermanentRedactDialog(false) },
            title = { Text("Permanent Redaction") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Removes matching text permanently across all pages.", fontSize = 12.sp)
                    OutlinedTextField(value = query, onValueChange = { query = it }, label = { Text("Text to redact") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    enabled = query.isNotBlank(),
                    onClick = { viewModel.runSearchAndRedactAllPages(query, isRegex = false, stripMetadata = true) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB3261E))
                ) { Text("Apply permanently") }
            },
            dismissButton = { TextButton(onClick = { viewModel.showPermanentRedactDialog(false) }) { Text("Cancel") } }
        )
    }

    // 14. AcroForm Sheet
    if (state.showAcroFormSheet) {
        ModalBottomSheet(onDismissRequest = { viewModel.closeAcroFormSheet() }, containerColor = OverlayBarBg) {
            Column(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Interactive Form Fields", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                if (state.acroFormFields.isEmpty()) {
                    Text("No native AcroForm fields found on this page.", color = Color(0xFF9CA3AF), fontSize = 13.sp)
                } else {
                    state.acroFormFields.forEach { field ->
                        if (field.kind == AcroFieldKind.CHECKBOX || field.kind == AcroFieldKind.RADIO) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = field.isChecked, onCheckedChange = { checked ->
                                    viewModel.toggleAcroFormCheck(field.pageIndex, field.widgetIndex, checked)
                                })
                                Text(field.label, color = Color.White, fontSize = 13.sp)
                            }
                        } else {
                            OutlinedTextField(
                                value = field.value,
                                onValueChange = { viewModel.updateAcroFormFieldValue(field.pageIndex, field.widgetIndex, it) },
                                label = { Text(field.label) },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                        }
                    }
                    Button(
                        onClick = { viewModel.applyAcroFormUpdatesToDraft(flattenForms = false) },
                        colors = ButtonDefaults.buttonColors(containerColor = OverlayAccent),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Save Form Fields") }
                }
            }
        }
    }

    // 15. Organize Pages Sheet
    if (state.showPagesOrganizerSheet) {
        ModalBottomSheet(onDismissRequest = { viewModel.closePagesOrganizer() }, containerColor = OverlayBarBg) {
            Column(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Organize Pages (${state.organizerThumbs.size})", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                state.organizerThumbs.forEachIndexed { idx, thumb ->
                    Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFF20222A), modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Page ${idx + 1}", color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            TextButton(onClick = { viewModel.rotateOrganizerThumb(thumb.id) }) { Text("Rotate") }
                            TextButton(onClick = { viewModel.duplicateOrganizerThumb(idx) }) { Text("Duplicate") }
                            TextButton(onClick = { viewModel.deleteOrganizerThumb(thumb.id) }) { Text("Delete", color = Color(0xFFFF8A80)) }
                        }
                    }
                }
                Button(
                    onClick = { viewModel.applyPagesOrganizerToDraft() },
                    colors = ButtonDefaults.buttonColors(containerColor = OverlayAccent),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Apply Page Changes") }
            }
        }
    }

    // 16. Text / OCR Sheet
    if (state.showTextOcrSheet) {
        ModalBottomSheet(onDismissRequest = { viewModel.closeTextAndOcrSheet() }, containerColor = OverlayBarBg) {
            Column(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Extract Text & Offline OCR", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("eng" to "English", "hin" to "Hindi", "eng+hin" to "EN + HI").forEach { (code, lbl) ->
                        FilterChip(selected = state.ocrLangCode == code, onClick = { viewModel.runOfflineOcrInPlace(code) }, label = { Text(lbl) })
                    }
                }
                Surface(shape = RoundedCornerShape(12.dp), color = Color(0xFF1A1C22), modifier = Modifier.fillMaxWidth().height(180.dp)) {
                    Text(
                        text = state.extractedTextOutput.ifBlank { "Tap a language above to run offline OCR." },
                        color = Color.White,
                        fontSize = 12.sp,
                        modifier = Modifier.verticalScroll(rememberScrollState()).padding(12.dp)
                    )
                }
                Button(onClick = onExportTextUri, modifier = Modifier.fillMaxWidth()) { Text("Export .TXT") }
            }
        }
    }

    // 17. Export Images Dialog
    if (state.showExportImagesDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.showExportImagesDialog(false) },
            title = { Text("Export Pages to JPG") },
            text = { Text("Export current page as high-resolution JPG image?") },
            confirmButton = { Button(onClick = { viewModel.showExportImagesDialog(false); onExportImagesUri() }) { Text("Export") } },
            dismissButton = { TextButton(onClick = { viewModel.showExportImagesDialog(false) }) { Text("Cancel") } }
        )
    }
}
