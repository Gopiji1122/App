# PDF Workspace — Feature Checklist & Capability Status

All features run **100% on-device** inside the browser with **zero backend servers**, **zero cloud APIs**, and **permissive MIT / Apache-2.0 / ISC dependencies only**.

| Module | Feature | Code Location | Status | Notes |
| --- | --- | --- | --- | --- |
| **Viewer** | High-DPI local PDF rendering (Vertical, Single, Spread, 50–300% Zoom) | `src/components/viewer/PdfWorkspaceViewer.tsx`, `src/engine/pdfRenderer.ts` | Full | Uses Vite-bundled local `pdfjs-dist` worker (Apache-2.0). |
| **Viewer** | Reflow Reading Mode & On-Device Read Aloud (TTS) | `src/components/viewer/PdfWorkspaceViewer.tsx` | Full | Adjustable font size, line height, and Web Speech playback speed. |
| **Viewer** | Per-Document Themes (Light, Dark, Sepia, Night Smart Invert) + Brightness | `src/components/viewer/PdfWorkspaceViewer.tsx` | Full | Persisted per document in IndexedDB alongside bookmarks & last page. |
| **Viewer** | In-Document Search & Universal Full-Text Library Index | `src/engine/pdfRenderer.ts`, `src/components/home/HomeView.tsx` | Full | Highlighted word bounding boxes + cross-library text index. |
| **Annotate** | Highlight, Underline, Strike, Pen, Shapes, Text Box, Sticky Notes, Stamps, Measure | `src/components/viewer/PdfWorkspaceViewer.tsx`, `src/engine/pdfOperations.ts` | Full | Command-pattern undo/redo, autosave recovery, permanent PDF baking. |
| **Edit** | Content overlays, Image insertion, Watermarks, Headers/Footers, Bates | `src/components/tools/OptimizeConvertAutomationView.tsx`, `src/engine/pdfOperations.ts` | Best-effort | Embedded custom font subset editing falls back to standard PDF fonts. |
| **Forms** | AcroForm Reader, Filler, Autofill Profile, Field Creator, Flattener, JSON Export | `src/components/viewer/FormsSidebarPanel.tsx`, `src/engine/pdfOperations.ts` | Full | Reads/writes real PDF AcroForm dictionaries via `pdf-lib`. |
| **Sign** | Draw, Type, Paper Capture (Transparent Alpha Removal), Initials, Apply All Pages | `src/components/viewer/SignatureStudioModal.tsx`, `src/engine/imaging.ts` | Full | Stored locally in IndexedDB; device-timestamp certificate stamp labelled Best-effort. |
| **Organize** | Page Grid (Reorder, Rotate, Delete, Duplicate, Reverse, Insert Templates, Merge, Split) | `src/components/tools/OrganizeMergeSplitView.tsx` | Full | Supports blank, lined, grid, dotted, and Cornell template pages. |
| **Protect** | True Redaction (PII Presets + Manual Box) + Residual Verification Pass | `src/components/tools/RedactAndProtectView.tsx`, `src/engine/pdfRenderer.ts` | Full | Permanently overwrites pixels & removes text stream, then audits with PDF.js. |
| **Protect** | AES-256-GCM Private Vault & Document Metadata Sanitizer | `src/engine/crypto.ts`, `src/components/files/FilesLibraryView.tsx` | Full | Native Web Crypto PBKDF2-SHA256 (100k iterations) + AES-256-GCM. |
| **Compare** | Side-by-Side, Visual Pixel Diff Overlay, Swipe Slider, LCS Text Diff, PDF Report | `src/components/tools/CompareView.tsx`, `src/engine/imaging.ts` | Full | Highlights removed pixels in crimson and added pixels in cobalt. |
| **Optimize** | Compress (Maximum / Balanced / Small / Tiny), Grayscale, Accessibility Audit & Fixer | `src/components/tools/OptimizeConvertAutomationView.tsx` | Full | Reports actual before/after byte sizes and applies metadata/language fixes. |
| **Convert** | Import (Images, Markdown, Text, CSV, HTML -> PDF) & Export (PNG/JPG/WebP ZIP, TXT, MD, HTML, CSV) | `src/components/tools/OptimizeConvertAutomationView.tsx` | Full | Multi-page image export bundled offline via JSZip (MIT). |
| **Scanner** | Live Camera / Gallery / 6 Test Photos, 4-Corner Homography, Illumination Division, 12 Presets, Manual Sliders, Before/After Slider, White-Point Eyedropper | `src/components/scanner/ScannerStudio.tsx`, `src/engine/imaging.ts` | Full | Non-destructive pure TypeScript DSP pipeline with Quality Test Harness. |
| **Scanner OCR** | Searchable PDF Invisible Text Layer & Smart Entity Extraction (Dates, Totals, Emails, Phones, Receipt CSV) | `src/engine/ocrLayout.ts`, `src/engine/pdfOperations.ts` | Best-effort | Offline regex extraction & editable invisible PDF text layer without external OCR downloads. |
| **Automation** | Quick Action Recipes Builder/Runner & 6 Ready-to-Use PDF Templates | `src/components/tools/OptimizeConvertAutomationView.tsx` | Full | Chains sanitize, watermark, page numbering, grayscale, and compression offline. |
