package com.offlinepdf.studio.core.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfSignatureBinaryParserTest {
    @Test
    fun returnsEmptyForUnsignedPdf() {
        val sample = "%PDF-1.4\n1 0 obj << /Type /Catalog >> endobj\n%%EOF".toByteArray(Charsets.ISO_8859_1)
        val blocks = PdfSignatureBinaryParser.extractSignatureBlocks(sample)
        assertTrue(blocks.isEmpty())
    }

    @Test
    fun parsesByteRangeAndTrimsPaddingZeros() {
        val hexPayload = "3082010A" + "AA".repeat(40) + "00000000"
        val gap = "<$hexPayload>"
        val prefix = "%PDF-1.7\n<< /Type /Sig /Contents "
        val brPlaceholder = " /ByteRange [0 000000 000000 000000] >>"
        val part1Len = prefix.toByteArray(Charsets.ISO_8859_1).size
        val gapLen = gap.toByteArray(Charsets.ISO_8859_1).size
        val part2Len = brPlaceholder.toByteArray(Charsets.ISO_8859_1).size
        val exactSuffix = " /ByteRange [0 %06d %06d %06d] >>".format(part1Len, part1Len + gapLen, part2Len)
        val sample = (prefix + gap + exactSuffix).toByteArray(Charsets.ISO_8859_1)

        val blocks = PdfSignatureBinaryParser.extractSignatureBlocks(sample)
        assertEquals(1, blocks.size)
        assertEquals(0L, blocks[0].byteRange[0])
        assertEquals(part1Len.toLong(), blocks[0].byteRange[1])
        assertEquals((part1Len + gapLen).toLong(), blocks[0].byteRange[2])
        assertEquals(part2Len.toLong(), blocks[0].byteRange[3])
        assertEquals(44, blocks[0].pkcs7DerBytes.size)
    }
}
