# Aura PDF Editz (v10.1)

**100% Offline, Private, On-Device Android PDF Workspace & Neural Document Scanner**
Built with Kotlin, Jetpack Compose, Material 3, Clean Architecture + MVVM, Hilt, Room, DataStore, and Android SAF. 100% private on-device architecture: zero ads, zero trackers, zero analytics, zero cloud accounts, and zero file uploads (`INTERNET` permission is declared solely for optional read-only PKI CRL/OCSP certificate revocation checks).

## Implemented Features (Live)
- **AMOLED Black Home & Recent Drafts**: Pitch-black `#000000` UI, inline header search (`☰ | Aura PDF Editz | 🔍`), live Page-1 PDF thumbnails, `Recent` & `Starred` filters, floating `+` speed-dial (`Scan document`, `From storage`, `JPG to PDF`, `Blank PDF`), and categorized Left Drawer with Theme toggle (`AMOLED Black / Dark Slate / Light`).
- **MuPDF 1.28.5 Reader**: Smooth scrolling, pinch & double-tap zoom, search highlights, bookmarks, night reading inversion, and floating `Edit` entry.
- **Unified Single-Place PDF Workspace (`PdfEditorScreen`)**:
  - **Live Working Drafts**: Create from JPGs or Blank PDFs or open any PDF and perform multiple edits freely without forced Save dialogs; drafts auto-sync to Recent PDFs; manual `Save` exports a clean copy via SAF (originals never overwritten).
  - **8-Category Strip**: `Select`, `Text` (direct finger drag, corner-handle resize, re-edit, Bold, Italic, Background, Rotate, Color), `Image` (live interactive `ImageStamp` drag, corner resize, rotate, opacity), `Annotate` (Highlight, Underline, Strike, Sticky Note, Shapes), `Draw` (Pen, Highlighter, Eraser), `Signature` (Visual drawn signature pad + Date stamp + Check/Cross), `Forms`, and `Pages`.
  - **100% In-Place Tools (No Separate Redirects)**:
    - **Vector (Non-Rasterizing)** Organize Pages (reorder, rotate, duplicate, delete, + blank page), Split/Extract, Merge PDF, Watermarks, Page Numbers & Header/Footer, Edit/Strip Metadata, Lossless Vector Compress, Protect (AES-256), and Unlock.
    - **Real Cryptographic Digital Signature Verification (BouncyCastle CMS/PKCS#7)**: Streams `/ByteRange` slices from disk, verifies the actual SHA digest & RSA/ECDSA signature against the leaf certificate, validates signing time, checks Android's system CAs + local offline Trusted Root CA store (`.cer`/`.crt`/`.pem`), and honestly reports CRL/OCSP revocation as *Not checked (offline)*.
    - **Offline OCR (Tesseract 4.9.0 EN + HI)** & Selectable PDF-to-Text extraction + Export to Images.
- **Neural Document Scanner**: CameraX + ONNX DocAligner LCNet100 + 14-stage OpenCV CIELAB Auto Colour + Telea Cleanup + Adjust + Resize + Curved Rotation Dial + HD PDF Export.

## Honest Engine Limitations
- **Cryptographic PDF Signing (PKCS#12)** and **AcroForm native field editing / true content-stream redaction** are planned for a future release.
- **CRL/OCSP Revocation** cannot be checked without internet access and is explicitly labeled as not checked.
- **Raster Image Flattening** occurs only when explicitly selecting `Flatten & Compress (150/110 DPI)` or exporting `ImageStamp` / styled rotated text overlays.

## Build Instructions (GitHub Actions)
Push the root-flattened project to GitHub. `.github/workflows/android-ci.yml` runs unit tests (`./gradlew testDebugUnitTest`), bundles the DocAligner ONNX model and English+Hindi Tesseract models, and compiles the `arm64-v8a` APK.
