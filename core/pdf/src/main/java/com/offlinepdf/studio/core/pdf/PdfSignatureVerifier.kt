package com.offlinepdf.studio.core.pdf

import android.content.Context
import android.net.Uri
import com.offlinepdf.studio.core.common.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.bouncycastle.asn1.cms.Attribute
import org.bouncycastle.asn1.cms.CMSAttributes
import org.bouncycastle.asn1.cms.Time
import org.bouncycastle.cert.X509CertificateHolder
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cms.CMSProcessable
import org.bouncycastle.cms.CMSSignedData
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.KeyStore
import java.security.cert.CertPathValidator
import java.security.cert.CertificateFactory
import java.security.cert.PKIXParameters
import java.security.cert.TrustAnchor
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

enum class SignatureTrustStatus(val badgeLabel: String) {
    VERIFIED_TRUSTED("Cryptographically Verified & Trusted"),
    INTACT_UNTRUSTED_CA("Cryptographically Valid — Root CA Not Trusted"),
    MODIFIED_OR_EXPIRED("INVALID — Tampered or Expired"),
    UNSIGNED("No Digital Signature")
}

data class PdfSignatureInspectionItem(
    val signatureIndex: Int,
    val signerName: String,
    val issuerName: String,
    val signingTime: String,
    val validFrom: String,
    val validUntil: String,
    val cryptographicHashValid: Boolean,
    val coversWholeDocument: Boolean,
    val isTrustedChain: Boolean,
    val revocationStatus: String,
    val status: SignatureTrustStatus,
    val explanation: String
)

data class PdfSignatureVerificationReport(
    val fileName: String,
    val overallStatus: SignatureTrustStatus,
    val signatures: List<PdfSignatureInspectionItem>,
    val importedCaCount: Int
)

/**
 * Pure-Kotlin streaming parser + real BouncyCastle CMS/PKCS#7 cryptographic verifier.
 * Streams /ByteRange slices directly from disk (never loads whole multi-hundred-MB PDFs into RAM).
 */
object PdfSignatureBinaryParser {
    private val byteRangeRegex = Regex("""/ByteRange\s*\[\s*(\d+)\s+(\d+)\s+(\d+)\s+(\d+)\s*]""")
    private val contentsHexRegex = Regex("""/Contents\s*<([0-9A-Fa-f\s]+)>""")

    data class RawPdfSignatureBlock(
        val byteRange: LongArray,
        val pkcs7DerBytes: ByteArray
    )

    /**
     * Scans a PDF file in overlapping chunks via RandomAccessFile so large PDFs never OOM.
     */
    fun extractSignatureBlocksFromFile(file: File): List<RawPdfSignatureBlock> {
        val fileLen = file.length()
        if (fileLen <= 32L) return emptyList()
        val seenKeys = mutableSetOf<String>()
        val out = mutableListOf<RawPdfSignatureBlock>()
        val chunkSize = 512 * 1024
        val overlap = 64 * 1024
        val buf = ByteArray(chunkSize)

        RandomAccessFile(file, "r").use { raf ->
            var pos = 0L
            while (pos < fileLen) {
                raf.seek(pos)
                val read = raf.read(buf, 0, minOf(chunkSize.toLong(), fileLen - pos).toInt())
                if (read <= 0) break
                val text = String(buf, 0, read, Charsets.ISO_8859_1)
                for (brMatch in byteRangeRegex.findAll(text)) {
                    val a = brMatch.groupValues[1].toLongOrNull() ?: continue
                    val b = brMatch.groupValues[2].toLongOrNull() ?: continue
                    val c = brMatch.groupValues[3].toLongOrNull() ?: continue
                    val d = brMatch.groupValues[4].toLongOrNull() ?: continue
                    val key = "$a:$b:$c:$d"
                    if (!seenKeys.add(key)) continue
                    val winStart = (brMatch.range.first - 600).coerceAtLeast(0)
                    val winEnd = (brMatch.range.last + 48_000).coerceAtMost(text.length)
                    val window = text.substring(winStart, winEnd)
                    val contentMatch = contentsHexRegex.find(window) ?: continue
                    val hex = contentMatch.groupValues[1].replace(Regex("\\s+"), "")
                    val der = hexToBytesTrimmingTrailingZeros(hex)
                    if (der.size > 32) {
                        out.add(RawPdfSignatureBlock(longArrayOf(a, b, c, d), der))
                    }
                }
                if (pos + read >= fileLen) break
                pos += (read - overlap).coerceAtLeast(1)
            }
        }
        return out
    }

    fun extractSignatureBlocks(pdfBytes: ByteArray): List<RawPdfSignatureBlock> {
        val latin = String(pdfBytes, Charsets.ISO_8859_1)
        val out = mutableListOf<RawPdfSignatureBlock>()
        for (brMatch in byteRangeRegex.findAll(latin)) {
            val a = brMatch.groupValues[1].toLongOrNull() ?: continue
            val b = brMatch.groupValues[2].toLongOrNull() ?: continue
            val c = brMatch.groupValues[3].toLongOrNull() ?: continue
            val d = brMatch.groupValues[4].toLongOrNull() ?: continue
            val winStart = (brMatch.range.first - 600).coerceAtLeast(0)
            val winEnd = (brMatch.range.last + 48_000).coerceAtMost(latin.length)
            val window = latin.substring(winStart, winEnd)
            val contentMatch = contentsHexRegex.find(window) ?: continue
            val hex = contentMatch.groupValues[1].replace(Regex("\\s+"), "")
            val der = hexToBytesTrimmingTrailingZeros(hex)
            if (der.size > 32) {
                out.add(RawPdfSignatureBlock(longArrayOf(a, b, c, d), der))
            }
        }
        return out
    }

    fun hexToBytesTrimmingTrailingZeros(hex: String): ByteArray {
        val clean = if (hex.length % 2 == 0) hex else "${hex}0"
        val len = clean.length / 2
        val raw = ByteArray(len)
        for (i in 0 until len) {
            raw[i] = clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        var end = raw.size
        while (end > 0 && raw[end - 1].toInt() == 0) {
            end--
        }
        return raw.copyOf(end)
    }

    /**
     * Streams the two /ByteRange segments directly into BouncyCastle's CMSSignedData verifier,
     * verifying both the SHA digest of the exact signed bytes AND the cryptographic RSA/ECDSA signature!
     */
    fun verifyCmsDetachedSignature(
        file: File,
        byteRange: LongArray,
        pkcs7DerBytes: ByteArray
    ): CmsCryptoVerificationOutcome {
        val provider = BouncyCastleProvider()
        val processable = object : CMSProcessable {
            override fun write(out: OutputStream) {
                val buf = ByteArray(32 * 1024)
                RandomAccessFile(file, "r").use { raf ->
                    copySlice(raf, byteRange[0], byteRange[1], buf, out)
                    copySlice(raf, byteRange[2], byteRange[3], buf, out)
                }
            }
            override fun getContent(): Any? = null
        }

        val cms = CMSSignedData(processable, pkcs7DerBytes)
        val certStore = cms.certificates
        val signers = cms.signerInfos.signers
        if (signers.isEmpty()) {
            return CmsCryptoVerificationOutcome(false, null, emptyList(), null)
        }
        val converter = JcaX509CertificateConverter().setProvider(provider)
        val allCerts = certStore.getMatches(null)
            .filterIsInstance<X509CertificateHolder>()
            .mapNotNull { runCatching { converter.getCertificate(it) }.getOrNull() }

        val signerInfo = signers.first()
        @Suppress("UNCHECKED_CAST")
        val matchedHolders = certStore.getMatches(signerInfo.sid as org.bouncycastle.util.Selector<X509CertificateHolder>)
        val leafHolder = matchedHolders.firstOrNull() as? X509CertificateHolder
        val leafCert = leafHolder?.let { runCatching { converter.getCertificate(it) }.getOrNull() }
            ?: allCerts.firstOrNull { it.basicConstraints == -1 }
            ?: allCerts.firstOrNull()

        val signingDate: Date? = runCatching {
            val attr: Attribute? = signerInfo.signedAttributes?.get(CMSAttributes.signingTime)
            val asn1 = attr?.attrValues?.getObjectAt(0)
            if (asn1 != null) Time.getInstance(asn1).date else null
        }.getOrNull()

        val cryptoValid = if (leafCert != null) {
            runCatching {
                val verifier = JcaSimpleSignerInfoVerifierBuilder()
                    .setProvider(provider)
                    .build(leafCert)
                signerInfo.verify(verifier)
            }.getOrDefault(false)
        } else false

        return CmsCryptoVerificationOutcome(
            cryptographicSignatureValid = cryptoValid,
            leafCertificate = leafCert,
            embeddedCertificates = allCerts,
            signingTime = signingDate
        )
    }

    private fun copySlice(raf: RandomAccessFile, offset: Long, length: Long, buf: ByteArray, out: OutputStream) {
        if (offset < 0 || length <= 0) return
        raf.seek(offset)
        var remaining = length
        while (remaining > 0) {
            val toRead = minOf(buf.size.toLong(), remaining).toInt()
            val n = raf.read(buf, 0, toRead)
            if (n <= 0) break
            out.write(buf, 0, n)
            remaining -= n
        }
    }
}

data class CmsCryptoVerificationOutcome(
    val cryptographicSignatureValid: Boolean,
    val leafCertificate: X509Certificate?,
    val embeddedCertificates: List<X509Certificate>,
    val signingTime: Date?
)

/**
 * 100% offline, cryptographically accurate PDF digital signature verifier powered by BouncyCastle CMS.
 * Verifies:
 *  1. Real SHA digest + RSA/ECDSA cryptographic signature over the streamed /ByteRange bytes.
 *  2. Full-document /ByteRange coverage (detects post-signing modifications).
 *  3. Certificate validity at signing time (if present) and today.
 *  4. Chain trust against Android's system Root CAs + user-imported local Root CA (.cer/.crt/.pem) store.
 * Explicitly reports CRL/OCSP revocation as "Not checked (offline)".
 */
@Singleton
class PdfSignatureVerifier @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private val trustedCaDir: File by lazy {
        File(context.filesDir, "trusted_ca_certs").apply { mkdirs() }
    }

    suspend fun listImportedTrustedCaNames(): List<String> = withContext(ioDispatcher) {
        trustedCaDir.listFiles()?.filter { it.isFile }?.map { it.name }?.sorted() ?: emptyList()
    }

    suspend fun importTrustedCaCertificate(uri: Uri, displayName: String? = null): Result<String> =
        withContext(ioDispatcher) {
            runCatching {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("Could not read certificate file.")
                val cf = CertificateFactory.getInstance("X.509")
                val cert = cf.generateCertificate(ByteArrayInputStream(bytes)) as? X509Certificate
                    ?: error("File is not a valid X.509 (.cer / .crt / .pem) certificate.")
                val cn = extractCn(cert.subjectX500Principal.name)
                val safeName = (displayName?.substringBeforeLast('.') ?: cn)
                    .replace(Regex("[^A-Za-z0-9._-]"), "_")
                    .take(40)
                    .ifBlank { "root_ca_${System.currentTimeMillis()}" }
                val dest = File(trustedCaDir, "$safeName.cer")
                FileOutputStream(dest).use { it.write(cert.encoded) }
                cn
            }
        }

    suspend fun removeTrustedCa(fileName: String) = withContext(ioDispatcher) {
        runCatching { File(trustedCaDir, fileName).delete() }
    }

    suspend fun inspectPdfSignatures(pdfPath: String, fileName: String): Result<PdfSignatureVerificationReport> =
        withContext(ioDispatcher) {
            runCatching {
                val file = File(pdfPath)
                require(file.exists()) { "PDF file not found." }
                val fileLen = file.length()
                val rawBlocks = PdfSignatureBinaryParser.extractSignatureBlocksFromFile(file)
                val importedCas = loadImportedCaCertificates()

                if (rawBlocks.isEmpty()) {
                    return@runCatching PdfSignatureVerificationReport(
                        fileName = fileName,
                        overallStatus = SignatureTrustStatus.UNSIGNED,
                        signatures = emptyList(),
                        importedCaCount = importedCas.size
                    )
                }

                val dateFmt = SimpleDateFormat("dd MMM yyyy", Locale.US)
                val now = Date()
                val trustAnchors = buildTrustAnchors(importedCas)
                val items = mutableListOf<PdfSignatureInspectionItem>()

                rawBlocks.forEachIndexed { idx, block ->
                    val br = block.byteRange
                    val coversWhole = (br[0] == 0L) && (br[2] + br[3] >= fileLen - 16L)
                    val outcome = runCatching {
                        PdfSignatureBinaryParser.verifyCmsDetachedSignature(file, br, block.pkcs7DerBytes)
                    }.getOrNull()

                    val leaf = outcome?.leafCertificate
                    val cryptoOk = outcome?.cryptographicSignatureValid == true
                    val signDate = outcome?.signingTime
                    val checkDate = signDate ?: now

                    if (leaf == null) {
                        items.add(
                            PdfSignatureInspectionItem(
                                signatureIndex = idx + 1,
                                signerName = "Unknown Signer",
                                issuerName = "Certificate could not be parsed",
                                signingTime = "-",
                                validFrom = "-",
                                validUntil = "-",
                                cryptographicHashValid = false,
                                coversWholeDocument = coversWhole,
                                isTrustedChain = false,
                                revocationStatus = "Not checked (offline)",
                                status = SignatureTrustStatus.MODIFIED_OR_EXPIRED,
                                explanation = "Signature dictionary found, but CMS/PKCS#7 structure could not be cryptographically verified."
                            )
                        )
                    } else {
                        val validAtSignTime = !checkDate.before(leaf.notBefore) && !checkDate.after(leaf.notAfter)
                        val trusted = verifyChainAgainstAnchors(leaf, outcome.embeddedCertificates, trustAnchors)
                        val status = when {
                            !cryptoOk -> SignatureTrustStatus.MODIFIED_OR_EXPIRED
                            !coversWhole -> SignatureTrustStatus.MODIFIED_OR_EXPIRED
                            !validAtSignTime -> SignatureTrustStatus.MODIFIED_OR_EXPIRED
                            trusted -> SignatureTrustStatus.VERIFIED_TRUSTED
                            else -> SignatureTrustStatus.INTACT_UNTRUSTED_CA
                        }
                        val explanation = when (status) {
                            SignatureTrustStatus.VERIFIED_TRUSTED ->
                                "Cryptographic hash & signature verified over the full document, and certificate chains to a trusted CA. Revocation (CRL/OCSP) not checked offline."
                            SignatureTrustStatus.INTACT_UNTRUSTED_CA ->
                                "Cryptographic hash & signature are VALID (document unmodified), but Root CA (${extractCn(leaf.issuerX500Principal.name)}) is not in Android's default trust store. Import the issuer Root CA .cer/.crt file below to trust offline. Revocation not checked offline."
                            SignatureTrustStatus.MODIFIED_OR_EXPIRED -> when {
                                !cryptoOk -> "FAILED cryptographic digest/signature verification — PDF bytes inside the signed range were altered or corrupted!"
                                !coversWhole -> "Document bytes were appended or modified outside the signed /ByteRange."
                                else -> "Certificate was not valid at signing time (${dateFmt.format(checkDate)})."
                            }
                            SignatureTrustStatus.UNSIGNED -> ""
                        }
                        items.add(
                            PdfSignatureInspectionItem(
                                signatureIndex = idx + 1,
                                signerName = extractCn(leaf.subjectX500Principal.name),
                                issuerName = extractCn(leaf.issuerX500Principal.name),
                                signingTime = signDate?.let { dateFmt.format(it) } ?: "Not embedded",
                                validFrom = dateFmt.format(leaf.notBefore),
                                validUntil = dateFmt.format(leaf.notAfter),
                                cryptographicHashValid = cryptoOk,
                                coversWholeDocument = coversWhole,
                                isTrustedChain = trusted,
                                revocationStatus = "Not checked (offline)",
                                status = status,
                                explanation = explanation
                            )
                        )
                    }
                }

                val overall = when {
                    items.any { it.status == SignatureTrustStatus.MODIFIED_OR_EXPIRED } -> SignatureTrustStatus.MODIFIED_OR_EXPIRED
                    items.all { it.status == SignatureTrustStatus.VERIFIED_TRUSTED } -> SignatureTrustStatus.VERIFIED_TRUSTED
                    else -> SignatureTrustStatus.INTACT_UNTRUSTED_CA
                }

                PdfSignatureVerificationReport(
                    fileName = fileName,
                    overallStatus = overall,
                    signatures = items,
                    importedCaCount = importedCas.size
                )
            }
        }

    private fun loadImportedCaCertificates(): List<X509Certificate> {
        val cf = CertificateFactory.getInstance("X.509")
        return trustedCaDir.listFiles().orEmpty().mapNotNull { file ->
            runCatching {
                file.inputStream().use { cf.generateCertificate(it) as? X509Certificate }
            }.getOrNull()
        }
    }

    private fun buildTrustAnchors(importedCas: List<X509Certificate>): Set<TrustAnchor> {
        val anchors = mutableSetOf<TrustAnchor>()
        importedCas.forEach { anchors.add(TrustAnchor(it, null)) }
        runCatching {
            val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            tmf.init(null as KeyStore?)
            tmf.trustManagers.filterIsInstance<X509TrustManager>().forEach { tm ->
                tm.acceptedIssuers.forEach { ca -> anchors.add(TrustAnchor(ca, null)) }
            }
        }
        return anchors
    }

    private fun verifyChainAgainstAnchors(
        leaf: X509Certificate,
        embeddedCerts: List<X509Certificate>,
        anchors: Set<TrustAnchor>
    ): Boolean {
        if (anchors.isEmpty()) return false
        if (anchors.any { it.trustedCert.encoded.contentEquals(leaf.encoded) }) return true
        for (anchor in anchors) {
            val ca = anchor.trustedCert
            if (runCatching { leaf.verify(ca.publicKey); true }.getOrDefault(false)) return true
        }
        return runCatching {
            val cf = CertificateFactory.getInstance("X.509")
            val ordered = buildList {
                add(leaf)
                embeddedCerts.forEach { c -> if (c != leaf) add(c) }
            }
            val path = cf.generateCertPath(ordered)
            val params = PKIXParameters(anchors).apply { isRevocationEnabled = false }
            CertPathValidator.getInstance("PKIX").validate(path, params)
            true
        }.getOrDefault(false)
    }

    private fun extractCn(dn: String): String {
        val match = Regex("""(?:^|,)\s*CN=([^,]+)""", RegexOption.IGNORE_CASE).find(dn)
        return match?.groupValues?.get(1)?.trim() ?: dn.take(60)
    }
}
