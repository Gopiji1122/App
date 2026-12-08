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

        // Fixed-width 8-digit ByteRange placeholder guarantees byte offsets never shift!
        val brPlaceholder = "/ByteRange [0 00000000 00000000 00000000]"
        val sigHexLen = 8192 + padHexZeros
        val gapLen = sigHexLen + 2 // '<' + hex + '>'

        val p1Template = if (contentsBeforeByteRange) {
            headerPrefix + "/Contents "
        } else {
            headerPrefix + brPlaceholder + " /Contents "
        }
        val p2Template = if (contentsBeforeByteRange) {
            " " + brPlaceholder + footerSuffix
        } else {
            footerSuffix
        }

        val p1Len = p1Template.toByteArray(Charsets.ISO_8859_1).size
        val p2Len = p2Template.toByteArray(Charsets.ISO_8859_1).size
        val exactBrStr = "/ByteRange [0 %08d %08d %08d]".format(p1Len, p1Len + gapLen, p2Len)
        require(exactBrStr.length == brPlaceholder.length)

        val p1 = p1Template.replace(brPlaceholder, exactBrStr).toByteArray(Charsets.ISO_8859_1)
        val p2 = p2Template.replace(brPlaceholder, exactBrStr).toByteArray(Charsets.ISO_8859_1)
        require(p1.size == p1Len && p2.size == p2Len)

        val signedPayload = p1 + p2
        val gen = CMSSignedDataGenerator()
        gen.addSignerInfoGenerator(
            JcaSignerInfoGeneratorBuilder(JcaDigestCalculatorProviderBuilder().setProvider(provider).build())
                .build(signer, cert)
        )
        gen.addCertificates(JcaCertStore(listOf(cert)))
        val cmsBytes = gen.generate(CMSProcessableByteArray(signedPayload), false).encoded

        val hexSig = cmsBytes.joinToString("") { "%02X".format(it) }.padEnd(sigHexLen, '0')
        val sigGap = "<$hexSig>".toByteArray(Charsets.ISO_8859_1)
        require(sigGap.size == gapLen)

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

    @Test
    fun verifiesAdbePkcs7Sha1AndPdfMDate() {
        val provider = BouncyCastleProvider()
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val kp = kpg.generateKeyPair()
        val now = System.currentTimeMillis()
        val dn = X500Name("CN=DS INCOME TAX DEPARTMENT 3, O=e-Mudhra Test")
        val certBuilder = JcaX509v3CertificateBuilder(
            dn, BigInteger.valueOf(777L), Date(now - 60_000L), Date(now + 86_400_000L), dn, kp.public
        )
        val signer = JcaContentSignerBuilder("SHA1withRSA").setProvider(provider).build(kp.private)
        val cert = JcaX509CertificateConverter().setProvider(provider).getCertificate(certBuilder.build(signer))

        val headerPrefix = "%PDF-1.7\n1 0 obj << /Type /Catalog /Text (ePAN) >> endobj\n2 0 obj << /Type /Sig /Filter /Adobe.PPKLite /SubFilter /adbe.pkcs7.sha1 /M (D:20210612021226+05'30') /Contents "
        val brPlaceholder = "/ByteRange [0 00000000 00000000 00000000]"
        val footerSuffix = " >> endobj\n%%EOF\n"
        val sigHexLen = 8192
        val gapLen = sigHexLen + 2
        val p1 = headerPrefix.toByteArray(Charsets.ISO_8859_1)
        val p2Template = " " + brPlaceholder + footerSuffix
        val p2Len = p2Template.toByteArray(Charsets.ISO_8859_1).size
        val exactBr = "/ByteRange [0 %08d %08d %08d]".format(p1.size, p1.size + gapLen, p2Len)
        val p2 = p2Template.replace(brPlaceholder, exactBr).toByteArray(Charsets.ISO_8859_1)

        val sha1 = java.security.MessageDigest.getInstance("SHA-1").digest(p1 + p2)
        val gen = CMSSignedDataGenerator()
        gen.addSignerInfoGenerator(
            JcaSignerInfoGeneratorBuilder(JcaDigestCalculatorProviderBuilder().setProvider(provider).build())
                .build(signer, cert)
        )
        gen.addCertificates(JcaCertStore(listOf(cert)))
        // Encapsulate the 20-byte SHA-1 digest inside CMS signedContent (true = encapsulated, per adbe.pkcs7.sha1!)
        val cmsBytes = gen.generate(CMSProcessableByteArray(sha1), true).encoded
        val hexSig = cmsBytes.joinToString("") { "%02X".format(it) }.padEnd(sigHexLen, '0')
        val fullBytes = p1 + "<$hexSig>".toByteArray(Charsets.ISO_8859_1) + p2

        val tmpFile = File.createTempFile("epan_sha1_", ".pdf")
        try {
            tmpFile.writeBytes(fullBytes)
            val blocks = PdfSignatureBinaryParser.extractSignatureBlocksFromFile(tmpFile)
            assertEquals(1, blocks.size)
            assertEquals("adbe.pkcs7.sha1", blocks[0].subFilter)
            assertTrue("Must parse PDF /M signing date", blocks[0].pdfMDate != null)
            val outcome = PdfSignatureBinaryParser.verifyCmsDetachedSignature(tmpFile, blocks[0].byteRange, blocks[0].pkcs7DerBytes, blocks[0].subFilter)
            assertTrue("adbe.pkcs7.sha1 e-PAN signature must verify cryptographically", outcome.cryptographicSignatureValid)
        } finally {
            tmpFile.delete()
        }
    }
}
