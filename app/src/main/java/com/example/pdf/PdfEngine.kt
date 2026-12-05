package com.example.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.example.R
import com.example.data.db.AnnotationEntity
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

class PdfEngine(private val context: Context) {

    init {
        PDFBoxResourceLoader.init(context.applicationContext)
    }

    fun documentsDir(): File = File(context.filesDir, "documents").apply { mkdirs() }
    fun exportsDir(): File = File(context.filesDir, "exports").apply { mkdirs() }
    fun scansDir(): File = File(context.filesDir, "scans").apply { mkdirs() }
    fun signaturesDir(): File = File(context.filesDir, "signatures").apply { mkdirs() }

    fun uniqueOutputFile(dir: File, baseName: String, ext: String = "pdf"): File {
        val cleanBase = baseName.replace(Regex("[^a-zA-Z0-9._ -]"), "_").trim().ifEmpty { "Document" }
        var candidate = File(dir, "$cleanBase.$ext")
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "${cleanBase}_$counter.$ext")
            counter++
        }
        return candidate
    }

    internal fun loadUnicodeSafeFont(doc: PDDocument, preferDevanagari: Boolean = false): PDFont {
        if (preferDevanagari) {
            val devanagariCandidates = listOf(
                "/system/fonts/NotoSansDevanagari-Regular.ttf",
                "/system/fonts/NotoSansDevanagariUI-Regular.ttf",
                "/system/fonts/Lohit-Devanagari.ttf"
            )
            for (path in devanagariCandidates) {
                val f = File(path)
                if (f.exists() && f.canRead()) {
                    runCatching { return PDType0Font.load(doc, f) }
                }
            }
        }
        runCatching {
            context.resources.openRawResource(R.font.inter).use { stream ->
                return PDType0Font.load(doc, stream)
            }
        }
        return PDType1Font.HELVETICA
    }

    internal fun sanitizeForFont(text: String, font: PDFont): String {
        if (font is PDType0Font) return text.replace("\t", "    ").replace("\r", "")
        val sb = StringBuilder()
        for (ch in text) {
            if (ch.code in 32..126) sb.append(ch) else if (ch == '\n') sb.append(' ') else sb.append('?')
        }
        return sb.toString()
    }

    suspend fun inspectDocument(filePath: String, password: String? = null): Result<PdfDocumentInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val file = File(filePath)
                if (!file.exists()) error("File not found: ${file.name}")

                val doc = if (password != null) PDDocument.load(file, password) else PDDocument.load(file)
                doc.use { pd ->
                    val info = pd.documentInformation
                    val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
                    val pages = (0 until pd.numberOfPages).map { idx ->
                        val p = pd.getPage(idx)
                        val box = p.cropBox ?: p.mediaBox ?: PDRectangle.A4
                        PageDimension(
                            pageIndex = idx,
                            widthPoints = box.width,
                            heightPoints = box.height,
                            rotation = p.rotation
                        )
                    }

                    val access = pd.currentAccessPermission
                    val formFieldsCount = runCatching {
                        pd.documentCatalog?.acroForm?.fieldTree?.count() ?: 0
                    }.getOrDefault(0)

                    val attachmentCount = runCatching {
                        pd.documentCatalog?.names?.embeddedFiles?.names?.size ?: 0
                    }.getOrDefault(0)

                    // Sample first 3 pages for searchable text detection
                    val sampleText = runCatching {
                        val stripper = PDFTextStripper().apply {
                            startPage = 1
                            endPage = minOf(3, pd.numberOfPages).coerceAtLeast(1)
                        }
                        stripper.getText(pd).trim()
                    }.getOrDefault("")

                    val outlineNodes = mutableListOf<PdfOutlineNode>()
                    runCatching {
                        val outline = pd.documentCatalog?.documentOutline
                        if (outline != null) {
                            collectOutline(pd, outline.firstChild, 0, outlineNodes)
                        }
                    }

                    PdfDocumentInfo(
                        fileName = file.name,
                        filePath = file.absolutePath,
                        fileSizeBytes = file.length(),
                        pageCount = pd.numberOfPages,
                        pages = pages,
                        metadata = PdfMetadata(
                            title = info?.title?.takeIf { it.isNotBlank() },
                            author = info?.author?.takeIf { it.isNotBlank() },
                            subject = info?.subject?.takeIf { it.isNotBlank() },
                            keywords = info?.keywords?.takeIf { it.isNotBlank() },
                            creator = info?.creator?.takeIf { it.isNotBlank() },
                            producer = info?.producer?.takeIf { it.isNotBlank() },
                            creationDate = info?.creationDate?.time?.let { fmt.format(it) },
                            modificationDate = info?.modificationDate?.time?.let { fmt.format(it) }
                        ),
                        isEncrypted = pd.isEncrypted,
                        canPrint = access?.canPrint() ?: true,
                        canCopy = access?.canExtractContent() ?: true,
                        canModify = access?.canModify() ?: true,
                        hasSignatures = pd.signatureDictionaries.isNotEmpty(),
                        signatureCount = pd.signatureDictionaries.size,
                        hasFormFields = formFieldsCount > 0,
                        formFieldCount = formFieldsCount,
                        attachmentCount = attachmentCount,
                        hasSearchableText = sampleText.length >= 12,
                        outlineItems = outlineNodes
                    )
                }
            }
        }

    private fun collectOutline(
        doc: PDDocument,
        firstItem: PDOutlineItem?,
        level: Int,
        out: MutableList<PdfOutlineNode>
    ) {
        var current = firstItem
        var guard = 0
        while (current != null && guard < 200) {
            val destPage = runCatching { current.findDestinationPage(doc) }.getOrNull()
            val pageIdx = if (destPage != null) doc.pages.indexOf(destPage).coerceAtLeast(0) else 0
            out.add(PdfOutlineNode(title = current.title ?: "Section", pageIndex = pageIdx, level = level))
            if (current.firstChild != null && level < 4) {
                collectOutline(doc, current.firstChild, level + 1, out)
            }
            current = current.nextSibling
            guard++
        }
    }

    suspend fun extractPageText(filePath: String, pageIndex: Int, password: String? = null): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val file = File(filePath)
                val doc = if (password != null) PDDocument.load(file, password) else PDDocument.load(file)
                doc.use { pd ->
                    if (pageIndex !in 0 until pd.numberOfPages) return@use ""
                    val stripper = PDFTextStripper().apply {
                        sortByPosition = true
                        startPage = pageIndex + 1
                        endPage = pageIndex + 1
                    }
                    stripper.getText(pd).trim()
                }
            }
        }

    suspend fun extractAllTextByPage(
        filePath: String,
        password: String? = null,
        maxPages: Int = Int.MAX_VALUE
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(filePath)
            val doc = if (password != null) PDDocument.load(file, password) else PDDocument.load(file)
            doc.use { pd ->
                val limit = minOf(pd.numberOfPages, maxPages)
                val pagesText = mutableListOf<String>()
                val stripper = PDFTextStripper().apply { sortByPosition = true }
                for (i in 1..limit) {
                    stripper.startPage = i
                    stripper.endPage = i
                    pagesText.add(stripper.getText(pd).trim())
                }
                pagesText
            }
        }
    }

    suspend fun searchDocument(
        filePath: String,
        query: String,
        password: String? = null
    ): Result<List<SearchMatch>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanQuery = query.trim()
            if (cleanQuery.isEmpty()) return@runCatching emptyList()
            val file = File(filePath)
            val doc = if (password != null) PDDocument.load(file, password) else PDDocument.load(file)
            doc.use { pd ->
                val matches = mutableListOf<SearchMatch>()
                val stripper = PDFTextStripper().apply { sortByPosition = true }
                val lowerQuery = cleanQuery.lowercase(Locale.getDefault())
                for (i in 0 until pd.numberOfPages) {
                    stripper.startPage = i + 1
                    stripper.endPage = i + 1
                    val text = stripper.getText(pd)
                    val lower = text.lowercase(Locale.getDefault())
                    var idx = lower.indexOf(lowerQuery)
                    if (idx >= 0) {
                        var count = 0
                        val firstIdx = idx
                        while (idx >= 0) {
                            count++
                            idx = lower.indexOf(lowerQuery, idx + lowerQuery.length)
                        }
                        val snippetStart = (firstIdx - 42).coerceAtLeast(0)
                        val snippetEnd = (firstIdx + cleanQuery.length + 64).coerceAtMost(text.length)
                        val snippet = text.substring(snippetStart, snippetEnd)
                            .replace(Regex("\\s+"), " ")
                            .trim()
                        matches.add(SearchMatch(pageIndex = i, snippet = snippet, matchCountOnPage = count))
                    }
                }
                matches
            }
        }
    }

    suspend fun createBlankPdf(
        title: String,
        pageCount: Int = 1,
        preset: PageSizePreset = PageSizePreset.A4,
        landscape: Boolean = false
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val outFile = uniqueOutputFile(documentsDir(), title.ifBlank { "Untitled_Document" })
            PDDocument().use { doc ->
                val rect = if (preset == PageSizePreset.ORIGINAL) PDRectangle.A4 else {
                    if (landscape) PDRectangle(preset.heightPt, preset.widthPt)
                    else PDRectangle(preset.widthPt, preset.heightPt)
                }
                repeat(pageCount.coerceIn(1, 50)) {
                    doc.addPage(PDPage(rect))
                }
                doc.documentInformation.title = title
                doc.documentInformation.creator = "PDF Studio"
                doc.save(outFile)
            }
            outFile
        }
    }

    suspend fun createTextPdf(
        title: String,
        bodyText: String,
        preset: PageSizePreset = PageSizePreset.A4
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val outFile = uniqueOutputFile(documentsDir(), title.ifBlank { "Note_Document" })
            PDDocument().use { doc ->
                val rect = if (preset == PageSizePreset.ORIGINAL) PDRectangle.A4 else PDRectangle(preset.widthPt, preset.heightPt)
                val font = loadUnicodeSafeFont(doc, preferDevanagari = bodyText.any { it.code in 0x0900..0x097F })
                val margin = 52f
                val fontSize = 11.5f
                val leading = 16.5f
                val usableWidth = rect.width - margin * 2

                val wrappedLines = mutableListOf<String>()
                for (paragraph in bodyText.split("\n")) {
                    if (paragraph.isBlank()) {
                        wrappedLines.add("")
                        continue
                    }
                    val words = paragraph.split(" ")
                    var line = StringBuilder()
                    for (word in words) {
                        val candidate = if (line.isEmpty()) word else "$line $word"
                        val safeCandidate = sanitizeForFont(candidate, font)
                        val w = runCatching { font.getStringWidth(safeCandidate) / 1000f * fontSize }.getOrDefault(candidate.length * 6f)
                        if (w > usableWidth && line.isNotEmpty()) {
                            wrappedLines.add(line.toString())
                            line = StringBuilder(word)
                        } else {
                            line = StringBuilder(candidate)
                        }
                    }
                    if (line.isNotEmpty()) wrappedLines.add(line.toString())
                }
                if (wrappedLines.isEmpty()) wrappedLines.add("")

                var idx = 0
                while (idx < wrappedLines.size) {
                    val page = PDPage(rect)
                    doc.addPage(page)
                    PDPageContentStream(doc, page).use { cs ->
                        cs.beginText()
                        cs.setFont(font, fontSize)
                        cs.setLeading(leading)
                        cs.newLineAtOffset(margin, rect.height - margin)
                        var y = rect.height - margin
                        while (idx < wrappedLines.size && y > margin + leading) {
                            cs.showText(sanitizeForFont(wrappedLines[idx], font))
                            cs.newLine()
                            y -= leading
                            idx++
                        }
                        cs.endText()
                    }
                }
                doc.documentInformation.title = title
                doc.documentInformation.creator = "PDF Studio"
                doc.save(outFile)
            }
            outFile
        }
    }

    suspend fun createPdfFromBitmaps(
        bitmaps: List<Bitmap>,
        outputName: String,
        pageSize: PageSizePreset = PageSizePreset.A4,
        jpegQuality: Int = 88,
        ocrLayers: List<List<OcrTextBox>>? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (bitmaps.isEmpty()) error("No pages available to save.")
            val outFile = uniqueOutputFile(documentsDir(), outputName)
            PDDocument().use { doc ->
                val hasDevanagari = ocrLayers?.any { boxes ->
                    boxes.any { box -> box.text.any { it.code in 0x0900..0x097F } }
                } == true
                val ocrFont = if (ocrLayers != null) loadUnicodeSafeFont(doc, preferDevanagari = hasDevanagari) else null

                bitmaps.forEachIndexed { index, bitmap ->
                    val pageRect = if (pageSize == PageSizePreset.ORIGINAL) {
                        val scale = 595f / bitmap.width.coerceAtLeast(1)
                        PDRectangle(595f, (bitmap.height * scale).coerceAtLeast(100f))
                    } else {
                        if (bitmap.width > bitmap.height) PDRectangle(pageSize.heightPt, pageSize.widthPt)
                        else PDRectangle(pageSize.widthPt, pageSize.heightPt)
                    }

                    val page = PDPage(pageRect)
                    doc.addPage(page)
                    val pdImage = JPEGFactory.createFromImage(doc, bitmap, (jpegQuality / 100f).coerceIn(0.35f, 0.98f))

                    val scaleX = pageRect.width / bitmap.width.coerceAtLeast(1)
                    val scaleY = pageRect.height / bitmap.height.coerceAtLeast(1)
                    val fitScale = minOf(scaleX, scaleY)
                    val drawW = bitmap.width * fitScale
                    val drawH = bitmap.height * fitScale
                    val offsetX = (pageRect.width - drawW) / 2f
                    val offsetY = (pageRect.height - drawH) / 2f

                    PDPageContentStream(doc, page).use { cs ->
                        cs.drawImage(pdImage, offsetX, offsetY, drawW, drawH)

                        // Invisible searchable OCR text layer preserving exact visual appearance
                        val boxes = ocrLayers?.getOrNull(index)
                        if (!boxes.isNullOrEmpty() && ocrFont != null) {
                            cs.beginText()
                            cs.setRenderingMode(com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode.NEITHER)
                            for (box in boxes) {
                                val text = sanitizeForFont(box.text, ocrFont).trim()
                                if (text.isEmpty()) continue
                                val bx = offsetX + box.leftNorm * drawW
                                val bh = ((box.bottomNorm - box.topNorm) * drawH).coerceIn(6f, 42f)
                                val by = offsetY + (1f - box.bottomNorm) * drawH
                                cs.setFont(ocrFont, bh * 0.82f)
                                cs.setTextMatrix(Matrix.getTranslateInstance(bx, by))
                                runCatching { cs.showText(text) }
                            }
                            cs.endText()
                        }
                    }
                }
                doc.documentInformation.title = outputName
                doc.documentInformation.creator = "PDF Studio Scanner"
                doc.save(outFile)
            }
            outFile
        }
    }

    suspend fun mergePdfs(inputPaths: List<String>, outputName: String): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (inputPaths.size < 2) error("Select at least two PDF files to merge.")
                val outFile = uniqueOutputFile(documentsDir(), outputName)
                val merger = PDFMergerUtility()
                merger.destinationFileName = outFile.absolutePath
                for (path in inputPaths) {
                    val f = File(path)
                    if (!f.exists()) error("Missing input file: ${f.name}")
                    merger.addSource(f)
                }
                merger.mergeDocuments(com.tom_roush.pdfbox.io.MemoryUsageSetting.setupMixed(24L * 1024L * 1024L))
                outFile
            }
        }

    suspend fun extractOrSplitPages(
        sourcePath: String,
        pageIndices: List<Int>,
        outputName: String,
        password: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (pageIndices.isEmpty()) error("No valid pages selected.")
            val outFile = uniqueOutputFile(documentsDir(), outputName)
            val src = if (password != null) PDDocument.load(File(sourcePath), password) else PDDocument.load(File(sourcePath))
            src.use { sourceDoc ->
                PDDocument().use { targetDoc ->
                    for (idx in pageIndices) {
                        if (idx in 0 until sourceDoc.numberOfPages) {
                            targetDoc.importPage(sourceDoc.getPage(idx))
                        }
                    }
                    if (targetDoc.numberOfPages == 0) error("Selected page range contains no valid pages.")
                    targetDoc.documentInformation.creator = "PDF Studio"
                    targetDoc.save(outFile)
                }
            }
            outFile
        }
    }

    suspend fun organizePages(
        sourcePath: String,
        pageOperations: List<PagePlanEntry>,
        outputFile: File,
        password: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        withContext(Dispatchers.IO) {
            runCatching {
                if (pageOperations.isEmpty()) error("Document must contain at least one page.")
                val src = if (password != null) PDDocument.load(File(sourcePath), password) else PDDocument.load(File(sourcePath))
                src.use { sourceDoc ->
                    PDDocument().use { targetDoc ->
                        for (entry in pageOperations) {
                            when (entry) {
                                is PagePlanEntry.Existing -> {
                                    if (entry.sourceIndex in 0 until sourceDoc.numberOfPages) {
                                        val imported = targetDoc.importPage(sourceDoc.getPage(entry.sourceIndex))
                                        if (entry.addedRotation != 0) {
                                            imported.rotation = (imported.rotation + entry.addedRotation) % 360
                                        }
                                        if (entry.cropMarginPercent > 0f) {
                                            val box = imported.cropBox ?: imported.mediaBox ?: PDRectangle.A4
                                            val dx = box.width * entry.cropMarginPercent
                                            val dy = box.height * entry.cropMarginPercent
                                            if (box.width - dx * 2 > 50f && box.height - dy * 2 > 50f) {
                                                imported.cropBox = PDRectangle(
                                                    box.lowerLeftX + dx,
                                                    box.lowerLeftY + dy,
                                                    box.width - dx * 2,
                                                    box.height - dy * 2
                                                )
                                            }
                                        }
                                    }
                                }
                                is PagePlanEntry.Blank -> {
                                    val rect = PDRectangle(entry.preset.widthPt.coerceAtLeast(400f), entry.preset.heightPt.coerceAtLeast(500f))
                                    targetDoc.addPage(PDPage(rect))
                                }
                                is PagePlanEntry.ImagePage -> {
                                    val bmp = BitmapFactory.decodeFile(entry.imagePath)
                                    if (bmp != null) {
                                        val page = PDPage(PDRectangle.A4)
                                        targetDoc.addPage(page)
                                        val img = JPEGFactory.createFromImage(targetDoc, bmp, 0.9f)
                                        val scale = minOf(PDRectangle.A4.width / bmp.width, PDRectangle.A4.height / bmp.height)
                                        val w = bmp.width * scale
                                        val h = bmp.height * scale
                                        PDPageContentStream(targetDoc, page).use { cs ->
                                            cs.drawImage(img, (PDRectangle.A4.width - w) / 2f, (PDRectangle.A4.height - h) / 2f, w, h)
                                        }
                                        bmp.recycle()
                                    }
                                }
                            }
                        }
                        targetDoc.documentInformation = sourceDoc.documentInformation
                        targetDoc.save(outputFile)
                    }
                }
                outputFile
            }
        }
    }

    suspend fun bakeAnnotationsToPdf(
        sourcePath: String,
        annotations: List<AnnotationEntity>,
        outputFile: File,
        password: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(sourcePath)
            val doc = if (password != null) PDDocument.load(file, password) else PDDocument.load(file)
            doc.use { pd ->
                val font = loadUnicodeSafeFont(pd)
                val byPage = annotations.groupBy { it.pageIndex }
                for ((pageIdx, pageAnns) in byPage) {
                    if (pageIdx !in 0 until pd.numberOfPages) continue
                    val page = pd.getPage(pageIdx)
                    val box = page.cropBox ?: page.mediaBox ?: PDRectangle.A4
                    val w = box.width
                    val h = box.height

                    PDPageContentStream(pd, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        for (ann in pageAnns) {
                            val geom = AnnotationGeometry.fromJson(ann.normalizedGeometryJson)
                            val r = ((ann.colorHex shr 16) and 0xFF).toInt()
                            val g = ((ann.colorHex shr 8) and 0xFF).toInt()
                            val b = (ann.colorHex and 0xFF).toInt()

                            val gs = PDExtendedGraphicsState().apply {
                                nonStrokingAlphaConstant = ann.opacity.coerceIn(0.1f, 1f)
                                strokingAlphaConstant = ann.opacity.coerceIn(0.1f, 1f)
                            }
                            cs.saveGraphicsState()
                            cs.setGraphicsStateParameters(gs)
                            cs.setNonStrokingColor(r, g, b)
                            cs.setStrokingColor(r, g, b)
                            cs.setLineWidth(ann.strokeWidth.coerceIn(1f, 16f))

                            val x1 = box.lowerLeftX + geom.left * w
                            val x2 = box.lowerLeftX + geom.right * w
                            val yTop = box.lowerLeftY + (1f - geom.top) * h
                            val yBot = box.lowerLeftY + (1f - geom.bottom) * h
                            val rectX = minOf(x1, x2)
                            val rectY = minOf(yTop, yBot)
                            val rectW = abs(x2 - x1).coerceAtLeast(16f)
                            val rectH = abs(yTop - yBot).coerceAtLeast(12f)

                            when (ann.type) {
                                "HIGHLIGHT" -> {
                                    cs.addRect(rectX, rectY, rectW, rectH)
                                    cs.fill()
                                }
                                "UNDERLINE" -> {
                                    cs.moveTo(rectX, rectY)
                                    cs.lineTo(rectX + rectW, rectY)
                                    cs.stroke()
                                }
                                "STRIKETHROUGH" -> {
                                    val midY = rectY + rectH / 2f
                                    cs.moveTo(rectX, midY)
                                    cs.lineTo(rectX + rectW, midY)
                                    cs.stroke()
                                }
                                "FREEHAND" -> {
                                    if (geom.points.size >= 2) {
                                        val first = geom.points.first()
                                        cs.moveTo(box.lowerLeftX + first.x * w, box.lowerLeftY + (1f - first.y) * h)
                                        for (i in 1 until geom.points.size) {
                                            val pt = geom.points[i]
                                            cs.lineTo(box.lowerLeftX + pt.x * w, box.lowerLeftY + (1f - pt.y) * h)
                                        }
                                        cs.stroke()
                                    }
                                }
                                "RECT" -> {
                                    cs.addRect(rectX, rectY, rectW, rectH)
                                    cs.stroke()
                                }
                                "CIRCLE" -> {
                                    val cx = rectX + rectW / 2f
                                    val cy = rectY + rectH / 2f
                                    val rx = rectW / 2f
                                    val ry = rectH / 2f
                                    val k = 0.5522848f
                                    cs.moveTo(cx + rx, cy)
                                    cs.curveTo(cx + rx, cy + ry * k, cx + rx * k, cy + ry, cx, cy + ry)
                                    cs.curveTo(cx - rx * k, cy + ry, cx - rx, cy + ry * k, cx - rx, cy)
                                    cs.curveTo(cx - rx, cy - ry * k, cx - rx * k, cy - ry, cx, cy - ry)
                                    cs.curveTo(cx + rx * k, cy - ry, cx + rx, cy - ry * k, cx + rx, cy)
                                    cs.closeAndStroke()
                                }
                                "ARROW", "MEASUREMENT" -> {
                                    cs.moveTo(x1, yTop)
                                    cs.lineTo(x2, yBot)
                                    cs.stroke()
                                    if (ann.textContent.isNotBlank()) {
                                        cs.beginText()
                                        cs.setFont(font, 10f)
                                        cs.newLineAtOffset((x1 + x2) / 2f, (yTop + yBot) / 2f + 6f)
                                        cs.showText(sanitizeForFont(ann.textContent, font))
                                        cs.endText()
                                    }
                                }
                                "TEXTBOX", "NOTE" -> {
                                    cs.setNonStrokingColor(255, 250, 224)
                                    cs.addRect(rectX, rectY, rectW.coerceAtLeast(110f), rectH.coerceAtLeast(28f))
                                    cs.fill()
                                    cs.setStrokingColor(r, g, b)
                                    cs.addRect(rectX, rectY, rectW.coerceAtLeast(110f), rectH.coerceAtLeast(28f))
                                    cs.stroke()
                                    cs.setNonStrokingColor(20, 25, 35)
                                    cs.beginText()
                                    cs.setFont(font, 10.5f)
                                    cs.newLineAtOffset(rectX + 6f, rectY + rectH.coerceAtLeast(28f) - 14f)
                                    cs.showText(sanitizeForFont(ann.textContent.take(120), font))
                                    cs.endText()
                                }
                                "STAMP" -> {
                                    val stampW = rectW.coerceAtLeast(130f)
                                    val stampH = rectH.coerceAtLeast(34f)
                                    cs.setLineWidth(2.2f)
                                    cs.addRect(rectX, rectY, stampW, stampH)
                                    cs.stroke()
                                    cs.beginText()
                                    cs.setFont(PDType1Font.HELVETICA_BOLD, 14f)
                                    cs.newLineAtOffset(rectX + 12f, rectY + 11f)
                                    cs.showText(sanitizeForFont(ann.textContent.uppercase(Locale.US), PDType1Font.HELVETICA_BOLD))
                                    cs.endText()
                                }
                                "SIGNATURE" -> {
                                    val sigPath = geom.imagePath
                                    if (sigPath != null && File(sigPath).exists()) {
                                        val bmp = BitmapFactory.decodeFile(sigPath)
                                        if (bmp != null) {
                                            val pdImg = LosslessFactory.createFromImage(pd, bmp)
                                            cs.drawImage(pdImg, rectX, rectY, rectW.coerceAtLeast(120f), rectH.coerceAtLeast(48f))
                                            bmp.recycle()
                                        }
                                    }
                                }
                            }
                            cs.restoreGraphicsState()
                        }
                    }
                }
                pd.save(outputFile)
            }
            outputFile
        }
    }

    fun printPdf(activityContext: Context, filePath: String, jobName: String): Result<Unit> = runCatching {
        val file = File(filePath)
        if (!file.exists()) error("Document file not found for printing.")
        val printManager = activityContext.getSystemService(Context.PRINT_SERVICE) as? PrintManager
            ?: error("System Print Service is unavailable on this device.")
        printManager.print(jobName, PdfStudioPrintAdapter(file), PrintAttributes.Builder().build())
    }
}

sealed interface PagePlanEntry {
    data class Existing(val sourceIndex: Int, val addedRotation: Int = 0, val cropMarginPercent: Float = 0f) : PagePlanEntry
    data class Blank(val preset: PageSizePreset = PageSizePreset.A4) : PagePlanEntry
    data class ImagePage(val imagePath: String) : PagePlanEntry
}

data class OcrTextBox(
    val text: String,
    val leftNorm: Float,
    val topNorm: Float,
    val rightNorm: Float,
    val bottomNorm: Float,
    val confidence: Float? = null
)

private class PdfStudioPrintAdapter(private val file: File) : PrintDocumentAdapter() {
    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: android.os.Bundle?
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        val info = PrintDocumentInfo.Builder(file.name)
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
            .build()
        callback.onLayoutFinished(info, true)
    }

    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback
    ) {
        try {
            FileInputStream(file).use { input ->
                FileOutputStream(destination.fileDescriptor).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        if (cancellationSignal?.isCanceled == true) {
                            callback.onWriteCancelled()
                            return
                        }
                        output.write(buffer, 0, read)
                    }
                }
            }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: Exception) {
            callback.onWriteFailed(e.localizedMessage ?: "Failed to stream PDF to printer.")
        }
    }
}
