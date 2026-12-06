package com.offlinepdf.studio.core.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.Image
import com.artifex.mupdf.fitz.PDFAnnotation
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.PDFPage
import com.artifex.mupdf.fitz.PDFWidget
import com.artifex.mupdf.fitz.Rect
import com.offlinepdf.studio.core.common.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.bouncycastle.asn1.ASN1InputStream
import org.bouncycastle.asn1.ASN1ObjectIdentifier
import org.bouncycastle.asn1.ASN1OctetString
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
import java.security.MessageDigest
import java.security.cert.CertPathValidator
import java.security.cert.CertificateFactory
import java.security.cert.PKIXParameters
import java.security.cert.TrustAnchor
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlin.math.max

enum class SignatureTrustStatus(val badgeLabel: String) {
    VERIFIED_TRUSTED("Cryptographically Verified & Trusted"),
    VERIFIED_REVISED_AFTER_SIGNING("Valid Signature — Revised After Signing"),
    INTACT_UNTRUSTED_CA("Cryptographically Valid — Root CA Not Trusted"),
    MODIFIED_OR_EXPIRED("INVALID — Tampered or Expired"),
    UNSIGNED("No Digital Signature")
}

data class PdfSignatureInspectionItem(
    val signatureIndex: Int,
    val signerName: String,
    val issuerName: String,
    val signingTime: String,
    val hasTrustedTimestamp: Boolean = false,
    val validFrom: String,
    val validUntil: String,
    val cryptographicHashValid: Boolean,
    val coversWholeDocument: Boolean,
    val hasIncrementalRevisionAfterSigning: Boolean = false,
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

data class DetectedSignatureWidget(
    val pageIndex: Int,
    val leftNorm: Float,
    val topNorm: Float,
    val rightNorm: Float,
    val bottomNorm: Float
)

data class VerifiedSignatureWidgetPlacement(
    val pageIndex: Int,
    val leftNorm: Float,
    val topNorm: Float,
    val rightNorm: Float,
    val bottomNorm: Float,
    val signerName: String,
    val signingTime: String,
    val status: SignatureTrustStatus = SignatureTrustStatus.VERIFIED_TRUSTED
)

/**
 * Pure-Kotlin streaming parser + real BouncyCastle CMS/PKCS#7 cryptographic verifier.
 * - Extracts /Contents directly from the exact byte gap [br[0] + br[1], br[2]) per ISO 32000-1 §12.8.1.
 * - Supports BOTH /adbe.pkcs7.detached (ETSI.CAdES.detached) AND /adbe.pkcs7.sha1 (used by Indian e-PAN / Income Tax Deptt.).
 * - Parses PDF /M (D:YYYYMMDDHHmmSS...) signing date as a fallback when CMS signingTime is not embedded.
 */
object PdfSignatureBinaryParser {
    private val byteRangeRegex = Regex("""/ByteRange\s*\[\s*(\d+)\s+(\d+)\s+(\d+)\s+(\d+)\s*]""")
    private val subFilterRegex = Regex("""/SubFilter\s*/([A-Za-z0-9._-]+)""")
    private val pdfMDateRegex = Regex("""/M\s*\(\s*D:(\d{4})(\d{2})(\d{2})(\d{2})?(\d{2})?(\d{2})?([+-Z])?(\d{2})?'?(\d{2})?'?\s*\)""")
    private val tsaAttrOid = ASN1ObjectIdentifier("1.2.840.113549.1.9.16.2.14")
    private const val MAX_SIGNATURE_GAP_BYTES = 2 * 1024 * 1024L

    data class RawPdfSignatureBlock(
        val byteRange: LongArray,
        val pkcs7DerBytes: ByteArray,
        val subFilter: String? = null,
        val pdfMDate: Date? = null
    )

    fun extractSignatureBlocksFromFile(file: File): List<RawPdfSignatureBlock> {
        val fileLen = file.length()
        if (fileLen <= 32L) return emptyList()
        val seenKeys = mutableSetOf<String>()
        val out = mutableListOf<RawPdfSignatureBlock>()
        val chunkSize = 512 * 1024
        val overlap = 4 * 1024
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
                    val gapStart = a + b
                    val gapLen = c - gapStart
                    if (a < 0L || b <= 0L || gapLen <= 4L || gapLen > MAX_SIGNATURE_GAP_BYTES || c + d > fileLen) {
                        continue
                    }
                    val key = "$a:$b:$c:$d"
                    if (!seenKeys.add(key)) continue
                    val gapBytes = ByteArray(gapLen.toInt())
                    raf.seek(gapStart)
                    raf.readFully(gapBytes)
                    val der = decodeGapToDer(gapBytes)
                    if (der != null && der.size > 32) {
                        val preStart = (gapStart - 1536L).coerceAtLeast(0L)
                        val preLen = (gapStart - preStart).toInt()
                        val preBytes = ByteArray(preLen)
                        if (preLen > 0) {
                            raf.seek(preStart)
                            raf.readFully(preBytes)
                        }
                        val postLen = minOf(1536L, fileLen - c).coerceAtLeast(0L).toInt()
                        val postBytes = ByteArray(postLen)
                        if (postLen > 0) {
                            raf.seek(c)
                            raf.readFully(postBytes)
                        }
                        val dictContext = String(preBytes, Charsets.ISO_8859_1) + " " + String(postBytes, Charsets.ISO_8859_1)
                        val subFilter = subFilterRegex.find(dictContext)?.groupValues?.getOrNull(1)
                        val pdfMDate = parsePdfDate(dictContext)
                        out.add(RawPdfSignatureBlock(longArrayOf(a, b, c, d), der, subFilter, pdfMDate))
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
        val fileLen = pdfBytes.size.toLong()
        val seenKeys = mutableSetOf<String>()
        val out = mutableListOf<RawPdfSignatureBlock>()
        for (brMatch in byteRangeRegex.findAll(latin)) {
            val a = brMatch.groupValues[1].toLongOrNull() ?: continue
            val b = brMatch.groupValues[2].toLongOrNull() ?: continue
            val c = brMatch.groupValues[3].toLongOrNull() ?: continue
            val d = brMatch.groupValues[4].toLongOrNull() ?: continue
            val gapStart = a + b
            val gapLen = c - gapStart
            if (a < 0L || b <= 0L || gapLen <= 4L || gapLen > MAX_SIGNATURE_GAP_BYTES || c + d > fileLen) {
                continue
            }
            val key = "$a:$b:$c:$d"
            if (!seenKeys.add(key)) continue
            val gapBytes = pdfBytes.copyOfRange(gapStart.toInt(), c.toInt())
            val der = decodeGapToDer(gapBytes)
            if (der != null && der.size > 32) {
                val preStart = (gapStart - 1536L).coerceAtLeast(0L).toInt()
                val preStr = latin.substring(preStart, gapStart.toInt())
                val postEnd = minOf(latin.length.toLong(), c + 1536L).toInt()
                val postStr = latin.substring(c.toInt(), postEnd)
                val dictContext = "$preStr $postStr"
                val subFilter = subFilterRegex.find(dictContext)?.groupValues?.getOrNull(1)
                val pdfMDate = parsePdfDate(dictContext)
                out.add(RawPdfSignatureBlock(longArrayOf(a, b, c, d), der, subFilter, pdfMDate))
            }
        }
        return out
    }

    fun parsePdfDate(text: String): Date? {
        val m = pdfMDateRegex.find(text) ?: return null
        return runCatching {
            val year = m.groupValues[1].toInt()
            val month = (m.groupValues[2].toInt() - 1).coerceIn(0, 11)
            val day = m.groupValues[3].toInt().coerceIn(1, 31)
            val hour = m.groupValues[4].toIntOrNull() ?: 0
            val min = m.groupValues[5].toIntOrNull() ?: 0
            val sec = m.groupValues[6].toIntOrNull() ?: 0
            val tzSign = m.groupValues[7]
            val tzH = m.groupValues[8].toIntOrNull() ?: 0
            val tzM = m.groupValues[9].toIntOrNull() ?: 0
            val tz = when (tzSign) {
                "+", "-" -> TimeZone.getTimeZone("GMT$tzSign%02d:%02d".format(tzH, tzM))
                "Z" -> TimeZone.getTimeZone("UTC")
                else -> TimeZone.getDefault()
            }
            Calendar.getInstance(tz).apply {
                set(year, month, day, hour, min, sec)
                set(Calendar.MILLISECOND, 0)
            }.time
        }.getOrNull()
    }

    private fun decodeGapToDer(gapBytes: ByteArray): ByteArray? {
        val gapText = String(gapBytes, Charsets.ISO_8859_1).trim()
        val lt = gapText.indexOf('<')
        val gt = gapText.lastIndexOf('>')
        if (lt >= 0 && gt > lt) {
            val hex = gapText.substring(lt + 1, gt).replace(Regex("\\s+"), "")
            if (hex.isNotEmpty() && hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
                return hexToBytesTrimmingTrailingZeros(hex)
            }
        }
        if (gapText.startsWith("(") && gapText.endsWith(")") && gapBytes.size > 34) {
            return unescapePdfLiteralString(gapBytes, 1, gapBytes.size - 1)
        }
        return null
    }

    private fun unescapePdfLiteralString(src: ByteArray, start: Int, end: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        var i = start
        while (i < end) {
            val b = src[i].toInt() and 0xFF
            if (b == '\\'.code && i + 1 < end) {
                val n = src[i + 1].toInt() and 0xFF
                when (n) {
                    'n'.code -> { out.write('\n'.code); i += 2 }
                    'r'.code -> { out.write('\r'.code); i += 2 }
                    't'.code -> { out.write('\t'.code); i += 2 }
                    'b'.code -> { out.write('\b'.code); i += 2 }
                    'f'.code -> { out.write(0x0C); i += 2 }
                    '('.code, ')'.code, '\\'.code -> { out.write(n); i += 2 }
                    in '0'.code..'7'.code -> {
                        var oct = n - '0'.code
                        var consumed = 2
                        if (i + 2 < end && src[i + 2].toInt() in '0'.code..'7'.code) {
                            oct = oct * 8 + (src[i + 2].toInt() - '0'.code)
                            consumed = 3
                            if (i + 3 < end && src[i + 3].toInt() in '0'.code..'7'.code) {
                                oct = oct * 8 + (src[i + 3].toInt() - '0'.code)
                                consumed = 4
                            }
                        }
                        out.write(oct and 0xFF)
                        i += consumed
                    }
                    else -> { out.write(n); i += 2 }
                }
            } else {
                out.write(b)
                i++
            }
        }
        return out.toByteArray()
    }

    fun hexToBytesTrimmingTrailingZeros(hex: String): ByteArray {
        val clean = if (hex.length % 2 == 0) hex else "${hex}0"
        val len = clean.length / 2
        val raw = ByteArray(len)
        for (i in 0 until len) {
            raw[i] = clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        val parsed = runCatching {
            ASN1InputStream(ByteArrayInputStream(raw)).use { asn1 ->
                asn1.readObject()?.encoded
            }
        }.getOrNull()
        if (parsed != null && parsed.size > 32) {
            return parsed
        }
        var end = raw.size
        while (end > 0 && raw[end - 1].toInt() == 0) {
            end--
        }
        return raw.copyOf(end)
    }

    fun hasIncrementalRevisionAfterRange(file: File, byteRange: LongArray): Boolean {
        val endOffset = byteRange[2] + byteRange[3]
        val fileLen = file.length()
        if (endOffset >= fileLen - 16L) return false
        val tailLen = minOf(fileLen - endOffset, 64 * 1024L).toInt()
        if (tailLen <= 0) return false
        val buf = ByteArray(tailLen)
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(fileLen - tailLen)
            raf.readFully(buf)
        }
        val tail = String(buf, Charsets.ISO_8859_1)
        return tail.contains("%%EOF")
    }

    /**
     * Streams the two /ByteRange segments directly into BouncyCastle's CMSSignedData verifier
     * and verifies ALL signers for BOTH:
     *  - /adbe.pkcs7.detached / ETSI.CAdES.detached (detached CMS over raw ByteRange bytes)
     *  - /adbe.pkcs7.sha1 (encapsulated 20-byte SHA-1 digest of ByteRange — used by Indian e-PAN / Income Tax Deptt.)
     */
    fun verifyCmsDetachedSignatureAllSigners(
        file: File,
        byteRange: LongArray,
        pkcs7DerBytes: ByteArray,
        subFilter: String? = null
    ): List<CmsCryptoVerificationOutcome> {
        val provider = BouncyCastleProvider()

        // Peek inside the CMS structure first to detect encapsulated adbe.pkcs7.sha1 vs detached CMS
        val peekCms = CMSSignedData(pkcs7DerBytes)
        val isEncapsulatedSha1 = subFilter.equals("adbe.pkcs7.sha1", ignoreCase = true) ||
            (peekCms.signedContent != null)

        val cms: CMSSignedData
        var sha1DigestMatches = true
        var digestError: String? = null

        if (isEncapsulatedSha1 && peekCms.signedContent != null) {
            cms = peekCms
            val computedSha1 = computeStreamedDigest(file, byteRange, "SHA-1")
            val rawEmbedded = peekCms.signedContent.content as? ByteArray
            val embeddedSha1 = if (rawEmbedded != null && rawEmbedded.size == 20) {
                rawEmbedded
            } else if (rawEmbedded != null) {
                runCatching { ASN1OctetString.getInstance(rawEmbedded).octets }.getOrDefault(rawEmbedded)
            } else {
                ByteArray(0)
            }
            sha1DigestMatches = computedSha1.contentEquals(embeddedSha1)
            if (!sha1DigestMatches) {
                digestError = "SHA-1 digest of /ByteRange does not match encapsulated adbe.pkcs7.sha1 hash."
            }
        } else {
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
            cms = CMSSignedData(processable, pkcs7DerBytes)
        }

        val certStore = cms.certificates
        val signers = cms.signerInfos.signers
        if (signers.isEmpty()) {
            return listOf(CmsCryptoVerificationOutcome(false, null, emptyList(), null, false, "No CMS SignerInfo found."))
        }
        val converter = JcaX509CertificateConverter().setProvider(provider)
        val allCerts = certStore.getMatches(null)
            .filterIsInstance<X509CertificateHolder>()
            .mapNotNull { runCatching { converter.getCertificate(it) }.getOrNull() }

        return signers.map { signerInfo ->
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

            val hasTsa = runCatching {
                signerInfo.unsignedAttributes?.get(tsaAttrOid) != null
            }.getOrDefault(false)

            var verifyErr: String? = digestError
            val sigOk = if (leafCert != null && sha1DigestMatches) {
                try {
                    val verifier = JcaSimpleSignerInfoVerifierBuilder()
                        .setProvider(provider)
                        .build(leafCert)
                    val ok = signerInfo.verify(verifier)
                    if (!ok && verifyErr == null) {
                        verifyErr = "CMS cryptographic signature check returned false (bytes inside /ByteRange modified)."
                    }
                    ok
                } catch (t: Throwable) {
                    verifyErr = t.localizedMessage ?: t.javaClass.simpleName
                    false
                }
            } else {
                if (leafCert == null) verifyErr = "Signer certificate missing from CMS structure."
                false
            }

            CmsCryptoVerificationOutcome(
                cryptographicSignatureValid = sigOk,
                leafCertificate = leafCert,
                embeddedCertificates = allCerts,
                signingTime = signingDate,
                hasTrustedTimestamp = hasTsa,
                verificationError = verifyErr
            )
        }
    }

    fun verifyCmsDetachedSignature(
        file: File,
        byteRange: LongArray,
        pkcs7DerBytes: ByteArray,
        subFilter: String? = null
    ): CmsCryptoVerificationOutcome {
        return verifyCmsDetachedSignatureAllSigners(file, byteRange, pkcs7DerBytes, subFilter).firstOrNull()
            ?: CmsCryptoVerificationOutcome(false, null, emptyList(), null, false, "Empty signer list")
    }

    private fun computeStreamedDigest(file: File, byteRange: LongArray, algorithm: String): ByteArray {
        val md = MessageDigest.getInstance(algorithm)
        val buf = ByteArray(32 * 1024)
        RandomAccessFile(file, "r").use { raf ->
            updateDigestSlice(raf, byteRange[0], byteRange[1], buf, md)
            updateDigestSlice(raf, byteRange[2], byteRange[3], buf, md)
        }
        return md.digest()
    }

    private fun updateDigestSlice(raf: RandomAccessFile, offset: Long, length: Long, buf: ByteArray, md: MessageDigest) {
        if (offset < 0 || length <= 0) return
        raf.seek(offset)
        var remaining = length
        while (remaining > 0) {
            val toRead = minOf(buf.size.toLong(), remaining).toInt()
            val n = raf.read(buf, 0, toRead)
            if (n <= 0) break
            md.update(buf, 0, n)
            remaining -= n
        }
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
    val signingTime: Date?,
    val hasTrustedTimestamp: Boolean = false,
    val verificationError: String? = null
)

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

                val dateFmt = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.US)
                val shortDateFmt = SimpleDateFormat("dd MMM yyyy", Locale.US)
                val now = Date()
                val trustAnchors = buildTrustAnchors(importedCas)
                val items = mutableListOf<PdfSignatureInspectionItem>()
                var itemCounter = 0

                rawBlocks.forEach { block ->
                    val br = block.byteRange
                    val coversWhole = (br[0] == 0L) && (br[2] + br[3] >= fileLen - 16L)
                    val incrementalAfter = !coversWhole && (br[0] == 0L) &&
                        PdfSignatureBinaryParser.hasIncrementalRevisionAfterRange(file, br)

                    val outcomes = runCatching {
                        PdfSignatureBinaryParser.verifyCmsDetachedSignatureAllSigners(
                            file, br, block.pkcs7DerBytes, block.subFilter
                        )
                    }.getOrElse { err ->
                        listOf(
                            CmsCryptoVerificationOutcome(
                                false, null, emptyList(), null, false,
                                err.localizedMessage ?: err.javaClass.simpleName
                            )
                        )
                    }

                    for (outcome in outcomes) {
                        itemCounter++
                        val leaf = outcome.leafCertificate
                        val cryptoOk = outcome.cryptographicSignatureValid
                        val effectiveSignDate = outcome.signingTime ?: block.pdfMDate
                        val checkDate = effectiveSignDate ?: now

                        if (leaf == null) {
                            items.add(
                                PdfSignatureInspectionItem(
                                    signatureIndex = itemCounter,
                                    signerName = "Unknown Signer",
                                    issuerName = "Certificate could not be parsed",
                                    signingTime = "-",
                                    hasTrustedTimestamp = false,
                                    validFrom = "-",
                                    validUntil = "-",
                                    cryptographicHashValid = false,
                                    coversWholeDocument = coversWhole,
                                    hasIncrementalRevisionAfterSigning = incrementalAfter,
                                    isTrustedChain = false,
                                    revocationStatus = "Not checked (offline)",
                                    status = SignatureTrustStatus.MODIFIED_OR_EXPIRED,
                                    explanation = outcome.verificationError
                                        ?: "Signature dictionary found, but CMS/PKCS#7 structure could not be cryptographically verified."
                                )
                            )
                        } else {
                            val validAtSignTime = !checkDate.before(leaf.notBefore) && !checkDate.after(leaf.notAfter)
                            val trusted = verifyChainAgainstAnchors(leaf, outcome.embeddedCertificates, trustAnchors, checkDate)
                            val revocationText = checkOnlineCrlRevocation(leaf)
                            val status = when {
                                !cryptoOk -> SignatureTrustStatus.MODIFIED_OR_EXPIRED
                                !validAtSignTime -> SignatureTrustStatus.MODIFIED_OR_EXPIRED
                                !coversWhole && !incrementalAfter -> SignatureTrustStatus.MODIFIED_OR_EXPIRED
                                !coversWhole && incrementalAfter -> SignatureTrustStatus.VERIFIED_REVISED_AFTER_SIGNING
                                trusted -> SignatureTrustStatus.VERIFIED_TRUSTED
                                else -> SignatureTrustStatus.INTACT_UNTRUSTED_CA
                            }
                            val signingTimeLabel = when {
                                outcome.signingTime != null && outcome.hasTrustedTimestamp ->
                                    "${dateFmt.format(outcome.signingTime)} (TSA timestamped)"
                                outcome.signingTime != null ->
                                    "${dateFmt.format(outcome.signingTime)} (claimed time — no TSA)"
                                block.pdfMDate != null ->
                                    "${dateFmt.format(block.pdfMDate)} (PDF /M claimed time — no TSA)"
                                else -> "Not embedded"
                            }
                            val explanation = when (status) {
                                SignatureTrustStatus.VERIFIED_TRUSTED ->
                                    "Cryptographic hash & signature verified over the full document, and PKIX certificate chain validated at signing time against a trusted CA. Revocation (CRL/OCSP) not checked offline."
                                SignatureTrustStatus.VERIFIED_REVISED_AFTER_SIGNING ->
                                    "Signed revision is cryptographically INTACT, but incremental PDF updates (e.g. another signature or form fill) were appended after this signature. Revocation not checked offline."
                                SignatureTrustStatus.INTACT_UNTRUSTED_CA ->
                                    "Cryptographic hash & signature are VALID (document unmodified), but Root CA (${extractCn(leaf.issuerX500Principal.name)}) is not in Android's default trust store. You can stamp a Blue Verified Tick for printing or import the issuer Root CA (.cer/.crt) below. Revocation not checked offline."
                                SignatureTrustStatus.MODIFIED_OR_EXPIRED -> when {
                                    !cryptoOk -> outcome.verificationError
                                        ?: "FAILED cryptographic digest/signature verification — PDF bytes inside the signed range were altered or corrupted!"
                                    !validAtSignTime -> "Certificate was not valid at signing time (${shortDateFmt.format(checkDate)})."
                                    else -> "Unexpected trailing bytes exist outside the signed /ByteRange."
                                }
                                SignatureTrustStatus.UNSIGNED -> ""
                            }
                            items.add(
                                PdfSignatureInspectionItem(
                                    signatureIndex = itemCounter,
                                    signerName = extractCn(leaf.subjectX500Principal.name),
                                    issuerName = extractCn(leaf.issuerX500Principal.name),
                                    signingTime = signingTimeLabel,
                                    hasTrustedTimestamp = outcome.hasTrustedTimestamp,
                                    validFrom = shortDateFmt.format(leaf.notBefore),
                                    validUntil = shortDateFmt.format(leaf.notAfter),
                                    cryptographicHashValid = cryptoOk,
                                    coversWholeDocument = coversWhole,
                                    hasIncrementalRevisionAfterSigning = incrementalAfter,
                                    isTrustedChain = trusted,
                                    revocationStatus = revocationText,
                                    status = status,
                                    explanation = explanation
                                )
                            )
                        }
                    }
                }

                val overall = when {
                    items.any { it.status == SignatureTrustStatus.MODIFIED_OR_EXPIRED } -> SignatureTrustStatus.MODIFIED_OR_EXPIRED
                    items.any { it.status == SignatureTrustStatus.VERIFIED_REVISED_AFTER_SIGNING } -> SignatureTrustStatus.VERIFIED_REVISED_AFTER_SIGNING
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

    /**
     * Locates the PDF's native /FT /Sig signature widget bounds (normalized 0..1) so the viewer
     * can display the official verified checkmark ONLY after cryptographic verification passes,
     * without modifying a single byte of the original signed PDF.
     */
    suspend fun findAllSignatureWidgets(pdfPath: String, password: String? = null): List<DetectedSignatureWidget> =
        withContext(ioDispatcher) {
            runCatching {
                val doc = Document.openDocument(pdfPath)
                val pdf = doc as? PDFDocument ?: run { doc.destroy(); return@runCatching emptyList() }
                val out = mutableListOf<DetectedSignatureWidget>()
                try {
                    if (pdf.needsPassword()) {
                        val ok = !password.isNullOrEmpty() && pdf.authenticatePassword(password)
                        if (!ok) return@runCatching emptyList()
                    }
                    val total = pdf.countPages()
                    for (pIdx in 0 until total) {
                        val page = pdf.loadPage(pIdx)
                        val pdfPage = page as? PDFPage
                        try {
                            val b = pdfPage?.bounds ?: continue
                            val pw = max(1f, b.x1 - b.x0)
                            val ph = max(1f, b.y1 - b.y0)
                            val widgets = pdfPage.widgets ?: continue
                            for (w in widgets) {
                                if (w.fieldType == PDFWidget.TYPE_SIGNATURE) {
                                    val r = runCatching { w.rect }.getOrNull() ?: continue
                                    if ((r.x1 - r.x0) > 10f && (r.y1 - r.y0) > 10f) {
                                        out.add(
                                            DetectedSignatureWidget(
                                                pageIndex = pIdx,
                                                leftNorm = ((r.x0 - b.x0) / pw).coerceIn(0f, 1f),
                                                topNorm = ((r.y0 - b.y0) / ph).coerceIn(0f, 1f),
                                                rightNorm = ((r.x1 - b.x0) / pw).coerceIn(0f, 1f),
                                                bottomNorm = ((r.y1 - b.y0) / ph).coerceIn(0f, 1f)
                                            )
                                        )
                                    }
                                }
                            }
                        } finally {
                            page.destroy()
                        }
                    }
                } finally {
                    pdf.destroy()
                }
                out
            }.getOrDefault(emptyList())
        }

    suspend fun trustEmbeddedIssuerCa(pdfPath: String): Result<String> = withContext(ioDispatcher) {
        runCatching {
            val file = File(pdfPath)
            val blocks = PdfSignatureBinaryParser.extractSignatureBlocksFromFile(file)
            val block = blocks.firstOrNull() ?: error("No signature found in PDF.")
            val outcomes = PdfSignatureBinaryParser.verifyCmsDetachedSignatureAllSigners(
                file, block.byteRange, block.pkcs7DerBytes, block.subFilter
            )
            val outcome = outcomes.firstOrNull() ?: error("Could not read certificate chain.")
            val embedded = outcome.embeddedCertificates
            val targetCert = embedded.firstOrNull { it.subjectX500Principal == it.issuerX500Principal }
                ?: embedded.firstOrNull { it.basicConstraints >= 0 }
                ?: outcome.leafCertificate
                ?: error("No certificate found in signature.")
            val cn = extractCn(targetCert.subjectX500Principal.name)
            val safeName = cn.replace(Regex("[^A-Za-z0-9._-]"), "_").take(40).ifBlank { "issuer_ca" }
            val dest = File(trustedCaDir, "$safeName.cer")
            FileOutputStream(dest).use { it.write(targetCert.encoded) }
            cn
        }
    }

    private fun checkOnlineCrlRevocation(leaf: X509Certificate): String {
        return runCatching {
            val crlExt = leaf.getExtensionValue("2.5.29.31") ?: return "Not checked (no CRL URL)"
            val text = String(crlExt, Charsets.ISO_8859_1)
            val urlMatch = Regex("""https?://[^\s\x00-\x1F"<>]+""").find(text)
                ?: return "Not checked (no HTTP CRL)"
            val conn = java.net.URL(urlMatch.value).openConnection() as java.net.HttpURLConnection
            conn.connectTimeout = 2500
            conn.readTimeout = 2500
            conn.requestMethod = "GET"
            try {
                if (conn.responseCode in 200..299) {
                    val cf = CertificateFactory.getInstance("X.509")
                    val crl = conn.inputStream.use { cf.generateCRL(it) as? java.security.cert.X509CRL }
                    if (crl != null) {
                        if (crl.isRevoked(leaf)) "REVOKED (CRL checked online)" else "Good (CRL checked online)"
                    } else "Not checked (offline)"
                } else "Not checked (CA unreachable)"
            } finally {
                conn.disconnect()
            }
        }.getOrDefault("Not checked (offline)")
    }

    /**
     * Scans ALL pages and ALL /FT /Sig widgets (never stops at page 1 or widget 1!).
     * Detects which widgets actually contain the unverified yellow '?' appearance so clean
     * text-only eSign seals (e.g. "eSigned document: ...") are NOT covered up, while EVERY
     * yellow '?' "Signature Not Verified" widget across all pages (e.g. all 27 pages) gets
     * the official Green ✓ "Signature valid" (or Red ✕ "Signature invalid") appearance!
     */
    suspend fun findAllVerifiedWidgetPlacements(
        pdfPath: String,
        signatures: List<PdfSignatureInspectionItem>,
        password: String? = null
    ): List<VerifiedSignatureWidgetPlacement> = withContext(ioDispatcher) {
        if (signatures.isEmpty()) return@withContext emptyList()
        runCatching {
            val doc = Document.openDocument(pdfPath)
            val pdf = doc as? PDFDocument ?: run { doc.destroy(); return@runCatching emptyList() }
            val out = mutableListOf<VerifiedSignatureWidgetPlacement>()
            try {
                if (pdf.needsPassword()) {
                    val ok = !password.isNullOrEmpty() && pdf.authenticatePassword(password)
                    if (!ok) return@runCatching emptyList()
                }
                val total = pdf.countPages()
                for (pIdx in 0 until total) {
                    val page = pdf.loadPage(pIdx)
                    val pdfPage = page as? PDFPage
                    try {
                        val b = pdfPage?.bounds ?: continue
                        val pw = max(1f, b.x1 - b.x0)
                        val ph = max(1f, b.y1 - b.y0)
                        val sigWidgets = (pdfPage.widgets ?: continue).filter { w ->
                            w.fieldType == PDFWidget.TYPE_SIGNATURE &&
                                runCatching {
                                    val r = w.rect
                                    (r.x1 - r.x0) > 10f && (r.y1 - r.y0) > 10f
                                }.getOrDefault(false)
                        }
                        if (sigWidgets.isEmpty()) continue

                        // Render a tiny low-res thumbnail of this page once to detect which widgets have the yellow '?' icon
                        val thumbBmp = renderTinyPageForYellowCheck(pdfPage, pw, ph)
                        try {
                            sigWidgets.forEachIndexed { wIdx, w ->
                                val r = w.rect
                                val lNorm = ((r.x0 - b.x0) / pw).coerceIn(0f, 1f)
                                val tNorm = ((r.y0 - b.y0) / ph).coerceIn(0f, 1f)
                                val rNorm = ((r.x1 - b.x0) / pw).coerceIn(0f, 1f)
                                val bNorm = ((r.y1 - b.y0) / ph).coerceIn(0f, 1f)

                                val hasYellowQuestion = thumbBmp != null && hasYellowQuestionPixels(thumbBmp, lNorm, tNorm, rNorm, bNorm)
                                // Skip clean non-'?' text seals when multiple widgets exist on a page
                                if (sigWidgets.size > 1 && !hasYellowQuestion) return@forEachIndexed

                                // Match the right signature item (preferring matching label or non-eSign corporate signer for '?' widgets)
                                val label = runCatching { w.label }.getOrNull().orEmpty()
                                val matchedSig = signatures.firstOrNull { s ->
                                    label.isNotBlank() && s.signerName.contains(label, ignoreCase = true)
                                } ?: if (hasYellowQuestion && signatures.size > 1) {
                                    signatures.last()
                                } else {
                                    signatures[wIdx % signatures.size]
                                }

                                if (matchedSig.status == SignatureTrustStatus.VERIFIED_TRUSTED ||
                                    matchedSig.status == SignatureTrustStatus.VERIFIED_REVISED_AFTER_SIGNING ||
                                    matchedSig.status == SignatureTrustStatus.MODIFIED_OR_EXPIRED
                                ) {
                                    out.add(
                                        VerifiedSignatureWidgetPlacement(
                                            pageIndex = pIdx,
                                            leftNorm = lNorm,
                                            topNorm = tNorm,
                                            rightNorm = rNorm,
                                            bottomNorm = bNorm,
                                            signerName = matchedSig.signerName,
                                            signingTime = matchedSig.signingTime,
                                            status = matchedSig.status
                                        )
                                    )
                                }
                            }
                        } finally {
                            thumbBmp?.recycle()
                        }
                    } finally {
                        page.destroy()
                    }
                }
            } finally {
                pdf.destroy()
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun renderTinyPageForYellowCheck(page: PDFPage, pw: Float, ph: Float): Bitmap? {
        return runCatching {
            val scale = (420f / max(pw, ph)).coerceIn(0.2f, 1.0f)
            val ctm = com.artifex.mupdf.fitz.Matrix(scale, scale)
            com.artifex.mupdf.fitz.android.AndroidDrawDevice.drawPage(page, ctm)
        }.getOrNull()
    }

    private fun hasYellowQuestionPixels(bmp: Bitmap, lNorm: Float, tNorm: Float, rNorm: Float, bNorm: Float): Boolean {
        val x0 = (lNorm * bmp.width).toInt().coerceIn(0, bmp.width - 1)
        val x1 = (rNorm * bmp.width).toInt().coerceIn(x0 + 1, bmp.width)
        val y0 = (tNorm * bmp.height).toInt().coerceIn(0, bmp.height - 1)
        val y1 = (bNorm * bmp.height).toInt().coerceIn(y0 + 1, bmp.height)
        var yellowHits = 0
        var y = y0
        while (y < y1) {
            var x = x0
            while (x < x1) {
                val c = bmp.getPixel(x, y)
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                // Bright yellow '?' icon pixels (high R & G, low B)
                if (r > 195 && g > 175 && b < 130 && (r - b) > 70) {
                    yellowHits++
                    if (yellowHits >= 8) return true
                }
                x += 2
            }
            y += 2
        }
        return false
    }

    suspend fun findSignatureWidgetPlacement(
        pdfPath: String,
        signerName: String,
        signingTime: String,
        password: String? = null
    ): VerifiedSignatureWidgetPlacement? = withContext(ioDispatcher) {
        runCatching {
            val doc = Document.openDocument(pdfPath)
            val pdf = doc as? PDFDocument ?: run {
                doc.destroy()
                return@runCatching null
            }
            try {
                if (pdf.needsPassword()) {
                    val ok = !password.isNullOrEmpty() && pdf.authenticatePassword(password)
                    if (!ok) return@runCatching null
                }
                val total = pdf.countPages()
                for (pIdx in 0 until total) {
                    val page = pdf.loadPage(pIdx)
                    val pdfPage = page as? PDFPage
                    try {
                        val b = pdfPage?.bounds ?: continue
                        val pw = max(1f, b.x1 - b.x0)
                        val ph = max(1f, b.y1 - b.y0)
                        val widgets = pdfPage.widgets ?: continue
                        val sigWidget = widgets.firstOrNull { w ->
                            w.fieldType == PDFWidget.TYPE_SIGNATURE &&
                                runCatching {
                                    val r = w.rect
                                    (r.x1 - r.x0) > 10f && (r.y1 - r.y0) > 10f
                                }.getOrDefault(false)
                        }
                        if (sigWidget != null) {
                            val r = sigWidget.rect
                            return@runCatching VerifiedSignatureWidgetPlacement(
                                pageIndex = pIdx,
                                leftNorm = ((r.x0 - b.x0) / pw).coerceIn(0f, 1f),
                                topNorm = ((r.y0 - b.y0) / ph).coerceIn(0f, 1f),
                                rightNorm = ((r.x1 - b.x0) / pw).coerceIn(0f, 1f),
                                bottomNorm = ((r.y1 - b.y0) / ph).coerceIn(0f, 1f),
                                signerName = signerName,
                                signingTime = signingTime
                            )
                        }
                    } finally {
                        page.destroy()
                    }
                }
                null
            } finally {
                pdf.destroy()
            }
        }.getOrNull()
    }

    /**
     * Generates a temporary print-only PDF where the verified signature widget's unverified '?'
     * appearance is replaced with the official-style verified checkmark (matching standard PDF viewers),
     * leaving the user's original signed PDF 100% untouched.
     */
    suspend fun createVerifiedPrintOnlyPdf(
        sourcePath: String,
        outputPath: String,
        signerName: String,
        signingTime: String,
        password: String? = null
    ): Result<Int> = withContext(ioDispatcher) {
        runCatching {
            val badgePng = File(context.cacheDir, "official_sig_valid_${System.currentTimeMillis()}.png")
            val bmp = renderOfficialSignatureAppearanceBitmap(signerName, signingTime)
            try {
                FileOutputStream(badgePng).use { fos ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
                }
            } finally {
                bmp.recycle()
            }

            val doc = Document.openDocument(sourcePath)
            val pdf = doc as? PDFDocument ?: run {
                doc.destroy()
                badgePng.delete()
                throw IllegalStateException("Not a valid PDF document.")
            }
            var stampedPage = 0
            try {
                if (pdf.needsPassword()) {
                    val ok = !password.isNullOrEmpty() && pdf.authenticatePassword(password)
                    if (!ok) throw IllegalStateException("Password required to unlock PDF for printing.")
                }
                val total = pdf.countPages()
                var targetPageIdx = -1
                var targetRect: Rect? = null

                for (pIdx in 0 until total) {
                    val page = pdf.loadPage(pIdx)
                    val pdfPage = page as? PDFPage
                    try {
                        val b = pdfPage?.bounds ?: continue
                        val pw = max(1f, b.x1 - b.x0)
                        val ph = max(1f, b.y1 - b.y0)
                        val sigWidgets = (pdfPage.widgets ?: continue).filter { w ->
                            w.fieldType == PDFWidget.TYPE_SIGNATURE &&
                                runCatching {
                                    val r = w.rect
                                    (r.x1 - r.x0) > 10f && (r.y1 - r.y0) > 10f
                                }.getOrDefault(false)
                        }
                        if (sigWidgets.isEmpty()) continue
                        val thumbBmp = renderTinyPageForYellowCheck(pdfPage, pw, ph)
                        try {
                            for (w in sigWidgets) {
                                val r = w.rect
                                val lNorm = ((r.x0 - b.x0) / pw).coerceIn(0f, 1f)
                                val tNorm = ((r.y0 - b.y0) / ph).coerceIn(0f, 1f)
                                val rNorm = ((r.x1 - b.x0) / pw).coerceIn(0f, 1f)
                                val bNorm = ((r.y1 - b.y0) / ph).coerceIn(0f, 1f)
                                val hasYellow = thumbBmp != null && hasYellowQuestionPixels(thumbBmp, lNorm, tNorm, rNorm, bNorm)
                                if (sigWidgets.size > 1 && !hasYellow) continue
                                val img = Image(badgePng.absolutePath)
                                val annot = pdfPage.createAnnotation(PDFAnnotation.TYPE_STAMP)
                                try {
                                    annot.setRect(r)
                                    annot.setStampImage(img)
                                    annot.update()
                                    stampedPage = pIdx
                                } finally {
                                    annot.destroy()
                                    img.destroy()
                                }
                            }
                        } finally {
                            thumbBmp?.recycle()
                        }
                    } finally {
                        page.destroy()
                    }
                }

                // CRITICAL FOR ANDROID PRINT: bake annotations into page content stream so Print Spooler ALWAYS renders the green tick!
                runCatching { pdf.bake(true, false) }
                val outFile = File(outputPath).apply { parentFile?.mkdirs() }
                val tmp = File(outFile.parentFile, "${outFile.name}.tmp")
                pdf.save(tmp.absolutePath, "decrypt,garbage=deduplicate,compress")
                if (outFile.exists()) outFile.delete()
                if (!tmp.renameTo(outFile)) {
                    tmp.copyTo(outFile, overwrite = true)
                    tmp.delete()
                }
                stampedPage
            } finally {
                pdf.destroy()
                runCatching { badgePng.delete() }
            }
        }
    }

    /**
     * Clean official-style signature widget appearance (matches Acrobat/e-PAN layout:
     * subtle pale background covering only the '?' widget rect, crisp checkmark behind official
     * "Signature Valid / Digitally signed by ... / Date: ..." text, with zero app branding or external card border).
     */
    private fun renderOfficialSignatureAppearanceBitmap(signerName: String, signingTime: String): Bitmap {
        val w = 720
        val h = 360
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        // Subtle matching light tint to cleanly mask only the unverified yellow '?' inside the widget rect
        c.drawColor(Color.parseColor("#E6EEF8"))

        // Official Adobe/Foxit green checkmark with crisp black outline & subtle shadow
        val tickPath = Path().apply {
            moveTo(225f, 185f)
            lineTo(315f, 285f)
            lineTo(510f, 68f)
        }
        val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CC111827")
            style = Paint.Style.STROKE
            strokeWidth = 44f
            strokeCap = Paint.Cap.SQUARE
            strokeJoin = Paint.Join.MITER
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#22C55E")
            style = Paint.Style.STROKE
            strokeWidth = 32f
            strokeCap = Paint.Cap.SQUARE
            strokeJoin = Paint.Join.MITER
        }
        c.drawPath(tickPath, outlinePaint)
        c.drawPath(tickPath, fillPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 54f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111827")
            textSize = 31f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

        val x = 28f
        c.drawText("Signature Valid", x, 92f, titlePaint)
        c.drawText("Digitally signed by", x, 168f, bodyPaint)
        c.drawText(signerName.take(36), x, 212f, bodyPaint)
        val cleanTime = signingTime.substringBefore(" (").take(36)
        c.drawText("Date: $cleanTime", x, 256f, bodyPaint)
        val verifiedOnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111827")
            textSize = 24f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val todayStr = SimpleDateFormat("dd MMM yyyy", Locale.US).format(Date())
        c.drawText("Verified on: $todayStr", x, 302f, verifiedOnPaint)

        return bmp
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
        anchors: Set<TrustAnchor>,
        validationDate: Date
    ): Boolean {
        if (anchors.isEmpty()) return false
        if (anchors.any { it.trustedCert.encoded.contentEquals(leaf.encoded) }) {
            return !validationDate.before(leaf.notBefore) && !validationDate.after(leaf.notAfter)
        }
        return runCatching {
            val cf = CertificateFactory.getInstance("X.509")
            val anchorEncoded = anchors.map { it.trustedCert.encoded }.toList()
            val ordered = mutableListOf(leaf)
            val remaining = embeddedCerts.filter { c ->
                !c.encoded.contentEquals(leaf.encoded) &&
                    anchorEncoded.none { it.contentEquals(c.encoded) }
            }.toMutableList()
            var current = leaf
            while (remaining.isNotEmpty()) {
                val next = remaining.firstOrNull { it.subjectX500Principal == current.issuerX500Principal } ?: break
                ordered.add(next)
                remaining.remove(next)
                current = next
            }
            val path = cf.generateCertPath(ordered)
            val params = PKIXParameters(anchors).apply {
                isRevocationEnabled = false
                date = validationDate
            }
            CertPathValidator.getInstance("PKIX").validate(path, params)
            true
        }.getOrDefault(false)
    }

    private fun extractCn(dn: String): String {
        val match = Regex("""(?:^|,)\s*CN=([^,]+)""", RegexOption.IGNORE_CASE).find(dn)
        return match?.groupValues?.get(1)?.trim() ?: dn.take(60)
    }
}
