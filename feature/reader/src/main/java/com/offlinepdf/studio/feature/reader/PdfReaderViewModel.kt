package com.offlinepdf.studio.feature.reader

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.offlinepdf.studio.core.pdf.DetectedSignatureWidget
import com.offlinepdf.studio.core.pdf.PdfSignatureInspectionItem
import com.offlinepdf.studio.core.pdf.PdfSignatureVerificationReport
import com.offlinepdf.studio.core.pdf.PdfSignatureVerifier
import com.offlinepdf.studio.core.pdf.SignatureTrustStatus
import com.offlinepdf.studio.core.pdf.VerifiedSignatureWidgetPlacement
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.offlinepdf.studio.core.common.IoDispatcher
import com.offlinepdf.studio.core.database.BookmarkEntity
import com.offlinepdf.studio.core.database.DocumentDao
import com.offlinepdf.studio.core.pdf.PdfDocumentHandle
import com.offlinepdf.studio.core.pdf.PdfEngine
import com.offlinepdf.studio.core.pdf.PdfGeometryHelper
import com.offlinepdf.studio.core.pdf.PdfMetadata
import com.offlinepdf.studio.core.pdf.PdfOpenResult
import com.offlinepdf.studio.core.pdf.PdfSearchBox
import com.offlinepdf.studio.core.pdf.PdfSearchHit
import com.offlinepdf.studio.core.pdf.ReadingCanvasTheme
import com.offlinepdf.studio.core.storage.SafDocumentRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class ReaderUiState(
    val isLoading: Boolean = true,
    val documentTitle: String = "",
    val fileSizeBytes: Long = 0L,
    val pageCount: Int = 0,
    val initialResumePage: Int = 0,
    val currentPage: Int = 0,
    val canvasTheme: ReadingCanvasTheme = ReadingCanvasTheme.DARK_CANVAS,
    val controlsVisible: Boolean = true,
    val needsPassword: Boolean = false,
    val passwordError: String? = null,
    val errorMessage: String? = null,
    val statusToast: String? = null,
    val metadata: PdfMetadata = PdfMetadata(),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val searchQuery: String = "",
    val searchHits: List<PdfSearchHit> = emptyList(),
    val activeHitIndex: Int = -1,
    val isSearching: Boolean = false,
    val detectedSignatureWidgets: List<DetectedSignatureWidget> = emptyList(),
    val verifiedSignatureWidgets: List<VerifiedSignatureWidgetPlacement> = emptyList(),
    val activeValidateWidget: DetectedSignatureWidget? = null,
    val showSignatureVerifySheet: Boolean = false,
    val isBusySignature: Boolean = false,
    val signatureReport: PdfSignatureVerificationReport? = null,
    val importedCaNames: List<String> = emptyList(),
    val pendingPrintFilePath: String? = null,
    val draftRenderVersion: Int = 0
) {
    val bookmarkedPages: Set<Int>
        get() = bookmarks.map { it.pageIndex }.toSet()

    val searchBoxesByPage: Map<Int, List<PdfSearchBox>>
        get() = searchHits.associate { it.pageIndex to it.boxes }

    val totalMatchCount: Int
        get() = searchHits.sumOf { it.boxes.size }
}

@HiltViewModel
class PdfReaderViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val pdfEngine: PdfEngine,
    private val storageRepository: SafDocumentRepository,
    private val documentDao: DocumentDao,
    private val signatureVerifier: PdfSignatureVerifier,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private var activeHandle: PdfDocumentHandle? = null
    private var activeUriString: String? = null
    private var localPdfPath: String? = null
    private var activePassword: String? = null
    private var openDocumentJob: Job? = null
    private var bookmarkJob: Job? = null
    private var openRequestId: Long = 0L
    private var searchJob: Job? = null
    private var prefetchJob: Job? = null
    private var lastScrollPage: Int = 0

    fun openUri(uriString: String) {
        if (activeUriString == uriString && activeHandle != null) return
        openDocumentJob?.cancel()
        bookmarkJob?.cancel()
        searchJob?.cancel()
        prefetchJob?.cancel()
        val requestId = ++openRequestId
        activeUriString = uriString
        closeHandle()

        openDocumentJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, needsPassword = false) }
            try {
                val uri = Uri.parse(uriString)
                val entity = storageRepository.importPickedDocument(uri)
                val localCopy = storageRepository.materializeReadOnlyCopy(uri)
                if (requestId != openRequestId) return@launch
                localPdfPath = localCopy.absolutePath
                activePassword = null

                observeBookmarks(uriString)

                when (val result = pdfEngine.openDocument(localCopy.absolutePath)) {
                    is PdfOpenResult.Opened -> {
                        if (requestId != openRequestId) {
                            runCatching { result.handle.close() }
                            return@launch
                        }
                        activeHandle = result.handle
                        val resumePage = entity.lastReadPage.coerceIn(
                            0,
                            (result.metadata.pageCount - 1).coerceAtLeast(0)
                        )
                        storageRepository.updatePageCountAndProgress(
                            uri = uriString,
                            pageCount = result.metadata.pageCount,
                            lastReadPage = resumePage
                        )
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                documentTitle = entity.displayName,
                                fileSizeBytes = entity.sizeBytes.takeIf { s -> s > 0L } ?: localCopy.length(),
                                pageCount = result.metadata.pageCount,
                                initialResumePage = resumePage,
                                currentPage = resumePage,
                                metadata = result.metadata,
                                verifiedSignatureWidgets = emptyList(),
                                activeValidateWidget = null,
                                signatureReport = null
                            )
                        }
                        detectSignaturesInBackground(localCopy.absolutePath, null)
                    }
                    is PdfOpenResult.PasswordRequired -> {
                        if (requestId != openRequestId) {
                            runCatching { result.handle.close() }
                            return@launch
                        }
                        activeHandle = result.handle
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                documentTitle = entity.displayName,
                                fileSizeBytes = entity.sizeBytes,
                                needsPassword = true
                            )
                        }
                    }
                    is PdfOpenResult.Error -> {
                        _uiState.update {
                            it.copy(isLoading = false, errorMessage = result.message)
                        }
                    }
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = t.localizedMessage ?: "Could not open PDF file."
                    )
                }
            }
        }
    }

    fun submitPassword(password: String) {
        val handle = activeHandle ?: return
        val uri = activeUriString ?: return
        viewModelScope.launch {
            val ok = withContext(ioDispatcher) { handle.authenticate(password) }
            if (ok) {
                activePassword = password
                val meta = withContext(ioDispatcher) { handle.getMetadata() }
                storageRepository.updatePageCountAndProgress(uri, meta.pageCount, 0)
                _uiState.update {
                    it.copy(
                        needsPassword = false,
                        passwordError = null,
                        pageCount = meta.pageCount,
                        metadata = meta
                    )
                }
                localPdfPath?.let { detectSignaturesInBackground(it, password) }
            } else {
                _uiState.update { it.copy(passwordError = "Incorrect password. Please try again.") }
            }
        }
    }

    suspend fun getPageAspectRatio(pageIndex: Int): Float {
        val handle = activeHandle ?: return 0.707f
        return withContext(ioDispatcher) {
            runCatching { handle.getPageSize(pageIndex).aspectRatio.coerceIn(0.4f, 2.2f) }
                .getOrDefault(0.707f)
        }
    }

    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Bitmap? {
        val handle = activeHandle ?: return null
        val state = _uiState.value
        return withContext(ioDispatcher) {
            runCatching {
                handle.renderPage(
                    pageIndex = pageIndex,
                    targetWidthPx = targetWidthPx,
                    rotationDegrees = 0,
                    invertColors = state.canvasTheme == ReadingCanvasTheme.NIGHT_INVERTED
                )
            }.getOrNull()
        }
    }

    suspend fun renderThumbnail(pageIndex: Int): Bitmap? {
        val handle = activeHandle ?: return null
        return withContext(ioDispatcher) {
            runCatching { handle.renderThumbnail(pageIndex, 220) }.getOrNull()
        }
    }


    /**
     * Directional predictive pre-rendering scheduler:
     * Prioritizes next 2 pages in scroll direction + previous 1 page in background,
     * cancelling obsolete jobs immediately when the user scrolls fast.
     */
    fun schedulePredictivePrefetch(currentPage: Int, crispWidthPx: Int) {
        val handle = activeHandle ?: return
        val total = _uiState.value.pageCount
        if (total <= 1) return

        val scrollingForward = currentPage >= lastScrollPage
        lastScrollPage = currentPage

        val targets = if (scrollingForward) {
            listOf(currentPage + 1, currentPage + 2, currentPage - 1)
        } else {
            listOf(currentPage - 1, currentPage - 2, currentPage + 1)
        }.filter { it in 0 until total }

        prefetchJob?.cancel()
        prefetchJob = viewModelScope.launch(ioDispatcher) {
            val invert = _uiState.value.canvasTheme == ReadingCanvasTheme.NIGHT_INVERTED
            for (idx in targets) {
                runCatching {
                    handle.renderPage(idx, crispWidthPx, rotationDegrees = 0, invertColors = invert)
                }
            }
        }
    }

    suspend fun renderHighZoomTile(
        pageIndex: Int,
        leftNorm: Float,
        topNorm: Float,
        rightNorm: Float,
        bottomNorm: Float,
        zoomedFullPageWidthPx: Int
    ): Bitmap? {
        val handle = activeHandle ?: return null
        val invert = _uiState.value.canvasTheme == ReadingCanvasTheme.NIGHT_INVERTED
        return withContext(ioDispatcher) {
            runCatching {
                handle.renderRegion(
                    pageIndex = pageIndex,
                    leftNorm = leftNorm,
                    topNorm = topNorm,
                    rightNorm = rightNorm,
                    bottomNorm = bottomNorm,
                    zoomedFullPageWidthPx = zoomedFullPageWidthPx,
                    invertColors = invert
                )
            }.getOrNull()
        }
    }

    fun onPageChanged(pageIndex: Int) {
        val uri = activeUriString ?: return
        val total = _uiState.value.pageCount
        if (pageIndex < 0 || pageIndex >= total) return
        if (_uiState.value.currentPage == pageIndex) return
        _uiState.update { it.copy(currentPage = pageIndex) }
        viewModelScope.launch {
            storageRepository.updatePageCountAndProgress(uri, total, pageIndex)
        }
    }

    fun toggleControlsVisibility() {
        _uiState.update { it.copy(controlsVisible = !it.controlsVisible) }
    }

    fun cycleCanvasTheme() {
        _uiState.update {
            val next = when (it.canvasTheme) {
                ReadingCanvasTheme.DARK_CANVAS -> ReadingCanvasTheme.LIGHT
                ReadingCanvasTheme.LIGHT -> ReadingCanvasTheme.NIGHT_INVERTED
                ReadingCanvasTheme.NIGHT_INVERTED -> ReadingCanvasTheme.DARK_CANVAS
            }
            it.copy(canvasTheme = next)
        }
    }

    fun toggleCurrentPageBookmark() {
        val uri = activeUriString ?: return
        val page = _uiState.value.currentPage
        viewModelScope.launch {
            if (_uiState.value.bookmarkedPages.contains(page)) {
                documentDao.deleteBookmark(uri, page)
                _uiState.update { it.copy(statusToast = "Bookmark removed (Page ${page + 1})") }
            } else {
                documentDao.upsertBookmark(
                    BookmarkEntity(
                        documentUri = uri,
                        pageIndex = page,
                        label = "Page ${page + 1}",
                        createdAt = System.currentTimeMillis()
                    )
                )
                _uiState.update { it.copy(statusToast = "Bookmarked Page ${page + 1}") }
            }
        }
    }

    fun deleteBookmark(pageIndex: Int) {
        val uri = activeUriString ?: return
        viewModelScope.launch { documentDao.deleteBookmark(uri, pageIndex) }
    }

    fun exportToDestination(destUri: Uri) {
        val src = activeUriString ?: return
        viewModelScope.launch {
            val ok = storageRepository.exportPdfToUri(src, destUri)
            _uiState.update {
                it.copy(statusToast = if (ok) "PDF saved to storage" else "Failed to save PDF")
            }
        }
    }

    fun clearStatusToast() {
        _uiState.update { it.copy(statusToast = null) }
    }

    fun searchText(query: String, onFirstMatchPage: (Int) -> Unit = {}) {
        val handle = activeHandle ?: return
        searchJob?.cancel()
        prefetchJob?.cancel()
        _uiState.update { it.copy(searchQuery = query, isSearching = query.isNotBlank()) }
        if (query.isBlank()) {
            _uiState.update { it.copy(searchHits = emptyList(), activeHitIndex = -1, isSearching = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(220)
            val hits = withContext(ioDispatcher) {
                val results = mutableListOf<PdfSearchHit>()
                for (i in 0 until handle.pageCount) {
                    ensureActive()
                    handle.searchPage(i, query)?.let { results.add(it) }
                }
                results
            }
            _uiState.update {
                it.copy(
                    searchHits = hits,
                    activeHitIndex = if (hits.isNotEmpty()) 0 else -1,
                    isSearching = false
                )
            }
            hits.firstOrNull()?.let { onFirstMatchPage(it.pageIndex) }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        prefetchJob?.cancel()
        _uiState.update {
            it.copy(searchQuery = "", searchHits = emptyList(), activeHitIndex = -1, isSearching = false)
        }
    }

    fun selectNextHit(): Int? {
        val hits = _uiState.value.searchHits
        if (hits.isEmpty()) return null
        val next = PdfGeometryHelper.nextHitIndex(_uiState.value.activeHitIndex, hits.size)
        _uiState.update { it.copy(activeHitIndex = next) }
        return hits[next].pageIndex
    }

    fun selectPreviousHit(): Int? {
        val hits = _uiState.value.searchHits
        if (hits.isEmpty()) return null
        val prev = PdfGeometryHelper.previousHitIndex(_uiState.value.activeHitIndex, hits.size)
        _uiState.update { it.copy(activeHitIndex = prev) }
        return hits[prev].pageIndex
    }

    private fun observeBookmarks(uriString: String) {
        bookmarkJob?.cancel()
        bookmarkJob = viewModelScope.launch {
            documentDao.observeBookmarks(uriString).collect { list ->
                _uiState.update { it.copy(bookmarks = list) }
            }
        }
    }

    private fun detectSignaturesInBackground(path: String, password: String?) {
        viewModelScope.launch {
            val detected = signatureVerifier.findAllSignatureWidgets(path, password)
            _uiState.update { it.copy(detectedSignatureWidgets = detected) }
        }
    }

    fun onSignatureWidgetTapped(widget: DetectedSignatureWidget) {
        _uiState.update { it.copy(activeValidateWidget = widget) }
    }

    fun dismissValidatePill() {
        if (_uiState.value.activeValidateWidget != null) {
            _uiState.update { it.copy(activeValidateWidget = null) }
        }
    }

    fun openSignatureVerifySheet() {
        val path = localPdfPath ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusySignature = true,
                    activeValidateWidget = null
                )
            }
            val cas = signatureVerifier.listImportedTrustedCaNames()
            val report = signatureVerifier.inspectPdfSignatures(path, _uiState.value.documentTitle).getOrNull()
            val placements = if (report != null && report.signatures.isNotEmpty()) {
                signatureVerifier.findAllVerifiedWidgetPlacements(
                    pdfPath = path,
                    signatures = report.signatures,
                    password = activePassword
                )
            } else emptyList()
            _uiState.update {
                it.copy(
                    isBusySignature = false,
                    importedCaNames = cas,
                    signatureReport = report,
                    verifiedSignatureWidgets = placements,
                    showSignatureVerifySheet = true
                )
            }
        }
    }

    fun closeSignatureVerifySheet() = _uiState.update { it.copy(showSignatureVerifySheet = false) }

    fun trustEmbeddedIssuerCaAndReverify() {
        val path = localPdfPath ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusySignature = true) }
            val res = signatureVerifier.trustEmbeddedIssuerCa(path)
            res.onSuccess { cn ->
                _uiState.update { it.copy(statusToast = "Trusted CA: $cn") }
                openSignatureVerifySheet()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isBusySignature = false,
                        statusToast = err.localizedMessage ?: "Could not trust issuer CA."
                    )
                }
            }
        }
    }

    fun importTrustedCaCert(uri: Uri) {
        viewModelScope.launch {
            val meta = runCatching { storageRepository.queryMetadata(uri) }.getOrNull()
            val res = signatureVerifier.importTrustedCaCertificate(uri, meta?.displayName)
            res.onSuccess { cn ->
                _uiState.update { it.copy(statusToast = "Trusted CA added: $cn") }
                openSignatureVerifySheet()
            }.onFailure { err ->
                _uiState.update { it.copy(statusToast = err.localizedMessage ?: "Invalid certificate file.") }
            }
        }
    }

    fun printVerifiedPdfCopy(sig: PdfSignatureInspectionItem) {
        val isTrusted = sig.status == SignatureTrustStatus.VERIFIED_TRUSTED ||
            sig.status == SignatureTrustStatus.VERIFIED_REVISED_AFTER_SIGNING
        if (!isTrusted) {
            _uiState.update {
                it.copy(statusToast = "Trust or import the Root CA certificate first to unlock the Green Verified Tick.")
            }
            return
        }
        val path = localPdfPath ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusySignature = true, showSignatureVerifySheet = false) }
            val printCopy = File(context.cacheDir, "verified_print_${System.currentTimeMillis()}.pdf")
            val allTrusted = _uiState.value.signatureReport?.signatures?.filter {
                it.status == SignatureTrustStatus.VERIFIED_TRUSTED ||
                    it.status == SignatureTrustStatus.VERIFIED_REVISED_AFTER_SIGNING
            }.orEmpty()
            val effectiveSig = if (allTrusted.size > 1) allTrusted.last() else sig
            val res = signatureVerifier.createVerifiedPrintOnlyPdf(
                sourcePath = path,
                outputPath = printCopy.absolutePath,
                signerName = effectiveSig.signerName,
                signingTime = effectiveSig.signingTime,
                password = activePassword
            )
            if (res.isSuccess && printCopy.exists()) {
                _uiState.update {
                    it.copy(
                        isBusySignature = false,
                        pendingPrintFilePath = printCopy.absolutePath,
                        statusToast = "Original signed PDF kept intact — printing verified copy"
                    )
                }
            } else {
                runCatching { printCopy.delete() }
                _uiState.update {
                    it.copy(
                        isBusySignature = false,
                        statusToast = res.exceptionOrNull()?.localizedMessage ?: "Could not prepare verified print copy."
                    )
                }
            }
        }
    }

    fun consumePendingPrintFile() = _uiState.update { it.copy(pendingPrintFilePath = null) }

    /**
     * Smoothly refreshes the Reader handle from an updated working draft (e.g., after Organize,
     * Blank Page, Merge, Split, Watermark, or Permanent Redact) while preserving the user's current page.
     */
    fun reloadFromLocalFile(filePath: String, keepPage: Int) {
        viewModelScope.launch {
            val file = File(filePath)
            if (!file.exists()) return@launch
            when (val result = pdfEngine.openDocument(file.absolutePath)) {
                is PdfOpenResult.Opened -> {
                    val oldHandle = activeHandle
                    activeHandle = result.handle
                    localPdfPath = file.absolutePath
                    runCatching { oldHandle?.close() }
                    val safePage = keepPage.coerceIn(0, (result.metadata.pageCount - 1).coerceAtLeast(0))
                    _uiState.update {
                        it.copy(
                            pageCount = result.metadata.pageCount,
                            currentPage = safePage,
                            metadata = result.metadata,
                            fileSizeBytes = file.length(),
                            draftRenderVersion = it.draftRenderVersion + 1
                        )
                    }
                    detectSignaturesInBackground(file.absolutePath, activePassword)
                }
                else -> Unit
            }
        }
    }

    private fun closeHandle() {
        searchJob?.cancel()
        prefetchJob?.cancel()
        runCatching { activeHandle?.close() }
        activeHandle = null
    }

    override fun onCleared() {
        closeHandle()
        super.onCleared()
    }
}
