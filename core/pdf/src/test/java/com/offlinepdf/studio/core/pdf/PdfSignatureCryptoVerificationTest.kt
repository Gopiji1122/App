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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.util.Date

class PdfSignatureCryptoVerificationTest {

    @Test
    fun detectsIntactAndTamperedSignedPdfBytes() {
        val provider = BouncyCastleProvider()
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val kp = kpg.generateKeyPair()

        val now = System.currentTimeMillis()
        val dn = X500Name("CN=Aura Test Signer, O=Aura PDF Editz")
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

        val part1 = "%PDF-1.7\n1 0 obj << /Type /Catalog /Text (Amount: 1000) >> endobj\n".toByteArray(Charsets.ISO_8859_1)
        val part2 = "\n%%EOF\n".toByteArray(Charsets.ISO_8859_1)
        val signedPayload = part1 + part2

        val gen = CMSSignedDataGenerator()
        gen.addSignerInfoGenerator(
            JcaSignerInfoGeneratorBuilder(JcaDigestCalculatorProviderBuilder().setProvider(provider).build())
                .build(signer, cert)
        )
        gen.addCertificates(JcaCertStore(listOf(cert)))
        val cmsBytes = gen.generate(CMSProcessableByteArray(signedPayload), false).encoded

        val hexSig = cmsBytes.joinToString("") { "%02X".format(it) }
        val sigGap = "<$hexSig>".toByteArray(Charsets.ISO_8859_1)
        val fullBytes = part1 + sigGap + part2
        val byteRange = longArrayOf(0L, part1.size.toLong(), (part1.size + sigGap.size).toLong(), part2.size.toLong())

        val tmpFile = File.createTempFile("sig_test_", ".pdf")
        try {
            tmpFile.writeBytes(fullBytes)
            // 1. Untampered PDF MUST pass real cryptographic hash + RSA signature check
            val validOutcome = PdfSignatureBinaryParser.verifyCmsDetachedSignature(tmpFile, byteRange, cmsBytes)
            assertTrue("Untampered PDF must verify cryptographically", validOutcome.cryptographicSignatureValid)

            // 2. Flip 1 byte INSIDE the signed /ByteRange ("1000" -> "9000") — MUST FAIL!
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
}
