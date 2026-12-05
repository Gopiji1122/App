package com.example.pdf

import android.content.Context
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.PDSignature
import com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.SignatureInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.X509CertificateHolder
import org.bouncycastle.cert.jcajce.JcaCertStore
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.cms.CMSProcessableByteArray
import org.bouncycastle.cms.CMSSignedData
import org.bouncycastle.cms.CMSSignedDataGenerator
import org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Security
import java.security.cert.Certificate
import java.security.cert.CertPathValidator
import java.security.cert.CertificateFactory
import java.security.cert.PKIXParameters
import java.security.cert.TrustAnchor
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Cryptographic PDF digital signature engine.
 * Strictly separates mathematical signature integrity, post-signing document modifications,
 * certificate expiry, system CA trust anchor verification, timestamp status, and revocation status.
 */
class PdfSignatureEngine(private val context: Context) {

    init {
        if (Security.getProvider("BC") == null) {
            Security.addProvider(BouncyCastleProvider())
        }
    }

    private fun certsDir(): File = File(context.filesDir, "certificates").apply { mkdirs() }

    /**
     * Verifies every digital signature in the PDF independently.
     * NEVER reports "Valid and trusted" unless BOTH cryptographic math AND Android CA trust store pass.
     */
    suspend fun verifySignatures(filePath: String, password: String? = null): Result<SignatureVerificationReport> =
        withContext(Dispatchers.IO) {
            runCatching {
                val file = File(filePath)
                if (!file.exists()) error("File not found.")
                val fileLength = file.length()
                val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US)

                val doc = if (password != null) PDDocument.load(file, password) else PDDocument.load(file)
                doc.use { pd ->
                    val sigs = pd.signatureDictionaries
                    val items = sigs.mapIndexed { index, sig ->
                        verifySingleSignature(file, fileLength, sig, index, fmt)
                    }
                    SignatureVerificationReport(
                        fileName = file.name,
                        totalSignatures = sigs.size,
                        items = items
                    )
                }
            }
        }

    private fun verifySingleSignature(
        file: File,
        fileLength: Long,
        sig: PDSignature,
        index: Int,
        fmt: SimpleDateFormat
    ): SignatureVerificationItem {
        val fieldName = sig.name?.takeIf { it.isNotBlank() } ?: "Signature #${index + 1}"
        val reason = sig.reason?.takeIf { it.isNotBlank() }
        val location = sig.location?.takeIf { it.isNotBlank() }
        val subFilter = sig.subFilter?.takeIf { it.isNotBlank() }
        val signingDate = sig.signDate?.time

        val byteRange = sig.byteRange
        val coversWhole = byteRange != null && byteRange.size == 4 &&
            byteRange[0] == 0 && (byteRange[2].toLong() + byteRange[3].toLong()) == fileLength
        val docModifiedAfterSigning = !coversWhole

        return try {
            val signedBytes = FileInputStream(file).use { fis -> sig.getSignedContent(fis) }
            val sigContents = FileInputStream(file).use { fis -> sig.getContents(fis) }

            val cms = CMSSignedData(CMSProcessableByteArray(signedBytes), sigContents)
            val certStore = cms.certificates
            val signerInfo = cms.signerInfos.signers.firstOrNull()
                ?: error("CMS container has no signer information.")

            val allHolders = certStore.getMatches(null).filterIsInstance<X509CertificateHolder>()
            val certHolder = allHolders.firstOrNull { signerInfo.sid.match(it) }
                ?: allHolders.firstOrNull()
                ?: error("Signer certificate not embedded in signature.")
            val signerCert: X509Certificate = JcaX509CertificateConverter().getCertificate(certHolder)

            val allCerts: List<X509Certificate> = allHolders.mapNotNull { holder ->
                runCatching { JcaX509CertificateConverter().getCertificate(holder) }.getOrNull()
            }

            val verifier = JcaSimpleSignerInfoVerifierBuilder().build(signerCert)
            val cryptoValid = runCatching { signerInfo.verify(verifier) }.getOrDefault(false)

            val now = Date()
            val certValidNow = runCatching { signerCert.checkValidity(now); true }.getOrDefault(false)
            val certExpired = now.after(signerCert.notAfter)
            val certValidAtSignTime = signingDate?.let { d ->
                runCatching { signerCert.checkValidity(d); true }.getOrDefault(false)
            }

            val trustedBySystem = verifyChainAgainstAndroidTrustStore(signerCert, allCerts)

            // Check unsigned attributes for RFC 3161 timestamp token (OID 1.2.840.113549.1.9.16.2.14)
            val tsAttr = signerInfo.unsignedAttributes?.get(
                org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers.id_aa_signatureTimeStampToken
            )
            val timestampPresent = tsAttr != null
            val timestampVerified = false // Offline verification cannot validate external TSA root trust without policy
            val timestampDetails = if (timestampPresent) {
                "Timestamp token present in signature, but TSA root trust was not verified offline."
            } else {
                "No RFC 3161 trusted timestamp embedded."
            }

            val outcome = when {
                !cryptoValid -> SignatureOutcome.INVALID
                docModifiedAfterSigning -> SignatureOutcome.DOCUMENT_MODIFIED
                certExpired -> SignatureOutcome.EXPIRED_CERTIFICATE
                trustedBySystem -> SignatureOutcome.VALID_AND_TRUSTED
                else -> SignatureOutcome.VALID_BUT_UNTRUSTED
            }

            val explanation = when (outcome) {
                SignatureOutcome.VALID_AND_TRUSTED ->
                    "Cryptographic signature is mathematically valid, document bytes are unchanged since signing, and the certificate chains to an Android system trust anchor. Note: Online OCSP/CRL revocation was not checked offline."
                SignatureOutcome.VALID_BUT_UNTRUSTED ->
                    "Cryptographic signature is mathematically valid and signed bytes are intact, but the signer certificate does NOT chain to a trusted system Certificate Authority (e.g. self-signed or private CA)."
                SignatureOutcome.INVALID ->
                    "Cryptographic digest verification FAILED. The document was altered after signing or the signature structure is corrupted."
                SignatureOutcome.DOCUMENT_MODIFIED ->
                    "The cryptographic signature matches its signed byte range, but additional bytes were appended or modified after this signature was created."
                SignatureOutcome.EXPIRED_CERTIFICATE ->
                    "Mathematical verification succeeded, but the signer's certificate expired on ${fmt.format(signerCert.notAfter)}."
                else -> "Signature could not be fully verified."
            }

            SignatureVerificationItem(
                fieldName = fieldName,
                signerName = extractCn(signerCert.subjectX500Principal.name),
                issuerName = extractCn(signerCert.issuerX500Principal.name),
                serialNumber = signerCert.serialNumber.toString(16).uppercase(Locale.US),
                signingTime = signingDate?.let { fmt.format(it) },
                reason = reason,
                location = location,
                subFilter = subFilter,
                signatureAlgorithm = signerCert.sigAlgName,
                cryptographicValid = cryptoValid,
                coversWholeDocument = coversWhole,
                documentModifiedAfterSigning = docModifiedAfterSigning,
                certificateValidNow = certValidNow,
                certificateValidAtSigningTime = certValidAtSignTime,
                certificateExpired = certExpired,
                validFrom = fmt.format(signerCert.notBefore),
                validUntil = fmt.format(signerCert.notAfter),
                trustedBySystemStore = trustedBySystem,
                trustPolicyName = "Android System CA Store (Offline)",
                timestampPresent = timestampPresent,
                timestampVerified = timestampVerified,
                timestampDetails = timestampDetails,
                revocationStatus = "Not checked (offline verification — OCSP/CRL requires network trust policy)",
                ltvAvailable = false,
                ltvDetails = "No Document Security Store (DSS) long-term validation material verified.",
                outcome = outcome,
                summaryExplanation = explanation
            )
        } catch (e: Exception) {
            SignatureVerificationItem(
                fieldName = fieldName,
                signerName = sig.name ?: "Unknown",
                issuerName = "Unavailable",
                serialNumber = "Unavailable",
                signingTime = signingDate?.let { fmt.format(it) },
                reason = reason,
                location = location,
                subFilter = subFilter,
                signatureAlgorithm = null,
                cryptographicValid = false,
                coversWholeDocument = coversWhole,
                documentModifiedAfterSigning = docModifiedAfterSigning,
                certificateValidNow = false,
                certificateValidAtSigningTime = null,
                certificateExpired = false,
                validFrom = null,
                validUntil = null,
                trustedBySystemStore = false,
                trustPolicyName = "Android System CA Store (Offline)",
                timestampPresent = false,
                timestampVerified = false,
                timestampDetails = "Unable to inspect timestamp.",
                revocationStatus = "Unavailable",
                ltvAvailable = false,
                ltvDetails = "Unavailable",
                outcome = SignatureOutcome.UNABLE_TO_VERIFY,
                summaryExplanation = "Unable to verify signature: ${e.localizedMessage ?: "Unsupported signature format or missing CMS data."}"
            )
        }
    }

    private fun verifyChainAgainstAndroidTrustStore(
        leaf: X509Certificate,
        chainCerts: List<X509Certificate>
    ): Boolean {
        return runCatching {
            val trustStore = KeyStore.getInstance("AndroidCAStore")
            trustStore.load(null)
            val anchors = mutableSetOf<TrustAnchor>()
            val aliases = trustStore.aliases()
            while (aliases.hasMoreElements()) {
                val alias = aliases.nextElement()
                val cert = trustStore.getCertificate(alias) as? X509Certificate
                if (cert != null) anchors.add(TrustAnchor(cert, null))
            }
            if (anchors.isEmpty()) return false
            val ordered = listOf(leaf) + chainCerts.filter { it != leaf }
            val cf = CertificateFactory.getInstance("X.509")
            val certPath = cf.generateCertPath(ordered)
            val params = PKIXParameters(anchors).apply { isRevocationEnabled = false }
            CertPathValidator.getInstance("PKIX").validate(certPath, params)
            true
        }.getOrDefault(false)
    }

    private fun extractCn(dn: String): String {
        val part = dn.split(",").firstOrNull { it.trim().startsWith("CN=", ignoreCase = true) }
        return part?.substringAfter("=")?.trim() ?: dn
    }

    /**
     * Generates a real local PKCS#12 (.p12) self-signed RSA-2048 certificate so users can test
     * genuine cryptographic signing and verification end-to-end.
     * Clearly labeled as self-signed (untrusted by system CAs).
     */
    suspend fun generateLocalTestCertificate(
        commonName: String,
        organization: String,
        password: String
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val kpg = KeyPairGenerator.getInstance("RSA")
            kpg.initialize(2048)
            val keyPair = kpg.generateKeyPair()

            val subject = X500Name("CN=${commonName.ifBlank { "PDF Studio User" }}, O=${organization.ifBlank { "Local Self-Signed" }}")
            val notBefore = Date(System.currentTimeMillis() - 60_000L)
            val notAfter = Date(System.currentTimeMillis() + 365L * 24 * 60 * 60 * 1000)
            val serial = BigInteger.valueOf(System.currentTimeMillis())

            val certBuilder = JcaX509v3CertificateBuilder(
                subject, serial, notBefore, notAfter, subject, keyPair.public
            )
            val signer = JcaContentSignerBuilder("SHA256withRSA").build(keyPair.private)
            val certHolder = certBuilder.build(signer)
            val x509 = JcaX509CertificateConverter().getCertificate(certHolder)

            val ks = KeyStore.getInstance("PKCS12")
            ks.load(null, password.toCharArray())
            ks.setKeyEntry("studio_key", keyPair.private, password.toCharArray(), arrayOf<Certificate>(x509))

            val outFile = File(certsDir(), "local_cert_${System.currentTimeMillis()}.p12")
            FileOutputStream(outFile).use { fos ->
                ks.store(fos, password.toCharArray())
            }
            outFile
        }
    }

    /**
     * Signs a PDF cryptographically using a real PKCS#12 (.p12/.pfx) certificate container
     * via PDFBox incremental saving (saveIncremental), preserving earlier signatures.
     */
    suspend fun signPdfWithPkcs12(
        sourcePath: String,
        p12File: File,
        p12Password: String,
        signerName: String,
        reason: String,
        location: String,
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val ks = KeyStore.getInstance("PKCS12")
            FileInputStream(p12File).use { fis -> ks.load(fis, p12Password.toCharArray()) }
            val alias = ks.aliases().toList().firstOrNull { ks.isKeyEntry(it) }
                ?: error("No private key entry found in certificate container.")
            val privateKey = ks.getKey(alias, p12Password.toCharArray()) as PrivateKey
            val certChain = ks.getCertificateChain(alias)
                ?: error("Certificate chain missing from PKCS#12 file.")
            val x509Chain = certChain.map { it as X509Certificate }

            PDDocument.load(File(sourcePath)).use { pd ->
                val signature = PDSignature().apply {
                    setFilter(PDSignature.FILTER_ADOBE_PPKLITE)
                    setSubFilter(PDSignature.SUBFILTER_ADBE_PKCS7_DETACHED)
                    name = signerName.ifBlank { extractCn(x509Chain.first().subjectX500Principal.name) }
                    this.reason = reason.ifBlank { "Digitally signed in PDF Studio" }
                    this.location = location
                    signDate = Calendar.getInstance()
                }

                val sigInterface = SignatureInterface { content: InputStream ->
                    val data = content.readBytes()
                    val gen = CMSSignedDataGenerator()
                    val sha256Signer = JcaContentSignerBuilder("SHA256withRSA").build(privateKey)
                    gen.addSignerInfoGenerator(
                        JcaSignerInfoGeneratorBuilder(JcaDigestCalculatorProviderBuilder().build())
                            .build(sha256Signer, x509Chain.first())
                    )
                    gen.addCertificates(JcaCertStore(x509Chain))
                    val signedData = gen.generate(CMSProcessableByteArray(data), false)
                    signedData.encoded
                }

                pd.addSignature(signature, sigInterface)
                FileOutputStream(outputFile).use { fos ->
                    pd.saveIncremental(fos)
                }
            }
            outputFile
        }
    }
}
