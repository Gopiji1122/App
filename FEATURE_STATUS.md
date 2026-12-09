# Aura PDF Editz — Feature Status (v12.6.0)

- **PDF Reader:** Continuous scroll, pinch-zoom, GPU scrubber, persistent reading progress, bookmarks, Print, Share, Info, on-demand silent OCR search.
- **Unified Inline Editor (`ReaderEditOverlay`):** 5-tab layout (`Edit | Insert | Pages | Protect | Tools`), lossless PDF draft Undo/Redo, Unsaved Changes Save/Discard warning, 1-finger scroll when no tab is active.
- **Native Text & Graphic Object Editing:** Exact per-char font/bold/italic/color/size/rotation extraction + OpenCV image/shape/border/arrow/circle/arc detection with clean background erase.
- **Scan-to-Editable-Text:** OpenCV CLAHE + adaptive thresholding + `tessdata_best` Hindi / `tessdata_fast` English OCR + OpenCV Telea paper inpainting + free on-demand Google Fonts (`Carlito`, `Tinos`, `Lato`, `Cousine`, `Hind`).
- **Digital Signatures:** BouncyCastle CMS/PKCS#7 verification, optional read-only CRL checks, Root CA import/remove, strict trusted-only Green `✓` and verified print copy.
- **Document Scanner:** CameraX + OpenCV + ONNX neural edge alignment + multi-page PDF export.
