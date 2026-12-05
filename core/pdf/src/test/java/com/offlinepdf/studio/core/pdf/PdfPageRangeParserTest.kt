package com.offlinepdf.studio.core.pdf

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfPageRangeParserTest {
    @Test
    fun parsesSingleAndRangesAndReverseOrder() {
        val res = PdfPageRangeParser.parse("1-3, 5, 8-7", totalPages = 10).getOrThrow()
        assertArrayEquals(intArrayOf(0, 1, 2, 4, 7, 6), res)
    }

    @Test
    fun rejectsOutOfBoundsRange() {
        val res = PdfPageRangeParser.parse("1-12", totalPages = 10)
        assertTrue(res.isFailure)
    }

    @Test
    fun rejectsEmptySpec() {
        val res = PdfPageRangeParser.parse("   ", totalPages = 5)
        assertTrue(res.isFailure)
    }
}
