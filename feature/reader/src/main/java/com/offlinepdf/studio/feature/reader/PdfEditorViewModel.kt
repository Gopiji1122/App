package com.offlinepdf.studio.feature.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.offlinepdf.studio.core.common.IoDispatcher
import com.offlinepdf.studio.core.pdf.MuPdfAnnotationEngine
import com.offlinepdf.studio.core.pdf.BlankPageStyle
import com.offlinepdf.studio.core.pdf.MuPdfToolsEngine
import com.offlinepdf.studio.core.pdf.OrganizerPageSpec
import com.offlinepdf.studio.core.pdf.PdfCompressPreset
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import com.offlinepdf.studio.core.pdf.PdfAnnotationCoordinateMath
import com.offlinepdf.studio.core.pdf.PdfAnnotationTool
import com.offlinepdf.studio.core.pdf.PdfDocumentHandle
import com.offlinepdf.studio.core.pdf.PdfEditAnnotation
import com.offlinepdf.studio.core.pdf.PdfEditorMode
import com.offlinepdf.studio.core.pdf.PdfEngine
import com.offlinepdf.studio.core.pdf.PdfMarkupKind
import com.offlinepdf.studio.core.pdf.PdfNormPoint
import com.offlinepdf.studio.core.pdf.PdfOpenResult
import com.offlinepdf.studio.core.pdf.PdfShapeKind
import com.offlinepdf.studio.core.storage.SafDocumentRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import javax.inject.Inject

enum class EditorCategory(val label: String) {
    SELECT("Select"),
    TEXT("Text"),
    IMAGE("Image"),
    ANNOTATE("Annotate"),
    DRAW("Draw"),
    SIGNATURE("Signature"),
    FORMS("Forms"),
    PAGES("Pages")
}

data class EditorPageThumb(
    val id: String = UUID.randomUUID().toString(),
    val sourcePageIndex: Int,
    val extraRotationDeg: Int = 0,
    val bitmap: Bitmap
)

data class PdfEditorUiState(
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val documentTitle: String = "Document",
    val pageCount: Int = 0,
    val currentPage: Int = 0,
    val currentPageBitmap: Bitmap? = null,
    val currentPageAspectRatio: Float = 0.707f,
    val editorMode: PdfEditorMode = PdfEditorMode.COMMENT,
    val activeTool: PdfAnnotationTool = PdfAnnotationTool.HIGHLIGHT,
    val activeColorArgb: Int = Color.parseColor("#FFEB3B"),
    val strokeWidthPt: Float = 2.6f,
    val fontSizePt: Float = 14f,
    val annotations: List<PdfEditAnnotation> = emptyList(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val hasUnsavedChanges: Boolean = false,
    val hasSavedSignature: Boolean = false,
    val showSignaturePad: Boolean = false,
    val showCommentsSheet: Boolean = false,
    val showDiscardDialog: Boolean = false,
    val pendingTextTap: PdfNormPoint? = null,
    val pendingNoteTap: PdfNormPoint? = null,
    val activeStickyNote: PdfEditAnnotation.StickyNote? = null,
    val activeCategory: EditorCategory = EditorCategory.SELECT,
    val isBusyTool: Boolean = false,
    val busyMessage: String = "",
    val hasDraftEdits: Boolean = false,
    val showPagesOrganizerSheet: Boolean = false,
    val organizerThumbs: List<EditorPageThumb> = emptyList(),
    val showWatermarkDialog: Boolean = false,
    val showPageNumbersDialog: Boolean = false,
    val showCompressDialog: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
) {
    val currentPageAnnotations: List<PdfEditAnnotation>
        get() = annotations.filter { it.pageIndex == currentPage }
}

@HiltViewModel
class PdfEditorViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val pdfEngine: PdfEngine,
    private val annotationEngine: MuPdfAnnotationEngine,
    private val toolsEngine: MuPdfToolsEngine,
    private val storageRepository: SafDocumentRepository,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : ViewModel() {

    private val _uiState = MutableStateFlow(PdfEditorUiState())
    val uiState: StateFlow<PdfEditorUiState> = _uiState.asStateFlow()

    private var activeHandle: PdfDocumentHandle? = null
    private var sourceLocalPath: String? = null
    private var workingDraftFile: File? = null
    private var loadedUri: String? = null

    private val undoStack = mutableListOf<List<PdfEditAnnotation>>()
    private val redoStack = mutableListOf<List<PdfEditAnnotation>>()

    private var savedSignatureStrokes: List<List<PdfNormPoint>> = emptyList()
    private val signatureFile: File by lazy {
        File(context.filesDir, "signatures/default_signature.txt").apply { parentFile?.mkdirs() }
    }

    init {
        loadSavedSignature()
    }

    private fun loadSavedSignature() {
        viewModelScope.launch(ioDispatcher) {
            val loaded = runCatching {
                if (!signatureFile.exists()) return@runCatching emptyList()
                signatureFile.readLines().mapNotNull { line ->
                    val pts = line.split(";").mapNotNull { token ->
                        val parts = token.split(",")
                        if (parts.size == 2) {
                            val x = parts[0].toFloatOrNull()
                            val y = parts[1].toFloatOrNull()
                            if (x != null && y != null) PdfNormPoint(x, y) else null
                        } else null
                    }
                    if (pts.size >= 2) pts else null
                }
            }.getOrDefault(emptyList())
            savedSignatureStrokes = loaded
            _uiState.update { it.copy(hasSavedSignature = loaded.isNotEmpty()) }
        }
    }

    fun saveReusableSignature(strokes: List<List<PdfNormPoint>>) {
        val valid = strokes.filter { it.size >= 2 }
        if (valid.isEmpty()) return
        savedSignatureStrokes = valid
        viewModelScope.launch(ioDispatcher) {
            runCatching {
                val serialized = valid.joinToString("\n") { s ->
                    s.joinToString(";") { "${it.x},${it.y}" }
                }
                signatureFile.writeText(serialized)
            }
        }
        _uiState.update {
            it.copy(
                hasSavedSignature = true,
                showSignaturePad = false,
                activeTool = PdfAnnotationTool.SIGNATURE,
                statusMessage = "Signature saved — tap anywhere on the PDF to place it"
            )
        }
    }

    fun openSignaturePad(show: Boolean) {
        _uiState.update { it.copy(showSignaturePad = show) }
    }

    fun openDocument(uriString: String) {
        if (loadedUri == uriString && activeHandle != null) return
        loadedUri = uriString
        closeHandle()
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val uri = Uri.parse(uriString)
                val entity = storageRepository.importPickedDocument(uri)
                val localCopy = storageRepository.materializeReadOnlyCopy(uri)
                val draftsDir = File(context.filesDir, "active_drafts").apply { mkdirs() }
                val draftFile = if (localCopy.parentFile?.name == "active_drafts") {
                    localCopy
                } else {
                    val safeBase = entity.displayName.removeSuffix(".pdf").replace(Regex("[^A-Za-z0-9._-]"), "_").take(32).ifBlank { "Draft" }
                    File(draftsDir, "${safeBase}_draft_${Math.abs(uriString.hashCode()) % 10000}.pdf").also { dst ->
                        withContext(ioDispatcher) { localCopy.copyTo(dst, overwrite = true) }
                    }
                }
                workingDraftFile = draftFile
                sourceLocalPath = draftFile.absolutePath

                when (val res = pdfEngine.openDocument(draftFile.absolutePath)) {
                    is PdfOpenResult.Opened -> {
                        activeHandle = res.handle
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                documentTitle = entity.displayName,
                                pageCount = res.metadata.pageCount,
                                currentPage = 0
                            )
                        }
                        renderPage(0)
                    }
                    is PdfOpenResult.PasswordRequired -> {
                        res.handle.close()
                        _uiState.update {
                            it.copy(isLoading = false, errorMessage = "Password-protected PDF editing is not unlocked yet.")
                        }
                    }
                    is PdfOpenResult.Error -> {
                        _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
                    }
                }
            } catch (t: Throwable) {
                _uiState.update { it.copy(isLoading = false, errorMessage = t.localizedMessage ?: "Failed to open PDF") }
            }
        }
    }

    private fun renderPage(pageIndex: Int) {
        val handle = activeHandle ?: return
        if (pageIndex !in 0 until handle.pageCount) return
        viewModelScope.launch {
            val (ratio, bmp) = withContext(ioDispatcher) {
                val sz = handle.getPageSize(pageIndex)
                val r = (sz.widthPt / sz.heightPt.coerceAtLeast(1f)).coerceIn(0.45f, 2.2f)
                val b = handle.renderPage(pageIndex, targetWidthPx = 1440, rotationDegrees = 0, invertColors = false)
                r to b
            }
            _uiState.update {
                it.copy(
                    currentPage = pageIndex,
                    currentPageAspectRatio = ratio,
                    currentPageBitmap = bmp
                )
            }
        }
    }

    fun goToPage(index: Int) {
        val maxIdx = (_uiState.value.pageCount - 1).coerceAtLeast(0)
        val clamped = index.coerceIn(0, maxIdx)
        if (clamped == _uiState.value.currentPage && _uiState.value.currentPageBitmap != null) return
        renderPage(clamped)
    }

    fun previousPage() = goToPage(_uiState.value.currentPage - 1)
    fun nextPage() = goToPage(_uiState.value.currentPage + 1)

    // ---- Mode & Tool Controls ----
    fun selectEditorMode(mode: PdfEditorMode) {
        val defaultTool = when (mode) {
            PdfEditorMode.COMMENT -> PdfAnnotationTool.HIGHLIGHT
            PdfEditorMode.FILL_AND_SIGN -> PdfAnnotationTool.FILL_TEXT
        }
        val defaultColor = when (mode) {
            PdfEditorMode.COMMENT -> Color.parseColor("#FFEB3B")
            PdfEditorMode.FILL_AND_SIGN -> Color.parseColor("#111827")
        }
        _uiState.update {
            it.copy(
                editorMode = mode,
                activeTool = defaultTool,
                activeColorArgb = defaultColor
            )
        }
    }

    fun selectTool(tool: PdfAnnotationTool) {
        if (tool == PdfAnnotationTool.SIGNATURE && !_uiState.value.hasSavedSignature) {
            _uiState.update { it.copy(activeTool = tool, showSignaturePad = true) }
            return
        }
        val suggestedColor = when (tool) {
            PdfAnnotationTool.HIGHLIGHT -> Color.parseColor("#FFEB3B")
            PdfAnnotationTool.UNDERLINE -> Color.parseColor("#1E88E5")
            PdfAnnotationTool.STRIKETHROUGH -> Color.parseColor("#E53935")
            PdfAnnotationTool.NOTE -> Color.parseColor("#FFC107")
            PdfAnnotationTool.CHECKMARK -> Color.parseColor("#2E7D32")
            PdfAnnotationTool.CROSS -> Color.parseColor("#D32F2F")
            PdfAnnotationTool.FILL_TEXT, PdfAnnotationTool.SIGNATURE -> Color.parseColor("#111827")
            else -> _uiState.value.activeColorArgb
        }
        _uiState.update { it.copy(activeTool = tool, activeColorArgb = suggestedColor) }
    }

    fun selectColor(argb: Int) {
        _uiState.update { it.copy(activeColorArgb = argb) }
    }

    fun setStrokeWidth(widthPt: Float) {
        _uiState.update { it.copy(strokeWidthPt = widthPt.coerceIn(1f, 12f)) }
    }

    fun setFontSize(sizePt: Float) {
        _uiState.update { it.copy(fontSizePt = sizePt.coerceIn(9f, 28f)) }
    }

    // ---- Annotation Creation ----
    private fun commitAnnotationList(nextList: List<PdfEditAnnotation>) {
        undoStack.add(_uiState.value.annotations)
        redoStack.clear()
        _uiState.update {
            it.copy(
                annotations = nextList,
                canUndo = undoStack.isNotEmpty(),
                canRedo = false,
                hasUnsavedChanges = true
            )
        }
    }

    fun addMarkupDrag(start: PdfNormPoint, end: PdfNormPoint) {
        val s = _uiState.value
        val kind = when (s.activeTool) {
            PdfAnnotationTool.HIGHLIGHT -> PdfMarkupKind.HIGHLIGHT
            PdfAnnotationTool.UNDERLINE -> PdfMarkupKind.UNDERLINE
            PdfAnnotationTool.STRIKETHROUGH -> PdfMarkupKind.STRIKETHROUGH
            else -> return
        }
        val l = kotlin.math.min(start.x, end.x)
        val r = kotlin.math.max(start.x, end.x)
        val t = kotlin.math.min(start.y, end.y)
        val b = kotlin.math.max(start.y, end.y).let { if (it - t < 0.018f) (t + 0.022f).coerceAtMost(1f) else it }
        if (r - l < 0.012f) return
        val item = PdfEditAnnotation.Markup(
            pageIndex = s.currentPage,
            colorArgb = s.activeColorArgb,
            kind = kind,
            leftNorm = l,
            topNorm = t,
            rightNorm = r,
            bottomNorm = b
        )
        commitAnnotationList(s.annotations + item)
    }

    fun addInkStroke(points: List<PdfNormPoint>) {
        if (points.size < 2) return
        val s = _uiState.value
        val item = PdfEditAnnotation.Ink(
            pageIndex = s.currentPage,
            colorArgb = s.activeColorArgb,
            strokeWidthPt = s.strokeWidthPt,
            opacity = 1.0f,
            strokes = listOf(points)
        )
        commitAnnotationList(s.annotations + item)
    }

    fun addShapeDrag(start: PdfNormPoint, end: PdfNormPoint) {
        val s = _uiState.value
        val kind = when (s.activeTool) {
            PdfAnnotationTool.RECTANGLE -> PdfShapeKind.RECTANGLE
            PdfAnnotationTool.CIRCLE -> PdfShapeKind.CIRCLE
            PdfAnnotationTool.LINE -> PdfShapeKind.LINE
            PdfAnnotationTool.ARROW -> PdfShapeKind.ARROW
            else -> return
        }
        if (kotlin.math.hypot((end.x - start.x).toDouble(), (end.y - start.y).toDouble()) < 0.015) return
        val item = PdfEditAnnotation.Shape(
            pageIndex = s.currentPage,
            colorArgb = s.activeColorArgb,
            kind = kind,
            startXNorm = start.x,
            startYNorm = start.y,
            endXNorm = end.x,
            endYNorm = end.y,
            strokeWidthPt = s.strokeWidthPt
        )
        commitAnnotationList(s.annotations + item)
    }

    fun onCanvasTap(point: PdfNormPoint) {
        val s = _uiState.value
        when (s.activeTool) {
            PdfAnnotationTool.ERASER -> {
                val hit = s.currentPageAnnotations.lastOrNull { PdfAnnotationCoordinateMath.hitTest(it, point.x, point.y) }
                if (hit != null) {
                    commitAnnotationList(s.annotations.filterNot { it.id == hit.id })
                }
            }
            PdfAnnotationTool.NOTE -> {
                val existing = s.currentPageAnnotations
                    .filterIsInstance<PdfEditAnnotation.StickyNote>()
                    .lastOrNull { PdfAnnotationCoordinateMath.hitTest(it, point.x, point.y) }
                if (existing != null) {
                    _uiState.update { it.copy(activeStickyNote = existing) }
                } else {
                    _uiState.update { it.copy(pendingNoteTap = point) }
                }
            }
            PdfAnnotationTool.TEXT, PdfAnnotationTool.FILL_TEXT -> {
                _uiState.update { it.copy(pendingTextTap = point) }
            }
            PdfAnnotationTool.CHECKMARK -> {
                val item = PdfEditAnnotation.FreeText(
                    pageIndex = s.currentPage,
                    colorArgb = s.activeColorArgb,
                    xNorm = (point.x - 0.02f).coerceIn(0f, 0.94f),
                    yNorm = (point.y - 0.02f).coerceIn(0f, 0.94f),
                    widthNorm = 0.06f,
                    heightNorm = 0.045f,
                    text = "✓",
                    fontSizePt = 18f
                )
                commitAnnotationList(s.annotations + item)
            }
            PdfAnnotationTool.CROSS -> {
                val item = PdfEditAnnotation.FreeText(
                    pageIndex = s.currentPage,
                    colorArgb = s.activeColorArgb,
                    xNorm = (point.x - 0.02f).coerceIn(0f, 0.94f),
                    yNorm = (point.y - 0.02f).coerceIn(0f, 0.94f),
                    widthNorm = 0.06f,
                    heightNorm = 0.045f,
                    text = "✕",
                    fontSizePt = 18f
                )
                commitAnnotationList(s.annotations + item)
            }
            PdfAnnotationTool.SIGNATURE -> {
                if (savedSignatureStrokes.isEmpty()) {
                    _uiState.update { it.copy(showSignaturePad = true) }
                } else {
                    placeSavedSignatureAt(point)
                }
            }
            else -> {
                // Allow tapping any sticky note in Scroll mode to read it
                val existing = s.currentPageAnnotations
                    .filterIsInstance<PdfEditAnnotation.StickyNote>()
                    .lastOrNull { PdfAnnotationCoordinateMath.hitTest(it, point.x, point.y) }
                if (existing != null) {
                    _uiState.update { it.copy(activeStickyNote = existing) }
                }
            }
        }
    }

    private fun placeSavedSignatureAt(center: PdfNormPoint) {
        val sigW = 0.28f
        val sigH = 0.09f
        val left = (center.x - sigW / 2f).coerceIn(0.02f, 1f - sigW - 0.02f)
        val top = (center.y - sigH / 2f).coerceIn(0.02f, 1f - sigH - 0.02f)
        val mapped = savedSignatureStrokes.map { stroke ->
            stroke.map { pt -> PdfNormPoint(left + pt.x * sigW, top + pt.y * sigH).clamped() }
        }
        val item = PdfEditAnnotation.Ink(
            pageIndex = _uiState.value.currentPage,
            colorArgb = _uiState.value.activeColorArgb,
            strokeWidthPt = 2.2f,
            opacity = 1f,
            strokes = mapped,
            isSignature = true
        )
        commitAnnotationList(_uiState.value.annotations + item)
    }

    fun confirmAddText(text: String) {
        val pt = _uiState.value.pendingTextTap ?: return
        val clean = text.trim()
        _uiState.update { it.copy(pendingTextTap = null) }
        if (clean.isEmpty()) return
        val s = _uiState.value
        val item = PdfEditAnnotation.FreeText(
            pageIndex = s.currentPage,
            colorArgb = s.activeColorArgb,
            xNorm = pt.x.coerceIn(0.02f, 0.72f),
            yNorm = pt.y.coerceIn(0.02f, 0.92f),
            widthNorm = (clean.length * 0.018f).coerceIn(0.18f, 0.65f),
            heightNorm = 0.048f,
            text = clean,
            fontSizePt = s.fontSizePt
        )
        commitAnnotationList(s.annotations + item)
    }

    fun dismissTextDialog() = _uiState.update { it.copy(pendingTextTap = null) }

    fun confirmAddNote(text: String) {
        val pt = _uiState.value.pendingNoteTap ?: return
        val clean = text.trim()
        _uiState.update { it.copy(pendingNoteTap = null) }
        if (clean.isEmpty()) return
        val s = _uiState.value
        val item = PdfEditAnnotation.StickyNote(
            pageIndex = s.currentPage,
            colorArgb = s.activeColorArgb,
            xNorm = pt.x,
            yNorm = pt.y,
            text = clean
        )
        commitAnnotationList(s.annotations + item)
    }

    fun dismissNoteDialog() = _uiState.update { it.copy(pendingNoteTap = null, activeStickyNote = null) }

    fun deleteAnnotationById(id: String) {
        commitAnnotationList(_uiState.value.annotations.filterNot { it.id == id })
        _uiState.update { it.copy(activeStickyNote = null) }
    }

    fun openCommentsSheet(show: Boolean) = _uiState.update { it.copy(showCommentsSheet = show) }

    fun undo() {
        if (undoStack.isEmpty()) return
        redoStack.add(_uiState.value.annotations)
        val prev = undoStack.removeAt(undoStack.lastIndex)
        _uiState.update {
            it.copy(
                annotations = prev,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                hasUnsavedChanges = prev.isNotEmpty()
            )
        }
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        undoStack.add(_uiState.value.annotations)
        val next = redoStack.removeAt(redoStack.lastIndex)
        _uiState.update {
            it.copy(
                annotations = next,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                hasUnsavedChanges = true
            )
        }
    }

    // ---- Save Annotated Copy (Never Overwrites Original!) ----
    fun suggestedSaveFileName(): String {
        val base = _uiState.value.documentTitle.removeSuffix(".pdf").ifBlank { "Document" }
        return "${base}_Annotated.pdf"
    }

    fun selectCategory(cat: EditorCategory) {
        val defaultTool = when (cat) {
            EditorCategory.SELECT -> PdfAnnotationTool.PAN
            EditorCategory.TEXT -> PdfAnnotationTool.TEXT
            EditorCategory.IMAGE -> PdfAnnotationTool.PAN
            EditorCategory.ANNOTATE -> PdfAnnotationTool.HIGHLIGHT
            EditorCategory.DRAW -> PdfAnnotationTool.PEN
            EditorCategory.SIGNATURE -> PdfAnnotationTool.SIGNATURE
            EditorCategory.FORMS -> PdfAnnotationTool.FILL_TEXT
            EditorCategory.PAGES -> PdfAnnotationTool.PAN
        }
        val mode = when (cat) {
            EditorCategory.SIGNATURE, EditorCategory.FORMS -> PdfEditorMode.FILL_AND_SIGN
            else -> PdfEditorMode.COMMENT
        }
        _uiState.update { it.copy(activeCategory = cat, editorMode = mode, activeTool = defaultTool) }
        if (cat == EditorCategory.PAGES) {
            openPagesOrganizer()
        }
    }

    fun insertTodayDateStamp() {
        val dateStr = SimpleDateFormat("dd MMM yyyy", Locale.US).format(Date())
        val annot = PdfEditAnnotation.FreeText(
            pageIndex = _uiState.value.currentPage,
            xNorm = 0.5f,
            yNorm = 0.82f,
            text = dateStr,
            fontSizePt = _uiState.value.fontSizePt,
            colorArgb = Color.parseColor("#111827")
        )
        commitAnnotationList(_uiState.value.annotations + annot)
        _uiState.update { it.copy(statusMessage = "Inserted date ($dateStr)") }
    }

    // ---- Flush live annotations into the working draft before structural PDF edits ----
    private suspend fun flushPendingAnnotationsIntoDraft(): Boolean {
        val draft = workingDraftFile ?: return false
        val annots = _uiState.value.annotations
        if (annots.isEmpty()) return true
        val tmp = File(context.cacheDir, "flush_${System.currentTimeMillis()}.pdf")
        val res = annotationEngine.saveAnnotatedCopy(draft.absolutePath, tmp.absolutePath, annots)
        if (res.isSuccess && tmp.exists()) {
            withContext(ioDispatcher) { tmp.copyTo(draft, overwrite = true); tmp.delete() }
            undoStack.clear()
            redoStack.clear()
            _uiState.update { it.copy(annotations = emptyList(), canUndo = false, canRedo = false, hasDraftEdits = true, hasUnsavedChanges = true) }
            return true
        }
        runCatching { tmp.delete() }
        return false
    }

    private suspend fun reloadWorkingDraftAndSyncRecent(targetPage: Int = _uiState.value.currentPage, toast: String) {
        val draft = workingDraftFile ?: return
        closeHandle()
        when (val res = pdfEngine.openDocument(draft.absolutePath)) {
            is PdfOpenResult.Opened -> {
                activeHandle = res.handle
                val safePage = targetPage.coerceIn(0, (res.metadata.pageCount - 1).coerceAtLeast(0))
                runCatching {
                    storageRepository.importPickedDocument(Uri.fromFile(draft), pageCount = res.metadata.pageCount)
                }
                _uiState.update {
                    it.copy(
                        isBusyTool = false,
                        pageCount = res.metadata.pageCount,
                        currentPage = safePage,
                        hasDraftEdits = true,
                        hasUnsavedChanges = true,
                        statusMessage = toast
                    )
                }
                renderPage(safePage)
            }
            else -> {
                _uiState.update { it.copy(isBusyTool = false, errorMessage = "Could not reload updated draft.") }
            }
        }
    }

    // ---- In-Place Page Organizer (Zero Save Dialogs!) ----
    fun openPagesOrganizer() {
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Loading page thumbnails...") }
            flushPendingAnnotationsIntoDraft()
            clearOrganizerThumbs()
            val thumbs = toolsEngine.renderPageThumbnails(draft.absolutePath, maxWidthPx = 220).getOrNull()
            if (thumbs == null) {
                _uiState.update { it.copy(isBusyTool = false, errorMessage = "Could not load page thumbnails.") }
                return@launch
            }
            val list = thumbs.mapIndexed { idx, bmp -> EditorPageThumb(sourcePageIndex = idx, bitmap = bmp) }
            _uiState.update { it.copy(isBusyTool = false, organizerThumbs = list, showPagesOrganizerSheet = true) }
        }
    }

    fun closePagesOrganizer() {
        clearOrganizerThumbs()
        _uiState.update { it.copy(showPagesOrganizerSheet = false, organizerThumbs = emptyList()) }
    }

    private fun clearOrganizerThumbs() {
        _uiState.value.organizerThumbs.forEach { runCatching { if (!it.bitmap.isRecycled) it.bitmap.recycle() } }
    }

    fun moveOrganizerThumb(index: Int, delta: Int) {
        val list = _uiState.value.organizerThumbs.toMutableList()
        val target = index + delta
        if (index !in list.indices || target !in list.indices) return
        val item = list.removeAt(index)
        list.add(target, item)
        _uiState.update { it.copy(organizerThumbs = list) }
    }

    fun rotateOrganizerThumb(id: String) {
        _uiState.update { st ->
            st.copy(organizerThumbs = st.organizerThumbs.map {
                if (it.id == id) it.copy(extraRotationDeg = (it.extraRotationDeg + 90) % 360) else it
            })
        }
    }

    fun duplicateOrganizerThumb(index: Int) {
        val list = _uiState.value.organizerThumbs.toMutableList()
        if (index !in list.indices) return
        val src = list[index]
        list.add(index + 1, src.copy(id = UUID.randomUUID().toString(), bitmap = src.bitmap.copy(Bitmap.Config.ARGB_8888, false)))
        _uiState.update { it.copy(organizerThumbs = list) }
    }

    fun deleteOrganizerThumb(id: String) {
        val list = _uiState.value.organizerThumbs
        if (list.size <= 1) {
            _uiState.update { it.copy(errorMessage = "Keep at least 1 page.") }
            return
        }
        val removed = list.firstOrNull { it.id == id }
        _uiState.update { it.copy(organizerThumbs = list.filterNot { it.id == id }) }
        removed?.let { runCatching { if (!it.bitmap.isRecycled) it.bitmap.recycle() } }
    }

    fun applyPagesOrganizerToDraft() {
        val draft = workingDraftFile ?: return
        val specs = _uiState.value.organizerThumbs.map { OrganizerPageSpec(it.sourcePageIndex, it.extraRotationDeg) }
        if (specs.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Updating draft pages...", showPagesOrganizerSheet = false) }
            clearOrganizerThumbs()
            _uiState.update { it.copy(organizerThumbs = emptyList()) }
            val tmp = File(context.cacheDir, "org_${System.currentTimeMillis()}.pdf")
            val res = toolsEngine.organizePages(draft.absolutePath, specs, tmp.absolutePath)
            if (res.isSuccess && tmp.exists()) {
                withContext(ioDispatcher) { tmp.copyTo(draft, overwrite = true); tmp.delete() }
                reloadWorkingDraftAndSyncRecent(0, "Pages updated (${specs.size} pages)")
            } else {
                runCatching { tmp.delete() }
                _uiState.update { it.copy(isBusyTool = false, errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Organize failed.") }
            }
        }
    }

    fun appendBlankPageToDraft() {
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Adding blank page...", showPagesOrganizerSheet = false) }
            flushPendingAnnotationsIntoDraft()
            val blankTmp = File(context.cacheDir, "blank_add_${System.currentTimeMillis()}.pdf")
            val mergedTmp = File(context.cacheDir, "merged_add_${System.currentTimeMillis()}.pdf")
            try {
                toolsEngine.createBlankPdf(blankTmp.absolutePath, 1, BlankPageStyle.BLANK).getOrThrow()
                val res = toolsEngine.mergePdfs(listOf(draft.absolutePath, blankTmp.absolutePath), mergedTmp.absolutePath)
                if (res.isSuccess && mergedTmp.exists()) {
                    withContext(ioDispatcher) { mergedTmp.copyTo(draft, overwrite = true) }
                    reloadWorkingDraftAndSyncRecent(_uiState.value.pageCount, "Blank page added")
                } else {
                    _uiState.update { it.copy(isBusyTool = false, errorMessage = "Could not add blank page.") }
                }
            } catch (t: Throwable) {
                _uiState.update { it.copy(isBusyTool = false, errorMessage = t.localizedMessage ?: "Failed to add page.") }
            } finally {
                runCatching { blankTmp.delete() }
                runCatching { mergedTmp.delete() }
            }
        }
    }

    // ---- In-Place Merge Another PDF into Current Draft ----
    fun mergeExternalPdfIntoDraft(otherPdfUri: Uri) {
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Merging PDF into workspace...") }
            flushPendingAnnotationsIntoDraft()
            val otherFile = runCatching { storageRepository.materializeReadOnlyCopy(otherPdfUri) }.getOrNull()
            if (otherFile == null) {
                _uiState.update { it.copy(isBusyTool = false, errorMessage = "Could not read selected PDF.") }
                return@launch
            }
            val tmp = File(context.cacheDir, "merge_in_${System.currentTimeMillis()}.pdf")
            val res = toolsEngine.mergePdfs(listOf(draft.absolutePath, otherFile.absolutePath), tmp.absolutePath)
            if (res.isSuccess && tmp.exists()) {
                withContext(ioDispatcher) { tmp.copyTo(draft, overwrite = true); tmp.delete() }
                reloadWorkingDraftAndSyncRecent(_uiState.value.currentPage, "Merged PDF into draft (${res.getOrNull()?.pageCount ?: 0} pages)")
            } else {
                runCatching { tmp.delete() }
                _uiState.update { it.copy(isBusyTool = false, errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Merge failed.") }
            }
        }
    }

    // ---- In-Place Insert Image onto Current Page ----
    fun insertImageOntoCurrentPage(imageUri: Uri) {
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Inserting image onto page...") }
            flushPendingAnnotationsIntoDraft()
            val imgTmp = File(context.cacheDir, "ins_img_${System.currentTimeMillis()}.jpg")
            val pdfTmp = File(context.cacheDir, "ins_pdf_${System.currentTimeMillis()}.pdf")
            try {
                val copied = withContext(ioDispatcher) {
                    context.contentResolver.openInputStream(imageUri)?.use { input ->
                        FileOutputStream(imgTmp).use { out -> input.copyTo(out, 64 * 1024) }
                        true
                    } ?: false
                }
                if (!copied) {
                    _uiState.update { it.copy(isBusyTool = false, errorMessage = "Could not load image.") }
                    return@launch
                }
                val res = toolsEngine.stampImageOnPage(draft.absolutePath, _uiState.value.currentPage, imgTmp.absolutePath, pdfTmp.absolutePath)
                if (res.isSuccess && pdfTmp.exists()) {
                    withContext(ioDispatcher) { pdfTmp.copyTo(draft, overwrite = true) }
                    reloadWorkingDraftAndSyncRecent(_uiState.value.currentPage, "Image inserted on page ${_uiState.value.currentPage + 1}")
                } else {
                    _uiState.update { it.copy(isBusyTool = false, errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Insert image failed.") }
                }
            } finally {
                runCatching { imgTmp.delete() }
                runCatching { pdfTmp.delete() }
            }
        }
    }

    // ---- In-Place Watermark / Page Numbers / Compress Dialogs ----
    fun showWatermarkDialog(show: Boolean) = _uiState.update { it.copy(showWatermarkDialog = show) }
    fun showPageNumbersDialog(show: Boolean) = _uiState.update { it.copy(showPageNumbersDialog = show) }
    fun showCompressDialog(show: Boolean) = _uiState.update { it.copy(showCompressDialog = show) }

    fun applyWatermarkInPlace(text: String, colorArgb: Int, alphaPct: Int) {
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Applying watermark to draft...", showWatermarkDialog = false) }
            flushPendingAnnotationsIntoDraft()
            val tmp = File(context.cacheDir, "wm_${System.currentTimeMillis()}.pdf")
            val res = toolsEngine.addTextWatermark(draft.absolutePath, text, colorArgb, alphaPct, tmp.absolutePath)
            if (res.isSuccess && tmp.exists()) {
                withContext(ioDispatcher) { tmp.copyTo(draft, overwrite = true); tmp.delete() }
                reloadWorkingDraftAndSyncRecent(_uiState.value.currentPage, "Watermark applied to draft")
            } else {
                runCatching { tmp.delete() }
                _uiState.update { it.copy(isBusyTool = false, errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Watermark failed.") }
            }
        }
    }

    fun applyPageNumbersInPlace(includeNumbers: Boolean, header: String, footer: String) {
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Stamping page numbers...", showPageNumbersDialog = false) }
            flushPendingAnnotationsIntoDraft()
            val tmp = File(context.cacheDir, "pn_${System.currentTimeMillis()}.pdf")
            val res = toolsEngine.addPageNumbersAndHeaderFooter(draft.absolutePath, tmp.absolutePath, includeNumbers, header, footer)
            if (res.isSuccess && tmp.exists()) {
                withContext(ioDispatcher) { tmp.copyTo(draft, overwrite = true); tmp.delete() }
                reloadWorkingDraftAndSyncRecent(_uiState.value.currentPage, "Page numbers / header applied")
            } else {
                runCatching { tmp.delete() }
                _uiState.update { it.copy(isBusyTool = false, errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Failed.") }
            }
        }
    }

    fun applyCompressInPlace(preset: PdfCompressPreset) {
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Optimizing draft (${preset.label})...", showCompressDialog = false) }
            flushPendingAnnotationsIntoDraft()
            val tmp = File(context.cacheDir, "cmp_${System.currentTimeMillis()}.pdf")
            val res = toolsEngine.optimizePdf(draft.absolutePath, preset, tmp.absolutePath)
            val summary = res.getOrNull()
            if (summary != null && tmp.exists()) {
                withContext(ioDispatcher) { tmp.copyTo(draft, overwrite = true); tmp.delete() }
                val kb = (summary.outputSizeBytes / 1024L).coerceAtLeast(1L)
                reloadWorkingDraftAndSyncRecent(_uiState.value.currentPage, "Draft optimized ($kb KB)")
            } else {
                runCatching { tmp.delete() }
                _uiState.update { it.copy(isBusyTool = false, errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Compression failed.") }
            }
        }
    }

    // ---- Manual Save to Storage (Only when User Explicitly Taps Save!) ----
    fun saveAnnotatedCopyToUri(destinationUri: Uri) {
        val draft = workingDraftFile ?: return
        val annots = _uiState.value.annotations
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            try {
                val sourceToExport = if (annots.isNotEmpty()) {
                    val tempOut = File(context.cacheDir, "export_${System.currentTimeMillis()}.pdf")
                    val res = annotationEngine.saveAnnotatedCopy(draft.absolutePath, tempOut.absolutePath, annots)
                    if (res.isFailure || !tempOut.exists()) {
                        _uiState.update { it.copy(errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Failed to save.") }
                        return@launch
                    }
                    tempOut
                } else {
                    draft
                }

                val copied = withContext(ioDispatcher) {
                    context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                        FileInputStream(sourceToExport).use { input -> input.copyTo(out) }
                        out.flush()
                        true
                    } ?: false
                }
                if (sourceToExport != draft) runCatching { sourceToExport.delete() }

                if (copied) {
                    runCatching {
                        storageRepository.registerScannedPdf(
                            uri = destinationUri,
                            fallbackName = suggestedSaveFileName(),
                            pageCount = _uiState.value.pageCount
                        )
                    }
                    _uiState.update {
                        it.copy(
                            hasUnsavedChanges = false,
                            hasDraftEdits = false,
                            statusMessage = "Saved PDF copy to storage"
                        )
                    }
                } else {
                    _uiState.update { it.copy(errorMessage = "Could not write PDF to selected location.") }
                }
            } catch (t: Throwable) {
                _uiState.update { it.copy(errorMessage = t.localizedMessage ?: "Save failed.") }
            } finally {
                _uiState.update { it.copy(isSaving = false) }
            }
        }
    }

    /**
     * Flushes any live annotations into the local draft and registers it in Recent PDFs
     * so exiting keeps the user's exact work waiting in Recent PDFs!
     */
    fun keepDraftInRecentAndExit(onExit: () -> Unit) {
        val draft = workingDraftFile
        if (draft == null) {
            onExit()
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(showDiscardDialog = false, isBusyTool = true, busyMessage = "Keeping draft in Recent PDFs...") }
            flushPendingAnnotationsIntoDraft()
            runCatching {
                storageRepository.importPickedDocument(Uri.fromFile(draft), pageCount = _uiState.value.pageCount)
            }
            _uiState.update { it.copy(isBusyTool = false, hasUnsavedChanges = false) }
            onExit()
        }
    }

    fun requestExit(onBack: () -> Unit) {
        val st = _uiState.value
        if (st.hasUnsavedChanges || st.hasDraftEdits || st.annotations.isNotEmpty()) {
            _uiState.update { it.copy(showDiscardDialog = true) }
        } else {
            onBack()
        }
    }

    fun dismissDiscardDialog() = _uiState.update { it.copy(showDiscardDialog = false) }
    fun clearMessages() = _uiState.update { it.copy(statusMessage = null, errorMessage = null) }

    private fun closeHandle() {
        runCatching { activeHandle?.close() }
        activeHandle = null
    }

    override fun onCleared() {
        clearOrganizerThumbs()
        closeHandle()
        super.onCleared()
    }
}
