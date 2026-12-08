# Aura PDF Editz v10.0 — Honest Feature Status & License Notice

## Fully Implemented (100% Offline, On-Device)
- **Zero-Rasterization PDF Editing (`MuPdfAnnotationEngine` + `MuPdfToolsEngine`)**: Highlights, Underlines, Strikethroughs, Freehand Ink, Shapes, Sticky Notes, Styled FreeText (Bold/Italic/Background/Opacity), Native `TYPE_STAMP` Image Embedding (`setStampImage`), Vector Watermarks, Vector Page Numbers & Headers/Footers, Merge, Split/Extract, Organize (Reorder/Rotate/Duplicate/Delete/+Blank), Edit/Strip Metadata, Lossless Vector Compress, Protect (AES-256), and Unlock — preserving original selectable text, links, and bookmarks.
- **Interactive Object Manipulation**: Direct finger move, bottom-right corner handle live resize, re-edit text, Bold/Italic/BG/Rotate/Opacity/Copy/Delete on the same category tab.
- **Real Interactive AcroForms (`MuPdfAcroFormAndRedactionEngine`)**: Reads & edits native `PDFWidget` text fields, checkboxes, radio buttons, dropdowns/listboxes, with optional explicit flattening (`PDFDocument.bake(false, true)`).
- **True Permanent Redaction (`MuPdfAcroFormAndRedactionEngine`)**: Uses MuPDF `PDFAnnotation.TYPE_REDACT` + `PDFPage.applyRedactions()` to strip underlying text & image pixels permanently.
- **Real Cryptographic Digital Signature Verification (`PdfSignatureVerifier` + BouncyCastle 1.79)**: Streams `/ByteRange` slices from disk, verifies SHA digest + RSA/ECDSA CMS signature, validates signing time, checks Android system CAs + user-imported local Root CA `.cer`/`.crt` store, and reports CRL/OCSP revocation honestly as *Not checked (offline)*.
- **Durable Crash Recovery (`EditSessionCheckpointStore`)**: JSON autosave checkpoints survive force-stop and offer Resume / Discard on reopen.
- **Offline OCR & Language Manager (`TesseractOcrEngine`)**: English & Hindi OCR status indicator + local `.traineddata` import + Searchable PDF & `.TXT` export.
- **Disk-Cached Home Thumbnails**: Instant 90Hz Home screen rendering via `cacheDir/pdf_thumbs/`.

## Intentionally Not Included / Future Scope
- **Cryptographic PDF Signing (PKCS#12)**: Verify-only in v10.0; visual drawn signatures are explicitly labeled as visual signatures.
- **Offline PDF → DOCX / XLSX / PPTX**: Omitted rather than faked with raster pages.
- **Online CRL/OCSP Revocation**: Unavailable by design (zero `INTERNET` permission).

## Third-Party Licenses
- **MuPDF 1.28.5**: GNU AGPL v3+ (for private personal use; commercial/public distribution requires AGPL compliance or an Artifex commercial license).
- **BouncyCastle 1.79 (`bcpkix` / `bcprov`)**: MIT-style BouncyCastle License.
- **OpenCV 4.12.0 / ONNX Runtime 1.22.0 / DocAligner / Tesseract4Android 4.9.0 / CameraX**: Apache 2.0.
