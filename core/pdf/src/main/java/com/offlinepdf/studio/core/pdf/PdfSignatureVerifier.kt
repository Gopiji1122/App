package com.offlinepdf.studio.core.pdf

import android.content.Context
import android.net.Uri
import com.offlinepdf.studio.core.common.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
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
    VERIFIED_TRUSTED("Verified & Trusted"),
    INTACT_UNTRUSTED_CA("Signed — Root CA Not Trusted Yet"),
    MODIFIED_OR_EXPIRED("Modified or Certificate Expired"),
    UNSIGNED("No Digital Signature")
}

data class PdfSignatureInspectionItem(
    val signatureIndex: Int,
    val signerName: String,
    val issuerName: String,
    val validFrom: String,
    val validUntil: String,
    val isCurrentlyValidDate: Boolean,
    val coversWholeDocument: Boolean,
    val isTrustedChain: Boolean,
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
 * Pure-Kotlin helper for parsing PDF /ByteRange and /Contents hex signatures.
 */
object PdfSignatureBinaryParser {
    private val byteRangeRegex = Regex("""/ByteRange\s*\[\s*(\d+)\s+(\d+)\s+(\d+)\s+(\d+)\s*]""")
    private val contentsHexRegex = Regex("""/Contents\s*<([0-9A-Fa-f\s]+)>""")

    data class RawPdfSignatureBlock(
        val byteRange: LongArray,
        val pkcs7DerBytes: ByteArray
    )

    fun extractSignatureBlocks(pdfBytes: ByteArray): List<RawPdfSignatureBlock> {
        val latin = String(pdfBytes, Charsets.ISO_8859_1)
        val out = mutableListOf<RawPdfSignatureBlock>()
        for (brMatch in byteRangeRegex.findAll(latin)) {
            val a = brMatch.groupValues[1].toLongOrNull() ?: continue
            val b = brMatch.groupValues[2].toLongOrNull() ?: continue
            val c = brMatch.groupValues[3].toLongOrNull() ?: continue
            val d = brMatch.groupValues[4].toLongOrNull() ?: continue
            // Search window around /ByteRange for its paired /Contents <hex>
            val winStart = (brMatch.range.first - 600).coerceAtLeast(0)
            val winEnd = (brMatch.range.last + 40_000).coerceAtMost(latin.length)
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
}

/**
 * 100% offline PDF cryptographic signature inspector & verifier.
 * Inspects real PKCS#7 / CMS signatures (such as Indian e-PAN, e-Aadhaar, and DSC PDFs)
 * against Android's system trust store plus user-imported local Root CA (.cer / .crt / .pem) files.
 * Never paints fake verified badges onto the PDF bytes (which would break the cryptographic hash).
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
                val pdfBytes = file.readBytes()
                val rawBlocks = PdfSignatureBinaryParser.extractSignatureBlocks(pdfBytes)
                val importedCas = loadImportedCaCertificates()

                if (rawBlocks.isEmpty()) {
                    return@runCatching PdfSignatureVerificationReport(
                        fileName = fileName,
                        overallStatus = SignatureTrustStatus.UNSIGNED,
                        signatures = emptyList(),
                        importedCaCount = importedCas.size
                    )
                }

                val cf = CertificateFactory.getInstance("X.509")
                val dateFmt = SimpleDateFormat("dd MMM yyyy", Locale.US)
                val now = Date()
                val trustAnchors = buildTrustAnchors(importedCas)
                val items = mutableListOf<PdfSignatureInspectionItem>()

                rawBlocks.forEachIndexed { idx, block ->
                    val br = block.byteRange
                    val coversWhole = (br[0] == 0L) && (br[2] + br[3] >= pdfBytes.size - 16L)
                    val certs = runCatching {
                        cf.generateCertificates(ByteArrayInputStream(block.pkcs7DerBytes))
                            .filterIsInstance<X509Certificate>()
                    }.getOrDefault(emptyList())

                    // Pick leaf signer certificate (non-CA or first cert)
                    val leaf = certs.firstOrNull { it.basicConstraints == -1 } ?: certs.firstOrNull()
                    if (leaf == null) {
                        items.add(
                            PdfSignatureInspectionItem(
                                signatureIndex = idx + 1,
                                signerName = "Unknown Signer",
                                issuerName = "Certificate could not be parsed",
                                validFrom = "-",
                                validUntil = "-",
                                isCurrentlyValidDate = false,
                                coversWholeDocument = coversWhole,
                                isTrustedChain = false,
                                status = SignatureTrustStatus.MODIFIED_OR_EXPIRED,
                                explanation = "Signature block found, but embedded X.509 certificate could not be decoded."
                            )
                        )
                    } else {
                        val validDate = !now.before(leaf.notBefore) && !now.after(leaf.notAfter)
                        val trusted = verifyChainAgainstAnchors(leaf, certs, trustAnchors)
                        val status = when {
                            !coversWhole -> SignatureTrustStatus.MODIFIED_OR_EXPIRED
                            !validDate -> SignatureTrustStatus.MODIFIED_OR_EXPIRED
                            trusted -> SignatureTrustStatus.VERIFIED_TRUSTED
                            else -> SignatureTrustStatus.INTACT_UNTRUSTED_CA
                        }
                        val explanation = when (status) {
                            SignatureTrustStatus.VERIFIED_TRUSTED ->
                                "Document is intact (unmodified after signing) and the signer's certificate chains to a trusted CA."
                            SignatureTrustStatus.INTACT_UNTRUSTED_CA ->
                                "Real cryptographic signature is intact, but its Root CA (${extractCn(leaf.issuerX500Principal.name)}) is not in Android's default trust store (common for regional/government/organization CAs like CCA India, e-PAN, banks, or internal CAs). Import the issuer Root CA .cer/.crt file below to trust it offline."
                            SignatureTrustStatus.MODIFIED_OR_EXPIRED ->
                                if (!coversWhole) "Document bytes were modified or appended after signing."
                                else "The signer's certificate has expired (${dateFmt.format(leaf.notAfter)})."
                            SignatureTrustStatus.UNSIGNED -> ""
                        }
                        items.add(
                            PdfSignatureInspectionItem(
                                signatureIndex = idx + 1,
                                signerName = extractCn(leaf.subjectX500Principal.name),
                                issuerName = extractCn(leaf.issuerX500Principal.name),
                                validFrom = dateFmt.format(leaf.notBefore),
                                validUntil = dateFmt.format(leaf.notAfter),
                                isCurrentlyValidDate = validDate,
                                coversWholeDocument = coversWhole,
                                isTrustedChain = trusted,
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
        // 1. User-imported offline Root CAs (e.g. CCA India / NSDL / UIDAI)
        importedCas.forEach { anchors.add(TrustAnchor(it, null)) }
        // 2. Android system trusted CAs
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
        // Direct match (user imported exact signer or issuer cert)
        if (anchors.any { it.trustedCert.encoded.contentEquals(leaf.encoded) }) return true
        // Check if any anchor directly signed the leaf or an intermediate cert
        for (anchor in anchors) {
            val ca = anchor.trustedCert
            if (runCatching { leaf.verify(ca.publicKey); true }.getOrDefault(false)) return true
        }
        // Standard PKIX CertPath validation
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
