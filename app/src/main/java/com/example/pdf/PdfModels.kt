package com.example.pdf

import org.json.JSONArray
import org.json.JSONObject

data class PageDimension(
    val pageIndex: Int,
    val widthPoints: Float,
    val heightPoints: Float,
    val rotation: Int
) {
    val widthMm: Int get() = (widthPoints * 25.4f / 72f).toInt()
    val heightMm: Int get() = (heightPoints * 25.4f / 72f).toInt()
}

data class PdfMetadata(
    val title: String? = null,
    val author: String? = null,
    val subject: String? = null,
    val keywords: String? = null,
    val creator: String? = null,
    val producer: String? = null,
    val creationDate: String? = null,
    val modificationDate: String? = null
)

data class PdfDocumentInfo(
    val fileName: String,
    val filePath: String,
    val fileSizeBytes: Long,
    val pageCount: Int,
    val pages: List<PageDimension>,
    val metadata: PdfMetadata,
    val isEncrypted: Boolean,
    val canPrint: Boolean,
    val canCopy: Boolean,
    val canModify: Boolean,
    val hasSignatures: Boolean,
    val signatureCount: Int,
    val hasFormFields: Boolean,
    val formFieldCount: Int,
    val attachmentCount: Int,
    val hasSearchableText: Boolean,
    val outlineItems: List<PdfOutlineNode>
)

data class PdfOutlineNode(
    val title: String,
    val pageIndex: Int,
    val level: Int
)

data class SearchMatch(
    val pageIndex: Int,
    val snippet: String,
    val matchCountOnPage: Int
)

enum class FormFieldType { TEXT, CHECKBOX, RADIO, DROPDOWN, UNKNOWN }

data class PdfFormFieldModel(
    val fullyQualifiedName: String,
    val label: String,
    val type: FormFieldType,
    val value: String,
    val isChecked: Boolean = false,
    val options: List<String> = emptyList(),
    val isRequired: Boolean = false,
    val isReadOnly: Boolean = false
)

enum class SignatureOutcome(val label: String) {
    VALID_AND_TRUSTED("Valid and trusted"),
    VALID_BUT_UNTRUSTED("Valid but untrusted"),
    INVALID("Invalid"),
    DOCUMENT_MODIFIED("Document modified"),
    EXPIRED_CERTIFICATE("Expired certificate"),
    REVOKED_CERTIFICATE("Revoked certificate"),
    UNABLE_TO_VERIFY("Unable to verify")
}

data class SignatureVerificationItem(
    val fieldName: String,
    val signerName: String,
    val issuerName: String,
    val serialNumber: String,
    val signingTime: String?,
    val reason: String?,
    val location: String?,
    val subFilter: String?,
    val signatureAlgorithm: String?,
    val cryptographicValid: Boolean,
    val coversWholeDocument: Boolean,
    val documentModifiedAfterSigning: Boolean,
    val certificateValidNow: Boolean,
    val certificateValidAtSigningTime: Boolean?,
    val certificateExpired: Boolean,
    val validFrom: String?,
    val validUntil: String?,
    val trustedBySystemStore: Boolean,
    val trustPolicyName: String,
    val timestampPresent: Boolean,
    val timestampVerified: Boolean,
    val timestampDetails: String,
    val revocationStatus: String,
    val ltvAvailable: Boolean,
    val ltvDetails: String,
    val outcome: SignatureOutcome,
    val summaryExplanation: String
)

data class SignatureVerificationReport(
    val fileName: String,
    val totalSignatures: Int,
    val items: List<SignatureVerificationItem>,
    val verifiedAtMillis: Long = System.currentTimeMillis()
)

enum class PageSizePreset(val label: String, val widthPt: Float, val heightPt: Float) {
    A4("A4 (210 × 297 mm)", 595.28f, 841.89f),
    A5("A5 (148 × 210 mm)", 419.53f, 595.28f),
    LETTER("US Letter (8.5 × 11 in)", 612f, 792f),
    LEGAL("US Legal (8.5 × 14 in)", 612f, 1008f),
    ORIGINAL("Original Aspect", 0f, 0f)
}

enum class CompressionPreset(val label: String, val description: String, val jpegQuality: Int, val targetDpi: Int) {
    HIGH_QUALITY("High Quality", "Best for print & small text (150 DPI, 85%)", 85, 150),
    BALANCED("Balanced", "Good readability & smaller size (120 DPI, 68%)", 68, 120),
    COMPACT("Compact", "Maximum size reduction (96 DPI, 50%)", 50, 96)
}

enum class ExportImageFormat(val label: String, val ext: String) {
    PNG("PNG (Lossless)", "png"),
    JPG("JPG (Smaller)", "jpg")
}

data class WatermarkConfig(
    val text: String,
    val opacity: Float = 0.22f,
    val fontSize: Float = 44f,
    val rotationDegrees: Float = 40f,
    val colorRgb: Int = 0x5B6472
)

data class HeaderFooterConfig(
    val headerLeft: String = "",
    val headerCenter: String = "",
    val headerRight: String = "",
    val footerLeft: String = "",
    val footerCenter: String = "",
    val footerRight: String = "",
    val includePageNumbers: Boolean = true,
    val batesPrefix: String = "",
    val batesStartNumber: Int = 1,
    val batesDigits: Int = 6,
    val marginPoints: Float = 28f
)

data class RedactionRect(
    val pageIndex: Int,
    val leftNorm: Float,
    val topNorm: Float,
    val rightNorm: Float,
    val bottomNorm: Float,
    val label: String = "Redacted"
)

data class PageDiffItem(
    val pageNumber: Int,
    val addedLines: List<String>,
    val removedLines: List<String>,
    val isIdentical: Boolean
)

data class PdfComparisonResult(
    val fileAName: String,
    val fileBName: String,
    val pagesA: Int,
    val pagesB: Int,
    val pageDiffs: List<PageDiffItem>,
    val totalAdditions: Int,
    val totalRemovals: Int
)

data class NormalizedPoint(val x: Float, val y: Float)

data class AnnotationGeometry(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 0f,
    val bottom: Float = 0f,
    val points: List<NormalizedPoint> = emptyList(),
    val imagePath: String? = null,
    val calibrationFactorMmPerNormUnit: Float? = null
) {
    fun toJson(): String {
        val obj = JSONObject()
        obj.put("l", left.toDouble())
        obj.put("t", top.toDouble())
        obj.put("r", right.toDouble())
        obj.put("b", bottom.toDouble())
        if (imagePath != null) obj.put("img", imagePath)
        if (calibrationFactorMmPerNormUnit != null) obj.put("cal", calibrationFactorMmPerNormUnit.toDouble())
        if (points.isNotEmpty()) {
            val arr = JSONArray()
            points.forEach { pt ->
                arr.put(JSONArray().put(pt.x.toDouble()).put(pt.y.toDouble()))
            }
            obj.put("pts", arr)
        }
        return obj.toString()
    }

    companion object {
        fun fromJson(raw: String): AnnotationGeometry {
            return runCatching {
                val obj = JSONObject(raw)
                val pts = mutableListOf<NormalizedPoint>()
                val arr = obj.optJSONArray("pts")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val pair = arr.optJSONArray(i)
                        if (pair != null && pair.length() >= 2) {
                            pts.add(NormalizedPoint(pair.getDouble(0).toFloat(), pair.getDouble(1).toFloat()))
                        }
                    }
                }
                AnnotationGeometry(
                    left = obj.optDouble("l", 0.0).toFloat(),
                    top = obj.optDouble("t", 0.0).toFloat(),
                    right = obj.optDouble("r", 0.0).toFloat(),
                    bottom = obj.optDouble("b", 0.0).toFloat(),
                    points = pts,
                    imagePath = if (obj.has("img")) obj.optString("img") else null,
                    calibrationFactorMmPerNormUnit = if (obj.has("cal")) obj.optDouble("cal").toFloat() else null
                )
            }.getOrDefault(AnnotationGeometry())
        }
    }
}

object PageRangeParser {
    /**
     * Parses expressions such as "1-5, 8, 10-12" into 0-based sorted unique page indices.
     */
    fun parse(expression: String, totalPages: Int): List<Int> {
        if (totalPages <= 0) return emptyList()
        val trimmed = expression.trim()
        if (trimmed.isEmpty()) return (0 until totalPages).toList()

        val result = linkedSetOf<Int>()
        for (token in trimmed.split(",", ";")) {
            val part = token.trim()
            if (part.isEmpty()) continue
            if (part.contains("-")) {
                val bounds = part.split("-").mapNotNull { it.trim().toIntOrNull() }
                if (bounds.size == 2) {
                    val start = bounds[0].coerceIn(1, totalPages)
                    val end = bounds[1].coerceIn(1, totalPages)
                    if (start <= end) {
                        for (p in start..end) result.add(p - 1)
                    } else {
                        for (p in start downTo end) result.add(p - 1)
                    }
                }
            } else {
                val pageNum = part.toIntOrNull()
                if (pageNum != null && pageNum in 1..totalPages) {
                    result.add(pageNum - 1)
                }
            }
        }
        return result.toList()
    }
}
