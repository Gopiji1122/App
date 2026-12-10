package com.offlinepdf.studio.feature.home

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.offlinepdf.studio.core.database.DocumentEntity
import com.offlinepdf.studio.core.database.UserPreferencesRepository
import com.offlinepdf.studio.core.pdf.BlankPageSize
import com.offlinepdf.studio.core.pdf.BlankPageStyle
import com.offlinepdf.studio.core.imageprocessing.ExportFormat
import com.offlinepdf.studio.core.imageprocessing.ExportOptions
import com.offlinepdf.studio.core.imageprocessing.ExportOrientation
import com.offlinepdf.studio.core.imageprocessing.ExportPageSize
import com.offlinepdf.studio.core.imageprocessing.ScanExportEngine
import com.offlinepdf.studio.core.imageprocessing.ScanExportResult
import com.offlinepdf.studio.core.imageprocessing.ScannedPageItem
import java.io.FileOutputStream
import java.util.UUID
import com.offlinepdf.studio.core.pdf.MuPdfToolsEngine
import com.offlinepdf.studio.core.storage.SafDocumentRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import javax.inject.Inject


data class ComparePdfState(
    val isOpen: Boolean = false,
    val pdfAPath: String? = null,
    val pdfAName: String = "",
    val pdfAPages: Int = 0,
    val pdfAPageIndex: Int = 0,
    val pdfABitmap: Bitmap? = null,
    val pdfBPath: String? = null,
    val pdfBName: String = "",
    val pdfBPages: Int = 0,
    val pdfBPageIndex: Int = 0,
    val pdfBBitmap: Bitmap? = null,
    val syncPages: Boolean = true,
    val diffLines: List<Pair<String, String>> = emptyList(),
    val isBusy: Boolean = false,
    val error: String? = null
)

data class HomeUiState(
    val recentDocuments: List<DocumentEntity> = emptyList(),
    val favoriteDocuments: List<DocumentEntity> = emptyList(),
    val thumbnails: Map<String, Bitmap> = emptyMap(),
    val themeMode: String = "AMOLED"
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: SafDocumentRepository,
    private val prefsRepo: UserPreferencesRepository,
    private val toolsEngine: MuPdfToolsEngine,
    private val scanExportEngine: ScanExportEngine
) : ViewModel() {

    private val thumbMap = MutableStateFlow<Map<String, Bitmap>>(emptyMap())
    private val _compareState = MutableStateFlow(ComparePdfState())
    val compareState: StateFlow<ComparePdfState> = _compareState.asStateFlow()
    private val requestedThumbs = mutableSetOf<String>()

    val uiState: StateFlow<HomeUiState> = combine(
        repository.observeRecentDocuments(50),
        repository.observeFavorites(),
        thumbMap,
        prefsRepo.preferences
    ) { recent, favorites, thumbs, prefs ->
        HomeUiState(
            recentDocuments = recent,
            favoriteDocuments = favorites,
            thumbnails = thumbs,
            themeMode = prefs.themeMode
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState()
    )

    fun ensureThumbnail(doc: DocumentEntity) {
        if (doc.uriString in requestedThumbs) return
        requestedThumbs.add(doc.uriString)
        viewModelScope.launch {
            val cacheDir = File(context.cacheDir, "pdf_thumbs").apply { mkdirs() }
            val cacheKey = "${doc.uriString.hashCode().toUInt().toString(16)}_${doc.sizeBytes}.jpg"
            val cacheFile = File(cacheDir, cacheKey)
            val cachedBmp = withContext(Dispatchers.IO) {
                if (cacheFile.exists() && cacheFile.length() > 500L) {
                    runCatching { android.graphics.BitmapFactory.decodeFile(cacheFile.absolutePath) }.getOrNull()
                } else null
            }
            if (cachedBmp != null) {
                thumbMap.update { map ->
                    val next = LinkedHashMap(map)
                    next[doc.uriString] = cachedBmp
                    while (next.size > 24) {
                        val oldestKey = next.keys.firstOrNull() ?: break
                        next.remove(oldestKey)
                        requestedThumbs.remove(oldestKey)
                    }
                    next
                }
                return@launch
            }
            val file = runCatching { repository.materializeReadOnlyCopy(Uri.parse(doc.uriString)) }.getOrNull()
                ?: run { requestedThumbs.remove(doc.uriString); return@launch }
            val bmp = toolsEngine.renderFirstPageThumbnail(file.absolutePath, maxWidthPx = 150)
                ?: run { requestedThumbs.remove(doc.uriString); return@launch }
            withContext(Dispatchers.IO) {
                runCatching {
                    FileOutputStream(cacheFile).use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 82, out) }
                }
            }
            thumbMap.update { map ->
                val next = LinkedHashMap(map)
                next[doc.uriString] = bmp
                while (next.size > 24) {
                    val oldestKey = next.keys.firstOrNull() ?: break
                    next.remove(oldestKey)
                    requestedThumbs.remove(oldestKey)
                }
                next
            }
        }
    }

    fun onDocumentPicked(uri: Uri, onImported: (String) -> Unit) {
        viewModelScope.launch {
            val entity = repository.importPickedDocument(uri)
            onImported(entity.uriString)
        }
    }

    fun createBlankPdfToUri(
        destinationUri: Uri,
        pageCount: Int,
        style: BlankPageStyle,
        pageSize: BlankPageSize = BlankPageSize.A4,
        landscape: Boolean = false,
        onCreated: (String) -> Unit
    ) {
        viewModelScope.launch {
            val tmp = File(context.cacheDir, "blank_${System.currentTimeMillis()}.pdf")
            try {
                val res = toolsEngine.createBlankPdf(tmp.absolutePath, pageCount, style, pageSize, landscape)
                val summary = res.getOrNull() ?: return@launch
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                            FileInputStream(tmp).use { input -> input.copyTo(out, 64 * 1024) }
                        } ?: return@runCatching false
                        true
                    }.getOrDefault(false)
                }
                if (ok) {
                    val entity = repository.importPickedDocument(destinationUri, pageCount = summary.pageCount)
                    onCreated(entity.uriString)
                }
            } finally {
                runCatching { tmp.delete() }
            }
        }
    }

    /**
     * Creates a Blank PDF directly as an editable local draft registered in Recent PDFs —
     * zero forced Save dialog! User can edit/organize freely and export manually when ready.
     */
    fun createBlankPdfDraft(
        pageCount: Int,
        style: BlankPageStyle = BlankPageStyle.BLANK,
        pageSize: BlankPageSize = BlankPageSize.A4,
        landscape: Boolean = false,
        onDraftReady: (String) -> Unit
    ) {
        viewModelScope.launch {
            val draftsDir = File(context.filesDir, "active_drafts").apply { mkdirs() }
            val draftFile = File(draftsDir, "Blank_Document_${System.currentTimeMillis() % 10000}.pdf")
            val res = toolsEngine.createBlankPdf(draftFile.absolutePath, pageCount, style, pageSize, landscape)
            val summary = res.getOrNull() ?: return@launch
            val fileUri = Uri.fromFile(draftFile)
            val entity = repository.importPickedDocument(fileUri, pageCount = summary.pageCount)
            onDraftReady(entity.uriString)
        }
    }

    /**
     * Converts selected gallery images directly into an editable local draft registered in Recent PDFs
     * and opens it straight into the Unified PDF Workspace — zero intermediate tool pages or Save popups!
     */
    fun createImagesPdfDraft(uris: List<Uri>, onDraftReady: (String) -> Unit) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val imgDir = File(context.cacheDir, "home_img_to_pdf").apply { mkdirs() }
            try {
                val pages = withContext(Dispatchers.IO) {
                    uris.mapNotNull { uri ->
                        runCatching {
                            val dst = File(imgDir, "${UUID.randomUUID()}.jpg")
                            context.contentResolver.openInputStream(uri)?.use { input ->
                                FileOutputStream(dst).use { out -> input.copyTo(out, 64 * 1024) }
                            } ?: return@runCatching null
                            ScannedPageItem(
                                id = UUID.randomUUID().toString(),
                                rawImagePath = dst.absolutePath,
                                warpedImagePath = dst.absolutePath,
                                enhancedImagePath = dst.absolutePath
                            )
                        }.getOrNull()
                    }
                }
                if (pages.isEmpty()) return@launch
                val draftsDir = File(context.filesDir, "active_drafts").apply { mkdirs() }
                val draftFile = File(draftsDir, "Images_PDF_${System.currentTimeMillis() % 10000}.pdf")
                val fileUri = Uri.fromFile(draftFile)
                val opts = ExportOptions(
                    format = ExportFormat.PDF,
                    pageSize = ExportPageSize.A4,
                    orientation = ExportOrientation.AUTO,
                    jpegQuality = 90
                )
                val res = scanExportEngine.exportPages(pages, opts, fileUri)
                if (res is ScanExportResult.Success) {
                    val entity = repository.importPickedDocument(fileUri, pageCount = res.exportedPages)
                    onDraftReady(entity.uriString)
                }
            } finally {
                withContext(Dispatchers.IO) { runCatching { imgDir.deleteRecursively() } }
            }
        }
    }

    fun toggleFavorite(doc: DocumentEntity) {
        viewModelScope.launch {
            repository.toggleFavorite(doc.uriString, !doc.isFavorite)
        }
    }

    fun removeFromLibrary(doc: DocumentEntity) {
        viewModelScope.launch {
            repository.removeFromLibrary(doc.uriString)
        }
    }

    fun renameInLibrary(doc: DocumentEntity, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            repository.renameInLibrary(doc.uriString, clean)
        }
    }

    fun cycleThemeMode() {
        val next = when (uiState.value.themeMode.uppercase()) {
            "AMOLED" -> "DARK"
            "DARK" -> "LIGHT"
            "LIGHT" -> "SYSTEM"
            else -> "AMOLED"
        }
        viewModelScope.launch {
            prefsRepo.setThemeMode(next)
        }
    }

    override fun onCleared() {
        thumbMap.value.values.forEach { runCatching { if (!it.isRecycled) it.recycle() } }
        _compareState.value.pdfABitmap?.let { runCatching { if (!it.isRecycled) it.recycle() } }
        _compareState.value.pdfBBitmap?.let { runCatching { if (!it.isRecycled) it.recycle() } }
        super.onCleared()
    }

    // ---- Compare Two PDFs (Home Tool) ----
    fun openCompareDialog() = _compareState.update { it.copy(isOpen = true, error = null) }
    fun closeCompareDialog() {
        val st = _compareState.value
        _compareState.update { ComparePdfState(isOpen = false) }
        runCatching { st.pdfABitmap?.let { if (!it.isRecycled) it.recycle() } }
        runCatching { st.pdfBBitmap?.let { if (!it.isRecycled) it.recycle() } }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { File(context.cacheDir, "compare_pdfs").deleteRecursively() }
        }
    }
    fun setCompareSync(sync: Boolean) = _compareState.update { it.copy(syncPages = sync) }

    fun loadComparePdf(isLeft: Boolean, uri: Uri) {
        if (_compareState.value.isBusy) return
        viewModelScope.launch {
            _compareState.update { it.copy(isBusy = true, error = null) }
            val copied = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(context.cacheDir, "compare_pdfs").apply { mkdirs() }
                    val dest = File(dir, if (isLeft) "compare_a.pdf" else "compare_b.pdf")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(dest).use { out -> input.copyTo(out) }
                    } ?: error("Cannot read selected PDF.")
                    val name = queryDisplayName(uri) ?: (if (isLeft) "PDF A" else "PDF B")
                    dest to name
                }.getOrNull()
            }
            if (copied == null) {
                _compareState.update { it.copy(isBusy = false, error = "Could not open selected PDF.") }
                return@launch
            }
            val (file, name) = copied
            val pages = toolsEngine.getPageCount(file.absolutePath).getOrDefault(0)
            if (pages <= 0) {
                _compareState.update { it.copy(isBusy = false, error = "Selected PDF has 0 pages or is encrypted.") }
                return@launch
            }
            val bmp = toolsEngine.renderSinglePagePreview(file.absolutePath, 0, maxWidthPx = 1400)
            _compareState.update { st ->
                if (isLeft) {
                    st.copy(
                        isBusy = false,
                        pdfAPath = file.absolutePath,
                        pdfAName = name,
                        pdfAPages = pages,
                        pdfAPageIndex = 0,
                        pdfABitmap = bmp
                    )
                } else {
                    st.copy(
                        isBusy = false,
                        pdfBPath = file.absolutePath,
                        pdfBName = name,
                        pdfBPages = pages,
                        pdfBPageIndex = 0,
                        pdfBBitmap = bmp
                    )
                }
            }
            refreshCompareDiff()
        }
    }

    fun stepComparePage(isLeft: Boolean?, delta: Int) {
        val st = _compareState.value
        if (st.isBusy) return
        val nextA = if (isLeft == null || isLeft == true || st.syncPages) {
            (st.pdfAPageIndex + delta).coerceIn(0, (st.pdfAPages - 1).coerceAtLeast(0))
        } else st.pdfAPageIndex
        val nextB = if (isLeft == null || isLeft == false || st.syncPages) {
            (st.pdfBPageIndex + delta).coerceIn(0, (st.pdfBPages - 1).coerceAtLeast(0))
        } else st.pdfBPageIndex

        viewModelScope.launch {
            _compareState.update { it.copy(isBusy = true) }
            val bmpA = st.pdfAPath?.let {
                if (nextA != st.pdfAPageIndex || st.pdfABitmap == null) {
                    toolsEngine.renderSinglePagePreview(it, nextA, maxWidthPx = 1400)
                } else st.pdfABitmap
            }
            val bmpB = st.pdfBPath?.let {
                if (nextB != st.pdfBPageIndex || st.pdfBBitmap == null) {
                    toolsEngine.renderSinglePagePreview(it, nextB, maxWidthPx = 1400)
                } else st.pdfBBitmap
            }
            _compareState.update {
                it.copy(
                    isBusy = false,
                    pdfAPageIndex = nextA,
                    pdfABitmap = bmpA,
                    pdfBPageIndex = nextB,
                    pdfBBitmap = bmpB
                )
            }
            refreshCompareDiff()
        }
    }

    private fun refreshCompareDiff() {
        val st = _compareState.value
        val pathA = st.pdfAPath ?: return
        val pathB = st.pdfBPath ?: return
        viewModelScope.launch {
            val txtA = toolsEngine.extractSinglePageText(pathA, st.pdfAPageIndex).getOrDefault("")
            val txtB = toolsEngine.extractSinglePageText(pathB, st.pdfBPageIndex).getOrDefault("")
            val diffs = withContext(Dispatchers.Default) {
                val linesA = txtA.lines().map { it.trim() }.filter { it.isNotEmpty() }
                val linesB = txtB.lines().map { it.trim() }.filter { it.isNotEmpty() }
                val setA = linesA.toSet()
                val setB = linesB.toSet()
                val out = mutableListOf<Pair<String, String>>()
                linesA.filter { it !in setB }.take(40).forEach { out.add("-" to it) }
                linesB.filter { it !in setA }.take(40).forEach { out.add("+" to it) }
                out
            }
            _compareState.update { it.copy(diffLines = diffs) }
        }
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

}
