export const BRAND = {
  appName: 'PDF Workspace',
  shortName: 'PDF Workspace',
  tagline: 'View, edit, sign, redact, and scan PDFs completely on-device.',
  privacyStatement: 'Works offline — nothing leaves your device.',
  version: '1.0.0',
  storageEngine: 'IndexedDB + Web Crypto AES-256-GCM',
} as const;

export interface OpenSourceLicense {
  name: string;
  version: string;
  license: 'MIT' | 'Apache-2.0' | 'ISC' | 'BSD-3-Clause';
  purpose: string;
  url: string;
}

export const OPEN_SOURCE_LICENSES: OpenSourceLicense[] = [
  {
    name: 'pdf-lib',
    version: '1.17.1',
    license: 'MIT',
    purpose: 'On-device PDF creation, page manipulation, AcroForms, watermarks, annotations, and serialization',
    url: 'https://github.com/Hopding/pdf-lib',
  },
  {
    name: 'pdfjs-dist (Mozilla PDF.js)',
    version: '5.x',
    license: 'Apache-2.0',
    purpose: 'High-DPI local canvas rendering, text-layer extraction, search geometry, and outline parsing',
    url: 'https://github.com/mozilla/pdf.js',
  },
  {
    name: 'JSZip',
    version: '3.10.1',
    license: 'MIT',
    purpose: 'Multi-page image archive export and OpenXML document packaging completely offline',
    url: 'https://github.com/Stuk/jszip',
  },
  {
    name: 'React & React DOM',
    version: '19.0.1',
    license: 'MIT',
    purpose: 'Component architecture and reactive UI rendering',
    url: 'https://react.dev',
  },
  {
    name: 'Lucide React',
    version: '0.546.0',
    license: 'ISC',
    purpose: 'Consistent 2px stroke iconography across navigation and tools',
    url: 'https://lucide.dev',
  },
  {
    name: 'Motion',
    version: '12.23.24',
    license: 'MIT',
    purpose: 'Spring physics transitions and reduced-motion-aware UI choreography',
    url: 'https://motion.dev',
  },
  {
    name: 'Tailwind CSS',
    version: '4.3.3',
    license: 'MIT',
    purpose: 'Design system utilities and adaptive Light / Dark / AMOLED theming',
    url: 'https://tailwindcss.com',
  },
  {
    name: 'Custom Perspective & Illumination Pipeline',
    version: '1.0.0',
    license: 'MIT',
    purpose: 'Pure TypeScript homography solver, morphological background division, and adaptive thresholding',
    url: 'local://src/engine/imaging.ts',
  },
];

export interface FeatureChecklistItem {
  category: string;
  name: string;
  location: string;
  status: 'Full' | 'Best-effort';
  notes: string;
}

export const FEATURE_CHECKLIST: FeatureChecklistItem[] = [
  {
    category: 'Viewer',
    name: 'Multi-mode PDF rendering (Vertical, Single, Spread, Fit Width/Page, 25%–400% Zoom)',
    location: 'src/components/viewer/PdfWorkspaceViewer.tsx',
    status: 'Full',
    notes: 'Local PDF.js worker renders high-DPI pages with zero network requests.',
  },
  {
    category: 'Viewer',
    name: 'Reading Mode (Text Reflow) & On-Device Read Aloud (TTS)',
    location: 'src/components/viewer/PdfWorkspaceViewer.tsx',
    status: 'Full',
    notes: 'Extracts structured text blocks with adjustable font size/spacing and Web Speech synthesis.',
  },
  {
    category: 'Viewer',
    name: 'Per-Document Themes (Light, Dark, Sepia, Smart Invert) & Brightness Overlay',
    location: 'src/components/viewer/PdfWorkspaceViewer.tsx',
    status: 'Full',
    notes: 'Remembered per document in IndexedDB alongside last-read page and user bookmarks.',
  },
  {
    category: 'Viewer',
    name: 'In-Document Search & Universal Full-Text Library Index',
    location: 'src/engine/pdfRenderer.ts + src/engine/storage.ts',
    status: 'Full',
    notes: 'Indexes extracted PDF text locally in IndexedDB with case/whole-word/regex matching.',
  },
  {
    category: 'Editor',
    name: 'Annotations (Highlight, Underline, Strikethrough, Pen, Shapes, Text Box, Sticky Notes, Stamps, Measure)',
    location: 'src/components/viewer/PdfWorkspaceViewer.tsx',
    status: 'Full',
    notes: 'Full command-pattern undo/redo, autosave recovery, and permanent bake into PDF bytes.',
  },
  {
    category: 'Editor',
    name: 'In-Place Content Editing, Watermarks, Headers/Footers, Page Numbers & Bates Numbering',
    location: 'src/engine/pdfOperations.ts',
    status: 'Best-effort',
    notes: 'Adds styled text/images/overlays and masks existing regions cleanly; embedded custom font subset replacement falls back to standard PDF fonts.',
  },
  {
    category: 'Forms',
    name: 'AcroForm Filling, Form Field Creator, Autofill Profile & JSON/CSV Data Export',
    location: 'src/components/tools/FormsPanel.tsx',
    status: 'Full',
    notes: 'Reads, fills, creates, flattens, and exports real interactive PDF AcroForm fields.',
  },
  {
    category: 'Sign',
    name: 'Signature Studio (Draw, Type, Image with Background Removal, Initials, Date, Apply All Pages)',
    location: 'src/components/tools/SignatureModal.tsx',
    status: 'Full',
    notes: 'Stored locally in IndexedDB with optional local certificate metadata stamp (best-effort PAdES representation in browser).',
  },
  {
    category: 'Organize',
    name: 'Page Grid (Reorder, Rotate, Delete, Duplicate, Insert Templates, Extract, Split, Merge, Reverse)',
    location: 'src/components/tools/OrganizePagesView.tsx',
    status: 'Full',
    notes: 'Operates on real PDF pages via pdf-lib with atomic working-copy saves.',
  },
  {
    category: 'Protect',
    name: 'True Redaction (Area, Search & Regex Patterns) + Residual Verification Pass + Document Sanitizer',
    location: 'src/components/tools/RedactView.tsx',
    status: 'Full',
    notes: 'Permanently destroys underlying text/pixels on redacted pages and verifies zero residual text via PDF.js.',
  },
  {
    category: 'Protect',
    name: 'Private Vault & App Lock (AES-256-GCM Web Crypto)',
    location: 'src/engine/crypto.ts',
    status: 'Full',
    notes: 'Encrypts vaulted PDFs at rest using native Web Crypto PBKDF2 + AES-256-GCM.',
  },
  {
    category: 'Compare',
    name: 'PDF Text Diff + Visual Pixel Overlay Diff + Export Comparison Report',
    location: 'src/components/tools/CompareView.tsx',
    status: 'Full',
    notes: 'Computes real LCS text diff and per-pixel canvas diff with side-by-side and slider modes.',
  },
  {
    category: 'Optimize',
    name: 'Compress PDF (Presets + Live Estimate), Flatten, Grayscale & Accessibility Audit',
    location: 'src/components/tools/OptimizeView.tsx',
    status: 'Full',
    notes: 'Downsamples and re-encodes pages at configurable DPI/JPEG quality with real before/after byte sizes.',
  },
  {
    category: 'Convert',
    name: 'Import (Images, Markdown, Text, CSV, HTML) to PDF & Export (PNG/JPG/WebP ZIP, Text, Markdown, HTML, CSV)',
    location: 'src/components/tools/ConvertView.tsx',
    status: 'Full',
    notes: 'Runs 100% locally in browser. Office DOCX/XLSX import offers best-effort text extraction or system print-to-PDF guidance.',
  },
  {
    category: 'Scanner',
    name: 'Custom Scanner Pipeline (Camera/Gallery/Samples, 4-Corner Homography, Illumination Division, 11 Filters, Sliders, Compare)',
    location: 'src/components/scanner/ScannerStudio.tsx + src/engine/imaging.ts',
    status: 'Full',
    notes: 'Non-destructive full-pixel DSP pipeline with live preview, white-point eyedropper, and bundled Quality Test Harness.',
  },
  {
    category: 'Scanner',
    name: 'On-Device OCR Layout Analysis & Smart Entity Extraction (Dates, Totals, Emails, Phones)',
    location: 'src/engine/ocrLayout.ts',
    status: 'Best-effort',
    notes: 'Offline layout block analyzer + smart regex extraction + editable text layer embedded as invisible PDF text (mode 3) for searchable PDFs.',
  },
  {
    category: 'Automation',
    name: 'Quick Action Recipes, Batch Operations & Document Templates',
    location: 'src/components/tools/AutomationView.tsx',
    status: 'Full',
    notes: 'Chain multi-step PDF workflows and generate ready-to-use PDF templates offline.',
  },
];
