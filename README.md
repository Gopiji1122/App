# Aura PDF Editz (v12.6.0)

Offline-first, private Android PDF Viewer, Unified Inline Editor, Digital Signature Verifier, and Neural Document Scanner built with Kotlin, Jetpack Compose, Material 3, Hilt, Room, and DataStore.

## Key Capabilities
- **90Hz PDF Reader & Search:** Continuous vertical scroll, pinch-zoom, GPU vertical scrubber, persistent reading progress, bookmarks, themes, and on-demand silent OCR search.
- **Unified Inline 5-Tab PDF Editor (`Edit | Insert | Pages | Protect | Tools`):**
  - **Edit:** Automatic native PDF text detection (preserving exact font, bold/italic, color, size, rotation), OpenCV graphic/shape/image object detection (move, resize, rotate, replace, delete), **Edit Scan** (OpenCV Telea inpainting + matched free Google Fonts & Hindi `tessdata_best`), Highlight, Underline, Strike, Pen, Eraser, and lossless PDF draft Undo/Redo.
  - **Insert:** Inline Text with keyboard-attached Adobe formatting bar, Images, Shapes (Arrow, Line, Box, Circle, Tick, Cross), Signatures (draw + gallery PNG + Apply to All Pages), Date, Sticky Notes, and Watermarks (Text/PNG + Change/Delete).
  - **Pages, Protect & Tools:** Organize, Blank Page, Merge, Split, Page Numbers, BouncyCastle PKCS#7 Digital Signature Verification & Root CA management, AcroForm Fill, Permanent Redact, AES-256 Protect/Unlock, Metadata, Compress, Export JPG, OCR, and Print.

## Privacy & Permissions
- **Zero ads, zero trackers, zero cloud accounts, and zero file uploads.**
- `CAMERA`: Used strictly for the on-device document scanner.
- `INTERNET`: Used strictly for optional read-only fetches—PKI CRL revocation checks, free open-source Google Fonts (`.ttf`), and on-demand Tesseract OCR language packs (`eng`/`hin`). All PDF processing runs 100% locally on-device.

## Licensing
- Uses MuPDF (`com.artifex.mupdf:fitz:1.28.5`, GNU AGPL v3+ for personal private use), BouncyCastle (`1.79`), OpenCV (`4.12.0`), ONNX Runtime (`1.22.0`), and Tesseract4Android (`4.9.0`).
