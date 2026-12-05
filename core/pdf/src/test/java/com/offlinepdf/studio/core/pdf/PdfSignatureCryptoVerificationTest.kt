package com.offlinepdf.studio.core.pdf

import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaCertStore
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.cms.CMSProcessableByteArray
import org.bouncycastle.cms.CMSSignedDataGenerator
import org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.util.Date

class PdfSignatureCryptoVerificationTest {

    private fun buildSignedPdfFixture(
        contentsBeforeByteRange: Boolean = false,
        padHexZeros: Int = 0,
        appendIncrementalRevision: Boolean = false
    ): Triple<ByteArray, LongArray, ByteArray> {
        val provider = BouncyCastleProvider()
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val kp = kpg.generateKeyPair()

        val now = System.currentTimeMillis()
        val dn = X500Name("CN=Income Tax Deptt., O=Aura Test CA")
        val certBuilder = JcaX509v3CertificateBuilder(
            dn,
            BigInteger.valueOf(12345L),
            Date(now - 60_000L),
            Date(now + 86_400_000L),
            dn,
            kp.public
        )
        val signer = JcaContentSignerBuilder("SHA256withRSA").setProvider(provider).build(kp.private)
        val cert = JcaX509CertificateConverter().setProvider(provider).getCertificate(certBuilder.build(signer))

        val headerPrefix = "%PDF-1.7\n1 0 obj << /Type /Catalog /Text (Amount: 1000) >> endobj\n2 0 obj << /Type /Sig /Filter /Adobe.PPKLite /SubFilter /adbe.pkcs7.detached "
        val footerSuffix = " >> endobj\n%%EOF\n"
        val incremental = if (appendIncrementalRevision) "\n3 0 obj << /Type /Annot /Contents (Form update) >> endobj\n%%EOF\n" else ""

        // First compute CMS over placeholder parts, then re-sign once exact offsets are known
        val dummySigHexLen = 4096 + padHexZeros
        val brPlaceholder = "/ByteRange [0 000000 000000 000000] "
        val part1Str = if (contentsBeforeByteRange) {
            headerPrefix + "/Contents "
        } else {
            headerPrefix + brPlaceholder + "/Contents "
        }
        val part2Prefix = if (contentsBeforeByteRange) " $brPlaceholder$footerSuffix" else footerSuffix
        val part1 = part1Str.toByteArray(Charsets.ISO_8859_1)
        val gapLen = dummySigHexLen + 2 // '<' + hex + '>'
        val part2Tmp = part2Prefix.toByteArray(Charsets.ISO_8859_1)

        val actualBr = "/ByteRange [0 ${part1.size} ${part1.size + gapLen} ${part2Tmp.size}]"
        val fixedPart1 = if (contentsBeforeByteRange) part1 else (headerPrefix + actualBr + " /Contents ").toByteArray(Charsets.ISO_8859_1)
        val fixedPart2 = if (contentsBeforeByteRange) (" $actualBr$footerSuffix").toByteArray(Charsets.ISO_8859_1) else part2Tmp
        val finalBr = longArrayOf(0L, fixedPart1.size.toLong(), (fixedPart1.size + gapLen).toLong(), fixedPart2.size.toLong())

        val finalPart1 = if (contentsBeforeByteRange) fixedPart1 else (headerPrefix + "/ByteRange [0 ${finalBr[1]} ${finalBr[2]} ${finalBr[3]}] /Contents ").toByteArray(Charsets.ISO_8859_1)
        val finalPart2 = if (contentsBeforeByteRange) (" /ByteRange [0 ${finalBr[1]} ${finalBr[2]} ${finalBr[3]}]$footerSuffix").toByteArray(Charsets.ISO_8859_1) else fixedPart2
        // Recompute exact byteRange matching finalPart1 & finalPart2 lengths
        val exactBrStr = "/ByteRange [0 %06d %06d %06d]".format(finalPart1.size, finalPart1.size + gapLen, finalPart2.size)
        val exactPart1 = if (contentsBeforeByteRange) {
            (headerPrefix + "/Contents ").toByteArray(Charsets.ISO_8859_1)
        } else {
            (headerPrefix + exactBrStr + " /Contents ").toByteArray(Charsets.ISO_8859_1)
        }
        val exactPart2 = if (contentsBeforeByteRange) {
            (" $exactBrStr$footerSuffix").toByteArray(Charsets.ISO_8859_1)
        } else {
            footerSuffix.toByteArray(Charsets.ISO_8859_1)
        }
        val exactBr = longArrayOf(0L, exactPart1.size.toLong(), (exactPart1.size + gapLen).toLong(), exactPart2.size.toLong())
        val finalBrStr = "/ByteRange [0 %06d %06d %06d]".format(exactBr[1], exactBr[2], exactBr[3])
        val p1 = if (contentsBeforeByteRange) exactPart1 else (headerPrefix + finalBrStr + " /Contents ").toByteArray(Charsets.ISO_8859_1)
        val p2 = if (contentsBeforeByteRange) (" $finalBrStr$footerSuffix").toByteArray(Charsets.ISO_8859_1) else exactPart2

        val signedPayload = p1 + p2
        val gen = CMSSignedDataGenerator()
        gen.addSignerInfoGenerator(
            JcaSignerInfoGeneratorBuilder(JcaDigestCalculatorProviderBuilder().setProvider(provider).build())
                .build(signer, cert)
        )
        gen.addCertificates(JcaCertStore(listOf(cert)))
        val cmsBytes = gen.generate(CMSProcessableByteArray(signedPayload), false).encoded

        val hexSig = cmsBytes.joinToString("") { "%02X".format(it) }.padEnd(dummySigHexLen, '0')
        val sigGap = "<$hexSig>".toByteArray(Charsets.ISO_8859_1)
        val fullBytes = p1 + sigGap + p2 + incremental.toByteArray(Charsets.ISO_8859_1)
        val byteRange = longArrayOf(0L, p1.size.toLong(), (p1.size + sigGap.size).toLong(), p2.size.toLong())
        return Triple(fullBytes, byteRange, cmsBytes)
    }

    @Test
    fun detectsIntactAndTamperedSignedPdfBytes() {
        val (fullBytes, byteRange, cmsBytes) = buildSignedPdfFixture()
        val tmpFile = File.createTempFile("sig_test_", ".pdf")
        try {
            tmpFile.writeBytes(fullBytes)
            val validOutcome = PdfSignatureBinaryParser.verifyCmsDetachedSignature(tmpFile, byteRange, cmsBytes)
            assertTrue("Untampered PDF must verify cryptographically", validOutcome.cryptographicSignatureValid)

            val tampered = fullBytes.copyOf()
            val idx = String(tampered, Charsets.ISO_8859_1).indexOf("1000")
            tampered[idx] = '9'.code.toByte()
            tmpFile.writeBytes(tampered)

            val tamperedOutcome = PdfSignatureBinaryParser.verifyCmsDetachedSignature(tmpFile, byteRange, cmsBytes)
            assertFalse("Tampered PDF inside ByteRange MUST fail cryptographic check", tamperedOutcome.cryptographicSignatureValid)
        } finally {
            tmpFile.delete()
        }
    }

    @Test
    fun detectsLargeSignatureAndContentsBeforeByteRangeViaGapExtraction() {
        // Simulates Indian e-PAN / Income Tax Deptt. PDFs where /Contents is >60,000 hex chars AND precedes /ByteRange!
        val (fullBytes, _, _) = buildSignedPdfFixture(
            contentsBeforeByteRange = true,
            padHexZeros = 64_000
        )
        val tmpFile = File.createTempFile("sig_large_epan_", ".pdf")
        try {
            tmpFile.writeBytes(fullBytes)
            val blocks = PdfSignatureBinaryParser.extractSignatureBlocksFromFile(tmpFile)
            assertEquals("Must extract large signature via [br[1], br[2]) gap", 1, blocks.size)
            val outcome = PdfSignatureBinaryParser.verifyCmsDetachedSignature(tmpFile, blocks[0].byteRange, blocks[0].pkcs7DerBytes)
            assertTrue("Large /Contents-before-/ByteRange signature must verify cryptographically", outcome.cryptographicSignatureValid)
        } finally {
            tmpFile.delete()
        }
    }

    @Test
    fun distinguishesIncrementalRevisionAfterSigningFromTampering() {
        val (fullBytes, _, _) = buildSignedPdfFixture(appendIncrementalRevision = true)
        val tmpFile = File.createTempFile("sig_inc_", ".pdf")
        try {
            tmpFile.writeBytes(fullBytes)
            val blocks = PdfSignatureBinaryParser.extractSignatureBlocksFromFile(tmpFile)
            assertEquals(1, blocks.size)
            val outcome = PdfSignatureBinaryParser.verifyCmsDetachedSignature(tmpFile, blocks[0].byteRange, blocks[0].pkcs7DerBytes)
            assertTrue("Original signed revision must remain cryptographically valid", outcome.cryptographicSignatureValid)
            assertTrue(
                "Appended %%EOF revision must be detected as incremental revision",
                PdfSignatureBinaryParser.hasIncrementalRevisionAfterRange(tmpFile, blocks[0].byteRange)
            )
        } finally {
            tmpFile.delete()
        }
    }
}
