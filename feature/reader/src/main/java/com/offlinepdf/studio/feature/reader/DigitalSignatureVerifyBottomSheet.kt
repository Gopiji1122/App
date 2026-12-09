package com.offlinepdf.studio.feature.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.offlinepdf.studio.core.pdf.PdfSignatureInspectionItem
import com.offlinepdf.studio.core.pdf.PdfSignatureVerificationReport
import com.offlinepdf.studio.core.pdf.SignatureTrustStatus

/**
 * Shared Digital Signature Verification bottom sheet used by PdfReaderScreen and ReaderEditOverlay.
 * Enforces strict Adobe/Foxit trust gating:
 * - Green ✓ & "Print Verified PDF" unlock ONLY when Root CA is trusted (VERIFIED_TRUSTED / VERIFIED_REVISED_AFTER_SIGNING).
 * - INTACT_UNTRUSTED_CA shows amber status with 1-tap Trust Issuer CA Offline + Import Root CA (.cer / .crt).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DigitalSignatureVerifyBottomSheet(
    report: PdfSignatureVerificationReport?,
    containerColor: Color = Color(0xFF14161A),
    accentColor: Color = Color(0xFF2563EB),
    onDismiss: () -> Unit,
    onPrintVerified: (PdfSignatureInspectionItem) -> Unit,
    onTrustEmbeddedCa: () -> Unit,
    onImportRootCa: () -> Unit,
    importedCaNames: List<String> = emptyList(),
    onRemoveTrustedCa: (String) -> Unit = {}
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = containerColor
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Digital Signature Verification",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
            if (report != null) {
                val statusColor = when (report.overallStatus) {
                    SignatureTrustStatus.VERIFIED_TRUSTED -> Color(0xFF22C55E)
                    SignatureTrustStatus.VERIFIED_REVISED_AFTER_SIGNING -> Color(0xFF22C55E)
                    SignatureTrustStatus.INTACT_UNTRUSTED_CA -> Color(0xFFF59E0B)
                    SignatureTrustStatus.MODIFIED_OR_EXPIRED -> Color(0xFFFF5252)
                    SignatureTrustStatus.UNSIGNED -> Color(0xFF94A3B8)
                }
                val firstTrustedSig = report.signatures.lastOrNull {
                    it.status == SignatureTrustStatus.VERIFIED_TRUSTED ||
                        it.status == SignatureTrustStatus.VERIFIED_REVISED_AFTER_SIGNING
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = statusColor.copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (firstTrustedSig != null) "✓ ${report.overallStatus.badgeLabel}" else report.overallStatus.badgeLabel,
                            color = statusColor,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Text(
                            text = if (report.signatures.isEmpty()) {
                                "No cryptographic PKCS#7 digital signature found in this PDF."
                            } else {
                                "${report.signatures.size} signature(s) inspected via BouncyCastle CMS."
                            },
                            color = Color.LightGray,
                            fontSize = 12.sp
                        )
                    }
                }
                if (firstTrustedSig != null) {
                    Button(
                        onClick = { onPrintVerified(firstTrustedSig) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("✓ Print Verified PDF", maxLines = 1, softWrap = false)
                    }
                    Text(
                        text = "Signature verified & trusted — official Green ✓ is active in viewer & print copy without modifying your original signed PDF.",
                        color = Color(0xFF86EFAC),
                        fontSize = 11.sp
                    )
                } else if (report.overallStatus == SignatureTrustStatus.INTACT_UNTRUSTED_CA) {
                    Text(
                        text = "Document math is valid & unmodified, but Root CA is not trusted yet. Import the CCA Root CA (.cer) or tap Trust Issuer CA below to unlock the Green ✓.",
                        color = Color(0xFFFDE68A),
                        fontSize = 11.5.sp
                    )
                }
                report.signatures.forEach { sig ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFF20222A),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Signer #${sig.signatureIndex}: ${sig.signerName}",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                            Text("Issuer CA: ${sig.issuerName}", color = Color.LightGray, fontSize = 12.sp)
                            Text("Signed On: ${sig.signingTime}", color = Color.LightGray, fontSize = 11.5.sp)
                            Text("Cert Validity: ${sig.validFrom} → ${sig.validUntil}", color = Color.LightGray, fontSize = 11.5.sp)
                            Text(
                                text = "Crypto Hash & Signature: ${if (sig.cryptographicHashValid) "✓ VALID (Unmodified)" else "✕ FAILED (Tampered)"}",
                                color = if (sig.cryptographicHashValid) Color(0xFF22C55E) else Color(0xFFFF5252),
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                            Text("Revocation (CRL/OCSP): ${sig.revocationStatus}", color = Color(0xFF94A3B8), fontSize = 11.sp)
                            Text(sig.explanation, color = Color(0xFFB8BCC6), fontSize = 11.5.sp)
                        }
                    }
                }
                if (report.overallStatus == SignatureTrustStatus.INTACT_UNTRUSTED_CA) {
                    Button(
                        onClick = onTrustEmbeddedCa,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("✓ Trust Issuer CA Offline (Official Green Tick)", maxLines = 1, softWrap = false)
                    }
                }
            }
            Button(
                onClick = onImportRootCa,
                colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Import Root CA Certificate (.cer / .crt)", maxLines = 1, softWrap = false)
            }
            if (importedCaNames.isNotEmpty()) {
                Text(
                    text = "Imported Trusted Root CAs (${importedCaNames.size})",
                    color = Color(0xFF94A3B8),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                importedCaNames.forEach { caName ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF1E222B),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(caName, color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            TextButton(onClick = { onRemoveTrustedCa(caName) }) {
                                Text("Remove", color = Color(0xFFFF8A80), fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
