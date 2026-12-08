package com.example.data

import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.example.vision.AdaptiveColorEngine
import com.example.vision.CleanupStroke
import com.example.vision.ColorFilterMode
import com.example.vision.DocumentCategory
import com.example.vision.DocumentQuad
import com.example.vision.PageAdjustments
import com.example.vision.PageSizePreset
import com.example.vision.PdfExportQuality
import com.example.vision.PdfPageLayout
import com.example.vision.PerspectiveWarper
import com.example.vision.QuadEdgeDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Offline repository coordinating Room metadata, local image files, computer vision pipelines,
 * and native multi-page PDF export.
 */
class DocumentRepository(
    private val dao: ScannerDao,
    val fileStorage: LocalFileStorage,
    val pdfExporter: PdfExporter
) {
    val allDocuments: Flow<List<DocumentWithPages>> = dao.observeAllDocuments()

    fun observeDocument(documentId: Long): Flow<DocumentWithPages?> =
        dao.observeDocumentWithPages(documentId)

    suspend fun getDocument(documentId: Long): DocumentWithPages? = withContext(Dispatchers.IO) {
        dao.getDocumentWithPages(documentId)
    }

    suspend fun getPage(pageId: Long): ScannedPageEntity? = withContext(Dispatchers.IO) {
        dao.getPageById(pageId)
    }

    suspend fun createDocument(
        title: String = defaultDocumentTitle("Scan"),
        category: DocumentCategory = DocumentCategory.DOCUMENT
    ): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        dao.insertDocument(
            ScannedDocumentEntity(
                title = title,
                category = category.name,
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun renameDocument(documentId: Long, newTitle: String) = withContext(Dispatchers.IO) {
        val doc = dao.getDocumentWithPages(documentId)?.document ?: return@withContext
        val clean = newTitle.trim().ifBlank { doc.title }
        dao.updateDocument(doc.copy(title = clean, updatedAt = System.currentTimeMillis()))
    }

    suspend fun updateDocumentCategory(documentId: Long, category: DocumentCategory) =
        withContext(Dispatchers.IO) {
            val doc = dao.getDocumentWithPages(documentId)?.document ?: return@withContext
            dao.updateDocument(doc.copy(category = category.name, updatedAt = System.currentTimeMillis()))
        }

    suspend fun deleteDocument(documentId: Long) = withContext(Dispatchers.IO) {
        val full = dao.getDocumentWithPages(documentId) ?: return@withContext
        full.pages.forEach { page ->
            fileStorage.deleteFileQuietly(page.rawImagePath)
            fileStorage.deleteFileQuietly(page.processedImagePath)
        }
        fileStorage.deleteFileQuietly(full.document.pdfPath)
        dao.deleteDocumentById(documentId)
    }

    /**
     * Ingests a captured or imported raw image file: normalizes EXIF orientation, runs automatic
     * quadrilateral edge detection, applies perspective warp & adaptive auto-coloring, and persists to Room.
     */
    suspend fun ingestRawPhotoAsPage(
        documentId: Long?,
        rawFile: File,
        category: DocumentCategory = DocumentCategory.DOCUMENT,
        overrideQuad: DocumentQuad? = null,
        initialFilter: ColorFilterMode = ColorFilterMode.AUTO_COLOR
    ): Pair<Long, Long> = withContext(Dispatchers.Default) {
        val docId = documentId ?: createDocument(
            title = defaultDocumentTitle(
                when (category) {
                    DocumentCategory.BOOK -> "Book Scan"
                    DocumentCategory.ID_CARD -> "ID Card"
                    DocumentCategory.NOTE -> "Notebook"
                    else -> "PDF Scan"
                }
            ),
            category = category
        )

        val uprightFile = normalizeExifOrientation(rawFile)
        val rawBitmap = fileStorage.decodeSampledBitmap(uprightFile.absolutePath, 2200)
            ?: throw IllegalStateException("Unable to decode captured image")

        val detection = QuadEdgeDetector.detectFromBitmap(rawBitmap)
        val quad = (overrideQuad ?: detection.quad).ordered().clamped()
        val pageSize = detection.detectedPageSize
        val adjustments = PageAdjustments()

        val warped = PerspectiveWarper.warpDocument(rawBitmap, quad, pageSize)
        val enhanced = AdaptiveColorEngine.enhancePage(warped, initialFilter, adjustments)

        val processedFile = fileStorage.createProcessedImageFile("page")
        fileStorage.saveBitmapAsJpeg(enhanced.bitmap, processedFile, 92)

        rawBitmap.recycle()
        warped.recycle()
        enhanced.bitmap.recycle()

        val existingPages = dao.getPagesForDocument(docId)
        val pageId = dao.insertPage(
            ScannedPageEntity(
                documentId = docId,
                orderIndex = existingPages.size,
                rawImagePath = uprightFile.absolutePath,
                processedImagePath = processedFile.absolutePath,
                quadSerialized = quad.toStorageString(),
                pageSizePreset = pageSize.name,
                rotationDegrees = 0,
                filterMode = initialFilter.name,
                detectedPaperProfile = enhanced.detectedProfile.name,
                adjustmentsSerialized = adjustments.toStorageString()
            )
        )
        refreshDocumentSummary(docId)
        docId to pageId
    }

    /**
     * Book Two-Page Auto Split Mode:
     * Detects the open-book spread, flattens perspective, lifts spine gutter shadows, splits
     * into Left + Right sequential pages, enhances both independently, and saves both to Room.
     */
    suspend fun ingestBookSpreadAsTwoPages(
        documentId: Long?,
        rawFile: File,
        splitRatio: Float = 0.5f
    ): Triple<Long, Long, Long> = withContext(Dispatchers.Default) {
        val docId = documentId ?: createDocument(
            title = defaultDocumentTitle("Book Scan"),
            category = DocumentCategory.BOOK
        )
        val uprightFile = normalizeExifOrientation(rawFile)
        val rawBitmap = fileStorage.decodeSampledBitmap(uprightFile.absolutePath, 2400)
            ?: throw IllegalStateException("Unable to decode book spread image")

        val detection = QuadEdgeDetector.detectFromBitmap(rawBitmap)
        val spreadWarped = PerspectiveWarper.warpDocument(
            source = rawBitmap,
            quad = detection.quad,
            pageSizePreset = PageSizePreset.AUTO,
            maxEdgePx = 2400
        )
        val (leftRaw, rightRaw) = PerspectiveWarper.splitBookSpread(spreadWarped, splitRatio, true)
        rawBitmap.recycle()
        spreadWarped.recycle()

        val leftRawFile = fileStorage.createRawImageFile("book_left")
        val rightRawFile = fileStorage.createRawImageFile("book_right")
        fileStorage.saveBitmapAsJpeg(leftRaw, leftRawFile, 94)
        fileStorage.saveBitmapAsJpeg(rightRaw, rightRawFile, 94)
        fileStorage.deleteFileQuietly(uprightFile.absolutePath)

        val adjustments = PageAdjustments(shadowCleanup = 0.80f)
        val leftEnhanced = AdaptiveColorEngine.enhancePage(leftRaw, ColorFilterMode.AUTO_COLOR, adjustments)
        val rightEnhanced = AdaptiveColorEngine.enhancePage(rightRaw, ColorFilterMode.AUTO_COLOR, adjustments)

        val leftProcFile = fileStorage.createProcessedImageFile("book_left_proc")
        val rightProcFile = fileStorage.createProcessedImageFile("book_right_proc")
        fileStorage.saveBitmapAsJpeg(leftEnhanced.bitmap, leftProcFile, 92)
        fileStorage.saveBitmapAsJpeg(rightEnhanced.bitmap, rightProcFile, 92)

        leftRaw.recycle()
        rightRaw.recycle()
        leftEnhanced.bitmap.recycle()
        rightEnhanced.bitmap.recycle()

        val baseIndex = dao.getPagesForDocument(docId).size
        val fullQuad = DocumentQuad.fullFrame().toStorageString()
        val leftId = dao.insertPage(
            ScannedPageEntity(
                documentId = docId,
                orderIndex = baseIndex,
                rawImagePath = leftRawFile.absolutePath,
                processedImagePath = leftProcFile.absolutePath,
                quadSerialized = fullQuad,
                pageSizePreset = PageSizePreset.BOOK_HALF.name,
                filterMode = ColorFilterMode.AUTO_COLOR.name,
                detectedPaperProfile = leftEnhanced.detectedProfile.name,
                adjustmentsSerialized = adjustments.toStorageString()
            )
        )
        val rightId = dao.insertPage(
            ScannedPageEntity(
                documentId = docId,
                orderIndex = baseIndex + 1,
                rawImagePath = rightRawFile.absolutePath,
                processedImagePath = rightProcFile.absolutePath,
                quadSerialized = fullQuad,
                pageSizePreset = PageSizePreset.BOOK_HALF.name,
                filterMode = ColorFilterMode.AUTO_COLOR.name,
                detectedPaperProfile = rightEnhanced.detectedProfile.name,
                adjustmentsSerialized = adjustments.toStorageString()
            )
        )
        refreshDocumentSummary(docId)
        Triple(docId, leftId, rightId)
    }

    /**
     * ID Card Front-Back Single-Page Mode:
     * Auto-crops & enhances both card sides to exact ISO ID-1 proportions and composites them
     * cleanly onto a single printable A4 portrait page.
     */
    suspend fun ingestIdCardDualSide(
        documentId: Long?,
        frontRawFile: File,
        backRawFile: File
    ): Pair<Long, Long> = withContext(Dispatchers.Default) {
        val docId = documentId ?: createDocument(
            title = defaultDocumentTitle("ID Card"),
            category = DocumentCategory.ID_CARD
        )
        val frontUpright = normalizeExifOrientation(frontRawFile)
        val backUpright = normalizeExifOrientation(backRawFile)

        val frontBmp = fileStorage.decodeSampledBitmap(frontUpright.absolutePath, 1800)
            ?: throw IllegalStateException("Unable to decode front ID photo")
        val backBmp = fileStorage.decodeSampledBitmap(backUpright.absolutePath, 1800)
            ?: throw IllegalStateException("Unable to decode back ID photo")

        val frontDet = QuadEdgeDetector.detectFromBitmap(frontBmp)
        val backDet = QuadEdgeDetector.detectFromBitmap(backBmp)

        val frontWarped = PerspectiveWarper.warpDocument(frontBmp, frontDet.quad, PageSizePreset.ID_CARD, maxEdgePx = 1400)
        val backWarped = PerspectiveWarper.warpDocument(backBmp, backDet.quad, PageSizePreset.ID_CARD, maxEdgePx = 1400)

        val idAdj = PageAdjustments(sharpness = 0.45f, shadowCleanup = 0.55f)
        val frontEnh = AdaptiveColorEngine.enhancePage(frontWarped, ColorFilterMode.COLORED_PAGE, idAdj)
        val backEnh = AdaptiveColorEngine.enhancePage(backWarped, ColorFilterMode.COLORED_PAGE, idAdj)

        val composedSheet = PerspectiveWarper.composeIdCardA4Sheet(frontEnh.bitmap, backEnh.bitmap)
        val rawSheetFile = fileStorage.createRawImageFile("id_sheet_raw")
        val procSheetFile = fileStorage.createProcessedImageFile("id_sheet_proc")
        fileStorage.saveBitmapAsJpeg(composedSheet, rawSheetFile, 95)
        fileStorage.saveBitmapAsJpeg(composedSheet, procSheetFile, 93)

        frontBmp.recycle()
        backBmp.recycle()
        frontWarped.recycle()
        backWarped.recycle()
        frontEnh.bitmap.recycle()
        backEnh.bitmap.recycle()
        composedSheet.recycle()
        fileStorage.deleteFileQuietly(frontUpright.absolutePath)
        fileStorage.deleteFileQuietly(backUpright.absolutePath)

        val existingPages = dao.getPagesForDocument(docId)
        val pageId = dao.insertPage(
            ScannedPageEntity(
                documentId = docId,
                orderIndex = existingPages.size,
                rawImagePath = rawSheetFile.absolutePath,
                processedImagePath = procSheetFile.absolutePath,
                quadSerialized = DocumentQuad.fullFrame().toStorageString(),
                pageSizePreset = PageSizePreset.A4.name,
                filterMode = ColorFilterMode.ORIGINAL.name,
                detectedPaperProfile = frontEnh.detectedProfile.name,
                adjustmentsSerialized = idAdj.toStorageString()
            )
        )
        refreshDocumentSummary(docId)
        docId to pageId
    }

    /**
     * Imports one or more gallery photos via Android Photo Picker URIs.
     */
    suspend fun importGalleryUris(
        documentId: Long?,
        uris: List<Uri>,
        category: DocumentCategory = DocumentCategory.DOCUMENT
    ): Long? = withContext(Dispatchers.Default) {
        if (uris.isEmpty()) return@withContext documentId
        var targetDocId = documentId
        for (uri in uris) {
            val copied = fileStorage.copyUriToRawFile(uri) ?: continue
            val (docId, _) = ingestRawPhotoAsPage(
                documentId = targetDocId,
                rawFile = copied,
                category = category
            )
            targetDocId = docId
        }
        targetDocId
    }

    /**
     * Non-destructively re-renders a page from its original raw capture with updated crop quad,
     * page size preset, rotation, color filter, fine-tune sliders, or manual smudge eraser strokes.
     */
    suspend fun reprocessPage(
        pageId: Long,
        quad: DocumentQuad? = null,
        pageSizePreset: PageSizePreset? = null,
        rotationDegrees: Int? = null,
        filterMode: ColorFilterMode? = null,
        adjustments: PageAdjustments? = null,
        cleanupStrokes: List<CleanupStroke>? = null
    ): ScannedPageEntity? = withContext(Dispatchers.Default) {
        val current = dao.getPageById(pageId) ?: return@withContext null
        val nextQuad = (quad ?: current.quad()).ordered().clamped()
        val nextSize = pageSizePreset ?: current.pageSize()
        val nextRot = ((rotationDegrees ?: current.rotationDegrees) % 360 + 360) % 360
        val nextFilter = filterMode ?: current.filter()
        val nextAdj = adjustments ?: current.adjustments()
        val nextStrokes = cleanupStrokes ?: current.cleanupStrokes()

        val rawBitmap = fileStorage.decodeSampledBitmap(current.rawImagePath, 2200)
            ?: return@withContext current

        val warped = PerspectiveWarper.warpDocument(rawBitmap, nextQuad, nextSize, nextRot)
        val enhanced = AdaptiveColorEngine.enhancePage(warped, nextFilter, nextAdj, nextStrokes)

        val newProcessedFile = fileStorage.createProcessedImageFile("page")
        fileStorage.saveBitmapAsJpeg(enhanced.bitmap, newProcessedFile, 92)

        rawBitmap.recycle()
        warped.recycle()
        enhanced.bitmap.recycle()

        val oldProcessedPath = current.processedImagePath
        val updated = current.copy(
            processedImagePath = newProcessedFile.absolutePath,
            quadSerialized = nextQuad.toStorageString(),
            pageSizePreset = nextSize.name,
            rotationDegrees = nextRot,
            filterMode = nextFilter.name,
            detectedPaperProfile = enhanced.detectedProfile.name,
            adjustmentsSerialized = nextAdj.toStorageString(),
            cleanupStrokesSerialized = CleanupStroke.serializeList(nextStrokes)
        )
        dao.updatePage(updated)
        if (oldProcessedPath != newProcessedFile.absolutePath) {
            fileStorage.deleteFileQuietly(oldProcessedPath)
        }
        refreshDocumentSummary(current.documentId)
        updated
    }

    suspend fun autoDetectPageQuad(pageId: Long): Pair<DocumentQuad, PageSizePreset>? =
        withContext(Dispatchers.Default) {
            val page = dao.getPageById(pageId) ?: return@withContext null
            val raw = fileStorage.decodeSampledBitmap(page.rawImagePath, 1200) ?: return@withContext null
            val det = QuadEdgeDetector.detectFromBitmap(raw)
            raw.recycle()
            det.quad to det.detectedPageSize
        }

    suspend fun deletePage(pageId: Long): Boolean = withContext(Dispatchers.IO) {
        val page = dao.getPageById(pageId) ?: return@withContext false
        val docId = page.documentId
        fileStorage.deleteFileQuietly(page.rawImagePath)
        fileStorage.deleteFileQuietly(page.processedImagePath)
        dao.deletePageById(pageId)

        val remaining = dao.getPagesForDocument(docId)
        if (remaining.isEmpty()) {
            val doc = dao.getDocumentWithPages(docId)?.document
            fileStorage.deleteFileQuietly(doc?.pdfPath)
            dao.deleteDocumentById(docId)
            return@withContext true // document was deleted because no pages remain
        } else {
            val reindexed = remaining.mapIndexed { idx, p -> p.copy(orderIndex = idx) }
            dao.updatePages(reindexed)
            refreshDocumentSummary(docId)
            return@withContext false
        }
    }

    suspend fun duplicatePage(pageId: Long): Long? = withContext(Dispatchers.IO) {
        val page = dao.getPageById(pageId) ?: return@withContext null
        val newRaw = fileStorage.createRawImageFile("dup_raw")
        val newProc = fileStorage.createProcessedImageFile("dup_proc")
        File(page.rawImagePath).takeIf { it.exists() }?.copyTo(newRaw, overwrite = true)
        File(page.processedImagePath).takeIf { it.exists() }?.copyTo(newProc, overwrite = true)

        val pages = dao.getPagesForDocument(page.documentId)
        val insertedId = dao.insertPage(
            page.copy(
                id = 0L,
                orderIndex = pages.size,
                rawImagePath = newRaw.absolutePath,
                processedImagePath = newProc.absolutePath,
                createdAt = System.currentTimeMillis()
            )
        )
        refreshDocumentSummary(page.documentId)
        insertedId
    }

    suspend fun movePage(documentId: Long, fromIndex: Int, toIndex: Int) = withContext(Dispatchers.IO) {
        val pages = dao.getPagesForDocument(documentId).toMutableList()
        if (fromIndex !in pages.indices || toIndex !in pages.indices || fromIndex == toIndex) {
            return@withContext
        }
        val item = pages.removeAt(fromIndex)
        pages.add(toIndex, item)
        val reindexed = pages.mapIndexed { idx, p -> p.copy(orderIndex = idx) }
        dao.updatePages(reindexed)
        refreshDocumentSummary(documentId)
    }

    suspend fun exportDocumentPdf(
        documentId: Long,
        layout: PdfPageLayout = PdfPageLayout.AUTO_FIT,
        quality: PdfExportQuality = PdfExportQuality.HIGH
    ): PdfExporter.ExportResult = withContext(Dispatchers.IO) {
        val full = dao.getDocumentWithPages(documentId)
            ?: throw IllegalStateException("Document not found")
        val orderedPages = full.orderedPages()
        val result = pdfExporter.exportToPdf(full.document.title, orderedPages, layout, quality)
        val oldPdf = full.document.pdfPath
        dao.updateDocument(
            full.document.copy(
                pdfPath = result.file.absolutePath,
                fileSizeBytes = result.sizeBytes,
                pageCount = orderedPages.size,
                updatedAt = System.currentTimeMillis()
            )
        )
        if (oldPdf != null && oldPdf != result.file.absolutePath) {
            fileStorage.deleteFileQuietly(oldPdf)
        }
        result
    }

    private suspend fun refreshDocumentSummary(documentId: Long) {
        val full = dao.getDocumentWithPages(documentId) ?: return
        val ordered = full.orderedPages()
        val cover = ordered.firstOrNull()?.processedImagePath
        val totalBytes = ordered.sumOf { File(it.processedImagePath).takeIf { f -> f.exists() }?.length() ?: 0L }
        dao.updateDocument(
            full.document.copy(
                coverPath = cover,
                pageCount = ordered.size,
                fileSizeBytes = if (full.document.pdfPath != null && File(full.document.pdfPath).exists()) {
                    File(full.document.pdfPath).length()
                } else {
                    totalBytes
                },
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    private fun normalizeExifOrientation(file: File): File {
        return runCatching {
            val exif = ExifInterface(file.absolutePath)
            val orientation = exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
            val degrees = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (degrees == 0f) return file
            val bmp = fileStorage.decodeSampledBitmap(file.absolutePath, 2400) ?: return file
            val m = Matrix().apply { postRotate(degrees) }
            val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            if (rotated !== bmp) bmp.recycle()
            fileStorage.saveBitmapAsJpeg(rotated, file, 94)
            rotated.recycle()
            file
        }.getOrDefault(file)
    }

    private fun defaultDocumentTitle(prefix: String): String {
        val stamp = SimpleDateFormat("MMM dd, HH:mm", Locale.US).format(Date())
        return "$prefix $stamp"
    }
}
