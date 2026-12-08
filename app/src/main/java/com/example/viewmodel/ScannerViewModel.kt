package com.example.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppDatabase
import com.example.data.DocumentRepository
import com.example.data.DocumentWithPages
import com.example.data.LocalFileStorage
import com.example.data.PdfExporter
import com.example.data.ScannedPageEntity
import com.example.vision.CaptureMode
import com.example.vision.CleanupStroke
import com.example.vision.ColorFilterMode
import com.example.vision.DocumentCategory
import com.example.vision.DocumentQuad
import com.example.vision.PageAdjustments
import com.example.vision.PageSizePreset
import com.example.vision.PdfExportQuality
import com.example.vision.PdfPageLayout
import com.example.vision.QuadDetectionResult
import com.example.vision.QuadTemporalSmoother
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

sealed interface StudioRoute {
    data object Library : StudioRoute
    data class Camera(
        val targetDocumentId: Long? = null,
        val initialMode: CaptureMode = CaptureMode.DOCUMENT
    ) : StudioRoute

    data class CropStudio(
        val documentId: Long,
        val pageId: Long,
        val isCopyCrop: Boolean = false
    ) : StudioRoute

    data class DocumentStudio(
        val documentId: Long,
        val initialPageIndex: Int = 0
    ) : StudioRoute

    data class SmudgeEraser(
        val documentId: Long,
        val pageId: Long
    ) : StudioRoute

    data class PdfExport(
        val documentId: Long
    ) : StudioRoute
}

enum class FlashSetting(val label: String) {
    AUTO("Auto"),
    ON("On"),
    OFF("Off"),
    TORCH("Torch")
}

data class LiveCameraUiState(
    val captureMode: CaptureMode = CaptureMode.DOCUMENT,
    val autoCaptureEnabled: Boolean = true,
    val flashSetting: FlashSetting = FlashSetting.AUTO,
    val detectedQuad: DocumentQuad? = null,
    val confidence: Float = 0f,
    val stabilityProgress: Float = 0f,
    val detectedPageSize: PageSizePreset = PageSizePreset.AUTO,
    val activeDocumentId: Long? = null,
    val sessionPageCount: Int = 0,
    val lastCapturedThumbnailPath: String? = null,
    val idCardFrontFilePath: String? = null,
    val isCapturing: Boolean = false,
    val bookSplitRatio: Float = 0.5f
)

data class StudioGlobalState(
    val isProcessing: Boolean = false,
    val processingLabel: String = "",
    val toastMessage: String? = null,
    val lastExportedPdfFile: File? = null
)

class ScannerViewModel(application: Application) : AndroidViewModel(application) {

    private val fileStorage = LocalFileStorage(application)
    private val pdfExporter = PdfExporter(application, fileStorage)
    val repository = DocumentRepository(
        dao = AppDatabase.getInstance(application).scannerDao(),
        fileStorage = fileStorage,
        pdfExporter = pdfExporter
    )

    private val smoother = QuadTemporalSmoother()

    private val _backStack = MutableStateFlow<List<StudioRoute>>(listOf(StudioRoute.Library))
    val currentRoute: StateFlow<StudioRoute> = _backStack
        .combine(MutableStateFlow(Unit)) { stack, _ -> stack.lastOrNull() ?: StudioRoute.Library }
        .stateIn(viewModelScope, SharingStarted.Eagerly, StudioRoute.Library)

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow(DocumentCategory.ALL)
    val selectedCategory: StateFlow<DocumentCategory> = _selectedCategory.asStateFlow()

    val allDocuments: StateFlow<List<DocumentWithPages>> = repository.allDocuments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredDocuments: StateFlow<List<DocumentWithPages>> = combine(
        allDocuments,
        _searchQuery,
        _selectedCategory
    ) { docs, query, category ->
        val trimmed = query.trim().lowercase()
        docs.filter { item ->
            val matchCat = category == DocumentCategory.ALL ||
                item.document.documentCategory() == category
            val matchText = trimmed.isEmpty() ||
                item.document.title.lowercase().contains(trimmed) ||
                item.document.documentCategory().label.lowercase().contains(trimmed)
            matchCat && matchText
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _cameraState = MutableStateFlow(LiveCameraUiState())
    val cameraState: StateFlow<LiveCameraUiState> = _cameraState.asStateFlow()

    private val _globalState = MutableStateFlow(StudioGlobalState())
    val globalState: StateFlow<StudioGlobalState> = _globalState.asStateFlow()

    fun navigateTo(route: StudioRoute) {
        if (route is StudioRoute.Camera) {
            smoother.resetLock()
            _cameraState.update {
                it.copy(
                    captureMode = route.initialMode,
                    activeDocumentId = route.targetDocumentId,
                    idCardFrontFilePath = null,
                    detectedQuad = null,
                    stabilityProgress = 0f,
                    sessionPageCount = 0,
                    lastCapturedThumbnailPath = null
                )
            }
        }
        _backStack.update { stack ->
            if (stack.lastOrNull() == route) stack else stack + route
        }
    }

    fun navigateBack(): Boolean {
        val stack = _backStack.value
        if (stack.size <= 1) return false
        _backStack.value = stack.dropLast(1)
        return true
    }

    fun resetToLibrary() {
        _backStack.value = listOf(StudioRoute.Library)
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectCategory(category: DocumentCategory) {
        _selectedCategory.value = category
    }

    fun clearToast() {
        _globalState.update { it.copy(toastMessage = null) }
    }

    fun showToast(message: String) {
        _globalState.update { it.copy(toastMessage = message) }
    }

    fun setCaptureMode(mode: CaptureMode) {
        smoother.resetLock()
        _cameraState.update {
            it.copy(
                captureMode = mode,
                idCardFrontFilePath = if (mode != CaptureMode.ID_CARD) null else it.idCardFrontFilePath,
                stabilityProgress = 0f
            )
        }
    }

    fun toggleAutoCapture() {
        smoother.resetLock()
        _cameraState.update { it.copy(autoCaptureEnabled = !it.autoCaptureEnabled, stabilityProgress = 0f) }
    }

    fun cycleFlash() {
        _cameraState.update {
            val next = when (it.flashSetting) {
                FlashSetting.AUTO -> FlashSetting.ON
                FlashSetting.ON -> FlashSetting.TORCH
                FlashSetting.TORCH -> FlashSetting.OFF
                FlashSetting.OFF -> FlashSetting.AUTO
            }
            it.copy(flashSetting = next)
        }
    }

    fun updateBookSplitRatio(ratio: Float) {
        _cameraState.update { it.copy(bookSplitRatio = ratio.coerceIn(0.35f, 0.65f)) }
    }

    /**
     * Feeds real-time quadrilateral detection from CameraX ImageAnalysis into the temporal stabilizer.
     * Returns true when Auto-Capture lock triggers a shutter shot.
     */
    fun onLiveQuadDetected(result: QuadDetectionResult): Boolean {
        val stabilized = smoother.update(result)
        val current = _cameraState.value
        val shouldAutoTrigger = current.autoCaptureEnabled &&
            !current.isCapturing &&
            stabilized.isReadyForAutoCapture &&
            current.captureMode != CaptureMode.COPY_CROP

        _cameraState.update {
            it.copy(
                detectedQuad = stabilized.quad,
                confidence = stabilized.confidence,
                stabilityProgress = stabilized.stabilityProgress,
                detectedPageSize = stabilized.detectedPageSize
            )
        }
        if (shouldAutoTrigger) {
            smoother.resetLock()
        }
        return shouldAutoTrigger
    }

    fun setCapturing(capturing: Boolean) {
        _cameraState.update { it.copy(isCapturing = capturing) }
    }

    /**
     * Processes a freshly snapped camera photo according to the active CaptureMode:
     * - DOCUMENT: Auto-crops, auto-colors, increments batch counter.
     * - COPY_CROP: Saves page and opens Precision 4-Corner Copy Crop Studio immediately.
     * - BOOK_SPLIT: Flattens book spread & splits into two sequential pages with gutter cleanup.
     * - ID_CARD: Captures Front first, then on Back capture composites both onto an A4 sheet.
     */
    fun handleCapturedPhoto(rawFile: File) {
        val state = _cameraState.value
        viewModelScope.launch {
            _globalState.update {
                it.copy(
                    isProcessing = true,
                    processingLabel = when (state.captureMode) {
                        CaptureMode.BOOK_SPLIT -> "Splitting book spread & cleaning spine…"
                        CaptureMode.ID_CARD -> if (state.idCardFrontFilePath == null) "Locking ID Front…" else "Composing dual-side A4 ID…"
                        CaptureMode.COPY_CROP -> "Detecting copy boundaries…"
                        CaptureMode.DOCUMENT -> "Perspective warping & auto-coloring…"
                    }
                )
            }
            try {
                when (state.captureMode) {
                    CaptureMode.ID_CARD -> {
                        if (state.idCardFrontFilePath == null) {
                            _cameraState.update {
                                it.copy(
                                    idCardFrontFilePath = rawFile.absolutePath,
                                    isCapturing = false
                                )
                            }
                            showToast("Front captured! Flip card to scan Back side.")
                        } else {
                            val frontFile = File(state.idCardFrontFilePath)
                            val (docId, _) = repository.ingestIdCardDualSide(
                                documentId = state.activeDocumentId,
                                frontRawFile = frontFile,
                                backRawFile = rawFile
                            )
                            val doc = repository.getDocument(docId)
                            _cameraState.update {
                                it.copy(
                                    activeDocumentId = docId,
                                    idCardFrontFilePath = null,
                                    sessionPageCount = doc?.pages?.size ?: (it.sessionPageCount + 1),
                                    lastCapturedThumbnailPath = doc?.orderedPages()?.lastOrNull()?.processedImagePath,
                                    isCapturing = false
                                )
                            }
                            showToast("Dual-side ID Card composed onto A4 page")
                            navigateTo(StudioRoute.DocumentStudio(docId, (doc?.pages?.size ?: 1) - 1))
                        }
                    }

                    CaptureMode.BOOK_SPLIT -> {
                        val (docId, _, _) = repository.ingestBookSpreadAsTwoPages(
                            documentId = state.activeDocumentId,
                            rawFile = rawFile,
                            splitRatio = state.bookSplitRatio
                        )
                        val doc = repository.getDocument(docId)
                        _cameraState.update {
                            it.copy(
                                activeDocumentId = docId,
                                sessionPageCount = doc?.pages?.size ?: (it.sessionPageCount + 2),
                                lastCapturedThumbnailPath = doc?.orderedPages()?.lastOrNull()?.processedImagePath,
                                isCapturing = false
                            )
                        }
                        showToast("Book spread split into 2 clean pages")
                    }

                    CaptureMode.COPY_CROP -> {
                        val (docId, pageId) = repository.ingestRawPhotoAsPage(
                            documentId = state.activeDocumentId,
                            rawFile = rawFile,
                            category = DocumentCategory.NOTE,
                            overrideQuad = state.detectedQuad
                        )
                        val doc = repository.getDocument(docId)
                        _cameraState.update {
                            it.copy(
                                activeDocumentId = docId,
                                sessionPageCount = doc?.pages?.size ?: (it.sessionPageCount + 1),
                                lastCapturedThumbnailPath = doc?.orderedPages()?.lastOrNull()?.processedImagePath,
                                isCapturing = false
                            )
                        }
                        navigateTo(StudioRoute.CropStudio(docId, pageId, isCopyCrop = true))
                    }

                    CaptureMode.DOCUMENT -> {
                        val (docId, _) = repository.ingestRawPhotoAsPage(
                            documentId = state.activeDocumentId,
                            rawFile = rawFile,
                            category = DocumentCategory.DOCUMENT,
                            overrideQuad = state.detectedQuad
                        )
                        val doc = repository.getDocument(docId)
                        _cameraState.update {
                            it.copy(
                                activeDocumentId = docId,
                                sessionPageCount = doc?.pages?.size ?: (it.sessionPageCount + 1),
                                lastCapturedThumbnailPath = doc?.orderedPages()?.lastOrNull()?.processedImagePath,
                                isCapturing = false
                            )
                        }
                        showToast("Page ${doc?.pages?.size ?: 1} scanned & auto-enhanced")
                    }
                }
            } catch (e: Exception) {
                _cameraState.update { it.copy(isCapturing = false) }
                showToast("Capture failed: ${e.message ?: "Please try again"}")
            } finally {
                _globalState.update { it.copy(isProcessing = false, processingLabel = "") }
            }
        }
    }

    fun importGalleryPhotos(
        uris: List<Uri>,
        targetDocumentId: Long? = null,
        openCropIfSingle: Boolean = false
    ) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _globalState.update {
                it.copy(isProcessing = true, processingLabel = "Auto-cropping & enhancing ${uris.size} photo(s)…")
            }
            try {
                val docId = repository.importGalleryUris(targetDocumentId, uris)
                if (docId != null) {
                    val doc = repository.getDocument(docId)
                    val lastPage = doc?.orderedPages()?.lastOrNull()
                    if (openCropIfSingle && uris.size == 1 && lastPage != null) {
                        navigateTo(StudioRoute.CropStudio(docId, lastPage.id, isCopyCrop = true))
                    } else {
                        navigateTo(StudioRoute.DocumentStudio(docId, ((doc?.pages?.size ?: 1) - 1).coerceAtLeast(0)))
                    }
                    showToast("Imported & enhanced ${uris.size} page(s)")
                }
            } catch (e: Exception) {
                showToast("Import error: ${e.message ?: "Unable to read photo"}")
            } finally {
                _globalState.update { it.copy(isProcessing = false, processingLabel = "") }
            }
        }
    }

    fun applyCropUpdate(
        documentId: Long,
        pageId: Long,
        quad: DocumentQuad,
        pageSizePreset: PageSizePreset,
        rotationDegrees: Int,
        onFinished: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _globalState.update { it.copy(isProcessing = true, processingLabel = "Applying perspective warp…") }
            try {
                repository.reprocessPage(
                    pageId = pageId,
                    quad = quad,
                    pageSizePreset = pageSizePreset,
                    rotationDegrees = rotationDegrees
                )
                showToast("Perspective crop applied")
                val currentStack = _backStack.value
                // If user came directly from Camera in Copy Crop mode, transition into DocumentStudio
                val hasDocStudio = currentStack.any { it is StudioRoute.DocumentStudio && it.documentId == documentId }
                if (hasDocStudio) {
                    navigateBack()
                } else {
                    val doc = repository.getDocument(documentId)
                    val idx = doc?.orderedPages()?.indexOfFirst { it.id == pageId }?.coerceAtLeast(0) ?: 0
                    _backStack.value = listOf(StudioRoute.Library, StudioRoute.DocumentStudio(documentId, idx))
                }
                onFinished()
            } finally {
                _globalState.update { it.copy(isProcessing = false, processingLabel = "") }
            }
        }
    }

    fun applyColorAndAdjustments(
        pageId: Long,
        filterMode: ColorFilterMode? = null,
        adjustments: PageAdjustments? = null,
        rotationDelta: Int = 0
    ) {
        viewModelScope.launch {
            _globalState.update { it.copy(isProcessing = true, processingLabel = "Applying adaptive color…") }
            try {
                val page = repository.getPage(pageId) ?: return@launch
                val nextRot = if (rotationDelta != 0) (page.rotationDegrees + rotationDelta) % 360 else null
                repository.reprocessPage(
                    pageId = pageId,
                    rotationDegrees = nextRot,
                    filterMode = filterMode,
                    adjustments = adjustments
                )
            } finally {
                _globalState.update { it.copy(isProcessing = false, processingLabel = "") }
            }
        }
    }

    fun saveCleanupStrokes(
        pageId: Long,
        strokes: List<CleanupStroke>,
        shadowStrength: Float
    ) {
        viewModelScope.launch {
            _globalState.update { it.copy(isProcessing = true, processingLabel = "Rendering shadow & smudge cleanup…") }
            try {
                val page = repository.getPage(pageId) ?: return@launch
                val nextAdj = page.adjustments().copy(shadowCleanup = shadowStrength)
                repository.reprocessPage(
                    pageId = pageId,
                    adjustments = nextAdj,
                    cleanupStrokes = strokes
                )
                showToast("Cleanup saved")
                navigateBack()
            } finally {
                _globalState.update { it.copy(isProcessing = false, processingLabel = "") }
            }
        }
    }

    fun renameDocument(documentId: Long, newTitle: String) {
        viewModelScope.launch {
            repository.renameDocument(documentId, newTitle)
            showToast("Renamed to $newTitle")
        }
    }

    fun updateCategory(documentId: Long, category: DocumentCategory) {
        viewModelScope.launch {
            repository.updateDocumentCategory(documentId, category)
        }
    }

    fun deleteDocument(documentId: Long) {
        viewModelScope.launch {
            repository.deleteDocument(documentId)
            showToast("Document deleted")
            if (currentRoute.value !is StudioRoute.Library) {
                resetToLibrary()
            }
        }
    }

    fun deletePage(pageId: Long, onDocumentEmptied: () -> Unit = {}) {
        viewModelScope.launch {
            val docDeleted = repository.deletePage(pageId)
            if (docDeleted) {
                showToast("Last page removed — document deleted")
                onDocumentEmptied()
                resetToLibrary()
            } else {
                showToast("Page removed")
            }
        }
    }

    fun duplicatePage(pageId: Long) {
        viewModelScope.launch {
            repository.duplicatePage(pageId)
            showToast("Page duplicated")
        }
    }

    fun movePage(documentId: Long, fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            repository.movePage(documentId, fromIndex, toIndex)
        }
    }

    fun exportPdf(
        documentId: Long,
        layout: PdfPageLayout,
        quality: PdfExportQuality,
        onExportReady: (File) -> Unit
    ) {
        viewModelScope.launch {
            _globalState.update { it.copy(isProcessing = true, processingLabel = "Building studio PDF…") }
            try {
                val result = repository.exportDocumentPdf(documentId, layout, quality)
                _globalState.update { it.copy(lastExportedPdfFile = result.file) }
                showToast("PDF ready (${formatBytes(result.sizeBytes)})")
                onExportReady(result.file)
            } catch (e: Exception) {
                showToast("PDF export failed: ${e.message}")
            } finally {
                _globalState.update { it.copy(isProcessing = false, processingLabel = "") }
            }
        }
    }

    fun savePdfToUserUri(pdfFile: File, uri: Uri) {
        viewModelScope.launch {
            val ok = pdfExporter.copyPdfToUserUri(pdfFile, uri)
            showToast(if (ok) "PDF saved to device storage" else "Failed to save PDF")
        }
    }

    companion object {
        fun formatBytes(bytes: Long): String {
            return when {
                bytes < 1024 -> "$bytes B"
                bytes < 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f KB", bytes / 1024f)
                else -> String.format(java.util.Locale.US, "%.2f MB", bytes / (1024f * 1024f))
            }
        }
    }
}
