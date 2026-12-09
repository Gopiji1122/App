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
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.AutoFixOff
import androidx.compose.material.icons.outlined.BorderColor
import androidx.compose.material.icons.outlined.BrandingWatermark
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
import com.offlinepdf.studio.core.common.GoogleFontsPackManager
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.drawscope.withTransform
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
private enum class TextOptionGroup { NONE, FONT, STYLE, SIZE, COLOR, ALIGN, MORE }
private enum class ImageOptionGroup { NONE, TRANSFORM, OPACITY, MORE }
private enum class ShapeOptionGroup { NONE, SHAPE, SIZE, COLOR }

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
    var activeTextGroup by remember(state.selectedAnnotationId, state.inlineEditingTextId) { mutableStateOf(TextOptionGroup.NONE) }
    var activeImageGroup by remember(state.selectedAnnotationId) { mutableStateOf(ImageOptionGroup.NONE) }
    var activeShapeGroup by remember { mutableStateOf(ShapeOptionGroup.SHAPE) }
    var showShapePicker by remember { mutableStateOf(false) }

    LaunchedEffect(state.activeCategory) {
        showShapePicker = false
        activePenGroup = PenOptionGroup.NONE
    }

    val shapeTools = setOf(
        PdfAnnotationTool.ARROW, PdfAnnotationTool.LINE,
        PdfAnnotationTool.RECTANGLE, PdfAnnotationTool.CIRCLE,
        PdfAnnotationTool.CHECKMARK, PdfAnnotationTool.CROSS
    )
    val isShapeActive = showShapePicker || state.activeTool in shapeTools

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(OverlayBarBg)
            .imePadding()
            .navigationBarsPadding()
    ) {
        // 1. KEYBOARD-ATTACHED ADOBE ACROBAT TEXT FORMATTING BAR (with expandable sub-menus — zero clutter!)
        if (isTypingInline) {
            val activeText = state.annotations.firstOrNull { it.id == state.inlineEditingTextId } as? PdfEditAnnotation.FreeText
            if (activeText != null) {
                AdobeTextFormattingBar(
                    annot = activeText,
                    isTypingInline = true,
                    activeGroup = activeTextGroup,
                    onToggleGroup = { grp -> activeTextGroup = if (activeTextGroup == grp) TextOptionGroup.NONE else grp },
                    onStartEdit = {},
                    onFinishEdit = {
                        activeTextGroup = TextOptionGroup.NONE
                        viewModel.finishInlineTextEdit()
                    },
                    onSelectFont = { viewModel.setSelectedTextFontFamily(it) },
                    onToggleBold = { viewModel.toggleSelectedTextBold() },
                    onToggleItalic = { viewModel.toggleSelectedTextItalic() },
                    onToggleUnderline = { viewModel.toggleSelectedTextUnderline() },
                    onAdjustSize = { viewModel.adjustSelectedTextFontSize(it) },
                    onSelectColor = { viewModel.selectColor(it) },
                    onCycleBg = { viewModel.cycleSelectedTextBg() },
                    onSetAlignment = { viewModel.setSelectedTextAlignment(it) },
                    onDuplicate = { viewModel.duplicateSelectedObject() },
                    onDelete = { viewModel.deleteSelectedObject() }
                )
            }
        }

        // 2. CONTEXTUAL OPTIONS BAR (Adobe Text Sub-Menu / Image Sub-Menu / Shape Sub-Menu / Pen Sub-Menu / Standard)
        if (!isTypingInline) {
            val selObj = state.selectedAnnotation
            val hasSelectedFormatObj = selObj is PdfEditAnnotation.FreeText || selObj is PdfEditAnnotation.ImageStamp
            val isPenActive = state.activeTool == PdfAnnotationTool.PEN
            val showStandardOptions = !isPenActive && !isShapeActive && state.activeTool != PdfAnnotationTool.PAN && state.activeTool != PdfAnnotationTool.ERASER

            AnimatedVisibility(
                visible = hasSelectedFormatObj || isPenActive || isShapeActive || showStandardOptions,
                enter = slideInVertically(tween(180)) { it / 2 } + fadeIn(tween(180)),
                exit = slideOutVertically(tween(150)) { it / 2 } + fadeOut(tween(150))
            ) {
                Column(modifier = Modifier.fillMaxWidth().background(OverlayOptionsBg)) {
                    // Selected Text Layer: Same Adobe Acrobat Sub-Menu Bar
                    if (selObj is PdfEditAnnotation.FreeText) {
                        AdobeTextFormattingBar(
                            annot = selObj,
                            isTypingInline = false,
                            activeGroup = activeTextGroup,
                            onToggleGroup = { grp -> activeTextGroup = if (activeTextGroup == grp) TextOptionGroup.NONE else grp },
                            onStartEdit = {
                                activeTextGroup = TextOptionGroup.NONE
                                viewModel.startInlineEditOnAnnotation(selObj.id)
                            },
                            onFinishEdit = {},
                            onSelectFont = { viewModel.setSelectedTextFontFamily(it) },
                            onToggleBold = { viewModel.toggleSelectedTextBold() },
                            onToggleItalic = { viewModel.toggleSelectedTextItalic() },
                            onToggleUnderline = { viewModel.toggleSelectedTextUnderline() },
                            onAdjustSize = { viewModel.adjustSelectedTextFontSize(it) },
                            onSelectColor = { viewModel.selectColor(it) },
                            onCycleBg = { viewModel.cycleSelectedTextBg() },
                            onSetAlignment = { viewModel.setSelectedTextAlignment(it) },
                            onDuplicate = {
                                activeTextGroup = TextOptionGroup.NONE
                                viewModel.duplicateSelectedObject()
                            },
                            onDelete = {
                                activeTextGroup = TextOptionGroup.NONE
                                viewModel.deleteSelectedObject()
                            }
                        )
                    } else if (selObj is PdfEditAnnotation.ImageStamp) {
                        // Selected Image / Signature Layer: Clean Sub-Menu Bar (Edit Scan | Replace | Rotate/Fit | Opacity | More)
                        AnimatedVisibility(visible = activeImageGroup != ImageOptionGroup.NONE) {
                            Column(modifier = Modifier.fillMaxWidth().background(Color(0xFF181A22))) {
                                HorizontalDivider(thickness = 0.5.dp, color = Color(0xFF2B2F3B))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    when (activeImageGroup) {
                                        ImageOptionGroup.TRANSFORM -> {
                                            OverlayMiniPill("↺ -90°", false) { viewModel.rotateSelectedObject(-90f) }
                                            OverlayMiniPill("↻ +90°", false) { viewModel.rotateSelectedObject(90f) }
                                            OverlayMiniPill("Fit Width", false) { viewModel.fitSelectedImageToWidth() }
                                        }
                                        ImageOptionGroup.OPACITY -> {
                                            OverlayMiniPill("100%", selObj.opacity >= 0.90f) { viewModel.setSelectedObjectOpacity(1.0f) }
                                            OverlayMiniPill("75%", selObj.opacity in 0.65f..0.89f) { viewModel.setSelectedObjectOpacity(0.75f) }
                                            OverlayMiniPill("50%", selObj.opacity in 0.38f..0.64f) { viewModel.setSelectedObjectOpacity(0.50f) }
                                            OverlayMiniPill("25%", selObj.opacity < 0.38f) { viewModel.setSelectedObjectOpacity(0.25f) }
                                        }
                                        ImageOptionGroup.MORE -> {
                                            OverlayMiniPill("All Pages", false) {
                                                activeImageGroup = ImageOptionGroup.NONE
                                                viewModel.applySelectedImageToAllPages()
                                            }
                                            OverlayMiniPill("Duplicate", false) {
                                                activeImageGroup = ImageOptionGroup.NONE
                                                viewModel.duplicateSelectedObject()
                                            }
                                            OverlayMiniPill("Delete", false, isDanger = true) {
                                                activeImageGroup = ImageOptionGroup.NONE
                                                viewModel.deleteSelectedObject()
                                            }
                                        }
                                        ImageOptionGroup.NONE -> Unit
                                    }
                                }
                            }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = Color(0xFF2B2F3B))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OverlayMiniPill("Edit Scan", true) { viewModel.editScanTextOnSelectedImage() }
                            OverlayMiniPill("Replace", false) { onReplaceImage() }
                            OverlayMiniPill("Rotate / Fit", activeImageGroup == ImageOptionGroup.TRANSFORM) {
                                activeImageGroup = if (activeImageGroup == ImageOptionGroup.TRANSFORM) ImageOptionGroup.NONE else ImageOptionGroup.TRANSFORM
                            }
                            OverlayMiniPill("Opacity ${(selObj.opacity * 100).toInt()}%", activeImageGroup == ImageOptionGroup.OPACITY) {
                                activeImageGroup = if (activeImageGroup == ImageOptionGroup.OPACITY) ImageOptionGroup.NONE else ImageOptionGroup.OPACITY
                            }
                            OverlayMiniPill("••• More", activeImageGroup == ImageOptionGroup.MORE) {
                                activeImageGroup = if (activeImageGroup == ImageOptionGroup.MORE) ImageOptionGroup.NONE else ImageOptionGroup.MORE
                            }
                        }
                    }

                    // Shape Sub-Menu Bar: Shape | Size | Color (clean expandable sub-menus, no stacked clutter)
                    if (isShapeActive) {
                        val shapePalette = listOf(
                            android.graphics.Color.parseColor("#FF5252"),
                            android.graphics.Color.parseColor("#2B84F6"),
                            android.graphics.Color.parseColor("#111827"),
                            android.graphics.Color.parseColor("#4CAF50"),
                            android.graphics.Color.parseColor("#FF9800"),
                            android.graphics.Color.parseColor("#9C27B0"),
                            android.graphics.Color.parseColor("#FFEB3B")
                        )
                        AnimatedVisibility(visible = activeShapeGroup != ShapeOptionGroup.NONE) {
                            Column(modifier = Modifier.fillMaxWidth().background(Color(0xFF181A22))) {
                                HorizontalDivider(thickness = 0.5.dp, color = Color(0xFF2B2F3B))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    when (activeShapeGroup) {
                                        ShapeOptionGroup.SHAPE -> {
                                            listOf(
                                                PdfAnnotationTool.ARROW to "↗ Arrow",
                                                PdfAnnotationTool.LINE to "╱ Line",
                                                PdfAnnotationTool.RECTANGLE to "▢ Box",
                                                PdfAnnotationTool.CIRCLE to "◯ Circle",
                                                PdfAnnotationTool.CHECKMARK to "✓ Tick",
                                                PdfAnnotationTool.CROSS to "✕ Cross"
                                            ).forEach { (tool, lbl) ->
                                                OverlayMiniPill(lbl, state.activeTool == tool) { viewModel.selectTool(tool) }
                                            }
                                        }
                                        ShapeOptionGroup.SIZE -> {
                                            listOf("S" to 1.8f, "M" to 3.0f, "L" to 5.2f).forEach { (lbl, w) ->
                                                OverlayMiniPill(lbl, kotlin.math.abs(state.strokeWidthPt - w) < 0.5f) { viewModel.setStrokeWidth(w) }
                                            }
                                        }
                                        ShapeOptionGroup.COLOR -> {
                                            shapePalette.forEach { argb ->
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
                                        ShapeOptionGroup.NONE -> Unit
                                    }
                                }
                            }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = Color(0xFF2B2F3B))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OverlayMiniPill("Shape", activeShapeGroup == ShapeOptionGroup.SHAPE) {
                                activeShapeGroup = if (activeShapeGroup == ShapeOptionGroup.SHAPE) ShapeOptionGroup.NONE else ShapeOptionGroup.SHAPE
                            }
                            OverlayMiniPill("Size", activeShapeGroup == ShapeOptionGroup.SIZE) {
                                activeShapeGroup = if (activeShapeGroup == ShapeOptionGroup.SIZE) ShapeOptionGroup.NONE else ShapeOptionGroup.SIZE
                            }
                            Surface(
                                onClick = {
                                    activeShapeGroup = if (activeShapeGroup == ShapeOptionGroup.COLOR) ShapeOptionGroup.NONE else ShapeOptionGroup.COLOR
                                },
                                shape = RoundedCornerShape(14.dp),
                                color = if (activeShapeGroup == ShapeOptionGroup.COLOR) OverlayAccent else Color(0xFF262933)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(CircleShape)
                                            .background(Color(state.activeColorArgb))
                                            .border(1.dp, Color.White, CircleShape)
                                    )
                                    Text("Color", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }

                    // Pen Expandable 3-Option Sub-Menu: Type | Size | Color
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
                            OverlayMiniPill("Type: ${state.activePenType.label}", activePenGroup == PenOptionGroup.TYPE) {
                                activePenGroup = if (activePenGroup == PenOptionGroup.TYPE) PenOptionGroup.NONE else PenOptionGroup.TYPE
                            }
                            AnimatedVisibility(visible = activePenGroup == PenOptionGroup.TYPE) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    EditorPenType.entries.forEach { pType ->
                                        OverlayMiniPill(pType.label, state.activePenType == pType) { viewModel.selectPenType(pType) }
                                    }
                                }
                            }
                            OverlayMiniPill("Size", activePenGroup == PenOptionGroup.SIZE) {
                                activePenGroup = if (activePenGroup == PenOptionGroup.SIZE) PenOptionGroup.NONE else PenOptionGroup.SIZE
                            }
                            AnimatedVisibility(visible = activePenGroup == PenOptionGroup.SIZE) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    listOf("S" to 1.5f, "M" to 3.0f, "L" to 5.5f, "XL" to 8.0f).forEach { (lbl, w) ->
                                        OverlayMiniPill(lbl, kotlin.math.abs(state.strokeWidthPt - w) < 0.6f) { viewModel.setStrokeWidth(w) }
                                    }
                                }
                            }
                            OverlayMiniPill("Color", activePenGroup == PenOptionGroup.COLOR) {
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

                    // Standard Color / Stroke Bar for Highlight, Underline, Strike, Shapes, Text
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
                        }
                    }
                }
            }
        }

        // 3. 72dp Horizontally Scrollable Sub-Menu Tool Strip (auto-hides while keyboard is open)
        AnimatedVisibility(visible = !isTypingInline && state.activeCategory != null) {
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
                    EditorCategory.EDIT -> {
                        OverlayToolChip(Icons.Outlined.Edit, "Edit Scan", false) {
                            showShapePicker = false; activePenGroup = PenOptionGroup.NONE
                            viewModel.clearActiveTool()
                            viewModel.makeScanTextEditableOnCurrentPage()
                        }
                        OverlayToolChip(Icons.Outlined.BorderColor, "Highlight", state.activeTool == PdfAnnotationTool.HIGHLIGHT) {
                            showShapePicker = false; activePenGroup = PenOptionGroup.NONE
                            viewModel.selectTool(PdfAnnotationTool.HIGHLIGHT)
                        }
                        OverlayToolChip(Icons.Outlined.FormatUnderlined, "Underline", state.activeTool == PdfAnnotationTool.UNDERLINE) {
                            showShapePicker = false; activePenGroup = PenOptionGroup.NONE
                            viewModel.selectTool(PdfAnnotationTool.UNDERLINE)
                        }
                        OverlayToolChip(Icons.Outlined.StrikethroughS, "Strike", state.activeTool == PdfAnnotationTool.STRIKETHROUGH) {
                            showShapePicker = false; activePenGroup = PenOptionGroup.NONE
                            viewModel.selectTool(PdfAnnotationTool.STRIKETHROUGH)
                        }
                        OverlayToolChip(Icons.Outlined.Draw, "Pen", state.activeTool == PdfAnnotationTool.PEN) {
                            showShapePicker = false; activePenGroup = PenOptionGroup.NONE
                            viewModel.selectTool(PdfAnnotationTool.PEN)
                        }
                        OverlayToolChip(Icons.Outlined.AutoFixOff, "Eraser", state.activeTool == PdfAnnotationTool.ERASER) {
                            showShapePicker = false; activePenGroup = PenOptionGroup.NONE
                            viewModel.selectTool(PdfAnnotationTool.ERASER)
                        }
                    }
                    // Exact 7-Tool Insert Sub-Menu: Text | Image | Shape | Sign | Date | Note | Watermark
                    EditorCategory.INSERT -> {
                        OverlayToolChip(Icons.Outlined.TextFields, "Text", state.activeTool == PdfAnnotationTool.TEXT) {
                            showShapePicker = false
                            viewModel.selectTool(PdfAnnotationTool.TEXT)
                        }
                        OverlayToolChip(Icons.Outlined.Image, "Image", false) {
                            showShapePicker = false; viewModel.clearActiveTool()
                            onPickImage()
                        }
                        OverlayToolChip(Icons.Outlined.CropSquare, "Shape", isShapeActive) {
                            if (showShapePicker || state.activeTool in shapeTools) {
                                showShapePicker = false
                                viewModel.clearActiveTool()
                            } else {
                                viewModel.clearActiveTool()
                                showShapePicker = true
                            }
                        }
                        OverlayToolChip(Icons.Outlined.Gesture, "Sign", state.showSignaturePad) {
                            showShapePicker = false; viewModel.clearActiveTool()
                            viewModel.openSignaturePad(true)
                        }
                        OverlayToolChip(Icons.Outlined.DateRange, "Date", false) {
                            showShapePicker = false; viewModel.clearActiveTool()
                            viewModel.insertTodayDateStamp()
                        }
                        OverlayToolChip(Icons.Outlined.StickyNote2, "Note", state.activeTool == PdfAnnotationTool.NOTE) {
                            showShapePicker = false
                            viewModel.selectTool(PdfAnnotationTool.NOTE)
                        }
                        OverlayToolChip(Icons.Outlined.BrandingWatermark, "Watermark", state.hasActiveWatermark) {
                            showShapePicker = false; viewModel.clearActiveTool()
                            viewModel.showWatermarkDialog(true)
                        }
                    }
                    EditorCategory.PAGES -> {
                        OverlayToolChip(Icons.Outlined.GridView, "Organize", false) { showShapePicker = false; viewModel.clearActiveTool(); viewModel.openPagesOrganizer() }
                        OverlayToolChip(Icons.Outlined.NoteAdd, "Blank", false) { showShapePicker = false; viewModel.clearActiveTool(); viewModel.appendBlankPageToDraft() }
                        OverlayToolChip(Icons.Outlined.Layers, "Merge", false) { showShapePicker = false; viewModel.clearActiveTool(); onPickMergePdf() }
                        OverlayToolChip(Icons.Outlined.ContentCut, "Split", false) { showShapePicker = false; viewModel.clearActiveTool(); viewModel.showSplitDialog(true) }
                        OverlayToolChip(Icons.Outlined.FormatListNumbered, "Page Nos", false) { showShapePicker = false; viewModel.clearActiveTool(); viewModel.showPageNumbersDialog(true) }
                    }
                    EditorCategory.PROTECT -> {
                        OverlayToolChip(Icons.Outlined.VerifiedUser, "Verify", false) { showShapePicker = false; viewModel.clearActiveTool(); onVerifySignature() }
                        OverlayToolChip(Icons.Outlined.Title, "Fill Form", false) { showShapePicker = false; viewModel.clearActiveTool(); viewModel.openAcroFormSheet() }
                        OverlayToolChip(Icons.Outlined.AutoFixOff, "Redact", false) { showShapePicker = false; viewModel.clearActiveTool(); viewModel.showPermanentRedactDialog(true) }
                        OverlayToolChip(Icons.Outlined.Lock, "Protect", false) { showShapePicker = false; viewModel.clearActiveTool(); viewModel.showProtectDialog(true) }
                        OverlayToolChip(Icons.Outlined.LockOpen, "Unlock", false) { showShapePicker = false; viewModel.clearActiveTool(); viewModel.showUnlockDialog(true) }
                        OverlayToolChip(Icons.Outlined.Info, "Metadata", false) { showShapePicker = false; viewModel.clearActiveTool(); viewModel.openMetadataDialog() }
                    }
                    EditorCategory.TOOLS -> {
                        OverlayToolChip(Icons.Outlined.TextFields, "OCR", false) { showShapePicker = false; viewModel.clearActiveTool(); viewModel.openTextAndOcrSheet(autoRunOcr = true) }
                        OverlayToolChip(Icons.Outlined.Description, "To Text", false) { showShapePicker = false; viewModel.clearActiveTool(); viewModel.openTextAndOcrSheet(autoRunOcr = false) }
                        OverlayToolChip(Icons.Outlined.Compress, "Compress", false) { showShapePicker = false; viewModel.clearActiveTool(); viewModel.showCompressDialog(true) }
                        OverlayToolChip(Icons.Outlined.Image, "To JPG", false) { showShapePicker = false; viewModel.clearActiveTool(); viewModel.showExportImagesDialog(true) }
                        OverlayToolChip(Icons.Outlined.Print, "Print", false) { showShapePicker = false; viewModel.clearActiveTool(); viewModel.requestPrintCurrentPdf() }
                    }
                    null -> Unit
                }
            }
        }

        // 4. Fixed 56dp Bottom 5-Tab Bar: Edit | Insert | Pages | Protect | Tools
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
                    Triple(EditorCategory.INSERT, Icons.Outlined.AddCircleOutline, "Insert"),
                    Triple(EditorCategory.PAGES, Icons.Outlined.Layers, "Pages"),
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
                            .clickable {
                                showShapePicker = false
                                viewModel.selectCategory(cat)
                            },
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
private fun AdobeTextFormattingBar(
    annot: PdfEditAnnotation.FreeText,
    isTypingInline: Boolean,
    activeGroup: TextOptionGroup,
    onToggleGroup: (TextOptionGroup) -> Unit,
    onStartEdit: () -> Unit,
    onFinishEdit: () -> Unit,
    onSelectFont: (String) -> Unit,
    onToggleBold: () -> Unit,
    onToggleItalic: () -> Unit,
    onToggleUnderline: () -> Unit,
    onAdjustSize: (Float) -> Unit,
    onSelectColor: (Int) -> Unit,
    onCycleBg: () -> Unit,
    onSetAlignment: (Int) -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    val adobeBlue = Color(0xFF1473E6)
    val adobeSurface = Color(0xFF1C1F26)
    val adobeSubTray = Color(0xFF15181E)
    val adobeDivider = Color(0xFF2C303C)
    val textPalette = listOf(
        android.graphics.Color.parseColor("#111827"),
        android.graphics.Color.parseColor("#FFFFFF"),
        android.graphics.Color.parseColor("#E53935"),
        android.graphics.Color.parseColor("#1473E6"),
        android.graphics.Color.parseColor("#16A34A"),
        android.graphics.Color.parseColor("#EA580C"),
        android.graphics.Color.parseColor("#9333EA"),
        android.graphics.Color.parseColor("#EAB308")
    )

    Column(modifier = Modifier.fillMaxWidth().background(adobeSurface)) {
        // Expandable Sub-Menu Tray (opens cleanly above the primary Adobe row)
        AnimatedVisibility(visible = activeGroup != TextOptionGroup.NONE) {
            Column(modifier = Modifier.fillMaxWidth().background(adobeSubTray)) {
                HorizontalDivider(thickness = 0.5.dp, color = adobeDivider)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when (activeGroup) {
                        TextOptionGroup.FONT -> {
                            GoogleFontsPackManager.SUPPORTED_FAMILIES.forEach { family ->
                                OverlayMiniPill(family, annot.fontFamily.equals(family, ignoreCase = true)) {
                                    onSelectFont(family)
                                }
                            }
                        }
                        TextOptionGroup.STYLE -> {
                            OverlayMiniPill("B  Bold", annot.isBold) { onToggleBold() }
                            OverlayMiniPill("I  Italic", annot.isItalic) { onToggleItalic() }
                            OverlayMiniPill("U  Underline", annot.isUnderline) { onToggleUnderline() }
                        }
                        TextOptionGroup.SIZE -> {
                            OverlayMiniPill("A−", false) { onAdjustSize(-2f) }
                            Text(
                                text = "${annot.fontSizePt.toInt()} pt",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                            OverlayMiniPill("A+", false) { onAdjustSize(2f) }
                        }
                        TextOptionGroup.COLOR -> {
                            textPalette.forEach { argb ->
                                val sel = annot.colorArgb == argb
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(Color(argb))
                                        .border(if (sel) 2.5.dp else 1.dp, if (sel) adobeBlue else Color(0xFF64748B), CircleShape)
                                        .clickable { onSelectColor(argb) }
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                            OverlayMiniPill(if (annot.bgColorArgb == 0) "Fill: None" else "Fill: On", annot.bgColorArgb != 0) {
                                onCycleBg()
                            }
                        }
                        TextOptionGroup.ALIGN -> {
                            OverlayMiniPill("Left", annot.alignment == 0) { onSetAlignment(0) }
                            OverlayMiniPill("Center", annot.alignment == 1) { onSetAlignment(1) }
                            OverlayMiniPill("Right", annot.alignment == 2) { onSetAlignment(2) }
                        }
                        TextOptionGroup.MORE -> {
                            OverlayMiniPill("Duplicate", false) { onDuplicate() }
                            OverlayMiniPill("Delete", false, isDanger = true) { onDelete() }
                        }
                        TextOptionGroup.NONE -> Unit
                    }
                }
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = adobeDivider)

        // Primary Adobe Acrobat Compact Row (sub-menu triggers only — zero crowding)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!isTypingInline) {
                    Surface(
                        onClick = onStartEdit,
                        shape = RoundedCornerShape(16.dp),
                        color = adobeBlue
                    ) {
                        Text(
                            text = "Edit",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
                OverlayMiniPill("Aa ${annot.fontFamily}", activeGroup == TextOptionGroup.FONT) {
                    onToggleGroup(TextOptionGroup.FONT)
                }
                val hasStyle = annot.isBold || annot.isItalic || annot.isUnderline
                OverlayMiniPill(
                    label = "B I U",
                    selected = activeGroup == TextOptionGroup.STYLE || hasStyle
                ) {
                    onToggleGroup(TextOptionGroup.STYLE)
                }
                OverlayMiniPill("${annot.fontSizePt.toInt()}pt", activeGroup == TextOptionGroup.SIZE) {
                    onToggleGroup(TextOptionGroup.SIZE)
                }
                Surface(
                    onClick = { onToggleGroup(TextOptionGroup.COLOR) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (activeGroup == TextOptionGroup.COLOR) adobeBlue else Color(0xFF282C37)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(Color(annot.colorArgb))
                                .border(1.dp, Color.White, CircleShape)
                        )
                        Text("Color", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
                OverlayMiniPill("Align", activeGroup == TextOptionGroup.ALIGN) {
                    onToggleGroup(TextOptionGroup.ALIGN)
                }
                if (!isTypingInline) {
                    OverlayMiniPill("•••", activeGroup == TextOptionGroup.MORE) {
                        onToggleGroup(TextOptionGroup.MORE)
                    }
                }
            }

            if (isTypingInline) {
                Spacer(Modifier.width(6.dp))
                Surface(
                    onClick = onFinishEdit,
                    shape = RoundedCornerShape(16.dp),
                    color = adobeBlue
                ) {
                    Text(
                        text = "✓ Done",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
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
    inlineEditingTextId: String? = null,
    skipFreeText: Boolean = false,
    resolveTypeface: (family: String, isBold: Boolean, isItalic: Boolean) -> android.graphics.Typeface = { _, b, i ->
        val style = when {
            b && i -> android.graphics.Typeface.BOLD_ITALIC
            b -> android.graphics.Typeface.BOLD
            i -> android.graphics.Typeface.ITALIC
            else -> android.graphics.Typeface.NORMAL
        }
        android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, style)
    }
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
                if (skipFreeText || annot.id == inlineEditingTextId || annot.text.isEmpty()) return@forEach
                val x = px(annot.xNorm.coerceIn(0f, 0.94f))
                val y = py(annot.yNorm.coerceIn(0f, 0.96f))
                val textPx = (annot.fontSizePt * (size.width / 595f)).coerceIn(8f, 64f)
                val bw = (annot.widthNorm.coerceIn(0.08f, 0.96f) * size.width).coerceAtLeast(44.dp.toPx())
                val textPaint = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.SUBPIXEL_TEXT_FLAG).apply {
                    this.color = annot.colorArgb
                    textSize = textPx
                    typeface = resolveTypeface(annot.fontFamily, annot.isBold, annot.isItalic)
                    isUnderlineText = annot.isUnderline
                }
                val layoutAlign = when (annot.alignment) {
                    1 -> android.text.Layout.Alignment.ALIGN_CENTER
                    2 -> android.text.Layout.Alignment.ALIGN_OPPOSITE
                    else -> android.text.Layout.Alignment.ALIGN_NORMAL
                }
                val padX = 2.dp.toPx()
                val padY = 1.dp.toPx()
                val layoutW = (bw - padX * 2f).roundToInt().coerceAtLeast(16)
                val staticLayout = android.text.StaticLayout.Builder
                    .obtain(annot.text, 0, annot.text.length, textPaint, layoutW)
                    .setAlignment(layoutAlign)
                    .setLineSpacing(0f, 1.20f)
                    .setIncludePad(false)
                    .build()
                val bh = max(annot.heightNorm * size.height, staticLayout.height + padY * 2f)
                val nativeCanvas = drawContext.canvas.nativeCanvas
                nativeCanvas.save()
                if (kotlin.math.abs(annot.rotationDeg) > 0.5f) {
                    nativeCanvas.rotate(annot.rotationDeg, x + bw * 0.5f, y + bh * 0.5f)
                }
                if (annot.bgColorArgb != 0) {
                    val bgPaint = android.graphics.Paint().apply {
                        this.color = annot.bgColorArgb
                        style = android.graphics.Paint.Style.FILL
                    }
                    nativeCanvas.drawRect(x, y, x + bw, y + bh, bgPaint)
                }
                nativeCanvas.translate(x + padX, y + padY)
                staticLayout.draw(nativeCanvas)
                nativeCanvas.restore()
            }
            is PdfEditAnnotation.ImageStamp -> {
                val bmp = imageBitmaps[annot.imagePath]
                if (bmp != null && !bmp.isRecycled) {
                    val l = px(annot.leftNorm).roundToInt()
                    val t = py(annot.topNorm).roundToInt()
                    val w = max(12, (px(annot.rightNorm) - l).roundToInt())
                    val h = max(12, (py(annot.bottomNorm) - t).roundToInt())
                    withTransform({
                        if (annot.rotationDeg % 360f != 0f) {
                            rotate(degrees = annot.rotationDeg, pivot = Offset(l + w / 2f, t + h / 2f))
                        }
                    }) {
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
    onExportProtectedUri: () -> Unit,
    onImportSignatureImage: () -> Unit,
    onPickWatermarkImage: () -> Unit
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

    // 3. View & Edit Sticky Note Dialog
    state.activeStickyNote?.let { note ->
        var editNoteText by remember(note.id) { mutableStateOf(note.text) }
        AlertDialog(
            onDismissRequest = { viewModel.dismissNoteDialog() },
            title = { Text("Sticky Note (Page ${note.pageIndex + 1})") },
            text = {
                OutlinedTextField(
                    value = editNoteText,
                    onValueChange = { editNoteText = it },
                    label = { Text("Edit note") },
                    maxLines = 4
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.updateStickyNoteText(note.id, editNoteText) }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.deleteAnnotationById(note.id) }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            }
        )
    }

    // 4. Pro Signature Sheet (Draw with Color -> Transparent Movable Layer + Import Photo/PNG)
    if (state.showSignaturePad) {
        val strokes = remember { mutableStateListOf<List<PdfNormPoint>>() }
        var liveStroke by remember { mutableStateOf<List<PdfNormPoint>>(emptyList()) }
        var sigColorArgb by remember { mutableStateOf(android.graphics.Color.parseColor("#111827")) }
        val sigColors = listOf(
            android.graphics.Color.parseColor("#111827"),
            android.graphics.Color.parseColor("#1D4ED8"),
            android.graphics.Color.parseColor("#DC2626"),
            android.graphics.Color.parseColor("#15803D")
        )
        ModalBottomSheet(
            onDismissRequest = { viewModel.openSignaturePad(false) },
            containerColor = OverlayBarBg
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Signature", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        sigColors.forEach { argb ->
                            val sel = sigColorArgb == argb
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(if (sel) 2.5.dp else 1.dp, if (sel) Color.White else Color(0xFF64748B), CircleShape)
                                    .clickable { sigColorArgb = argb }
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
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
                                drawPath(p, Color(sigColorArgb), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                            }
                        }
                    }
                }
                Text(
                    text = "Tip: After placing, tap the signature to Move, Resize, or tap 'All Pages' to stamp every page.",
                    color = Color(0xFF9CA3AF),
                    fontSize = 11.5.sp
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { strokes.clear(); liveStroke = emptyList() }) { Text("Clear") }
                    TextButton(onClick = onImportSignatureImage) { Text("Import PNG") }
                    Spacer(Modifier.weight(1f))
                    Button(
                        enabled = strokes.isNotEmpty(),
                        onClick = { viewModel.saveDrawnSignatureAsLayer(strokes.toList(), sigColorArgb) },
                        colors = ButtonDefaults.buttonColors(containerColor = OverlayAccent)
                    ) { Text("Place Sign") }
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

    // 6. Pro Watermark Bottom Sheet (Text or Image PNG + Size/Font/Opacity + Page Range + Change/Delete)
    if (state.showWatermarkDialog) {
        var isImageMode by remember { mutableStateOf(false) }
        var text by remember { mutableStateOf("CONFIDENTIAL") }
        var fontFamily by remember { mutableStateOf("Sans") }
        var sizeScale by remember { mutableStateOf(1.0f) }
        var alphaPct by remember { mutableStateOf(25) }
        var wmColor by remember { mutableStateOf(android.graphics.Color.parseColor("#64748B")) }
        var scopeMode by remember { mutableStateOf(0) } // 0 = All, 1 = Current, 2 = Custom
        var customRange by remember { mutableStateOf("1-${state.pageCount.coerceAtLeast(1)}") }

        ModalBottomSheet(
            onDismissRequest = { viewModel.showWatermarkDialog(false) },
            containerColor = OverlayBarBg
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (state.hasActiveWatermark) "Change or Delete Watermark" else "Add Watermark",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !isImageMode, onClick = { isImageMode = false }, label = { Text("Text") })
                    FilterChip(selected = isImageMode, onClick = { isImageMode = true }, label = { Text("Image / PNG") })
                }

                if (!isImageMode) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text("Watermark text") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Sans", "Serif", "Mono").forEach { fam ->
                            FilterChip(selected = fontFamily == fam, onClick = { fontFamily = fam }, label = { Text(fam) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        listOf(
                            android.graphics.Color.parseColor("#64748B"),
                            android.graphics.Color.parseColor("#EF4444"),
                            android.graphics.Color.parseColor("#2563EB"),
                            android.graphics.Color.parseColor("#16A34A"),
                            android.graphics.Color.parseColor("#111827")
                        ).forEach { argb ->
                            val sel = wmColor == argb
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(if (sel) 2.5.dp else 1.dp, if (sel) Color.White else Color.Gray, CircleShape)
                                    .clickable { wmColor = argb }
                            )
                        }
                    }
                } else {
                    Button(onClick = onPickWatermarkImage, modifier = Modifier.fillMaxWidth()) {
                        Text(if (state.watermarkImagePath != null) "Change Watermark PNG" else "Import PNG / Image from Gallery")
                    }
                }

                // Size & Opacity
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Small" to 0.72f, "Medium" to 1.0f, "Large" to 1.4f).forEach { (lbl, sc) ->
                        FilterChip(selected = kotlin.math.abs(sizeScale - sc) < 0.05f, onClick = { sizeScale = sc }, label = { Text(lbl) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 25, 40, 60).forEach { pct ->
                        FilterChip(selected = alphaPct == pct, onClick = { alphaPct = pct }, label = { Text("$pct%") })
                    }
                }

                // Page Scope
                Text("Apply to Pages", color = Color(0xFFD1D5DB), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = scopeMode == 0, onClick = { scopeMode = 0 }, label = { Text("All Pages") })
                    FilterChip(selected = scopeMode == 1, onClick = { scopeMode = 1 }, label = { Text("Current") })
                    FilterChip(selected = scopeMode == 2, onClick = { scopeMode = 2 }, label = { Text("Custom") })
                }
                if (scopeMode == 2) {
                    OutlinedTextField(
                        value = customRange,
                        onValueChange = { customRange = it },
                        label = { Text("Page range (e.g. 1-3, 5)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.hasActiveWatermark) {
                        Button(
                            onClick = { viewModel.removeWatermarkInPlace() },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB3261E)),
                            modifier = Modifier.weight(1f)
                        ) { Text("Delete") }
                    }
                    Button(
                        enabled = if (isImageMode) state.watermarkImagePath != null else text.isNotBlank(),
                        onClick = {
                            if (isImageMode) {
                                viewModel.applyImageWatermarkInPlace(
                                    alphaPct = alphaPct,
                                    scaleFraction = (sizeScale * 0.42f).coerceIn(0.22f, 0.78f),
                                    scopeMode = scopeMode,
                                    customRange = customRange
                                )
                            } else {
                                viewModel.applyAdvancedWatermarkInPlace(
                                    text = text,
                                    colorArgb = wmColor,
                                    alphaPct = alphaPct,
                                    fontScale = sizeScale,
                                    fontFamily = fontFamily,
                                    scopeMode = scopeMode,
                                    customRange = customRange
                                )
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = OverlayAccent),
                        modifier = Modifier.weight(1.3f)
                    ) {
                        Text(if (state.hasActiveWatermark) "Change Watermark" else "Apply Watermark")
                    }
                }
            }
        }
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

    // 18. Crash-Recovery Checkpoint Dialog
    if (state.showRecoveryDialog && state.recoveredAnnotations.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { viewModel.discardRecoveredSession() },
            title = { Text("Restore Unsaved Edits?") },
            text = { Text("Found ${state.recoveredAnnotations.size} unsaved annotation(s) from a previous session. Would you like to restore them?") },
            confirmButton = {
                Button(onClick = { viewModel.resumeRecoveredSession() }) {
                    Text("Restore")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.discardRecoveredSession() }) {
                    Text("Discard")
                }
            }
        )
    }
}
