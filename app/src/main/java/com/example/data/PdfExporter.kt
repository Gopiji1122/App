package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.example.vision.PdfExportQuality
import com.example.vision.PdfPageLayout
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.math.min

/**
 * High-efficiency ISO 32000-1 (PDF 1.4) multi-page PDF generator that embeds crisp
 * JPEG (/DCTDecode) page streams directly with exact A4, US Letter, or Auto-Fit PostScript media boxes.
 */
class PdfExporter(
    private val context: Context,
    private val fileStorage: LocalFileStorage
) {

    data class ExportResult(
        val file: File,
        val sizeBytes: Long,
        val pageCount: Int
    )

    private data class EncodedPage(
        val jpegBytes: ByteArray,
        val imgWidth: Int,
        val imgHeight: Int,
        val pageWidthPt: Float,
        val pageHeightPt: Float
    )

    /**
     * Builds a standards-compliant multi-page PDF document from ordered scanned pages.
     */
    fun exportToPdf(
        title: String,
        pages: List<ScannedPageEntity>,
        layout: PdfPageLayout = PdfPageLayout.AUTO_FIT,
        quality: PdfExportQuality = PdfExportQuality.HIGH
    ): ExportResult {
        require(pages.isNotEmpty()) { "Cannot export an empty document" }

        val encodedPages = ArrayList<EncodedPage>(pages.size)
        for (page in pages) {
            val bmp = fileStorage.decodeSampledBitmap(page.processedImagePath, quality.maxEdgePx)
                ?: continue
            val jpegStream = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, quality.jpegQuality, jpegStream)
            val jpegBytes = jpegStream.toByteArray()
            val (pageW, pageH) = computePagePoints(bmp.width, bmp.height, layout)
            encodedPages.add(
                EncodedPage(
                    jpegBytes = jpegBytes,
                    imgWidth = bmp.width,
                    imgHeight = bmp.height,
                    pageWidthPt = pageW,
                    pageHeightPt = pageH
                )
            )
            bmp.recycle()
        }
        require(encodedPages.isNotEmpty()) { "No readable page images found to export" }

        val outFile = fileStorage.createExportPdfFile(title)
        writePdf14(encodedPages, layout, outFile)

        return ExportResult(
            file = outFile,
            sizeBytes = outFile.length(),
            pageCount = encodedPages.size
        )
    }

    private fun writePdf14(
        pages: List<EncodedPage>,
        layout: PdfPageLayout,
        outFile: File
    ) {
        val totalObjects = 2 + pages.size * 3
        val offsets = LongArray(totalObjects + 1)

        FileOutputStream(outFile).use { fos ->
            var cursor = 0L

            fun writeBytes(bytes: ByteArray) {
                fos.write(bytes)
                cursor += bytes.size
            }

            fun writeAscii(text: String) {
                writeBytes(text.toByteArray(StandardCharsets.US_ASCII))
            }

            // PDF 1.4 Header + binary marker
            writeAscii("%PDF-1.4\n")
            writeBytes(byteArrayOf('%'.code.toByte(), 0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), '\n'.code.toByte()))

            // 1 0 obj: Document Catalog
            offsets[1] = cursor
            writeAscii("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")

            // 2 0 obj: Pages Tree Root
            offsets[2] = cursor
            val kidsRefs = (pages.indices).joinToString(" ") { idx -> "${3 + idx * 3} 0 R" }
            writeAscii("2 0 obj\n<< /Type /Pages /Kids [$kidsRefs] /Count ${pages.size} >>\nendobj\n")

            val marginPt = if (layout == PdfPageLayout.AUTO_FIT) 0f else 18f

            pages.forEachIndexed { idx, page ->
                val pageObjNum = 3 + idx * 3
                val imgObjNum = pageObjNum + 1
                val contentObjNum = pageObjNum + 2

                val availW = (page.pageWidthPt - marginPt * 2f).coerceAtLeast(1f)
                val availH = (page.pageHeightPt - marginPt * 2f).coerceAtLeast(1f)
                val scale = min(availW / page.imgWidth.toFloat(), availH / page.imgHeight.toFloat())
                val drawW = page.imgWidth * scale
                val drawH = page.imgHeight * scale
                val offsetX = (page.pageWidthPt - drawW) * 0.5f
                val offsetY = (page.pageHeightPt - drawH) * 0.5f

                // Page Dictionary Object
                offsets[pageObjNum] = cursor
                writeAscii(
                    String.format(
                        Locale.US,
                        "%d 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 %.2f %.2f] " +
                            "/Resources << /XObject << /Im0 %d 0 R >> >> /Contents %d 0 R >>\nendobj\n",
                        pageObjNum, page.pageWidthPt, page.pageHeightPt, imgObjNum, contentObjNum
                    )
                )

                // Image XObject (Embedded JPEG /DCTDecode)
                offsets[imgObjNum] = cursor
                writeAscii(
                    "$imgObjNum 0 obj\n<< /Type /XObject /Subtype /Image " +
                        "/Width ${page.imgWidth} /Height ${page.imgHeight} " +
                        "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode " +
                        "/Length ${page.jpegBytes.size} >>\nstream\n"
                )
                writeBytes(page.jpegBytes)
                writeAscii("\nendstream\nendobj\n")

                // Page Content Stream (centers and scales image cleanly on page)
                val contentStream = String.format(
                    Locale.US,
                    "q\n%.2f 0 0 %.2f %.2f %.2f cm\n/Im0 Do\nQ\n",
                    drawW, drawH, offsetX, offsetY
                )
                val contentBytes = contentStream.toByteArray(StandardCharsets.US_ASCII)
                offsets[contentObjNum] = cursor
                writeAscii("$contentObjNum 0 obj\n<< /Length ${contentBytes.size} >>\nstream\n")
                writeBytes(contentBytes)
                writeAscii("endstream\nendobj\n")
            }

            // Cross-Reference Table
            val xrefStart = cursor
            writeAscii("xref\n0 ${totalObjects + 1}\n")
            writeAscii("0000000000 65535 f \n")
            for (objNum in 1..totalObjects) {
                writeAscii(String.format(Locale.US, "%010d 00000 n \n", offsets[objNum]))
            }

            // Trailer
            writeAscii(
                "trailer\n<< /Size ${totalObjects + 1} /Root 1 0 R >>\n" +
                    "startxref\n$xrefStart\n%%EOF\n"
            )
        }
    }

    /**
     * Streams a generated PDF file to a user-selected Storage Access Framework URI (zero permissions).
     */
    fun copyPdfToUserUri(pdfFile: File, destinationUri: Uri): Boolean {
        return runCatching {
            context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                FileInputStream(pdfFile).use { input ->
                    input.copyTo(out)
                }
            } != null
        }.getOrDefault(false)
    }

    private fun computePagePoints(
        imgW: Int,
        imgH: Int,
        layout: PdfPageLayout
    ): Pair<Float, Float> {
        val isLandscape = imgW > imgH
        return when (layout) {
            PdfPageLayout.A4 -> {
                // ISO A4 in PostScript points (72 pt/inch): 595.28 x 841.89
                if (isLandscape) 841.89f to 595.28f else 595.28f to 841.89f
            }
            PdfPageLayout.LETTER -> {
                // US Letter in PostScript points: 612 x 792
                if (isLandscape) 792f to 612f else 612f to 792f
            }
            PdfPageLayout.AUTO_FIT -> {
                val aspect = imgW.toFloat() / imgH.toFloat().coerceAtLeast(1f)
                if (isLandscape) {
                    841.89f to (841.89f / aspect).coerceIn(280f, 841.89f)
                } else {
                    595.28f to (595.28f / aspect).coerceIn(280f, 1100f)
                }
            }
        }
    }
}
