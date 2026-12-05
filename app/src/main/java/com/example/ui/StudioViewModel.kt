package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.speech.tts.TextToSpeech
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiMessage
import com.example.ai.DocumentAiQuickAction
import com.example.ai.DocumentAiService
import com.example.data.db.AnnotationEntity
import com.example.data.db.AppThemeMode
import com.example.data.db.BookmarkEntity
import com.example.data.db.CollectionEntity
import com.example.data.db.DocumentEntity
import com.example.data.db.DocumentSourceType
import com.example.data.db.OcrLanguage
import com.example.data.db.PageAppearanceMode
import com.example.data.db.ReaderFitMode
import com.example.data.db.ReaderViewMode
import com.example.data.db.SavedSignatureEntity
import com.example.data.db.StudioDatabase
import com.example.data.db.StudioPreferences
import com.example.data.db.StudioRepository
import com.example.data.db.StudioSettings
import com.example.pdf.CompressionPreset
import com.example.pdf.ExportImageFormat
import com.example.pdf.HeaderFooterConfig
import com.example.pdf.PagePlanEntry
import com.example.pdf.PageRangeParser
import com.example.pdf.PageSizePreset
import com.example.pdf.PdfAdvancedOps
import com.example.pdf.PdfComparisonResult
import com.example.pdf.PdfDocumentInfo
import com.example.pdf.PdfEngine
import com.example.pdf.PdfFormFieldModel
import com.example.pdf.PdfMetadata
import com.example.pdf.PdfRenderManager
import com.example.pdf.PdfSignatureEngine
import com.example.pdf.RedactionRect
import com.example.pdf.SearchMatch
import com.example.pdf.SignatureVerificationReport
import com.example.pdf.WatermarkConfig
import com.example.scanner.DocumentQuad
import com.example.scanner.EnhancementMode
import com.example.scanner.ImageEnhancer
import com.example.scanner.OcrDocumentResult
import com.example.scanner.OcrEngine
import com.example.scanner.ScannedPageItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

data class OperationProgress(
    val title: String,
    val detail: String = "",
    val progress: Float? = null, // null = indeterminate
    val isCancellable: Boolean = true
)

data class ActiveDocumentState(
    val entity: DocumentEntity,
    val info: PdfDocumentInfo? = null,
    val currentPage: Int = 0,
    val viewRotationDegrees: Int = 0,
    val unlockedPassword: String? = null,
    val needsPassword: Boolean = false,
    val pageHistory: List<Int> = emptyList(),
    val searchQuery: String = "",
    val searchMatches: List<SearchMatch> = emptyList(),
    val activeSearchMatchIndex: Int = 0,
    val isSearching: Boolean = false,
    val currentPageText: String = "",
    val formFields: List<PdfFormFieldModel> = emptyList(),
    val pendingRedactions: List<RedactionRect> = emptyList(),
    val signatureReport: SignatureVerificationReport? = null,
    val hasUnsavedAnnotationEdits: Boolean = false,
    val isTtsSpeaking: Boolean = false
)

data class StudioUiMessage(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val isError: Boolean = false
)

class StudioViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext: Context = application.applicationContext
    private val db = StudioDatabase.getInstance(appContext)
    val repository = StudioRepository(db)
    val preferences = StudioPreferences(appContext)
    val pdfEngine = PdfEngine(appContext)
    val advancedOps = PdfAdvancedOps(appContext, pdfEngine)
    val signatureEngine = PdfSignatureEngine(appContext)
    val renderManager = PdfRenderManager()
    val ocrEngine = OcrEngine(pdfEngine)
    val aiService = DocumentAiService()

    val documents: StateFlow<List<DocumentEntity>> = repository.allDocuments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val collections: StateFlow<List<CollectionEntity>> = repository.allCollections
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val savedSignatures: StateFlow<List<SavedSignatureEntity>> = repository.savedSignatures
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<StudioSettings> = preferences.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StudioSettings())

    private val _activeDocument = MutableStateFlow<ActiveDocumentState?>(null)
    val activeDocument: StateFlow<ActiveDocumentState?> = _activeDocument.asStateFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val activeAnnotations: StateFlow<List<AnnotationEntity>> = _activeDocument
        .flatMapLatest { active ->
            if (active == null) flowOf(emptyList()) else repository.observeAnnotations(active.entity.id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val activeBookmarks: StateFlow<List<BookmarkEntity>> = _activeDocument
        .flatMapLatest { active ->
            if (active == null) flowOf(emptyList()) else repository.observeBookmarks(active.entity.id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val undoStack = ArrayDeque<AnnotationEntity>()
    private val redoStack = ArrayDeque<AnnotationEntity>()
    private val _canUndoRedo = MutableStateFlow(false to false)
    val canUndoRedo: StateFlow<Pair<Boolean, Boolean>> = _canUndoRedo.asStateFlow()

    private val _operationProgress = MutableStateFlow<OperationProgress?>(null)
    val operationProgress: StateFlow<OperationProgress?> = _operationProgress.asStateFlow()
    private var activeOperationJob: Job? = null

    private val _message = MutableStateFlow<StudioUiMessage?>(null)
    val message: StateFlow<StudioUiMessage?> = _message.asStateFlow()

    // Scanner session state
    private val _scanPages = MutableStateFlow<List<ScannedPageItem>>(emptyList())
    val scanPages: StateFlow<List<ScannedPageItem>> = _scanPages.asStateFlow()

    // OCR latest result
    private val _ocrResult = MutableStateFlow<OcrDocumentResult?>(null)
    val ocrResult: StateFlow<OcrDocumentResult?> = _ocrResult.asStateFlow()

    // Comparison latest result
    private val _comparisonResult = MutableStateFlow<PdfComparisonResult?>(null)
    val comparisonResult: StateFlow<PdfComparisonResult?> = _comparisonResult.asStateFlow()

    // Document AI messages per session
    private val _aiMessages = MutableStateFlow<List<AiMessage>>(emptyList())
    val aiMessages: StateFlow<List<AiMessage>> = _aiMessages.asStateFlow()
    private var aiJob: Job? = null

    private var tts: TextToSpeech? = null
    private var ttsReady = false

    init {
        tts = TextToSpeech(appContext) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                tts?.language = Locale.getDefault()
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    fun postMessage(text: String, isError: Boolean = false) {
        _message.value = StudioUiMessage(text = text, isError = isError)
    }

    fun cancelActiveOperation() {
        activeOperationJob?.cancel()
        activeOperationJob = null
        _operationProgress.value = null
        postMessage("Operation cancelled.")
    }

    // ---- Preferences ----
    fun setThemeMode(mode: AppThemeMode) = viewModelScope.launch { preferences.setThemeMode(mode) }
    fun setPageAppearance(mode: PageAppearanceMode) = viewModelScope.launch { preferences.setPageAppearance(mode) }
    fun setReaderViewMode(mode: ReaderViewMode) = viewModelScope.launch { preferences.setReaderViewMode(mode) }
    fun setReaderFitMode(mode: ReaderFitMode) = viewModelScope.launch { preferences.setReaderFitMode(mode) }
    fun setAiAssistanceEnabled(enabled: Boolean) = viewModelScope.launch { preferences.setAiAssistanceEnabled(enabled) }
    fun acknowledgeAiPrivacy() = viewModelScope.launch { preferences.setAiPrivacyAcknowledged(true) }
    fun setDefaultOcrLanguage(lang: OcrLanguage) = viewModelScope.launch { preferences.setDefaultOcrLanguage(lang) }
    fun setTtsSpeed(speed: Float) = viewModelScope.launch {
        preferences.setTtsSpeed(speed)
        tts?.setSpeechRate(speed)
    }

    // ---- Workspace & Document Import/Creation ----
    fun importPdfFromUri(uri: Uri, onOpened: (Long) -> Unit = {}) {
        viewModelScope.launch {
            _operationProgress.value = OperationProgress("Importing PDF", "Copying safely to local workspace...")
            try {
                val displayName = resolveDisplayName(uri) ?: "Document_${System.currentTimeMillis()}.pdf"
                val safeName = if (displayName.endsWith(".pdf", true)) displayName.dropLast(4) else displayName
                val destFile = pdfEngine.uniqueOutputFile(pdfEngine.documentsDir(), safeName, "pdf")
                withContext(Dispatchers.IO) {
                    appContext.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(destFile).use { output -> input.copyTo(output) }
                    } ?: error("Cannot read selected file. Check document access permissions.")
                }
                val docId = registerLocalPdf(destFile, displayName, uri.toString(), DocumentSourceType.COPY)
                _operationProgress.value = null
                openDocument(docId)
                onOpened(docId)
            } catch (e: Exception) {
                _operationProgress.value = null
                postMessage(e.localizedMessage ?: "Failed to import PDF.", isError = true)
            }
        }
    }

    fun createBlankPdf(title: String, pageCount: Int, preset: PageSizePreset, landscape: Boolean, onOpened: (Long) -> Unit = {}) {
        viewModelScope.launch {
            _operationProgress.value = OperationProgress("Creating PDF", "Generating $pageCount blank page(s)...")
            pdfEngine.createBlankPdf(title, pageCount, preset, landscape)
                .onSuccess { file ->
                    val id = registerLocalPdf(file, file.name, null, DocumentSourceType.CREATED)
                    _operationProgress.value = null
                    openDocument(id)
                    onOpened(id)
                    postMessage("Created ${file.name}")
                }
                .onFailure {
                    _operationProgress.value = null
                    postMessage(it.localizedMessage ?: "Could not create blank PDF.", isError = true)
                }
        }
    }

    fun createTextPdf(title: String, body: String, preset: PageSizePreset, onOpened: (Long) -> Unit = {}) {
        viewModelScope.launch {
            _operationProgress.value = OperationProgress("Creating PDF", "Typesetting text document...")
            pdfEngine.createTextPdf(title, body, preset)
                .onSuccess { file ->
                    val id = registerLocalPdf(file, file.name, null, DocumentSourceType.CREATED)
                    _operationProgress.value = null
                    openDocument(id)
                    onOpened(id)
                    postMessage("Created ${file.name}")
                }
                .onFailure {
                    _operationProgress.value = null
                    postMessage(it.localizedMessage ?: "Could not create PDF.", isError = true)
                }
        }
    }

    fun importImagesToPdf(uris: List<Uri>, title: String, preset: PageSizePreset, onOpened: (Long) -> Unit = {}) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _operationProgress.value = OperationProgress("Converting Images to PDF", "Processing ${uris.size} image(s)...")
            try {
                val bitmaps = withContext(Dispatchers.IO) {
                    uris.mapNotNull { uri ->
                        appContext.contentResolver.openInputStream(uri)?.use { stream ->
                            BitmapFactory.decodeStream(stream)
                        }
                    }
                }
                if (bitmaps.isEmpty()) error("None of the selected images could be decoded.")
                val res = pdfEngine.createPdfFromBitmaps(bitmaps, title.ifBlank { "Images_Document" }, preset, 90)
                bitmaps.forEach { if (!it.isRecycled) it.recycle() }
                res.onSuccess { file ->
                    val id = registerLocalPdf(file, file.name, null, DocumentSourceType.CREATED)
                    _operationProgress.value = null
                    openDocument(id)
                    onOpened(id)
                    postMessage("Created PDF with ${uris.size} page(s).")
                }.onFailure { throw it }
            } catch (e: Exception) {
                _operationProgress.value = null
                postMessage(e.localizedMessage ?: "Image conversion failed.", isError = true)
            }
        }
    }

    suspend fun registerLocalPdf(
        file: File,
        displayName: String,
        originalUri: String?,
        sourceType: DocumentSourceType
    ): Long {
        val inspected = pdfEngine.inspectDocument(file.absolutePath).getOrNull()
        val isPassword = inspected == null && runCatching {
            com.tom_roush.pdfbox.pdmodel.PDDocument.load(file).close()
            false
        }.getOrElse { it is com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException }

        val existing = repository.getDocumentByPath(file.absolutePath)
        val entity = (existing ?: DocumentEntity(
            displayName = displayName,
            filePath = file.absolutePath,
            originalUri = originalUri,
            sourceType = sourceType.name
        )).copy(
            displayName = displayName,
            fileSizeBytes = file.length(),
            pageCount = inspected?.pageCount ?: 0,
            lastOpenedAt = System.currentTimeMillis(),
            lastModifiedAt = file.lastModified(),
            isPasswordProtected = isPassword || (inspected?.isEncrypted == true),
            hasSignatures = inspected?.hasSignatures == true,
            hasSearchableText = inspected?.hasSearchableText ?: true
        )
        return repository.upsertDocument(entity)
    }

    fun openDocument(documentId: Long, password: String? = null) {
        viewModelScope.launch {
            stopTts()
            val entity = repository.getDocumentById(documentId) ?: run {
                postMessage("Document entry not found.", isError = true)
                return@launch
            }
            val file = File(entity.filePath)
            if (!file.exists()) {
                postMessage("File '${entity.displayName}' was moved or deleted from storage.", isError = true)
                return@launch
            }

            undoStack.clear()
            redoStack.clear()
            syncUndoRedoFlags()
            _aiMessages.value = emptyList()

            val infoRes = pdfEngine.inspectDocument(entity.filePath, password)
            if (infoRes.isFailure) {
                val err = infoRes.exceptionOrNull()
                if (err is com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException ||
                    err?.message?.contains("password", ignoreCase = true) == true
                ) {
                    _activeDocument.value = ActiveDocumentState(
                        entity = entity,
                        needsPassword = true
                    )
                    return@launch
                } else {
                    postMessage(err?.localizedMessage ?: "Unable to open PDF. The file may be corrupted.", isError = true)
                    return@launch
                }
            }

            val info = infoRes.getOrThrow()
            val startPage = entity.lastPageIndex.coerceIn(0, (info.pageCount - 1).coerceAtLeast(0))
            repository.updateDocument(
                entity.copy(
                    pageCount = info.pageCount,
                    fileSizeBytes = file.length(),
                    lastOpenedAt = System.currentTimeMillis(),
                    isPasswordProtected = info.isEncrypted,
                    hasSignatures = info.hasSignatures,
                    hasSearchableText = info.hasSearchableText
                )
            )

            // If unlocked with a password, render via a decrypted temp copy in cache so Android PdfRenderer can render it
            var renderPath = entity.filePath
            if (password != null && info.isEncrypted) {
                val tempUnlocked = File(appContext.cacheDir, "view_unlocked_${entity.id}.pdf")
                advancedOps.unlockAndSaveCopy(entity.filePath, password, tempUnlocked).onSuccess {
                    renderPath = it.absolutePath
                }
            }

            renderManager.open(renderPath)
            val pageText = pdfEngine.extractPageText(entity.filePath, startPage, password).getOrDefault("")
            val fields = advancedOps.readFormFields(entity.filePath, password).getOrDefault(emptyList())
            val sigReport = if (info.hasSignatures) {
                signatureEngine.verifySignatures(entity.filePath, password).getOrNull()
            } else null

            _activeDocument.value = ActiveDocumentState(
                entity = entity.copy(filePath = renderPath, pageCount = info.pageCount),
                info = info.copy(filePath = entity.filePath),
                currentPage = startPage,
                unlockedPassword = password,
                needsPassword = false,
                currentPageText = pageText,
                formFields = fields,
                signatureReport = sigReport
            )
        }
    }

    fun closeActiveDocument() {
        stopTts()
        _activeDocument.value = null
    }

    fun goToPage(pageIndex: Int, recordHistory: Boolean = true) {
        val current = _activeDocument.value ?: return
        val maxPage = (current.info?.pageCount ?: current.entity.pageCount).coerceAtLeast(1) - 1
        val target = pageIndex.coerceIn(0, maxPage)
        if (target == current.currentPage) return

        val updatedHistory = if (recordHistory) {
            (current.pageHistory + current.currentPage).takeLast(25)
        } else current.pageHistory

        _activeDocument.update {
            it?.copy(currentPage = target, pageHistory = updatedHistory)
        }
        viewModelScope.launch {
            repository.updateReadingPosition(current.entity.id, target)
            val realPath = current.info?.filePath ?: current.entity.filePath
            val txt = pdfEngine.extractPageText(realPath, target, current.unlockedPassword).getOrDefault("")
            _activeDocument.update { it?.copy(currentPageText = txt) }
        }
    }

    fun navigateBackInPageHistory() {
        val current = _activeDocument.value ?: return
        val prev = current.pageHistory.lastOrNull() ?: return
        _activeDocument.update { it?.copy(pageHistory = current.pageHistory.dropLast(1)) }
        goToPage(prev, recordHistory = false)
    }

    fun rotateViewOnly() {
        _activeDocument.update { state ->
            state?.copy(viewRotationDegrees = (state.viewRotationDegrees + 90) % 360)
        }
    }

    // ---- Search ----
    fun searchActiveDocument(query: String) {
        val current = _activeDocument.value ?: return
        if (query.isBlank()) {
            _activeDocument.update { it?.copy(searchQuery = "", searchMatches = emptyList(), activeSearchMatchIndex = 0) }
            return
        }
        viewModelScope.launch {
            _activeDocument.update { it?.copy(searchQuery = query, isSearching = true) }
            val realPath = current.info?.filePath ?: current.entity.filePath
            pdfEngine.searchDocument(realPath, query, current.unlockedPassword)
                .onSuccess { matches ->
                    _activeDocument.update {
                        it?.copy(searchMatches = matches, activeSearchMatchIndex = 0, isSearching = false)
                    }
                    if (matches.isNotEmpty()) {
                        goToPage(matches.first().pageIndex)
                    } else if (current.info?.hasSearchableText == false) {
                        postMessage("No searchable text detected — this appears to be a scanned PDF. Use OCR to make it searchable.")
                    }
                }
                .onFailure {
                    _activeDocument.update { s -> s?.copy(isSearching = false) }
                    postMessage(it.localizedMessage ?: "Search failed.", isError = true)
                }
        }
    }

    fun stepSearchMatch(delta: Int) {
        val current = _activeDocument.value ?: return
        if (current.searchMatches.isEmpty()) return
        val next = (current.activeSearchMatchIndex + delta + current.searchMatches.size) % current.searchMatches.size
        _activeDocument.update { it?.copy(activeSearchMatchIndex = next) }
        goToPage(current.searchMatches[next].pageIndex)
    }

    // ---- TTS Read Aloud ----
    fun toggleReadAloud() {
        val current = _activeDocument.value ?: return
        if (current.isTtsSpeaking) {
            stopTts()
            return
        }
        if (!ttsReady) {
            postMessage("Text-to-Speech engine is initializing. Try again in a moment.")
            return
        }
        val text = current.currentPageText.trim()
        if (text.isEmpty()) {
            postMessage("No readable text on page ${current.currentPage + 1}. Run OCR for scanned pages.")
            return
        }
        tts?.setSpeechRate(settings.value.ttsSpeed)
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "page_${current.currentPage}")
        _activeDocument.update { it?.copy(isTtsSpeaking = true) }
    }

    fun stopTts() {
        tts?.stop()
        _activeDocument.update { it?.copy(isTtsSpeaking = false) }
    }

    // ---- Annotations & Undo/Redo ----
    fun addAnnotation(annotation: AnnotationEntity) {
        viewModelScope.launch {
            val insertedId = repository.addAnnotation(annotation)
            undoStack.addLast(annotation.copy(id = insertedId))
            redoStack.clear()
            syncUndoRedoFlags()
            _activeDocument.update { it?.copy(hasUnsavedAnnotationEdits = true) }
            // Save lightweight recovery marker
            _activeDocument.value?.entity?.id?.let { docId ->
                repository.updateRecovery(docId, true, "annotations_pending")
            }
        }
    }

    fun undoAnnotation() {
        val last = undoStack.removeLastOrNull() ?: return
        viewModelScope.launch {
            repository.deleteAnnotation(last.id)
            redoStack.addLast(last)
            syncUndoRedoFlags()
        }
    }

    fun redoAnnotation() {
        val next = redoStack.removeLastOrNull() ?: return
        viewModelScope.launch {
            val newId = repository.addAnnotation(next.copy(id = 0))
            undoStack.addLast(next.copy(id = newId))
            syncUndoRedoFlags()
        }
    }

    fun deleteAnnotation(id: Long) = viewModelScope.launch {
        repository.deleteAnnotation(id)
    }

    fun toggleAnnotationResolved(ann: AnnotationEntity) = viewModelScope.launch {
        val nextStatus = if (ann.status == "RESOLVED") "OPEN" else "RESOLVED"
        repository.updateAnnotation(ann.copy(status = nextStatus, modifiedAt = System.currentTimeMillis()))
    }

    private fun syncUndoRedoFlags() {
        _canUndoRedo.value = undoStack.isNotEmpty() to redoStack.isNotEmpty()
    }

    fun saveAnnotationsToPdf(replaceOriginal: Boolean, customName: String? = null) {
        val active = _activeDocument.value ?: return
        val realPath = active.info?.filePath ?: active.entity.filePath
        viewModelScope.launch {
            _operationProgress.value = OperationProgress("Saving PDF", "Writing annotations safely...")
            val anns = repository.getAnnotations(active.entity.id)
            val targetFile = if (replaceOriginal) {
                File(realPath)
            } else {
                val base = customName?.takeIf { it.isNotBlank() } ?: "${File(realPath).nameWithoutExtension}_annotated"
                pdfEngine.uniqueOutputFile(pdfEngine.documentsDir(), base)
            }
            val tmpOut = File(appContext.cacheDir, "save_tmp_${System.currentTimeMillis()}.pdf")
            pdfEngine.bakeAnnotationsToPdf(realPath, anns, tmpOut, active.unlockedPassword)
                .onSuccess { baked ->
                    withContext(Dispatchers.IO) {
                        baked.copyTo(targetFile, overwrite = true)
                        baked.delete()
                    }
                    renderManager.invalidateCache()
                    if (replaceOriginal) {
                        repository.clearAnnotations(active.entity.id)
                        repository.updateRecovery(active.entity.id, false, null)
                        openDocument(active.entity.id, active.unlockedPassword)
                        postMessage("Saved changes to ${targetFile.name}")
                    } else {
                        val newId = registerLocalPdf(targetFile, targetFile.name, null, DocumentSourceType.COPY)
                        repository.updateRecovery(active.entity.id, false, null)
                        openDocument(newId)
                        postMessage("Saved copy as ${targetFile.name} (original preserved)")
                    }
                    _operationProgress.value = null
                }
                .onFailure {
                    tmpOut.delete()
                    _operationProgress.value = null
                    postMessage(it.localizedMessage ?: "Failed to save annotated PDF.", isError = true)
                }
        }
    }

    // ---- Bookmarks, Favorites, Collections ----
    fun addBookmark(title: String, pageIndex: Int) {
        val active = _activeDocument.value ?: return
        viewModelScope.launch {
            repository.addBookmark(
                BookmarkEntity(
                    documentId = active.entity.id,
                    title = title.ifBlank { "Page ${pageIndex + 1}" },
                    pageIndex = pageIndex
                )
            )
            postMessage("Bookmark added for page ${pageIndex + 1}")
        }
    }

    fun deleteBookmark(id: Long) = viewModelScope.launch { repository.deleteBookmark(id) }

    fun toggleFavorite(doc: DocumentEntity) = viewModelScope.launch {
        repository.setFavorite(doc.id, !doc.isFavorite)
    }

    fun createCollection(name: String, colorTag: Long) = viewModelScope.launch {
        if (name.isNotBlank()) repository.createCollection(name.trim(), colorTag)
    }

    fun deleteCollection(id: Long) = viewModelScope.launch { repository.deleteCollection(id) }

    fun assignCollection(docId: Long, collectionId: Long?) = viewModelScope.launch {
        repository.setCollection(docId, collectionId)
    }

    fun removeFromWorkspace(doc: DocumentEntity, deleteLocalFile: Boolean) = viewModelScope.launch {
        if (_activeDocument.value?.entity?.id == doc.id) {
            closeActiveDocument()
        }
        repository.removeDocumentRecord(doc.id)
        if (deleteLocalFile) {
            withContext(Dispatchers.IO) { File(doc.filePath).delete() }
            postMessage("Deleted ${doc.displayName}")
        } else {
            postMessage("Removed ${doc.displayName} from workspace list (file kept)")
        }
    }

    // ---- Metadata & Forms ----
    fun saveMetadata(metadata: PdfMetadata, replaceOriginal: Boolean) {
        val active = _activeDocument.value ?: return
        val realPath = active.info?.filePath ?: active.entity.filePath
        viewModelScope.launch {
            _operationProgress.value = OperationProgress("Updating Metadata", "Saving document properties...")
            val outFile = if (replaceOriginal) File(realPath)
            else pdfEngine.uniqueOutputFile(pdfEngine.documentsDir(), "${File(realPath).nameWithoutExtension}_meta")
            val tmp = File(appContext.cacheDir, "meta_${System.currentTimeMillis()}.pdf")
            advancedOps.updateMetadata(realPath, metadata, tmp, active.unlockedPassword)
                .onSuccess {
                    withContext(Dispatchers.IO) { it.copyTo(outFile, overwrite = true); it.delete() }
                    val targetId = if (replaceOriginal) active.entity.id
                    else registerLocalPdf(outFile, outFile.name, null, DocumentSourceType.COPY)
                    _operationProgress.value = null
                    openDocument(targetId, active.unlockedPassword)
                    postMessage("Metadata saved to ${outFile.name}")
                }
                .onFailure {
                    tmp.delete()
                    _operationProgress.value = null
                    postMessage(it.localizedMessage ?: "Failed to update metadata.", isError = true)
                }
        }
    }

    fun saveFormFields(updatedFields: List<PdfFormFieldModel>, replaceOriginal: Boolean) {
        val active = _activeDocument.value ?: return
        val realPath = active.info?.filePath ?: active.entity.filePath
        viewModelScope.launch {
            _operationProgress.value = OperationProgress("Saving Form", "Preserving AcroForm field values...")
            val outFile = if (replaceOriginal) File(realPath)
            else pdfEngine.uniqueOutputFile(pdfEngine.documentsDir(), "${File(realPath).nameWithoutExtension}_filled")
            val tmp = File(appContext.cacheDir, "form_${System.currentTimeMillis()}.pdf")
            advancedOps.saveFormFields(realPath, updatedFields, tmp, active.unlockedPassword)
                .onSuccess {
                    withContext(Dispatchers.IO) { it.copyTo(outFile, overwrite = true); it.delete() }
                    renderManager.invalidateCache()
                    val id = if (replaceOriginal) active.entity.id
                    else registerLocalPdf(outFile, outFile.name, null, DocumentSourceType.COPY)
                    _operationProgress.value = null
                    openDocument(id, active.unlockedPassword)
                    postMessage("Form values saved to ${outFile.name}")
                }
                .onFailure {
                    tmp.delete()
                    _operationProgress.value = null
                    postMessage(it.localizedMessage ?: "Failed to save form fields.", isError = true)
                }
        }
    }

    // ---- Page Organization, Merge, Split ----
    fun applyPageOrganization(plan: List<PagePlanEntry>, replaceOriginal: Boolean, onDone: (Long) -> Unit = {}) {
        val active = _activeDocument.value ?: return
        val realPath = active.info?.filePath ?: active.entity.filePath
        viewModelScope.launch {
            _operationProgress.value = OperationProgress("Organizing Pages", "Rebuilding ${plan.size} page(s)...")
            val outFile = if (replaceOriginal) File(realPath)
            else pdfEngine.uniqueOutputFile(pdfEngine.documentsDir(), "${File(realPath).nameWithoutExtension}_organized")
            val tmp = File(appContext.cacheDir, "org_${System.currentTimeMillis()}.pdf")
            pdfEngine.organizePages(realPath, plan, tmp, active.unlockedPassword)
                .onSuccess {
                    withContext(Dispatchers.IO) { it.copyTo(outFile, overwrite = true); it.delete() }
                    renderManager.invalidateCache()
                    val id = if (replaceOriginal) active.entity.id
                    else registerLocalPdf(outFile, outFile.name, null, DocumentSourceType.COPY)
                    _operationProgress.value = null
                    openDocument(id, active.unlockedPassword)
                    onDone(id)
                    postMessage("Page order verified and saved (${plan.size} pages).")
                }
                .onFailure {
                    tmp.delete()
                    _operationProgress.value = null
                    postMessage(it.localizedMessage ?: "Page organization failed.", isError = true)
                }
        }
    }

    fun mergeDocuments(docIds: List<Long>, outputName: String, onOpened: (Long) -> Unit = {}) {
        viewModelScope.launch {
            _operationProgress.value = OperationProgress("Merging PDFs", "Combining ${docIds.size} documents...")
            val paths = docIds.mapNotNull { repository.getDocumentById(it)?.filePath }
            pdfEngine.mergePdfs(paths, outputName.ifBlank { "Merged_Document" })
                .onSuccess { file ->
                    val id = registerLocalPdf(file, file.name, null, DocumentSourceType.CREATED)
                    _operationProgress.value = null
                    openDocument(id)
                    onOpened(id)
                    postMessage("Merged into ${file.name}")
                }
                .onFailure {
                    _operationProgress.value = null
                    postMessage(it.localizedMessage ?: "Merge failed.", isError = true)
                }
        }
    }

    fun splitDocument(docId: Long, rangeExpression: String, outputName: String, onOpened: (Long) -> Unit = {}) {
        viewModelScope.launch {
            val doc = repository.getDocumentById(docId) ?: return@launch
            val pages = PageRangeParser.parse(rangeExpression, doc.pageCount.coerceAtLeast(1))
            if (pages.isEmpty()) {
                postMessage("Enter a valid page range such as 1-3, 5.", isError = true)
                return@launch
            }
            _operationProgress.value = OperationProgress("Extracting Pages", "Extracting ${pages.size} page(s)...")
            pdfEngine.extractOrSplitPages(doc.filePath, pages, outputName.ifBlank { "${File(doc.filePath).nameWithoutExtension}_extract" })
                .onSuccess { file ->
                    val id = registerLocalPdf(file, file.name, null, DocumentSourceType.CREATED)
                    _operationProgress.value = null
                    openDocument(id)
                    onOpened(id)
                    postMessage("Extracted ${pages.size} page(s) to ${file.name}")
                }
                .onFailure {
                    _operationProgress.value = null
                    postMessage(it.localizedMessage ?: "Split failed.", isError = true)
                }
        }
    }

    // ---- Watermark, Headers/Footers, Security, Redaction, Compression, Export, Compare ----
    fun applyWatermarkAndHeaders(
        docId: Long,
        watermark: WatermarkConfig?,
        headerFooter: HeaderFooterConfig?,
        pageRangeExpr: String,
        onOpened: (Long) -> Unit = {}
    ) {
        viewModelScope.launch {
            val doc = repository.getDocumentById(docId) ?: return@launch
            val indices = PageRangeParser.parse(pageRangeExpr, doc.pageCount.coerceAtLeast(1))
            _operationProgress.value = OperationProgress("Applying Design Elements", "Updating ${indices.size} page(s)...")
            val out = pdfEngine.uniqueOutputFile(pdfEngine.documentsDir(), "${File(doc.filePath).nameWithoutExtension}_styled")
            advancedOps.applyWatermarkAndHeaders(doc.filePath, watermark, headerFooter, indices, out)
                .onSuccess { file ->
                    val id = registerLocalPdf(file, file.name, null, DocumentSourceType.COPY)
                    _operationProgress.value = null
                    openDocument(id)
                    onOpened(id)
                    postMessage("Applied design elements to ${file.name} (original preserved).")
                }
                .onFailure {
                    _operationProgress.value = null
                    postMessage(it.localizedMessage ?: "Operation failed.", isError = true)
                }
        }
    }

    fun protectDocument(
        docId: Long,
        userPass: String,
        ownerPass: String,
        allowPrint: Boolean,
        allowCopy: Boolean,
        allowModify: Boolean
    ) {
        viewModelScope.launch {
            val doc = repository.getDocumentById(docId) ?: return@launch
            _operationProgress.value = OperationProgress("Encrypting PDF", "Applying 128-bit password protection...")
            val out = pdfEngine.uniqueOutputFile(pdfEngine.documentsDir(), "${File(doc.filePath).nameWithoutExtension}_protected")
            advancedOps.protectWithPassword(doc.filePath, userPass, ownerPass, allowPrint, allowCopy, allowModify, out)
                .onSuccess { file ->
                    registerLocalPdf(file, file.name, null, DocumentSourceType.COPY)
                    _operationProgress.value = null
                    postMessage("Saved password-protected copy: ${file.name}")
                }
                .onFailure {
                    _operationProgress.value = null
                    postMessage(it.localizedMessage ?: "Protection failed.", isError = true)
                }
        }
    }

    fun sanitizeDocument(docId: Long, removeMeta: Boolean, removeAnn: Boolean, removeAttach: Boolean, onOpened: (Long) -> Unit = {}) {
        viewModelScope.launch {
            val doc = repository.getDocumentById(docId) ?: return@launch
            _operationProgress.value = OperationProgress("Sanitizing PDF", "Removing selected hidden metadata & objects...")
            val out = pdfEngine.uniqueOutputFile(pdfEngine.documentsDir(), "${File(doc.filePath).nameWithoutExtension}_sanitized")
            advancedOps.sanitizeDocument(doc.filePath, removeMeta, removeAnn, removeAttach, out)
                .onSuccess { file ->
                    val id = registerLocalPdf(file, file.name, null, DocumentSourceType.COPY)
                    _operationProgress.value = null
                    openDocument(id)
                    onOpened(id)
                    postMessage("Saved sanitized copy: ${file.name}")
                }
                .onFailure {
                    _operationProgress.value = null
                    postMessage(it.localizedMessage ?: "Sanitization failed.", isError = true)
                }
        }
    }

    fun addPendingRedaction(rect: RedactionRect) {
        _activeDocument.update { state ->
            state?.copy(pendingRedactions = state.pendingRedactions + rect)
        }
    }

    fun clearPendingRedactions() {
        _activeDocument.update { it?.copy(pendingRedactions = emptyList()) }
    }

    fun commitPermanentRedactions(onOpened: (Long) -> Unit = {}) {
        val active = _activeDocument.value ?: return
        val regions = active.pendingRedactions
        if (regions.isEmpty()) {
            postMessage("Draw or mark at least one redaction area first.", isError = true)
            return
        }
        val realPath = active.info?.filePath ?: active.entity.filePath
        viewModelScope.launch {
            _operationProgress.value = OperationProgress(
                "Applying Permanent Redaction",
                "Rasterizing redacted pages and stripping underlying text streams..."
            )
            val out = pdfEngine.uniqueOutputFile(pdfEngine.documentsDir(), "${File(realPath).nameWithoutExtension}_redacted")
            advancedOps.applyPermanentRedaction(realPath, regions, out, active.unlockedPassword)
                .onSuccess { file ->
                    val id = registerLocalPdf(file, file.name, null, DocumentSourceType.COPY)
                    _operationProgress.value = null
                    openDocument(id)
                    onOpened(id)
                    postMessage("Permanent redaction applied to ${file.name}. Original file preserved.")
                }
                .onFailure {
                    _operationProgress.value = null
                    postMessage(it.localizedMessage ?: "Redaction failed.", isError = true)
                }
        }
    }

    fun compressDocument(docId: Long, targetDpi: Int, jpegQuality: Int, onOpened: (Long) -> Unit = {}) {
        activeOperationJob = viewModelScope.launch {
            val doc = repository.getDocumentById(docId) ?: return@launch
            _operationProgress.value = OperationProgress("Optimizing PDF", "Compressing pages at $targetDpi DPI...", 0f)
            val out = pdfEngine.uniqueOutputFile(pdfEngine.documentsDir(), "${File(doc.filePath).nameWithoutExtension}_optimized")
            advancedOps.compressPdf(doc.filePath, targetDpi, jpegQuality, out) { p ->
                _operationProgress.value = OperationProgress("Optimizing PDF", "${(p * 100).toInt()}% complete", p)
            }.onSuccess { (before, after) ->
                val id = registerLocalPdf(out, out.name, null, DocumentSourceType.COPY)
                _operationProgress.value = null
                openDocument(id)
                onOpened(id)
                val savedPct = if (before > 0) (((before - after).toFloat() / before) * 100f).toInt() else 0
                postMessage("Saved ${out.name}: ${formatBytes(before)} → ${formatBytes(after)} (${if (savedPct >= 0) "-$savedPct%" else "+${-savedPct}%"})")
            }.onFailure {
                _operationProgress.value = null
                if (it !is CancellationException) {
                    postMessage(it.localizedMessage ?: "Compression failed.", isError = true)
                }
            }
        }
    }

    fun exportToImages(docId: Long, rangeExpr: String, format: ExportImageFormat, dpi: Int, quality: Int) {
        activeOperationJob = viewModelScope.launch {
            val doc = repository.getDocumentById(docId) ?: return@launch
            val indices = PageRangeParser.parse(rangeExpr, doc.pageCount.coerceAtLeast(1))
            _operationProgress.value = OperationProgress("Exporting ${format.ext.uppercase()}", "Rendering ${indices.size} page(s)...", 0f)
            advancedOps.exportPagesToImages(doc.filePath, indices, format, dpi, quality) { p ->
                _operationProgress.value = OperationProgress("Exporting ${format.ext.uppercase()}", "${(p * 100).toInt()}%", p)
            }.onSuccess { files ->
                _operationProgress.value = null
                postMessage("Exported ${files.size} ${format.ext.uppercase()} file(s) to app exports folder.")
            }.onFailure {
                _operationProgress.value = null
                postMessage(it.localizedMessage ?: "Export failed.", isError = true)
            }
        }
    }

    fun exportToText(docId: Long) {
        viewModelScope.launch {
            val doc = repository.getDocumentById(docId) ?: return@launch
            _operationProgress.value = OperationProgress("Exporting Text", "Extracting page text...")
            advancedOps.exportToText(doc.filePath)
                .onSuccess { file ->
                    _operationProgress.value = null
                    postMessage("Exported plain text to ${file.name}")
                }
                .onFailure {
                    _operationProgress.value = null
                    postMessage(it.localizedMessage ?: "Text export failed.", isError = true)
                }
        }
    }

    fun compareDocuments(docAId: Long, docBId: Long) {
        viewModelScope.launch {
            val a = repository.getDocumentById(docAId) ?: return@launch
            val b = repository.getDocumentById(docBId) ?: return@launch
            _operationProgress.value = OperationProgress("Comparing PDFs", "Analyzing text differences page by page...")
            advancedOps.compareTwoPdfs(a.filePath, b.filePath)
                .onSuccess { res ->
                    _comparisonResult.value = res
                    _operationProgress.value = null
                }
                .onFailure {
                    _operationProgress.value = null
                    postMessage(it.localizedMessage ?: "Comparison failed.", isError = true)
                }
        }
    }

    // ---- Digital Signatures ----
    fun verifyDocumentSignatures(docId: Long, onResult: (SignatureVerificationReport) -> Unit = {}) {
        viewModelScope.launch {
            val doc = repository.getDocumentById(docId) ?: return@launch
            _operationProgress.value = OperationProgress("Verifying Signatures", "Checking cryptographic digest, byte ranges & CA trust...")
            signatureEngine.verifySignatures(doc.filePath)
                .onSuccess { report ->
                    _operationProgress.value = null
                    if (_activeDocument.value?.entity?.id == docId) {
                        _activeDocument.update { it?.copy(signatureReport = report) }
                    }
                    onResult(report)
                }
                .onFailure {
                    _operationProgress.value = null
                    postMessage(it.localizedMessage ?: "Verification failed.", isError = true)
                }
        }
    }

    fun signPdfCryptographically(
        docId: Long,
        p12Uri: Uri?,
        p12Password: String,
        useGeneratedSelfSignedCert: Boolean,
        signerName: String,
        organization: String,
        reason: String,
        location: String,
        onSigned: (Long, SignatureVerificationReport?) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch {
            val doc = repository.getDocumentById(docId) ?: return@launch
            _operationProgress.value = OperationProgress("Digital Signing", "Computing CMS PKCS#7 cryptographic signature...")
            try {
                val p12File = if (useGeneratedSelfSignedCert) {
                    signatureEngine.generateLocalTestCertificate(signerName, organization, p12Password.ifBlank { "studio" }).getOrThrow()
                } else {
                    val uri = p12Uri ?: error("Select a PKCS#12 (.p12 / .pfx) certificate file.")
                    val tmpCert = File(appContext.cacheDir, "import_cert_${System.currentTimeMillis()}.p12")
                    withContext(Dispatchers.IO) {
                        appContext.contentResolver.openInputStream(uri)?.use { input ->
                            FileOutputStream(tmpCert).use { output -> input.copyTo(output) }
                        } ?: error("Cannot read selected certificate file.")
                    }
                    tmpCert
                }
                val outFile = pdfEngine.uniqueOutputFile(pdfEngine.documentsDir(), "${File(doc.filePath).nameWithoutExtension}_signed")
                val effectivePass = if (useGeneratedSelfSignedCert) p12Password.ifBlank { "studio" } else p12Password
                signatureEngine.signPdfWithPkcs12(
                    sourcePath = doc.filePath,
                    p12File = p12File,
                    p12Password = effectivePass,
                    signerName = signerName,
                    reason = reason,
                    location = location,
                    outputFile = outFile
                ).getOrThrow()

                val newId = registerLocalPdf(outFile, outFile.name, null, DocumentSourceType.COPY)
                val report = signatureEngine.verifySignatures(outFile.absolutePath).getOrNull()
                _operationProgress.value = null
                openDocument(newId)
                onSigned(newId, report)
                postMessage("Signed copy saved: ${outFile.name}")
            } catch (e: Exception) {
                _operationProgress.value = null
                postMessage(e.localizedMessage ?: "Digital signing failed. Verify certificate password.", isError = true)
            }
        }
    }

    fun saveVisualSignatureBitmap(label: String, bitmap: Bitmap) {
        viewModelScope.launch(Dispatchers.IO) {
            val out = File(pdfEngine.signaturesDir(), "sig_${System.currentTimeMillis()}.png")
            FileOutputStream(out).use { fos -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos) }
            repository.addSavedSignature(label.ifBlank { "Signature" }, out.absolutePath)
            withContext(Dispatchers.Main) {
                postMessage("Saved reusable visual signature.")
            }
        }
    }

    fun deleteVisualSignature(sig: SavedSignatureEntity) = viewModelScope.launch {
        repository.deleteSavedSignature(sig.id)
        withContext(Dispatchers.IO) { File(sig.imagePath).delete() }
    }

    // ---- Scanner Session & OCR ----
    fun addCapturedScanBitmap(bitmap: Bitmap) {
        viewModelScope.launch(Dispatchers.IO) {
            val id = UUID.randomUUID().toString()
            val origFile = File(pdfEngine.scansDir(), "orig_$id.jpg")
            FileOutputStream(origFile).use { fos -> bitmap.compress(Bitmap.CompressFormat.JPEG, 95, fos) }

            val quad = ImageEnhancer.detectDocumentQuad(bitmap)
            val quality = ImageEnhancer.assessImageQuality(bitmap)
            val cropped = ImageEnhancer.applyPerspectiveCrop(bitmap, quad)
            val enhanced = ImageEnhancer.applyEnhancement(cropped, EnhancementMode.AUTO)
            if (cropped != enhanced) cropped.recycle()

            val procFile = File(pdfEngine.scansDir(), "proc_$id.jpg")
            FileOutputStream(procFile).use { fos -> enhanced.compress(Bitmap.CompressFormat.JPEG, 92, fos) }
            enhanced.recycle()

            val item = ScannedPageItem(
                id = id,
                originalPath = origFile.absolutePath,
                processedPath = procFile.absolutePath,
                quad = quad,
                mode = EnhancementMode.AUTO,
                quality = quality
            )
            _scanPages.update { it + item }
        }
    }

    fun importImagesIntoScanner(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _operationProgress.value = OperationProgress("Importing Scans", "Detecting page edges & enhancing ${uris.size} photo(s)...")
            withContext(Dispatchers.IO) {
                uris.forEach { uri ->
                    val bmp = appContext.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                    if (bmp != null) {
                        val id = UUID.randomUUID().toString()
                        val origFile = File(pdfEngine.scansDir(), "orig_$id.jpg")
                        FileOutputStream(origFile).use { fos -> bmp.compress(Bitmap.CompressFormat.JPEG, 95, fos) }
                        val quad = ImageEnhancer.detectDocumentQuad(bmp)
                        val quality = ImageEnhancer.assessImageQuality(bmp)
                        val cropped = ImageEnhancer.applyPerspectiveCrop(bmp, quad)
                        val enhanced = ImageEnhancer.applyEnhancement(cropped, EnhancementMode.AUTO)
                        if (cropped != enhanced) cropped.recycle()
                        bmp.recycle()
                        val procFile = File(pdfEngine.scansDir(), "proc_$id.jpg")
                        FileOutputStream(procFile).use { fos -> enhanced.compress(Bitmap.CompressFormat.JPEG, 92, fos) }
                        enhanced.recycle()
                        _scanPages.update {
                            it + ScannedPageItem(
                                id = id,
                                originalPath = origFile.absolutePath,
                                processedPath = procFile.absolutePath,
                                quad = quad,
                                mode = EnhancementMode.AUTO,
                                quality = quality
                            )
                        }
                    }
                }
            }
            _operationProgress.value = null
        }
    }

    fun updateScanPage(
        pageId: String,
        quad: DocumentQuad? = null,
        mode: EnhancementMode? = null,
        rotationDegrees: Int? = null,
        brightnessOffset: Float? = null,
        contrastMultiplier: Float? = null
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = _scanPages.value.firstOrNull { it.id == pageId } ?: return@launch
            val updated = current.copy(
                quad = quad ?: current.quad,
                mode = mode ?: current.mode,
                rotationDegrees = rotationDegrees ?: current.rotationDegrees,
                brightnessOffset = brightnessOffset ?: current.brightnessOffset,
                contrastMultiplier = contrastMultiplier ?: current.contrastMultiplier
            )
            val origBmp = BitmapFactory.decodeFile(updated.originalPath) ?: return@launch
            val cropped = ImageEnhancer.applyPerspectiveCrop(origBmp, updated.quad)
            origBmp.recycle()
            val rotated = ImageEnhancer.rotateBitmap(cropped, updated.rotationDegrees)
            if (rotated != cropped) cropped.recycle()
            val enhanced = ImageEnhancer.applyEnhancement(
                rotated,
                updated.mode,
                updated.brightnessOffset,
                updated.contrastMultiplier
            )
            if (enhanced != rotated) rotated.recycle()

            val newProc = File(pdfEngine.scansDir(), "proc_${updated.id}_${System.currentTimeMillis()}.jpg")
            FileOutputStream(newProc).use { fos -> enhanced.compress(Bitmap.CompressFormat.JPEG, 92, fos) }
            enhanced.recycle()
            File(current.processedPath).delete()

            _scanPages.update { list ->
                list.map { if (it.id == pageId) updated.copy(processedPath = newProc.absolutePath) else it }
            }
        }
    }

    fun deleteScanPage(pageId: String) {
        _scanPages.update { list -> list.filterNot { it.id == pageId } }
    }

    fun moveScanPage(fromIndex: Int, toIndex: Int) {
        _scanPages.update { list ->
            if (fromIndex !in list.indices || toIndex !in list.indices) return@update list
            val mutable = list.toMutableList()
            val item = mutable.removeAt(fromIndex)
            mutable.add(toIndex, item)
            mutable
        }
    }

    fun clearScanSession() {
        _scanPages.value = emptyList()
    }

    fun saveScanSessionToPdf(
        outputName: String,
        pageSize: PageSizePreset,
        jpegQuality: Int,
        runOcrForSearchablePdf: Boolean,
        ocrLanguage: OcrLanguage,
        onSaved: (Long) -> Unit = {}
    ) {
        val pages = _scanPages.value
        if (pages.isEmpty()) {
            postMessage("Capture or import at least one page first.", isError = true)
            return
        }
        activeOperationJob = viewModelScope.launch {
            _operationProgress.value = OperationProgress("Saving Scan Session", "Preparing ${pages.size} page(s)...", 0.1f)
            val bitmaps = mutableListOf<Bitmap>()
            try {
                withContext(Dispatchers.IO) {
                    pages.forEach { p ->
                        BitmapFactory.decodeFile(p.processedPath)?.let { bitmaps.add(it) }
                    }
                }
                val ocrLayers = if (runOcrForSearchablePdf) {
                    bitmaps.mapIndexed { idx, bmp ->
                        _operationProgress.value = OperationProgress(
                            "Running On-Device OCR",
                            "Page ${idx + 1} of ${bitmaps.size} (${ocrLanguage.label})...",
                            (idx + 0.5f) / bitmaps.size
                        )
                        ocrEngine.recognizeBitmap(bmp, ocrLanguage, idx).boxes
                    }
                } else null

                _operationProgress.value = OperationProgress("Building PDF", "Writing final pages...", 0.9f)
                val outFile = pdfEngine.createPdfFromBitmaps(
                    bitmaps = bitmaps,
                    outputName = outputName.ifBlank { "Scan_${System.currentTimeMillis() % 10000}" },
                    pageSize = pageSize,
                    jpegQuality = jpegQuality,
                    ocrLayers = ocrLayers
                ).getOrThrow()

                val id = registerLocalPdf(outFile, outFile.name, null, DocumentSourceType.SCANNED)
                _scanPages.value = emptyList()
                _operationProgress.value = null
                openDocument(id)
                onSaved(id)
                postMessage(
                    if (runOcrForSearchablePdf) "Saved searchable scanned PDF: ${outFile.name}"
                    else "Saved scanned PDF: ${outFile.name}"
                )
            } catch (e: CancellationException) {
                _operationProgress.value = null
                throw e
            } catch (e: Exception) {
                _operationProgress.value = null
                postMessage(e.localizedMessage ?: "Failed to save scan session.", isError = true)
            } finally {
                bitmaps.forEach { if (!it.isRecycled) it.recycle() }
            }
        }
    }

    fun runOcrOnDocument(
        docId: Long,
        rangeExpr: String,
        language: OcrLanguage,
        createSearchablePdf: Boolean,
        onComplete: (OcrDocumentResult) -> Unit = {}
    ) {
        activeOperationJob = viewModelScope.launch {
            val doc = repository.getDocumentById(docId) ?: return@launch
            val indices = PageRangeParser.parse(rangeExpr, doc.pageCount.coerceAtLeast(1))
            _operationProgress.value = OperationProgress("Running On-Device OCR", "Starting ${language.label} recognition...", 0f)
            ocrEngine.runOcrOnPdf(
                sourcePath = doc.filePath,
                pageIndices = indices,
                language = language,
                createSearchablePdf = createSearchablePdf,
                outputBaseName = File(doc.filePath).nameWithoutExtension
            ) { progress, label ->
                _operationProgress.value = OperationProgress("Running On-Device OCR", label, progress)
            }.onSuccess { result ->
                _ocrResult.value = result
                result.searchablePdfFile?.let { f ->
                    registerLocalPdf(f, f.name, null, DocumentSourceType.COPY)
                }
                _operationProgress.value = null
                onComplete(result)
                postMessage(
                    if (result.searchablePdfFile != null) "OCR complete. Searchable PDF saved as ${result.searchablePdfFile.name}"
                    else "OCR complete across ${result.pages.size} page(s)."
                )
            }.onFailure {
                _operationProgress.value = null
                if (it !is CancellationException) {
                    postMessage(it.localizedMessage ?: "OCR failed.", isError = true)
                }
            }
        }
    }

    // ---- Optional Document AI Assistance ----
    fun askDocumentAi(prompt: String) {
        val active = _activeDocument.value ?: return
        if (!settings.value.aiAssistanceEnabled) {
            postMessage("Document AI Assistance is disabled in Settings.", isError = false)
            return
        }
        val clean = prompt.trim()
        if (clean.isEmpty()) return

        aiJob?.cancel()
        val userMsg = AiMessage(isUser = true, text = clean)
        val pendingBotId = UUID.randomUUID().toString()
        _aiMessages.update {
            it + userMsg + AiMessage(id = pendingBotId, isUser = false, text = "", isStreaming = true)
        }

        aiJob = viewModelScope.launch {
            val realPath = active.info?.filePath ?: active.entity.filePath
            val pagesText = pdfEngine.extractAllTextByPage(realPath, active.unlockedPassword, maxPages = 40)
                .getOrDefault(listOf(active.currentPageText))

            val hasAnyText = pagesText.any { it.isNotBlank() }
            if (!hasAnyText) {
                _aiMessages.update { list ->
                    list.map {
                        if (it.id == pendingBotId) it.copy(
                            text = "This document appears to contain image-only/scanned pages without an embedded text layer. Run on-device OCR first so Document AI can read accurate text.",
                            isStreaming = false
                        ) else it
                    }
                }
                return@launch
            }

            val result = aiService.streamDocumentQuery(
                documentTitle = active.entity.displayName,
                pagesText = pagesText,
                userQuestion = clean,
                onPartialText = { partial ->
                    _aiMessages.update { list ->
                        list.map {
                            if (it.id == pendingBotId) it.copy(text = partial, isStreaming = true) else it
                        }
                    }
                }
            )
            result.onSuccess { final ->
                _aiMessages.update { list ->
                    list.map {
                        if (it.id == pendingBotId) it.copy(text = final, isStreaming = false) else it
                    }
                }
            }.onFailure { err ->
                _aiMessages.update { list ->
                    list.map {
                        if (it.id == pendingBotId) it.copy(
                            text = err.localizedMessage ?: "Document AI request failed.",
                            isStreaming = false,
                            isError = true
                        ) else it
                    }
                }
            }
        }
    }

    fun triggerQuickAiAction(action: DocumentAiQuickAction) {
        askDocumentAi(action.promptTemplate)
    }

    fun clearAiChat() {
        aiJob?.cancel()
        _aiMessages.value = emptyList()
    }

    // ---- Sharing & System Print ----
    fun buildShareIntent(filePath: String, mimeType: String = "application/pdf"): Intent? {
        val file = File(filePath)
        if (!file.exists()) return null
        val uri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }

    override fun onCleared() {
        super.onCleared()
        tts?.stop()
        tts?.shutdown()
        viewModelScope.launch { renderManager.close() }
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.2f MB", mb)
}
