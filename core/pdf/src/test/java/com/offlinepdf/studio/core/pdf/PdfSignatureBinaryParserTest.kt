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
        val sample = "%PDF-1.7\n<< /Type /Sig /ByteRange [0 120 300 450] /Contents <$hexPayload> >>".toByteArray(Charsets.ISO_8859_1)
        val blocks = PdfSignatureBinaryParser.extractSignatureBlocks(sample)
        assertEquals(1, blocks.size)
        assertEquals(0L, blocks[0].byteRange[0])
        assertEquals(450L, blocks[0].byteRange[3])
        assertEquals(44, blocks[0].pkcs7DerBytes.size)
    }
}
