package com.offlinepdf.studio.feature.tools

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.offlinepdf.studio.core.imageprocessing.ExportFormat
import com.offlinepdf.studio.core.imageprocessing.ExportOptions
import com.offlinepdf.studio.core.imageprocessing.ExportOrientation
import com.offlinepdf.studio.core.imageprocessing.ExportPageSize
import com.offlinepdf.studio.core.imageprocessing.ScanExportEngine
import com.offlinepdf.studio.core.imageprocessing.ScanExportResult
import com.offlinepdf.studio.core.imageprocessing.ScannedPageItem
import com.offlinepdf.studio.core.ocr.OcrRunResult
import com.offlinepdf.studio.core.ocr.PageOcrResult
import com.offlinepdf.studio.core.ocr.TesseractOcrEngine
import com.offlinepdf.studio.core.pdf.MuPdfToolsEngine
import com.offlinepdf.studio.core.pdf.OrganizerPageSpec
import com.offlinepdf.studio.core.pdf.PdfCompressPreset
import com.offlinepdf.studio.core.pdf.PdfMetadataInfo
import com.offlinepdf.studio.core.pdf.PdfSignatureVerificationReport
import com.offlinepdf.studio.core.pdf.PdfSignatureVerifier
import com.offlinepdf.studio.core.storage.SafDocumentRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import javax.inject.Inject

enum class PdfToolType(
    val title: String,
    val subtitle: String,
    val badge: String
) {
    VERIFY_SIGNATURE("Verify Signature", "Verify any signed PDF (Gov, Bank, Contract, DSC)", "Security"),
    MERGE("Merge PDFs", "Combine multiple PDFs in any order", "Organizer"),
    SPLIT("Split & Extract", "Extract page ranges like 1-3, 5, 8", "Organizer"),
    ORGANIZE("Page Organizer", "Reorder, rotate, duplicate & delete pages", "Organizer"),
    PAGE_NUMBERS("Page Numbers & Header", "Add page numbers, header & footer text", "Organizer"),
    COMPRESS("Compress PDF", "Lossless or 110/150 DPI size reduction", "Optimize"),
    PROTECT("Protect PDF", "Encrypt with AES-256 password", "Security"),
    UNLOCK("Unlock PDF", "Remove password from an encrypted PDF", "Security"),
    WATERMARK("Watermark", "Stamp diagonal text across every page", "Security"),
    METADATA("Edit Metadata", "View, edit, or strip PDF info fields", "Security"),
    PDF_TO_IMAGES("PDF to Images", "Export pages as crisp JPEG or PNG", "Convert"),
    PDF_TO_TEXT("PDF to Text", "Extract selectable Unicode text (.TXT)", "Convert"),
    IMAGES_TO_PDF("Images to PDF", "Turn gallery photos into a clean PDF", "Convert"),
    OCR_PDF("Offline OCR", "Extract English/Hindi text & Searchable PDF", "AI / OCR")
}

data class PickedPdfFile(
    val id: String = UUID.randomUUID().toString(),
    val uri: Uri,
    val displayName: String,
    val localPath: String,
    val pageCount: Int,
    val sizeBytes: Long
)

data class OrganizerThumbItem(
    val id: String = UUID.randomUUID().toString(),
    val sourcePageIndex: Int,
    val extraRotationDeg: Int = 0,
    val bitmap: Bitmap
)

data class PickedImageFile(
    val id: String = UUID.randomUUID().toString(),
    val uri: Uri,
    val displayName: String,
    val localPath: String
)

data class ToolsUiState(
    val activeTool: PdfToolType? = null,
    val isBusy: Boolean = false,
    val busyMessage: String = "",
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val lastOutputUri: String? = null,
    val lastOutputSummary: String? = null,
    val lastOutputIsPdf: Boolean = true,

    // Merge
    val mergeFiles: List<PickedPdfFile> = emptyList(),

    // Single-PDF tools
    val selectedPdf: PickedPdfFile? = null,
    val splitRangeText: String = "1",
    val organizerPages: List<OrganizerThumbItem> = emptyList(),
    val compressPreset: PdfCompressPreset = PdfCompressPreset.LOSSLESS,
    val userPassword: String = "",
    val ownerPassword: String = "",
    val unlockPassword: String = "",
    val watermarkText: String = "CONFIDENTIAL",
    val watermarkColorArgb: Int = android.graphics.Color.parseColor("#D32F2F"),
    val watermarkAlphaPercent: Int = 24,
    val exportAsPng: Boolean = false,
    val exportDpi: Int = 180,

    // Page Numbers & Header/Footer
    val includePageNumbers: Boolean = true,
    val headerText: String = "",
    val footerText: String = "",

    // Metadata
    val metadataTitle: String = "",
    val metadataAuthor: String = "",
    val metadataSubject: String = "",
    val metadataKeywords: String = "",
    val metadataStripAll: Boolean = false,
    val loadedMetadata: PdfMetadataInfo? = null,

    // PDF to Text
    val extractedPlainText: String = "",

    // Digital Signature Verifier (e-PAN / e-Aadhaar / DSC)
    val signatureReport: PdfSignatureVerificationReport? = null,
    val importedCaNames: List<String> = emptyList(),

    // Images -> PDF
    val pickedImages: List<PickedImageFile> = emptyList(),
    val imagesPageSize: ExportPageSize = ExportPageSize.A4,

    // Offline OCR
    val ocrLangCode: String = "eng",
    val ocrExtractedText: String = "",
    val ocrPageResults: List<PageOcrResult> = emptyList(),
    val ocrTempImageFiles: List<File> = emptyList()
)

@HiltViewModel
class ToolsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val safRepo: SafDocumentRepository,
    private val toolsEngine: MuPdfToolsEngine,
    private val signatureVerifier: PdfSignatureVerifier,
    private val ocrEngine: TesseractOcrEngine,
    private val scanExportEngine: ScanExportEngine
) : ViewModel() {

    private val _uiState = MutableStateFlow(ToolsUiState())
    val uiState: StateFlow<ToolsUiState> = _uiState.asStateFlow()

    fun openTool(tool: PdfToolType, preloadPdfUri: String? = null) {
        clearOrganizerBitmaps()
        _uiState.value = ToolsUiState(activeTool = tool)
        if (tool == PdfToolType.VERIFY_SIGNATURE) {
            refreshImportedCas()
        }
        if (!preloadPdfUri.isNullOrBlank()) {
            val uri = Uri.parse(preloadPdfUri)
            if (tool == PdfToolType.MERGE) {
                addMergePdfs(listOf(uri))
            } else if (tool != PdfToolType.IMAGES_TO_PDF) {
                selectSinglePdf(uri)
            }
        }
    }

    fun closeTool() {
        clearOrganizerBitmaps()
        cleanupOcrTempFiles()
        _uiState.value = ToolsUiState(activeTool = null)
    }

    fun clearMessages() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    private fun refreshImportedCas() {
        viewModelScope.launch {
            val list = signatureVerifier.listImportedTrustedCaNames()
            _uiState.update { it.copy(importedCaNames = list) }
        }
    }

    fun importTrustedCaCert(uri: Uri) {
        viewModelScope.launch {
            val meta = runCatching { safRepo.queryMetadata(uri) }.getOrNull()
            val res = signatureVerifier.importTrustedCaCertificate(uri, meta?.displayName)
            res.onSuccess { cn ->
                refreshImportedCas()
                _uiState.update { it.copy(statusMessage = "Trusted CA added: $cn") }
                // Re-verify active PDF immediately if one is loaded
                _uiState.value.selectedPdf?.let { runSignatureVerification(it) }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.localizedMessage ?: "Invalid certificate file.") }
            }
        }
    }

    fun removeTrustedCaCert(name: String) {
        viewModelScope.launch {
            signatureVerifier.removeTrustedCa(name)
            refreshImportedCas()
            _uiState.value.selectedPdf?.let { runSignatureVerification(it) }
        }
    }

    private fun runSignatureVerification(picked: PickedPdfFile) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, busyMessage = "Inspecting cryptographic signature...") }
            val reportRes = signatureVerifier.inspectPdfSignatures(picked.localPath, picked.displayName)
            reportRes.onSuccess { report ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        signatureReport = report,
                        statusMessage = report.overallStatus.badgeLabel
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusy = false, errorMessage = err.localizedMessage ?: "Signature inspection failed.")
                }
            }
        }
    }

    private fun clearOrganizerBitmaps() {
        _uiState.value.organizerPages.forEach { runCatching { if (!it.bitmap.isRecycled) it.bitmap.recycle() } }
    }

    private fun cleanupOcrTempFiles() {
        _uiState.value.ocrTempImageFiles.forEach { runCatching { it.delete() } }
    }

    override fun onCleared() {
        clearOrganizerBitmaps()
        cleanupOcrTempFiles()
        super.onCleared()
    }

    fun addMergePdfs(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, busyMessage = "Loading ${uris.size} PDF(s)...") }
            val added = mutableListOf<PickedPdfFile>()
            var skipped = 0
            for (uri in uris) {
                val item = loadPickedPdf(uri)
                if (item != null) added.add(item) else skipped++
            }
            _uiState.update {
                it.copy(
                    isBusy = false,
                    mergeFiles = it.mergeFiles + added,
                    statusMessage = if (added.isNotEmpty()) "Added ${added.size} PDF(s)" else null,
                    errorMessage = if (skipped > 0) "$skipped file(s) could not be opened." else null
                )
            }
        }
    }

    fun moveMergeFile(index: Int, delta: Int) {
        val list = _uiState.value.mergeFiles.toMutableList()
        val target = index + delta
        if (index !in list.indices || target !in list.indices) return
        val item = list.removeAt(index)
        list.add(target, item)
        _uiState.update { it.copy(mergeFiles = list) }
    }

    fun removeMergeFile(id: String) {
        _uiState.update { it.copy(mergeFiles = it.mergeFiles.filterNot { f -> f.id == id }) }
    }

    fun selectSinglePdf(uri: Uri) {
        viewModelScope.launch {
            val active = _uiState.value.activeTool
            _uiState.update {
                it.copy(
                    isBusy = true,
                    busyMessage = "Loading PDF...",
                    lastOutputUri = null,
                    lastOutputSummary = null,
                    ocrExtractedText = "",
                    ocrPageResults = emptyList(),
                    extractedPlainText = "",
                    signatureReport = null
                )
            }
            val file = runCatching { safRepo.materializeReadOnlyCopy(uri) }.getOrNull()
            if (file == null || !file.exists()) {
                _uiState.update { it.copy(isBusy = false, errorMessage = "Could not read selected PDF.") }
                return@launch
            }
            val meta = runCatching { safRepo.queryMetadata(uri) }.getOrNull()
            val name = meta?.displayName?.ifBlank { file.name } ?: file.name
            val countResult = toolsEngine.getPageCount(file.absolutePath)
            val pageCount = countResult.getOrDefault(0)

            if (countResult.isFailure && active != PdfToolType.UNLOCK && active != PdfToolType.VERIFY_SIGNATURE) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = countResult.exceptionOrNull()?.localizedMessage ?: "PDF is locked or invalid."
                    )
                }
                return@launch
            }

            val picked = PickedPdfFile(
                uri = uri,
                displayName = name,
                localPath = file.absolutePath,
                pageCount = pageCount,
                sizeBytes = file.length()
            )

            when (active) {
                PdfToolType.ORGANIZE -> {
                    clearOrganizerBitmaps()
                    _uiState.update { it.copy(busyMessage = "Rendering $pageCount page thumbnails...") }
                    val thumbsRes = toolsEngine.renderPageThumbnails(file.absolutePath, maxWidthPx = 240)
                    val thumbs = thumbsRes.getOrElse { err ->
                        _uiState.update { it.copy(isBusy = false, errorMessage = err.localizedMessage ?: "Failed to render thumbnails.") }
                        return@launch
                    }
                    val items = thumbs.mapIndexed { idx, bmp ->
                        OrganizerThumbItem(sourcePageIndex = idx, extraRotationDeg = 0, bitmap = bmp)
                    }
                    _uiState.update {
                        it.copy(isBusy = false, selectedPdf = picked, organizerPages = items, statusMessage = "Loaded $pageCount pages")
                    }
                }
                PdfToolType.VERIFY_SIGNATURE -> {
                    _uiState.update { it.copy(selectedPdf = picked) }
                    runSignatureVerification(picked)
                }
                PdfToolType.METADATA -> {
                    val info = toolsEngine.readMetadata(file.absolutePath).getOrDefault(PdfMetadataInfo(pageCount = pageCount))
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            selectedPdf = picked,
                            loadedMetadata = info,
                            metadataTitle = info.title,
                            metadataAuthor = info.author,
                            metadataSubject = info.subject,
                            metadataKeywords = info.keywords,
                            statusMessage = "Loaded metadata"
                        )
                    }
                }
                PdfToolType.PDF_TO_TEXT -> {
                    _uiState.update { it.copy(busyMessage = "Extracting selectable text...") }
                    val txtRes = toolsEngine.extractAllText(file.absolutePath)
                    val txt = txtRes.getOrElse { "" }
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            selectedPdf = picked,
                            extractedPlainText = txt.ifBlank { "(No selectable text found — try Offline OCR for scanned pages.)" },
                            statusMessage = "Text extracted ($pageCount pages)"
                        )
                    }
                }
                else -> {
                    val defaultRange = if (pageCount >= 2) "1-$pageCount" else "1"
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            selectedPdf = picked,
                            splitRangeText = defaultRange,
                            statusMessage = if (pageCount > 0) "Loaded $name ($pageCount pages)" else "Loaded $name"
                        )
                    }
                }
            }
        }
    }

    private suspend fun loadPickedPdf(uri: Uri): PickedPdfFile? {
        val file = runCatching { safRepo.materializeReadOnlyCopy(uri) }.getOrNull() ?: return null
        val count = toolsEngine.getPageCount(file.absolutePath).getOrNull() ?: return null
        val meta = runCatching { safRepo.queryMetadata(uri) }.getOrNull()
        return PickedPdfFile(
            uri = uri,
            displayName = meta?.displayName?.ifBlank { file.name } ?: file.name,
            localPath = file.absolutePath,
            pageCount = count,
            sizeBytes = file.length()
        )
    }

    fun updateSplitRange(value: String) = _uiState.update { it.copy(splitRangeText = value) }
    fun setCompressPreset(preset: PdfCompressPreset) = _uiState.update { it.copy(compressPreset = preset) }
    fun updateUserPassword(value: String) = _uiState.update { it.copy(userPassword = value) }
    fun updateOwnerPassword(value: String) = _uiState.update { it.copy(ownerPassword = value) }
    fun updateUnlockPassword(value: String) = _uiState.update { it.copy(unlockPassword = value) }
    fun updateWatermarkText(value: String) = _uiState.update { it.copy(watermarkText = value) }
    fun updateWatermarkColor(argb: Int) = _uiState.update { it.copy(watermarkColorArgb = argb) }
    fun updateWatermarkAlpha(pct: Int) = _uiState.update { it.copy(watermarkAlphaPercent = pct.coerceIn(10, 75)) }
    fun setExportAsPng(asPng: Boolean) = _uiState.update { it.copy(exportAsPng = asPng) }
    fun setExportDpi(dpi: Int) = _uiState.update { it.copy(exportDpi = dpi) }
    fun setImagesPageSize(size: ExportPageSize) = _uiState.update { it.copy(imagesPageSize = size) }
    fun setOcrLangCode(code: String) = _uiState.update { it.copy(ocrLangCode = code) }
    fun setIncludePageNumbers(v: Boolean) = _uiState.update { it.copy(includePageNumbers = v) }
    fun updateHeaderText(v: String) = _uiState.update { it.copy(headerText = v) }
    fun updateFooterText(v: String) = _uiState.update { it.copy(footerText = v) }
    fun updateMetadataTitle(v: String) = _uiState.update { it.copy(metadataTitle = v) }
    fun updateMetadataAuthor(v: String) = _uiState.update { it.copy(metadataAuthor = v) }
    fun updateMetadataSubject(v: String) = _uiState.update { it.copy(metadataSubject = v) }
    fun updateMetadataKeywords(v: String) = _uiState.update { it.copy(metadataKeywords = v) }
    fun setMetadataStripAll(v: Boolean) = _uiState.update { it.copy(metadataStripAll = v) }

    fun rotateOrganizerPage(id: String) {
        _uiState.update { st ->
            st.copy(organizerPages = st.organizerPages.map {
                if (it.id == id) it.copy(extraRotationDeg = (it.extraRotationDeg + 90) % 360) else it
            })
        }
    }

    fun moveOrganizerPage(index: Int, delta: Int) {
        val list = _uiState.value.organizerPages.toMutableList()
        val target = index + delta
        if (index !in list.indices || target !in list.indices) return
        val item = list.removeAt(index)
        list.add(target, item)
        _uiState.update { it.copy(organizerPages = list) }
    }

    fun duplicateOrganizerPage(index: Int) {
        val list = _uiState.value.organizerPages.toMutableList()
        if (index !in list.indices) return
        val src = list[index]
        val copyBmp = src.bitmap.copy(Bitmap.Config.ARGB_8888, false)
        list.add(index + 1, src.copy(id = UUID.randomUUID().toString(), bitmap = copyBmp))
        _uiState.update { it.copy(organizerPages = list, statusMessage = "Duplicated page") }
    }

    fun deleteOrganizerPage(id: String) {
        val list = _uiState.value.organizerPages
        if (list.size <= 1) {
            _uiState.update { it.copy(errorMessage = "Document must keep at least 1 page.") }
            return
        }
        val removed = list.firstOrNull { it.id == id }
        _uiState.update { it.copy(organizerPages = list.filterNot { p -> p.id == id }) }
        removed?.let { runCatching { if (!it.bitmap.isRecycled) it.bitmap.recycle() } }
    }

    fun addGalleryImages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, busyMessage = "Preparing ${uris.size} image(s)...") }
            val dir = File(context.cacheDir, "tools_img_to_pdf").apply { mkdirs() }
            val added = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    runCatching {
                        val meta = runCatching { safRepo.queryMetadata(uri) }.getOrNull()
                        val name = meta?.displayName?.ifBlank { "image.jpg" } ?: "image.jpg"
                        val dst = File(dir, "${UUID.randomUUID()}.jpg")
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            FileOutputStream(dst).use { out -> input.copyTo(out, 64 * 1024) }
                        } ?: return@runCatching null
                        PickedImageFile(uri = uri, displayName = name, localPath = dst.absolutePath)
                    }.getOrNull()
                }
            }
            _uiState.update { it.copy(isBusy = false, pickedImages = it.pickedImages + added, statusMessage = "Added ${added.size} image(s)") }
        }
    }

    fun movePickedImage(index: Int, delta: Int) {
        val list = _uiState.value.pickedImages.toMutableList()
        val target = index + delta
        if (index !in list.indices || target !in list.indices) return
        val item = list.removeAt(index)
        list.add(target, item)
        _uiState.update { it.copy(pickedImages = list) }
    }

    fun removePickedImage(id: String) {
        _uiState.update { it.copy(pickedImages = it.pickedImages.filterNot { img -> img.id == id }) }
    }

    /**
     * Builds a local editable PDF draft from selected photos (registered in Recent PDFs)
     * and opens it directly in the Unified PDF Editor with zero forced Save dialog!
     */
    fun createImagesPdfDraftAndEdit(onDraftReady: (String) -> Unit) {
        val st = _uiState.value
        if (st.pickedImages.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Select at least 1 image.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, busyMessage = "Creating editable PDF draft...") }
            val draftsDir = File(context.filesDir, "active_drafts").apply { mkdirs() }
            val draftFile = File(draftsDir, "Images_PDF_${System.currentTimeMillis() % 10000}.pdf")
            val fileUri = Uri.fromFile(draftFile)
            val pages = st.pickedImages.map { img ->
                ScannedPageItem(
                    id = img.id,
                    rawImagePath = img.localPath,
                    warpedImagePath = img.localPath,
                    enhancedImagePath = img.localPath
                )
            }
            val opts = ExportOptions(
                format = ExportFormat.PDF,
                pageSize = st.imagesPageSize,
                orientation = ExportOrientation.AUTO,
                jpegQuality = 90
            )
            when (val res = scanExportEngine.exportPages(pages, opts, fileUri) { cur, tot ->
                _uiState.update { it.copy(busyMessage = "Adding photo $cur / $tot...") }
            }) {
                is ScanExportResult.Success -> {
                    val entity = safRepo.importPickedDocument(fileUri, pageCount = res.exportedPages)
                    _uiState.update { it.copy(isBusy = false, statusMessage = "Opened in Workspace") }
                    onDraftReady(entity.uriString)
                }
                is ScanExportResult.Failure -> {
                    _uiState.update { it.copy(isBusy = false, errorMessage = res.reason) }
                }
            }
        }
    }

    fun suggestedOutputFileName(): String {
        val st = _uiState.value
        val base = st.selectedPdf?.displayName?.removeSuffix(".pdf")?.removeSuffix(".PDF") ?: "AuraPdfEditz"
        return when (st.activeTool) {
            PdfToolType.MERGE -> "Merged_${System.currentTimeMillis() % 10000}.pdf"
            PdfToolType.SPLIT -> "${base}_extracted.pdf"
            PdfToolType.ORGANIZE -> "${base}_organized.pdf"
            PdfToolType.PAGE_NUMBERS -> "${base}_numbered.pdf"
            PdfToolType.COMPRESS -> "${base}_compressed.pdf"
            PdfToolType.PROTECT -> "${base}_protected.pdf"
            PdfToolType.UNLOCK -> "${base}_unlocked.pdf"
            PdfToolType.WATERMARK -> "${base}_watermarked.pdf"
            PdfToolType.METADATA -> "${base}_metadata.pdf"
            PdfToolType.PDF_TO_IMAGES -> {
                val pages = st.selectedPdf?.pageCount ?: 2
                val ext = if (st.exportAsPng) "png" else "jpg"
                if (pages == 1) "${base}_page1.$ext" else "${base}_images.zip"
            }
            PdfToolType.PDF_TO_TEXT -> "${base}.txt"
            PdfToolType.IMAGES_TO_PDF -> "Photos_${System.currentTimeMillis() % 10000}.pdf"
            PdfToolType.OCR_PDF -> "${base}_searchable.pdf"
            PdfToolType.VERIFY_SIGNATURE, null -> "output.pdf"
        }
    }

    fun suggestedOutputMimeType(): String {
        val st = _uiState.value
        return when (st.activeTool) {
            PdfToolType.PDF_TO_IMAGES -> {
                val pages = st.selectedPdf?.pageCount ?: 2
                when {
                    pages > 1 -> "application/zip"
                    st.exportAsPng -> "image/png"
                    else -> "image/jpeg"
                }
            }
            PdfToolType.PDF_TO_TEXT -> "text/plain"
            else -> "application/pdf"
        }
    }

    fun executeActiveToolToUri(destinationUri: Uri) {
        val st = _uiState.value
        val tool = st.activeTool ?: return
        viewModelScope.launch {
            val tmpFile = File(context.cacheDir, "tool_out_${System.currentTimeMillis()}.tmp")
            try {
                when (tool) {
                    PdfToolType.MERGE -> {
                        if (st.mergeFiles.size < 2) {
                            _uiState.update { it.copy(errorMessage = "Add at least 2 PDFs to merge.") }
                            return@launch
                        }
                        _uiState.update { it.copy(isBusy = true, busyMessage = "Merging ${st.mergeFiles.size} PDFs...") }
                        val res = toolsEngine.mergePdfs(st.mergeFiles.map { it.localPath }, tmpFile.absolutePath) { cur, tot ->
                            _uiState.update { it.copy(busyMessage = "Merging PDF $cur / $tot...") }
                        }
                        finalizeTempFileToSaf(res, tmpFile, destinationUri, isPdf = true)
                    }
                    PdfToolType.SPLIT -> {
                        val src = st.selectedPdf ?: return@launch
                        _uiState.update { it.copy(isBusy = true, busyMessage = "Extracting pages...") }
                        val res = toolsEngine.extractPages(src.localPath, st.splitRangeText, tmpFile.absolutePath)
                        finalizeTempFileToSaf(res, tmpFile, destinationUri, isPdf = true)
                    }
                    PdfToolType.ORGANIZE -> {
                        val src = st.selectedPdf ?: return@launch
                        val specs = st.organizerPages.map { OrganizerPageSpec(it.sourcePageIndex, it.extraRotationDeg) }
                        _uiState.update { it.copy(isBusy = true, busyMessage = "Saving organized PDF...") }
                        val res = toolsEngine.organizePages(src.localPath, specs, tmpFile.absolutePath)
                        finalizeTempFileToSaf(res, tmpFile, destinationUri, isPdf = true)
                    }
                    PdfToolType.PAGE_NUMBERS -> {
                        val src = st.selectedPdf ?: return@launch
                        _uiState.update { it.copy(isBusy = true, busyMessage = "Adding page numbers & header/footer...") }
                        val res = toolsEngine.addPageNumbersAndHeaderFooter(
                            sourcePath = src.localPath,
                            outputPath = tmpFile.absolutePath,
                            includePageNumbers = st.includePageNumbers,
                            headerText = st.headerText,
                            footerText = st.footerText
                        ) { cur, tot -> _uiState.update { it.copy(busyMessage = "Stamping page $cur / $tot...") } }
                        finalizeTempFileToSaf(res, tmpFile, destinationUri, isPdf = true)
                    }
                    PdfToolType.COMPRESS -> {
                        val src = st.selectedPdf ?: return@launch
                        _uiState.update { it.copy(isBusy = true, busyMessage = "Optimizing PDF...") }
                        val res = toolsEngine.optimizePdf(src.localPath, st.compressPreset, tmpFile.absolutePath) { cur, tot ->
                            _uiState.update { it.copy(busyMessage = "Compressing page $cur / $tot...") }
                        }
                        finalizeTempFileToSaf(res, tmpFile, destinationUri, isPdf = true, showSizeDelta = true)
                    }
                    PdfToolType.PROTECT -> {
                        val src = st.selectedPdf ?: return@launch
                        _uiState.update { it.copy(isBusy = true, busyMessage = "Encrypting PDF (AES-256)...") }
                        val res = toolsEngine.protectPdf(src.localPath, st.userPassword, st.ownerPassword, tmpFile.absolutePath)
                        finalizeTempFileToSaf(res, tmpFile, destinationUri, isPdf = true)
                    }
                    PdfToolType.UNLOCK -> {
                        val src = st.selectedPdf ?: return@launch
                        _uiState.update { it.copy(isBusy = true, busyMessage = "Unlocking PDF...") }
                        val res = toolsEngine.unlockPdf(src.localPath, st.unlockPassword, tmpFile.absolutePath)
                        finalizeTempFileToSaf(res, tmpFile, destinationUri, isPdf = true)
                    }
                    PdfToolType.WATERMARK -> {
                        val src = st.selectedPdf ?: return@launch
                        _uiState.update { it.copy(isBusy = true, busyMessage = "Applying watermark...") }
                        val res = toolsEngine.addTextWatermark(
                            sourcePath = src.localPath,
                            watermarkText = st.watermarkText,
                            colorArgb = st.watermarkColorArgb,
                            alphaPercent = st.watermarkAlphaPercent,
                            outputPath = tmpFile.absolutePath
                        ) { cur, tot -> _uiState.update { it.copy(busyMessage = "Watermarking page $cur / $tot...") } }
                        finalizeTempFileToSaf(res, tmpFile, destinationUri, isPdf = true)
                    }
                    PdfToolType.METADATA -> {
                        val src = st.selectedPdf ?: return@launch
                        _uiState.update { it.copy(isBusy = true, busyMessage = "Saving metadata changes...") }
                        val res = toolsEngine.updateMetadata(
                            sourcePath = src.localPath,
                            outputPath = tmpFile.absolutePath,
                            title = st.metadataTitle,
                            author = st.metadataAuthor,
                            subject = st.metadataSubject,
                            keywords = st.metadataKeywords,
                            stripAll = st.metadataStripAll
                        )
                        finalizeTempFileToSaf(res, tmpFile, destinationUri, isPdf = true)
                    }
                    PdfToolType.PDF_TO_IMAGES -> {
                        val src = st.selectedPdf ?: return@launch
                        _uiState.update { it.copy(isBusy = true, busyMessage = "Rendering pages to images...") }
                        val res = toolsEngine.exportPdfToImages(
                            sourcePath = src.localPath,
                            outputPath = tmpFile.absolutePath,
                            asPng = st.exportAsPng,
                            dpi = st.exportDpi
                        ) { cur, tot -> _uiState.update { it.copy(busyMessage = "Exporting image $cur / $tot...") } }
                        finalizeTempFileToSaf(res, tmpFile, destinationUri, isPdf = false)
                    }
                    PdfToolType.PDF_TO_TEXT -> {
                        exportTextStringToUri(st.extractedPlainText, destinationUri)
                    }
                    PdfToolType.IMAGES_TO_PDF -> {
                        if (st.pickedImages.isEmpty()) {
                            _uiState.update { it.copy(errorMessage = "Select at least 1 image.") }
                            return@launch
                        }
                        _uiState.update { it.copy(isBusy = true, busyMessage = "Building PDF from ${st.pickedImages.size} images...") }
                        val pages = st.pickedImages.map { img ->
                            ScannedPageItem(
                                id = img.id,
                                rawImagePath = img.localPath,
                                warpedImagePath = img.localPath,
                                enhancedImagePath = img.localPath
                            )
                        }
                        val opts = ExportOptions(
                            format = ExportFormat.PDF,
                            pageSize = st.imagesPageSize,
                            orientation = ExportOrientation.AUTO,
                            jpegQuality = 90
                        )
                        when (val exportRes = scanExportEngine.exportPages(pages, opts, destinationUri) { cur, tot ->
                            _uiState.update { it.copy(busyMessage = "Adding photo $cur / $tot...") }
                        }) {
                            is ScanExportResult.Success -> {
                                runCatching { safRepo.importPickedDocument(destinationUri, pageCount = exportRes.exportedPages) }
                                _uiState.update {
                                    it.copy(
                                        isBusy = false,
                                        lastOutputUri = destinationUri.toString(),
                                        lastOutputIsPdf = true,
                                        lastOutputSummary = "Created ${exportRes.exportedPages}-page PDF from photos.",
                                        statusMessage = "PDF saved successfully"
                                    )
                                }
                            }
                            is ScanExportResult.Failure -> _uiState.update { it.copy(isBusy = false, errorMessage = exportRes.reason) }
                        }
                    }
                    PdfToolType.OCR_PDF -> exportSearchableOcrPdf(destinationUri)
                    PdfToolType.VERIFY_SIGNATURE -> Unit
                }
            } finally {
                runCatching { tmpFile.delete() }
            }
        }
    }

    private suspend fun finalizeTempFileToSaf(
        result: Result<com.offlinepdf.studio.core.pdf.PdfToolExecutionSummary>,
        tmpFile: File,
        destinationUri: Uri,
        isPdf: Boolean,
        showSizeDelta: Boolean = false
    ) {
        val summary = result.getOrElse { err ->
            _uiState.update { it.copy(isBusy = false, errorMessage = err.localizedMessage ?: "Operation failed.") }
            return
        }
        val copied = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                    FileInputStream(tmpFile).use { input -> input.copyTo(out, 64 * 1024) }
                } ?: return@runCatching false
                true
            }.getOrDefault(false)
        }
        if (!copied) {
            _uiState.update { it.copy(isBusy = false, errorMessage = "Could not write to chosen file location.") }
            return
        }
        if (isPdf) {
            runCatching { safRepo.importPickedDocument(destinationUri, pageCount = summary.pageCount) }
        }
        val sizeStr = formatBytes(summary.outputSizeBytes)
        val detail = if (showSizeDelta && summary.inputSizeBytes > 0L) {
            val pct = (((summary.inputSizeBytes - summary.outputSizeBytes).toDouble() / summary.inputSizeBytes) * 100.0).toInt()
            val deltaText = if (pct >= 0) "$pct% smaller" else "${-pct}% larger"
            "${summary.pageCount} page(s) • ${formatBytes(summary.inputSizeBytes)} → $sizeStr ($deltaText)"
        } else {
            "${summary.pageCount} page(s) • $sizeStr"
        }
        _uiState.update {
            it.copy(
                isBusy = false,
                lastOutputUri = destinationUri.toString(),
                lastOutputIsPdf = isPdf,
                lastOutputSummary = detail,
                statusMessage = "Saved successfully ($sizeStr)"
            )
        }
    }

    fun runOfflineOcrOnSelectedPdf() {
        val src = _uiState.value.selectedPdf ?: return
        val lang = _uiState.value.ocrLangCode
        viewModelScope.launch {
            cleanupOcrTempFiles()
            _uiState.update {
                it.copy(
                    isBusy = true,
                    busyMessage = "Rendering pages for OCR...",
                    ocrExtractedText = "",
                    ocrPageResults = emptyList(),
                    ocrTempImageFiles = emptyList()
                )
            }
            val imagesRes = toolsEngine.renderPdfPagesToTempImages(src.localPath, dpi = 200) { cur, tot ->
                _uiState.update { it.copy(busyMessage = "Preparing page $cur / $tot...") }
            }
            val imgFiles = imagesRes.getOrElse { err ->
                _uiState.update { it.copy(isBusy = false, errorMessage = err.localizedMessage ?: "Failed to render PDF.") }
                return@launch
            }
            when (val ocrRes = ocrEngine.recognizePages(imgFiles.map { it.absolutePath }, lang) { cur, tot ->
                _uiState.update { it.copy(busyMessage = "Recognizing text: page $cur / $tot...") }
            }) {
                is OcrRunResult.Success -> {
                    val combined = ocrRes.pages.joinToString("\n\n--- Page ") { p ->
                        if (p.pageIndex == 0) "--- Page 1 ---\n${p.fullText}" else "${p.pageIndex + 1} ---\n${p.fullText}"
                    }
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            ocrExtractedText = combined.ifBlank { "(No text detected)" },
                            ocrPageResults = ocrRes.pages,
                            ocrTempImageFiles = imgFiles,
                            statusMessage = "OCR complete (${ocrRes.pages.size} pages)"
                        )
                    }
                }
                is OcrRunResult.MissingLanguageData -> {
                    imgFiles.forEach { runCatching { it.delete() } }
                    _uiState.update { it.copy(isBusy = false, errorMessage = "Missing OCR language data: ${ocrRes.missingCodes.joinToString()}") }
                }
                is OcrRunResult.Error -> {
                    imgFiles.forEach { runCatching { it.delete() } }
                    _uiState.update { it.copy(isBusy = false, errorMessage = ocrRes.message) }
                }
            }
        }
    }

    fun exportOcrTextToUri(destinationUri: Uri) {
        viewModelScope.launch {
            exportTextStringToUri(_uiState.value.ocrExtractedText, destinationUri)
        }
    }

    private suspend fun exportTextStringToUri(text: String, destinationUri: Uri) {
        if (text.isBlank()) return
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                    out.write(text.toByteArray(Charsets.UTF_8))
                } ?: return@runCatching false
                true
            }.getOrDefault(false)
        }
        _uiState.update {
            if (ok) it.copy(statusMessage = "Text saved as .txt")
            else it.copy(errorMessage = "Could not write text file.")
        }
    }

    private suspend fun exportSearchableOcrPdf(destinationUri: Uri) {
        val st = _uiState.value
        if (st.ocrTempImageFiles.isEmpty() || st.ocrPageResults.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Run OCR first before saving Searchable PDF.") }
            return
        }
        _uiState.update { it.copy(isBusy = true, busyMessage = "Building Searchable PDF...") }
        val pages = st.ocrTempImageFiles.mapIndexed { idx, file ->
            ScannedPageItem(
                id = "ocr_$idx",
                rawImagePath = file.absolutePath,
                warpedImagePath = file.absolutePath,
                enhancedImagePath = file.absolutePath
            )
        }
        val wordsMap = st.ocrPageResults.associate { it.pageIndex to it.words }
        val opts = ExportOptions(
            format = ExportFormat.SEARCHABLE_PDF,
            pageSize = ExportPageSize.ORIGINAL,
            orientation = ExportOrientation.AUTO,
            jpegQuality = 88
        )
        when (val res = scanExportEngine.exportPages(pages, opts, destinationUri, wordsMap) { cur, tot ->
            _uiState.update { it.copy(busyMessage = "Embedding text layer: page $cur / $tot...") }
        }) {
            is ScanExportResult.Success -> {
                runCatching { safRepo.importPickedDocument(destinationUri, pageCount = res.exportedPages) }
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        lastOutputUri = destinationUri.toString(),
                        lastOutputIsPdf = true,
                        lastOutputSummary = "Searchable PDF saved (${res.exportedPages} pages with selectable text).",
                        statusMessage = "Searchable PDF saved"
                    )
                }
            }
            is ScanExportResult.Failure -> _uiState.update { it.copy(isBusy = false, errorMessage = res.reason) }
        }
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> String.format("%.1f KB", bytes / 1024.0)
        else -> String.format("%.2f MB", bytes / (1024.0 * 1024.0))
    }
}
