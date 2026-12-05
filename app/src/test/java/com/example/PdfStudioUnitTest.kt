package com.example

import com.example.pdf.AnnotationGeometry
import com.example.pdf.NormalizedPoint
import com.example.pdf.PageRangeParser
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PdfStudioUnitTest {

    @Test
    fun pageRangeParser_parsesMixedRangesAndDeduplicates() {
        val parsed = PageRangeParser.parse("1-3, 5, 2, 8-10", totalPages = 12)
        assertEquals(listOf(0, 1, 2, 4, 7, 8, 9), parsed)
    }

    @Test
    fun pageRangeParser_emptyReturnsAllPages() {
        val parsed = PageRangeParser.parse("", totalPages = 4)
        assertEquals(listOf(0, 1, 2, 3), parsed)
    }

    @Test
    fun annotationGeometry_roundTripsCleanly() {
        val original = AnnotationGeometry(
            left = 0.1f,
            top = 0.2f,
            right = 0.7f,
            bottom = 0.5f,
            points = listOf(NormalizedPoint(0.1f, 0.2f), NormalizedPoint(0.5f, 0.6f)),
            imagePath = "/tmp/sig.png",
            calibrationFactorMmPerNormUnit = 210f
        )
        val restored = AnnotationGeometry.fromJson(original.toJson())
        assertEquals(original.left, restored.left, 0.001f)
        assertEquals(original.right, restored.right, 0.001f)
        assertEquals(original.points.size, restored.points.size)
        assertEquals(original.imagePath, restored.imagePath)
    }
}
