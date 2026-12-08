package com.example.vision

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Normalized coordinate in [0f, 1f] relative to the source image width and height.
 */
data class NormalizedPoint(
    val x: Float,
    val y: Float
) {
    fun clamped(): NormalizedPoint = NormalizedPoint(
        x = x.coerceIn(0f, 1f),
        y = y.coerceIn(0f, 1f)
    )

    fun distanceTo(other: NormalizedPoint): Float = hypot(x - other.x, y - other.y)
}

/**
 * Four corners of a document in normalized [0, 1] space, ordered clockwise starting top-left.
 */
data class DocumentQuad(
    val topLeft: NormalizedPoint,
    val topRight: NormalizedPoint,
    val bottomRight: NormalizedPoint,
    val bottomLeft: NormalizedPoint
) {
    fun asList(): List<NormalizedPoint> = listOf(topLeft, topRight, bottomRight, bottomLeft)

    fun clamped(): DocumentQuad = DocumentQuad(
        topLeft = topLeft.clamped(),
        topRight = topRight.clamped(),
        bottomRight = bottomRight.clamped(),
        bottomLeft = bottomLeft.clamped()
    )

    /**
     * Returns points canonically ordered as topLeft, topRight, bottomRight, bottomLeft.
     */
    fun ordered(): DocumentQuad = fromUnorderedPoints(asList())

    /**
     * Normalized polygon area via Shoelace formula (0f..1f).
     */
    fun area(): Float {
        val pts = asList()
        var sum = 0f
        for (i in 0 until 4) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            sum += (a.x * b.y - b.x * a.y)
        }
        return abs(sum) * 0.5f
    }

    /**
     * Checks whether the quadrilateral is strictly convex with consistent winding.
     */
    fun isConvex(): Boolean {
        val pts = asList()
        var sign = 0f
        for (i in 0 until 4) {
            val p0 = pts[i]
            val p1 = pts[(i + 1) % 4]
            val p2 = pts[(i + 2) % 4]
            val cross = (p1.x - p0.x) * (p2.y - p1.y) - (p1.y - p0.y) * (p2.x - p1.x)
            if (abs(cross) < 1e-6f) return false
            if (sign == 0f) {
                sign = cross
            } else if (sign * cross < 0f) {
                return false
            }
        }
        return true
    }

    /**
     * Computes the minimum and maximum interior angles in degrees using real aspect ratio.
     */
    fun interiorAngleRangeDegrees(imageAspect: Float = 1f): Pair<Float, Float> {
        val pts = asList().map { NormalizedPoint(it.x * imageAspect, it.y) }
        var minDeg = 180f
        var maxDeg = 0f
        for (i in 0 until 4) {
            val prev = pts[(i + 3) % 4]
            val curr = pts[i]
            val next = pts[(i + 1) % 4]
            val v1x = prev.x - curr.x
            val v1y = prev.y - curr.y
            val v2x = next.x - curr.x
            val v2y = next.y - curr.y
            val m1 = hypot(v1x, v1y)
            val m2 = hypot(v2x, v2y)
            if (m1 < 1e-5f || m2 < 1e-5f) return 0f to 180f
            val cosVal = ((v1x * v2x + v1y * v2y) / (m1 * m2)).coerceIn(-1f, 1f)
            val deg = Math.toDegrees(acos(cosVal.toDouble())).toFloat()
            minDeg = min(minDeg, deg)
            maxDeg = max(maxDeg, deg)
        }
        return minDeg to maxDeg
    }

    /**
     * Estimates unwarped document width/height aspect ratio in real pixel proportions.
     */
    fun estimatedAspectRatio(imageWidth: Int, imageHeight: Int): Float {
        val w = imageWidth.toFloat().coerceAtLeast(1f)
        val h = imageHeight.toFloat().coerceAtLeast(1f)
        val topW = hypot((topRight.x - topLeft.x) * w, (topRight.y - topLeft.y) * h)
        val bottomW = hypot((bottomRight.x - bottomLeft.x) * w, (bottomRight.y - bottomLeft.y) * h)
        val leftH = hypot((bottomLeft.x - topLeft.x) * w, (bottomLeft.y - topLeft.y) * h)
        val rightH = hypot((bottomRight.x - topRight.x) * w, (bottomRight.y - topRight.y) * h)
        val avgW = max(topW, bottomW) * 0.65f + min(topW, bottomW) * 0.35f
        val avgH = max(leftH, rightH) * 0.65f + min(leftH, rightH) * 0.35f
        return (avgW / avgH.coerceAtLeast(1f)).coerceIn(0.25f, 4.0f)
    }

    fun maxCornerDelta(other: DocumentQuad): Float {
        return maxOf(
            topLeft.distanceTo(other.topLeft),
            topRight.distanceTo(other.topRight),
            bottomRight.distanceTo(other.bottomRight),
            bottomLeft.distanceTo(other.bottomLeft)
        )
    }

    fun lerp(target: DocumentQuad, alpha: Float): DocumentQuad {
        val t = alpha.coerceIn(0f, 1f)
        fun mix(a: NormalizedPoint, b: NormalizedPoint) = NormalizedPoint(
            x = a.x + (b.x - a.x) * t,
            y = a.y + (b.y - a.y) * t
        )
        return DocumentQuad(
            topLeft = mix(topLeft, target.topLeft),
            topRight = mix(topRight, target.topRight),
            bottomRight = mix(bottomRight, target.bottomRight),
            bottomLeft = mix(bottomLeft, target.bottomLeft)
        )
    }

    fun toStorageString(): String =
        "${topLeft.x},${topLeft.y};${topRight.x},${topRight.y};${bottomRight.x},${bottomRight.y};${bottomLeft.x},${bottomLeft.y}"

    companion object {
        fun fullFrame(): DocumentQuad = DocumentQuad(
            topLeft = NormalizedPoint(0.02f, 0.02f),
            topRight = NormalizedPoint(0.98f, 0.02f),
            bottomRight = NormalizedPoint(0.98f, 0.98f),
            bottomLeft = NormalizedPoint(0.02f, 0.98f)
        )

        fun defaultCentered(): DocumentQuad = DocumentQuad(
            topLeft = NormalizedPoint(0.10f, 0.12f),
            topRight = NormalizedPoint(0.90f, 0.12f),
            bottomRight = NormalizedPoint(0.90f, 0.88f),
            bottomLeft = NormalizedPoint(0.10f, 0.88f)
        )

        fun fromUnorderedPoints(points: List<NormalizedPoint>): DocumentQuad {
            require(points.size == 4) { "DocumentQuad requires exactly 4 points" }
            val cx = points.sumOf { it.x.toDouble() }.toFloat() / 4f
            val cy = points.sumOf { it.y.toDouble() }.toFloat() / 4f

            // Sort clockwise around centroid starting from top-left quadrant (-PI..-PI/2)
            val sortedByAngle = points.sortedBy { pt ->
                kotlin.math.atan2((pt.y - cy).toDouble(), (pt.x - cx).toDouble())
            }
            // Find the vertex with smallest x + y as topLeft, then follow clockwise order
            val tlIndex = sortedByAngle.indices.minByOrNull { i ->
                sortedByAngle[i].x + sortedByAngle[i].y
            } ?: 0
            return DocumentQuad(
                topLeft = sortedByAngle[tlIndex].clamped(),
                topRight = sortedByAngle[(tlIndex + 1) % 4].clamped(),
                bottomRight = sortedByAngle[(tlIndex + 2) % 4].clamped(),
                bottomLeft = sortedByAngle[(tlIndex + 3) % 4].clamped()
            )
        }

        fun fromStorageString(raw: String): DocumentQuad {
            return runCatching {
                val parts = raw.split(";")
                if (parts.size != 4) return defaultCentered()
                val pts = parts.map { pair ->
                    val xy = pair.split(",")
                    NormalizedPoint(xy[0].toFloat(), xy[1].toFloat())
                }
                DocumentQuad(pts[0], pts[1], pts[2], pts[3]).clamped()
            }.getOrDefault(defaultCentered())
        }
    }
}

enum class CaptureMode(val label: String) {
    DOCUMENT("Document"),
    BOOK_SPLIT("Book Split"),
    ID_CARD("ID Card"),
    COPY_CROP("Copy Crop")
}

enum class PageSizePreset(val label: String, val aspectRatio: Float?) {
    AUTO("Auto Size", null),
    A4("A4", 210f / 297f),
    LETTER("Letter", 8.5f / 11f),
    LEGAL("Legal", 8.5f / 14f),
    BOOK_HALF("Book Page", 0.68f),
    ID_CARD("ID Card", 85.6f / 53.98f),
    SQUARE("Square", 1f),
    FREE_COPY("Copy Crop", null);

    companion object {
        fun inferFromAspect(aspect: Float): PageSizePreset {
            return when {
                aspect in 1.42f..1.76f -> ID_CARD
                aspect in 0.92f..1.08f -> SQUARE
                aspect in 0.67f..0.74f -> A4
                aspect in 0.74f..0.82f -> LETTER
                aspect in 0.56f..0.67f -> LEGAL
                else -> AUTO
            }
        }
    }
}

enum class ColorFilterMode(val label: String) {
    AUTO_COLOR("Auto Color"),
    CLEAN_WHITE("Clean White"),
    ROUGH_COPY("Rough Copy"),
    COLORED_PAGE("Colored Page"),
    CRISP_BW("Crisp B&W"),
    WHITEBOARD("Whiteboard"),
    ORIGINAL("Original")
}

enum class PaperProfile(val displayName: String) {
    WHITE_PAPER("White Paper"),
    ROUGH_NOTEBOOK("Rough Copy"),
    COLORED_PAGE("Colored Page")
}

data class PageAdjustments(
    val brightness: Float = 0f,       // -0.35f..0.35f
    val contrast: Float = 0f,         // -0.35f..0.5f
    val sharpness: Float = 0.35f,     // 0f..1f
    val shadowCleanup: Float = 0.70f  // 0f..1f
) {
    fun toStorageString(): String = "$brightness,$contrast,$sharpness,$shadowCleanup"

    companion object {
        fun fromStorageString(raw: String): PageAdjustments {
            return runCatching {
                val p = raw.split(",")
                PageAdjustments(
                    brightness = p.getOrNull(0)?.toFloat() ?: 0f,
                    contrast = p.getOrNull(1)?.toFloat() ?: 0f,
                    sharpness = p.getOrNull(2)?.toFloat() ?: 0.35f,
                    shadowCleanup = p.getOrNull(3)?.toFloat() ?: 0.70f
                )
            }.getOrDefault(PageAdjustments())
        }
    }
}

enum class EraserBrushMode(val label: String) {
    SMART_PAPER_MATCH("Smart Match"),
    PURE_WHITE("Pure White")
}

data class CleanupStroke(
    val points: List<NormalizedPoint>,
    val radiusNorm: Float,
    val mode: EraserBrushMode
) {
    fun toStorageString(): String {
        val pts = points.joinToString("|") { "${it.x}:${it.y}" }
        return "${mode.name}#$radiusNorm#$pts"
    }

    companion object {
        fun serializeList(strokes: List<CleanupStroke>): String =
            strokes.joinToString("\n") { it.toStorageString() }

        fun deserializeList(raw: String): List<CleanupStroke> {
            if (raw.isBlank()) return emptyList()
            return raw.lines().mapNotNull { line ->
                runCatching {
                    val parts = line.split("#")
                    if (parts.size < 3) return@mapNotNull null
                    val mode = EraserBrushMode.valueOf(parts[0])
                    val radius = parts[1].toFloat()
                    val pts = parts[2].split("|").mapNotNull { token ->
                        val xy = token.split(":")
                        if (xy.size == 2) NormalizedPoint(xy[0].toFloat(), xy[1].toFloat()) else null
                    }
                    if (pts.isEmpty()) null else CleanupStroke(pts, radius, mode)
                }.getOrNull()
            }
        }
    }
}

data class QuadDetectionResult(
    val quad: DocumentQuad,
    val confidence: Float,
    val detectedPageSize: PageSizePreset,
    val foundDocument: Boolean
)

enum class DocumentCategory(val label: String) {
    ALL("All"),
    DOCUMENT("Documents"),
    BOOK("Books"),
    ID_CARD("ID Cards"),
    NOTE("Rough Notes")
}

enum class PdfPageLayout(val label: String) {
    AUTO_FIT("Auto Fit"),
    A4("A4 Standard"),
    LETTER("US Letter")
}

enum class PdfExportQuality(val label: String, val jpegQuality: Int, val maxEdgePx: Int) {
    HIGH("Studio HD", 92, 2200),
    BALANCED("Balanced", 82, 1650),
    COMPACT("Compact", 68, 1200)
}
