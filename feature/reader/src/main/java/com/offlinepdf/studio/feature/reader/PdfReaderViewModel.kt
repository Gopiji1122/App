package com.offlinepdf.studio.feature.reader

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.offlinepdf.studio.core.common.IoDispatcher
import com.offlinepdf.studio.core.database.BookmarkEntity
import com.offlinepdf.studio.core.database.DocumentDao
import com.offlinepdf.studio.core.database.UserPreferencesRepository
import com.offlinepdf.studio.core.ocr.OcrResultCache
import com.offlinepdf.studio.core.ocr.OcrWordBox
import com.offlinepdf.studio.core.ocr.TesseractOcrEngine
import com.offlinepdf.studio.core.pdf.DetectedSignatureWidget
import com.offlinepdf.studio.core.pdf.PdfDocumentHandle
import com.offlinepdf.studio.core.pdf.PdfEngine
import com.offlinepdf.studio.core.pdf.PdfGeometryHelper
import com.offlinepdf.studio.core.pdf.PdfMetadata
import com.offlinepdf.studio.core.pdf.PdfOpenResult
import com.offlinepdf.studio.core.pdf.PdfOutlineEntry
import com.offlinepdf.studio.core.pdf.PdfPageLink
import com.offlinepdf.studio.core.pdf.PdfSearchBox
import com.offlinepdf.studio.core.pdf.PdfSearchHit
import com.offlinepdf.studio.core.pdf.PdfSignatureInspectionItem
import com.offlinepdf.studio.core.pdf.PdfSignatureVerificationReport
import com.offlinepdf.studio.core.pdf.PdfSignatureVerifier
import com.offlinepdf.studio.core.pdf.ReadingCanvasTheme
import com.offlinepdf.studio.core.pdf.SignatureTrustStatus
import com.offlinepdf.studio.core.pdf.VerifiedSignatureWidgetPlacement
import com.offlinepdf.studio.core.storage.SafDocumentRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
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
import java.io.File
import java.util.concurrent.ConcurrentHashMap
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
    val outlineEntries: List<PdfOutlineEntry> = emptyList(),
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
    private val prefsRepository: UserPreferencesRepository,
    private val signatureVerifier: PdfSignatureVerifier,
    private val ocrEngine: TesseractOcrEngine,
    private val ocrResultCache: OcrResultCache,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private var activeHandle: PdfDocumentHandle? = null
    private var activeUriString: String? = null
    private var localPdfPath: String? = null
    private var activePassword: String? = null

    private var openDocumentJob: Job? = null
    private var pagePersistJob: Job? = null
    private var bookmarkJob: Job? = null
    private var searchJob: Job? = null
    private var prefetchJob: Job? = null
    private var backgroundOcrJob: Job? = null
    private var openRequestId: Long = 0L
    private var lastScrollPage: Int = 0

    // Per-document caches: pre-warmed aspect ratios prevent height jumps during fast scroll;
    // silent background OCR word boxes power instant scanned-PDF search & highlighting.
    private val aspectRatioCache = ConcurrentHashMap<Int, Float>()
    private val ocrWordIndex = ConcurrentHashMap<Int, List<OcrWordBox>>()
    private var ocrStartedForCurrentDoc: Boolean = false

    init {
        viewModelScope.launch {
            prefsRepository.preferences.collect { prefs ->
                val syncedCanvas = when {
                    prefs.nightReadingMode -> ReadingCanvasTheme.NIGHT_INVERTED
                    prefs.themeMode.equals("LIGHT", ignoreCase = true) -> ReadingCanvasTheme.LIGHT
                    else -> ReadingCanvasTheme.DARK_CANVAS
                }
                _uiState.update { st ->
                    if (st.canvasTheme == syncedCanvas) st else st.copy(canvasTheme = syncedCanvas)
                }
            }
        }
    }

    fun openUri(uriString: String) {
        if (activeUriString == uriString && activeHandle != null) return
        cancelBackgroundJobs()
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
                        prewarmAspectRatios(result.handle, result.metadata.pageCount)
                        val outline = withContext(ioDispatcher) { runCatching { result.handle.getOutline() }.getOrDefault(emptyList()) }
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
                                outlineEntries = outline,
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
                        _uiState.update { it.copy(isLoading = false, errorMessage = result.message) }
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
                val outline = withContext(ioDispatcher) { runCatching { handle.getOutline() }.getOrDefault(emptyList()) }
                prewarmAspectRatios(handle, meta.pageCount)
                storageRepository.updatePageCountAndProgress(uri, meta.pageCount, 0)
                _uiState.update {
                    it.copy(
                        needsPassword = false,
                        passwordError = null,
                        pageCount = meta.pageCount,
                        metadata = meta,
                        outlineEntries = outline
                    )
                }
                localPdfPath?.let { detectSignaturesInBackground(it, password) }
            } else {
                _uiState.update { it.copy(passwordError = "Incorrect password. Please try again.") }
            }
        }
    }

    private suspend fun prewarmAspectRatios(handle: PdfDocumentHandle, pageCount: Int) {
        aspectRatioCache.clear()
        withContext(ioDispatcher) {
            val limit = minOf(pageCount, 200)
            for (i in 0 until limit) {
                val ratio = runCatching { handle.getPageSize(i).aspectRatio.coerceIn(0.4f, 2.2f) }
                    .getOrDefault(0.707f)
                aspectRatioCache[i] = ratio
            }
        }
    }

    fun getCachedAspectRatio(pageIndex: Int): Float = aspectRatioCache[pageIndex] ?: 0.707f

    suspend fun getPageLinks(pageIndex: Int): List<PdfPageLink> {
        val handle = activeHandle ?: return emptyList()
        return withContext(ioDispatcher) {
            runCatching { handle.getPageLinks(pageIndex) }.getOrDefault(emptyList())
        }
    }

    suspend fun getPageAspectRatio(pageIndex: Int): Float {
        aspectRatioCache[pageIndex]?.let { return it }
        val handle = activeHandle ?: return 0.707f
        return withContext(ioDispatcher) {
            val ratio = runCatching { handle.getPageSize(pageIndex).aspectRatio.coerceIn(0.4f, 2.2f) }
                .getOrDefault(0.707f)
            aspectRatioCache[pageIndex] = ratio
            ratio
        }
    }

    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Bitmap? {
        val handle = activeHandle ?: return null
        val invert = _uiState.value.canvasTheme == ReadingCanvasTheme.NIGHT_INVERTED
        return withContext(ioDispatcher) {
            runCatching {
                handle.renderPage(
                    pageIndex = pageIndex,
                    targetWidthPx = targetWidthPx,
                    rotationDegrees = 0,
                    invertColors = invert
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
                ensureActive()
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

    /**
     * Silent automatic background OCR:
     * Waits briefly until the viewer finishes initial rendering, skips pages that already have
     * native searchable PDF text, and indexes scanned/image pages page-by-page with word-level
     * bounding boxes so Viewer Search highlights matches directly on scanned pages with zero menus.
     */
    /**
     * Triggered ONLY when the user taps the Search icon in the Viewer.
     * Starts silent background OCR on scanned pages (zero load before Search is opened).
     */
    fun onSearchOpened() {
        if (ocrStartedForCurrentDoc) return
        val handle = activeHandle ?: return
        val totalPages = _uiState.value.pageCount
        if (totalPages <= 0) return
        ocrStartedForCurrentDoc = true
        startSilentBackgroundOcr(handle, totalPages)
    }

    private fun startSilentBackgroundOcr(handle: PdfDocumentHandle, totalPages: Int) {
        backgroundOcrJob?.cancel()
        if (totalPages <= 0) return
        val filePath = localPdfPath

        backgroundOcrJob = viewModelScope.launch(ioDispatcher) {
            delay(180)
            ensureActive()

            // 1. Load any already-cached OCR pages immediately (never re-run OCR from zero!)
            if (filePath != null) {
                val cached = ocrResultCache.loadAllPages(filePath)
                if (cached.isNotEmpty()) {
                    ocrWordIndex.putAll(cached)
                    val activeQuery = _uiState.value.searchQuery
                    if (activeQuery.isNotBlank()) {
                        searchText(activeQuery)
                    }
                }
            }

            // 2. Only OCR pages that lack native text AND are NOT already in shared OcrResultCache
            val scannedPages = mutableListOf<Int>()
            for (p in 0 until totalPages) {
                ensureActive()
                if (ocrWordIndex.containsKey(p)) continue
                val nativeText = runCatching { handle.extractPageText(p).trim() }.getOrDefault("")
                if (nativeText.length < 20) {
                    scannedPages.add(p)
                }
            }
            if (scannedPages.isEmpty()) return@launch

            ocrEngine.recognizeBitmapsSequentially(
                pageIndices = scannedPages,
                renderPageBitmap = { pIdx ->
                    if (activeHandle !== handle) null
                    else runCatching {
                        handle.renderPage(
                            pageIndex = pIdx,
                            targetWidthPx = 1100,
                            rotationDegrees = 0,
                            invertColors = false
                        )
                    }.getOrNull()
                },
                onPageIndexed = { pIdx, words ->
                    ocrWordIndex[pIdx] = words
                    if (filePath != null) {
                        ocrResultCache.savePage(filePath, pIdx, words)
                    }
                    if (words.isNotEmpty()) {
                        val activeQuery = _uiState.value.searchQuery
                        if (activeQuery.isNotBlank()) {
                            searchText(activeQuery)
                        }
                    }
                }
            )
        }
    }

    fun onPageChanged(pageIndex: Int) {
        val uri = activeUriString ?: return
        val total = _uiState.value.pageCount
        if (pageIndex < 0 || pageIndex >= total) return
        if (_uiState.value.currentPage == pageIndex) return
        _uiState.update { it.copy(currentPage = pageIndex) }
        pagePersistJob?.cancel()
        pagePersistJob = viewModelScope.launch(ioDispatcher) {
            delay(350)
            runCatching { storageRepository.updatePageCountAndProgress(uri, total, pageIndex) }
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

    fun upsertCustomBookmark(pageIndex: Int, label: String) {
        val uri = activeUriString ?: return
        val clean = label.trim().ifBlank { "Page ${pageIndex + 1}" }
        viewModelScope.launch {
            documentDao.upsertBookmark(
                BookmarkEntity(
                    documentUri = uri,
                    pageIndex = pageIndex.coerceAtLeast(0),
                    label = clean,
                    createdAt = System.currentTimeMillis()
                )
            )
            _uiState.update { it.copy(statusToast = "Saved bookmark: $clean") }
        }
    }

    fun importOutlineAsBookmarks() {
        val uri = activeUriString ?: return
        val outline = _uiState.value.outlineEntries
        if (outline.isEmpty()) return
        viewModelScope.launch {
            outline.forEach { entry ->
                documentDao.upsertBookmark(
                    BookmarkEntity(
                        documentUri = uri,
                        pageIndex = entry.pageIndex.coerceAtLeast(0),
                        label = entry.title.trim(),
                        createdAt = System.currentTimeMillis()
                    )
                )
            }
            _uiState.update { it.copy(statusToast = "Imported ${outline.size} TOC heading(s) to Bookmarks") }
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

    fun requestPrintCurrentPdf() {
        val path = localPdfPath ?: return
        _uiState.update { it.copy(pendingPrintFilePath = path) }
    }

    fun clearStatusToast() {
        _uiState.update { it.copy(statusToast = null) }
    }

    /**
     * Hybrid Native + Silent-OCR Search:
     * Matches both native PDF text and background-indexed OCR words (single word & multi-word phrases)
     * and returns exact normalized bounding boxes to highlight directly on the Viewer page.
     */
    fun searchText(query: String) {
        val handle = activeHandle ?: return
        searchJob?.cancel()
        prefetchJob?.cancel()
        _uiState.update { it.copy(searchQuery = query, isSearching = query.isNotBlank()) }
        if (query.isBlank()) {
            _uiState.update { it.copy(searchHits = emptyList(), activeHitIndex = -1, isSearching = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(300)
            val hits = withContext(ioDispatcher) {
                val results = mutableListOf<PdfSearchHit>()
                val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
                for (i in 0 until handle.pageCount) {
                    ensureActive()
                    val nativeBoxes = runCatching { handle.searchPage(i, query)?.boxes }.getOrNull().orEmpty()
                    val ocrBoxes = findOcrBoxesForPage(i, tokens)
                    val merged = if (nativeBoxes.isNotEmpty()) nativeBoxes else ocrBoxes
                    if (merged.isNotEmpty()) {
                        results.add(PdfSearchHit(pageIndex = i, boxes = merged))
                    }
                }
                results
            }
            // Google Drive behavior: show match count only; do NOT auto-jump until user taps Up/Down arrow!
            _uiState.update { prev ->
                val keptIndex = if (prev.activeHitIndex in hits.indices && prev.searchQuery == query) prev.activeHitIndex else -1
                prev.copy(
                    searchHits = hits,
                    activeHitIndex = keptIndex,
                    isSearching = false
                )
            }
        }
    }

    private fun findOcrBoxesForPage(pageIndex: Int, queryTokens: List<String>): List<PdfSearchBox> {
        if (queryTokens.isEmpty()) return emptyList()
        val words = ocrWordIndex[pageIndex] ?: return emptyList()
        val matched = mutableListOf<PdfSearchBox>()
        if (queryTokens.size == 1) {
            val needle = queryTokens[0]
            for (w in words) {
                if (w.text.lowercase().contains(needle)) {
                    matched.add(PdfSearchBox(w.leftNorm, w.topNorm, w.rightNorm, w.bottomNorm))
                }
            }
        } else {
            val maxStart = words.size - queryTokens.size
            for (start in 0..maxStart) {
                var allMatch = true
                for (offset in queryTokens.indices) {
                    if (!words[start + offset].text.lowercase().contains(queryTokens[offset])) {
                        allMatch = false
                        break
                    }
                }
                if (allMatch) {
                    for (offset in queryTokens.indices) {
                        val w = words[start + offset]
                        matched.add(PdfSearchBox(w.leftNorm, w.topNorm, w.rightNorm, w.bottomNorm))
                    }
                }
            }
        }
        return matched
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
        val cur = _uiState.value.activeHitIndex
        val next = if (cur < 0) 0 else PdfGeometryHelper.nextHitIndex(cur, hits.size)
        _uiState.update { it.copy(activeHitIndex = next) }
        return hits[next].pageIndex
    }

    fun selectPreviousHit(): Int? {
        val hits = _uiState.value.searchHits
        if (hits.isEmpty()) return null
        val cur = _uiState.value.activeHitIndex
        val prev = if (cur < 0) hits.lastIndex else PdfGeometryHelper.previousHitIndex(cur, hits.size)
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
            _uiState.update { it.copy(isBusySignature = true, activeValidateWidget = null) }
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


    fun removeImportedCa(fileName: String) {
        viewModelScope.launch {
            signatureVerifier.removeTrustedCa(fileName)
            val updated = signatureVerifier.listImportedTrustedCaNames()
            _uiState.update { it.copy(importedCaNames = updated, statusToast = "Removed trusted CA: $fileName") }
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

    fun getActivePassword(): String? = activePassword

    fun reloadFromLocalFile(filePath: String, keepPage: Int) {
        viewModelScope.launch {
            val file = File(filePath)
            if (!file.exists()) return@launch
            val openedPair: Pair<PdfDocumentHandle, PdfMetadata>? = when (val result = pdfEngine.openDocument(file.absolutePath)) {
                is PdfOpenResult.Opened -> result.handle to result.metadata
                is PdfOpenResult.PasswordRequired -> {
                    val pw = activePassword
                    val authed = !pw.isNullOrEmpty() && withContext(ioDispatcher) { result.handle.authenticate(pw) }
                    if (authed) {
                        val meta = withContext(ioDispatcher) { result.handle.getMetadata() }
                        result.handle to meta
                    } else {
                        runCatching { result.handle.close() }
                        null
                    }
                }
                else -> null
            }
            if (openedPair != null) {
                val (newHandle, meta) = openedPair
                val oldHandle = activeHandle
                activeHandle = newHandle
                localPdfPath = file.absolutePath
                runCatching { oldHandle?.close() }
                prewarmAspectRatios(newHandle, meta.pageCount)
                val outline = withContext(ioDispatcher) { runCatching { newHandle.getOutline() }.getOrDefault(emptyList()) }
                val safePage = keepPage.coerceIn(0, (meta.pageCount - 1).coerceAtLeast(0))
                _uiState.update {
                    it.copy(
                        pageCount = meta.pageCount,
                        currentPage = safePage,
                        metadata = meta,
                        outlineEntries = outline,
                        fileSizeBytes = file.length(),
                        verifiedSignatureWidgets = emptyList(),
                        signatureReport = null,
                        activeValidateWidget = null,
                        draftRenderVersion = it.draftRenderVersion + 1
                    )
                }
                ocrWordIndex.clear()
                ocrStartedForCurrentDoc = false
                detectSignaturesInBackground(file.absolutePath, activePassword)
            }
        }
    }

    private fun cancelBackgroundJobs() {
        openDocumentJob?.cancel()
        pagePersistJob?.cancel()
        bookmarkJob?.cancel()
        searchJob?.cancel()
        prefetchJob?.cancel()
        backgroundOcrJob?.cancel()
    }

    private fun closeHandle() {
        searchJob?.cancel()
        prefetchJob?.cancel()
        backgroundOcrJob?.cancel()
        ocrWordIndex.clear()
        ocrStartedForCurrentDoc = false
        aspectRatioCache.clear()
        runCatching { activeHandle?.close() }
        activeHandle = null
    }

    override fun onCleared() {
        cancelBackgroundJobs()
        closeHandle()
        super.onCleared()
    }
}
