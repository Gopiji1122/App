package com.example.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDChoice
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDRadioButton
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Advanced PDF operations: Forms, Security/Passwords, Permanent Redaction, Sanitization,
 * Watermarks/Headers/Footers/Bates Numbering, Compression, Export (PNG/JPG/TXT), Metadata edit, and PDF Compare.
 */
class PdfAdvancedOps(
    private val context: Context,
    private val engine: PdfEngine
) {

    suspend fun updateMetadata(
        sourcePath: String,
        metadata: PdfMetadata,
        outputFile: File,
        password: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val doc = if (password != null) PDDocument.load(File(sourcePath), password) else PDDocument.load(File(sourcePath))
            doc.use { pd ->
                val info = pd.documentInformation
                info.title = metadata.title
                info.author = metadata.author
                info.subject = metadata.subject
                info.keywords = metadata.keywords
                pd.save(outputFile)
            }
            outputFile
        }
    }

    suspend fun readFormFields(filePath: String, password: String? = null): Result<List<PdfFormFieldModel>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val doc = if (password != null) PDDocument.load(File(filePath), password) else PDDocument.load(File(filePath))
                doc.use { pd ->
                    val form = pd.documentCatalog?.acroForm ?: return@use emptyList()
                    form.fieldTree.mapNotNull { field ->
                        val fqn = field.fullyQualifiedName ?: return@mapNotNull null
                        val label = field.alternateFieldName?.takeIf { it.isNotBlank() } ?: fqn
                        when (field) {
                            is PDTextField -> PdfFormFieldModel(
                                fullyQualifiedName = fqn,
                                label = label,
                                type = FormFieldType.TEXT,
                                value = field.valueAsString.orEmpty(),
                                isRequired = field.isRequired,
                                isReadOnly = field.isReadOnly
                            )
                            is PDCheckBox -> PdfFormFieldModel(
                                fullyQualifiedName = fqn,
                                label = label,
                                type = FormFieldType.CHECKBOX,
                                value = if (field.isChecked) "Yes" else "Off",
                                isChecked = field.isChecked,
                                isRequired = field.isRequired,
                                isReadOnly = field.isReadOnly
                            )
                            is PDRadioButton -> PdfFormFieldModel(
                                fullyQualifiedName = fqn,
                                label = label,
                                type = FormFieldType.RADIO,
                                value = field.valueAsString.orEmpty(),
                                options = field.onValues.toList(),
                                isRequired = field.isRequired,
                                isReadOnly = field.isReadOnly
                            )
                            is PDChoice -> PdfFormFieldModel(
                                fullyQualifiedName = fqn,
                                label = label,
                                type = FormFieldType.DROPDOWN,
                                value = field.valueAsString.orEmpty(),
                                options = field.options.orEmpty(),
                                isRequired = field.isRequired,
                                isReadOnly = field.isReadOnly
                            )
                            else -> null
                        }
                    }.toList()
                }
            }
        }

    suspend fun saveFormFields(
        sourcePath: String,
        updatedFields: List<PdfFormFieldModel>,
        outputFile: File,
        password: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val doc = if (password != null) PDDocument.load(File(sourcePath), password) else PDDocument.load(File(sourcePath))
            doc.use { pd ->
                val form = pd.documentCatalog?.acroForm ?: error("This PDF has no interactive AcroForm fields.")
                for (model in updatedFields) {
                    if (model.isReadOnly) continue
                    val field = form.getField(model.fullyQualifiedName) ?: continue
                    runCatching {
                        when (field) {
                            is PDTextField -> field.value = model.value
                            is PDCheckBox -> if (model.isChecked) field.check() else field.unCheck()
                            is PDRadioButton -> if (model.value.isNotBlank()) field.value = model.value
                            is PDChoice -> if (model.value.isNotBlank()) field.setValue(model.value)
                        }
                    }
                }
                form.needAppearances = true
                pd.save(outputFile)
            }
            outputFile
        }
    }

    suspend fun applyWatermarkAndHeaders(
        sourcePath: String,
        watermark: WatermarkConfig?,
        headerFooter: HeaderFooterConfig?,
        pageIndices: List<Int>,
        outputFile: File,
        password: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val doc = if (password != null) PDDocument.load(File(sourcePath), password) else PDDocument.load(File(sourcePath))
            doc.use { pd ->
                val font = engine.loadUnicodeSafeFont(pd)
                val targetSet = if (pageIndices.isEmpty()) (0 until pd.numberOfPages).toSet() else pageIndices.toSet()
                val total = pd.numberOfPages
                var batesCounter = headerFooter?.batesStartNumber ?: 1

                for (i in 0 until total) {
                    if (i !in targetSet) continue
                    val page = pd.getPage(i)
                    val box = page.cropBox ?: page.mediaBox ?: PDRectangle.A4

                    PDPageContentStream(pd, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        if (watermark != null && watermark.text.isNotBlank()) {
                            cs.saveGraphicsState()
                            val gs = PDExtendedGraphicsState().apply {
                                nonStrokingAlphaConstant = watermark.opacity.coerceIn(0.05f, 0.85f)
                            }
                            cs.setGraphicsStateParameters(gs)
                            val r = (watermark.colorRgb shr 16) and 0xFF
                            val g = (watermark.colorRgb shr 8) and 0xFF
                            val b = watermark.colorRgb and 0xFF
                            cs.setNonStrokingColor(r, g, b)
                            val wmText = engine.sanitizeForFont(watermark.text, PDType1Font.HELVETICA_BOLD)
                            val textW = PDType1Font.HELVETICA_BOLD.getStringWidth(wmText) / 1000f * watermark.fontSize
                            cs.beginText()
                            cs.setFont(PDType1Font.HELVETICA_BOLD, watermark.fontSize)
                            val rad = Math.toRadians(watermark.rotationDegrees.toDouble())
                            val cx = box.lowerLeftX + box.width / 2f
                            val cy = box.lowerLeftY + box.height / 2f
                            val m = Matrix.getTranslateInstance(cx, cy)
                            m.concatenate(Matrix.getRotateInstance(rad, 0f, 0f))
                            m.concatenate(Matrix.getTranslateInstance(-textW / 2f, -watermark.fontSize / 3f))
                            cs.setTextMatrix(m)
                            cs.showText(wmText)
                            cs.endText()
                            cs.restoreGraphicsState()
                        }

                        if (headerFooter != null) {
                            cs.saveGraphicsState()
                            cs.setNonStrokingColor(60, 68, 80)
                            val hfSize = 9.5f
                            val m = headerFooter.marginPoints
                            val topY = box.upperRightY - m
                            val botY = box.lowerLeftY + m

                            fun drawAligned(text: String, y: Float, align: Int) {
                                if (text.isBlank()) return
                                val safe = engine.sanitizeForFont(text, font)
                                val tw = runCatching { font.getStringWidth(safe) / 1000f * hfSize }.getOrDefault(safe.length * 5f)
                                val x = when (align) {
                                    0 -> box.lowerLeftX + m
                                    1 -> box.lowerLeftX + (box.width - tw) / 2f
                                    else -> box.upperRightX - m - tw
                                }
                                cs.beginText()
                                cs.setFont(font, hfSize)
                                cs.newLineAtOffset(x, y)
                                cs.showText(safe)
                                cs.endText()
                            }

                            val bates = if (headerFooter.batesPrefix.isNotBlank()) {
                                "${headerFooter.batesPrefix}${batesCounter.toString().padStart(headerFooter.batesDigits, '0')}"
                            } else ""
                            batesCounter++

                            val pageNumStr = if (headerFooter.includePageNumbers) "Page ${i + 1} of $total" else ""

                            drawAligned(headerFooter.headerLeft, topY, 0)
                            drawAligned(headerFooter.headerCenter, topY, 1)
                            drawAligned(headerFooter.headerRight, topY, 2)
                            drawAligned(headerFooter.footerLeft.ifBlank { bates }, botY, 0)
                            drawAligned(headerFooter.footerCenter.ifBlank { pageNumStr }, botY, 1)
                            drawAligned(headerFooter.footerRight, botY, 2)
                            cs.restoreGraphicsState()
                        }
                    }
                }
                pd.save(outputFile)
            }
            outputFile
        }
    }

    suspend fun protectWithPassword(
        sourcePath: String,
        userPassword: String,
        ownerPassword: String,
        allowPrint: Boolean,
        allowCopy: Boolean,
        allowModify: Boolean,
        outputFile: File,
        currentPassword: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val doc = if (currentPassword != null) PDDocument.load(File(sourcePath), currentPassword)
            else PDDocument.load(File(sourcePath))
            doc.use { pd ->
                val ap = AccessPermission().apply {
                    setCanPrint(allowPrint)
                    setCanExtractContent(allowCopy)
                    setCanModify(allowModify)
                    setCanModifyAnnotations(allowModify)
                }
                val policy = StandardProtectionPolicy(
                    ownerPassword.ifBlank { userPassword },
                    userPassword,
                    ap
                ).apply {
                    encryptionKeyLength = 128
                }
                pd.protect(policy)
                pd.save(outputFile)
            }
            outputFile
        }
    }

    suspend fun unlockAndSaveCopy(
        sourcePath: String,
        password: String,
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            PDDocument.load(File(sourcePath), password).use { pd ->
                pd.isAllSecurityToBeRemoved = true
                pd.save(outputFile)
            }
            outputFile
        }
    }

    suspend fun sanitizeDocument(
        sourcePath: String,
        removeMetadata: Boolean,
        removeAnnotations: Boolean,
        removeAttachments: Boolean,
        outputFile: File,
        password: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val doc = if (password != null) PDDocument.load(File(sourcePath), password) else PDDocument.load(File(sourcePath))
            doc.use { pd ->
                if (removeMetadata) {
                    val info = pd.documentInformation
                    info.title = null
                    info.author = null
                    info.subject = null
                    info.keywords = null
                    info.creator = null
                    info.producer = null
                    info.creationDate = null
                    info.modificationDate = null
                    pd.documentCatalog.metadata = null
                }
                if (removeAnnotations) {
                    for (page in pd.pages) {
                        page.annotations = emptyList()
                    }
                }
                if (removeAttachments) {
                    pd.documentCatalog?.names?.embeddedFiles = null
                }
                pd.save(outputFile)
            }
            outputFile
        }
    }

    /**
     * TRUE PERMANENT REDACTION:
     * Renders every affected page to a high-DPI raster bitmap, burns opaque black redaction blocks
     * permanently into pixels, and replaces the page content stream so underlying redacted text
     * CANNOT be searched, selected, copied, or recovered from text operators.
     */
    suspend fun applyPermanentRedaction(
        sourcePath: String,
        regions: List<RedactionRect>,
        outputFile: File,
        password: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (regions.isEmpty()) error("Mark at least one region to redact.")
            val byPage = regions.groupBy { it.pageIndex }
            val srcFile = File(sourcePath)
            val renderFile = if (password != null) {
                val tmp = File(context.cacheDir, "redact_unlock_${System.currentTimeMillis()}.pdf")
                unlockAndSaveCopy(sourcePath, password, tmp).getOrThrow()
            } else srcFile

            try {
                PDDocument.load(renderFile).use { sourceDoc ->
                    ParcelFileDescriptor.open(renderFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        PdfRenderer(pfd).use { renderer ->
                            PDDocument().use { targetDoc ->
                                for (pageIdx in 0 until sourceDoc.numberOfPages) {
                                    val pageRegions = byPage[pageIdx]
                                    if (pageRegions.isNullOrEmpty()) {
                                        targetDoc.importPage(sourceDoc.getPage(pageIdx))
                                    } else {
                                        val origBox = sourceDoc.getPage(pageIdx).cropBox ?: PDRectangle.A4
                                        renderer.openPage(pageIdx).use { rPage ->
                                            val scale = 2.4f
                                            val bmpW = (rPage.width * scale).toInt().coerceIn(800, 2400)
                                            val bmpH = (rPage.height * scale).toInt().coerceIn(800, 3400)
                                            val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                                            val canvas = Canvas(bmp)
                                            canvas.drawColor(Color.WHITE)
                                            rPage.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)

                                            val redactPaint = Paint().apply {
                                                color = Color.BLACK
                                                style = Paint.Style.FILL
                                            }
                                            for (reg in pageRegions) {
                                                val l = reg.leftNorm.coerceIn(0f, 1f) * bmpW
                                                val t = reg.topNorm.coerceIn(0f, 1f) * bmpH
                                                val r = reg.rightNorm.coerceIn(0f, 1f) * bmpW
                                                val b = reg.bottomNorm.coerceIn(0f, 1f) * bmpH
                                                canvas.drawRect(minOf(l, r), minOf(t, b), maxOf(l, r), maxOf(t, b), redactPaint)
                                            }

                                            val newPage = PDPage(origBox)
                                            targetDoc.addPage(newPage)
                                            val pdImg = JPEGFactory.createFromImage(targetDoc, bmp, 0.92f)
                                            PDPageContentStream(targetDoc, newPage).use { cs ->
                                                cs.drawImage(pdImg, origBox.lowerLeftX, origBox.lowerLeftY, origBox.width, origBox.height)
                                            }
                                            bmp.recycle()
                                        }
                                    }
                                }
                                targetDoc.documentInformation.creator = "PDF Studio (Redacted)"
                                targetDoc.save(outputFile)
                            }
                        }
                    }
                }
            } finally {
                if (renderFile != srcFile) renderFile.delete()
            }
            outputFile
        }
    }

    suspend fun compressPdf(
        sourcePath: String,
        targetDpi: Int,
        jpegQuality: Int,
        outputFile: File,
        onProgress: (Float) -> Unit = {}
    ): Result<Pair<Long, Long>> = withContext(Dispatchers.IO) {
        runCatching {
            val srcFile = File(sourcePath)
            val originalSize = srcFile.length()
            val qualityFloat = (jpegQuality / 100f).coerceIn(0.30f, 0.95f)
            val scale = (targetDpi.coerceIn(72, 220) / 72f)

            ParcelFileDescriptor.open(srcFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val total = renderer.pageCount
                    PDDocument().use { outDoc ->
                        for (i in 0 until total) {
                            renderer.openPage(i).use { page ->
                                val w = (page.width * scale).toInt().coerceIn(420, 2200)
                                val h = (page.height * scale).toInt().coerceIn(420, 3100)
                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                Canvas(bmp).drawColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                                val rect = PDRectangle(page.width.toFloat(), page.height.toFloat())
                                val pdPage = PDPage(rect)
                                outDoc.addPage(pdPage)
                                val pdImg = JPEGFactory.createFromImage(outDoc, bmp, qualityFloat)
                                PDPageContentStream(outDoc, pdPage).use { cs ->
                                    cs.drawImage(pdImg, 0f, 0f, rect.width, rect.height)
                                }
                                bmp.recycle()
                            }
                            onProgress((i + 1).toFloat() / total.coerceAtLeast(1))
                        }
                        outDoc.documentInformation.creator = "PDF Studio Optimizer"
                        outDoc.save(outputFile)
                    }
                }
            }
            originalSize to outputFile.length()
        }
    }

    suspend fun exportPagesToImages(
        sourcePath: String,
        pageIndices: List<Int>,
        format: ExportImageFormat,
        dpi: Int = 150,
        quality: Int = 90,
        onProgress: (Float) -> Unit = {}
    ): Result<List<File>> = withContext(Dispatchers.IO) {
        runCatching {
            val srcFile = File(sourcePath)
            val base = srcFile.nameWithoutExtension
            val outDir = File(engine.exportsDir(), "${base}_${System.currentTimeMillis()}").apply { mkdirs() }
            val exported = mutableListOf<File>()
            val scale = dpi.coerceIn(72, 300) / 72f

            ParcelFileDescriptor.open(srcFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val targets = if (pageIndices.isEmpty()) (0 until renderer.pageCount).toList() else pageIndices
                    targets.forEachIndexed { pos, idx ->
                        if (idx in 0 until renderer.pageCount) {
                            renderer.openPage(idx).use { page ->
                                val w = (page.width * scale).toInt().coerceIn(400, 2600)
                                val h = (page.height * scale).toInt().coerceIn(400, 3600)
                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                Canvas(bmp).drawColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                val outFile = File(outDir, "${base}_page_${idx + 1}.${format.ext}")
                                FileOutputStream(outFile).use { fos ->
                                    val cf = if (format == ExportImageFormat.PNG) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                                    bmp.compress(cf, quality.coerceIn(50, 100), fos)
                                }
                                bmp.recycle()
                                exported.add(outFile)
                            }
                        }
                        onProgress((pos + 1).toFloat() / targets.size.coerceAtLeast(1))
                    }
                }
            }
            exported
        }
    }

    suspend fun exportToText(sourcePath: String, password: String? = null): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val pages = engine.extractAllTextByPage(sourcePath, password).getOrThrow()
                val base = File(sourcePath).nameWithoutExtension
                val outFile = engine.uniqueOutputFile(engine.exportsDir(), "${base}_text", "txt")
                val combined = buildString {
                    pages.forEachIndexed { idx, txt ->
                        appendLine("===== Page ${idx + 1} =====")
                        appendLine(txt.ifBlank { "[No embedded text on this page — run OCR for scanned images]" })
                        appendLine()
                    }
                }
                outFile.writeText(combined, Charsets.UTF_8)
                outFile
            }
        }

    suspend fun compareTwoPdfs(pathA: String, pathB: String): Result<PdfComparisonResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val pagesA = engine.extractAllTextByPage(pathA).getOrThrow()
                val pagesB = engine.extractAllTextByPage(pathB).getOrThrow()
                val maxPages = maxOf(pagesA.size, pagesB.size)
                val diffs = mutableListOf<PageDiffItem>()
                var totalAdd = 0
                var totalRem = 0

                for (i in 0 until maxPages) {
                    val linesA = pagesA.getOrNull(i).orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }
                    val linesB = pagesB.getOrNull(i).orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }
                    val setA = linesA.toSet()
                    val setB = linesB.toSet()
                    val added = linesB.filter { it !in setA }
                    val removed = linesA.filter { it !in setB }
                    totalAdd += added.size
                    totalRem += removed.size
                    diffs.add(
                        PageDiffItem(
                            pageNumber = i + 1,
                            addedLines = added,
                            removedLines = removed,
                            isIdentical = added.isEmpty() && removed.isEmpty()
                        )
                    )
                }

                PdfComparisonResult(
                    fileAName = File(pathA).name,
                    fileBName = File(pathB).name,
                    pagesA = pagesA.size,
                    pagesB = pagesB.size,
                    pageDiffs = diffs,
                    totalAdditions = totalAdd,
                    totalRemovals = totalRem
                )
            }
        }
}
