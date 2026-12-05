package com.offlinepdf.studio.core.pdf

import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.PDFAnnotation
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.PDFPage
import com.artifex.mupdf.fitz.PDFWidget
import com.artifex.mupdf.fitz.Rect
import com.offlinepdf.studio.core.common.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min

enum class AcroFieldKind(val label: String) {
    TEXT("Text Field"),
    CHECKBOX("Checkbox"),
    RADIO("Radio Button"),
    COMBOBOX("Dropdown"),
    LISTBOX("List Box"),
    OTHER("Form Field")
}

data class AcroFormFieldItem(
    val pageIndex: Int,
    val widgetIndex: Int,
    val label: String,
    val kind: AcroFieldKind,
    val value: String,
    val options: List<String> = emptyList(),
    val isReadOnly: Boolean = false
)

/**
 * Real offline MuPDF 1.28.5 AcroForm reader/writer (PDFPage.widgets + PDFWidget)
 * AND true permanent content-stream redaction (PDFAnnotation.TYPE_REDACT + PDFPage.applyRedactions).
 */
@Singleton
class MuPdfAcroFormAndRedactionEngine @Inject constructor(
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    suspend fun readAcroFormFields(pdfPath: String, password: String? = null): Result<List<AcroFormFieldItem>> =
        withContext(ioDispatcher) {
            runCatching {
                val doc = Document.openDocument(pdfPath)
                val pdf = doc as? PDFDocument ?: run {
                    doc.destroy()
                    throw IllegalStateException("Not a valid PDF document.")
                }
                try {
                    if (pdf.needsPassword()) {
                        val ok = !password.isNullOrEmpty() && pdf.authenticatePassword(password)
                        if (!ok) throw IllegalStateException("Password required.")
                    }
                    val fields = mutableListOf<AcroFormFieldItem>()
                    val total = pdf.countPages()
                    for (pIdx in 0 until total) {
                        val page = pdf.loadPage(pIdx)
                        val pdfPage = page as? PDFPage
                        try {
                            val widgets = pdfPage?.widgets ?: continue
                            widgets.forEachIndexed { wIdx, w ->
                                val kind = mapWidgetKind(w.fieldType)
                                if (kind != AcroFieldKind.OTHER) {
                                    val lbl = runCatching { w.label }.getOrNull().orEmpty()
                                        .ifBlank { "${kind.label} #${wIdx + 1} (Page ${pIdx + 1})" }
                                    val value = runCatching { w.value }.getOrNull().orEmpty()
                                    val opts = runCatching { w.options?.toList() }.getOrNull().orEmpty()
                                    val ro = runCatching { w.isReadOnly }.getOrDefault(false)
                                    fields.add(
                                        AcroFormFieldItem(
                                            pageIndex = pIdx,
                                            widgetIndex = wIdx,
                                            label = lbl,
                                            kind = kind,
                                            value = value,
                                            options = opts,
                                            isReadOnly = ro
                                        )
                                    )
                                }
                            }
                        } finally {
                            page.destroy()
                        }
                    }
                    fields
                } finally {
                    pdf.destroy()
                }
            }
        }

    suspend fun saveAcroFormUpdates(
        sourcePath: String,
        outputPath: String,
        updatedFields: List<AcroFormFieldItem>,
        flattenForms: Boolean = false,
        password: String? = null
    ): Result<Int> = withContext(ioDispatcher) {
        runCatching {
            val doc = Document.openDocument(sourcePath)
            val pdf = doc as? PDFDocument ?: run {
                doc.destroy()
                throw IllegalStateException("Not a valid PDF document.")
            }
            try {
                if (pdf.needsPassword()) {
                    val ok = !password.isNullOrEmpty() && pdf.authenticatePassword(password)
                    if (!ok) throw IllegalStateException("Password required.")
                }
                var updatedCount = 0
                val byPage = updatedFields.groupBy { it.pageIndex }
                for ((pIdx, pageUpdates) in byPage) {
                    val page = pdf.loadPage(pIdx)
                    val pdfPage = page as? PDFPage
                    try {
                        val widgets = pdfPage?.widgets ?: continue
                        for (upd in pageUpdates) {
                            if (upd.isReadOnly || upd.widgetIndex !in widgets.indices) continue
                            val w = widgets[upd.widgetIndex]
                            val applied = when (upd.kind) {
                                AcroFieldKind.TEXT -> runCatching { w.setTextValue(upd.value) }.getOrDefault(false)
                                AcroFieldKind.COMBOBOX, AcroFieldKind.LISTBOX -> runCatching { w.setChoiceValue(upd.value) }.getOrDefault(false)
                                AcroFieldKind.CHECKBOX, AcroFieldKind.RADIO -> runCatching { w.setValue(upd.value) }.getOrDefault(false)
                                else -> false
                            }
                            if (applied) updatedCount++
                        }
                    } finally {
                        page.destroy()
                    }
                }
                if (flattenForms) {
                    pdf.bake(false, true)
                }
                val outFile = File(outputPath).apply { parentFile?.mkdirs() }
                val tmp = File(outFile.parentFile, "${outFile.name}.tmp")
                pdf.save(tmp.absolutePath, "garbage=deduplicate,compress")
                if (outFile.exists()) outFile.delete()
                if (!tmp.renameTo(outFile)) {
                    tmp.copyTo(outFile, overwrite = true)
                    tmp.delete()
                }
                updatedCount
            } finally {
                pdf.destroy()
            }
        }
    }

    /**
     * TRUE PERMANENT REDACTION via MuPDF: creates a TYPE_REDACT annotation and invokes
     * pdfPage.applyRedactions() which permanently strips underlying text & image pixels
     * from the PDF content stream (cannot be copied, searched, or recovered underneath).
     */
    suspend fun applyPermanentRedaction(
        sourcePath: String,
        outputPath: String,
        pageIndex: Int,
        leftNorm: Float,
        topNorm: Float,
        rightNorm: Float,
        bottomNorm: Float,
        password: String? = null
    ): Result<Boolean> = withContext(ioDispatcher) {
        runCatching {
            val doc = Document.openDocument(sourcePath)
            val pdf = doc as? PDFDocument ?: run {
                doc.destroy()
                throw IllegalStateException("Not a valid PDF document.")
            }
            try {
                if (pdf.needsPassword()) {
                    val ok = !password.isNullOrEmpty() && pdf.authenticatePassword(password)
                    if (!ok) throw IllegalStateException("Password required.")
                }
                require(pageIndex in 0 until pdf.countPages()) { "Invalid page index." }
                val page = pdf.loadPage(pageIndex)
                val pdfPage = page as? PDFPage ?: error("Page is not redactable.")
                val redacted: Boolean
                try {
                    val b = pdfPage.bounds
                    val w = max(1f, b.x1 - b.x0)
                    val h = max(1f, b.y1 - b.y0)
                    val l = PdfAnnotationCoordinateMath.toPdfX(min(leftNorm, rightNorm), b.x0, w)
                    val r = PdfAnnotationCoordinateMath.toPdfX(max(leftNorm, rightNorm), b.x0, w)
                    val t = PdfAnnotationCoordinateMath.toPdfY(min(topNorm, bottomNorm), b.y0, h)
                    val bt = PdfAnnotationCoordinateMath.toPdfY(max(topNorm, bottomNorm), b.y0, h)
                    val annot = pdfPage.createAnnotation(PDFAnnotation.TYPE_REDACT)
                    try {
                        annot.setRect(Rect(l, t, max(r, l + 8f), max(bt, t + 8f)))
                        annot.update()
                    } finally {
                        annot.destroy()
                    }
                    redacted = pdfPage.applyRedactions()
                } finally {
                    page.destroy()
                }
                val outFile = File(outputPath).apply { parentFile?.mkdirs() }
                val tmp = File(outFile.parentFile, "${outFile.name}.tmp")
                pdf.save(tmp.absolutePath, "garbage=deduplicate,compress")
                if (outFile.exists()) outFile.delete()
                if (!tmp.renameTo(outFile)) {
                    tmp.copyTo(outFile, overwrite = true)
                    tmp.delete()
                }
                redacted
            } finally {
                pdf.destroy()
            }
        }
    }

    private fun mapWidgetKind(type: Int): AcroFieldKind = when (type) {
        PDFWidget.TYPE_TEXT -> AcroFieldKind.TEXT
        PDFWidget.TYPE_CHECKBOX -> AcroFieldKind.CHECKBOX
        PDFWidget.TYPE_RADIOBUTTON -> AcroFieldKind.RADIO
        PDFWidget.TYPE_COMBOBOX -> AcroFieldKind.COMBOBOX
        PDFWidget.TYPE_LISTBOX -> AcroFieldKind.LISTBOX
        else -> AcroFieldKind.OTHER
    }
}
