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
                thumbMap.update { it + (doc.uriString to cachedBmp) }
                return@launch
            }
            val file = runCatching { repository.materializeReadOnlyCopy(Uri.parse(doc.uriString)) }.getOrNull()
                ?: return@launch
            val bmp = toolsEngine.renderFirstPageThumbnail(file.absolutePath, maxWidthPx = 150)
                ?: return@launch
            withContext(Dispatchers.IO) {
                runCatching {
                    FileOutputStream(cacheFile).use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 82, out) }
                }
            }
            thumbMap.update { it + (doc.uriString to bmp) }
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
        val next = when (uiState.value.themeMode) {
            "AMOLED" -> "DARK"
            "DARK" -> "LIGHT"
            else -> "AMOLED"
        }
        viewModelScope.launch {
            prefsRepo.setThemeMode(next)
        }
    }

    override fun onCleared() {
        thumbMap.value.values.forEach { runCatching { if (!it.isRecycled) it.recycle() } }
        super.onCleared()
    }
}
