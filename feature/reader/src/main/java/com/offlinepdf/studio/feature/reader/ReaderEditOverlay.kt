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
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import android.widget.Toast
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.zIndex
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.outlined.LayersClear
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LinkOff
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
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.offlinepdf.studio.core.pdf.AcroFieldKind
import com.offlinepdf.studio.core.pdf.PdfAnnotationTool
import com.offlinepdf.studio.core.pdf.BlankPageSize
import com.offlinepdf.studio.core.pdf.PageNumberPosition
import com.offlinepdf.studio.core.pdf.PageNumberScope
import com.offlinepdf.studio.core.pdf.PageNumbersConfig
import com.offlinepdf.studio.core.pdf.PdfPageRangeParser
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import com.offlinepdf.studio.core.pdf.BlankPageStyle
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

private val OverlayBarBg: Color
    @Composable get() = MaterialTheme.colorScheme.surface
private val OverlayStripBg: Color
    @Composable get() = MaterialTheme.colorScheme.surfaceVariant
private val OverlayOptionsBg: Color
    @Composable get() = MaterialTheme.colorScheme.surface
private val OverlayAccent: Color
    @Composable get() = MaterialTheme.colorScheme.primary
private val OverlayFg: Color
    @Composable get() = MaterialTheme.colorScheme.onSurface
private val OverlayMuted: Color
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
private val OverlayDivider: Color
    @Composable get() = MaterialTheme.colorScheme.outlineVariant
private val OverlayChipBg: Color
    @Composable get() = MaterialTheme.colorScheme.surfaceVariant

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
                    color = OverlayFg,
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
                    color = if (state.hasUnsavedChanges || state.hasDraftEdits) Color(0xFF4ADE80) else OverlayMuted,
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
                    tint = if (state.canUndo) OverlayFg else OverlayMuted.copy(alpha = 0.4f),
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
                    tint = if (state.canRedo) OverlayFg else OverlayMuted.copy(alpha = 0.4f),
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
                    Icon(Icons.Outlined.MoreVert, contentDescription = "More options", tint = OverlayFg, modifier = Modifier.size(20.dp))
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
                    onSwitchLayer = {},
                    onBringToFront = {},
                    onSendToBack = {},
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
                            onSwitchLayer = { viewModel.selectNextOverlappingLayer() },
                            onBringToFront = {
                                activeTextGroup = TextOptionGroup.NONE
                                viewModel.bringSelectedLayerToFront()
                            },
                            onSendToBack = {
                                activeTextGroup = TextOptionGroup.NONE
                                viewModel.sendSelectedLayerToBack()
                            },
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
                            Column(modifier = Modifier.fillMaxWidth().background(OverlayOptionsBg)) {
                                HorizontalDivider(thickness = 0.5.dp, color = OverlayDivider)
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
                                            OverlayMiniPill("Switch Layer", false) {
                                                viewModel.selectNextOverlappingLayer()
                                            }
                                            OverlayMiniPill("To Front", false) {
                                                activeImageGroup = ImageOptionGroup.NONE
                                                viewModel.bringSelectedLayerToFront()
                                            }
                                            OverlayMiniPill("To Back", false) {
                                                activeImageGroup = ImageOptionGroup.NONE
                                                viewModel.sendSelectedLayerToBack()
                                            }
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
                        HorizontalDivider(thickness = 0.5.dp, color = OverlayDivider)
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
                            OverlayMiniPill("Crop", false) {
                                activeImageGroup = ImageOptionGroup.NONE
                                viewModel.openCropForSelectedImage()
                            }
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
                            Column(modifier = Modifier.fillMaxWidth().background(OverlayOptionsBg)) {
                                HorizontalDivider(thickness = 0.5.dp, color = OverlayDivider)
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
                        HorizontalDivider(thickness = 0.5.dp, color = OverlayDivider)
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
                                color = if (activeShapeGroup == ShapeOptionGroup.COLOR) OverlayAccent else OverlayChipBg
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
                                    Text("Color", color = if (activeShapeGroup == ShapeOptionGroup.COLOR) Color.White else OverlayFg, fontSize = 12.sp, fontWeight = FontWeight.Medium)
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
                                        color = if (sel) OverlayAccent else OverlayChipBg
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

        // 2B. Compact Merge Queue Tray (same size strip above Pages bar: shows PDFs + '+' + long-press reorder!)
        AnimatedVisibility(visible = !isTypingInline && state.activeCategory == EditorCategory.PAGES && state.showMergeTray && state.mergeQueue.isNotEmpty()) {
            MergeQueueTrayBar(
                items = state.mergeQueue,
                onReorder = { fromIdx, toIdx -> viewModel.moveMergeQueueItem(fromIdx, toIdx) },
                onRemove = { id -> viewModel.removeMergeQueueItem(id) },
                onAddMorePdf = { onPickMergePdf() },
                onClose = { viewModel.closeMergeTray() }
            )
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
                        OverlayToolChip(Icons.Outlined.Link, "Link", false) {
                            showShapePicker = false; viewModel.clearActiveTool()
                            viewModel.showInsertLinkSheet(true)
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
                        OverlayToolChip(Icons.Outlined.NoteAdd, "Add Page", state.showAddPageSheet) { showShapePicker = false; viewModel.clearActiveTool(); viewModel.showAddPageSheet(true) }
                        OverlayToolChip(Icons.Outlined.Layers, "Merge", state.showMergeTray) {
                            showShapePicker = false
                            viewModel.clearActiveTool()
                            if (state.mergeQueue.size >= 2) {
                                viewModel.toggleMergeTray()
                            } else {
                                onPickMergePdf()
                            }
                        }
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
                        OverlayToolChip(Icons.Outlined.Layers, "Sanitize", false) { showShapePicker = false; viewModel.clearActiveTool(); viewModel.showSanitizeDialog(true) }
                    }
                    EditorCategory.TOOLS -> {
                        OverlayToolChip(Icons.Outlined.TextFields, "OCR & Text", false) { showShapePicker = false; viewModel.clearActiveTool(); viewModel.openTextAndOcrSheet(autoRunOcr = false) }
                        OverlayToolChip(Icons.Outlined.Description, "Convert", false) { showShapePicker = false; viewModel.clearActiveTool(); viewModel.showConvertSheet(true) }
                        OverlayToolChip(Icons.Outlined.Compress, "Compress", false) { showShapePicker = false; viewModel.clearActiveTool(); viewModel.showCompressDialog(true) }
                        OverlayToolChip(Icons.Outlined.LinkOff, "Remove Links", false) { showShapePicker = false; viewModel.clearActiveTool(); viewModel.showLinkRemoverDialog(true) }
                        OverlayToolChip(Icons.Outlined.LayersClear, "No Watermark", false) { showShapePicker = false; viewModel.clearActiveTool(); viewModel.showWatermarkRemoverDialog(true) }
                        OverlayToolChip(Icons.Outlined.Print, "Print", false) { showShapePicker = false; viewModel.clearActiveTool(); viewModel.requestPrintCurrentPdf() }
                        OverlayToolChip(Icons.Outlined.Save, "Share", false) { showShapePicker = false; viewModel.clearActiveTool(); viewModel.prepareShareCurrentPdf() }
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
                                tint = if (selected) OverlayAccent else OverlayMuted,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = label,
                            color = if (selected) OverlayAccent else OverlayMuted,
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
        color = if (selected) OverlayAccent else OverlayChipBg,
        modifier = Modifier.size(64.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = label, tint = if (selected) Color.White else OverlayFg, modifier = Modifier.size(24.dp))
            Spacer(Modifier.height(4.dp))
            Text(
                text = label,
                color = if (selected) Color.White else OverlayFg,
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
    onSwitchLayer: () -> Unit,
    onBringToFront: () -> Unit,
    onSendToBack: () -> Unit,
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
                            OverlayMiniPill("Switch Layer", false) { onSwitchLayer() }
                            OverlayMiniPill("To Front", false) { onBringToFront() }
                            OverlayMiniPill("To Back", false) { onSendToBack() }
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
                    active = activeGroup == TextOptionGroup.STYLE || hasStyle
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
            color = if (isDanger) MaterialTheme.colorScheme.error else if (active) Color.White else OverlayFg,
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
            is PdfEditAnnotation.Hyperlink -> {
                val x0 = px(minOf(annot.leftNorm, annot.rightNorm))
                val x1 = px(maxOf(annot.leftNorm, annot.rightNorm))
                val y0 = py(minOf(annot.topNorm, annot.bottomNorm))
                val y1 = py(maxOf(annot.topNorm, annot.bottomNorm))
                val linkBlue = Color(annot.colorArgb)
                if (annot.linkStyle == 1) {
                    drawRect(
                        color = linkBlue.copy(alpha = 0.12f),
                        topLeft = Offset(x0, y0),
                        size = Size(x1 - x0, y1 - y0)
                    )
                    drawRect(
                        color = linkBlue,
                        topLeft = Offset(x0, y0),
                        size = Size(x1 - x0, y1 - y0),
                        style = Stroke(width = 2f)
                    )
                } else if (annot.linkStyle == 0) {
                    drawLine(
                        color = linkBlue,
                        start = Offset(x0, y1 - 2f),
                        end = Offset(x1, y1 - 2f),
                        strokeWidth = 2.5f
                    )
                } else {
                    drawRect(
                        color = linkBlue.copy(alpha = 0.45f),
                        topLeft = Offset(x0, y0),
                        size = Size(x1 - x0, y1 - y0),
                        style = Stroke(
                            width = 1.6f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                        )
                    )
                }
                if (annot.id == selectedAnnotationId) {
                    drawRect(
                        color = Color(0xFF2563EB),
                        topLeft = Offset(x0 - 3f, y0 - 3f),
                        size = Size(x1 - x0 + 6f, y1 - y0 + 6f),
                        style = Stroke(width = 2.5f)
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
    onPickWatermarkImage: () -> Unit,
    onPickReplacePagePdf: () -> Unit,
    onPickAddPageImage: () -> Unit,
    onPickAddPagePdf: () -> Unit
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
                    color = OverlayMuted,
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
                    Text("No objects added yet.", color = OverlayMuted, fontSize = 13.sp)
                } else {
                    state.annotations.forEach { annot ->
                        Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFF20222A), modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(annot::class.simpleName ?: "Object", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text("Page ${annot.pageIndex + 1}", color = OverlayMuted, fontSize = 11.sp)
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
                Text("Apply to Pages", color = OverlayFg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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

    // 7. Page Numbers & Header/Footer Sub-Menu Sheet
    if (state.showPageNumbersDialog) {
        PageNumbersSubMenuSheet(
            totalPages = state.pageCount,
            onDismiss = { viewModel.showPageNumbersDialog(false) },
            onApply = { cfg -> viewModel.applyPageNumbersInPlace(cfg) }
        )
    }

    // 8. Split & Extract Sub-Menu Sheet
    if (state.showSplitDialog) {
        SplitSubMenuSheet(
            totalPages = state.pageCount,
            currentPage = state.currentPage,
            onDismiss = { viewModel.showSplitDialog(false) },
            onExtractToDraft = { range -> viewModel.applySplitExtract(range, shareInsteadOfReplace = false) },
            onExtractAndShare = { range -> viewModel.applySplitExtract(range, shareInsteadOfReplace = true) },
            onRemovePages = { range -> viewModel.applySplitRemovePages(range) },
            onSplitEveryN = { n -> viewModel.applySplitIntoParts(everyNPages = n, splitAtPageOneBased = null) },
            onSplitAtPage = { p -> viewModel.applySplitIntoParts(everyNPages = null, splitAtPageOneBased = p) }
        )
    }

    // 9. Compress Sub-Menu Sheet (Presets + Target Size Force Compression)
    if (state.showCompressDialog) {
        CompressSubMenuSheet(
            currentSizeBytes = state.currentDraftSizeBytes,
            onDismiss = { viewModel.showCompressDialog(false) },
            onSelectPreset = { preset -> viewModel.applyCompressInPlace(preset) },
            onCompressToTargetKb = { kb -> viewModel.applyTargetSizeCompressInPlace(kb) }
        )
    }

    // 9A. Link Remover Sub-Menu Sheet
    if (state.showLinkRemoverDialog) {
        LinkRemoverSubMenuSheet(
            currentPageOneBased = state.currentPage + 1,
            totalPages = state.pageCount,
            onDismiss = { viewModel.showLinkRemoverDialog(false) },
            onApply = { externalOnly, keyword, currentPageOnly ->
                viewModel.applyRemoveLinksInPlace(externalOnly, keyword, currentPageOnly)
            }
        )
    }

    // 9A2. Watermark Remover Sub-Menu Sheet
    if (state.showWatermarkRemoverDialog) {
        WatermarkRemoverSubMenuSheet(
            currentPageOneBased = state.currentPage + 1,
            totalPages = state.pageCount,
            onDismiss = { viewModel.showWatermarkRemoverDialog(false) },
            onApply = { textFilter, autoDetect, currentPageOnly ->
                viewModel.applyRemoveWatermarksInPlace(textFilter, autoDetect, currentPageOnly)
            }
        )
    }

    // 9B. Convert Sub-Menu Sheet (Word, Excel/CSV, Text, Markdown, HTML, JPG, PNG)
    if (state.showConvertSheet) {
        ConvertSubMenuSheet(
            ocrLangCode = state.ocrLangCode,
            onDismiss = { viewModel.showConvertSheet(false) },
            onConvertDoc = { fmt -> viewModel.convertDraftToFormat(fmt, state.ocrLangCode) },
            onExportJpg = {
                viewModel.exportDraftImagesToDownloads(asPng = false)
            },
            onExportPng = {
                viewModel.exportDraftImagesToDownloads(asPng = true)
            }
        )
    }

    // 10. Protect Sub-Menu Sheet (AES-256)
    if (state.showProtectDialog) {
        ProtectSubMenuSheet(
            onDismiss = { viewModel.showProtectDialog(false) },
            onProtectExport = { userPwd, ownerPwd, stripMeta ->
                viewModel.prepareProtectExport(userPwd, ownerPwd, stripMeta)
                onExportProtectedUri()
            }
        )
    }

    // 11. Unlock Sub-Menu Sheet
    if (state.showUnlockDialog) {
        UnlockSubMenuSheet(
            onDismiss = { viewModel.showUnlockDialog(false) },
            onUnlockDraft = { pwd -> viewModel.applyUnlockInPlace(pwd, shareInsteadOfReplace = false) },
            onUnlockAndShare = { pwd -> viewModel.applyUnlockInPlace(pwd, shareInsteadOfReplace = true) }
        )
    }

    // 12. Metadata & Privacy Cleaner Sub-Menu Sheet
    if (state.showMetadataDialog) {
        MetadataSubMenuSheet(
            info = state.metadataInfo,
            onDismiss = { viewModel.closeMetadataDialog() },
            onSave = { title, author, subject, keywords ->
                viewModel.applyMetadataInPlace(title, author, subject, keywords, stripAll = false)
            },
            onStripAll = {
                viewModel.applyMetadataInPlace("", "", "", "", stripAll = true)
            }
        )
    }

    // 13. Permanent Redaction Sub-Menu Sheet (Drag-Box + Search & PII Regex Presets)
    if (state.showPermanentRedactDialog) {
        RedactSubMenuSheet(
            onDismiss = { viewModel.showPermanentRedactDialog(false) },
            onStartDragBox = { viewModel.startDragRedactionMode() },
            onRunSearchRedact = { query, isRegex, stripMeta ->
                viewModel.runSearchAndRedactAllPages(query, isRegex = isRegex, stripMetadata = stripMeta)
            }
        )
    }

    // 13B. Sanitize & Flatten Sub-Menu Sheet
    if (state.showSanitizeDialog) {
        SanitizeSubMenuSheet(
            onDismiss = { viewModel.showSanitizeDialog(false) },
            onApply = { flatAnnots, flatForms, stripMeta ->
                viewModel.applySanitizeInPlace(flatAnnots, flatForms, stripMeta)
            }
        )
    }

    // 14. AcroForm Sheet (Dark-themed + Save Editable or Lock & Flatten)
    if (state.showAcroFormSheet) {
        val formFieldColors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            focusedBorderColor = Color(0xFF60A5FA),
            unfocusedBorderColor = Color(0xFF475569),
            focusedLabelColor = Color(0xFF93C5FD),
            unfocusedLabelColor = Color(0xFF94A3B8),
            cursorColor = Color(0xFF60A5FA)
        )
        ModalBottomSheet(onDismissRequest = { viewModel.closeAcroFormSheet() }, containerColor = OverlayBarBg) {
            Column(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Interactive Form Fields", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                if (state.acroFormFields.isEmpty()) {
                    Text("No native AcroForm fields found on this page.", color = OverlayMuted, fontSize = 13.sp)
                } else {
                    Text("${state.acroFormFields.size} field(s) detected on current page", color = Color(0xFF93C5FD), fontSize = 12.sp)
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
                                colors = formFieldColors,
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.applyAcroFormUpdatesToDraft(flattenForms = true) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Lock & Flatten", color = Color(0xFFFCA5A5))
                        }
                        Button(
                            onClick = { viewModel.applyAcroFormUpdatesToDraft(flattenForms = false) },
                            colors = ButtonDefaults.buttonColors(containerColor = OverlayAccent),
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) { Text("Save Editable") }
                    }
                }
            }
        }
    }

    // 15. Organize Pages Sheet
    if (state.showPagesOrganizerSheet) {
        OrganizePagesStudioDialog(
            thumbs = state.organizerThumbs,
            onDismiss = { viewModel.closePagesOrganizer() },
            onMoveStep = { idx, delta -> viewModel.moveOrganizerThumb(idx, delta) },
            onMoveTo = { fromIdx, toIdx -> viewModel.moveOrganizerThumbTo(fromIdx, toIdx) },
            onRotate = { id, deg -> viewModel.rotateOrganizerThumb(id, deg) },
            onDuplicate = { idx -> viewModel.duplicateOrganizerThumb(idx) },
            onReplace = { id ->
                viewModel.markOrganizerPageForReplace(id)
                onPickReplacePagePdf()
            },
            onInsertBlankAfter = { idx -> viewModel.insertBlankPageInOrganizer(idx) },
            onReverseAll = { viewModel.reverseOrganizerThumbs() },
            onDelete = { id -> viewModel.deleteOrganizerThumb(id) },
            onApply = { viewModel.applyPagesOrganizerToDraft() }
        )
    }

    // 15B. Add Page Sub-Menu Sheet (Style, Size, Orientation, Count, Exact Insert Position, From PDF / Image)
    if (state.showAddPageSheet) {
        AddPageSubMenuSheet(
            currentPage = state.currentPage,
            totalPages = state.pageCount,
            onDismiss = { viewModel.showAddPageSheet(false) },
            onAddPages = { style, size, landscape, count, insertAt ->
                viewModel.insertCustomPagesToDraft(style, size, landscape, count, insertAt)
            },
            onPickFromPdf = { insertAt ->
                viewModel.prepareAddPageFromSourceAt(insertAt)
                onPickAddPagePdf()
            },
            onPickFromImage = { insertAt ->
                viewModel.prepareAddPageFromSourceAt(insertAt)
                onPickAddPageImage()
            }
        )
    }

    // 15C. Insert Hyperlink Sub-Menu Sheet (Adobe-grade URL or Page Jump)
    if (state.showInsertLinkSheet) {
        InsertLinkSubMenuSheet(
            totalPages = state.pageCount,
            currentPage = state.currentPage,
            onDismiss = { viewModel.showInsertLinkSheet(false) },
            onInsert = { url, targetPage, label, style ->
                viewModel.insertHyperlinkToPage(url, targetPage, label, style)
            }
        )
    }

    // 16. Unified OCR & Text Sub-Menu Sheet (Per-Page Copy, Copy All, Export .TXT / .MD)
    if (state.showTextOcrSheet) {
        OcrAndTextSubMenuSheet(
            currentPage = state.currentPage,
            totalPages = state.pageCount,
            ocrLangCode = state.ocrLangCode,
            extractedPagesText = state.extractedPagesText,
            extractedTextOutput = state.extractedTextOutput,
            onDismiss = { viewModel.closeTextAndOcrSheet() },
            onSelectLang = { code -> viewModel.setOcrLangCode(code) },
            onRunOcr = { code, currentOnly -> viewModel.runOfflineOcrInPlace(code, currentPageOnly = currentOnly) },
            onExportTxtPicker = onExportTextUri,
            onSaveFormat = { fmt ->
                viewModel.closeTextAndOcrSheet()
                viewModel.convertDraftToFormat(fmt, state.ocrLangCode)
            }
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

    // 19. Interactive Image Crop Dialog (for Insert Image, Replace Image, and Crop on any Image/Sign layer)
    val cropState = state.pendingImageCrop
    if (cropState != null) {
        ImageCropDialog(
            pending = cropState,
            onDismiss = { viewModel.dismissPendingImageCrop() },
            onConfirm = { l, t, r, b -> viewModel.applyPendingImageCrop(l, t, r, b) }
        )
    }
}

@Composable
private fun ImageCropDialog(
    pending: PendingImageCrop,
    onDismiss: () -> Unit,
    onConfirm: (Float, Float, Float, Float) -> Unit
) {
    var leftNorm by remember(pending.sourceFilePath) { mutableStateOf(0f) }
    var topNorm by remember(pending.sourceFilePath) { mutableStateOf(0f) }
    var rightNorm by remember(pending.sourceFilePath) { mutableStateOf(1f) }
    var bottomNorm by remember(pending.sourceFilePath) { mutableStateOf(1f) }
    var selectedAspect by remember(pending.sourceFilePath) { mutableStateOf("Free") }

    val bmp = pending.previewBitmap
    val imgAspect = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()).coerceIn(0.15f, 6f)

    fun applyAspectPreset(label: String, targetRatio: Float?) {
        selectedAspect = label
        if (targetRatio == null) return
        // Desired normalized ratio (right-left)*imgW / ((bottom-top)*imgH) == targetRatio
        val normRatio = targetRatio / imgAspect
        var w = 0.86f
        var h = w / normRatio
        if (h > 0.86f) {
            h = 0.86f
            w = h * normRatio
        }
        w = w.coerceIn(0.15f, 1f)
        h = h.coerceIn(0.15f, 1f)
        leftNorm = (0.5f - w / 2f).coerceIn(0f, 1f - w)
        rightNorm = leftNorm + w
        topNorm = (0.5f - h / 2f).coerceIn(0f, 1f - h)
        bottomNorm = topNorm + h
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0B0D12))
                .navigationBarsPadding()
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .background(Color(0xFF141720))
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = Color(0xFFCBD5E1))
                }
                Text(
                    text = "Crop Image",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TextButton(onClick = {
                        selectedAspect = "Free"
                        leftNorm = 0f; topNorm = 0f; rightNorm = 1f; bottomNorm = 1f
                    }) {
                        Text("Reset", color = Color(0xFF94A3B8), fontSize = 13.sp)
                    }
                    Surface(
                        onClick = { onConfirm(leftNorm, topNorm, rightNorm, bottomNorm) },
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF1473E6)
                    ) {
                        Text(
                            text = if (pending.target == ImageCropTarget.INSERT_NEW) "Insert" else "Apply",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            // Interactive Crop Stage
            var stageSize by remember { mutableStateOf(IntSize.Zero) }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(16.dp)
                    .onSizeChanged { stageSize = it },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Crop preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                if (stageSize.width > 0 && stageSize.height > 0) {
                    val stageW = stageSize.width.toFloat()
                    val stageH = stageSize.height.toFloat()
                    val stageAspect = stageW / stageH
                    val dispW: Float
                    val dispH: Float
                    if (imgAspect > stageAspect) {
                        dispW = stageW
                        dispH = stageW / imgAspect
                    } else {
                        dispH = stageH
                        dispW = stageH * imgAspect
                    }
                    val imgLeft = (stageW - dispW) / 2f
                    val imgTop = (stageH - dispH) / 2f

                    var activeHandle by remember { mutableStateOf(0) } // 1=TL,2=TR,3=BL,4=BR,5=L,6=R,7=T,8=B,9=MOVE

                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(dispW, dispH, imgLeft, imgTop) {
                                detectDragGestures(
                                    onDragStart = { pos ->
                                        val cl = imgLeft + leftNorm * dispW
                                        val ct = imgTop + topNorm * dispH
                                        val cr = imgLeft + rightNorm * dispW
                                        val cb = imgTop + bottomNorm * dispH
                                        val hitR = 42f
                                        fun near(ax: Float, ay: Float) =
                                            kotlin.math.hypot((pos.x - ax).toDouble(), (pos.y - ay).toDouble()) <= hitR

                                        activeHandle = when {
                                            near(cl, ct) -> 1
                                            near(cr, ct) -> 2
                                            near(cl, cb) -> 3
                                            near(cr, cb) -> 4
                                            kotlin.math.abs(pos.x - cl) <= hitR && pos.y in ct..cb -> 5
                                            kotlin.math.abs(pos.x - cr) <= hitR && pos.y in ct..cb -> 6
                                            kotlin.math.abs(pos.y - ct) <= hitR && pos.x in cl..cr -> 7
                                            kotlin.math.abs(pos.y - cb) <= hitR && pos.x in cl..cr -> 8
                                            pos.x in cl..cr && pos.y in ct..cb -> 9
                                            else -> 0
                                        }
                                    },
                                    onDrag = { change, drag ->
                                        change.consume()
                                        if (activeHandle == 0) return@detectDragGestures
                                        val dx = drag.x / dispW
                                        val dy = drag.y / dispH
                                        val minSpan = 0.08f
                                        when (activeHandle) {
                                            1 -> {
                                                leftNorm = (leftNorm + dx).coerceIn(0f, rightNorm - minSpan)
                                                topNorm = (topNorm + dy).coerceIn(0f, bottomNorm - minSpan)
                                            }
                                            2 -> {
                                                rightNorm = (rightNorm + dx).coerceIn(leftNorm + minSpan, 1f)
                                                topNorm = (topNorm + dy).coerceIn(0f, bottomNorm - minSpan)
                                            }
                                            3 -> {
                                                leftNorm = (leftNorm + dx).coerceIn(0f, rightNorm - minSpan)
                                                bottomNorm = (bottomNorm + dy).coerceIn(topNorm + minSpan, 1f)
                                            }
                                            4 -> {
                                                rightNorm = (rightNorm + dx).coerceIn(leftNorm + minSpan, 1f)
                                                bottomNorm = (bottomNorm + dy).coerceIn(topNorm + minSpan, 1f)
                                            }
                                            5 -> leftNorm = (leftNorm + dx).coerceIn(0f, rightNorm - minSpan)
                                            6 -> rightNorm = (rightNorm + dx).coerceIn(leftNorm + minSpan, 1f)
                                            7 -> topNorm = (topNorm + dy).coerceIn(0f, bottomNorm - minSpan)
                                            8 -> bottomNorm = (bottomNorm + dy).coerceIn(topNorm + minSpan, 1f)
                                            9 -> {
                                                val w = rightNorm - leftNorm
                                                val h = bottomNorm - topNorm
                                                val nl = (leftNorm + dx).coerceIn(0f, 1f - w)
                                                val nt = (topNorm + dy).coerceIn(0f, 1f - h)
                                                leftNorm = nl; rightNorm = nl + w
                                                topNorm = nt; bottomNorm = nt + h
                                            }
                                        }
                                    },
                                    onDragEnd = { activeHandle = 0 },
                                    onDragCancel = { activeHandle = 0 }
                                )
                            }
                    ) {
                        val cl = imgLeft + leftNorm * dispW
                        val ct = imgTop + topNorm * dispH
                        val cr = imgLeft + rightNorm * dispW
                        val cb = imgTop + bottomNorm * dispH
                        val cw = (cr - cl).coerceAtLeast(4f)
                        val ch = (cb - ct).coerceAtLeast(4f)
                        val scrim = Color(0xA6000000)

                        // Dark scrim outside crop region (within image bounds)
                        drawRect(scrim, Offset(imgLeft, imgTop), Size(dispW, (ct - imgTop).coerceAtLeast(0f)))
                        drawRect(scrim, Offset(imgLeft, cb), Size(dispW, (imgTop + dispH - cb).coerceAtLeast(0f)))
                        drawRect(scrim, Offset(imgLeft, ct), Size((cl - imgLeft).coerceAtLeast(0f), ch))
                        drawRect(scrim, Offset(cr, ct), Size((imgLeft + dispW - cr).coerceAtLeast(0f), ch))

                        // Rule-of-thirds grid
                        val gridColor = Color(0x55FFFFFF)
                        drawLine(gridColor, Offset(cl + cw / 3f, ct), Offset(cl + cw / 3f, cb), strokeWidth = 1f)
                        drawLine(gridColor, Offset(cl + 2f * cw / 3f, ct), Offset(cl + 2f * cw / 3f, cb), strokeWidth = 1f)
                        drawLine(gridColor, Offset(cl, ct + ch / 3f), Offset(cr, ct + ch / 3f), strokeWidth = 1f)
                        drawLine(gridColor, Offset(cl, ct + 2f * ch / 3f), Offset(cr, ct + 2f * ch / 3f), strokeWidth = 1f)

                        // Crisp border
                        drawRect(Color.White, Offset(cl, ct), Size(cw, ch), style = Stroke(2.2f))

                        // Corner handles
                        val handleR = 9.dp.toPx()
                        listOf(
                            Offset(cl, ct), Offset(cr, ct),
                            Offset(cl, cb), Offset(cr, cb)
                        ).forEach { pt ->
                            drawCircle(Color(0xFF1473E6), radius = handleR, center = pt)
                            drawCircle(Color.White, radius = handleR, center = pt, style = Stroke(2.2.dp.toPx()))
                        }
                    }
                }
            }

            // Aspect ratio presets bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF141720))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(
                    "Free" to null,
                    "1:1" to 1f,
                    "3:4" to 0.75f,
                    "4:3" to 1.333f,
                    "16:9" to 1.777f
                ).forEach { (lbl, ratio) ->
                    OverlayMiniPill(lbl, selectedAspect == lbl) {
                        applyAspectPreset(lbl, ratio)
                    }
                }
            }
        }
    }
}


@Composable
private fun OrganizePagesStudioDialog(
    thumbs: List<EditorPageThumb>,
    onDismiss: () -> Unit,
    onMoveStep: (Int, Int) -> Unit,
    onMoveTo: (Int, Int) -> Unit,
    onRotate: (String, Int) -> Unit,
    onDuplicate: (Int) -> Unit,
    onReplace: (String) -> Unit,
    onInsertBlankAfter: (Int) -> Unit,
    onReverseAll: () -> Unit,
    onDelete: (String) -> Unit,
    onApply: () -> Unit
) {
    var selectedId by remember(thumbs.size) {
        mutableStateOf(thumbs.firstOrNull()?.id)
    }
    val selectedIndex = thumbs.indexOfFirst { it.id == selectedId }.let { idx ->
        if (idx >= 0) idx else 0
    }
    val selectedThumb = thumbs.getOrNull(selectedIndex)
    var showMoveToPicker by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0E1016))
                .navigationBarsPadding()
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .background(Color(0xFF151821))
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = Color(0xFFCBD5E1))
                }
                Text(
                    text = "Organize (${thumbs.size} pages)",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TextButton(onClick = onReverseAll) {
                        Text("Reverse", color = Color(0xFF94A3B8), fontSize = 12.sp)
                    }
                    Surface(
                        onClick = onApply,
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF1473E6)
                    ) {
                        Text(
                            text = "Apply",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            // Visual Page Thumbnail Grid (See pages live while reordering, rotating, replacing!)
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(thumbs, key = { _, item -> item.id }) { idx, thumb ->
                    val isSelected = selectedThumb?.id == thumb.id
                    var cardDragOffset by remember(thumb.id) { mutableStateOf(Offset.Zero) }
                    var isDraggingCard by remember(thumb.id) { mutableStateOf(false) }
                    var cardSize by remember { mutableStateOf(IntSize.Zero) }
                    Surface(
                        onClick = { selectedId = thumb.id },
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFF191D28),
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(if (isDraggingCard) 10f else 0f)
                            .onSizeChanged { cardSize = it }
                            .graphicsLayer {
                                translationX = cardDragOffset.x
                                translationY = cardDragOffset.y
                                scaleX = if (isDraggingCard) 1.05f else 1f
                                scaleY = if (isDraggingCard) 1.05f else 1f
                            }
                            .pointerInput(thumb.id, idx, thumbs.size, cardSize) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        selectedId = thumb.id
                                        isDraggingCard = true
                                        cardDragOffset = Offset.Zero
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        cardDragOffset += dragAmount
                                        val cw = cardSize.width.coerceAtLeast(120).toFloat()
                                        val ch = cardSize.height.coerceAtLeast(160).toFloat()
                                        val colShift = (cardDragOffset.x / (cw * 0.72f)).roundToInt()
                                        val rowShift = (cardDragOffset.y / (ch * 0.68f)).roundToInt()
                                        val targetIdx = (idx + colShift + rowShift * 2).coerceIn(0, thumbs.lastIndex)
                                        if (targetIdx != idx) {
                                            onMoveTo(idx, targetIdx)
                                            cardDragOffset = Offset.Zero
                                        }
                                    },
                                    onDragEnd = {
                                        isDraggingCard = false
                                        cardDragOffset = Offset.Zero
                                    },
                                    onDragCancel = {
                                        isDraggingCard = false
                                        cardDragOffset = Offset.Zero
                                    }
                                )
                            }
                            .border(
                                width = if (isSelected || isDraggingCard) 2.2.dp else 1.dp,
                                color = if (isDraggingCard) Color(0xFF38BDF8) else if (isSelected) Color(0xFF1473E6) else Color(0xFF2B303E),
                                shape = RoundedCornerShape(12.dp)
                            )
                    ) {
                        Column(
                            modifier = Modifier.padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(176.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF0B0D12)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (!thumb.bitmap.isRecycled) {
                                    Image(
                                        bitmap = thumb.bitmap.asImageBitmap(),
                                        contentDescription = "Page ${idx + 1}",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(4.dp)
                                            .graphicsLayer {
                                                rotationZ = thumb.extraRotationDeg.toFloat()
                                            }
                                    )
                                }
                                // Page number badge (tap to jump/move!)
                                Surface(
                                    onClick = {
                                        selectedId = thumb.id
                                        showMoveToPicker = true
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSelected) Color(0xFF1473E6) else Color(0xCC111827),
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(6.dp)
                                ) {
                                    Text(
                                        text = "#${idx + 1}",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                if (thumb.extraRotationDeg != 0) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color(0xCC0F172A),
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(6.dp)
                                    ) {
                                        Text(
                                            text = "${thumb.extraRotationDeg}°",
                                            color = Color(0xFF38BDF8),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            // Quick 1-tap Left/Right reorder row under each card
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OverlayMiniPill("←", false) {
                                    selectedId = thumb.id
                                    onMoveStep(idx, -1)
                                }
                                Text(
                                    text = "Page ${idx + 1}",
                                    color = if (isSelected) Color.White else Color(0xFF94A3B8),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                OverlayMiniPill("→", false) {
                                    selectedId = thumb.id
                                    onMoveStep(idx, 1)
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Action Bar for Selected Page (Always visible alongside the page thumbnails!)
            if (selectedThumb != null) {
                HorizontalDivider(thickness = 0.5.dp, color = OverlayDivider)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF151821))
                        .padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Selected: Page ${selectedIndex + 1} of ${thumbs.size}",
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 14.dp)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OverlayMiniPill("Move to #", true) { showMoveToPicker = true }
                        OverlayMiniPill("↺ -90°", false) { onRotate(selectedThumb.id, -90) }
                        OverlayMiniPill("↻ +90°", false) { onRotate(selectedThumb.id, 90) }
                        OverlayMiniPill("Replace", false) { onReplace(selectedThumb.id) }
                        OverlayMiniPill("Duplicate", false) { onDuplicate(selectedIndex) }
                        OverlayMiniPill("+ Blank", false) { onInsertBlankAfter(selectedIndex) }
                        OverlayMiniPill("Delete", false, isDanger = true) { onDelete(selectedThumb.id) }
                    }
                }
            }
        }
    }

    // Direct Position Jump Picker (e.g., Move Page 3 -> Position 1 in 1 tap!)
    if (showMoveToPicker && selectedThumb != null) {
        AlertDialog(
            onDismissRequest = { showMoveToPicker = false },
            title = { Text("Move Page ${selectedIndex + 1} to Position") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Tap the target page position:", fontSize = 13.sp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        thumbs.indices.forEach { targetIdx ->
                            OverlayMiniPill("#${targetIdx + 1}", targetIdx == selectedIndex) {
                                onMoveTo(selectedIndex, targetIdx)
                                showMoveToPicker = false
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMoveToPicker = false }) { Text("Close") }
            }
        )
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddPageSubMenuSheet(
    currentPage: Int,
    totalPages: Int,
    onDismiss: () -> Unit,
    onAddPages: (BlankPageStyle, BlankPageSize, Boolean, Int, Int) -> Unit,
    onPickFromPdf: (Int) -> Unit,
    onPickFromImage: (Int) -> Unit
) {
    val safeTotal = totalPages.coerceAtLeast(1)
    val safeCur = currentPage.coerceIn(0, safeTotal - 1)
    var selectedStyle by remember { mutableStateOf(BlankPageStyle.BLANK) }
    var selectedSize by remember { mutableStateOf(BlankPageSize.A4) }
    var landscape by remember { mutableStateOf(false) }
    var pageCount by remember { mutableStateOf(1) }
    // Position mode: 0=After Current, 1=Before Current, 2=At Start, 3=At End, 4=Custom
    var posMode by remember { mutableStateOf(0) }
    var customSlotOneBased by remember { mutableStateOf(safeCur + 2) }

    val insertAtIndex = when (posMode) {
        0 -> (safeCur + 1).coerceIn(0, safeTotal)
        1 -> safeCur.coerceIn(0, safeTotal)
        2 -> 0
        3 -> safeTotal
        else -> (customSlotOneBased - 1).coerceIn(0, safeTotal)
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OverlayBarBg) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Add Page", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)

            // 1. Where to Add (Position Independence)
            Text("Where to Insert (Position #${insertAtIndex + 1})", color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OverlayMiniPill("After Page ${safeCur + 1}", posMode == 0) { posMode = 0 }
                OverlayMiniPill("Before Page ${safeCur + 1}", posMode == 1) { posMode = 1 }
                OverlayMiniPill("At Start (#1)", posMode == 2) { posMode = 2 }
                OverlayMiniPill("At End (#${safeTotal + 1})", posMode == 3) { posMode = 3 }
                OverlayMiniPill("Custom #", posMode == 4) { posMode = 4 }
            }
            if (posMode == 4) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Insert at position:", color = Color(0xFFCBD5E1), fontSize = 12.sp)
                    OverlayMiniPill("−", false) {
                        customSlotOneBased = (customSlotOneBased - 1).coerceIn(1, safeTotal + 1)
                    }
                    Text(
                        text = "#$customSlotOneBased",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    OverlayMiniPill("+", false) {
                        customSlotOneBased = (customSlotOneBased + 1).coerceIn(1, safeTotal + 1)
                    }
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = OverlayDivider)

            // 2. Page Style / Template
            Text("Page Style", color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BlankPageStyle.entries.forEach { st ->
                    OverlayMiniPill(st.label, selectedStyle == st) { selectedStyle = st }
                }
            }

            // 3. Page Size & Orientation
            Text("Page Size & Orientation", color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BlankPageSize.entries.forEach { sz ->
                    OverlayMiniPill(sz.label, selectedSize == sz) { selectedSize = sz }
                }
                OverlayMiniPill(if (landscape) "Landscape" else "Portrait", landscape) {
                    landscape = !landscape
                }
            }

            // 4. Number of Pages
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Number of Pages", color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OverlayMiniPill("−", false) { pageCount = (pageCount - 1).coerceIn(1, 10) }
                    Text("$pageCount", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    OverlayMiniPill("+", false) { pageCount = (pageCount + 1).coerceIn(1, 10) }
                }
            }

            // Primary Confirm Button
            Button(
                onClick = { onAddPages(selectedStyle, selectedSize, landscape, pageCount, insertAtIndex) },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1473E6)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Add $pageCount ${selectedStyle.label} Page(s) at #${insertAtIndex + 1}")
            }

            HorizontalDivider(thickness = 0.5.dp, color = OverlayDivider)

            // 5. Add From External Source (PDF or Photo at chosen position!)
            Text("Or Insert Existing Content at #${insertAtIndex + 1}", color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { onPickFromPdf(insertAtIndex) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("From PDF")
                }
                OutlinedButton(
                    onClick = { onPickFromImage(insertAtIndex) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("From Image")
                }
            }
        }
    }
}


@Composable
private fun MergeQueueTrayBar(
    items: List<MergeQueueItem>,
    onReorder: (Int, Int) -> Unit,
    onRemove: (String) -> Unit,
    onAddMorePdf: () -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF161922))
    ) {
        HorizontalDivider(thickness = 0.5.dp, color = OverlayDivider)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items.forEachIndexed { idx, item ->
                var dragX by remember(item.id) { mutableStateOf(0f) }
                var isDragging by remember(item.id) { mutableStateOf(false) }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isDragging) Color(0xFF1E3A5F) else Color(0xFF232734),
                    modifier = Modifier
                        .height(56.dp)
                        .zIndex(if (isDragging) 10f else 0f)
                        .offset { IntOffset(dragX.roundToInt(), 0) }
                        .graphicsLayer {
                            scaleX = if (isDragging) 1.06f else 1f
                            scaleY = if (isDragging) 1.06f else 1f
                        }
                        .border(
                            width = if (isDragging) 1.5.dp else 0.8.dp,
                            color = if (isDragging) Color(0xFF38BDF8) else Color(0xFF33394A),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .pointerInput(item.id, idx, items.size) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    isDragging = true
                                    dragX = 0f
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    dragX += dragAmount.x
                                    val stepPx = 110f
                                    if (dragX > stepPx && idx < items.lastIndex) {
                                        onReorder(idx, idx + 1)
                                        dragX = 0f
                                    } else if (dragX < -stepPx && idx > 0) {
                                        onReorder(idx, idx - 1)
                                        dragX = 0f
                                    }
                                },
                                onDragEnd = {
                                    isDragging = false
                                    dragX = 0f
                                },
                                onDragCancel = {
                                    isDragging = false
                                    dragX = 0f
                                }
                            )
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 32.dp, height = 44.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xFF0E1016)),
                            contentAlignment = Alignment.Center
                        ) {
                            val bmp = item.thumbnail
                            if (bmp != null && !bmp.isRecycled) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = item.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text("${idx + 1}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = Color(0xCC1473E6),
                                modifier = Modifier.align(Alignment.TopStart)
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.width(64.dp)) {
                            Text(
                                text = item.title,
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                            Text(
                                text = "${item.pageCount}p",
                                color = Color(0xFF94A3B8),
                                fontSize = 9.sp
                            )
                        }
                        if (items.size > 1) {
                            Text(
                                text = "✕",
                                color = Color(0xFF94A3B8),
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { onRemove(item.id) }
                                    .padding(3.dp)
                            )
                        }
                    }
                }
            }

            // '+' Add Another PDF Chip
            Surface(
                onClick = onAddMorePdf,
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFF1473E6),
                modifier = Modifier.height(52.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("+", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Add PDF", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Medium)
                }
            }

            OverlayMiniPill("Done", false) { onClose() }
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PageNumbersSubMenuSheet(
    totalPages: Int,
    onDismiss: () -> Unit,
    onApply: (PageNumbersConfig) -> Unit
) {
    val safeTotal = totalPages.coerceAtLeast(1)
    var includePageNumbers by remember { mutableStateOf(true) }
    var position by remember { mutableStateOf(PageNumberPosition.BOTTOM_CENTER) }
    var formatTemplate by remember { mutableStateOf("Page {page} of {total}") }
    var startNumber by remember { mutableStateOf(1) }
    var scope by remember { mutableStateOf(PageNumberScope.ALL) }
    var customRange by remember { mutableStateOf(if (safeTotal >= 2) "2-$safeTotal" else "1") }
    var fontSizePt by remember { mutableStateOf(10f) }
    var colorArgb by remember { mutableStateOf(0xFF334155.toInt()) }
    var marginPt by remember { mutableStateOf(24f) }
    var headerText by remember { mutableStateOf("") }
    var footerText by remember { mutableStateOf("") }

    val previewSample = remember(formatTemplate, startNumber, safeTotal) {
        formatTemplate
            .replace("{page02}", String.format(java.util.Locale.US, "%02d", startNumber))
            .replace("{page}", startNumber.toString())
            .replace("{total}", safeTotal.toString())
            .replace("{roman}", if (startNumber <= 0) startNumber.toString() else "i")
    }

    val darkFieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        focusedBorderColor = Color(0xFF60A5FA),
        unfocusedBorderColor = Color(0xFF475569),
        focusedLabelColor = Color(0xFF93C5FD),
        unfocusedLabelColor = Color(0xFF94A3B8),
        cursorColor = Color(0xFF60A5FA)
    )

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OverlayBarBg) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Page Numbers & Header/Footer", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text(
                        text = if (includePageNumbers) {
                            "${position.label} • \"$previewSample\" • ${fontSizePt.toInt()}pt"
                        } else {
                            "Header / Footer only • ${fontSizePt.toInt()}pt"
                        },
                        color = Color(0xFF93C5FD),
                        fontSize = 12.sp
                    )
                }
                Switch(
                    checked = includePageNumbers,
                    onCheckedChange = { includePageNumbers = it }
                )
            }

            if (includePageNumbers) {
                // 1. Position (6-slot grid: Top / Bottom x Left / Center / Right)
                Text("Position", color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PageNumberPosition.entries.chunked(3).forEach { rowPositions ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowPositions.forEach { pos ->
                                Box(modifier = Modifier.weight(1f)) {
                                    OverlayMiniPill(pos.label, position == pos) { position = pos }
                                }
                            }
                        }
                    }
                }

                // 2. Number Format
                Text("Number Format", color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "1, 2, 3" to "{page}",
                        "1 / N" to "{page} / {total}",
                        "Page 1" to "Page {page}",
                        "Page 1 of N" to "Page {page} of {total}",
                        "01, 02" to "{page02}",
                        "Roman (i, ii)" to "{roman}"
                    ).forEach { (label, tpl) ->
                        OverlayMiniPill(label, formatTemplate == tpl) { formatTemplate = tpl }
                    }
                }

                // 3. Start Number
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Start Numbering From", color = Color(0xFFCBD5E1), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OverlayMiniPill("−", false) { startNumber = (startNumber - 1).coerceAtLeast(0) }
                        Text("$startNumber", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        OverlayMiniPill("+", false) { startNumber = (startNumber + 1).coerceAtMost(9999) }
                    }
                }
            }

            // 4. Apply To Scope
            Text("Apply To Pages", color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PageNumberScope.entries.forEach { sc ->
                    OverlayMiniPill(sc.label, scope == sc) { scope = sc }
                }
            }
            if (scope == PageNumberScope.CUSTOM) {
                OutlinedTextField(
                    value = customRange,
                    onValueChange = { customRange = it },
                    label = { Text("Custom Page Range (e.g. 2-$safeTotal, 5)") },
                    singleLine = true,
                    colors = darkFieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // 5. Font Size & Edge Margin
            Text("Font Size & Edge Margin", color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(8f, 10f, 12f, 14f).forEach { sz ->
                    OverlayMiniPill("${sz.toInt()}pt", kotlin.math.abs(fontSizePt - sz) < 0.5f) { fontSizePt = sz }
                }
                Spacer(Modifier.width(4.dp))
                listOf("Compact" to 12f, "Normal" to 24f, "Wide" to 36f).forEach { (lbl, m) ->
                    OverlayMiniPill(lbl, kotlin.math.abs(marginPt - m) < 1f) { marginPt = m }
                }
            }

            // 6. Text Color
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Color:", color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                listOf(
                    0xFF334155.toInt(),
                    0xFF000000.toInt(),
                    0xFF1E3A8A.toInt(),
                    0xFF991B1B.toInt(),
                    0xFFFFFFFF.toInt()
                ).forEach { c ->
                    val sel = colorArgb == c
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .background(Color(c), CircleShape)
                            .border(
                                width = if (sel) 2.5.dp else 1.dp,
                                color = if (sel) Color(0xFF60A5FA) else Color(0xFF64748B),
                                shape = CircleShape
                            )
                            .clickable { colorArgb = c }
                    )
                }
            }

            // 7. Optional Header & Footer text
            OutlinedTextField(
                value = headerText,
                onValueChange = { headerText = it },
                label = { Text("Header text (optional, supports {page}, {total})") },
                singleLine = true,
                colors = darkFieldColors,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = footerText,
                onValueChange = { footerText = it },
                label = { Text("Footer text (optional, supports {page}, {total})") },
                singleLine = true,
                colors = darkFieldColors,
                modifier = Modifier.fillMaxWidth()
            )

            // 8. Actions
            val canApply = includePageNumbers || headerText.isNotBlank() || footerText.isNotBlank()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Cancel", color = Color(0xFFCBD5E1))
                }
                Button(
                    enabled = canApply,
                    onClick = {
                        onApply(
                            PageNumbersConfig(
                                includePageNumbers = includePageNumbers,
                                position = position,
                                formatTemplate = formatTemplate,
                                startNumber = startNumber,
                                scope = scope,
                                customRange = customRange,
                                fontSizePt = fontSizePt,
                                colorArgb = colorArgb,
                                marginPt = marginPt,
                                headerText = headerText,
                                footerText = footerText
                            )
                        )
                    },
                    modifier = Modifier.weight(1.4f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB))
                ) {
                    Text("Apply to PDF")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SplitSubMenuSheet(
    totalPages: Int,
    currentPage: Int,
    onDismiss: () -> Unit,
    onExtractToDraft: (String) -> Unit,
    onExtractAndShare: (String) -> Unit,
    onRemovePages: (String) -> Unit,
    onSplitEveryN: (Int) -> Unit,
    onSplitAtPage: (Int) -> Unit
) {
    val safeTotal = totalPages.coerceAtLeast(1)
    val safeCurOneBased = (currentPage + 1).coerceIn(1, safeTotal)
    // Mode: 0 = Extract Pages, 1 = Remove Pages, 2 = Split into Parts
    var mode by remember { mutableStateOf(0) }
    var rangeText by remember { mutableStateOf("1-$safeTotal") }
    var everyN by remember { mutableStateOf(2.coerceAtMost(safeTotal)) }
    var splitAtOneBased by remember { mutableStateOf(safeCurOneBased.coerceIn(1, (safeTotal - 1).coerceAtLeast(1))) }

    val selectedSet = remember(rangeText, safeTotal) {
        PdfPageRangeParser.parse(rangeText, safeTotal).getOrNull()?.map { it + 1 }?.toSet() ?: emptySet()
    }

    fun compressPageNumbers(pages: Collection<Int>): String {
        val sorted = pages.filter { it in 1..safeTotal }.distinct().sorted()
        if (sorted.isEmpty()) return ""
        val parts = mutableListOf<String>()
        var start = sorted.first()
        var prev = start
        for (i in 1 until sorted.size) {
            val cur = sorted[i]
            if (cur == prev + 1) {
                prev = cur
            } else {
                parts.add(if (start == prev) "$start" else "$start-$prev")
                start = cur
                prev = cur
            }
        }
        parts.add(if (start == prev) "$start" else "$start-$prev")
        return parts.joinToString(", ")
    }

    val darkFieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        focusedBorderColor = Color(0xFF60A5FA),
        unfocusedBorderColor = Color(0xFF475569),
        focusedLabelColor = Color(0xFF93C5FD),
        unfocusedLabelColor = Color(0xFF94A3B8),
        cursorColor = Color(0xFF60A5FA)
    )

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OverlayBarBg) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column {
                Text("Split & Extract Pages", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(
                    "Total: $safeTotal page(s) • Current: #$safeCurOneBased",
                    color = Color(0xFF93C5FD),
                    fontSize = 12.sp
                )
            }

            // Mode Tabs
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OverlayMiniPill("Extract Pages", mode == 0) { mode = 0 }
                OverlayMiniPill("Remove Pages", mode == 1) { mode = 1 }
                OverlayMiniPill("Split into Parts", mode == 2) { mode = 2 }
            }

            if (mode == 0 || mode == 1) {
                // Quick Presets
                Text("Quick Selection", color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OverlayMiniPill("Current (#$safeCurOneBased)", rangeText == "$safeCurOneBased") {
                        rangeText = "$safeCurOneBased"
                    }
                    OverlayMiniPill("Odd Pages", false) {
                        rangeText = compressPageNumbers((1..safeTotal).filter { it % 2 == 1 })
                    }
                    OverlayMiniPill("Even Pages", false) {
                        val evens = (1..safeTotal).filter { it % 2 == 0 }
                        if (evens.isNotEmpty()) rangeText = compressPageNumbers(evens)
                    }
                    OverlayMiniPill("1st Half", false) {
                        val mid = (safeTotal + 1) / 2
                        rangeText = if (mid <= 1) "1" else "1-$mid"
                    }
                    OverlayMiniPill("2nd Half", false) {
                        val mid = (safeTotal + 1) / 2
                        val start = (mid + 1).coerceAtMost(safeTotal)
                        rangeText = if (start >= safeTotal) "$safeTotal" else "$start-$safeTotal"
                    }
                    OverlayMiniPill("All", rangeText == "1-$safeTotal") {
                        rangeText = "1-$safeTotal"
                    }
                }

                // Range Input
                OutlinedTextField(
                    value = rangeText,
                    onValueChange = { rangeText = it },
                    label = {
                        Text(
                            if (mode == 0) "Pages to Extract (e.g. 1-3, 5)"
                            else "Pages to Remove (e.g. 2, 4-6)"
                        )
                    },
                    singleLine = true,
                    colors = darkFieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                // Visual Page Number Grid (up to 60 pages for clean mobile tapping)
                if (safeTotal <= 60) {
                    Text(
                        "Tap pages to toggle (${selectedSet.size} selected)",
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        (1..safeTotal).chunked(7).forEach { rowPages ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                rowPages.forEach { pNum ->
                                    val isSel = pNum in selectedSet
                                    Box(modifier = Modifier.weight(1f)) {
                                        OverlayMiniPill("$pNum", isSel) {
                                            val next = selectedSet.toMutableSet()
                                            if (isSel) next.remove(pNum) else next.add(pNum)
                                            rangeText = compressPageNumbers(next)
                                        }
                                    }
                                }
                                repeat(7 - rowPages.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                // Actions
                if (mode == 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            enabled = selectedSet.isNotEmpty(),
                            onClick = { onExtractAndShare(rangeText) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Share Copy", color = Color(0xFF93C5FD))
                        }
                        Button(
                            enabled = selectedSet.isNotEmpty(),
                            onClick = { onExtractToDraft(rangeText) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB))
                        ) {
                            Text("Apply to Draft")
                        }
                    }
                } else {
                    val canRemove = selectedSet.isNotEmpty() && selectedSet.size < safeTotal
                    Button(
                        enabled = canRemove,
                        onClick = { onRemovePages(rangeText) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                    ) {
                        Text(
                            if (selectedSet.size >= safeTotal) "Keep at least 1 page"
                            else "Remove ${selectedSet.size} Page(s) from Draft"
                        )
                    }
                }
            } else {
                // Mode 2: Split into Multiple PDF Files in Downloads
                if (safeTotal < 2) {
                    Text(
                        "Need at least 2 pages to split into multiple PDFs.",
                        color = Color(0xFFFCA5A5),
                        fontSize = 13.sp
                    )
                } else {
                    // Option A: Split Every N Pages
                    Surface(
                        color = Color(0xFF1E293B),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val partsCount = (safeTotal + everyN - 1) / everyN
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("Split Every N Pages", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Text("Creates $partsCount PDF file(s) in Downloads", color = Color(0xFF94A3B8), fontSize = 11.sp)
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OverlayMiniPill("−", false) { everyN = (everyN - 1).coerceAtLeast(1) }
                                    Text("$everyN", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                    OverlayMiniPill("+", false) { everyN = (everyN + 1).coerceAtMost(safeTotal) }
                                }
                            }
                            Button(
                                onClick = { onSplitEveryN(everyN) },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB))
                            ) {
                                Text("Split Every $everyN Page(s) -> Downloads")
                            }
                        }
                    }

                    // Option B: Split into 2 Parts at Page #X
                    Surface(
                        color = Color(0xFF1E293B),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("Split into 2 Parts at Page", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Text(
                                        "Part 1: 1–$splitAtOneBased • Part 2: ${splitAtOneBased + 1}–$safeTotal",
                                        color = Color(0xFF94A3B8),
                                        fontSize = 11.sp
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OverlayMiniPill("−", false) {
                                        splitAtOneBased = (splitAtOneBased - 1).coerceAtLeast(1)
                                    }
                                    Text("#$splitAtOneBased", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                    OverlayMiniPill("+", false) {
                                        splitAtOneBased = (splitAtOneBased + 1).coerceAtMost(safeTotal - 1)
                                    }
                                }
                            }
                            Button(
                                onClick = { onSplitAtPage(splitAtOneBased) },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0EA5E9))
                            ) {
                                Text("Split into 2 PDFs -> Downloads")
                            }
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun protectDarkFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    focusedBorderColor = Color(0xFF60A5FA),
    unfocusedBorderColor = Color(0xFF475569),
    focusedLabelColor = Color(0xFF93C5FD),
    unfocusedLabelColor = Color(0xFF94A3B8),
    cursorColor = Color(0xFF60A5FA)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProtectSubMenuSheet(
    onDismiss: () -> Unit,
    onProtectExport: (userPwd: String, ownerPwd: String, stripMetadata: Boolean) -> Unit
) {
    var userPwd by remember { mutableStateOf("") }
    var confirmPwd by remember { mutableStateOf("") }
    var showPwd by remember { mutableStateOf(false) }
    var separateOwner by remember { mutableStateOf(false) }
    var ownerPwd by remember { mutableStateOf("") }
    var stripMeta by remember { mutableStateOf(false) }

    val hasComma = userPwd.contains(",") || (separateOwner && ownerPwd.contains(","))
    val strengthScore = remember(userPwd) {
        var s = 0
        if (userPwd.length >= 6) s++
        if (userPwd.length >= 10) s++
        if (userPwd.any { it.isDigit() } && userPwd.any { it.isLetter() }) s++
        if (userPwd.any { !it.isLetterOrDigit() }) s++
        s
    }
    val (strengthLabel, strengthColor) = when {
        userPwd.isEmpty() -> "Enter password" to Color(0xFF94A3B8)
        strengthScore <= 1 -> "Weak" to Color(0xFFEF4444)
        strengthScore == 2 -> "Fair" to Color(0xFFF59E0B)
        strengthScore == 3 -> "Good" to Color(0xFF38BDF8)
        else -> "Strong" to Color(0xFF22C55E)
    }
    val passwordsMatch = userPwd.isNotBlank() && userPwd == confirmPwd
    val canProtect = passwordsMatch && !hasComma && (!separateOwner || ownerPwd.isNotBlank())

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OverlayBarBg) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Protect PDF (AES-256)", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("Encrypts document with 256-bit AES", color = Color(0xFF93C5FD), fontSize = 12.sp)
                }
                OverlayMiniPill(if (showPwd) "Hide" else "Show", showPwd) { showPwd = !showPwd }
            }

            OutlinedTextField(
                value = userPwd,
                onValueChange = { userPwd = it },
                label = { Text("Open Password") },
                visualTransformation = if (showPwd) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                colors = protectDarkFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Strength: $strengthLabel", color = strengthColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                if (hasComma) {
                    Text("Commas (,) are not allowed", color = Color(0xFFEF4444), fontSize = 11.sp)
                }
            }

            OutlinedTextField(
                value = confirmPwd,
                onValueChange = { confirmPwd = it },
                label = { Text("Confirm Password") },
                visualTransformation = if (showPwd) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                colors = protectDarkFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            if (confirmPwd.isNotEmpty() && !passwordsMatch) {
                Text("Passwords do not match", color = Color(0xFFEF4444), fontSize = 11.sp)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Separate Permissions Password", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("Optional owner password for editing/printing", color = Color(0xFF94A3B8), fontSize = 11.sp)
                }
                Switch(checked = separateOwner, onCheckedChange = { separateOwner = it })
            }

            if (separateOwner) {
                OutlinedTextField(
                    value = ownerPwd,
                    onValueChange = { ownerPwd = it },
                    label = { Text("Owner / Permissions Password") },
                    visualTransformation = if (showPwd) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    colors = protectDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Strip Metadata Before Encrypting", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("Removes author, title & creator tags", color = Color(0xFF94A3B8), fontSize = 11.sp)
                }
                Switch(checked = stripMeta, onCheckedChange = { stripMeta = it })
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                ) { Text("Cancel", color = Color(0xFFCBD5E1)) }
                Button(
                    enabled = canProtect,
                    onClick = {
                        val finalOwner = if (separateOwner) ownerPwd else userPwd
                        onProtectExport(userPwd, finalOwner, stripMeta)
                    },
                    modifier = Modifier.weight(1.4f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB))
                ) { Text("Export Protected PDF") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UnlockSubMenuSheet(
    onDismiss: () -> Unit,
    onUnlockDraft: (String) -> Unit,
    onUnlockAndShare: (String) -> Unit
) {
    var pwd by remember { mutableStateOf("") }
    var showPwd by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OverlayBarBg) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Unlock PDF", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("Permanently remove password encryption", color = Color(0xFF93C5FD), fontSize = 12.sp)
                }
                OverlayMiniPill(if (showPwd) "Hide" else "Show", showPwd) { showPwd = !showPwd }
            }

            OutlinedTextField(
                value = pwd,
                onValueChange = { pwd = it },
                label = { Text("Current PDF Password") },
                visualTransformation = if (showPwd) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                colors = protectDarkFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    enabled = pwd.isNotBlank(),
                    onClick = { onUnlockAndShare(pwd) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                ) { Text("Share Unlocked", color = Color(0xFF93C5FD)) }
                Button(
                    enabled = pwd.isNotBlank(),
                    onClick = { onUnlockDraft(pwd) },
                    modifier = Modifier.weight(1.2f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB))
                ) { Text("Unlock Draft") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MetadataSubMenuSheet(
    info: com.offlinepdf.studio.core.pdf.PdfMetadataInfo,
    onDismiss: () -> Unit,
    onSave: (title: String, author: String, subject: String, keywords: String) -> Unit,
    onStripAll: () -> Unit
) {
    var title by remember(info) { mutableStateOf(info.title) }
    var author by remember(info) { mutableStateOf(info.author) }
    var subject by remember(info) { mutableStateOf(info.subject) }
    var keywords by remember(info) { mutableStateOf(info.keywords) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OverlayBarBg) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Document Metadata & Privacy", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OverlayMiniPill("Pages: ${info.pageCount}", false) {}
                if (info.creator.isNotBlank()) OverlayMiniPill("Creator: ${info.creator.take(18)}", false) {}
                if (info.producer.isNotBlank()) OverlayMiniPill("Producer: ${info.producer.take(18)}", false) {}
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Title") },
                singleLine = true,
                colors = protectDarkFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = author,
                onValueChange = { author = it },
                label = { Text("Author") },
                singleLine = true,
                colors = protectDarkFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = subject,
                onValueChange = { subject = it },
                label = { Text("Subject") },
                singleLine = true,
                colors = protectDarkFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = keywords,
                onValueChange = { keywords = it },
                label = { Text("Keywords (comma-separated)") },
                singleLine = true,
                colors = protectDarkFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onStripAll,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                ) { Text("Strip All", color = Color(0xFFFCA5A5)) }
                Button(
                    onClick = { onSave(title, author, subject, keywords) },
                    modifier = Modifier.weight(1.3f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB))
                ) { Text("Save Metadata") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RedactSubMenuSheet(
    onDismiss: () -> Unit,
    onStartDragBox: () -> Unit,
    onRunSearchRedact: (query: String, isRegex: Boolean, stripMetadata: Boolean) -> Unit
) {
    var mode by remember { mutableStateOf(0) } // 0 = Search & Redact, 1 = Drag Box
    var query by remember { mutableStateOf("") }
    var isRegex by remember { mutableStateOf(false) }
    var stripMetadata by remember { mutableStateOf(true) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OverlayBarBg) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column {
                Text("Permanent Redaction", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(
                    "Irreversibly removes sensitive content & verifies 0 matches remain",
                    color = Color(0xFFFCA5A5),
                    fontSize = 11.sp
                )
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OverlayMiniPill("Search & Redact", mode == 0) { mode = 0 }
                OverlayMiniPill("Draw Redact Box", mode == 1) { mode = 1 }
            }

            if (mode == 1) {
                Surface(
                    color = Color(0xFF1E293B),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "Drag a rectangle directly over any text, signature, or image area on the page to permanently burn it out.",
                            color = Color(0xFFCBD5E1),
                            fontSize = 12.sp
                        )
                        Button(
                            onClick = onStartDragBox,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                        ) { Text("Start Drag-Box Redaction") }
                    }
                }
            } else {
                Text("Quick PII Presets (Regex)", color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "Emails" to """[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}""",
                        "Phone (IN/Intl)" to """(\+?\d{1,3}[-\s]?)?\d{10}""",
                        "Aadhaar (12-digit)" to """\b\d{4}[\s-]?\d{4}[\s-]?\d{4}\b""",
                        "PAN Card" to """\b[A-Z]{5}\d{4}[A-Z]\b""",
                        "Card Numbers" to """\b(?:\d{4}[\s-]?){3}\d{4}\b""",
                        "URLs" to """https?://[^\s]+"""
                    ).forEach { (label, rx) ->
                        OverlayMiniPill(label, isRegex && query == rx) {
                            query = rx
                            isRegex = true
                        }
                    }
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(if (isRegex) "Regex pattern to redact" else "Exact text to redact") },
                    singleLine = true,
                    colors = protectDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Use Regex Pattern", color = Color.White, fontSize = 13.sp)
                    Switch(checked = isRegex, onCheckedChange = { isRegex = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Strip Metadata After Redact", color = Color.White, fontSize = 13.sp)
                    Switch(checked = stripMetadata, onCheckedChange = { stripMetadata = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) { Text("Cancel", color = Color(0xFFCBD5E1)) }
                    Button(
                        enabled = query.isNotBlank(),
                        onClick = { onRunSearchRedact(query, isRegex, stripMetadata) },
                        modifier = Modifier.weight(1.4f),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                    ) { Text("Redact Permanently") }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SanitizeSubMenuSheet(
    onDismiss: () -> Unit,
    onApply: (flattenAnnotations: Boolean, flattenForms: Boolean, stripMetadata: Boolean) -> Unit
) {
    var flattenAnnotations by remember { mutableStateOf(true) }
    var flattenForms by remember { mutableStateOf(true) }
    var stripMetadata by remember { mutableStateOf(true) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OverlayBarBg) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column {
                Text("Sanitize & Flatten PDF", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(
                    "Locks edits & strips hidden tracking info before sharing",
                    color = Color(0xFF93C5FD),
                    fontSize = 12.sp
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Flatten Annotations", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("Burns highlights, text, drawings & stamps permanently", color = Color(0xFF94A3B8), fontSize = 11.sp)
                }
                Switch(checked = flattenAnnotations, onCheckedChange = { flattenAnnotations = it })
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Flatten Form Fields", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("Makes interactive AcroForm fields read-only", color = Color(0xFF94A3B8), fontSize = 11.sp)
                }
                Switch(checked = flattenForms, onCheckedChange = { flattenForms = it })
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Strip Hidden Metadata", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("Clears Author, Title, Creator & Producer tags", color = Color(0xFF94A3B8), fontSize = 11.sp)
                }
                Switch(checked = stripMetadata, onCheckedChange = { stripMetadata = it })
            }

            val canApply = flattenAnnotations || flattenForms || stripMetadata
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                ) { Text("Cancel", color = Color(0xFFCBD5E1)) }
                Button(
                    enabled = canApply,
                    onClick = { onApply(flattenAnnotations, flattenForms, stripMetadata) },
                    modifier = Modifier.weight(1.4f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB))
                ) { Text("Sanitize & Flatten") }
            }
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CompressSubMenuSheet(
    currentSizeBytes: Long,
    onDismiss: () -> Unit,
    onSelectPreset: (PdfCompressPreset) -> Unit,
    onCompressToTargetKb: (Long) -> Unit
) {
    var mode by remember { mutableStateOf(0) } // 0 = Quality Presets, 1 = Target Size
    var targetKbText by remember { mutableStateOf("200") }
    val sizeText = remember(currentSizeBytes) {
        val kb = currentSizeBytes / 1024.0
        if (kb >= 1024.0) String.format(java.util.Locale.US, "%.2f MB", kb / 1024.0)
        else String.format(java.util.Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OverlayBarBg) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column {
                Text("Compress PDF", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(
                    "Current Size: $sizeText • Page setup & dimensions stay 100% intact",
                    color = Color(0xFF93C5FD),
                    fontSize = 12.sp
                )
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OverlayMiniPill("Quality Presets", mode == 0) { mode = 0 }
                OverlayMiniPill("Target Size (KB / MB)", mode == 1) { mode = 1 }
            }

            if (mode == 0) {
                PdfCompressPreset.entries.forEach { preset ->
                    Surface(
                        onClick = { onSelectPreset(preset) },
                        color = Color(0xFF1E293B),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(preset.label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(preset.description, color = Color(0xFF94A3B8), fontSize = 11.sp)
                        }
                    }
                }
            } else {
                Text("Quick Target Size", color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "100 KB" to "100",
                        "200 KB" to "200",
                        "500 KB" to "500",
                        "1 MB" to "1024",
                        "2 MB" to "2048"
                    ).forEach { (lbl, kbVal) ->
                        OverlayMiniPill(lbl, targetKbText == kbVal) { targetKbText = kbVal }
                    }
                }

                OutlinedTextField(
                    value = targetKbText,
                    onValueChange = { input -> targetKbText = input.filter { it.isDigit() }.take(6) },
                    label = { Text("Preferred Max Size (in KB, e.g. 250)") },
                    singleLine = true,
                    colors = protectDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    "Automatically tries lossless first, then steps down DPI & JPEG quality until your target size is reached while keeping exact page setup.",
                    color = Color(0xFF94A3B8),
                    fontSize = 11.sp
                )

                val parsedKb = targetKbText.toLongOrNull() ?: 0L
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) { Text("Cancel", color = Color(0xFFCBD5E1)) }
                    Button(
                        enabled = parsedKb >= 10L,
                        onClick = { onCompressToTargetKb(parsedKb) },
                        modifier = Modifier.weight(1.4f),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB))
                    ) { Text("Force Compress <= ${parsedKb} KB") }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConvertSubMenuSheet(
    ocrLangCode: String,
    onDismiss: () -> Unit,
    onConvertDoc: (String) -> Unit,
    onExportJpg: () -> Unit,
    onExportPng: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OverlayBarBg) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column {
                Text("Convert PDF", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(
                    "Offline conversion (Auto-OCR '$ocrLangCode' for scanned pages) -> Downloads/AuraPDF_Convert",
                    color = Color(0xFF93C5FD),
                    fontSize = 11.sp
                )
            }

            Text("Document Formats", color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            listOf(
                Triple("DOCX", "To Word (.docx)", "Editable Microsoft Word / Google Docs document with page breaks"),
                Triple("CSV", "To Excel / CSV (.csv)", "UTF-8 spreadsheet rows & columns (Hindi + English ready)"),
                Triple("TXT", "To Plain Text (.txt)", "Clean page-by-page plain text file"),
                Triple("MD", "To Markdown (.md)", "Structured Markdown document with page headings"),
                Triple("HTML", "To Web Page (.html)", "Clean printable HTML document")
            ).forEach { (fmt, title, desc) ->
                Surface(
                    onClick = { onConvertDoc(fmt) },
                    color = Color(0xFF1E293B),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(desc, color = Color(0xFF94A3B8), fontSize = 11.sp)
                    }
                }
            }

            Text("Image Formats", color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onExportJpg,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB))
                ) { Text("To JPG Images") }
                OutlinedButton(
                    onClick = onExportPng,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                ) { Text("To PNG Images", color = Color(0xFF93C5FD)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OcrAndTextSubMenuSheet(
    currentPage: Int,
    totalPages: Int,
    ocrLangCode: String,
    extractedPagesText: List<String>,
    extractedTextOutput: String,
    onDismiss: () -> Unit,
    onSelectLang: (String) -> Unit,
    onRunOcr: (langCode: String, currentPageOnly: Boolean) -> Unit,
    onExportTxtPicker: () -> Unit,
    onSaveFormat: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val safeCur = currentPage.coerceIn(0, (totalPages - 1).coerceAtLeast(0))
    var currentOnly by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OverlayBarBg) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("OCR & Extract Text", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("Unified Tesseract Engine (EN + HI)", color = Color(0xFF93C5FD), fontSize = 11.sp)
                }
                OverlayMiniPill("Copy All", false) {
                    val all = extractedTextOutput.ifBlank {
                        extractedPagesText.mapIndexed { idx, t -> "--- Page ${idx + 1} ---\n$t" }.joinToString("\n\n")
                    }
                    if (all.isNotBlank()) {
                        clipboard.setText(AnnotatedString(all))
                        Toast.makeText(context, "All text copied", Toast.LENGTH_SHORT).show()
                    }
                }
            }

            // Scope + Language
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OverlayMiniPill("All Pages", !currentOnly) { currentOnly = false }
                OverlayMiniPill("Page #${safeCur + 1} Only", currentOnly) { currentOnly = true }
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("eng" to "English OCR", "hin" to "Hindi OCR", "eng+hin" to "EN + HI OCR").forEach { (code, lbl) ->
                    OverlayMiniPill(lbl, ocrLangCode == code) {
                        onSelectLang(code)
                        onRunOcr(code, currentOnly)
                    }
                }
            }

            // Per-Page Cards with independent Copy Page button
            if (extractedPagesText.isNotEmpty()) {
                val pagesToShow = if (currentOnly && safeCur in extractedPagesText.indices) {
                    listOf(safeCur to extractedPagesText[safeCur])
                } else {
                    extractedPagesText.mapIndexed { idx, t -> idx to t }
                }
                pagesToShow.forEach { (pageIdx, pageTxt) ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF1A1C22),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Page ${pageIdx + 1}",
                                    color = Color(0xFF93C5FD),
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp
                                )
                                OverlayMiniPill("Copy Page ${pageIdx + 1}", false) {
                                    clipboard.setText(AnnotatedString(pageTxt))
                                    Toast.makeText(context, "Page ${pageIdx + 1} copied", Toast.LENGTH_SHORT).show()
                                }
                            }
                            Text(
                                text = pageTxt.ifBlank { "(No text on this page — tap an OCR language above)" },
                                color = Color.White,
                                fontSize = 12.sp,
                                maxLines = 8
                            )
                        }
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF1A1C22),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = extractedTextOutput.ifBlank { "Tap an OCR language above to extract text." },
                        color = Color.White,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Export formats inside OCR & Text
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OverlayMiniPill("Save .TXT", false) { onSaveFormat("TXT") }
                OverlayMiniPill("Save .MD", false) { onSaveFormat("MD") }
                OverlayMiniPill("Save .DOCX", false) { onSaveFormat("DOCX") }
                OverlayMiniPill("Export .TXT...", false) { onExportTxtPicker() }
            }
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InsertLinkSubMenuSheet(
    totalPages: Int,
    currentPage: Int,
    onDismiss: () -> Unit,
    onInsert: (url: String, targetPageIndex: Int, displayText: String, linkStyle: Int) -> Unit
) {
    val safeTotal = totalPages.coerceAtLeast(1)
    var linkType by remember { mutableStateOf(0) } // 0 = Web URL, 1 = Jump to Page
    var url by remember { mutableStateOf("https://") }
    var targetPageOneBased by remember { mutableStateOf((currentPage + 2).coerceIn(1, safeTotal)) }
    var displayText by remember { mutableStateOf("") }
    var linkStyle by remember { mutableStateOf(0) } // 0 = Blue Underline, 1 = Blue Box, 2 = Invisible Hotspot

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OverlayBarBg) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column {
                Text("Insert Hyperlink", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("Creates a real clickable PDF link (URL or Page Jump)", color = Color(0xFF93C5FD), fontSize = 12.sp)
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OverlayMiniPill("Web URL / Email", linkType == 0) { linkType = 0 }
                OverlayMiniPill("Jump to Page #", linkType == 1) { linkType = 1 }
            }

            if (linkType == 0) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("https://", "mailto:", "tel:").forEach { prefix ->
                        OverlayMiniPill(prefix, url.startsWith(prefix)) {
                            if (!url.startsWith(prefix)) url = prefix
                        }
                    }
                }
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Destination URL (e.g. https://example.com)") },
                    singleLine = true,
                    colors = protectDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Target Page (1..$safeTotal)", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OverlayMiniPill("−", false) { targetPageOneBased = (targetPageOneBased - 1).coerceAtLeast(1) }
                        Text("Page $targetPageOneBased", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        OverlayMiniPill("+", false) { targetPageOneBased = (targetPageOneBased + 1).coerceAtMost(safeTotal) }
                    }
                }
            }

            OutlinedTextField(
                value = displayText,
                onValueChange = { displayText = it },
                label = { Text("Visible Link Text (optional)") },
                singleLine = true,
                colors = protectDarkFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            Text("Link Appearance", color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OverlayMiniPill("Blue Underline", linkStyle == 0) { linkStyle = 0 }
                OverlayMiniPill("Blue Box", linkStyle == 1) { linkStyle = 1 }
                OverlayMiniPill("Invisible Hotspot", linkStyle == 2) { linkStyle = 2 }
            }

            val canInsert = if (linkType == 0) url.trim().length > 4 else true
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                ) { Text("Cancel", color = Color(0xFFCBD5E1)) }
                Button(
                    enabled = canInsert,
                    onClick = {
                        onInsert(
                            if (linkType == 0) url else "",
                            if (linkType == 1) (targetPageOneBased - 1) else -1,
                            displayText,
                            linkStyle
                        )
                    },
                    modifier = Modifier.weight(1.4f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB))
                ) { Text("Insert Link") }
            }
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LinkRemoverSubMenuSheet(
    currentPageOneBased: Int,
    totalPages: Int,
    onDismiss: () -> Unit,
    onApply: (externalOnly: Boolean, keywordFilter: String, currentPageOnly: Boolean) -> Unit
) {
    var externalOnly by remember { mutableStateOf(false) }
    var currentPageOnly by remember { mutableStateOf(false) }
    var keyword by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = OverlaySheetBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Link Remover", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text(
                "Strip clickable links from this PDF offline. Undo is supported anytime.",
                color = Color(0xFF94A3B8),
                fontSize = 12.sp
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OverlayMiniPill("All Pages ($totalPages)", !currentPageOnly) { currentPageOnly = false }
                OverlayMiniPill("Current Page (#$currentPageOneBased)", currentPageOnly) { currentPageOnly = true }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OverlayMiniPill("All Links", !externalOnly) { externalOnly = false }
                OverlayMiniPill("External URLs Only", externalOnly) { externalOnly = true }
            }

            OutlinedTextField(
                value = keyword,
                onValueChange = { keyword = it },
                singleLine = true,
                label = { Text("Optional domain/keyword filter (e.g. t.me, youtube)") },
                placeholder = { Text("Leave blank to remove all matching links") },
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text("Cancel", color = Color.White)
                }
                Button(
                    onClick = { onApply(externalOnly, keyword, currentPageOnly) },
                    modifier = Modifier.weight(1.4f),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text("Remove Links", fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WatermarkRemoverSubMenuSheet(
    currentPageOneBased: Int,
    totalPages: Int,
    onDismiss: () -> Unit,
    onApply: (watermarkText: String, removeAutoDetected: Boolean, currentPageOnly: Boolean) -> Unit
) {
    var removeAutoDetected by remember { mutableStateOf(true) }
    var currentPageOnly by remember { mutableStateOf(false) }
    var watermarkText by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = OverlaySheetBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Watermark Remover", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text(
                "Removes PDF watermark layers, watermark stamps, and optionally any embedded watermark text without black boxes.",
                color = Color(0xFF94A3B8),
                fontSize = 12.sp
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OverlayMiniPill("All Pages ($totalPages)", !currentPageOnly) { currentPageOnly = false }
                OverlayMiniPill("Current Page (#$currentPageOneBased)", currentPageOnly) { currentPageOnly = true }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text("Auto-detect Watermark Layers & Stamps", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("Strips Adobe, Word, Canva & app watermark annotations", color = Color(0xFF94A3B8), fontSize = 11.sp)
                }
                Switch(checked = removeAutoDetected, onCheckedChange = { removeAutoDetected = it })
            }

            OutlinedTextField(
                value = watermarkText,
                onValueChange = { watermarkText = it },
                singleLine = true,
                label = { Text("Optional embedded watermark text to remove") },
                placeholder = { Text("e.g. CONFIDENTIAL, DRAFT, CamScanner, t.me/...") },
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text("Cancel", color = Color.White)
                }
                Button(
                    onClick = { onApply(watermarkText, removeAutoDetected, currentPageOnly) },
                    enabled = removeAutoDetected || watermarkText.isNotBlank(),
                    modifier = Modifier.weight(1.4f),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text("Remove Watermark", fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}
