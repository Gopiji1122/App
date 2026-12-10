package com.offlinepdf.studio.feature.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix as AndroidMatrix
import android.graphics.Typeface
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.offlinepdf.studio.core.common.GoogleFontsPackManager
import com.offlinepdf.studio.core.common.IoDispatcher
import com.offlinepdf.studio.core.pdf.ExistingPdfImageBlock
import com.offlinepdf.studio.core.pdf.ExistingPdfTextBlock
import com.offlinepdf.studio.core.pdf.MuPdfAnnotationEngine
import com.offlinepdf.studio.core.pdf.MuPdfExistingTextEngine
import com.offlinepdf.studio.core.pdf.BlankPageStyle
import com.offlinepdf.studio.core.pdf.BlankPageSize
import com.offlinepdf.studio.core.pdf.MuPdfToolsEngine
import android.content.ContentValues
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.offlinepdf.studio.core.pdf.OrganizerPageSpec
import com.offlinepdf.studio.core.pdf.PageNumbersConfig
import com.offlinepdf.studio.core.pdf.PdfPageRangeParser
import com.offlinepdf.studio.core.pdf.PdfCompressPreset
import com.offlinepdf.studio.core.ocr.OcrRunResult
import com.offlinepdf.studio.core.ocr.OcrResultCache
import com.offlinepdf.studio.core.ocr.OcrWordBox
import com.offlinepdf.studio.core.ocr.ScannedEditableTextBlock
import com.offlinepdf.studio.core.ocr.PdfGraphicObjectDetector
import com.offlinepdf.studio.core.ocr.ScannedTextStyleAnalyzer
import com.offlinepdf.studio.core.ocr.TesseractOcrEngine
import com.offlinepdf.studio.core.pdf.PdfMetadataInfo
import com.offlinepdf.studio.core.pdf.PdfSignatureInspectionItem
import com.offlinepdf.studio.core.pdf.PdfSignatureVerificationReport
import kotlinx.coroutines.Job
import com.offlinepdf.studio.core.pdf.SignatureTrustStatus
import com.offlinepdf.studio.core.pdf.PdfOutlineEntry
import com.offlinepdf.studio.core.pdf.DetectedSignatureWidget
import com.offlinepdf.studio.core.pdf.VerifiedSignatureWidgetPlacement
import com.offlinepdf.studio.core.pdf.PdfSignatureVerifier
import com.offlinepdf.studio.core.ocr.OcrLanguageStatus
import com.offlinepdf.studio.core.pdf.AcroFormFieldItem
import com.offlinepdf.studio.core.pdf.EditSessionCheckpointStore
import com.offlinepdf.studio.core.pdf.MuPdfAcroFormAndRedactionEngine
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import com.offlinepdf.studio.core.pdf.PdfAnnotationCoordinateMath
import com.offlinepdf.studio.core.pdf.PdfAnnotationTool
import com.offlinepdf.studio.core.pdf.PdfDocumentHandle
import com.offlinepdf.studio.core.pdf.PdfMetadata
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

enum class EditorPenType(val label: String, val widthMultiplier: Float, val opacity: Float) {
    PENCIL("Pencil", 0.8f, 0.90f),
    PEN("Pen", 1.0f, 1.0f),
    MARKER("Marker", 2.4f, 0.42f),
    BRUSH("Brush", 1.85f, 0.85f)
}

enum class EditorCategory(val label: String) {
    EDIT("Edit"),
    INSERT("Insert"),
    PAGES("Pages"),
    PROTECT("Protect"),
    TOOLS("Tools")
}

data class MergeQueueItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val filePath: String,
    val pageCount: Int,
    val thumbnail: Bitmap? = null,
    val isOriginalDraft: Boolean = false
)

data class EditorPageThumb(
    val id: String = UUID.randomUUID().toString(),
    val sourcePageIndex: Int,
    val extraRotationDeg: Int = 0,
    val bitmap: Bitmap,
    val isBlankInsert: Boolean = false,
    val replacementPdfPath: String? = null,
    val replacementPageIndex: Int = 0
)

enum class ImageCropTarget {
    INSERT_NEW,
    REPLACE_SELECTED,
    CROP_EXISTING_LAYER
}

data class PendingImageCrop(
    val sourceFilePath: String,
    val previewBitmap: Bitmap,
    val target: ImageCropTarget,
    val targetAnnotationId: String? = null
)

data class PdfEditorUiState(
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val documentTitle: String = "Document",
    val pageCount: Int = 0,
    val currentPage: Int = 0,
    val editorMode: PdfEditorMode = PdfEditorMode.COMMENT,
    val activeTool: PdfAnnotationTool = PdfAnnotationTool.PAN,
    val activeColorArgb: Int = Color.parseColor("#FFEB3B"),
    val strokeWidthPt: Float = 2.6f,
    val activePenType: EditorPenType = EditorPenType.PEN,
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
    val activeCategory: EditorCategory? = null,
    val isBusyTool: Boolean = false,
    val busyMessage: String = "",
    val hasDraftEdits: Boolean = false,
    val showPagesOrganizerSheet: Boolean = false,
    val showAddPageSheet: Boolean = false,
    val mergeQueue: List<MergeQueueItem> = emptyList(),
    val showMergeTray: Boolean = false,
    val organizerThumbs: List<EditorPageThumb> = emptyList(),
    val showWatermarkDialog: Boolean = false,
    val showLinkRemoverDialog: Boolean = false,
    val showWatermarkRemoverDialog: Boolean = false,
    val showPageNumbersDialog: Boolean = false,
    val showCompressDialog: Boolean = false,
    val showSplitDialog: Boolean = false,
    val showMetadataDialog: Boolean = false,
    val metadataInfo: PdfMetadataInfo = PdfMetadataInfo(),
    val showProtectDialog: Boolean = false,
    val showUnlockDialog: Boolean = false,
    val showSanitizeDialog: Boolean = false,
    val showSignatureVerifySheet: Boolean = false,
    val signatureReport: PdfSignatureVerificationReport? = null,
    val verifiedSignatureWidgets: List<VerifiedSignatureWidgetPlacement> = emptyList(),
    val importedCaNames: List<String> = emptyList(),
    val showTextOcrSheet: Boolean = false,
    val showConvertSheet: Boolean = false,
    val showInsertLinkSheet: Boolean = false,
    val extractedPagesText: List<String> = emptyList(),
    val currentDraftSizeBytes: Long = 0L,
    val extractedTextOutput: String = "",
    val ocrLangCode: String = "eng",
    val recoveredAnnotations: List<PdfEditAnnotation> = emptyList(),
    val showRecoveryDialog: Boolean = false,
    val showAcroFormSheet: Boolean = false,
    val acroFormFields: List<AcroFormFieldItem> = emptyList(),
    val showPermanentRedactDialog: Boolean = false,
    val pendingRedactBox: List<Float>? = null,
    val pendingPrintFilePath: String? = null,
    val showOpenPasswordDialog: Boolean = false,
    val openPasswordError: String? = null,
    val pageTextBlocks: List<ExistingPdfTextBlock> = emptyList(),
    val editingExistingBlock: ExistingPdfTextBlock? = null,
    val isReadMode: Boolean = false,
    val showBookmarksSheet: Boolean = false,
    val outlineEntries: List<PdfOutlineEntry> = emptyList(),
    val showInfoDialog: Boolean = false,
    val fileSizeBytes: Long = 0L,
    val detectedSignatureWidgets: List<DetectedSignatureWidget> = emptyList(),
    val activeValidateWidget: DetectedSignatureWidget? = null,
    val draftRevision: Int = 0,
    val workingDraftPath: String? = null,
    val inlineEditingTextId: String? = null,
    val isEditExistingTextMode: Boolean = false,
    val pageTextBlocksByPage: Map<Int, List<ExistingPdfTextBlock>> = emptyMap(),
    val pageImageBlocksByPage: Map<Int, List<ExistingPdfImageBlock>> = emptyMap(),
    val scannedTextBlocksByPage: Map<Int, List<ScannedEditableTextBlock>> = emptyMap(),
    val hasActiveWatermark: Boolean = false,
    val watermarkImagePath: String? = null,
    val pendingShareFilePath: String? = null,
    val ocrLangStatus: OcrLanguageStatus = OcrLanguageStatus(engAvailable = false, hinAvailable = false),
    val pendingImageCrop: PendingImageCrop? = null,
    val selectedAnnotationId: String? = null,
    val editingTextId: String? = null,
    val editingInitialText: String = "",
    val imageBitmaps: Map<String, Bitmap> = emptyMap(),
    val statusMessage: String? = null,
    val errorMessage: String? = null
) {
    val selectedAnnotation: PdfEditAnnotation?
        get() = annotations.firstOrNull { it.id == selectedAnnotationId && it.pageIndex == currentPage }

    val currentPageAnnotations: List<PdfEditAnnotation>
        get() = annotations.filter { it.pageIndex == currentPage }
}

@HiltViewModel
class PdfEditorViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val pdfEngine: PdfEngine,
    private val annotationEngine: MuPdfAnnotationEngine,
    private val toolsEngine: MuPdfToolsEngine,
    private val signatureVerifier: PdfSignatureVerifier,
    private val ocrEngine: TesseractOcrEngine,
    private val ocrResultCache: OcrResultCache,
    private val scannedTextStyleAnalyzer: ScannedTextStyleAnalyzer,
    private val graphicObjectDetector: PdfGraphicObjectDetector,
    private val fontPackManager: GoogleFontsPackManager,
    private val acroFormEngine: MuPdfAcroFormAndRedactionEngine,
    private val existingTextEngine: MuPdfExistingTextEngine,
    private val checkpointStore: EditSessionCheckpointStore,
    private val storageRepository: SafDocumentRepository,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : ViewModel() {

    private val _uiState = MutableStateFlow(PdfEditorUiState())
    val uiState: StateFlow<PdfEditorUiState> = _uiState.asStateFlow()

    private var activeHandle: PdfDocumentHandle? = null
    private var sourceLocalPath: String? = null
    private var workingDraftFile: File? = null
    private var originalPristineFile: File? = null
    private var preWatermarkBackupFile: File? = null
    private var watermarkDraftRevision: Int = -1
    private var activePassword: String? = null
    private var loadedUri: String? = null
    private var pageSyncJob: Job? = null

    private data class EditorUndoSnapshot(
        val annotations: List<PdfEditAnnotation>,
        val draftBackupPath: String? = null
    )

    private val undoStack = mutableListOf<EditorUndoSnapshot>()
    private val redoStack = mutableListOf<EditorUndoSnapshot>()

    private fun snapshotDraftForUndo(): String? {
        val draft = workingDraftFile ?: return null
        if (!draft.exists()) return null
        return runCatching {
            val dir = File(context.cacheDir, "undo_drafts").apply { mkdirs() }
            val snap = File(dir, "snap_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.pdf")
            draft.copyTo(snap, overwrite = true)
            snap.absolutePath
        }.getOrNull()
    }

    private var savedSignatureStrokes: List<List<PdfNormPoint>> = emptyList()
    private val signatureFile: File by lazy {
        File(context.filesDir, "signatures/default_signature.txt").apply { parentFile?.mkdirs() }
    }

    init {
        loadSavedSignature()
        viewModelScope.launch(ioDispatcher) {
            if (!fontPackManager.isPackReady()) {
                runCatching { fontPackManager.ensureFontPackDownloaded() }
            }
        }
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

    fun openDocument(uriString: String, initialPassword: String? = null) {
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
                val safeBase = entity.displayName.removeSuffix(".pdf").replace(Regex("[^A-Za-z0-9._-]"), "_").take(32).ifBlank { "Draft" }
                val draftFile = if (localCopy.parentFile?.name == "active_drafts") {
                    localCopy
                } else {
                    File(draftsDir, "${safeBase}_draft_${uriString.hashCode().toUInt().toString(16)}.pdf").also { dst ->
                        withContext(ioDispatcher) { localCopy.copyTo(dst, overwrite = true) }
                    }
                }
                val pristineFile = File(draftsDir, "${safeBase}_pristine_${uriString.hashCode().toUInt().toString(16)}.pdf")
                withContext(ioDispatcher) {
                    localCopy.copyTo(pristineFile, overwrite = true)
                }
                originalPristineFile = pristineFile
                workingDraftFile = draftFile
                sourceLocalPath = pristineFile.absolutePath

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
                        val recovered = checkpointStore.loadCheckpoint(uriString)
                        if (recovered.isNotEmpty()) {
                            _uiState.update { it.copy(recoveredAnnotations = recovered, showRecoveryDialog = true) }
                        }
                    }
                    is PdfOpenResult.PasswordRequired -> {
                        activeHandle = res.handle
                        val autoAuthed = !initialPassword.isNullOrEmpty() &&
                            withContext(ioDispatcher) { res.handle.authenticate(initialPassword) }
                        if (autoAuthed) {
                            activePassword = initialPassword
                            val meta = withContext(ioDispatcher) { res.handle.getMetadata() }
                            _uiState.update {
                                it.copy(
                                    isLoading = false,
                                    documentTitle = entity.displayName,
                                    pageCount = meta.pageCount,
                                    currentPage = 0,
                                    showOpenPasswordDialog = false,
                                    openPasswordError = null
                                )
                            }
                            renderPage(0)
                            val recovered = checkpointStore.loadCheckpoint(uriString)
                            if (recovered.isNotEmpty()) {
                                _uiState.update { it.copy(recoveredAnnotations = recovered, showRecoveryDialog = true) }
                            }
                        } else {
                            _uiState.update {
                                it.copy(
                                    isLoading = false,
                                    documentTitle = entity.displayName,
                                    showOpenPasswordDialog = true,
                                    openPasswordError = null
                                )
                            }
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

    fun submitOpenPassword(password: String) {
        val handle = activeHandle ?: return
        viewModelScope.launch {
            val ok = withContext(ioDispatcher) { runCatching { handle.authenticate(password) }.getOrDefault(false) }
            if (ok) {
                activePassword = password
                _uiState.update {
                    it.copy(
                        showOpenPasswordDialog = false,
                        openPasswordError = null,
                        pageCount = handle.pageCount,
                        currentPage = 0,
                        statusMessage = "PDF unlocked"
                    )
                }
                renderPage(0)
            } else {
                _uiState.update { it.copy(openPasswordError = "Incorrect password. Try again (e.g. DDMMYYYY for e-PAN).") }
            }
        }
    }

    fun dismissOpenPasswordDialog() {
        _uiState.update { it.copy(showOpenPasswordDialog = false) }
    }

    private fun renderPage(pageIndex: Int) {
        val handle = activeHandle ?: return
        if (pageIndex !in 0 until handle.pageCount) return
        pageSyncJob?.cancel()
        _uiState.update { it.copy(currentPage = pageIndex, activeValidateWidget = null) }
        val draftPath = workingDraftFile?.absolutePath ?: return
        if (_uiState.value.detectedSignatureWidgets.isEmpty()) {
            pageSyncJob = viewModelScope.launch {
                val sigs = signatureVerifier.findAllSignatureWidgets(draftPath, activePassword)
                if (sigs.isNotEmpty()) {
                    _uiState.update { it.copy(detectedSignatureWidgets = sigs) }
                }
            }
        }
    }

    fun goToPage(pageIndex: Int) {
        val maxPage = (_uiState.value.pageCount - 1).coerceAtLeast(0)
        renderPage(pageIndex.coerceIn(0, maxPage))
    }

    fun previousPage() = goToPage(_uiState.value.currentPage - 1)

    fun nextPage() = goToPage(_uiState.value.currentPage + 1)

    // ---- Mode & Tool Controls ----
fun selectTool(tool: PdfAnnotationTool) {
        finishInlineTextEdit()
        // Tapping an already-active tool deselects it and returns to Select/Auto-Edit mode
        if (tool != PdfAnnotationTool.PAN && _uiState.value.activeTool == tool) {
            _uiState.update {
                it.copy(
                    activeTool = PdfAnnotationTool.PAN,
                    isEditExistingTextMode = it.activeCategory == EditorCategory.EDIT
                )
            }
            return
        }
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
        _uiState.update { it.copy(activeTool = tool, activeColorArgb = suggestedColor, isEditExistingTextMode = false, inlineEditingTextId = null) }
    }

    fun selectColor(argb: Int) {
        val sel = _uiState.value.selectedAnnotation
        if (sel is PdfEditAnnotation.FreeText) {
            updateSelectedAnnotation { if (it is PdfEditAnnotation.FreeText) it.copy(colorArgb = argb) else it }
        }
        _uiState.update { it.copy(activeColorArgb = argb) }
    }

    fun setStrokeWidth(widthPt: Float) {
        _uiState.update { it.copy(strokeWidthPt = widthPt.coerceIn(1f, 12f)) }
    }

    fun setFontSize(sizePt: Float) {
        val clamped = sizePt.coerceIn(8f, 56f)
        val sel = _uiState.value.selectedAnnotation
        if (sel is PdfEditAnnotation.FreeText) {
            updateSelectedAnnotation {
                if (it is PdfEditAnnotation.FreeText) {
                    val estH = (clamped / 842f * 2.2f).coerceIn(0.04f, 0.35f)
                    it.copy(fontSizePt = clamped, heightNorm = kotlin.math.max(it.heightNorm, estH))
                } else it
            }
        }
        _uiState.update { it.copy(fontSizePt = clamped) }
    }

    private fun clearRedoStackAndDeleteBackups() {
        redoStack.forEach { snap -> snap.draftBackupPath?.let { runCatching { File(it).delete() } } }
        redoStack.clear()
    }

    private fun pushUndoSnapshot(snapshot: EditorUndoSnapshot) {
        undoStack.add(snapshot)
        clearRedoStackAndDeleteBackups()
        while (undoStack.size > 25) {
            val evicted = undoStack.removeAt(0)
            evicted.draftBackupPath?.let { runCatching { File(it).delete() } }
        }
    }

    // ---- Annotation Creation ----
    private fun commitAnnotationList(nextList: List<PdfEditAnnotation>, draftBackupPath: String? = null) {
        pushUndoSnapshot(EditorUndoSnapshot(_uiState.value.annotations, draftBackupPath))
        _uiState.update {
            it.copy(
                annotations = nextList,
                canUndo = undoStack.isNotEmpty(),
                canRedo = false,
                hasUnsavedChanges = true
            )
        }
        val key = loadedUri
        if (key != null) {
            viewModelScope.launch { checkpointStore.saveCheckpoint(key, nextList) }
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
            strokeWidthPt = (s.strokeWidthPt * s.activePenType.widthMultiplier).coerceIn(1f, 24f),
            opacity = s.activePenType.opacity,
            strokes = listOf(points)
        )
        commitAnnotationList(s.annotations + item)
    }

    fun addShapeDrag(start: PdfNormPoint, end: PdfNormPoint) {
        val s = _uiState.value
        if (s.activeTool == PdfAnnotationTool.REDACT) {
            if (kotlin.math.hypot((end.x - start.x).toDouble(), (end.y - start.y).toDouble()) < 0.015) return
            val l = kotlin.math.min(start.x, end.x).coerceIn(0f, 0.98f)
            val t = kotlin.math.min(start.y, end.y).coerceIn(0f, 0.98f)
            val r = kotlin.math.max(start.x, end.x).coerceIn(l + 0.02f, 1f)
            val b = kotlin.math.max(start.y, end.y).coerceIn(t + 0.02f, 1f)
            _uiState.update { it.copy(pendingRedactBox = listOf(l, t, r, b)) }
            return
        }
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
        // Foxit-style tap on auto-detected dotted signature widget -> show floating "Validate Signature" pill
        val hitSig = s.detectedSignatureWidgets.firstOrNull { w ->
            w.pageIndex == s.currentPage &&
                point.x in w.leftNorm..w.rightNorm &&
                point.y in w.topNorm..w.bottomNorm
        }
        if (hitSig != null) {
            _uiState.update { it.copy(activeValidateWidget = hitSig) }
            return
        } else if (s.activeValidateWidget != null) {
            _uiState.update { it.copy(activeValidateWidget = null) }
        }
        if (s.isReadMode) {
            /* clean tap */
            return
        }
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
                val hitObj = s.currentPageAnnotations
                    .filter { it is PdfEditAnnotation.FreeText || it is PdfEditAnnotation.ImageStamp }
                    .lastOrNull { PdfAnnotationCoordinateMath.hitTest(it, point.x, point.y, tolerance = 0.035f) }
                if (hitObj != null) {
                    _uiState.update { it.copy(selectedAnnotationId = hitObj.id) }
                } else {
                    val hitExisting = if (s.activeTool == PdfAnnotationTool.TEXT) {
                        s.pageTextBlocks.lastOrNull { blk ->
                            point.x in (blk.leftNorm - 0.015f)..(blk.rightNorm + 0.015f) &&
                                point.y in (blk.topNorm - 0.015f)..(blk.bottomNorm + 0.015f)
                        }
                    } else null
                    if (hitExisting != null) {
                        _uiState.update { it.copy(editingExistingBlock = hitExisting, selectedAnnotationId = null) }
                    } else {
                        _uiState.update {
                            it.copy(
                                selectedAnnotationId = null,
                                editingTextId = null,
                                editingInitialText = "",
                                pendingTextTap = point
                            )
                        }
                    }
                }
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
                val hitObj = s.currentPageAnnotations
                    .filter { it is PdfEditAnnotation.FreeText || it is PdfEditAnnotation.ImageStamp }
                    .lastOrNull { PdfAnnotationCoordinateMath.hitTest(it, point.x, point.y, tolerance = 0.035f) }
                if (hitObj != null) {
                    _uiState.update { it.copy(selectedAnnotationId = hitObj.id) }
                } else {
                    val existing = s.currentPageAnnotations
                        .filterIsInstance<PdfEditAnnotation.StickyNote>()
                        .lastOrNull { PdfAnnotationCoordinateMath.hitTest(it, point.x, point.y) }
                    if (existing != null) {
                        _uiState.update { it.copy(activeStickyNote = existing, selectedAnnotationId = null) }
                    } else {
                        _uiState.update { if (it.selectedAnnotationId != null) it.copy(selectedAnnotationId = null) else it }
                    }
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
        val s = _uiState.value
        val editId = s.editingTextId
        val pt = s.pendingTextTap
        val clean = text.trim()
        _uiState.update { it.copy(pendingTextTap = null, editingTextId = null, editingInitialText = "") }
        if (clean.isEmpty()) return

        if (editId != null) {
            val updated = s.annotations.map { annot ->
                if (annot.id == editId && annot is PdfEditAnnotation.FreeText) {
                    val estW = (clean.length * (annot.fontSizePt / 14f) * 0.016f).coerceIn(0.14f, 0.88f)
                    annot.copy(text = clean, widthNorm = kotlin.math.max(annot.widthNorm, estW))
                } else annot
            }
            commitAnnotationList(updated)
            _uiState.update { it.copy(selectedAnnotationId = editId, statusMessage = "Text updated") }
            return
        }

        val tap = pt ?: return
        val estW = (clean.length * (s.fontSizePt / 14f) * 0.016f).coerceIn(0.18f, 0.84f)
        val estH = (s.fontSizePt / 842f * 2.2f).coerceIn(0.048f, 0.25f)
        val item = PdfEditAnnotation.FreeText(
            pageIndex = s.currentPage,
            colorArgb = s.activeColorArgb,
            xNorm = tap.x.coerceIn(0.02f, (1f - estW).coerceAtLeast(0.05f)),
            yNorm = tap.y.coerceIn(0.02f, (1f - estH).coerceAtLeast(0.05f)),
            widthNorm = estW,
            heightNorm = estH,
            text = clean,
            fontSizePt = s.fontSizePt
        )
        commitAnnotationList(s.annotations + item)
        _uiState.update {
            it.copy(
                selectedAnnotationId = item.id,
                statusMessage = "Drag to move • Drag corner handle to resize"
            )
        }
    }

    fun dismissTextDialog() = _uiState.update { it.copy(pendingTextTap = null, editingTextId = null, editingInitialText = "") }

    private fun updateSelectedAnnotation(transform: (PdfEditAnnotation) -> PdfEditAnnotation) {
        val id = _uiState.value.selectedAnnotationId ?: return
        val next = _uiState.value.annotations.map { if (it.id == id) transform(it) else it }
        commitAnnotationList(next)
    }

    fun selectObjectById(id: String?) {
        _uiState.update { it.copy(selectedAnnotationId = id) }
    }

    fun beginObjectDragUndoSnapshot() {
        if (_uiState.value.isBusyTool) return
        pushUndoSnapshot(EditorUndoSnapshot(_uiState.value.annotations))
        _uiState.update { it.copy(canUndo = undoStack.isNotEmpty(), canRedo = false, hasUnsavedChanges = true) }
    }

    fun moveSelectedObjectLive(dxNorm: Float, dyNorm: Float) {
        if (_uiState.value.isBusyTool) return
        val id = _uiState.value.selectedAnnotationId ?: return
        _uiState.update { st ->
            st.copy(
                annotations = st.annotations.map { annot ->
                    if (annot.id != id) annot
                    else when (annot) {
                        is PdfEditAnnotation.FreeText -> annot.copy(
                            xNorm = (annot.xNorm + dxNorm).coerceIn(0.01f, (1f - annot.widthNorm).coerceAtLeast(0.02f)),
                            yNorm = (annot.yNorm + dyNorm).coerceIn(0.01f, (1f - annot.heightNorm).coerceAtLeast(0.02f))
                        )
                        is PdfEditAnnotation.Hyperlink -> {
                            val w = annot.rightNorm - annot.leftNorm
                            val h = annot.bottomNorm - annot.topNorm
                            val nl = (annot.leftNorm + dxNorm).coerceIn(0.02f, 0.98f - w)
                            val nt = (annot.topNorm + dyNorm).coerceIn(0.02f, 0.98f - h)
                            annot.copy(leftNorm = nl, topNorm = nt, rightNorm = nl + w, bottomNorm = nt + h)
                        }
                        is PdfEditAnnotation.ImageStamp -> {
                            val w = annot.rightNorm - annot.leftNorm
                            val h = annot.bottomNorm - annot.topNorm
                            val nl = (annot.leftNorm + dxNorm).coerceIn(0.01f, (1f - w).coerceAtLeast(0.02f))
                            val nt = (annot.topNorm + dyNorm).coerceIn(0.01f, (1f - h).coerceAtLeast(0.02f))
                            annot.copy(leftNorm = nl, topNorm = nt, rightNorm = nl + w, bottomNorm = nt + h)
                        }
                        else -> annot
                    }
                }
            )
        }
    }

    fun resizeSelectedObjectLive(dxNorm: Float, dyNorm: Float) {
        if (_uiState.value.isBusyTool) return
        val id = _uiState.value.selectedAnnotationId ?: return
        _uiState.update { st ->
            st.copy(
                annotations = st.annotations.map { annot ->
                    if (annot.id != id) annot
                    else when (annot) {
                        is PdfEditAnnotation.FreeText -> {
                            val newW = (annot.widthNorm + dxNorm).coerceIn(0.10f, (1f - annot.xNorm).coerceAtLeast(0.12f))
                            val newH = (annot.heightNorm + dyNorm).coerceIn(0.035f, (1f - annot.yNorm).coerceAtLeast(0.05f))
                            val deltaPt = (dxNorm * 44f + dyNorm * 65f)
                            val newFont = (annot.fontSizePt + deltaPt).coerceIn(8f, 56f)
                            annot.copy(widthNorm = newW, heightNorm = newH, fontSizePt = newFont)
                        }
                        is PdfEditAnnotation.ImageStamp -> {
                            val newR = (annot.rightNorm + dxNorm).coerceIn(annot.leftNorm + 0.08f, 0.99f)
                            val newB = (annot.bottomNorm + dyNorm).coerceIn(annot.topNorm + 0.06f, 0.99f)
                            annot.copy(rightNorm = newR, bottomNorm = newB)
                        }
                        else -> annot
                    }
                }
            )
        }
    }

    fun startEditingSelectedText() {
        val sel = _uiState.value.selectedAnnotation as? PdfEditAnnotation.FreeText ?: return
        _uiState.update {
            it.copy(
                editingTextId = sel.id,
                editingInitialText = sel.text,
                pendingTextTap = PdfNormPoint(sel.xNorm, sel.yNorm)
            )
        }
    }

    fun toggleSelectedTextBold() = updateSelectedAnnotation {
        if (it is PdfEditAnnotation.FreeText) it.copy(isBold = !it.isBold) else it
    }

    fun toggleSelectedTextItalic() = updateSelectedAnnotation {
        if (it is PdfEditAnnotation.FreeText) it.copy(isItalic = !it.isItalic) else it
    }

    fun cycleSelectedTextBg() {
        val presets = listOf(0, Color.parseColor("#FFFFFF"), Color.parseColor("#FFF59D"), Color.parseColor("#1F2937"))
        updateSelectedAnnotation {
            if (it is PdfEditAnnotation.FreeText) {
                val idx = presets.indexOf(it.bgColorArgb)
                it.copy(bgColorArgb = presets[(idx + 1) % presets.size])
            } else it
        }
    }

    fun adjustSelectedTextFontSize(deltaPt: Float) = updateSelectedAnnotation {
        if (it is PdfEditAnnotation.FreeText) {
            val nf = (it.fontSizePt + deltaPt).coerceIn(8f, 56f)
            val estH = (nf / 842f * 2.2f).coerceIn(0.045f, 0.35f)
            it.copy(fontSizePt = nf, heightNorm = kotlin.math.max(it.heightNorm, estH))
        } else it
    }

    fun rotateSelectedObject(deltaDeg: Float) = updateSelectedAnnotation {
        when (it) {
            is PdfEditAnnotation.FreeText -> it.copy(rotationDeg = (it.rotationDeg + deltaDeg) % 360f)
            is PdfEditAnnotation.ImageStamp -> it.copy(rotationDeg = (it.rotationDeg + deltaDeg) % 360f)
            else -> it
        }
    }

    fun setSelectedObjectOpacity(alpha: Float) = updateSelectedAnnotation {
        val a = alpha.coerceIn(0.2f, 1.0f)
        when (it) {
            is PdfEditAnnotation.FreeText -> it.copy(opacity = a)
            is PdfEditAnnotation.ImageStamp -> it.copy(opacity = a)
            else -> it
        }
    }

    fun duplicateSelectedObject() {
        val sel = _uiState.value.selectedAnnotation ?: return
        val copyObj = when (sel) {
            is PdfEditAnnotation.FreeText -> sel.copy(
                id = UUID.randomUUID().toString(),
                xNorm = (sel.xNorm + 0.04f).coerceAtMost(0.85f),
                yNorm = (sel.yNorm + 0.04f).coerceAtMost(0.90f)
            )
            is PdfEditAnnotation.Hyperlink -> sel.copy(
                id = UUID.randomUUID().toString(),
                leftNorm = (sel.leftNorm + 0.04f).coerceAtMost(0.88f),
                topNorm = (sel.topNorm + 0.04f).coerceAtMost(0.90f),
                rightNorm = (sel.rightNorm + 0.04f).coerceAtMost(0.96f),
                bottomNorm = (sel.bottomNorm + 0.04f).coerceAtMost(0.96f)
            )
            is PdfEditAnnotation.ImageStamp -> sel.copy(
                id = UUID.randomUUID().toString(),
                leftNorm = (sel.leftNorm + 0.04f).coerceAtMost(0.75f),
                topNorm = (sel.topNorm + 0.04f).coerceAtMost(0.75f),
                rightNorm = (sel.rightNorm + 0.04f).coerceAtMost(0.98f),
                bottomNorm = (sel.bottomNorm + 0.04f).coerceAtMost(0.98f)
            )
            else -> return
        }
        commitAnnotationList(_uiState.value.annotations + copyObj)
        _uiState.update { it.copy(selectedAnnotationId = copyObj.id, statusMessage = "Duplicated") }
    }

    fun deleteSelectedObject() {
        val id = _uiState.value.selectedAnnotationId ?: return
        commitAnnotationList(_uiState.value.annotations.filterNot { it.id == id })
        _uiState.update { it.copy(selectedAnnotationId = null) }
    }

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
        if (undoStack.isEmpty() || _uiState.value.isBusyTool) return
        val prev = undoStack.last()
        val curAnnots = _uiState.value.annotations

        val backupPath = prev.draftBackupPath
        val draft = workingDraftFile
        if (backupPath != null && draft != null) {
            val backupFile = File(backupPath)
            viewModelScope.launch {
                _uiState.update { it.copy(isBusyTool = true, busyMessage = "Undoing change...") }
                val currentBackup = withContext(ioDispatcher) { snapshotDraftForUndo() }
                val restored = withContext(ioDispatcher) {
                    runCatching {
                        if (backupFile.exists()) {
                            backupFile.copyTo(draft, overwrite = true)
                            true
                        } else false
                    }.getOrDefault(false)
                }
                if (!restored) {
                    _uiState.update { it.copy(isBusyTool = false, errorMessage = "Could not restore previous PDF state.") }
                    return@launch
                }
                closeHandle()
                when (val reopened = pdfEngine.openDocument(draft.absolutePath)) {
                    is PdfOpenResult.Opened -> activeHandle = reopened.handle
                    is PdfOpenResult.PasswordRequired -> {
                        val pw = activePassword
                        if (!pw.isNullOrEmpty() && withContext(ioDispatcher) { reopened.handle.authenticate(pw) }) {
                            activeHandle = reopened.handle
                        } else {
                            runCatching { reopened.handle.close() }
                        }
                    }
                    else -> Unit
                }
                undoStack.removeAt(undoStack.lastIndex)
                redoStack.add(EditorUndoSnapshot(curAnnots, currentBackup))
                val pageIdx = _uiState.value.currentPage.coerceIn(0, ((activeHandle?.pageCount ?: _uiState.value.pageCount) - 1).coerceAtLeast(0))
                val updatedTextBlocks = existingTextEngine.extractTextBlocks(draft.absolutePath, pageIdx, activePassword).getOrDefault(emptyList())
                val updatedImgBlocks = extractCombinedImageAndGraphicBlocks(draft.absolutePath, pageIdx, updatedTextBlocks)
                _uiState.update { st ->
                    st.copy(
                        isBusyTool = false,
                        annotations = prev.annotations,
                        selectedAnnotationId = null,
                        inlineEditingTextId = null,
                        canUndo = undoStack.isNotEmpty(),
                        canRedo = redoStack.isNotEmpty(),
                        hasUnsavedChanges = prev.annotations.isNotEmpty() || undoStack.isNotEmpty(),
                        hasDraftEdits = undoStack.isNotEmpty(),
                        pageCount = activeHandle?.pageCount ?: st.pageCount,
                        currentPage = pageIdx,
                        verifiedSignatureWidgets = emptyList(),
                        signatureReport = null,
                        draftRevision = st.draftRevision + 1,
                        workingDraftPath = draft.absolutePath,
                        scannedTextBlocksByPage = emptyMap(),
                        pageTextBlocksByPage = mapOf(pageIdx to updatedTextBlocks),
                        pageImageBlocksByPage = mapOf(pageIdx to updatedImgBlocks)
                    )
                }
            }
        } else {
            undoStack.removeAt(undoStack.lastIndex)
            redoStack.add(EditorUndoSnapshot(curAnnots, null))
            _uiState.update {
                it.copy(
                    annotations = prev.annotations,
                    selectedAnnotationId = null,
                    inlineEditingTextId = null,
                    canUndo = undoStack.isNotEmpty(),
                    canRedo = redoStack.isNotEmpty(),
                    hasUnsavedChanges = prev.annotations.isNotEmpty() || undoStack.isNotEmpty()
                )
            }
        }
    }

    fun redo() {
        if (redoStack.isEmpty() || _uiState.value.isBusyTool) return
        val next = redoStack.last()
        val curAnnots = _uiState.value.annotations

        val backupPath = next.draftBackupPath
        val draft = workingDraftFile
        if (backupPath != null && draft != null) {
            val backupFile = File(backupPath)
            viewModelScope.launch {
                _uiState.update { it.copy(isBusyTool = true, busyMessage = "Redoing change...") }
                val currentBackup = withContext(ioDispatcher) { snapshotDraftForUndo() }
                val restored = withContext(ioDispatcher) {
                    runCatching {
                        if (backupFile.exists()) {
                            backupFile.copyTo(draft, overwrite = true)
                            true
                        } else false
                    }.getOrDefault(false)
                }
                if (!restored) {
                    _uiState.update { it.copy(isBusyTool = false, errorMessage = "Could not restore redo PDF state.") }
                    return@launch
                }
                closeHandle()
                when (val reopened = pdfEngine.openDocument(draft.absolutePath)) {
                    is PdfOpenResult.Opened -> activeHandle = reopened.handle
                    is PdfOpenResult.PasswordRequired -> {
                        val pw = activePassword
                        if (!pw.isNullOrEmpty() && withContext(ioDispatcher) { reopened.handle.authenticate(pw) }) {
                            activeHandle = reopened.handle
                        } else {
                            runCatching { reopened.handle.close() }
                        }
                    }
                    else -> Unit
                }
                redoStack.removeAt(redoStack.lastIndex)
                undoStack.add(EditorUndoSnapshot(curAnnots, currentBackup))
                val pageIdx = _uiState.value.currentPage.coerceIn(0, ((activeHandle?.pageCount ?: _uiState.value.pageCount) - 1).coerceAtLeast(0))
                val updatedTextBlocks = existingTextEngine.extractTextBlocks(draft.absolutePath, pageIdx, activePassword).getOrDefault(emptyList())
                val updatedImgBlocks = extractCombinedImageAndGraphicBlocks(draft.absolutePath, pageIdx, updatedTextBlocks)
                _uiState.update { st ->
                    st.copy(
                        isBusyTool = false,
                        annotations = next.annotations,
                        selectedAnnotationId = null,
                        inlineEditingTextId = null,
                        canUndo = undoStack.isNotEmpty(),
                        canRedo = redoStack.isNotEmpty(),
                        pageCount = activeHandle?.pageCount ?: st.pageCount,
                        currentPage = pageIdx,
                        verifiedSignatureWidgets = emptyList(),
                        signatureReport = null,
                        hasUnsavedChanges = true,
                        draftRevision = st.draftRevision + 1,
                        workingDraftPath = draft.absolutePath,
                        scannedTextBlocksByPage = emptyMap(),
                        pageTextBlocksByPage = mapOf(pageIdx to updatedTextBlocks),
                        pageImageBlocksByPage = mapOf(pageIdx to updatedImgBlocks)
                    )
                }
            }
        } else {
            redoStack.removeAt(redoStack.lastIndex)
            undoStack.add(EditorUndoSnapshot(curAnnots, null))
            _uiState.update {
                it.copy(
                    annotations = next.annotations,
                    selectedAnnotationId = null,
                    inlineEditingTextId = null,
                    canUndo = undoStack.isNotEmpty(),
                    canRedo = redoStack.isNotEmpty(),
                    hasUnsavedChanges = true
                )
            }
        }
    }

    // ---- Save Annotated Copy (Never Overwrites Original!) ----
    fun suggestedSaveFileName(): String {
        val base = _uiState.value.documentTitle.removeSuffix(".pdf").ifBlank { "Document" }
        return "${base}_Annotated.pdf"
    }

    fun resetEditMenuSelection() {
        finishInlineTextEdit()
        _uiState.update {
            it.copy(
                activeCategory = null,
                activeTool = PdfAnnotationTool.PAN,
                selectedAnnotationId = null,
                inlineEditingTextId = null,
                isEditExistingTextMode = false
            )
        }
    }

    fun clearActiveTool() {
        finishInlineTextEdit()
        _uiState.update {
            it.copy(
                activeTool = PdfAnnotationTool.PAN,
                inlineEditingTextId = null
            )
        }
    }

    fun selectCategory(cat: EditorCategory) {
        finishInlineTextEdit()
        val current = _uiState.value.activeCategory
        if (current == cat) {
            // Tapping the active tab closes its submenu and clears any active tool
            resetEditMenuSelection()
            return
        }
        val mode = when (cat) {
            EditorCategory.INSERT, EditorCategory.PROTECT -> PdfEditorMode.FILL_AND_SIGN
            else -> PdfEditorMode.COMMENT
        }
        // Switching to any new main tab ALWAYS deselects the previous tool & active layer
        _uiState.update {
            it.copy(
                activeCategory = cat,
                editorMode = mode,
                activeTool = PdfAnnotationTool.PAN,
                selectedAnnotationId = null,
                inlineEditingTextId = null,
                isEditExistingTextMode = (cat == EditorCategory.EDIT)
            )
        }
    }

    fun showInsertLinkSheet(show: Boolean) = _uiState.update { it.copy(showInsertLinkSheet = show) }

    fun insertHyperlinkToPage(
        url: String,
        targetPageIndex: Int,
        displayText: String,
        linkStyle: Int
    ) {
        val page = _uiState.value.currentPage
        val cleanUrl = url.trim()
        val label = displayText.trim().ifBlank {
            if (targetPageIndex >= 0) "Go to Page ${targetPageIndex + 1}" else cleanUrl
        }
        val item = PdfEditAnnotation.Hyperlink(
            pageIndex = page,
            colorArgb = 0xFF2563EB.toInt(),
            leftNorm = 0.25f,
            topNorm = 0.45f,
            rightNorm = 0.75f,
            bottomNorm = 0.51f,
            url = cleanUrl,
            targetPageIndex = targetPageIndex,
            displayText = label,
            linkStyle = linkStyle
        )
        commitAnnotationList(_uiState.value.annotations + item)
        _uiState.update { st ->
            st.copy(
                selectedAnnotationId = item.id,
                showInsertLinkSheet = false,
                statusMessage = "Link inserted — drag to position"
            )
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
        val res = annotationEngine.saveAnnotatedCopy(draft.absolutePath, tmp.absolutePath, annots, password = activePassword)
        if (res.isSuccess && tmp.exists()) {
            withContext(ioDispatcher) { tmp.copyTo(draft, overwrite = true); tmp.delete() }
            undoStack.clear()
            redoStack.clear()
            _uiState.update {
                it.copy(
                    annotations = emptyList(),
                    selectedAnnotationId = null,
                    inlineEditingTextId = null,
                    canUndo = false,
                    canRedo = false,
                    hasDraftEdits = true,
                    hasUnsavedChanges = true,
                    draftRevision = it.draftRevision + 1,
                    workingDraftPath = draft.absolutePath
                )
            }
            return true
        }
        runCatching { tmp.delete() }
        return false
    }

    private suspend fun reloadWorkingDraftAndSyncRecent(targetPage: Int = _uiState.value.currentPage, toast: String) {
        val draft = workingDraftFile ?: return
        closeHandle()
        val openedPair: Pair<PdfDocumentHandle, PdfMetadata>? = when (val res = pdfEngine.openDocument(draft.absolutePath)) {
            is PdfOpenResult.Opened -> res.handle to res.metadata
            is PdfOpenResult.PasswordRequired -> {
                val pw = activePassword
                val authed = !pw.isNullOrEmpty() && withContext(ioDispatcher) { res.handle.authenticate(pw) }
                if (authed) {
                    val meta = withContext(ioDispatcher) { res.handle.getMetadata() }
                    res.handle to meta
                } else {
                    runCatching { res.handle.close() }
                    null
                }
            }
            else -> null
        }
        if (openedPair != null) {
            val (newHandle, meta) = openedPair
            activeHandle = newHandle
            val safePage = targetPage.coerceIn(0, (meta.pageCount - 1).coerceAtLeast(0))
            runCatching {
                storageRepository.importPickedDocument(Uri.fromFile(draft), pageCount = meta.pageCount)
            }
            _uiState.update {
                it.copy(
                    isBusyTool = false,
                    pageCount = meta.pageCount,
                    currentPage = safePage,
                    hasDraftEdits = true,
                    hasUnsavedChanges = true,
                    verifiedSignatureWidgets = emptyList(),
                    signatureReport = null,
                    pageTextBlocksByPage = emptyMap(),
                    pageImageBlocksByPage = emptyMap(),
                    scannedTextBlocksByPage = emptyMap(),
                    statusMessage = toast, draftRevision = it.draftRevision + 1, workingDraftPath = draft.absolutePath
                )
            }
            renderPage(safePage)
        } else {
            _uiState.update { it.copy(isBusyTool = false, errorMessage = "Could not reload updated draft.") }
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
        _uiState.update { it.copy(showPagesOrganizerSheet = false,
                    mergeQueue = emptyList(),
                    showMergeTray = false, organizerThumbs = emptyList()) }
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

    fun moveOrganizerThumbTo(fromIndex: Int, toIndex: Int) {
        val list = _uiState.value.organizerThumbs.toMutableList()
        if (fromIndex !in list.indices) return
        val safeTo = toIndex.coerceIn(0, list.lastIndex)
        if (fromIndex == safeTo) return
        val item = list.removeAt(fromIndex)
        list.add(safeTo, item)
        _uiState.update { it.copy(organizerThumbs = list, statusMessage = "Moved page ${fromIndex + 1} to position ${safeTo + 1}") }
    }

    fun reverseOrganizerThumbs() {
        val list = _uiState.value.organizerThumbs
        if (list.size <= 1) return
        _uiState.update { it.copy(organizerThumbs = list.reversed(), statusMessage = "Page order reversed") }
    }

    fun rotateOrganizerThumb(id: String, deltaDeg: Int = 90) {
        _uiState.update { st ->
            st.copy(organizerThumbs = st.organizerThumbs.map {
                if (it.id == id) it.copy(extraRotationDeg = ((it.extraRotationDeg + deltaDeg) % 360 + 360) % 360) else it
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

    fun insertBlankPageInOrganizer(afterIndex: Int) {
        val list = _uiState.value.organizerThumbs.toMutableList()
        val insertIdx = (afterIndex + 1).coerceIn(0, list.size)
        val blankBmp = Bitmap.createBitmap(220, 311, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
        }
        list.add(
            insertIdx,
            EditorPageThumb(
                sourcePageIndex = -1,
                bitmap = blankBmp,
                isBlankInsert = true
            )
        )
        _uiState.update { it.copy(organizerThumbs = list, statusMessage = "Inserted blank page at #${insertIdx + 1}") }
    }

    private var pendingReplaceOrganizerId: String? = null

    fun markOrganizerPageForReplace(thumbId: String) {
        pendingReplaceOrganizerId = thumbId
    }

    fun replaceOrganizerThumbWithPdfUri(pdfUri: Uri) {
        val targetId = pendingReplaceOrganizerId ?: return
        pendingReplaceOrganizerId = null
        viewModelScope.launch {
            val res = withContext(ioDispatcher) {
                runCatching {
                    val dir = File(context.cacheDir, "org_replace").apply { mkdirs() }
                    val dest = File(dir, "rep_${System.currentTimeMillis()}.pdf")
                    context.contentResolver.openInputStream(pdfUri)?.use { input ->
                        FileOutputStream(dest).use { out -> input.copyTo(out, 64 * 1024) }
                    } ?: return@runCatching null
                    val thumbs = toolsEngine.renderPageThumbnails(dest.absolutePath, maxWidthPx = 220).getOrNull()
                    val firstBmp = thumbs?.firstOrNull() ?: return@runCatching null
                    thumbs.drop(1).forEach { runCatching { if (!it.isRecycled) it.recycle() } }
                    dest.absolutePath to firstBmp
                }.getOrNull()
            }
            if (res == null) {
                _uiState.update { it.copy(errorMessage = "Could not load replacement PDF page.") }
                return@launch
            }
            val (repPath, repBmp) = res
            _uiState.update { st ->
                st.copy(
                    organizerThumbs = st.organizerThumbs.map {
                        if (it.id == targetId) {
                            runCatching { if (!it.bitmap.isRecycled) it.bitmap.recycle() }
                            it.copy(
                                sourcePageIndex = -1,
                                extraRotationDeg = 0,
                                bitmap = repBmp,
                                isBlankInsert = false,
                                replacementPdfPath = repPath,
                                replacementPageIndex = 0
                            )
                        } else it
                    },
                    statusMessage = "Page replaced"
                )
            }
        }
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
        if (_uiState.value.isBusyTool || _uiState.value.isSaving) return
        val draft = workingDraftFile ?: return
        val specs = _uiState.value.organizerThumbs.map {
            OrganizerPageSpec(
                sourcePageIndex = it.sourcePageIndex,
                extraRotationDeg = it.extraRotationDeg,
                isBlankInsert = it.isBlankInsert,
                replacementPdfPath = it.replacementPdfPath,
                replacementPageIndex = it.replacementPageIndex
            )
        }
        if (specs.isEmpty()) return
        val prevAnnots = _uiState.value.annotations
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Updating draft pages...", showPagesOrganizerSheet = false) }
            clearOrganizerThumbs()
            _uiState.update { it.copy(organizerThumbs = emptyList()) }
            val backupPath = withContext(ioDispatcher) { snapshotDraftForUndo() }
            // Flush live annotations into draft before reordering/rotating/deleting pages so coordinates never desync
            if (prevAnnots.isNotEmpty()) {
                flushPendingAnnotationsIntoDraft()
            }
            val tmp = File(context.cacheDir, "org_${System.currentTimeMillis()}.pdf")
            val res = toolsEngine.organizePages(draft.absolutePath, specs, tmp.absolutePath)
            if (res.isSuccess && tmp.exists()) {
                withContext(ioDispatcher) { tmp.copyTo(draft, overwrite = true); tmp.delete() }
                pushUndoSnapshot(EditorUndoSnapshot(prevAnnots, backupPath))
                clearRedoStackAndDeleteBackups()
                _uiState.update {
                    it.copy(
                        annotations = emptyList(),
                        selectedAnnotationId = null,
                        inlineEditingTextId = null,
                        canUndo = undoStack.isNotEmpty(),
                        canRedo = false
                    )
                }
                reloadWorkingDraftAndSyncRecent(0, "Pages updated (${specs.size} pages)")
            } else {
                runCatching { tmp.delete() }
                _uiState.update { it.copy(isBusyTool = false, errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Organize failed.") }
            }
        }
    }

    private var pendingAddPageInsertIndex: Int = 0

    fun showAddPageSheet(show: Boolean) {
        _uiState.update { it.copy(showAddPageSheet = show) }
    }

    fun prepareAddPageFromSourceAt(insertAtIndex: Int) {
        pendingAddPageInsertIndex = insertAtIndex.coerceIn(0, _uiState.value.pageCount)
    }

    fun insertCustomPagesToDraft(
        style: BlankPageStyle,
        pageSize: BlankPageSize,
        landscape: Boolean,
        count: Int,
        insertAtIndex: Int
    ) {
        if (_uiState.value.isBusyTool || _uiState.value.isSaving) return

        val draft = workingDraftFile ?: return
        val total = _uiState.value.pageCount.coerceAtLeast(1)
        val safePos = insertAtIndex.coerceIn(0, total)
        val safeCount = count.coerceIn(1, 10)
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Adding page(s)...", showAddPageSheet = false) }
            flushPendingAnnotationsIntoDraft()
            val newPagesTmp = File(context.cacheDir, "add_pages_${System.currentTimeMillis()}.pdf")
            val outTmp = File(context.cacheDir, "add_out_${System.currentTimeMillis()}.pdf")
            try {
                toolsEngine.createBlankPdf(
                    outputPath = newPagesTmp.absolutePath,
                    pageCount = safeCount,
                    style = style,
                    pageSize = pageSize,
                    landscape = landscape
                ).getOrThrow()
                val specs = buildInsertSpecs(total, safePos, newPagesTmp.absolutePath, safeCount)
                val res = toolsEngine.organizePages(draft.absolutePath, specs, outTmp.absolutePath, password = activePassword)
                if (res.isSuccess && outTmp.exists()) {
                    withContext(ioDispatcher) { outTmp.copyTo(draft, overwrite = true) }
                    reloadWorkingDraftAndSyncRecent(safePos, "Added $safeCount ${style.label} page(s) at #${safePos + 1}")
                } else {
                    _uiState.update { it.copy(isBusyTool = false, errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Could not add pages.") }
                }
            } catch (t: Throwable) {
                _uiState.update { it.copy(isBusyTool = false, errorMessage = t.localizedMessage ?: "Failed to add pages.") }
            } finally {
                runCatching { newPagesTmp.delete() }
                runCatching { outTmp.delete() }
            }
        }
    }

    fun insertImagePageAtPendingPosition(imageUri: Uri) {
        if (_uiState.value.isBusyTool || _uiState.value.isSaving) return

        val draft = workingDraftFile ?: return
        val total = _uiState.value.pageCount.coerceAtLeast(1)
        val safePos = pendingAddPageInsertIndex.coerceIn(0, total)
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Creating PDF page from image...", showAddPageSheet = false) }
            flushPendingAnnotationsIntoDraft()
            val imgPdfTmp = File(context.cacheDir, "img_page_${System.currentTimeMillis()}.pdf")
            val outTmp = File(context.cacheDir, "img_out_${System.currentTimeMillis()}.pdf")
            try {
                val created = withContext(ioDispatcher) {
                    runCatching {
                        context.contentResolver.openInputStream(imageUri)?.use { input ->
                            val bmp = BitmapFactory.decodeStream(input) ?: return@runCatching false
                            try {
                                val pdfDoc = android.graphics.pdf.PdfDocument()
                                val w = bmp.width.coerceIn(300, 1800)
                                val h = (bmp.height * (w.toFloat() / bmp.width.coerceAtLeast(1))).toInt().coerceIn(300, 2600)
                                val page = pdfDoc.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(w, h, 1).create())
                                page.canvas.drawColor(Color.WHITE)
                                page.canvas.drawBitmap(bmp, null, android.graphics.Rect(0, 0, w, h), null)
                                pdfDoc.finishPage(page)
                                FileOutputStream(imgPdfTmp).use { out -> pdfDoc.writeTo(out) }
                                pdfDoc.close()
                                true
                            } finally {
                                bmp.recycle()
                            }
                        } ?: false
                    }.getOrDefault(false)
                }
                if (!created || !imgPdfTmp.exists()) {
                    _uiState.update { it.copy(isBusyTool = false, errorMessage = "Could not load selected image.") }
                    return@launch
                }
                val specs = buildInsertSpecs(total, safePos, imgPdfTmp.absolutePath, 1)
                val res = toolsEngine.organizePages(draft.absolutePath, specs, outTmp.absolutePath, password = activePassword)
                if (res.isSuccess && outTmp.exists()) {
                    withContext(ioDispatcher) { outTmp.copyTo(draft, overwrite = true) }
                    reloadWorkingDraftAndSyncRecent(safePos, "Image page added at #${safePos + 1}")
                } else {
                    _uiState.update { it.copy(isBusyTool = false, errorMessage = "Could not insert image page.") }
                }
            } catch (t: Throwable) {
                _uiState.update { it.copy(isBusyTool = false, errorMessage = t.localizedMessage ?: "Failed to insert image page.") }
            } finally {
                runCatching { imgPdfTmp.delete() }
                runCatching { outTmp.delete() }
            }
        }
    }

    fun insertPdfPagesAtPendingPosition(pdfUri: Uri) {
        if (_uiState.value.isBusyTool || _uiState.value.isSaving) return

        val draft = workingDraftFile ?: return
        val total = _uiState.value.pageCount.coerceAtLeast(1)
        val safePos = pendingAddPageInsertIndex.coerceIn(0, total)
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Inserting PDF pages...", showAddPageSheet = false) }
            flushPendingAnnotationsIntoDraft()
            val extTmp = File(context.cacheDir, "ext_add_${System.currentTimeMillis()}.pdf")
            val outTmp = File(context.cacheDir, "ext_out_${System.currentTimeMillis()}.pdf")
            try {
                val extPages = withContext(ioDispatcher) {
                    context.contentResolver.openInputStream(pdfUri)?.use { input ->
                        FileOutputStream(extTmp).use { out -> input.copyTo(out, 64 * 1024) }
                    }
                    when (val openRes = pdfEngine.openDocument(extTmp.absolutePath)) {
                        is PdfOpenResult.Opened -> {
                            val cnt = openRes.metadata.pageCount
                            runCatching { openRes.handle.close() }
                            cnt
                        }
                        else -> 0
                    }
                }
                if (extPages <= 0) {
                    _uiState.update { it.copy(isBusyTool = false, errorMessage = "Selected PDF could not be opened.") }
                    return@launch
                }
                val specs = buildInsertSpecs(total, safePos, extTmp.absolutePath, extPages)
                val res = toolsEngine.organizePages(draft.absolutePath, specs, outTmp.absolutePath, password = activePassword)
                if (res.isSuccess && outTmp.exists()) {
                    withContext(ioDispatcher) { outTmp.copyTo(draft, overwrite = true) }
                    reloadWorkingDraftAndSyncRecent(safePos, "Inserted $extPages page(s) at #${safePos + 1}")
                } else {
                    _uiState.update { it.copy(isBusyTool = false, errorMessage = "Could not insert PDF pages.") }
                }
            } catch (t: Throwable) {
                _uiState.update { it.copy(isBusyTool = false, errorMessage = t.localizedMessage ?: "Failed to insert PDF.") }
            } finally {
                runCatching { extTmp.delete() }
                runCatching { outTmp.delete() }
            }
        }
    }

    private fun buildInsertSpecs(
        existingTotal: Int,
        insertAt: Int,
        newPdfPath: String,
        newPageCount: Int
    ): List<OrganizerPageSpec> {
        val specs = mutableListOf<OrganizerPageSpec>()
        for (i in 0 until insertAt) {
            specs.add(OrganizerPageSpec(sourcePageIndex = i))
        }
        for (j in 0 until newPageCount) {
            specs.add(OrganizerPageSpec(sourcePageIndex = -1, replacementPdfPath = newPdfPath, replacementPageIndex = j))
        }
        for (i in insertAt until existingTotal) {
            specs.add(OrganizerPageSpec(sourcePageIndex = i))
        }
        return specs
    }

    // ---- In-Place Merge Another PDF into Current Draft ----
    fun toggleMergeTray() {
        _uiState.update { it.copy(showMergeTray = !it.showMergeTray) }
    }

    fun closeMergeTray() {
        _uiState.update { it.copy(showMergeTray = false) }
    }

    fun mergeExternalPdfIntoDraft(otherPdfUri: Uri) {
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Adding PDF to merge queue...") }
            flushPendingAnnotationsIntoDraft()
            val mergeDir = File(context.cacheDir, "merge_queue").apply { mkdirs() }

            // Seed queue with current draft as item #1 on first merge
            var currentQueue = _uiState.value.mergeQueue
            if (currentQueue.isEmpty()) {
                val baseCopy = File(mergeDir, "base_${System.currentTimeMillis()}.pdf")
                val baseMeta = withContext(ioDispatcher) {
                    draft.copyTo(baseCopy, overwrite = true)
                    val thumbs = toolsEngine.renderPageThumbnails(baseCopy.absolutePath, maxWidthPx = 120).getOrNull()
                    val first = thumbs?.firstOrNull()
                    thumbs?.drop(1)?.forEach { runCatching { if (!it.isRecycled) it.recycle() } }
                    val cnt = thumbs?.size ?: _uiState.value.pageCount
                    cnt to first
                }
                currentQueue = listOf(
                    MergeQueueItem(
                        title = _uiState.value.documentTitle.ifBlank { "Current PDF" },
                        filePath = baseCopy.absolutePath,
                        pageCount = baseMeta.first,
                        thumbnail = baseMeta.second,
                        isOriginalDraft = true
                    )
                )
            }

            // Materialize newly picked PDF and extract thumbnail + title
            val otherItem = withContext(ioDispatcher) {
                runCatching {
                    val srcMeta = runCatching { storageRepository.queryMetadata(otherPdfUri) }.getOrNull()
                    val copied = File(mergeDir, "ext_${System.currentTimeMillis()}.pdf")
                    context.contentResolver.openInputStream(otherPdfUri)?.use { input ->
                        FileOutputStream(copied).use { out -> input.copyTo(out, 64 * 1024) }
                    } ?: return@runCatching null
                    val thumbs = toolsEngine.renderPageThumbnails(copied.absolutePath, maxWidthPx = 120).getOrNull()
                    val first = thumbs?.firstOrNull()
                    thumbs?.drop(1)?.forEach { runCatching { if (!it.isRecycled) it.recycle() } }
                    val cnt = thumbs?.size ?: 0
                    if (cnt <= 0) return@runCatching null
                    MergeQueueItem(
                        title = srcMeta?.displayName?.ifBlank { "PDF ${currentQueue.size + 1}" } ?: "PDF ${currentQueue.size + 1}",
                        filePath = copied.absolutePath,
                        pageCount = cnt,
                        thumbnail = first,
                        isOriginalDraft = false
                    )
                }.getOrNull()
            }

            if (otherItem == null) {
                _uiState.update { it.copy(isBusyTool = false, errorMessage = "Could not read selected PDF.") }
                return@launch
            }

            val updatedQueue = currentQueue + otherItem
            _uiState.update { it.copy(mergeQueue = updatedQueue, showMergeTray = true) }
            applyMergeQueueList(updatedQueue, "Merged ${updatedQueue.size} PDFs")
        }
    }

    fun moveMergeQueueItem(fromIndex: Int, toIndex: Int) {
        val list = _uiState.value.mergeQueue.toMutableList()
        if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) return
        val item = list.removeAt(fromIndex)
        list.add(toIndex, item)
        _uiState.update { it.copy(mergeQueue = list, isBusyTool = true, busyMessage = "Reordering merged PDFs...") }
        viewModelScope.launch {
            applyMergeQueueList(list, "Reordered: ${item.title} moved to #${toIndex + 1}")
        }
    }

    fun removeMergeQueueItem(id: String) {
        val list = _uiState.value.mergeQueue
        if (list.size <= 1) {
            _uiState.update { it.copy(errorMessage = "Keep at least 1 PDF.") }
            return
        }
        val removed = list.firstOrNull { it.id == id }
        val updated = list.filterNot { it.id == id }
        removed?.thumbnail?.let { runCatching { if (!it.isRecycled) it.recycle() } }
        _uiState.update { it.copy(mergeQueue = updated, isBusyTool = true, busyMessage = "Updating merged PDF...") }
        viewModelScope.launch {
            applyMergeQueueList(updated, "Removed ${removed?.title ?: "PDF"}")
        }
    }

    private suspend fun applyMergeQueueList(queue: List<MergeQueueItem>, toast: String) {
        val draft = workingDraftFile ?: return
        val tmp = File(context.cacheDir, "merge_in_${System.currentTimeMillis()}.pdf")
        val res = toolsEngine.mergePdfs(queue.map { it.filePath }, tmp.absolutePath)
        if (res.isSuccess && tmp.exists()) {
            withContext(ioDispatcher) { tmp.copyTo(draft, overwrite = true); tmp.delete() }
            reloadWorkingDraftAndSyncRecent(_uiState.value.currentPage, "$toast (${res.getOrNull()?.pageCount ?: 0} pages)")
        } else {
            runCatching { tmp.delete() }
            _uiState.update { it.copy(isBusyTool = false, errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Merge failed.") }
        }
    }

    // ---- Live Interactive Insert Image (Move, Finger Resize, Rotate, Opacity, Duplicate, Delete!) ----
    fun insertImageOntoCurrentPage(imageUri: Uri) {
        viewModelScope.launch {
            val imgDir = File(context.filesDir, "editor_images").apply { mkdirs() }
            val imgFile = File(imgDir, "img_${System.currentTimeMillis()}.png")
            val previewBmp = withContext(ioDispatcher) {
                runCatching {
                    context.contentResolver.openInputStream(imageUri)?.use { input ->
                        val decoded = BitmapFactory.decodeStream(input) ?: return@runCatching null
                        try {
                            FileOutputStream(imgFile).use { out -> decoded.compress(Bitmap.CompressFormat.PNG, 95, out) }
                        } finally {
                            decoded.recycle()
                        }
                    } ?: return@runCatching null
                    decodeCropPreviewBitmap(imgFile.absolutePath)
                }.getOrNull()
            }
            if (previewBmp == null || !imgFile.exists()) {
                _uiState.update { it.copy(errorMessage = "Could not load selected image.") }
                return@launch
            }
            _uiState.update {
                it.copy(
                    pendingImageCrop = PendingImageCrop(
                        sourceFilePath = imgFile.absolutePath,
                        previewBitmap = previewBmp,
                        target = ImageCropTarget.INSERT_NEW
                    )
                )
            }
        }
    }

    fun openCropForSelectedImage() {
        val sel = _uiState.value.selectedAnnotation as? PdfEditAnnotation.ImageStamp ?: return
        viewModelScope.launch {
            val previewBmp = withContext(ioDispatcher) { decodeCropPreviewBitmap(sel.imagePath) }
            if (previewBmp == null) {
                _uiState.update { it.copy(errorMessage = "Could not open image for cropping.") }
                return@launch
            }
            _uiState.update {
                it.copy(
                    pendingImageCrop = PendingImageCrop(
                        sourceFilePath = sel.imagePath,
                        previewBitmap = previewBmp,
                        target = ImageCropTarget.CROP_EXISTING_LAYER,
                        targetAnnotationId = sel.id
                    )
                )
            }
        }
    }

    fun dismissPendingImageCrop() {
        _uiState.update { it.copy(pendingImageCrop = null) }
    }

    fun applyPendingImageCrop(leftNorm: Float, topNorm: Float, rightNorm: Float, bottomNorm: Float) {
        val pending = _uiState.value.pendingImageCrop ?: return
        val lN = leftNorm.coerceIn(0f, 0.96f)
        val tN = topNorm.coerceIn(0f, 0.96f)
        val rN = rightNorm.coerceIn(lN + 0.03f, 1f)
        val bN = bottomNorm.coerceIn(tN + 0.03f, 1f)
        viewModelScope.launch {
            val resultPair = withContext(ioDispatcher) {
                runCatching {
                    val full = BitmapFactory.decodeFile(pending.sourceFilePath) ?: return@runCatching null
                    val croppedFile: File
                    val displayBmp: Bitmap
                    try {
                        val isFullFrame = lN <= 0.005f && tN <= 0.005f && rN >= 0.995f && bN >= 0.995f
                        val dir = File(context.filesDir, "editor_images").apply { mkdirs() }
                        croppedFile = File(dir, "crop_${System.currentTimeMillis()}.png")
                        if (isFullFrame) {
                            FileOutputStream(croppedFile).use { out -> full.compress(Bitmap.CompressFormat.PNG, 95, out) }
                        } else {
                            val x = (lN * full.width).toInt().coerceIn(0, (full.width - 2).coerceAtLeast(0))
                            val y = (tN * full.height).toInt().coerceIn(0, (full.height - 2).coerceAtLeast(0))
                            val cw = ((rN - lN) * full.width).toInt().coerceIn(2, (full.width - x).coerceAtLeast(1))
                            val ch = ((bN - tN) * full.height).toInt().coerceIn(2, (full.height - y).coerceAtLeast(1))
                            val cropped = Bitmap.createBitmap(full, x, y, cw, ch)
                            try {
                                FileOutputStream(croppedFile).use { out -> cropped.compress(Bitmap.CompressFormat.PNG, 95, out) }
                            } finally {
                                if (cropped !== full) cropped.recycle()
                            }
                        }
                    } finally {
                        full.recycle()
                    }
                    displayBmp = BitmapFactory.decodeFile(croppedFile.absolutePath) ?: return@runCatching null
                    croppedFile.absolutePath to displayBmp
                }.getOrNull()
            }
            if (resultPair == null) {
                _uiState.update { it.copy(pendingImageCrop = null, errorMessage = "Failed to crop image.") }
                return@launch
            }
            val (croppedPath, displayBmp) = resultPair
            _uiState.update {
                it.copy(
                    pendingImageCrop = null,
                    imageBitmaps = it.imageBitmaps + (croppedPath to displayBmp)
                )
            }
            when (pending.target) {
                ImageCropTarget.INSERT_NEW -> {
                    val aspect = displayBmp.width.toFloat() / kotlin.math.max(1, displayBmp.height).toFloat()
                    val wNorm = 0.42f
                    val hNorm = (wNorm / aspect * 0.72f).coerceIn(0.08f, 0.65f)
                    val l = (0.5f - wNorm / 2f).coerceIn(0.05f, 0.95f - wNorm)
                    val t = (0.45f - hNorm / 2f).coerceIn(0.05f, 0.95f - hNorm)
                    val stamp = PdfEditAnnotation.ImageStamp(
                        pageIndex = _uiState.value.currentPage,
                        imagePath = croppedPath,
                        leftNorm = l,
                        topNorm = t,
                        rightNorm = l + wNorm,
                        bottomNorm = t + hNorm
                    )
                    commitAnnotationList(_uiState.value.annotations + stamp)
                    _uiState.update {
                        it.copy(
                            selectedAnnotationId = stamp.id,
                            statusMessage = "Image inserted — drag to move or resize"
                        )
                    }
                }
                ImageCropTarget.REPLACE_SELECTED -> {
                    val targetId = pending.targetAnnotationId ?: _uiState.value.selectedAnnotationId
                    val updated = _uiState.value.annotations.map { annot ->
                        if (annot.id == targetId && annot is PdfEditAnnotation.ImageStamp) {
                            annot.copy(imagePath = croppedPath)
                        } else annot
                    }
                    commitAnnotationList(updated)
                    _uiState.update { it.copy(statusMessage = "Image cropped & replaced") }
                }
                ImageCropTarget.CROP_EXISTING_LAYER -> {
                    val targetId = pending.targetAnnotationId ?: _uiState.value.selectedAnnotationId
                    val updated = _uiState.value.annotations.map { annot ->
                        if (annot.id == targetId && annot is PdfEditAnnotation.ImageStamp) {
                            val oldW = (annot.rightNorm - annot.leftNorm).coerceAtLeast(0.04f)
                            val oldH = (annot.bottomNorm - annot.topNorm).coerceAtLeast(0.04f)
                            val newL = (annot.leftNorm + lN * oldW).coerceIn(0.02f, 0.94f)
                            val newT = (annot.topNorm + tN * oldH).coerceIn(0.02f, 0.94f)
                            val newR = (annot.leftNorm + rN * oldW).coerceIn(newL + 0.04f, 0.98f)
                            val newB = (annot.topNorm + bN * oldH).coerceIn(newT + 0.04f, 0.98f)
                            annot.copy(
                                imagePath = croppedPath,
                                leftNorm = newL,
                                topNorm = newT,
                                rightNorm = newR,
                                bottomNorm = newB
                            )
                        } else annot
                    }
                    commitAnnotationList(updated)
                    _uiState.update { it.copy(statusMessage = "Image cropped") }
                }
            }
        }
    }

    private fun decodeCropPreviewBitmap(path: String): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, boundsOpts)
        val maxDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
        var sample = 1
        while (maxDim / sample > 1440) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(path, opts) ?: BitmapFactory.decodeFile(path)
    }

    // ---- In-Place Watermark / Page Numbers / Compress Dialogs ----
    fun showWatermarkDialog(show: Boolean) = _uiState.update { it.copy(showWatermarkDialog = show) }
    fun showLinkRemoverDialog(show: Boolean) = _uiState.update { it.copy(showLinkRemoverDialog = show) }
    fun showWatermarkRemoverDialog(show: Boolean) = _uiState.update { it.copy(showWatermarkRemoverDialog = show) }

    fun applyRemoveLinksInPlace(externalOnly: Boolean, keywordFilter: String, currentPageOnly: Boolean) {
        if (_uiState.value.isBusyTool || _uiState.value.isSaving) return
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusyTool = true,
                    busyMessage = "Removing links from PDF...",
                    showLinkRemoverDialog = false
                )
            }
            flushPendingAnnotationsIntoDraft()
            val backupFile = File(context.cacheDir, "undo_links_${System.currentTimeMillis()}.pdf")
            withContext(ioDispatcher) { runCatching { draft.copyTo(backupFile, overwrite = true) } }
            val tmp = File(context.cacheDir, "nolinks_${System.currentTimeMillis()}.pdf")
            val pageFilter = if (currentPageOnly) _uiState.value.currentPage else null
            val res = toolsEngine.removeLinksFromPdf(
                sourcePath = draft.absolutePath,
                outputPath = tmp.absolutePath,
                externalOnly = externalOnly,
                keywordFilter = keywordFilter,
                pageIndexFilter = pageFilter,
                password = activePassword
            )
            val removed = res.getOrNull() ?: 0
            if (res.isSuccess && tmp.exists() && removed > 0) {
                pushUndoSnapshot(EditorUndoSnapshot(_uiState.value.annotations, backupFile.absolutePath))
                withContext(ioDispatcher) { tmp.copyTo(draft, overwrite = true); tmp.delete() }
                reloadWorkingDraftAndSyncRecent(
                    _uiState.value.currentPage,
                    "Removed $removed link(s) from PDF"
                )
            } else {
                runCatching { tmp.delete() }
                runCatching { backupFile.delete() }
                _uiState.update {
                    it.copy(
                        isBusyTool = false,
                        statusMessage = if (res.isSuccess) "No matching links found in this PDF." else null,
                        errorMessage = if (res.isFailure) (res.exceptionOrNull()?.localizedMessage ?: "Link removal failed.") else null
                    )
                }
            }
        }
    }

    fun applyRemoveWatermarksInPlace(watermarkText: String, removeAutoDetected: Boolean, currentPageOnly: Boolean) {
        if (_uiState.value.isBusyTool || _uiState.value.isSaving) return
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusyTool = true,
                    busyMessage = "Removing watermarks from PDF...",
                    showWatermarkRemoverDialog = false
                )
            }
            flushPendingAnnotationsIntoDraft()
            val backupFile = File(context.cacheDir, "undo_nowm_${System.currentTimeMillis()}.pdf")
            withContext(ioDispatcher) { runCatching { draft.copyTo(backupFile, overwrite = true) } }
            val tmp = File(context.cacheDir, "nowm_${System.currentTimeMillis()}.pdf")
            val pageFilter = if (currentPageOnly) _uiState.value.currentPage else null
            val res = toolsEngine.removeWatermarksFromPdf(
                sourcePath = draft.absolutePath,
                outputPath = tmp.absolutePath,
                watermarkTextFilter = watermarkText,
                removeAutoDetected = removeAutoDetected,
                pageIndexFilter = pageFilter,
                password = activePassword
            )
            val removed = res.getOrNull() ?: 0
            if (res.isSuccess && tmp.exists() && removed > 0) {
                pushUndoSnapshot(EditorUndoSnapshot(_uiState.value.annotations, backupFile.absolutePath))
                withContext(ioDispatcher) { tmp.copyTo(draft, overwrite = true); tmp.delete() }
                reloadWorkingDraftAndSyncRecent(
                    _uiState.value.currentPage,
                    "Removed $removed watermark item(s)"
                )
            } else {
                runCatching { tmp.delete() }
                runCatching { backupFile.delete() }
                _uiState.update {
                    it.copy(
                        isBusyTool = false,
                        statusMessage = if (res.isSuccess) "No matching watermarks detected. Try entering the watermark text." else null,
                        errorMessage = if (res.isFailure) (res.exceptionOrNull()?.localizedMessage ?: "Watermark removal failed.") else null
                    )
                }
            }
        }
    }
    fun showPageNumbersDialog(show: Boolean) = _uiState.update { it.copy(showPageNumbersDialog = show) }
    fun showCompressDialog(show: Boolean) = _uiState.update {
        it.copy(
            showCompressDialog = show,
            currentDraftSizeBytes = workingDraftFile?.length() ?: 0L
        )
    }
    fun showConvertSheet(show: Boolean) = _uiState.update { it.copy(showConvertSheet = show) }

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

    fun applyPageNumbersInPlace(config: PageNumbersConfig) {
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Stamping page numbers...", showPageNumbersDialog = false) }
            flushPendingAnnotationsIntoDraft()
            val tmp = File(context.cacheDir, "pn_${System.currentTimeMillis()}.pdf")
            val res = toolsEngine.addPageNumbersAndHeaderFooter(draft.absolutePath, tmp.absolutePath, config)
            if (res.isSuccess && tmp.exists()) {
                withContext(ioDispatcher) { tmp.copyTo(draft, overwrite = true); tmp.delete() }
                reloadWorkingDraftAndSyncRecent(_uiState.value.currentPage, "Page numbers & header/footer applied")
            } else {
                runCatching { tmp.delete() }
                _uiState.update { it.copy(isBusyTool = false, errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Failed.") }
            }
        }
    }

    fun applyTargetSizeCompressInPlace(targetKb: Long) {
        if (_uiState.value.isBusyTool || _uiState.value.isSaving) return

        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            val beforeKb = (draft.length() / 1024L).coerceAtLeast(1L)
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Compressing toward ${targetKb} KB...", showCompressDialog = false) }
            flushPendingAnnotationsIntoDraft()
            val tmp = File(context.cacheDir, "cmpt_${System.currentTimeMillis()}.pdf")
            val res = toolsEngine.compressToTargetSize(
                sourcePath = draft.absolutePath,
                targetBytes = targetKb * 1024L,
                outputPath = tmp.absolutePath,
                password = activePassword
            ) { msg ->
                _uiState.update { it.copy(busyMessage = msg) }
            }
            val summary = res.getOrNull()
            if (summary != null && tmp.exists()) {
                withContext(ioDispatcher) { tmp.copyTo(draft, overwrite = true); tmp.delete() }
                val afterKb = (summary.outputSizeBytes / 1024L).coerceAtLeast(1L)
                reloadWorkingDraftAndSyncRecent(
                    _uiState.value.currentPage,
                    "Compressed: ${beforeKb} KB -> ${afterKb} KB"
                )
            } else {
                runCatching { tmp.delete() }
                _uiState.update { it.copy(isBusyTool = false, errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Compression failed.") }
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


    // ---- In-Place Split / Extract Pages (updates live draft!) ----
    fun showSplitDialog(show: Boolean) = _uiState.update { it.copy(showSplitDialog = show) }

    fun applySplitExtract(rangeSpec: String, shareInsteadOfReplace: Boolean = false) {
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Extracting pages...", showSplitDialog = false) }
            flushPendingAnnotationsIntoDraft()
            val safeTitle = _uiState.value.documentTitle.removeSuffix(".pdf")
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .ifBlank { "Document" }
            val tmp = File(context.cacheDir, if (shareInsteadOfReplace) "${safeTitle}_extracted.pdf" else "split_${System.currentTimeMillis()}.pdf")
            val res = toolsEngine.extractPages(draft.absolutePath, rangeSpec, tmp.absolutePath)
            if (res.isSuccess && tmp.exists()) {
                val extractedCount = res.getOrNull()?.pageCount ?: 0
                if (shareInsteadOfReplace) {
                    _uiState.update {
                        it.copy(
                            isBusyTool = false,
                            pendingShareFilePath = tmp.absolutePath,
                            statusMessage = "Extracted $extractedCount page(s) ready to share/save"
                        )
                    }
                } else {
                    withContext(ioDispatcher) { tmp.copyTo(draft, overwrite = true); tmp.delete() }
                    reloadWorkingDraftAndSyncRecent(0, "Extracted $extractedCount page(s) into draft")
                }
            } else {
                runCatching { tmp.delete() }
                _uiState.update { it.copy(isBusyTool = false, errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Invalid page range.") }
            }
        }
    }

    fun applySplitRemovePages(rangeSpec: String) {
        if (_uiState.value.isBusyTool || _uiState.value.isSaving) return

        val draft = workingDraftFile ?: return
        val total = _uiState.value.pageCount.coerceAtLeast(1)
        val removeIndices = PdfPageRangeParser.parse(rangeSpec, total).getOrElse { err ->
            _uiState.update { it.copy(errorMessage = err.localizedMessage ?: "Invalid page range.") }
            return
        }.toSet()
        val keepOneBased = (1..total).filter { (it - 1) !in removeIndices }
        if (keepOneBased.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Keep at least 1 page in the document.") }
            return
        }
        val keepSpec = keepOneBased.joinToString(",")
        applySplitExtract(keepSpec, shareInsteadOfReplace = false)
    }

    fun applySplitIntoParts(everyNPages: Int?, splitAtPageOneBased: Int?) {
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Splitting PDF into parts...", showSplitDialog = false) }
            flushPendingAnnotationsIntoDraft()
            val safeTitle = _uiState.value.documentTitle.removeSuffix(".pdf")
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .ifBlank { "Document" }
            val tempDir = File(context.cacheDir, "split_parts_${System.currentTimeMillis()}")
            val res = if (splitAtPageOneBased != null) {
                toolsEngine.splitPdfAtPage(draft.absolutePath, splitAtPageOneBased, tempDir, safeTitle)
            } else {
                toolsEngine.splitPdfIntoChunks(draft.absolutePath, (everyNPages ?: 1).coerceAtLeast(1), tempDir, safeTitle)
            }
            val files = res.getOrNull().orEmpty()
            if (res.isSuccess && files.isNotEmpty()) {
                val folderName = "AuraPDF_Split_${safeTitle}_${System.currentTimeMillis() / 1000L}"
                val savedCount = withContext(ioDispatcher) {
                    var count = 0
                    for (partFile in files) {
                        val copied = saveFileToDownloads(partFile, "application/pdf", folderName)
                        if (copied) count++
                    }
                    runCatching { tempDir.deleteRecursively() }
                    count
                }
                _uiState.update {
                    it.copy(
                        isBusyTool = false,
                        statusMessage = if (savedCount > 0) {
                            "Saved $savedCount split PDF(s) to Downloads/$folderName"
                        } else {
                            null
                        },
                        errorMessage = if (savedCount == 0) "Could not save split PDFs to Downloads." else null
                    )
                }
            } else {
                runCatching { tempDir.deleteRecursively() }
                _uiState.update {
                    it.copy(
                        isBusyTool = false,
                        errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Split failed."
                    )
                }
            }
        }
    }



    // ---- In-Place Edit / Strip Metadata ----
    fun openMetadataDialog() {
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            val info = toolsEngine.readMetadata(draft.absolutePath).getOrDefault(PdfMetadataInfo(pageCount = _uiState.value.pageCount))
            _uiState.update { it.copy(metadataInfo = info, showMetadataDialog = true) }
        }
    }

    fun closeMetadataDialog() = _uiState.update { it.copy(showMetadataDialog = false) }

    fun applyMetadataInPlace(title: String, author: String, subject: String, keywords: String, stripAll: Boolean) {
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Updating metadata...", showMetadataDialog = false) }
            flushPendingAnnotationsIntoDraft()
            val tmp = File(context.cacheDir, "meta_${System.currentTimeMillis()}.pdf")
            val res = toolsEngine.updateMetadata(draft.absolutePath, tmp.absolutePath, title, author, subject, keywords, stripAll)
            if (res.isSuccess && tmp.exists()) {
                withContext(ioDispatcher) { tmp.copyTo(draft, overwrite = true); tmp.delete() }
                reloadWorkingDraftAndSyncRecent(_uiState.value.currentPage, if (stripAll) "Metadata stripped from draft" else "Metadata updated in draft")
            } else {
                runCatching { tmp.delete() }
                _uiState.update { it.copy(isBusyTool = false, errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Metadata update failed.") }
            }
        }
    }

    // ---- In-Place Protect (AES-256) & Unlock ----
    private var pendingProtectUserPwd: String = ""
    private var pendingProtectOwnerPwd: String = ""
    private var pendingProtectStripMeta: Boolean = false
    fun showProtectDialog(show: Boolean) = _uiState.update { it.copy(showProtectDialog = show) }
    fun showUnlockDialog(show: Boolean) = _uiState.update { it.copy(showUnlockDialog = show) }
    fun showSanitizeDialog(show: Boolean) = _uiState.update { it.copy(showSanitizeDialog = show) }

    fun prepareProtectExport(userPwd: String, ownerPwd: String, stripMetadata: Boolean = false) {
        pendingProtectUserPwd = userPwd
        pendingProtectOwnerPwd = ownerPwd
        pendingProtectStripMeta = stripMetadata
        _uiState.update { it.copy(showProtectDialog = false) }
    }

    fun exportProtectedCopyToUri(destUri: Uri) {
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Encrypting PDF (AES-256)...") }
            flushPendingAnnotationsIntoDraft()
            val tmpInput = if (pendingProtectStripMeta) {
                val stripped = File(context.cacheDir, "prot_strip_${System.currentTimeMillis()}.pdf")
                val sRes = toolsEngine.updateMetadata(draft.absolutePath, stripped.absolutePath, "", "", "", "", stripAll = true, password = activePassword)
                if (sRes.isSuccess && stripped.exists()) stripped else draft
            } else draft
            val tmp = File(context.cacheDir, "prot_${System.currentTimeMillis()}.pdf")
            val res = toolsEngine.protectPdf(tmpInput.absolutePath, pendingProtectUserPwd, pendingProtectOwnerPwd, tmp.absolutePath, existingPassword = activePassword)
            if (tmpInput != draft) runCatching { tmpInput.delete() }
            if (res.isSuccess && tmp.exists()) {
                val ok = withContext(ioDispatcher) {
                    context.contentResolver.openOutputStream(destUri)?.use { out ->
                        FileInputStream(tmp).use { it.copyTo(out) }; true
                    } ?: false
                }
                runCatching { tmp.delete() }
                _uiState.update {
                    it.copy(
                        isBusyTool = false,
                        statusMessage = if (ok) "Protected PDF saved (AES-256)" else null,
                        errorMessage = if (!ok) "Could not write protected PDF." else null
                    )
                }
            } else {
                runCatching { tmp.delete() }
                _uiState.update { it.copy(isBusyTool = false, errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Encryption failed.") }
            }
        }
    }

    fun applyUnlockInPlace(password: String, shareInsteadOfReplace: Boolean = false) {
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Unlocking PDF...", showUnlockDialog = false) }
            val safeTitle = _uiState.value.documentTitle.removeSuffix(".pdf")
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .ifBlank { "Document" }
            val tmp = File(context.cacheDir, if (shareInsteadOfReplace) "${safeTitle}_unlocked.pdf" else "unlock_${System.currentTimeMillis()}.pdf")
            val res = toolsEngine.unlockPdf(draft.absolutePath, password, tmp.absolutePath)
            if (res.isSuccess && tmp.exists()) {
                if (shareInsteadOfReplace) {
                    _uiState.update {
                        it.copy(
                            isBusyTool = false,
                            pendingShareFilePath = tmp.absolutePath,
                            statusMessage = "Unlocked copy ready to share/save"
                        )
                    }
                } else {
                    withContext(ioDispatcher) { tmp.copyTo(draft, overwrite = true); tmp.delete() }
                    reloadWorkingDraftAndSyncRecent(_uiState.value.currentPage, "PDF unlocked in draft")
                }
            } else {
                runCatching { tmp.delete() }
                _uiState.update { it.copy(isBusyTool = false, errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Incorrect password.") }
            }
        }
    }

    fun applySanitizeInPlace(flattenAnnotations: Boolean, flattenForms: Boolean, stripMetadata: Boolean) {
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Sanitizing & flattening PDF...", showSanitizeDialog = false) }
            flushPendingAnnotationsIntoDraft()
            val tmp = File(context.cacheDir, "san_${System.currentTimeMillis()}.pdf")
            val res = toolsEngine.sanitizeAndFlattenPdf(
                sourcePath = draft.absolutePath,
                outputPath = tmp.absolutePath,
                flattenAnnotations = flattenAnnotations,
                flattenForms = flattenForms,
                stripMetadata = stripMetadata,
                password = activePassword
            )
            if (res.isSuccess && tmp.exists()) {
                withContext(ioDispatcher) { tmp.copyTo(draft, overwrite = true); tmp.delete() }
                reloadWorkingDraftAndSyncRecent(_uiState.value.currentPage, "PDF sanitized & flattened")
            } else {
                runCatching { tmp.delete() }
                _uiState.update { it.copy(isBusyTool = false, errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Sanitize failed.") }
            }
        }
    }

    // ---- In-Place Universal Digital Signature Verification Sheet ----
    fun openSignatureVerifySheet() {
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Inspecting digital signatures...") }
            val cas = signatureVerifier.listImportedTrustedCaNames()
            val report = signatureVerifier.inspectPdfSignatures(draft.absolutePath, _uiState.value.documentTitle).getOrNull()
            val placements = if (report != null && report.signatures.isNotEmpty()) {
                signatureVerifier.findAllVerifiedWidgetPlacements(
                    pdfPath = draft.absolutePath,
                    signatures = report.signatures,
                    password = activePassword
                )
            } else emptyList()
            _uiState.update {
                it.copy(
                    isBusyTool = false,
                    importedCaNames = cas,
                    signatureReport = report,
                    verifiedSignatureWidgets = placements,
                    showSignatureVerifySheet = true
                )
            }
        }
    }

    fun closeSignatureVerifySheet() = _uiState.update { it.copy(showSignatureVerifySheet = false) }

    fun printVerifiedPdfCopy(sig: PdfSignatureInspectionItem) {
        val isTrusted = sig.status == SignatureTrustStatus.VERIFIED_TRUSTED ||
            sig.status == SignatureTrustStatus.VERIFIED_REVISED_AFTER_SIGNING
        if (!isTrusted) {
            _uiState.update {
                it.copy(errorMessage = "Trust or import the Root CA certificate first to unlock the Green Verified Tick.")
            }
            return
        }
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusyTool = true,
                    busyMessage = "Preparing verified PDF for printing...",
                    showSignatureVerifySheet = false
                )
            }
            val printCopy = File(context.cacheDir, "verified_print_${System.currentTimeMillis()}.pdf")
            val allTrusted = _uiState.value.signatureReport?.signatures?.filter {
                it.status == SignatureTrustStatus.VERIFIED_TRUSTED ||
                    it.status == SignatureTrustStatus.VERIFIED_REVISED_AFTER_SIGNING
            }.orEmpty()
            val effectiveSig = if (allTrusted.size > 1) allTrusted.last() else sig
            val res = signatureVerifier.createVerifiedPrintOnlyPdf(
                sourcePath = draft.absolutePath,
                outputPath = printCopy.absolutePath,
                signerName = effectiveSig.signerName,
                signingTime = effectiveSig.signingTime,
                password = activePassword
            )
            if (res.isSuccess && printCopy.exists()) {
                _uiState.update {
                    it.copy(
                        isBusyTool = false,
                        pendingPrintFilePath = printCopy.absolutePath,
                        statusMessage = "Original signed PDF kept intact — printing verified copy"
                    )
                }
            } else {
                runCatching { printCopy.delete() }
                _uiState.update {
                    it.copy(
                        isBusyTool = false,
                        errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Could not prepare verified print copy."
                    )
                }
            }
        }
    }

    fun requestPrintCurrentPdf() {
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            flushPendingAnnotationsIntoDraft()
            _uiState.update { it.copy(pendingPrintFilePath = draft.absolutePath) }
        }
    }

    fun consumePendingPrintFile() = _uiState.update { it.copy(pendingPrintFilePath = null) }

    fun importTrustedCaCert(uri: Uri) {
        viewModelScope.launch {
            val meta = runCatching { storageRepository.queryMetadata(uri) }.getOrNull()
            val res = signatureVerifier.importTrustedCaCertificate(uri, meta?.displayName)
            res.onSuccess { cn ->
                _uiState.update { it.copy(statusMessage = "Trusted CA added: $cn") }
                openSignatureVerifySheet()
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.localizedMessage ?: "Invalid certificate file.") }
            }
        }
    }

    // ---- In-Place PDF to Text, Per-Page OCR (EN + HI) & Multi-Format Convert ----
    fun openTextAndOcrSheet(autoRunOcr: Boolean = false, currentPageOnly: Boolean = false) {
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            val langStatus = ocrEngine.checkLanguageAvailability()
            _uiState.update { it.copy(showTextOcrSheet = true, ocrLangStatus = langStatus) }
            if (autoRunOcr) {
                runOfflineOcrInPlace(_uiState.value.ocrLangCode, currentPageOnly = currentPageOnly)
            } else {
                _uiState.update { it.copy(isBusyTool = true, busyMessage = "Extracting selectable text...") }
                val perPage = toolsEngine.extractTextPerPage(draft.absolutePath, activePassword).getOrDefault(emptyList())
                val curIdx = _uiState.value.currentPage.coerceIn(0, (perPage.size - 1).coerceAtLeast(0))
                val filtered = if (currentPageOnly && perPage.isNotEmpty()) listOf(perPage[curIdx]) else perPage
                val combined = filtered.mapIndexed { idx, pTxt ->
                    val pageNum = if (currentPageOnly) curIdx + 1 else idx + 1
                    "--- Page $pageNum ---\n$pTxt"
                }.joinToString("\n\n")
                _uiState.update {
                    it.copy(
                        isBusyTool = false,
                        extractedPagesText = perPage,
                        extractedTextOutput = combined.ifBlank { "(No selectable text found — tap Run Offline OCR below for scanned pages.)" }
                    )
                }
            }
        }
    }

    fun closeTextAndOcrSheet() = _uiState.update { it.copy(showTextOcrSheet = false) }
    fun setOcrLangCode(code: String) = _uiState.update { it.copy(ocrLangCode = code) }

    fun runOfflineOcrInPlace(langCode: String, currentPageOnly: Boolean = false) {
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            val totalPages = _uiState.value.pageCount.coerceAtLeast(1)
            val curPageIdx = _uiState.value.currentPage.coerceIn(0, totalPages - 1)
            val cached = withContext(ioDispatcher) { ocrResultCache.loadAllPages(draft.absolutePath) }

            if (!currentPageOnly && totalPages > 0 && cached.size >= totalPages) {
                val pagesList = (0 until totalPages).map { idx ->
                    cached[idx].orEmpty().joinToString(" ") { it.text }.trim()
                }
                val combined = pagesList.mapIndexed { idx, txt -> "--- Page ${idx + 1} ---\n$txt" }.joinToString("\n\n")
                _uiState.update {
                    it.copy(
                        isBusyTool = false,
                        extractedPagesText = pagesList,
                        extractedTextOutput = combined.ifBlank { "(No text detected)" },
                        statusMessage = "Loaded cached OCR (${totalPages} pages)"
                    )
                }
                return@launch
            }

            if (currentPageOnly && cached.containsKey(curPageIdx)) {
                val pageTxt = cached[curPageIdx].orEmpty().joinToString(" ") { it.text }.trim()
                val existing = MutableList(totalPages) { idx ->
                    cached[idx].orEmpty().joinToString(" ") { it.text }.trim()
                }
                _uiState.update {
                    it.copy(
                        isBusyTool = false,
                        extractedPagesText = existing,
                        extractedTextOutput = "--- Page ${curPageIdx + 1} ---\n${pageTxt.ifBlank { "(No text detected)" }}",
                        statusMessage = "Loaded cached OCR for Page ${curPageIdx + 1}"
                    )
                }
                return@launch
            }

            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Running offline OCR ($langCode)...", ocrLangCode = langCode) }
            val imgs = toolsEngine.renderPdfPagesToTempImages(draft.absolutePath, dpi = 200).getOrNull()
            if (imgs.isNullOrEmpty()) {
                _uiState.update { it.copy(isBusyTool = false, errorMessage = "Failed to prepare pages for OCR.") }
                return@launch
            }
            try {
                val targetImgs = if (currentPageOnly && curPageIdx in imgs.indices) listOf(imgs[curPageIdx]) else imgs
                when (val res = ocrEngine.recognizePages(targetImgs.map { it.absolutePath }, langCode) { cur, tot ->
                    _uiState.update { it.copy(busyMessage = "OCR page $cur / $tot...") }
                }) {
                    is OcrRunResult.Success -> {
                        val updatedMap = withContext(ioDispatcher) {
                            res.pages.forEachIndexed { idx, p ->
                                val actualIdx = if (currentPageOnly) curPageIdx else idx
                                val normalized = p.copy(pageIndex = actualIdx)
                                ocrResultCache.savePageResult(draft.absolutePath, normalized)
                            }
                            ocrResultCache.loadAllPages(draft.absolutePath)
                        }
                        val pagesList = (0 until totalPages).map { idx ->
                            updatedMap[idx].orEmpty().joinToString(" ") { it.text }.trim()
                        }
                        val combined = if (currentPageOnly) {
                            "--- Page ${curPageIdx + 1} ---\n${pagesList[curPageIdx]}"
                        } else {
                            pagesList.mapIndexed { idx, txt -> "--- Page ${idx + 1} ---\n$txt" }.joinToString("\n\n")
                        }
                        _uiState.update {
                            it.copy(
                                isBusyTool = false,
                                extractedPagesText = pagesList,
                                extractedTextOutput = combined.ifBlank { "(No text detected)" },
                                statusMessage = if (currentPageOnly) "OCR finished for Page ${curPageIdx + 1}" else "OCR finished & cached (${res.pages.size} pages)"
                            )
                        }
                    }
                    is OcrRunResult.MissingLanguageData -> _uiState.update { it.copy(isBusyTool = false, errorMessage = "Missing OCR data: ${res.missingCodes.joinToString()}") }
                    is OcrRunResult.Error -> _uiState.update { it.copy(isBusyTool = false, errorMessage = res.message) }
                }
            } finally {
                imgs.forEach { runCatching { it.delete() } }
            }
        }
    }

    fun convertDraftToFormat(format: String, langCode: String = _uiState.value.ocrLangCode) {
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Converting PDF to $format...", showConvertSheet = false) }
            flushPendingAnnotationsIntoDraft()

            // 1. Try selectable text per page first
            var pagesText = toolsEngine.extractTextPerPage(draft.absolutePath, activePassword).getOrDefault(emptyList())
            val hasAnySelectable = pagesText.any { it.isNotBlank() }

            // 2. If scanned / blank, fallback to cached OCR or run Tesseract OCR
            if (!hasAnySelectable) {
                val totalPages = _uiState.value.pageCount.coerceAtLeast(1)
                val cached = withContext(ioDispatcher) { ocrResultCache.loadAllPages(draft.absolutePath) }
                if (cached.size >= totalPages) {
                    pagesText = (0 until totalPages).map { idx ->
                        cached[idx].orEmpty().joinToString(" ") { it.text }.trim()
                    }
                } else {
                    _uiState.update { it.copy(busyMessage = "Scanned PDF detected — running OCR ($langCode)...") }
                    val imgs = toolsEngine.renderPdfPagesToTempImages(draft.absolutePath, dpi = 200).getOrNull()
                    if (!imgs.isNullOrEmpty()) {
                        try {
                            val ocrRes = ocrEngine.recognizePages(imgs.map { it.absolutePath }, langCode) { c, t ->
                                _uiState.update { it.copy(busyMessage = "OCR page $c / $t...") }
                            }
                            if (ocrRes is OcrRunResult.Success) {
                                withContext(ioDispatcher) {
                                    ocrRes.pages.forEach { ocrResultCache.savePageResult(draft.absolutePath, it) }
                                }
                                pagesText = ocrRes.pages.map { it.fullText.trim() }
                            }
                        } finally {
                            imgs.forEach { runCatching { it.delete() } }
                        }
                    }
                }
            }

            if (pagesText.isEmpty()) pagesText = listOf(_uiState.value.extractedTextOutput)
            val safeTitle = _uiState.value.documentTitle.removeSuffix(".pdf")
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .ifBlank { "Document" }

            val (ext, mime) = when (format.uppercase()) {
                "DOCX" -> "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                "CSV" -> "csv" to "text/csv"
                "MD" -> "md" to "text/markdown"
                "HTML" -> "html" to "text/html"
                else -> "txt" to "text/plain"
            }

            val tmpFile = File(context.cacheDir, "${safeTitle}.$ext")
            val genOk = when (ext) {
                "docx" -> toolsEngine.exportTextAsDocx(pagesText, safeTitle, tmpFile.absolutePath).isSuccess
                "csv" -> toolsEngine.exportTextAsCsv(pagesText, tmpFile.absolutePath).isSuccess
                "html" -> toolsEngine.exportTextAsHtml(pagesText, safeTitle, tmpFile.absolutePath).isSuccess
                "md" -> runCatching {
                    val md = buildString {
                        append("# $safeTitle\n\n")
                        pagesText.forEachIndexed { idx, t ->
                            append("## Page ${idx + 1}\n\n$t\n\n")
                        }
                    }
                    tmpFile.writeText(md, Charsets.UTF_8)
                    true
                }.getOrDefault(false)
                else -> runCatching {
                    val txt = pagesText.mapIndexed { idx, t -> "--- Page ${idx + 1} ---\n$t" }.joinToString("\n\n")
                    tmpFile.writeText(txt, Charsets.UTF_8)
                    true
                }.getOrDefault(false)
            }

            if (genOk && tmpFile.exists()) {
                val saved = withContext(ioDispatcher) {
                    saveFileToDownloads(tmpFile, mime, "AuraPDF_Convert")
                }
                runCatching { tmpFile.delete() }
                _uiState.update {
                    it.copy(
                        isBusyTool = false,
                        statusMessage = if (saved) "Saved ${safeTitle}.$ext to Downloads/AuraPDF_Convert" else null,
                        errorMessage = if (!saved) "Could not save ${safeTitle}.$ext to Downloads." else null
                    )
                }
            } else {
                runCatching { tmpFile.delete() }
                _uiState.update { it.copy(isBusyTool = false, errorMessage = "Conversion to $format failed.") }
            }
        }
    }

    private fun saveFileToDownloads(sourceFile: File, mimeType: String, subFolder: String): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, sourceFile.name)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$subFolder")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
                try {
                    val wrote = resolver.openOutputStream(uri)?.use { out ->
                        FileInputStream(sourceFile).use { it.copyTo(out) }
                        true
                    } ?: false
                    if (!wrote) {
                        runCatching { resolver.delete(uri, null, null) }
                        return false
                    }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    true
                } catch (t: Throwable) {
                    runCatching { resolver.delete(uri, null, null) }
                    throw t
                }
            } else {
                @Suppress("DEPRECATION")
                val dlDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), subFolder)
                dlDir.mkdirs()
                sourceFile.copyTo(File(dlDir, sourceFile.name), overwrite = true)
                true
            }
        }.getOrDefault(false)
    }

    fun exportExtractedTextToUri(destUri: Uri) {
        val txt = _uiState.value.extractedTextOutput
        if (txt.isBlank()) return
        viewModelScope.launch {
            val ok = withContext(ioDispatcher) {
                runCatching {
                    context.contentResolver.openOutputStream(destUri)?.use { it.write(txt.toByteArray(Charsets.UTF_8)) } ?: return@runCatching false
                    true
                }.getOrDefault(false)
            }
            _uiState.update {
                if (ok) it.copy(statusMessage = "Saved text as .TXT")
                else it.copy(errorMessage = "Could not write .TXT file.")
            }
        }
    }

    // ---- In-Place Export to Images ----
    private var pendingExportAsPng: Boolean = false
    fun prepareExportImages(asPng: Boolean) {
        pendingExportAsPng = asPng
    }
    fun exportDraftImagesToDownloads(asPng: Boolean) {
        if (_uiState.value.isBusyTool || _uiState.value.isSaving) return

        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            val ext = if (asPng) "png" else "jpg"
            val mime = if (asPng) "image/png" else "image/jpeg"
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Exporting pages as ${ext.uppercase()}...", showConvertSheet = false) }
            flushPendingAnnotationsIntoDraft()
            val safeTitle = _uiState.value.documentTitle.removeSuffix(".pdf")
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .ifBlank { "Document" }
            val rendered = toolsEngine.renderPdfPagesToTempImages(draft.absolutePath, dpi = 180).getOrNull().orEmpty()
            if (rendered.isEmpty()) {
                _uiState.update { it.copy(isBusyTool = false, errorMessage = "Failed to render pages.") }
                return@launch
            }
            val folder = "AuraPDF_Convert/${safeTitle}_${ext.uppercase()}"
            var savedCount = 0
            withContext(ioDispatcher) {
                rendered.forEachIndexed { idx, pngFile ->
                    val outFile = if (asPng) {
                        File(context.cacheDir, "${safeTitle}_p${idx + 1}.png").also { pngFile.copyTo(it, overwrite = true) }
                    } else {
                        val jpgFile = File(context.cacheDir, "${safeTitle}_p${idx + 1}.jpg")
                        val bmp = BitmapFactory.decodeFile(pngFile.absolutePath)
                        if (bmp != null) {
                            FileOutputStream(jpgFile).use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                            bmp.recycle()
                        }
                        jpgFile
                    }
                    if (outFile.exists() && saveFileToDownloads(outFile, mime, folder)) {
                        savedCount++
                    }
                    runCatching { outFile.delete() }
                    runCatching { pngFile.delete() }
                }
            }
            _uiState.update {
                it.copy(
                    isBusyTool = false,
                    statusMessage = if (savedCount > 0) "Saved $savedCount ${ext.uppercase()} image(s) to Downloads/$folder" else null,
                    errorMessage = if (savedCount == 0) "Could not save images." else null
                )
            }
        }
    }
    fun exportDraftImagesToUri(destUri: Uri) {
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Exporting pages as images...") }
            flushPendingAnnotationsIntoDraft()
            val tmp = File(context.cacheDir, "imgs_${System.currentTimeMillis()}.tmp")
            val res = toolsEngine.exportPdfToImages(draft.absolutePath, tmp.absolutePath, asPng = pendingExportAsPng, dpi = 180)
            if (res.isSuccess && tmp.exists()) {
                val ok = withContext(ioDispatcher) {
                    context.contentResolver.openOutputStream(destUri)?.use { out ->
                        FileInputStream(tmp).use { it.copyTo(out) }; true
                    } ?: false
                }
                runCatching { tmp.delete() }
                _uiState.update { it.copy(isBusyTool = false, statusMessage = if (ok) "Images exported successfully" else null, errorMessage = if (!ok) "Export failed." else null) }
            } else {
                runCatching { tmp.delete() }
                _uiState.update { it.copy(isBusyTool = false, errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Export failed.") }
            }
        }
    }

    // ---- Manual Save to Storage (Only when User Explicitly Taps Save!) ----
    fun saveAnnotatedCopyToUri(destinationUri: Uri) {
        if (_uiState.value.isBusyTool || _uiState.value.isSaving) return
        finishInlineTextEdit()
        val draft = workingDraftFile ?: return
        val annots = _uiState.value.annotations
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            try {
                val sourceToExport = if (annots.isNotEmpty()) {
                    val tempOut = File(context.cacheDir, "export_${System.currentTimeMillis()}.pdf")
                    val res = annotationEngine.saveAnnotatedCopy(draft.absolutePath, tempOut.absolutePath, annots, password = activePassword)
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
                    loadedUri?.let { key ->
                        runCatching { checkpointStore.clearCheckpoint(key) }
                    }
                    runCatching {
                        storageRepository.importPickedDocument(
                            uri = destinationUri,
                            pageCount = _uiState.value.pageCount
                        )
                    }
                    _uiState.update {
                        it.copy(
                            hasUnsavedChanges = false,
                            hasDraftEdits = false,
                            selectedAnnotationId = null,
                            inlineEditingTextId = null,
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
        if (st.hasUnsavedChanges || st.hasDraftEdits) {
            _uiState.update { it.copy(showDiscardDialog = true) }
        } else {
            onBack()
        }
    }


    /**
     * Permanently discards ALL unsaved annotations, lifted images, redactions, and draft edits,
     * restores the working draft back to the untouched original source PDF, and clears checkpoints.
     */
    fun discardAllUnsavedEditsAndResetDraft(onDone: () -> Unit) {
        if (_uiState.value.isBusyTool) {
            ocrEngine.cancelOngoingOcr()
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, showDiscardDialog = false, busyMessage = "Discarding changes...") }
            val pristine = originalPristineFile ?: sourceLocalPath?.let { File(it) }
            val draft = workingDraftFile
            if (pristine != null && draft != null && pristine.absolutePath != draft.absolutePath) {
                withContext(ioDispatcher) {
                    runCatching {
                        if (pristine.exists()) {
                            pristine.copyTo(draft, overwrite = true)
                        }
                    }
                }
            }
            loadedUri?.let { key ->
                runCatching { checkpointStore.clearCheckpoint(key) }
            }
            if (draft != null && draft.exists()) {
                when (val reopened = pdfEngine.openDocument(draft.absolutePath)) {
                    is PdfOpenResult.Opened -> {
                        runCatching { activeHandle?.close() }
                        activeHandle = reopened.handle
                    }
                    is PdfOpenResult.PasswordRequired -> {
                        val pw = activePassword
                        if (!pw.isNullOrEmpty() && withContext(ioDispatcher) { reopened.handle.authenticate(pw) }) {
                            runCatching { activeHandle?.close() }
                            activeHandle = reopened.handle
                        } else {
                            runCatching { reopened.handle.close() }
                        }
                    }
                    else -> Unit
                }
            }
            preWatermarkBackupFile = null
            watermarkDraftRevision = -1
            undoStack.clear()
            redoStack.clear()
            _uiState.update { st ->
                st.copy(
                    isBusyTool = false,
                    annotations = emptyList(),
                    selectedAnnotationId = null,
                    inlineEditingTextId = null,
                    pageTextBlocks = emptyList(),
                    scannedTextBlocksByPage = emptyMap(),
                    pageTextBlocksByPage = emptyMap(),
                    pageImageBlocksByPage = emptyMap(),
                    activeCategory = null,
                    activeTool = PdfAnnotationTool.PAN,
                    isEditExistingTextMode = false,
                    hasActiveWatermark = false,
                    canUndo = false,
                    canRedo = false,
                    hasUnsavedChanges = false,
                    hasDraftEdits = false,
                    showDiscardDialog = false,
                    draftRevision = st.draftRevision + 1,
                    workingDraftPath = draft?.absolutePath,
                    statusMessage = "Changes discarded"
                )
            }
            onDone()
        }
    }

    fun dismissDiscardDialog() = _uiState.update { it.copy(showDiscardDialog = false) }

    fun cancelActiveOcr() {
        ocrEngine.cancelOngoingOcr()
        _uiState.update { it.copy(isBusyTool = false, statusMessage = "OCR cancelled") }
    }

    fun clearMessages() = _uiState.update { it.copy(statusMessage = null, errorMessage = null) }

    // ---- Stage 4: Crash Recovery Actions ----
    fun resumeRecoveredSession() {
        val rec = _uiState.value.recoveredAnnotations
        // Reload preview bitmaps for any recovered ImageStamps
        viewModelScope.launch {
            val loadedBmps = withContext(ioDispatcher) {
                rec.filterIsInstance<PdfEditAnnotation.ImageStamp>().mapNotNull { st ->
                    val f = File(st.imagePath)
                    if (!f.exists()) return@mapNotNull null
                    val bmp = android.graphics.BitmapFactory.decodeFile(f.absolutePath) ?: return@mapNotNull null
                    st.imagePath to bmp
                }.toMap()
            }
            _uiState.update {
                it.copy(
                    annotations = rec,
                    imageBitmaps = it.imageBitmaps + loadedBmps,
                    recoveredAnnotations = emptyList(),
                    showRecoveryDialog = false,
                    hasUnsavedChanges = true,
                    statusMessage = "Recovered ${rec.size} unsaved edit(s)"
                )
            }
        }
    }

    fun discardRecoveredSession() {
        val key = loadedUri
        _uiState.update { it.copy(recoveredAnnotations = emptyList(), showRecoveryDialog = false) }
        if (key != null) {
            viewModelScope.launch { checkpointStore.clearCheckpoint(key) }
        }
    }

    fun clearActiveCheckpoint() {
        val key = loadedUri ?: return
        viewModelScope.launch { checkpointStore.clearCheckpoint(key) }
    }

    // ---- Stage 5A: Real Interactive AcroForm Reading, Filling & Optional Flattening ----
    fun openAcroFormSheet() {
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Scanning interactive AcroForm fields...") }
            val res = acroFormEngine.readAcroFormFields(draft.absolutePath, password = activePassword)
            val fields = res.getOrDefault(emptyList())
            _uiState.update {
                it.copy(
                    isBusyTool = false,
                    acroFormFields = fields,
                    showAcroFormSheet = true,
                    statusMessage = if (fields.isEmpty()) "No interactive AcroForm fields — use visual Fill & Sign overlays." else "Found ${fields.size} interactive form field(s)"
                )
            }
        }
    }

    fun closeAcroFormSheet() = _uiState.update { it.copy(showAcroFormSheet = false) }

    fun updateAcroFormFieldValue(pageIndex: Int, widgetIndex: Int, newValue: String) {
        _uiState.update { st ->
            st.copy(acroFormFields = st.acroFormFields.map { f ->
                if (f.pageIndex == pageIndex && f.widgetIndex == widgetIndex) f.copy(value = newValue) else f
            })
        }
    }

    fun toggleAcroFormCheck(pageIndex: Int, widgetIndex: Int, isChecked: Boolean) {
        _uiState.update { st ->
            st.copy(acroFormFields = st.acroFormFields.map { f ->
                if (f.pageIndex == pageIndex && f.widgetIndex == widgetIndex) f.copy(isChecked = isChecked) else f
            })
        }
    }

    fun applyAcroFormUpdatesToDraft(flattenForms: Boolean) {
        val draft = workingDraftFile ?: return
        val fields = _uiState.value.acroFormFields
        if (fields.isEmpty()) {
            closeAcroFormSheet()
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = if (flattenForms) "Flattening form fields..." else "Saving AcroForm values...", showAcroFormSheet = false) }
            flushPendingAnnotationsIntoDraft()
            val tmp = File(context.cacheDir, "acro_${System.currentTimeMillis()}.pdf")
            val res = acroFormEngine.saveAcroFormUpdates(draft.absolutePath, tmp.absolutePath, fields, flattenForms = flattenForms, password = activePassword)
            if (res.isSuccess && tmp.exists()) {
                withContext(ioDispatcher) { tmp.copyTo(draft, overwrite = true); tmp.delete() }
                reloadWorkingDraftAndSyncRecent(_uiState.value.currentPage, if (flattenForms) "Form fields flattened" else "Saved ${res.getOrDefault(0)} form field(s)")
            } else {
                runCatching { tmp.delete() }
                _uiState.update { it.copy(isBusyTool = false, errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Failed to save form fields.") }
            }
        }
    }

    // ---- Stage 5B: True Permanent Content-Stream Redaction (Drag-Box + Search & Redact + Verification) ----
    fun showPermanentRedactDialog(show: Boolean) = _uiState.update { it.copy(showPermanentRedactDialog = show) }

    fun startDragRedactionMode() {
        _uiState.update {
            it.copy(
                showPermanentRedactDialog = false,
                activeTool = PdfAnnotationTool.REDACT,
                statusMessage = "Drag a box directly over sensitive content on the page to redact"
            )
        }
    }

    fun dismissPendingBoxRedaction() = _uiState.update { it.copy(pendingRedactBox = null) }

    fun confirmPendingBoxRedaction(stripMetadata: Boolean) {
        val box = _uiState.value.pendingRedactBox ?: return
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Permanently burning redaction...", pendingRedactBox = null) }
            flushPendingAnnotationsIntoDraft()
            val tmp = File(context.cacheDir, "redact_${System.currentTimeMillis()}.pdf")
            val res = acroFormEngine.applyPermanentRedaction(
                sourcePath = draft.absolutePath,
                outputPath = tmp.absolutePath,
                pageIndex = _uiState.value.currentPage,
                leftNorm = box[0],
                topNorm = box[1],
                rightNorm = box[2],
                bottomNorm = box[3],
                stripMetadata = stripMetadata,
                password = activePassword
            )
            if (res.isSuccess && tmp.exists()) {
                val info = res.getOrNull()
                withContext(ioDispatcher) { tmp.copyTo(draft, overwrite = true); tmp.delete() }
                val metaNote = if (info?.metadataStripped == true) " • Metadata stripped" else ""
                val verifyNote = if (info?.verifiedRemoved == true) "Verified removed" else "Applied"
                reloadWorkingDraftAndSyncRecent(_uiState.value.currentPage, "Redacted permanently ($verifyNote)$metaNote")
                _uiState.update { it.copy(activeTool = PdfAnnotationTool.PAN) }
            } else {
                runCatching { tmp.delete() }
                _uiState.update { it.copy(isBusyTool = false, errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Redaction failed.") }
            }
        }
    }

    fun runSearchAndRedactAllPages(query: String, isRegex: Boolean, stripMetadata: Boolean) {
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Searching & permanently redacting all pages...", showPermanentRedactDialog = false) }
            flushPendingAnnotationsIntoDraft()
            val tmp = File(context.cacheDir, "sredact_${System.currentTimeMillis()}.pdf")
            val res = acroFormEngine.searchAndRedactAllPages(
                sourcePath = draft.absolutePath,
                outputPath = tmp.absolutePath,
                query = query,
                isRegex = isRegex,
                stripMetadata = stripMetadata,
                password = activePassword
            )
            if (res.isSuccess && tmp.exists()) {
                val info = res.getOrNull()
                val count = info?.regionsRedacted ?: 0
                if (count == 0) {
                    runCatching { tmp.delete() }
                    _uiState.update { it.copy(isBusyTool = false, statusMessage = "No matching text found in this PDF.") }
                } else {
                    withContext(ioDispatcher) { tmp.copyTo(draft, overwrite = true); tmp.delete() }
                    val metaNote = if (info?.metadataStripped == true) " • Metadata stripped" else ""
                    val verifyNote = if (info?.verifiedRemoved == true) "verified 0 remaining" else "applied"
                    reloadWorkingDraftAndSyncRecent(_uiState.value.currentPage, "Redacted $count match(es) ($verifyNote)$metaNote")
                }
            } else {
                runCatching { tmp.delete() }
                _uiState.update { it.copy(isBusyTool = false, errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Search & Redact failed.") }
            }
        }
    }

    // ---- Stage 6: Local OCR Language Import (.traineddata) ----
    fun importOcrTrainedData(uri: Uri, langCode: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Importing $langCode OCR data...") }
            val ok = ocrEngine.importTrainedDataFile(uri, langCode)
            val status = ocrEngine.checkLanguageAvailability()
            _uiState.update {
                it.copy(
                    isBusyTool = false,
                    ocrLangStatus = status,
                    statusMessage = if (ok) "Installed $langCode offline OCR data" else null,
                    errorMessage = if (!ok) "Invalid .traineddata file." else null
                )
            }
        }
    }

    private fun closeHandle() {
        runCatching { activeHandle?.close() }
        activeHandle = null
    }

    // ---- v10.3: Adobe-style Text Formatting (Underline, Font Family, Alignment), Read Aloud & Existing Text Edit ----
    fun toggleSelectedTextUnderline() {
        val selId = _uiState.value.selectedAnnotationId ?: return
        val updated = _uiState.value.annotations.map { item ->
            if (item.id == selId && item is PdfEditAnnotation.FreeText) item.copy(isUnderline = !item.isUnderline) else item
        }
        commitAnnotationList(updated)
    }

    fun cycleSelectedTextFontFamily() {
        val selId = _uiState.value.selectedAnnotationId ?: return
        val order = GoogleFontsPackManager.SUPPORTED_FAMILIES
        val updated = _uiState.value.annotations.map { item ->
            if (item.id == selId && item is PdfEditAnnotation.FreeText) {
                val next = order[(order.indexOf(item.fontFamily) + 1) % order.size]
                item.copy(fontFamily = next)
            } else item
        }
        commitAnnotationList(updated)
    }

    fun setSelectedTextFontFamily(family: String) {
        val selId = _uiState.value.selectedAnnotationId ?: return
        val updated = _uiState.value.annotations.map { item ->
            if (item.id == selId && item is PdfEditAnnotation.FreeText) {
                item.copy(fontFamily = family)
            } else item
        }
        commitAnnotationList(updated)
    }

    fun setSelectedTextAlignment(alignment: Int) {
        val selId = _uiState.value.selectedAnnotationId ?: return
        val updated = _uiState.value.annotations.map { item ->
            if (item.id == selId && item is PdfEditAnnotation.FreeText) item.copy(alignment = alignment.coerceIn(0, 2)) else item
        }
        commitAnnotationList(updated)
    }


    fun dismissExistingTextEdit() = _uiState.update { it.copy(editingExistingBlock = null) }

    fun commitExistingTextEdit(
        newText: String,
        fontFamily: String,
        fontSizePt: Float,
        isBold: Boolean,
        isItalic: Boolean,
        colorArgb: Int,
        alignment: Int
    ) {
        if (_uiState.value.isBusyTool || _uiState.value.isSaving) return

        val blk = _uiState.value.editingExistingBlock ?: return
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Updating PDF paragraph...", editingExistingBlock = null) }
            flushPendingAnnotationsIntoDraft()
            val tmp = File(context.cacheDir, "edittext_${System.currentTimeMillis()}.pdf")
            val res = existingTextEngine.replaceExistingTextBlock(
                sourcePath = draft.absolutePath,
                outputPath = tmp.absolutePath,
                originalBlock = blk,
                newText = newText,
                targetLeftNorm = blk.leftNorm,
                targetTopNorm = blk.topNorm,
                targetRightNorm = blk.rightNorm,
                targetBottomNorm = blk.bottomNorm,
                fontFamily = fontFamily,
                fontSizePt = fontSizePt,
                isBold = isBold,
                isItalic = isItalic,
                colorArgb = colorArgb,
                alignment = alignment,
                password = activePassword
            )
            if (res.isSuccess && tmp.exists()) {
                withContext(ioDispatcher) { tmp.copyTo(draft, overwrite = true); tmp.delete() }
                reloadWorkingDraftAndSyncRecent(blk.pageIndex, "Paragraph updated in PDF")
            } else {
                runCatching { tmp.delete() }
                _uiState.update { it.copy(isBusyTool = false, errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Failed to edit paragraph.") }
            }
        }
    }

    // ---- v11.0: 3-Section Unified Workspace (Read Mode <-> Edit Mode), Strict 6-Item Menu & Foxit Validation ----

    fun openBookmarksSheet(show: Boolean) {
        if (!show) {
            _uiState.update { it.copy(showBookmarksSheet = false) }
            return
        }
        val handle = activeHandle
        viewModelScope.launch {
            val entries = withContext(ioDispatcher) { runCatching { handle?.getOutline().orEmpty() }.getOrDefault(emptyList()) }
            _uiState.update { it.copy(outlineEntries = entries, showBookmarksSheet = true) }
        }
    }

    fun showInfoDialog(show: Boolean) {
        val draft = workingDraftFile
        if (show && draft != null) {
            viewModelScope.launch {
                val meta = toolsEngine.readMetadata(draft.absolutePath, activePassword).getOrDefault(PdfMetadataInfo())
                _uiState.update { it.copy(metadataInfo = meta, fileSizeBytes = draft.length(), showInfoDialog = true) }
            }
        } else {
            _uiState.update { it.copy(showInfoDialog = false) }
        }
    }

    fun prepareShareCurrentPdf() {
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            flushPendingAnnotationsIntoDraft()
            val shareDir = File(context.cacheDir, "shared_pdfs").apply { mkdirs() }
            val safeName = _uiState.value.documentTitle.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "Document.pdf" }
            val finalName = if (safeName.endsWith(".pdf", ignoreCase = true)) safeName else "$safeName.pdf"
            val dest = File(shareDir, finalName)
            withContext(ioDispatcher) { draft.copyTo(dest, overwrite = true) }
            _uiState.update { it.copy(pendingShareFilePath = dest.absolutePath) }
        }
    }

    fun consumePendingShareFile() = _uiState.update { it.copy(pendingShareFilePath = null) }

    fun trustEmbeddedIssuerCaAndReverify() {
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Trusting issuer CA offline...") }
            val res = signatureVerifier.trustEmbeddedIssuerCa(draft.absolutePath)
            res.onSuccess { cn ->
                _uiState.update { it.copy(statusMessage = "Trusted CA: $cn") }
                openSignatureVerifySheet()
            }.onFailure { err ->
                _uiState.update { it.copy(isBusyTool = false, errorMessage = err.localizedMessage ?: "Could not trust issuer CA.") }
            }
        }
    }

    fun openDocumentIfNeeded(uriString: String, currentPage: Int = 0, initialPassword: String? = null) {
        if (loadedUri != uriString || workingDraftFile == null) {
            openDocument(uriString, initialPassword)
        }
        syncCurrentPage(currentPage)
    }

    fun syncCurrentPage(pageIndex: Int) {
        if (pageIndex < 0) return
        _uiState.update { if (it.currentPage != pageIndex) it.copy(currentPage = pageIndex) else it }
    }

    fun onCanvasTapOnPage(pageIndex: Int, point: PdfNormPoint) {
        syncCurrentPage(pageIndex)
        onCanvasTap(point)
    }

    fun addMarkupDragOnPage(pageIndex: Int, start: PdfNormPoint, end: PdfNormPoint) {
        syncCurrentPage(pageIndex)
        addMarkupDrag(start, end)
    }

    fun addInkStrokeOnPage(pageIndex: Int, points: List<PdfNormPoint>) {
        syncCurrentPage(pageIndex)
        addInkStroke(points)
    }

    fun addShapeDragOnPage(pageIndex: Int, start: PdfNormPoint, end: PdfNormPoint) {
        syncCurrentPage(pageIndex)
        addShapeDrag(start, end)
    }

    fun startInlineTextAt(pageIndex: Int, point: PdfNormPoint) {
        syncCurrentPage(pageIndex)
        val newAnnot = PdfEditAnnotation.FreeText(
            pageIndex = pageIndex,
            xNorm = point.x.coerceIn(0.03f, 0.85f),
            yNorm = point.y.coerceIn(0.04f, 0.92f),
            widthNorm = 0.42f,
            heightNorm = 0.06f,
            text = "",
            fontSizePt = _uiState.value.fontSizePt,
            colorArgb = _uiState.value.activeColorArgb
        )
        commitAnnotationList(_uiState.value.annotations + newAnnot)
        _uiState.update {
            it.copy(
                selectedAnnotationId = newAnnot.id,
                inlineEditingTextId = newAnnot.id,
                activeTool = PdfAnnotationTool.PAN,
                isEditExistingTextMode = false
            )
        }
    }

    fun startInlineEditOnAnnotation(id: String) {
        val target = _uiState.value.annotations.firstOrNull { it.id == id } as? PdfEditAnnotation.FreeText ?: return
        beginObjectDragUndoSnapshot()
        _uiState.update {
            it.copy(
                selectedAnnotationId = target.id,
                inlineEditingTextId = target.id,
                activeTool = PdfAnnotationTool.PAN
            )
        }
    }

    fun updateInlineTextLive(id: String, newText: String) {
        val list = _uiState.value.annotations.map { annot ->
            if (annot.id == id && annot is PdfEditAnnotation.FreeText) {
                annot.copy(text = newText)
            } else annot
        }
        _uiState.update { it.copy(annotations = list, hasUnsavedChanges = true) }
    }

    fun finishInlineTextEdit() {
        val activeId = _uiState.value.inlineEditingTextId ?: return
        val target = _uiState.value.annotations.firstOrNull { it.id == activeId } as? PdfEditAnnotation.FreeText
        if (target != null && target.text.isBlank()) {
            val cleaned = _uiState.value.annotations.filterNot { it.id == activeId }
            _uiState.update {
                it.copy(
                    annotations = cleaned,
                    selectedAnnotationId = if (it.selectedAnnotationId == activeId) null else it.selectedAnnotationId,
                    inlineEditingTextId = null
                )
            }
        } else {
            _uiState.update { it.copy(inlineEditingTextId = null) }
        }
    }

private suspend fun extractCombinedImageAndGraphicBlocks(
        draftPath: String,
        pageIndex: Int,
        textBlocks: List<ExistingPdfTextBlock>
    ): List<ExistingPdfImageBlock> {
        val rawNativeImgs = existingTextEngine.extractImageBlocks(draftPath, pageIndex, activePassword).getOrDefault(emptyList())
        val nativeImgs = if (textBlocks.isEmpty()) {
            rawNativeImgs.filterNot { ((it.rightNorm - it.leftNorm) * (it.bottomNorm - it.topNorm)) >= 0.85f }
        } else {
            rawNativeImgs
        }
        val rendered = existingTextEngine.renderPageBitmapForAnalysis(draftPath, pageIndex, maxSidePx = 1000, password = activePassword)
            ?: return nativeImgs
        val (bmp, _, _) = rendered
        return try {
            val textRects = textBlocks.map { floatArrayOf(it.leftNorm, it.topNorm, it.rightNorm, it.bottomNorm) }
            val existingRects = nativeImgs.map { floatArrayOf(it.leftNorm, it.topNorm, it.rightNorm, it.bottomNorm) }
            val cvObjs = graphicObjectDetector.detectGraphicObjects(bmp, pageIndex, textRects, existingRects)
            val mapped = cvObjs.map { obj ->
                ExistingPdfImageBlock(
                    id = obj.id,
                    pageIndex = obj.pageIndex,
                    leftNorm = obj.leftNorm,
                    topNorm = obj.topNorm,
                    rightNorm = obj.rightNorm,
                    bottomNorm = obj.bottomNorm,
                    label = obj.kindLabel
                )
            }
            nativeImgs + mapped
        } finally {
            runCatching { if (!bmp.isRecycled) bmp.recycle() }
        }
    }

    fun loadExistingTextBlocksForPage(pageIndex: Int) {
        val draftPath = workingDraftFile?.absolutePath ?: return
        viewModelScope.launch {
            val blocks = existingTextEngine.extractTextBlocks(draftPath, pageIndex, activePassword).getOrDefault(emptyList())
            val imgBlocks = extractCombinedImageAndGraphicBlocks(draftPath, pageIndex, blocks)
            _uiState.update { st ->
                st.copy(
                    pageTextBlocks = if (st.currentPage == pageIndex) blocks else st.pageTextBlocks,
                    pageTextBlocksByPage = st.pageTextBlocksByPage + (pageIndex to blocks),
                    pageImageBlocksByPage = st.pageImageBlocksByPage + (pageIndex to imgBlocks)
                )
            }
        }
    }


    fun resolveFontTypeface(family: String, isBold: Boolean, isItalic: Boolean): Typeface {
        return fontPackManager.resolveTypeface(family, isBold, isItalic)
    }

    /**
     * Adobe-style Scan-to-Editable-Text pipeline for the current page:
     * 1. Downloads free Google Fonts pack (Carlito, Tinos, Lato, Cousine, Hind) on demand if online.
     * 2. Reuses OcrResultCache or runs Tesseract EN+HI OCR on the current page.
     * 3. Runs OpenCV per-line style analysis (paper RGB, ink RGB, tight font size, Bold, Italic, Serif/Sans/Hindi).
     * 4. Highlights all editable scanned lines with emerald boxes ready for seamless Telea inpainting!
     */

    /**
     * Runs high-precision OCR & OpenCV style analysis STRICTLY inside the currently selected ImageStamp
     * (baking any user rotation first), ignoring native PDF text outside the image.
     */
    fun editScanTextOnSelectedImage() {
        if (_uiState.value.isBusyTool) return
        val sel = _uiState.value.selectedAnnotation as? PdfEditAnnotation.ImageStamp ?: run {
            makeScanTextEditableOnCurrentPage()
            return
        }
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusyTool = true,
                    busyMessage = if (fontPackManager.isPackReady()) {
                        "Scanning text inside selected image..."
                    } else {
                        "Downloading free fonts & scanning selected image..."
                    }
                )
            }
            if (!fontPackManager.isPackReady()) {
                runCatching { fontPackManager.ensureFontPackDownloaded() }
            }
            var langStatus = ocrEngine.checkLanguageAvailability()
            if (!langStatus.engAvailable) {
                _uiState.update { it.copy(busyMessage = "Downloading free offline OCR pack (one-time)...") }
                langStatus = ocrEngine.ensureLanguageDataAvailable(listOf("eng", "hin"))
            }
            if (!langStatus.engAvailable && !langStatus.hinAvailable) {
                _uiState.update {
                    it.copy(
                        isBusyTool = false,
                        errorMessage = "OCR language data missing. Check internet or import eng.traineddata in Tools -> OCR."
                    )
                }
                return@launch
            }

            // Decode selected image & bake rotation upright if user rotated it
            var activeImagePath = sel.imagePath
            var activeSel = sel
            val rawBmp = withContext(ioDispatcher) { runCatching { BitmapFactory.decodeFile(sel.imagePath) }.getOrNull() }
            if (rawBmp == null || rawBmp.width < 16 || rawBmp.height < 16) {
                _uiState.update { it.copy(isBusyTool = false, errorMessage = "Could not decode selected image.") }
                return@launch
            }

            val uprightBmp: Bitmap = if (sel.rotationDeg % 360f != 0f) {
                val m = AndroidMatrix().apply { postRotate(sel.rotationDeg) }
                val rot = Bitmap.createBitmap(rawBmp, 0, 0, rawBmp.width, rawBmp.height, m, true)
                rawBmp.recycle()
                val rotFile = File(File(context.filesDir, "editor_images").apply { mkdirs() }, "upright_${System.currentTimeMillis()}.png")
                withContext(ioDispatcher) {
                    FileOutputStream(rotFile).use { fos -> rot.compress(Bitmap.CompressFormat.PNG, 95, fos) }
                }
                activeImagePath = rotFile.absolutePath
                activeSel = sel.copy(imagePath = activeImagePath, rotationDeg = 0f)
                val updatedAnnots = _uiState.value.annotations.map { if (it.id == sel.id) activeSel else it }
                commitAnnotationList(updatedAnnots)
                _uiState.update { st -> st.copy(imageBitmaps = st.imageBitmaps + (activeImagePath to rot.copy(Bitmap.Config.ARGB_8888, false))) }
                rot
            } else {
                rawBmp
            }

            try {
                // Determine exact PDF page point dimensions so fontSizePt matches PDF scale accurately
                val pageDims = existingTextEngine.renderPageBitmapForAnalysis(draft.absolutePath, activeSel.pageIndex, 600, activePassword)
                val pageWPt = pageDims?.second ?: 595f
                val pageHPt = pageDims?.third ?: 842f
                pageDims?.first?.let { runCatching { if (!it.isRecycled) it.recycle() } }

                val imgWPt = ((activeSel.rightNorm - activeSel.leftNorm).coerceAtLeast(0.05f)) * pageWPt
                val imgHPt = ((activeSel.bottomNorm - activeSel.topNorm).coerceAtLeast(0.05f)) * pageHPt

                // Inset 4px from outer border so card border lines never confuse Tesseract
                val inset = if (uprightBmp.width > 80 && uprightBmp.height > 80) 4 else 0
                val cropBmp = if (inset > 0) {
                    Bitmap.createBitmap(uprightBmp, inset, inset, uprightBmp.width - inset * 2, uprightBmp.height - inset * 2)
                } else {
                    uprightBmp
                }
                val cropW = cropBmp.width.toFloat().coerceAtLeast(1f)
                val cropH = cropBmp.height.toFloat().coerceAtLeast(1f)
                val fullW = uprightBmp.width.toFloat().coerceAtLeast(1f)
                val fullH = uprightBmp.height.toFloat().coerceAtLeast(1f)
                val words = try {
                    val rawWords = ocrEngine.recognizeScannedPageWords(cropBmp)
                    if (inset > 0) {
                        rawWords.map { w ->
                            w.copy(
                                leftNorm = ((w.leftNorm * cropW + inset) / fullW).coerceIn(0f, 1f),
                                topNorm = ((w.topNorm * cropH + inset) / fullH).coerceIn(0f, 1f),
                                rightNorm = ((w.rightNorm * cropW + inset) / fullW).coerceIn(0f, 1f),
                                bottomNorm = ((w.bottomNorm * cropH + inset) / fullH).coerceIn(0f, 1f)
                            )
                        }
                    } else rawWords
                } finally {
                    if (cropBmp !== uprightBmp) runCatching { cropBmp.recycle() }
                }

                // Filter out noise/garbage symbols (require >= 2 real letters/digits across line)
                val localBlocks = scannedTextStyleAnalyzer.analyzeScannedPage(
                    pageBitmap = uprightBmp,
                    pageIndex = activeSel.pageIndex,
                    pageWidthPt = imgWPt,
                    pageHeightPt = imgHPt,
                    ocrWords = words
                ).filter { blk ->
                    blk.text.count { ch -> ch.isLetterOrDigit() || ch in '\u0900'..'\u097F' } >= 2
                }

                if (localBlocks.isEmpty()) {
                    _uiState.update {
                        it.copy(
                            isBusyTool = false,
                            statusMessage = "No readable text found inside this image."
                        )
                    }
                    return@launch
                }

                // Map local image coordinates [0..1] into page normalized coordinates!
                val imgW = (activeSel.rightNorm - activeSel.leftNorm).coerceAtLeast(0.01f)
                val imgH = (activeSel.bottomNorm - activeSel.topNorm).coerceAtLeast(0.01f)
                val mappedBlocks = localBlocks.mapIndexed { idx, blk ->
                    blk.copy(
                        id = "imgscan_${activeSel.id}_$idx",
                        leftNorm = (activeSel.leftNorm + blk.leftNorm * imgW).coerceIn(0f, 0.98f),
                        topNorm = (activeSel.topNorm + blk.topNorm * imgH).coerceIn(0f, 0.98f),
                        rightNorm = (activeSel.leftNorm + blk.rightNorm * imgW).coerceIn(0.02f, 1f),
                        bottomNorm = (activeSel.topNorm + blk.bottomNorm * imgH).coerceIn(0.015f, 1f),
                        sourceImageStampId = activeSel.id,
                        localLeftNorm = blk.leftNorm,
                        localTopNorm = blk.topNorm,
                        localRightNorm = blk.rightNorm,
                        localBottomNorm = blk.bottomNorm
                    )
                }

                _uiState.update { st ->
                    st.copy(
                        isBusyTool = false,
                        isEditExistingTextMode = true,
                        selectedAnnotationId = null,
                        inlineEditingTextId = null,
                        activeTool = PdfAnnotationTool.PAN,
                        scannedTextBlocksByPage = st.scannedTextBlocksByPage + (activeSel.pageIndex to mappedBlocks),
                        statusMessage = "${mappedBlocks.size} editable text lines found in image — tap any green box"
                    )
                }
            } finally {
                runCatching { if (!uprightBmp.isRecycled) uprightBmp.recycle() }
            }
        }
    }

    fun makeScanTextEditableOnCurrentPage() {
        if (_uiState.value.isBusyTool) return
        val draft = workingDraftFile ?: return
        val pageIndex = _uiState.value.currentPage
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusyTool = true,
                    busyMessage = if (fontPackManager.isPackReady()) {
                        "Analyzing scanned text style & colors..."
                    } else {
                        "Downloading free document fonts & analyzing scan..."
                    }
                )
            }
            // Step 1: On-demand free Google Fonts pack (silently skips if offline or already cached)
            if (!fontPackManager.isPackReady()) {
                runCatching { fontPackManager.ensureFontPackDownloaded() }
            }

            // Step 2: Render crisp 2000px bitmap + exact PDF point dimensions
            val rendered = existingTextEngine.renderPageBitmapForAnalysis(
                pdfPath = draft.absolutePath,
                pageIndex = pageIndex,
                maxSidePx = 2000,
                password = activePassword
            )
            if (rendered == null) {
                _uiState.update { it.copy(isBusyTool = false, errorMessage = "Could not render page for scan text analysis.") }
                return@launch
            }
            val (pageBmp, pageWPt, pageHPt) = rendered
            try {
                // Step 3: Ensure offline OCR language pack is ready & run high-recall sparse scan OCR
                var langStatus = ocrEngine.checkLanguageAvailability()
                if (!langStatus.engAvailable) {
                    _uiState.update { it.copy(busyMessage = "Downloading free offline OCR pack (one-time)...") }
                    langStatus = ocrEngine.ensureLanguageDataAvailable(listOf("eng", "hin"))
                }
                if (!langStatus.engAvailable && !langStatus.hinAvailable) {
                    _uiState.update {
                        it.copy(
                            isBusyTool = false,
                            errorMessage = "OCR language data missing. Import eng.traineddata in Tools -> OCR first."
                        )
                    }
                    return@launch
                }
                _uiState.update { it.copy(busyMessage = "Running high-precision scan OCR on Page ${pageIndex + 1}...") }
                val nativeBlocksForFilter = existingTextEngine.extractTextBlocks(draft.absolutePath, pageIndex, activePassword).getOrDefault(emptyList())
                val nativeImgsForOcr = existingTextEngine.extractImageBlocks(draft.absolutePath, pageIndex, activePassword).getOrDefault(emptyList())
                // On mixed pages (native text + embedded photos), mask out embedded photos (< 60% page area)
                // so OCR doesn't hallucinate garbage text over photos; user can still tap any photo -> Edit Scan Text!
                val photoExcludeRegions = if (nativeBlocksForFilter.isNotEmpty()) {
                    nativeImgsForOcr
                        .filter { ((it.rightNorm - it.leftNorm) * (it.bottomNorm - it.topNorm)) < 0.60f }
                        .map { floatArrayOf(it.leftNorm, it.topNorm, it.rightNorm, it.bottomNorm) }
                } else {
                    emptyList()
                }
                val words: List<OcrWordBox> = ocrEngine.recognizeScannedPageWords(pageBmp, photoExcludeRegions)
                if (words.isNotEmpty()) {
                    ocrResultCache.savePage(draft.absolutePath, pageIndex, words)
                }

                if (words.isEmpty()) {
                    _uiState.update {
                        it.copy(
                            isBusyTool = false,
                            statusMessage = "No readable text found on Page ${pageIndex + 1}."
                        )
                    }
                    return@launch
                }

                // Step 4: OpenCV per-line ink/paper color, font size, Bold, Italic & font family analysis
                _uiState.update { it.copy(busyMessage = "Matching font, size, color & paper tone...") }
                val nativeBlocks = existingTextEngine.extractTextBlocks(draft.absolutePath, pageIndex, activePassword).getOrDefault(emptyList())
                val rawScanBlocks = scannedTextStyleAnalyzer.analyzeScannedPage(
                    pageBitmap = pageBmp,
                    pageIndex = pageIndex,
                    pageWidthPt = pageWPt,
                    pageHeightPt = pageHPt,
                    ocrWords = words
                )
                // Keep native PDF text as blue boxes and show emerald boxes strictly on scanned-image lines
                val scanBlocks = if (nativeBlocks.isEmpty()) {
                    rawScanBlocks
                } else {
                    rawScanBlocks.filter { sb ->
                        val cx = (sb.leftNorm + sb.rightNorm) * 0.5f
                        val cy = (sb.topNorm + sb.bottomNorm) * 0.5f
                        nativeBlocks.none { nb ->
                            cx in (nb.leftNorm - 0.01f)..(nb.rightNorm + 0.01f) &&
                                cy in (nb.topNorm - 0.01f)..(nb.bottomNorm + 0.01f)
                        }
                    }
                }

                _uiState.update { st ->
                    st.copy(
                        isBusyTool = false,
                        isEditExistingTextMode = true,
                        selectedAnnotationId = null,
                        inlineEditingTextId = null,
                        activeTool = PdfAnnotationTool.PAN,
                        scannedTextBlocksByPage = st.scannedTextBlocksByPage + (pageIndex to scanBlocks),
                        statusMessage = when {
                            scanBlocks.isNotEmpty() -> "${scanBlocks.size} scanned text lines ready — tap any green box to edit"
                            nativeBlocks.isNotEmpty() -> "This page already has editable native text — tap any blue box directly."
                            else -> "No editable text lines detected on Page ${pageIndex + 1}."
                        }
                    )
                }
            } finally {
                runCatching { if (!pageBmp.isRecycled) pageBmp.recycle() }
            }
        }
    }

    /**
     * Tapping an emerald scanned-text box:
     * 1. Runs OpenCV Photo.inpaint(INPAINT_TELEA) to seamlessly erase only the old ink pixels,
     *    preserving cream paper, lighting gradients, and grain.
     * 2. Stamps & bakes the seamless inpainted patch onto the working draft PDF.
     * 3. Spawns an inline editable FreeText layer at the exact coordinates with matched font,
     *    size, bold/italic, and sampled ink color!
     */
    fun convertScannedTextBlockToInlineLayer(block: ScannedEditableTextBlock) {
        if (_uiState.value.isBusyTool) return
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Inpainting paper background & matching font...") }
            // Case A: Scanned text came from a lifted ImageStamp -> inpaint DIRECTLY inside that ImageStamp PNG!
            val imgId = block.sourceImageStampId
            if (imgId != null) {
                val targetStamp = _uiState.value.annotations.firstOrNull { it.id == imgId } as? PdfEditAnnotation.ImageStamp
                if (targetStamp != null) {
                    val outDir = File(context.filesDir, "editor_images").apply { mkdirs() }
                    val updatedPng = File(outDir, "inpainted_img_${System.currentTimeMillis()}.png")
                    val ok = scannedTextStyleAnalyzer.inpaintRegionDirectlyInsideImage(
                        imageFile = File(targetStamp.imagePath),
                        localLeftNorm = block.localLeftNorm,
                        localTopNorm = block.localTopNorm,
                        localRightNorm = block.localRightNorm,
                        localBottomNorm = block.localBottomNorm,
                        paperColorArgb = block.paperColorArgb,
                        outputFile = updatedPng
                    )
                    if (ok && updatedPng.exists()) {
                        val updatedBmp = withContext(ioDispatcher) { runCatching { BitmapFactory.decodeFile(updatedPng.absolutePath) }.getOrNull() }
                        val layer = PdfEditAnnotation.FreeText(
                            pageIndex = block.pageIndex,
                            xNorm = block.leftNorm.coerceIn(0.005f, 0.94f),
                            yNorm = block.topNorm.coerceIn(0.005f, 0.95f),
                            widthNorm = (block.rightNorm - block.leftNorm + 0.03f).coerceIn(0.10f, 0.95f),
                            heightNorm = (block.bottomNorm - block.topNorm + 0.01f).coerceIn(0.02f, 0.35f),
                            text = block.text,
                            fontSizePt = block.estimatedFontPt.coerceIn(8f, 44f),
                            isBold = block.isBold,
                            isItalic = block.isItalic,
                            bgColorArgb = 0,
                            fontFamily = block.fontFamily,
                            colorArgb = block.inkColorArgb,
                            alignment = block.alignment
                        )
                        val updatedAnnots = _uiState.value.annotations.map { annot ->
                            if (annot.id == imgId && annot is PdfEditAnnotation.ImageStamp) {
                                annot.copy(imagePath = updatedPng.absolutePath)
                            } else annot
                        } + layer
                        commitAnnotationList(updatedAnnots)
                        _uiState.update { st ->
                            val remaining = st.scannedTextBlocksByPage[block.pageIndex].orEmpty().filterNot { it.id == block.id }
                            st.copy(
                                isBusyTool = false,
                                imageBitmaps = if (updatedBmp != null) st.imageBitmaps + (updatedPng.absolutePath to updatedBmp) else st.imageBitmaps,
                                selectedAnnotationId = layer.id,
                                inlineEditingTextId = layer.id,
                                activeTool = PdfAnnotationTool.PAN,
                                scannedTextBlocksByPage = st.scannedTextBlocksByPage + (block.pageIndex to remaining),
                                statusMessage = "Matched ${block.fontFamily} ${block.estimatedFontPt.toInt()}pt — type to edit"
                            )
                        }
                        return@launch
                    }
                }
            }
            val rendered = existingTextEngine.renderPageBitmapForAnalysis(
                pdfPath = draft.absolutePath,
                pageIndex = block.pageIndex,
                maxSidePx = 2000,
                password = activePassword
            )
            if (rendered == null) {
                _uiState.update { it.copy(isBusyTool = false, errorMessage = "Could not render page for inpainting.") }
                return@launch
            }
            val (pageBmp, _, _) = rendered
            val patchDir = File(context.cacheDir, "scan_inpaint_patches").apply { mkdirs() }
            val preScanBackup = withContext(ioDispatcher) { snapshotDraftForUndo() }
            val patchPng = File(patchDir, "patch_${System.currentTimeMillis()}.png")
            val tmpPdf = File(context.cacheDir, "inpaint_draft_${System.currentTimeMillis()}.pdf")
            try {
                val inpainted = scannedTextStyleAnalyzer.createInpaintedPatchPng(
                    pageBitmap = pageBmp,
                    block = block,
                    outputPngFile = patchPng
                )
                if (!inpainted) {
                    _uiState.update { it.copy(isBusyTool = false, errorMessage = "Failed to generate inpainted background patch.") }
                    return@launch
                }
                val padX = 8f / pageBmp.width.coerceAtLeast(1).toFloat()
                val padY = 8f / pageBmp.height.coerceAtLeast(1).toFloat()
                val stampRes = existingTextEngine.stampInpaintedPatchOntoDraft(
                    sourcePath = draft.absolutePath,
                    outputPath = tmpPdf.absolutePath,
                    pageIndex = block.pageIndex,
                    leftNorm = (block.leftNorm - padX).coerceAtLeast(0f),
                    topNorm = (block.topNorm - padY).coerceAtLeast(0f),
                    rightNorm = (block.rightNorm + padX).coerceAtMost(1f),
                    bottomNorm = (block.bottomNorm + padY).coerceAtMost(1f),
                    patchPngPath = patchPng.absolutePath,
                    password = activePassword
                )
                if (stampRes.isSuccess && tmpPdf.exists()) {
                    withContext(ioDispatcher) {
                        tmpPdf.copyTo(draft, overwrite = true)
                        tmpPdf.delete()
                    }
                    val layer = PdfEditAnnotation.FreeText(
                        pageIndex = block.pageIndex,
                        xNorm = block.leftNorm.coerceIn(0.005f, 0.92f),
                        yNorm = block.topNorm.coerceIn(0.005f, 0.95f),
                        widthNorm = (block.rightNorm - block.leftNorm + 0.04f).coerceIn(0.16f, 0.95f),
                        heightNorm = (block.bottomNorm - block.topNorm + 0.01f).coerceIn(0.03f, 0.35f),
                        text = block.text,
                        fontSizePt = block.estimatedFontPt.coerceIn(8.5f, 40f),
                        isBold = block.isBold,
                        isItalic = block.isItalic,
                        bgColorArgb = 0, // Transparent — OpenCV already inpainted exact paper grain!
                        fontFamily = block.fontFamily,
                        colorArgb = block.inkColorArgb,
                        alignment = block.alignment
                    )
                    commitAnnotationList(_uiState.value.annotations + layer, draftBackupPath = preScanBackup)
                    _uiState.update { st ->
                        val remaining = st.scannedTextBlocksByPage[block.pageIndex].orEmpty().filterNot { it.id == block.id }
                        st.copy(
                            isBusyTool = false,
                            selectedAnnotationId = layer.id,
                            inlineEditingTextId = layer.id,
                            activeTool = PdfAnnotationTool.PAN,
                            draftRevision = st.draftRevision + 1,
                            workingDraftPath = draft.absolutePath,
                            scannedTextBlocksByPage = st.scannedTextBlocksByPage + (block.pageIndex to remaining),
                            statusMessage = "Matched ${block.fontFamily} ${block.estimatedFontPt.toInt()}pt — type to edit"
                        )
                    }
                } else {
                    runCatching { tmpPdf.delete() }
                    _uiState.update {
                        it.copy(
                            isBusyTool = false,
                            errorMessage = stampRes.exceptionOrNull()?.localizedMessage ?: "Could not apply inpainted patch."
                        )
                    }
                }
            } finally {
                runCatching { if (!pageBmp.isRecycled) pageBmp.recycle() }
                runCatching { patchPng.delete() }
            }
        }
    }

    fun convertExistingImageBlockToLayer(block: ExistingPdfImageBlock) {
        if (_uiState.value.isBusyTool) return
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Selecting embedded PDF image...") }
            val imgDir = File(context.filesDir, "editor_images").apply { mkdirs() }
            val preImgBackup = withContext(ioDispatcher) { snapshotDraftForUndo() }
            val outPng = File(imgDir, "lifted_img_${System.currentTimeMillis()}.png")
            val tmpPdf = File(context.cacheDir, "lift_img_${System.currentTimeMillis()}.pdf")
            val res = existingTextEngine.liftImageBlockToPngAndStrip(
                sourcePath = draft.absolutePath,
                outputPdfPath = tmpPdf.absolutePath,
                outputPngPath = outPng.absolutePath,
                block = block,
                password = activePassword
            )
            if (res.isSuccess && tmpPdf.exists() && outPng.exists()) {
                withContext(ioDispatcher) { tmpPdf.copyTo(draft, overwrite = true); tmpPdf.delete() }
                val bmp = withContext(ioDispatcher) { runCatching { BitmapFactory.decodeFile(outPng.absolutePath) }.getOrNull() }
                val imgLayer = PdfEditAnnotation.ImageStamp(
                    pageIndex = block.pageIndex,
                    imagePath = outPng.absolutePath,
                    leftNorm = block.leftNorm,
                    topNorm = block.topNorm,
                    rightNorm = block.rightNorm,
                    bottomNorm = block.bottomNorm
                )
                commitAnnotationList(_uiState.value.annotations + imgLayer, draftBackupPath = preImgBackup)
                val curTexts = _uiState.value.pageTextBlocksByPage[block.pageIndex].orEmpty()
                val updatedImgs = extractCombinedImageAndGraphicBlocks(draft.absolutePath, block.pageIndex, curTexts)
                _uiState.update { st ->
                    st.copy(
                        isBusyTool = false,
                        imageBitmaps = if (bmp != null) st.imageBitmaps + (outPng.absolutePath to bmp) else st.imageBitmaps,
                        selectedAnnotationId = imgLayer.id,
                        activeTool = PdfAnnotationTool.PAN,
                        draftRevision = st.draftRevision + 1,
                        workingDraftPath = draft.absolutePath,
                        pageImageBlocksByPage = st.pageImageBlocksByPage + (block.pageIndex to updatedImgs),
                        statusMessage = "${block.label} selected — drag to move, resize, rotate, replace or delete"
                    )
                }
            } else {
                runCatching { tmpPdf.delete() }
                runCatching { outPng.delete() }
                _uiState.update {
                    it.copy(
                        isBusyTool = false,
                        errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Could not select embedded image."
                    )
                }
            }
        }
    }

    /**
     * Adobe/Foxit-style direct existing PDF text editing:
     * White-redacts the original PDF paragraph in the working draft and immediately spawns
     * an editable, movable, resizable FreeText layer at the exact same coordinates with inline typing!
     */
    fun convertExistingTextBlockToInlineLayer(block: ExistingPdfTextBlock) {
        if (_uiState.value.isBusyTool) return
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Preparing PDF text for editing...") }
            val preEditBackup = withContext(ioDispatcher) { snapshotDraftForUndo() }
            // If MuPDF Java did not expose native font metadata on TextChar, visually analyze the rendered
            // PDF pixels BEFORE redacting so Bold, Italic, Serif/Sans/Hindi, exact Color & Size are preserved!
            var matchedFamily = block.fontFamily
            var matchedBold = block.isBold
            var matchedItalic = block.isItalic
            var matchedFontPt = block.estimatedFontPt.coerceIn(7f, 48f)
            var matchedColor = block.colorArgb
            if (!block.hasNativeFontMetadata) {
                val rendered = existingTextEngine.renderPageBitmapForAnalysis(draft.absolutePath, block.pageIndex, 1600, activePassword)
                if (rendered != null) {
                    val (bmp, _, pageHPt) = rendered
                    try {
                        val visual = scannedTextStyleAnalyzer.detectStyleForRect(
                            pageBitmap = bmp,
                            leftNorm = block.leftNorm,
                            topNorm = block.topNorm,
                            rightNorm = block.rightNorm,
                            bottomNorm = block.bottomNorm,
                            text = block.text,
                            pageHeightPt = pageHPt
                        )
                        if (visual != null) {
                            matchedFamily = visual.fontFamily
                            matchedBold = visual.isBold
                            matchedItalic = visual.isItalic
                            matchedFontPt = visual.fontPt.coerceIn(7f, 48f)
                            if (matchedColor == 0xFF111827.toInt()) {
                                matchedColor = visual.inkColorArgb
                            }
                        }
                    } finally {
                        runCatching { if (!bmp.isRecycled) bmp.recycle() }
                    }
                }
            }
            val tmp = File(context.cacheDir, "editblk_${System.currentTimeMillis()}.pdf")
            val res = existingTextEngine.replaceExistingTextBlock(
                sourcePath = draft.absolutePath,
                outputPath = tmp.absolutePath,
                originalBlock = block,
                newText = "",
                targetLeftNorm = block.leftNorm,
                targetTopNorm = block.topNorm,
                targetRightNorm = block.rightNorm,
                targetBottomNorm = block.bottomNorm,
                fontFamily = block.fontFamily,
                fontSizePt = block.estimatedFontPt.coerceIn(7f, 48f),
                isBold = block.isBold,
                isItalic = block.isItalic,
                colorArgb = block.colorArgb,
                alignment = 0,
                password = activePassword
            )
            if (res.isSuccess && tmp.exists()) {
                withContext(ioDispatcher) { tmp.copyTo(draft, overwrite = true); tmp.delete() }
                val blockH = (block.bottomNorm - block.topNorm).coerceAtLeast(0.014f)
                val layer = PdfEditAnnotation.FreeText(
                    pageIndex = block.pageIndex,
                    xNorm = block.leftNorm.coerceIn(0.005f, 0.94f),
                    yNorm = block.topNorm.coerceIn(0.005f, 0.95f),
                    widthNorm = (block.rightNorm - block.leftNorm + 0.02f).coerceIn(0.08f, 0.95f),
                    heightNorm = blockH.coerceIn(0.016f, 0.45f),
                    text = block.text,
                    fontSizePt = matchedFontPt,
                    isBold = matchedBold,
                    isItalic = matchedItalic,
                    fontFamily = matchedFamily,
                    colorArgb = matchedColor,
                    rotationDeg = block.rotationDeg
                )
                commitAnnotationList(_uiState.value.annotations + layer, draftBackupPath = preEditBackup)
                val updatedBlocks = existingTextEngine.extractTextBlocks(draft.absolutePath, block.pageIndex, activePassword).getOrDefault(emptyList())
                val updatedImgs = extractCombinedImageAndGraphicBlocks(draft.absolutePath, block.pageIndex, updatedBlocks)
                _uiState.update { st ->
                    st.copy(
                        isBusyTool = false,
                        selectedAnnotationId = layer.id,
                        inlineEditingTextId = layer.id,
                        isEditExistingTextMode = (st.activeCategory == EditorCategory.EDIT),
                        activeTool = PdfAnnotationTool.PAN,
                        draftRevision = st.draftRevision + 1,
                        workingDraftPath = draft.absolutePath,
                        pageTextBlocksByPage = st.pageTextBlocksByPage + (block.pageIndex to updatedBlocks),
                        pageImageBlocksByPage = st.pageImageBlocksByPage + (block.pageIndex to updatedImgs),
                        statusMessage = "Editing PDF text directly — drag to move or type inline"
                    )
                }
            } else {
                runCatching { tmp.delete() }
                _uiState.update {
                    it.copy(
                        isBusyTool = false,
                        errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Could not open text block for editing."
                    )
                }
            }
        }
    }

    fun selectPenType(type: EditorPenType) {
        _uiState.update { it.copy(activePenType = type, activeTool = PdfAnnotationTool.PEN, isEditExistingTextMode = false) }
    }

    fun replaceSelectedImageFromUri(imageUri: Uri) {
        val sel = _uiState.value.selectedAnnotation as? PdfEditAnnotation.ImageStamp ?: return
        viewModelScope.launch {
            val pair = withContext(ioDispatcher) {
                runCatching {
                    val imgDir = File(context.filesDir, "editor_images").apply { mkdirs() }
                    val dest = File(imgDir, "img_rep_${System.currentTimeMillis()}.png")
                    context.contentResolver.openInputStream(imageUri)?.use { input ->
                        val decoded = BitmapFactory.decodeStream(input) ?: return@runCatching null
                        try {
                            FileOutputStream(dest).use { out -> decoded.compress(Bitmap.CompressFormat.PNG, 95, out) }
                        } finally {
                            decoded.recycle()
                        }
                    } ?: return@runCatching null
                    val preview = decodeCropPreviewBitmap(dest.absolutePath) ?: return@runCatching null
                    dest.absolutePath to preview
                }.getOrNull()
            } ?: run {
                _uiState.update { it.copy(errorMessage = "Could not load replacement image.") }
                return@launch
            }
            _uiState.update {
                it.copy(
                    pendingImageCrop = PendingImageCrop(
                        sourceFilePath = pair.first,
                        previewBitmap = pair.second,
                        target = ImageCropTarget.REPLACE_SELECTED,
                        targetAnnotationId = sel.id
                    )
                )
            }
        }
    }

    /**
     * Converts finger-drawn signature strokes into a crisp transparent PNG ImageStamp layer
     * so the user can move, resize, rotate, adjust opacity, or Apply to All Pages freely!
     */
    fun saveDrawnSignatureAsLayer(strokes: List<List<PdfNormPoint>>, colorArgb: Int) {
        if (strokes.isEmpty()) return
        saveReusableSignature(strokes)
        viewModelScope.launch {
            val savedPath = withContext(ioDispatcher) {
                runCatching {
                    val w = 720
                    val h = 280
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val canvas = android.graphics.Canvas(bmp)
                    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = colorArgb
                        style = android.graphics.Paint.Style.STROKE
                        strokeWidth = 9f
                        strokeCap = android.graphics.Paint.Cap.ROUND
                        strokeJoin = android.graphics.Paint.Join.ROUND
                    }
                    strokes.forEach { stroke ->
                        if (stroke.size >= 2) {
                            val path = android.graphics.Path()
                            path.moveTo(stroke.first().x * w, stroke.first().y * h)
                            for (i in 1 until stroke.size) {
                                path.lineTo(stroke[i].x * w, stroke[i].y * h)
                            }
                            canvas.drawPath(path, paint)
                        }
                    }
                    val dir = File(context.filesDir, "editor_images").apply { mkdirs() }
                    val dest = File(dir, "drawn_sig_${System.currentTimeMillis()}.png")
                    FileOutputStream(dest).use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
                    bmp.recycle()
                    dest.absolutePath
                }.getOrNull()
            } ?: return@launch

            val loadedBmp = withContext(ioDispatcher) { runCatching { BitmapFactory.decodeFile(savedPath) }.getOrNull() }
            if (loadedBmp != null) {
                _uiState.update { it.copy(imageBitmaps = it.imageBitmaps + (savedPath to loadedBmp)) }
            }
            val sigLayer = PdfEditAnnotation.ImageStamp(
                pageIndex = _uiState.value.currentPage,
                imagePath = savedPath,
                leftNorm = 0.25f,
                topNorm = 0.72f,
                rightNorm = 0.75f,
                bottomNorm = 0.86f
            )
            commitAnnotationList(_uiState.value.annotations + sigLayer)
            _uiState.update {
                it.copy(
                    showSignaturePad = false,
                    selectedAnnotationId = sigLayer.id,
                    activeTool = PdfAnnotationTool.PAN,
                    statusMessage = "Signature placed — drag to move, resize, or Apply to All Pages"
                )
            }
        }
    }

    /**
     * Imports a signature photo/PNG from gallery, cleans bright white background to transparent,
     * and places it as a movable, resizable ImageStamp layer.
     */
    fun importSignatureImageFromUri(imageUri: Uri) {
        viewModelScope.launch {
            val savedPath = withContext(ioDispatcher) {
                runCatching {
                    val dir = File(context.filesDir, "editor_images").apply { mkdirs() }
                    val dest = File(dir, "imported_sig_${System.currentTimeMillis()}.png")
                    context.contentResolver.openInputStream(imageUri)?.use { input ->
                        val raw = BitmapFactory.decodeStream(input) ?: return@runCatching null
                        val maxSide = 900
                        val scale = minOf(1f, maxSide.toFloat() / maxOf(raw.width, raw.height).coerceAtLeast(1))
                        val scaled = if (scale < 1f) {
                            Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt().coerceAtLeast(1), (raw.height * scale).toInt().coerceAtLeast(1), true)
                        } else raw.copy(Bitmap.Config.ARGB_8888, true)
                        if (scaled !== raw) raw.recycle()
                        val argb = scaled.copy(Bitmap.Config.ARGB_8888, true)
                        if (argb !== scaled) scaled.recycle()
                        val pixels = IntArray(argb.width * argb.height)
                        argb.getPixels(pixels, 0, argb.width, 0, 0, argb.width, argb.height)
                        for (i in pixels.indices) {
                            val c = pixels[i]
                            val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
                            if (r > 232 && g > 232 && b > 232) {
                                pixels[i] = Color.TRANSPARENT
                            }
                        }
                        argb.setPixels(pixels, 0, argb.width, 0, 0, argb.width, argb.height)
                        FileOutputStream(dest).use { out -> argb.compress(Bitmap.CompressFormat.PNG, 100, out) }
                        argb.recycle()
                    } ?: return@runCatching null
                    dest.absolutePath
                }.getOrNull()
            } ?: run {
                _uiState.update { it.copy(errorMessage = "Could not import signature image.") }
                return@launch
            }
            val loadedBmp = withContext(ioDispatcher) { runCatching { BitmapFactory.decodeFile(savedPath) }.getOrNull() }
            if (loadedBmp != null) {
                _uiState.update { it.copy(imageBitmaps = it.imageBitmaps + (savedPath to loadedBmp)) }
            }
            val sigLayer = PdfEditAnnotation.ImageStamp(
                pageIndex = _uiState.value.currentPage,
                imagePath = savedPath,
                leftNorm = 0.25f,
                topNorm = 0.72f,
                rightNorm = 0.75f,
                bottomNorm = 0.86f
            )
            commitAnnotationList(_uiState.value.annotations + sigLayer)
            _uiState.update {
                it.copy(
                    showSignaturePad = false,
                    selectedAnnotationId = sigLayer.id,
                    activeTool = PdfAnnotationTool.PAN,
                    statusMessage = "Signature imported — drag to move or Apply to All Pages"
                )
            }
        }
    }

    fun bringSelectedLayerToFront() {
        val selId = _uiState.value.selectedAnnotationId ?: return
        val list = _uiState.value.annotations
        val idx = list.indexOfFirst { it.id == selId }
        if (idx < 0 || idx == list.lastIndex) {
            _uiState.update { it.copy(statusMessage = "Already on top") }
            return
        }
        val item = list[idx]
        val reordered = list.toMutableList().apply {
            removeAt(idx)
            add(item)
        }
        commitAnnotationList(reordered)
        _uiState.update { it.copy(statusMessage = "Brought layer to front") }
    }

    fun sendSelectedLayerToBack() {
        val selId = _uiState.value.selectedAnnotationId ?: return
        val list = _uiState.value.annotations
        val idx = list.indexOfFirst { it.id == selId }
        if (idx <= 0) {
            _uiState.update { it.copy(statusMessage = "Already at back") }
            return
        }
        val item = list[idx]
        val reordered = list.toMutableList().apply {
            removeAt(idx)
            add(0, item)
        }
        commitAnnotationList(reordered)
        _uiState.update { it.copy(statusMessage = "Sent layer to back") }
    }

    fun selectNextOverlappingLayer() {
        val st = _uiState.value
        val sel = st.selectedAnnotation ?: return
        fun boundsOf(a: PdfEditAnnotation): List<Float>? = when (a) {
            is PdfEditAnnotation.ImageStamp -> listOf(a.leftNorm, a.topNorm, a.rightNorm, a.bottomNorm)
            is PdfEditAnnotation.Hyperlink -> listOf(a.leftNorm, a.topNorm, a.rightNorm, a.bottomNorm)
            is PdfEditAnnotation.FreeText -> listOf(
                a.xNorm,
                a.yNorm,
                (a.xNorm + a.widthNorm).coerceAtMost(1f),
                (a.yNorm + a.heightNorm.coerceAtLeast(0.04f)).coerceAtMost(1f)
            )
            else -> null
        }
        val selBox = boundsOf(sel) ?: return
        val overlapping = st.annotations.filter { cand ->
            if (cand.pageIndex != sel.pageIndex) return@filter false
            val cb = boundsOf(cand) ?: return@filter false
            cb[0] < selBox[2] && cb[2] > selBox[0] && cb[1] < selBox[3] && cb[3] > selBox[1]
        }
        if (overlapping.size <= 1) {
            _uiState.update { it.copy(statusMessage = "No overlapping layer behind this item") }
            return
        }
        // Cycle backwards through Z-order (top -> below -> bottom -> top)
        val curIdx = overlapping.indexOfFirst { it.id == sel.id }.coerceAtLeast(0)
        val nextIdx = (curIdx - 1 + overlapping.size) % overlapping.size
        val nextLayer = overlapping[nextIdx]
        _uiState.update {
            it.copy(
                selectedAnnotationId = nextLayer.id,
                inlineEditingTextId = null,
                statusMessage = "Selected layer ${nextIdx + 1} of ${overlapping.size}"
            )
        }
    }

    fun fitSelectedImageToWidth() {
        updateSelectedAnnotation { annot ->
            if (annot is PdfEditAnnotation.ImageStamp) {
                val curW = (annot.rightNorm - annot.leftNorm).coerceAtLeast(0.05f)
                val curH = (annot.bottomNorm - annot.topNorm).coerceAtLeast(0.05f)
                val newW = 0.88f
                val newH = (curH * (newW / curW)).coerceIn(0.08f, 0.85f)
                val cy = ((annot.topNorm + annot.bottomNorm) / 2f).coerceIn(newH / 2f, 1f - newH / 2f)
                annot.copy(leftNorm = 0.06f, rightNorm = 0.94f, topNorm = cy - newH / 2f, bottomNorm = cy + newH / 2f)
            } else annot
        }
    }

    fun applySelectedImageToAllPages() {
        val sel = _uiState.value.selectedAnnotation as? PdfEditAnnotation.ImageStamp ?: return
        val total = _uiState.value.pageCount
        if (total <= 1) {
            _uiState.update { it.copy(statusMessage = "Applied on Page 1") }
            return
        }
        val clones = (0 until total)
            .filter { it != sel.pageIndex }
            .map { pIdx -> sel.copy(id = UUID.randomUUID().toString(), pageIndex = pIdx) }
        commitAnnotationList(_uiState.value.annotations + clones)
        _uiState.update { it.copy(statusMessage = "Applied cleanly to all $total pages!") }
    }

    fun updateStickyNoteText(noteId: String, newText: String) {
        val clean = newText.trim()
        if (clean.isEmpty()) {
            deleteAnnotationById(noteId)
            return
        }
        val updated = _uiState.value.annotations.map { annot ->
            if (annot.id == noteId && annot is PdfEditAnnotation.StickyNote) annot.copy(text = clean) else annot
        }
        commitAnnotationList(updated)
        _uiState.update { it.copy(activeStickyNote = null, statusMessage = "Note updated") }
    }

    fun pickWatermarkImageFromUri(imageUri: Uri) {
        viewModelScope.launch {
            val savedPath = withContext(ioDispatcher) {
                runCatching {
                    val dir = File(context.filesDir, "editor_images").apply { mkdirs() }
                    val dest = File(dir, "wm_img_${System.currentTimeMillis()}.png")
                    context.contentResolver.openInputStream(imageUri)?.use { input ->
                        val bmp = BitmapFactory.decodeStream(input) ?: return@runCatching null
                        try {
                            FileOutputStream(dest).use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 95, out) }
                        } finally {
                            bmp.recycle()
                        }
                    } ?: return@runCatching null
                    dest.absolutePath
                }.getOrNull()
            }
            if (savedPath != null) {
                _uiState.update { it.copy(watermarkImagePath = savedPath, statusMessage = "Watermark image selected") }
            }
        }
    }

    private fun parseTargetPages(scopeMode: Int, customRange: String, currentPage: Int, totalPages: Int): Set<Int>? {
        return when (scopeMode) {
            1 -> setOf(currentPage.coerceIn(0, (totalPages - 1).coerceAtLeast(0)))
            2 -> {
                val parsed = mutableSetOf<Int>()
                customRange.split(",").forEach { part ->
                    val seg = part.trim()
                    if (seg.contains("-")) {
                        val bounds = seg.split("-")
                        val a = bounds.getOrNull(0)?.trim()?.toIntOrNull()
                        val b = bounds.getOrNull(1)?.trim()?.toIntOrNull()
                        if (a != null && b != null) {
                            for (p in minOf(a, b)..maxOf(a, b)) {
                                if (p in 1..totalPages) parsed.add(p - 1)
                            }
                        }
                    } else {
                        val p = seg.toIntOrNull()
                        if (p != null && p in 1..totalPages) parsed.add(p - 1)
                    }
                }
                parsed.ifEmpty { null }
            }
            else -> null
        }
    }

    fun applyAdvancedWatermarkInPlace(
        text: String,
        colorArgb: Int,
        alphaPct: Int,
        fontScale: Float,
        fontFamily: String,
        scopeMode: Int,
        customRange: String
    ) {
        if (_uiState.value.isBusyTool) return
        val draft = workingDraftFile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Applying watermark...", showWatermarkDialog = false) }
            val hadPostWmEdits = _uiState.value.annotations.isNotEmpty() ||
                (watermarkDraftRevision >= 0 && _uiState.value.draftRevision > watermarkDraftRevision)
            flushPendingAnnotationsIntoDraft()
            if (hadPostWmEdits) {
                preWatermarkBackupFile = null
            }
            val backup = preWatermarkBackupFile ?: File(context.cacheDir, "pre_wm_${System.currentTimeMillis()}.pdf").also {
                withContext(ioDispatcher) { draft.copyTo(it, overwrite = true) }
                preWatermarkBackupFile = it
            }
            val sourceForWm = if (backup.exists()) backup.absolutePath else draft.absolutePath
            val tmp = File(context.cacheDir, "wm_out_${System.currentTimeMillis()}.pdf")
            val targetPages = parseTargetPages(scopeMode, customRange, _uiState.value.currentPage, _uiState.value.pageCount)
            val res = toolsEngine.addTextWatermark(
                sourcePath = sourceForWm,
                watermarkText = text,
                colorArgb = colorArgb,
                alphaPercent = alphaPct,
                outputPath = tmp.absolutePath,
                password = activePassword,
                targetPages = targetPages,
                fontScale = fontScale,
                fontFamily = fontFamily
            )
            if (res.isSuccess && tmp.exists()) {
                withContext(ioDispatcher) { tmp.copyTo(draft, overwrite = true); tmp.delete() }
                _uiState.update { it.copy(hasActiveWatermark = true) }
                reloadWorkingDraftAndSyncRecent(_uiState.value.currentPage, "Watermark applied")
                watermarkDraftRevision = _uiState.value.draftRevision
            } else {
                runCatching { tmp.delete() }
                _uiState.update { it.copy(isBusyTool = false, errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Watermark failed.") }
            }
        }
    }

    fun applyImageWatermarkInPlace(
        alphaPct: Int,
        scaleFraction: Float,
        scopeMode: Int,
        customRange: String
    ) {
        if (_uiState.value.isBusyTool) return
        val draft = workingDraftFile ?: return
        val imgPath = _uiState.value.watermarkImagePath ?: run {
            _uiState.update { it.copy(errorMessage = "Choose a PNG/image first.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Applying image watermark...", showWatermarkDialog = false) }
            val hadPostWmEdits = _uiState.value.annotations.isNotEmpty() ||
                (watermarkDraftRevision >= 0 && _uiState.value.draftRevision > watermarkDraftRevision)
            flushPendingAnnotationsIntoDraft()
            if (hadPostWmEdits) {
                preWatermarkBackupFile = null
            }
            val backup = preWatermarkBackupFile ?: File(context.cacheDir, "pre_wm_${System.currentTimeMillis()}.pdf").also {
                withContext(ioDispatcher) { draft.copyTo(it, overwrite = true) }
                preWatermarkBackupFile = it
            }
            val sourceForWm = if (backup.exists()) backup.absolutePath else draft.absolutePath
            val tmp = File(context.cacheDir, "wm_img_out_${System.currentTimeMillis()}.pdf")
            val targetPages = parseTargetPages(scopeMode, customRange, _uiState.value.currentPage, _uiState.value.pageCount)
            val res = toolsEngine.addImageWatermark(
                sourcePath = sourceForWm,
                imagePath = imgPath,
                alphaPercent = alphaPct,
                scaleFraction = scaleFraction,
                outputPath = tmp.absolutePath,
                password = activePassword,
                targetPages = targetPages
            )
            if (res.isSuccess && tmp.exists()) {
                withContext(ioDispatcher) { tmp.copyTo(draft, overwrite = true); tmp.delete() }
                _uiState.update { it.copy(hasActiveWatermark = true) }
                reloadWorkingDraftAndSyncRecent(_uiState.value.currentPage, "Image watermark applied")
                watermarkDraftRevision = _uiState.value.draftRevision
            } else {
                runCatching { tmp.delete() }
                _uiState.update { it.copy(isBusyTool = false, errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Image watermark failed.") }
            }
        }
    }

    fun removeWatermarkInPlace() {
        if (_uiState.value.isBusyTool) return
        val draft = workingDraftFile ?: return
        val backup = preWatermarkBackupFile ?: return
        if (!backup.exists()) return
        if (_uiState.value.annotations.isNotEmpty() || (watermarkDraftRevision >= 0 && _uiState.value.draftRevision > watermarkDraftRevision)) {
            _uiState.update {
                it.copy(
                    showWatermarkDialog = false,
                    statusMessage = "Edits were made after adding watermark — delete watermark skipped to protect your edits."
                )
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, busyMessage = "Removing watermark...", showWatermarkDialog = false) }
            withContext(ioDispatcher) { backup.copyTo(draft, overwrite = true) }
            preWatermarkBackupFile = null
            watermarkDraftRevision = -1
            _uiState.update { it.copy(hasActiveWatermark = false) }
            reloadWorkingDraftAndSyncRecent(_uiState.value.currentPage, "Watermark deleted cleanly")
        }
    }

    override fun onCleared() {
        clearOrganizerThumbs()
        _uiState.value.imageBitmaps.values.forEach { bmp ->
            runCatching { if (!bmp.isRecycled) bmp.recycle() }
        }
        _uiState.value.mergeQueue.forEach { item ->
            item.thumbnail?.let { bmp -> runCatching { if (!bmp.isRecycled) bmp.recycle() } }
        }
        undoStack.forEach { it.draftBackupPath?.let { p -> runCatching { File(p).delete() } } }
        redoStack.forEach { it.draftBackupPath?.let { p -> runCatching { File(p).delete() } } }
        undoStack.clear()
        redoStack.clear()
        preWatermarkBackupFile?.let { runCatching { it.delete() } }
        preWatermarkBackupFile = null
        runCatching { File(context.cacheDir, "undo_drafts").deleteRecursively() }
        runCatching { File(context.cacheDir, "merge_queue").deleteRecursively() }
        runCatching { File(context.cacheDir, "org_replace").deleteRecursively() }
        closeHandle()
        super.onCleared()
    }
}
