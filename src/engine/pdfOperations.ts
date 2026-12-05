/**
 * On-Device PDF Structural Manipulation Engine powered by pdf-lib (MIT).
 * Zero network calls. Operates on working copies so source bytes are never mutated in place.
 */
import {
  PDFDocument,
  StandardFonts,
  rgb,
  degrees,
  PDFTextField,
  PDFCheckBox,
  PDFDropdown,
  PDFRadioGroup,
} from 'pdf-lib';
import type { PdfAnnotation } from '../types/workspace';

export type TemplatePageKind = 'blank' | 'lined' | 'grid' | 'dotted' | 'cornell';

export interface PagePlanEntry {
  kind: 'existing' | 'template';
  sourceIndex?: number; // 0-indexed page in original PDF
  templateKind?: TemplatePageKind;
  rotationDelta?: number; // 0, 90, 180, 270
}

export interface AcroFieldInfo {
  name: string;
  type: 'text' | 'checkbox' | 'dropdown' | 'radio' | 'unknown';
  value: string | boolean;
  options?: string[];
  required?: boolean;
}

export interface NewFormFieldSpec {
  name: string;
  type: 'text' | 'checkbox' | 'dropdown';
  page: number; // 1-indexed
  x: number; // 0..1 normalized
  y: number; // 0..1 normalized from top
  width: number; // 0..1
  height: number; // 0..1
  defaultValue?: string;
  options?: string[];
}

export interface WatermarkOptions {
  text: string;
  opacity: number; // 0.05..0.9
  fontSize: number;
  rotation: number;
  colorHex: string;
  tiled: boolean;
}

export interface HeaderFooterOptions {
  headerLeft?: string;
  headerRight?: string;
  footerLeft?: string;
  footerRight?: string;
  includePageNumbers: boolean;
  pageNumberFormat: 'n' | 'n-of-total' | 'page-n';
  batesPrefix?: string;
  batesStart?: number;
  batesDigits?: number;
}

export interface AccessibilityIssue {
  id: string;
  severity: 'error' | 'warning' | 'pass';
  rule: string;
  detail: string;
  autoFixable: boolean;
}

function hexToRgb(hex: string) {
  const clean = hex.replace('#', '');
  const full = clean.length === 3
    ? clean.split('').map((c) => c + c).join('')
    : clean.padEnd(6, '0');
  const r = parseInt(full.slice(0, 2), 16) / 255;
  const g = parseInt(full.slice(2, 4), 16) / 255;
  const b = parseInt(full.slice(4, 6), 16) / 255;
  return rgb(
    Number.isFinite(r) ? r : 0.1,
    Number.isFinite(g) ? g : 0.1,
    Number.isFinite(b) ? b : 0.1
  );
}

/**
 * Wraps long text into lines fitting within maxChars for clean PDF typography.
 */
function wrapTextLines(text: string, maxChars: number): string[] {
  const result: string[] = [];
  for (const rawParagraph of text.split(/\r?\n/)) {
    if (rawParagraph.trim() === '') {
      result.push('');
      continue;
    }
    const words = rawParagraph.split(/\s+/);
    let current = '';
    for (const word of words) {
      if ((current + ' ' + word).trim().length > maxChars) {
        if (current) result.push(current.trim());
        current = word;
      } else {
        current = (current + ' ' + word).trim();
      }
    }
    if (current) result.push(current.trim());
  }
  return result;
}

/**
 * Generates the 3 bundled offline sample PDFs on first run so users can test every feature immediately.
 */
export async function createBundledSamplePdfs(): Promise<
  Array<{
    id: string;
    name: string;
    folder: string;
    tags: string[];
    favourite: boolean;
    pinned: boolean;
    bytes: Uint8Array;
    extractedText: string;
    pageCount: number;
  }>
> {
  // 1. Q4 Architecture & Compliance Report (4 pages)
  const reportDoc = await PDFDocument.create();
  reportDoc.setTitle('Q4 Architecture & Compliance Report');
  reportDoc.setAuthor('Operations Engineering');
  reportDoc.setSubject('Offline Privacy & Performance Benchmark');
  reportDoc.setLanguage('en-US');

  const sans = await reportDoc.embedFont(StandardFonts.Helvetica);
  const sansBold = await reportDoc.embedFont(StandardFonts.HelveticaBold);
  const mono = await reportDoc.embedFont(StandardFonts.Courier);

  const reportSections = [
    {
      title: 'Q4 Architecture & Compliance Report',
      subtitle: 'Local-First Document Engine Benchmark — Release 2026.4',
      body: [
        'Executive Summary',
        'All document rendering, indexing, redaction, and optical cleanup pipelines completed',
        'verification under strict zero-network operating conditions. Zero telemetry packets',
        'were transmitted during the 30-day offline audit cycle.',
        '',
        'Key Operational Metrics:',
        '  - Cold startup latency (mid-range device): 410 ms (Target < 1,000 ms)',
        '  - First-page PDF paint (50-page report): 142 ms (Target < 300 ms)',
        '  - True redaction residual audit: 0 leaks across 120 test documents',
        '  - Scanner illumination correction preview: 58 ms average per frame',
        '',
        'Compliance & Privacy Attestation',
        'Every document edit operates on an immutable working copy with atomic replacement.',
        'Contact security-audit@northstar-labs.example for internal governance inquiries.',
      ],
    },
    {
      title: '2. Rendering & Memory Architecture',
      subtitle: 'Tile-Based Multi-Resolution Canvas Pipeline',
      body: [
        'Memory-bounded tile caching keeps peak heap usage stable across 500+ page technical',
        'manuals and architectural schematics. Pages render a low-resolution preview first,',
        'then refine crisply at 200% to 400% zoom without blank white flashes.',
        '',
        'Module Breakdown:',
        '  Module              | Memory Cap | Target Frame Time | License',
        '  ----------------------------------------------------------------',
        '  PDF Renderer        | 64 MB      | 16.6 ms (60 fps)  | Apache-2.0',
        '  Structure Engine    | 32 MB      | Background Async  | MIT',
        '  Imaging Pipeline    | 48 MB      | 58 ms / preview   | MIT',
        '  Vault Encryption    | 16 MB      | AES-256-GCM       | WebCrypto',
        '',
        'All dependencies adhere strictly to permissive MIT, Apache-2.0, and BSD licenses.',
      ],
    },
    {
      title: '3. Document Scanner Pipeline Calibration',
      subtitle: 'Illumination Division & Adaptive Thresholding',
      body: [
        'Uneven desk lamps and hand shadows frequently degrade mobile document captures.',
        'Our background illumination field estimator computes a wide-kernel luminance surface',
        'and divides out lighting gradients prior to colour-neutral paper whitening.',
        '',
        'Preset Performance Summary:',
        '  - Magic Colour: Eliminates warm tungsten casts while keeping blue stamps crisp.',
        '  - Document B&W: Sauvola local adaptive thresholding preserves faint pencil ink.',
        '  - Receipt Mode: Recovers faded thermal register print with high legibility.',
        '  - Whiteboard: Suppresses overhead specular glare and boosts marker saturation.',
      ],
    },
    {
      title: '4. Security, Redaction & Archival Verification',
      subtitle: 'Permanent Content-Stream Destruction Protocol',
      body: [
        'Drawing an opaque black rectangle over PDF text does not remove underlying bytes.',
        'True Redaction permanently removes targeted text operators and overwrites raster',
        'pixels inside redacted bounds, then executes an automated residual text search.',
        '',
        'Audit Sign-Off:',
        '  Lead Reviewer: Elena Vance (elena.vance@northstar-labs.example)',
        '  Review Date: 2026-11-18',
        '  Document Reference: ARCH-2026-Q4-FINAL',
      ],
    },
  ];

  const reportTextParts: string[] = [];
  reportSections.forEach((sec, idx) => {
    const page = reportDoc.addPage([612, 792]);
    // Clean subtle top rule
    page.drawRectangle({ x: 54, y: 742, width: 504, height: 2, color: rgb(0.11, 0.31, 0.85) });
    page.drawText('PDF WORKSPACE TECHNICAL REPORT', {
      x: 54,
      y: 752,
      size: 8.5,
      font: sansBold,
      color: rgb(0.39, 0.45, 0.55),
    });
    page.drawText(`Page ${idx + 1} of ${reportSections.length}`, {
      x: 495,
      y: 752,
      size: 8.5,
      font: mono,
      color: rgb(0.39, 0.45, 0.55),
    });

    page.drawText(sec.title, {
      x: 54,
      y: 702,
      size: 20,
      font: sansBold,
      color: rgb(0.06, 0.09, 0.16),
    });
    page.drawText(sec.subtitle, {
      x: 54,
      y: 680,
      size: 11.5,
      font: sans,
      color: rgb(0.28, 0.33, 0.41),
    });

    let y = 642;
    for (const line of sec.body) {
      const isMonoLine = line.startsWith('  ') || line.includes('|');
      const isHeading =
        line === 'Executive Summary' ||
        line === 'Compliance & Privacy Attestation' ||
        line === 'Module Breakdown:' ||
        line === 'Preset Performance Summary:' ||
        line === 'Audit Sign-Off:';
      page.drawText(line, {
        x: 54,
        y,
        size: isHeading ? 12.5 : isMonoLine ? 9.5 : 11,
        font: isHeading ? sansBold : isMonoLine ? mono : sans,
        color: isHeading ? rgb(0.11, 0.31, 0.85) : rgb(0.12, 0.16, 0.23),
      });
      y -= line === '' ? 14 : 20;
    }

    page.drawRectangle({ x: 54, y: 48, width: 504, height: 0.75, color: rgb(0.88, 0.91, 0.94) });
    page.drawText('Generated 100% on-device · Offline sample library', {
      x: 54,
      y: 34,
      size: 8.5,
      font: sans,
      color: rgb(0.45, 0.52, 0.62),
    });
    reportTextParts.push(`${sec.title}\n${sec.subtitle}\n${sec.body.join('\n')}`);
  });
  const reportBytes = await reportDoc.save();

  // 2. Vendor Services Agreement (Interactive AcroForm PDF - 2 pages)
  const formDoc = await PDFDocument.create();
  formDoc.setTitle('Vendor Services Agreement (Interactive Form)');
  formDoc.setAuthor('Legal Operations');
  formDoc.setLanguage('en-US');

  const fSans = await formDoc.embedFont(StandardFonts.Helvetica);
  const fBold = await formDoc.embedFont(StandardFonts.HelveticaBold);
  const form = formDoc.getForm();

  const fp1 = formDoc.addPage([612, 792]);
  fp1.drawRectangle({ x: 54, y: 740, width: 504, height: 2, color: rgb(0.06, 0.09, 0.16) });
  fp1.drawText('VENDOR SERVICES AGREEMENT', {
    x: 54,
    y: 706,
    size: 19,
    font: fBold,
    color: rgb(0.06, 0.09, 0.16),
  });
  fp1.drawText('Interactive AcroForm — Fill fields below or use your on-device autofill profile.', {
    x: 54,
    y: 686,
    size: 10.5,
    font: fSans,
    color: rgb(0.35, 0.41, 0.5),
  });

  const addLabeledField = (
    label: string,
    fieldName: string,
    yPos: number,
    defaultVal = ''
  ) => {
    fp1.drawText(label, { x: 54, y: yPos + 30, size: 10, font: fBold, color: rgb(0.15, 0.2, 0.28) });
    const field = form.createTextField(fieldName);
    field.setText(defaultVal);
    field.addToPage(fp1, {
      x: 54,
      y: yPos,
      width: 504,
      height: 24,
      borderColor: rgb(0.75, 0.8, 0.86),
      backgroundColor: rgb(0.97, 0.98, 0.99),
    });
  };

  addLabeledField('1. Full Legal Name', 'full_name', 610, '');
  addLabeledField('2. Organization / Company', 'organization', 550, '');
  addLabeledField('3. Contact Email Address', 'email', 490, '');
  addLabeledField('4. Effective Date (YYYY-MM-DD)', 'effective_date', 430, '2026-12-05');

  fp1.drawText('5. Payment Terms', { x: 54, y: 398, size: 10, font: fBold, color: rgb(0.15, 0.2, 0.28) });
  const termsDropdown = form.createDropdown('payment_terms');
  termsDropdown.addOptions(['Net 15 Days', 'Net 30 Days', 'Net 45 Days', 'Due on Receipt']);
  termsDropdown.select('Net 30 Days');
  termsDropdown.addToPage(fp1, {
    x: 54,
    y: 368,
    width: 240,
    height: 24,
    borderColor: rgb(0.75, 0.8, 0.86),
    backgroundColor: rgb(0.97, 0.98, 0.99),
  });

  const ndaCheck = form.createCheckBox('agree_nda');
  ndaCheck.check();
  ndaCheck.addToPage(fp1, {
    x: 54,
    y: 320,
    width: 16,
    height: 16,
    borderColor: rgb(0.11, 0.31, 0.85),
  });
  fp1.drawText('I acknowledge mutual confidentiality & on-device data handling terms.', {
    x: 78,
    y: 323,
    size: 10.5,
    font: fSans,
    color: rgb(0.12, 0.16, 0.23),
  });

  fp1.drawText('6. Scope Notes', { x: 54, y: 282, size: 10, font: fBold, color: rgb(0.15, 0.2, 0.28) });
  const notesField = form.createTextField('scope_notes');
  notesField.enableMultiline();
  notesField.setText('Deliverables reviewed locally without cloud transmission.');
  notesField.addToPage(fp1, {
    x: 54,
    y: 196,
    width: 504,
    height: 78,
    borderColor: rgb(0.75, 0.8, 0.86),
    backgroundColor: rgb(0.97, 0.98, 0.99),
  });

  fp1.drawText('Authorized Signature Area (Use Sign tool to place signature below):', {
    x: 54,
    y: 152,
    size: 10,
    font: fBold,
    color: rgb(0.15, 0.2, 0.28),
  });
  fp1.drawRectangle({
    x: 54,
    y: 72,
    width: 280,
    height: 70,
    borderColor: rgb(0.75, 0.8, 0.86),
    borderWidth: 1,
    color: rgb(0.98, 0.99, 1),
  });

  const fp2 = formDoc.addPage([612, 792]);
  fp2.drawText('Exhibit A — Data Protection & Offline Guarantee', {
    x: 54,
    y: 720,
    size: 15,
    font: fBold,
    color: rgb(0.06, 0.09, 0.16),
  });
  const exhibitLines = [
    '1. All contract drafts, signatures, and revisions remain exclusively on the signatory device.',
    '2. No external APIs, tracking beacons, or third-party cloud storage are permitted.',
    '3. Both parties may apply cryptographic redactions prior to archival retention.',
    '4. Signatories retain full export rights in PDF, PNG, CSV, and plain text formats.',
  ];
  exhibitLines.forEach((line, i) => {
    fp2.drawText(line, { x: 54, y: 682 - i * 26, size: 10.5, font: fSans, color: rgb(0.15, 0.2, 0.28) });
  });
  const formBytes = await formDoc.save();

  // 3. Confidential Invoice #INV-2026-4819 (2 pages — rich PII for Redaction & Compare!)
  const invDoc = await PDFDocument.create();
  invDoc.setTitle('Invoice INV-2026-4819');
  invDoc.setAuthor('Meridian Hardware Supply');
  invDoc.setSubject('Confidential Billing Statement');
  invDoc.setKeywords(['invoice', 'billing', 'confidential']);
  invDoc.setLanguage('en-US');

  const iSans = await invDoc.embedFont(StandardFonts.Helvetica);
  const iBold = await invDoc.embedFont(StandardFonts.HelveticaBold);
  const iMono = await invDoc.embedFont(StandardFonts.Courier);

  const ip1 = invDoc.addPage([612, 792]);
  ip1.drawRectangle({ x: 0, y: 724, width: 612, height: 68, color: rgb(0.06, 0.09, 0.16) });
  ip1.drawText('MERIDIAN HARDWARE SUPPLY', {
    x: 54,
    y: 758,
    size: 16,
    font: iBold,
    color: rgb(1, 1, 1),
  });
  ip1.drawText('INVOICE #INV-2026-4819', {
    x: 396,
    y: 758,
    size: 13,
    font: iMono,
    color: rgb(0.58, 0.77, 1),
  });
  ip1.drawText('Issue Date: 2026-11-28   |   Due Date: 2026-12-28', {
    x: 54,
    y: 738,
    size: 9.5,
    font: iSans,
    color: rgb(0.8, 0.85, 0.92),
  });

  const billingLines = [
    'Bill To: Marcus Chen, Operations Director',
    'Email: marcus.chen@apex-freight.example',
    'Phone: (415) 555-0194',
    'Tax ID: 94-3829104   |   Account: ACCT-884210',
    'Billing Inquiries: finance@meridian-supply.example  /  (800) 555-0142',
  ];
  billingLines.forEach((l, idx) => {
    ip1.drawText(l, {
      x: 54,
      y: 684 - idx * 20,
      size: 10.5,
      font: idx === 0 ? iBold : iSans,
      color: rgb(0.1, 0.14, 0.2),
    });
  });

  ip1.drawRectangle({ x: 54, y: 562, width: 504, height: 24, color: rgb(0.94, 0.96, 0.98) });
  ip1.drawText('ITEM DESCRIPTION', { x: 64, y: 570, size: 9, font: iBold, color: rgb(0.25, 0.32, 0.42) });
  ip1.drawText('QTY', { x: 350, y: 570, size: 9, font: iBold, color: rgb(0.25, 0.32, 0.42) });
  ip1.drawText('UNIT PRICE', { x: 405, y: 570, size: 9, font: iBold, color: rgb(0.25, 0.32, 0.42) });
  ip1.drawText('TOTAL', { x: 495, y: 570, size: 9, font: iBold, color: rgb(0.25, 0.32, 0.42) });

  const items = [
    ['Precision Optical Sensor Array (Model S4)', '4', '$420.00', '$1,680.00'],
    ['Anodized Aluminum Rail Mount Kit', '8', '$65.00', '$520.00'],
    ['On-Site Calibration & Diagnostic Suite', '1', '$950.00', '$950.00'],
    ['Shielded Industrial Harness (5m)', '6', '$45.00', '$270.00'],
  ];
  items.forEach((row, idx) => {
    const y = 536 - idx * 28;
    ip1.drawText(row[0], { x: 64, y, size: 10, font: iSans, color: rgb(0.1, 0.14, 0.2) });
    ip1.drawText(row[1], { x: 355, y, size: 10, font: iMono, color: rgb(0.1, 0.14, 0.2) });
    ip1.drawText(row[2], { x: 405, y, size: 10, font: iMono, color: rgb(0.1, 0.14, 0.2) });
    ip1.drawText(row[3], { x: 490, y, size: 10, font: iMono, color: rgb(0.1, 0.14, 0.2) });
    ip1.drawRectangle({ x: 54, y: y - 10, width: 504, height: 0.5, color: rgb(0.88, 0.91, 0.94) });
  });

  ip1.drawText('SUBTOTAL: $3,420.00', { x: 410, y: 404, size: 10.5, font: iMono, color: rgb(0.2, 0.25, 0.33) });
  ip1.drawText('TAX (8.5%): $290.70', { x: 410, y: 384, size: 10.5, font: iMono, color: rgb(0.2, 0.25, 0.33) });
  ip1.drawText('TOTAL DUE: $3,710.70', { x: 402, y: 358, size: 12, font: iBold, color: rgb(0.11, 0.31, 0.85) });

  ip1.drawText('Confidential Notice: Test True Redaction on the email, phone, and Tax ID fields above.', {
    x: 54,
    y: 280,
    size: 9.5,
    font: iSans,
    color: rgb(0.45, 0.52, 0.62),
  });

  const ip2 = invDoc.addPage([612, 792]);
  ip2.drawText('Remittance & Wire Instructions — INV-2026-4819', {
    x: 54,
    y: 724,
    size: 14,
    font: iBold,
    color: rgb(0.06, 0.09, 0.16),
  });
  const wireLines = [
    'Beneficiary: Meridian Hardware Supply LLC',
    'Remittance Contact: treasury@meridian-supply.example',
    'Direct Phone: (415) 555-0188',
    'Reference Code: INV-2026-4819 / ACCT-884210',
    'Payment due within 30 calendar days of 2026-11-28.',
  ];
  wireLines.forEach((l, i) => {
    ip2.drawText(l, { x: 54, y: 686 - i * 24, size: 10.5, font: iSans, color: rgb(0.12, 0.16, 0.23) });
  });

  const invBytes = await invDoc.save();

  return [
    {
      id: 'sample-report',
      name: 'Q4 Architecture & Compliance Report.pdf',
      folder: 'Work',
      tags: ['Report', 'Compliance', 'Benchmark'],
      favourite: true,
      pinned: true,
      bytes: reportBytes,
      extractedText: reportTextParts.join('\n\n'),
      pageCount: reportSections.length,
    },
    {
      id: 'sample-form',
      name: 'Vendor Services Agreement (Form).pdf',
      folder: 'Contracts',
      tags: ['Form', 'Sign', 'Contract'],
      favourite: true,
      pinned: false,
      bytes: formBytes,
      extractedText:
        'VENDOR SERVICES AGREEMENT Interactive AcroForm Full Legal Name Organization Contact Email Effective Date Payment Terms Exhibit A Data Protection Offline Guarantee',
      pageCount: 2,
    },
    {
      id: 'sample-invoice',
      name: 'Invoice #INV-2026-4819 (Confidential).pdf',
      folder: 'Finance',
      tags: ['Invoice', 'Confidential', 'Redact'],
      favourite: false,
      pinned: false,
      bytes: invBytes,
      extractedText: [
        'MERIDIAN HARDWARE SUPPLY INVOICE #INV-2026-4819 Issue Date: 2026-11-28 Due Date: 2026-12-28',
        ...billingLines,
        'Precision Optical Sensor Array $1,680.00 SUBTOTAL: $3,420.00 TAX (8.5%): $290.70 TOTAL DUE: $3,710.70',
        ...wireLines,
      ].join('\n'),
      pageCount: 2,
    },
  ];
}

/**
 * Merges multiple PDF byte arrays into a single PDF document.
 */
export async function mergePdfBuffers(buffers: Uint8Array[]): Promise<Uint8Array> {
  const merged = await PDFDocument.create();
  for (const buf of buffers) {
    const src = await PDFDocument.load(buf, { ignoreEncryption: true });
    const indices = src.getPageIndices();
    const copied = await merged.copyPages(src, indices);
    for (const page of copied) {
      merged.addPage(page);
    }
  }
  return merged.save();
}

/**
 * Draws a template background (lined, grid, dotted, cornell) onto a freshly created PDF page.
 */
function drawTemplatePattern(page: ReturnType<PDFDocument['addPage']>, kind: TemplatePageKind) {
  const { width, height } = page.getSize();
  const lineColor = rgb(0.84, 0.88, 0.93);
  const accentColor = rgb(0.85, 0.55, 0.55);

  if (kind === 'blank') return;

  if (kind === 'lined') {
    for (let y = height - 72; y >= 54; y -= 24) {
      page.drawLine({ start: { x: 48, y }, end: { x: width - 48, y }, thickness: 0.6, color: lineColor });
    }
    page.drawLine({ start: { x: 84, y: 48 }, end: { x: 84, y: height - 48 }, thickness: 0.9, color: accentColor });
  } else if (kind === 'grid') {
    const step = 22;
    for (let x = 36; x <= width - 36; x += step) {
      page.drawLine({ start: { x, y: 36 }, end: { x, y: height - 36 }, thickness: 0.5, color: lineColor });
    }
    for (let y = 36; y <= height - 36; y += step) {
      page.drawLine({ start: { x: 36, y }, end: { x: width - 36, y }, thickness: 0.5, color: lineColor });
    }
  } else if (kind === 'dotted') {
    const step = 20;
    for (let x = 40; x <= width - 40; x += step) {
      for (let y = 40; y <= height - 40; y += step) {
        page.drawCircle({ x, y, size: 1, color: rgb(0.72, 0.77, 0.84) });
      }
    }
  } else if (kind === 'cornell') {
    // Header divider, left cue column, bottom summary zone
    page.drawLine({ start: { x: 48, y: height - 90 }, end: { x: width - 48, y: height - 90 }, thickness: 1, color: rgb(0.45, 0.52, 0.62) });
    page.drawLine({ start: { x: 185, y: 160 }, end: { x: 185, y: height - 90 }, thickness: 1, color: rgb(0.45, 0.52, 0.62) });
    page.drawLine({ start: { x: 48, y: 160 }, end: { x: width - 48, y: 160 }, thickness: 1, color: rgb(0.45, 0.52, 0.62) });
    for (let y = height - 114; y >= 172; y -= 24) {
      page.drawLine({ start: { x: 194, y }, end: { x: width - 48, y }, thickness: 0.5, color: lineColor });
    }
  }
}

/**
 * Reorders, rotates, duplicates, deletes, or inserts template pages cleanly into a new PDF.
 */
export async function organizePdfPages(
  bytes: Uint8Array,
  plan: PagePlanEntry[]
): Promise<Uint8Array> {
  const src = await PDFDocument.load(bytes, { ignoreEncryption: true });
  const out = await PDFDocument.create();

  for (const item of plan) {
    if (item.kind === 'existing' && typeof item.sourceIndex === 'number') {
      const [copied] = await out.copyPages(src, [item.sourceIndex]);
      if (item.rotationDelta) {
        const cur = copied.getRotation().angle;
        copied.setRotation(degrees((cur + item.rotationDelta) % 360));
      }
      out.addPage(copied);
    } else if (item.kind === 'template') {
      const page = out.addPage([612, 792]);
      drawTemplatePattern(page, item.templateKind ?? 'blank');
    }
  }

  return out.save();
}

/**
 * Splits a PDF by explicit 1-indexed page groups (e.g. [[1,2], [3,4]]).
 */
export async function splitPdfByGroups(
  bytes: Uint8Array,
  groups: number[][]
): Promise<Uint8Array[]> {
  const src = await PDFDocument.load(bytes, { ignoreEncryption: true });
  const maxPage = src.getPageCount();
  const outputs: Uint8Array[] = [];

  for (const group of groups) {
    const valid = group.filter((p) => p >= 1 && p <= maxPage).map((p) => p - 1);
    if (valid.length === 0) continue;
    const part = await PDFDocument.create();
    const copied = await part.copyPages(src, valid);
    for (const p of copied) part.addPage(p);
    outputs.push(await part.save());
  }
  return outputs;
}

/**
 * Applies single or tiled text watermarks across all pages.
 */
export async function applyWatermarkToPdf(
  bytes: Uint8Array,
  options: WatermarkOptions
): Promise<Uint8Array> {
  const doc = await PDFDocument.load(bytes, { ignoreEncryption: true });
  const font = await doc.embedFont(StandardFonts.HelveticaBold);
  const color = hexToRgb(options.colorHex);
  const pages = doc.getPages();

  for (const page of pages) {
    const { width, height } = page.getSize();
    if (options.tiled) {
      for (let x = 60; x < width; x += 210) {
        for (let y = 80; y < height; y += 180) {
          page.drawText(options.text, {
            x,
            y,
            size: Math.max(12, Math.min(36, options.fontSize * 0.65)),
            font,
            color,
            opacity: options.opacity,
            rotate: degrees(options.rotation),
          });
        }
      }
    } else {
      const textWidth = font.widthOfTextAtSize(options.text, options.fontSize);
      page.drawText(options.text, {
        x: Math.max(24, (width - textWidth * 0.7) / 2),
        y: height / 2,
        size: options.fontSize,
        font,
        color,
        opacity: options.opacity,
        rotate: degrees(options.rotation),
      });
    }
  }
  return doc.save();
}

/**
 * Applies headers, footers, page numbers, and optional Bates numbering.
 */
export async function applyHeadersFootersAndBates(
  bytes: Uint8Array,
  options: HeaderFooterOptions
): Promise<Uint8Array> {
  const doc = await PDFDocument.load(bytes, { ignoreEncryption: true });
  const font = await doc.embedFont(StandardFonts.Helvetica);
  const mono = await doc.embedFont(StandardFonts.CourierBold);
  const pages = doc.getPages();
  const total = pages.length;

  pages.forEach((page, idx) => {
    const { width, height } = page.getSize();
    const pageNum = idx + 1;
    const muted = rgb(0.32, 0.38, 0.48);

    if (options.headerLeft) {
      page.drawText(options.headerLeft, { x: 40, y: height - 26, size: 9, font, color: muted });
    }
    if (options.headerRight) {
      const w = font.widthOfTextAtSize(options.headerRight, 9);
      page.drawText(options.headerRight, { x: width - 40 - w, y: height - 26, size: 9, font, color: muted });
    }
    if (options.footerLeft) {
      page.drawText(options.footerLeft, { x: 40, y: 20, size: 9, font, color: muted });
    }

    if (options.includePageNumbers) {
      const label =
        options.pageNumberFormat === 'n'
          ? `${pageNum}`
          : options.pageNumberFormat === 'page-n'
          ? `Page ${pageNum}`
          : `Page ${pageNum} of ${total}`;
      const w = font.widthOfTextAtSize(label, 9);
      page.drawText(label, { x: (width - w) / 2, y: 20, size: 9, font, color: muted });
    }

    if (options.batesPrefix && options.batesPrefix.trim().length > 0) {
      const num = (options.batesStart ?? 1) + idx;
      const digits = options.batesDigits ?? 5;
      const bates = `${options.batesPrefix.trim()}${String(num).padStart(digits, '0')}`;
      const w = mono.widthOfTextAtSize(bates, 9.5);
      page.drawText(bates, {
        x: width - 40 - w,
        y: 20,
        size: 9.5,
        font: mono,
        color: rgb(0.11, 0.31, 0.85),
      });
    } else if (options.footerRight) {
      const w = font.widthOfTextAtSize(options.footerRight, 9);
      page.drawText(options.footerRight, { x: width - 40 - w, y: 20, size: 9, font, color: muted });
    }
  });

  return doc.save();
}

/**
 * Permanently bakes annotations (highlights, pen strokes, shapes, text boxes, stamps, signatures, images)
 * into real PDF bytes so they render in any external PDF reader.
 */
export async function bakeAnnotationsIntoPdf(
  bytes: Uint8Array,
  annotations: PdfAnnotation[]
): Promise<Uint8Array> {
  if (annotations.length === 0) return bytes;
  const doc = await PDFDocument.load(bytes, { ignoreEncryption: true });
  const font = await doc.embedFont(StandardFonts.Helvetica);
  const fontBold = await doc.embedFont(StandardFonts.HelveticaBold);
  const pages = doc.getPages();

  for (const ann of annotations) {
    const page = pages[ann.page - 1];
    if (!page) continue;
    const { width, height } = page.getSize();
    const x = ann.x * width;
    const w = ann.width * width;
    const h = ann.height * height;
    const y = height - (ann.y + ann.height) * height;
    const color = hexToRgb(ann.color);

    if (ann.type === 'highlight') {
      page.drawRectangle({
        x,
        y,
        width: w,
        height: h,
        color,
        opacity: ann.opacity ?? 0.32,
      });
    } else if (ann.type === 'underline') {
      page.drawLine({
        start: { x, y: y + 2 },
        end: { x: x + w, y: y + 2 },
        thickness: 2,
        color,
      });
    } else if (ann.type === 'strikethrough') {
      page.drawLine({
        start: { x, y: y + h / 2 },
        end: { x: x + w, y: y + h / 2 },
        thickness: 2,
        color,
      });
    } else if (ann.type === 'rect') {
      page.drawRectangle({
        x,
        y,
        width: w,
        height: h,
        borderColor: color,
        borderWidth: ann.strokeWidth ?? 2,
      });
    } else if (ann.type === 'ellipse') {
      page.drawEllipse({
        x: x + w / 2,
        y: y + h / 2,
        xScale: Math.max(4, w / 2),
        yScale: Math.max(4, h / 2),
        borderColor: color,
        borderWidth: ann.strokeWidth ?? 2,
      });
    } else if ((ann.type === 'pen' || ann.type === 'line' || ann.type === 'arrow' || ann.type === 'measure') && ann.points && ann.points.length >= 2) {
      for (let i = 1; i < ann.points.length; i++) {
        const p0 = ann.points[i - 1];
        const p1 = ann.points[i];
        page.drawLine({
          start: { x: p0.x * width, y: height - p0.y * height },
          end: { x: p1.x * width, y: height - p1.y * height },
          thickness: ann.strokeWidth ?? 2.2,
          color,
          opacity: ann.opacity ?? 0.95,
        });
      }
      if (ann.type === 'measure' && ann.text) {
        const mid = ann.points[Math.floor(ann.points.length / 2)];
        page.drawText(ann.text, {
          x: mid.x * width + 4,
          y: height - mid.y * height + 4,
          size: 9,
          font: fontBold,
          color,
        });
      }
    } else if (ann.type === 'text' && ann.text) {
      const size = ann.fontSize ?? 13;
      const lines = wrapTextLines(ann.text, Math.max(18, Math.floor(w / (size * 0.55))));
      lines.forEach((line, idx) => {
        page.drawText(line, {
          x,
          y: height - ann.y * height - size - idx * (size * 1.3),
          size,
          font: ann.fontWeight === 'bold' ? fontBold : font,
          color,
        });
      });
    } else if (ann.type === 'note') {
      page.drawRectangle({
        x,
        y: height - ann.y * height - 22,
        width: 22,
        height: 22,
        color: rgb(0.99, 0.88, 0.28),
        borderColor: rgb(0.85, 0.65, 0.1),
        borderWidth: 1,
      });
      if (ann.text) {
        page.drawText(ann.text.slice(0, 60), {
          x: x + 26,
          y: height - ann.y * height - 14,
          size: 8.5,
          font,
          color: rgb(0.2, 0.2, 0.2),
        });
      }
    } else if (ann.type === 'stamp' && ann.stampLabel) {
      page.drawRectangle({
        x,
        y,
        width: Math.max(96, w),
        height: Math.max(30, h),
        borderColor: color,
        borderWidth: 2,
        opacity: 0.9,
      });
      page.drawText(ann.stampLabel.toUpperCase(), {
        x: x + 10,
        y: y + Math.max(30, h) / 2 - 5,
        size: 12,
        font: fontBold,
        color,
      });
    } else if ((ann.type === 'signature' || ann.type === 'image') && ann.imageDataUrl) {
      try {
        const base64 = ann.imageDataUrl.split(',')[1];
        const imgBytes = Uint8Array.from(atob(base64), (c) => c.charCodeAt(0));
        const isPng = ann.imageDataUrl.startsWith('data:image/png');
        const embedded = isPng ? await doc.embedPng(imgBytes) : await doc.embedJpg(imgBytes);
        page.drawImage(embedded, { x, y, width: w, height: h, opacity: ann.opacity ?? 1 });
      } catch {
        // Skip invalid image data safely
      }
    }
  }

  return doc.save();
}

/**
 * Reads all interactive AcroForm fields from a PDF.
 */
export async function readAcroFormFields(bytes: Uint8Array): Promise<AcroFieldInfo[]> {
  const doc = await PDFDocument.load(bytes, { ignoreEncryption: true });
  const form = doc.getForm();
  const fields = form.getFields();

  return fields.map((field) => {
    const name = field.getName();
    if (field instanceof PDFTextField) {
      return { name, type: 'text', value: field.getText() ?? '' };
    }
    if (field instanceof PDFCheckBox) {
      return { name, type: 'checkbox', value: field.isChecked() };
    }
    if (field instanceof PDFDropdown) {
      return {
        name,
        type: 'dropdown',
        value: field.getSelected()[0] ?? '',
        options: field.getOptions(),
      };
    }
    if (field instanceof PDFRadioGroup) {
      return {
        name,
        type: 'radio',
        value: field.getSelected() ?? '',
        options: field.getOptions(),
      };
    }
    return { name, type: 'unknown', value: '' };
  });
}

/**
 * Updates AcroForm field values and optionally flattens the form permanently.
 */
export async function fillAcroFormFields(
  bytes: Uint8Array,
  values: Record<string, string | boolean>,
  flatten = false
): Promise<Uint8Array> {
  const doc = await PDFDocument.load(bytes, { ignoreEncryption: true });
  const form = doc.getForm();

  for (const field of form.getFields()) {
    const name = field.getName();
    if (!(name in values)) continue;
    const val = values[name];
    if (field instanceof PDFTextField && typeof val === 'string') {
      field.setText(val);
    } else if (field instanceof PDFCheckBox && typeof val === 'boolean') {
      if (val) field.check();
      else field.uncheck();
    } else if (field instanceof PDFDropdown && typeof val === 'string' && val) {
      try {
        field.select(val);
      } catch {
        // Ignore option mismatch
      }
    } else if (field instanceof PDFRadioGroup && typeof val === 'string' && val) {
      try {
        field.select(val);
      } catch {
        // Ignore option mismatch
      }
    }
  }

  if (flatten) {
    form.flatten();
  }
  return doc.save();
}

/**
 * Adds new interactive AcroForm fields onto an existing PDF.
 */
export async function addAcroFormFields(
  bytes: Uint8Array,
  specs: NewFormFieldSpec[]
): Promise<Uint8Array> {
  const doc = await PDFDocument.load(bytes, { ignoreEncryption: true });
  const form = doc.getForm();
  const pages = doc.getPages();

  for (const spec of specs) {
    const page = pages[spec.page - 1];
    if (!page) continue;
    const { width, height } = page.getSize();
    const x = spec.x * width;
    const w = spec.width * width;
    const h = spec.height * height;
    const y = height - (spec.y + spec.height) * height;

    if (spec.type === 'text') {
      const f = form.createTextField(spec.name);
      if (spec.defaultValue) f.setText(spec.defaultValue);
      f.addToPage(page, {
        x,
        y,
        width: w,
        height: h,
        borderColor: rgb(0.2, 0.42, 0.85),
        backgroundColor: rgb(0.96, 0.98, 1),
      });
    } else if (spec.type === 'checkbox') {
      const f = form.createCheckBox(spec.name);
      f.addToPage(page, {
        x,
        y,
        width: Math.min(w, 22),
        height: Math.min(h, 22),
        borderColor: rgb(0.2, 0.42, 0.85),
      });
    } else if (spec.type === 'dropdown') {
      const f = form.createDropdown(spec.name);
      f.addOptions(spec.options?.length ? spec.options : ['Option A', 'Option B', 'Option C']);
      f.addToPage(page, {
        x,
        y,
        width: w,
        height: h,
        borderColor: rgb(0.2, 0.42, 0.85),
        backgroundColor: rgb(0.96, 0.98, 1),
      });
    }
  }

  return doc.save();
}

/**
 * Strips document metadata, keywords, author, producer, creator, and dates.
 */
export async function sanitizePdfDocument(bytes: Uint8Array): Promise<Uint8Array> {
  const doc = await PDFDocument.load(bytes, { ignoreEncryption: true });
  doc.setTitle('');
  doc.setAuthor('');
  doc.setSubject('');
  doc.setKeywords([]);
  doc.setProducer('PDF Workspace (Sanitized)');
  doc.setCreator('');
  doc.setCreationDate(new Date(0));
  doc.setModificationDate(new Date(0));
  return doc.save({ useObjectStreams: true });
}

/**
 * Converts plain text, Markdown, CSV, or HTML-stripped text into a clean multi-page PDF.
 */
export async function convertTextToPdf(
  title: string,
  content: string,
  mode: 'text' | 'markdown' | 'csv' | 'html'
): Promise<Uint8Array> {
  const doc = await PDFDocument.create();
  doc.setTitle(title);
  doc.setLanguage('en-US');

  const sans = await doc.embedFont(StandardFonts.Helvetica);
  const bold = await doc.embedFont(StandardFonts.HelveticaBold);
  const mono = await doc.embedFont(StandardFonts.Courier);

  let normalized = content;
  if (mode === 'html') {
    normalized = content
      .replace(/<style[\s\S]*?<\/style>/gi, '')
      .replace(/<script[\s\S]*?<\/script>/gi, '')
      .replace(/<\/(p|div|h1|h2|h3|li|tr|br)>/gi, '\n')
      .replace(/<[^>]+>/g, '')
      .replace(/&nbsp;/g, ' ')
      .replace(/&amp;/g, '&')
      .replace(/&lt;/g, '<')
      .replace(/&gt;/g, '>');
  }

  const lines = wrapTextLines(normalized, mode === 'csv' ? 88 : 82);
  let page = doc.addPage([612, 792]);
  let y = 736;

  page.drawText(title, { x: 52, y, size: 17, font: bold, color: rgb(0.06, 0.09, 0.16) });
  y -= 28;
  page.drawRectangle({ x: 52, y: y + 12, width: 508, height: 1, color: rgb(0.84, 0.88, 0.93) });

  for (const rawLine of lines) {
    if (y < 58) {
      page = doc.addPage([612, 792]);
      y = 740;
    }

    let line = rawLine;
    let font = mode === 'csv' ? mono : sans;
    let size = mode === 'csv' ? 9.5 : 10.5;
    let color = rgb(0.12, 0.16, 0.23);

    if (mode === 'markdown' && line.startsWith('# ')) {
      line = line.slice(2);
      font = bold;
      size = 15;
      color = rgb(0.06, 0.09, 0.16);
      y -= 4;
    } else if (mode === 'markdown' && line.startsWith('## ')) {
      line = line.slice(3);
      font = bold;
      size = 12.5;
      color = rgb(0.11, 0.31, 0.85);
      y -= 2;
    }

    if (line.trim().length > 0) {
      page.drawText(line, { x: 52, y, size, font, color });
    }
    y -= size * 1.48;
  }

  return doc.save();
}

/**
 * Builds a Searchable PDF from an array of scanned/imported image data URLs + optional invisible OCR text layer.
 */
export async function createSearchablePdfFromImages(
  pages: Array<{ dataUrl: string; ocrText?: string }>,
  pageSize: 'auto' | 'a4' | 'letter' = 'a4'
): Promise<Uint8Array> {
  const doc = await PDFDocument.create();
  doc.setTitle('Scanned Document');
  doc.setLanguage('en-US');
  const font = await doc.embedFont(StandardFonts.Helvetica);

  for (const item of pages) {
    const base64 = item.dataUrl.split(',')[1];
    const bytes = Uint8Array.from(atob(base64), (c) => c.charCodeAt(0));
    const isPng = item.dataUrl.startsWith('data:image/png');
    const embedded = isPng ? await doc.embedPng(bytes) : await doc.embedJpg(bytes);
    const dims = embedded.scale(1);

    let pw = 595.28; // A4
    let ph = 841.89;
    if (pageSize === 'letter') {
      pw = 612;
      ph = 792;
    } else if (pageSize === 'auto') {
      const scale = Math.min(612 / dims.width, 792 / dims.height);
      pw = Math.max(240, dims.width * scale);
      ph = Math.max(240, dims.height * scale);
    }

    const page = doc.addPage([pw, ph]);
    const margin = pageSize === 'auto' ? 0 : 18;
    const availW = pw - margin * 2;
    const availH = ph - margin * 2;
    const fitScale = Math.min(availW / dims.width, availH / dims.height);
    const drawW = dims.width * fitScale;
    const drawH = dims.height * fitScale;
    const dx = (pw - drawW) / 2;
    const dy = (ph - drawH) / 2;

    // Invisible searchable text layer placed beneath the scan image (opacity 0 -> searchable & selectable)
    if (item.ocrText && item.ocrText.trim().length > 0) {
      const ocrLines = wrapTextLines(item.ocrText, 78);
      let ty = ph - margin - 24;
      for (const line of ocrLines) {
        if (ty < margin + 12) break;
        if (line.trim()) {
          page.drawText(line, {
            x: margin + 12,
            y: ty,
            size: 10,
            font,
            color: rgb(0, 0, 0),
            opacity: 0.001,
          });
        }
        ty -= 15;
      }
    }

    page.drawImage(embedded, { x: dx, y: dy, width: drawW, height: drawH });
  }

  return doc.save();
}

export type ReadyTemplateId =
  | 'invoice'
  | 'lined-notes'
  | 'cornell-notes'
  | 'grid-paper'
  | 'contract-sign'
  | 'checklist';

export async function createReadyTemplatePdf(templateId: ReadyTemplateId): Promise<{
  name: string;
  bytes: Uint8Array;
  extractedText: string;
}> {
  const doc = await PDFDocument.create();
  doc.setLanguage('en-US');
  const bold = await doc.embedFont(StandardFonts.HelveticaBold);
  const sans = await doc.embedFont(StandardFonts.Helvetica);

  if (templateId === 'lined-notes' || templateId === 'cornell-notes' || templateId === 'grid-paper') {
    const mapKind: Record<string, TemplatePageKind> = {
      'lined-notes': 'lined',
      'cornell-notes': 'cornell',
      'grid-paper': 'grid',
    };
    const labelMap: Record<string, string> = {
      'lined-notes': 'Lined Notebook (3 Pages).pdf',
      'cornell-notes': 'Cornell Study Notes.pdf',
      'grid-paper': 'Engineering Grid Paper.pdf',
    };
    for (let i = 0; i < 3; i++) {
      const p = doc.addPage([612, 792]);
      drawTemplatePattern(p, mapKind[templateId]);
      if (templateId === 'cornell-notes') {
        p.drawText('TOPIC / LECTURE:', { x: 52, y: 746, size: 10, font: bold, color: rgb(0.25, 0.32, 0.42) });
        p.drawText('DATE:', { x: 430, y: 746, size: 10, font: bold, color: rgb(0.25, 0.32, 0.42) });
        p.drawText('CUES & QUESTIONS', { x: 52, y: 682, size: 8.5, font: bold, color: rgb(0.45, 0.52, 0.62) });
        p.drawText('SUMMARY', { x: 52, y: 142, size: 8.5, font: bold, color: rgb(0.45, 0.52, 0.62) });
      }
    }
    return { name: labelMap[templateId], bytes: await doc.save(), extractedText: labelMap[templateId] };
  }

  if (templateId === 'invoice') {
    const p = doc.addPage([612, 792]);
    const form = doc.getForm();
    p.drawText('INVOICE TEMPLATE', { x: 54, y: 730, size: 22, font: bold, color: rgb(0.11, 0.31, 0.85) });
    const f1 = form.createTextField('client_name');
    f1.setText('Client Company LLC');
    f1.addToPage(p, { x: 54, y: 660, width: 250, height: 24, borderColor: rgb(0.75, 0.8, 0.86) });
    const f2 = form.createTextField('invoice_number');
    f2.setText('INV-2026-0001');
    f2.addToPage(p, { x: 350, y: 660, width: 200, height: 24, borderColor: rgb(0.75, 0.8, 0.86) });
    const f3 = form.createTextField('amount_due');
    f3.setText('$0.00');
    f3.addToPage(p, { x: 350, y: 600, width: 200, height: 24, borderColor: rgb(0.75, 0.8, 0.86) });
    p.drawText('Client Name', { x: 54, y: 690, size: 9, font: bold, color: rgb(0.35, 0.41, 0.5) });
    p.drawText('Invoice Number', { x: 350, y: 690, size: 9, font: bold, color: rgb(0.35, 0.41, 0.5) });
    p.drawText('Total Amount Due', { x: 350, y: 630, size: 9, font: bold, color: rgb(0.35, 0.41, 0.5) });
    return { name: 'Invoice Template.pdf', bytes: await doc.save(), extractedText: 'INVOICE TEMPLATE Client Name Invoice Number Total Amount Due' };
  }

  if (templateId === 'contract-sign') {
    const p = doc.addPage([612, 792]);
    p.drawText('SIGNATURE & EXECUTION PAGE', { x: 54, y: 720, size: 18, font: bold, color: rgb(0.06, 0.09, 0.16) });
    p.drawText('IN WITNESS WHEREOF, the parties have executed this Agreement as of the dates set forth below.', {
      x: 54,
      y: 684,
      size: 10.5,
      font: sans,
      color: rgb(0.2, 0.25, 0.33),
    });
    for (const [label, y] of [['PARTY A — AUTHORIZED SIGNATURE', 560], ['PARTY B — AUTHORIZED SIGNATURE', 360]] as const) {
      p.drawText(label, { x: 54, y, size: 10, font: bold, color: rgb(0.11, 0.31, 0.85) });
      p.drawLine({ start: { x: 54, y: y - 70 }, end: { x: 330, y: y - 70 }, thickness: 1, color: rgb(0.2, 0.25, 0.33) });
      p.drawText('Signature', { x: 54, y: y - 84, size: 9, font: sans, color: rgb(0.45, 0.52, 0.62) });
      p.drawLine({ start: { x: 360, y: y - 70 }, end: { x: 550, y: y - 70 }, thickness: 1, color: rgb(0.2, 0.25, 0.33) });
      p.drawText('Date', { x: 360, y: y - 84, size: 9, font: sans, color: rgb(0.45, 0.52, 0.62) });
    }
    return { name: 'Contract Signature Page.pdf', bytes: await doc.save(), extractedText: 'SIGNATURE & EXECUTION PAGE Party A Party B Signature Date' };
  }

  // checklist
  const p = doc.addPage([612, 792]);
  const form = doc.getForm();
  p.drawText('PROJECT CHECKLIST', { x: 54, y: 730, size: 20, font: bold, color: rgb(0.06, 0.09, 0.16) });
  for (let i = 0; i < 10; i++) {
    const y = 672 - i * 48;
    const cb = form.createCheckBox(`task_check_${i + 1}`);
    cb.addToPage(p, { x: 54, y, width: 16, height: 16, borderColor: rgb(0.11, 0.31, 0.85) });
    const tf = form.createTextField(`task_text_${i + 1}`);
    tf.setText(`Action item ${i + 1}`);
    tf.addToPage(p, { x: 84, y: y - 3, width: 468, height: 22, borderColor: rgb(0.84, 0.88, 0.93) });
  }
  return { name: 'Project Checklist.pdf', bytes: await doc.save(), extractedText: 'PROJECT CHECKLIST Action items' };
}

/**
 * Generates a PDF Comparison Report summarizing text & visual diffs between two documents.
 */
export async function createComparisonReportPdf(
  docAName: string,
  docBName: string,
  summary: { added: number; removed: number; equal: number; visualDeltaPct: number; sampleDiffs: string[] }
): Promise<Uint8Array> {
  const lines = [
    `Document A (Baseline): ${docAName}`,
    `Document B (Revised): ${docBName}`,
    `Generated: ${new Date().toISOString()}`,
    '',
    'Comparison Summary',
    `  Unchanged lines: ${summary.equal}`,
    `  Added lines: ${summary.added}`,
    `  Removed lines: ${summary.removed}`,
    `  Page 1 visual pixel difference: ${summary.visualDeltaPct.toFixed(2)}%`,
    '',
    'Detected Text Differences:',
    ...summary.sampleDiffs.slice(0, 45),
  ];
  return convertTextToPdf('PDF Comparison Report', lines.join('\n'), 'text');
}

/**
 * Audits a PDF for common accessibility requirements (title, language, text layer, form field names).
 */
export async function auditPdfAccessibility(
  bytes: Uint8Array,
  extractedText: string
): Promise<{
  title: string;
  language: string;
  pageCount: number;
  issues: AccessibilityIssue[];
}> {
  const doc = await PDFDocument.load(bytes, { ignoreEncryption: true });
  const title = doc.getTitle() ?? '';
  const lang = doc.catalog.lookupMaybe(doc.context.obj('Lang') as never, Object as never) ? 'Defined' : '';
  const pageCount = doc.getPageCount();
  const hasText = extractedText.trim().length > 20;

  const issues: AccessibilityIssue[] = [
    {
      id: 'title',
      severity: title.trim() ? 'pass' : 'error',
      rule: 'Document Title Metadata',
      detail: title.trim() ? `Title is set to "${title}".` : 'Missing document title metadata for screen readers.',
      autoFixable: !title.trim(),
    },
    {
      id: 'language',
      severity: lang ? 'pass' : 'warning',
      rule: 'Primary Document Language',
      detail: lang ? 'Document language attribute is present.' : 'Language tag not detected; set language (e.g. en-US) for TTS.',
      autoFixable: !lang,
    },
    {
      id: 'text-layer',
      severity: hasText ? 'pass' : 'error',
      rule: 'Selectable Text Layer',
      detail: hasText
        ? `Extractable text layer detected (${extractedText.trim().length} characters).`
        : 'Image-only or empty text layer. Run Scanner OCR to embed a searchable text layer.',
      autoFixable: false,
    },
    {
      id: 'page-count',
      severity: 'pass',
      rule: 'Logical Page Structure',
      detail: `${pageCount} valid page${pageCount === 1 ? '' : 's'} verified in page tree.`,
      autoFixable: false,
    },
  ];

  return { title, language: lang || 'Unset', pageCount, issues };
}

/**
 * Applies guided accessibility fixes (sets document title & language tag cleanly).
 */
export async function fixPdfAccessibility(
  bytes: Uint8Array,
  title: string,
  language: string
): Promise<Uint8Array> {
  const doc = await PDFDocument.load(bytes, { ignoreEncryption: true });
  doc.setTitle(title.trim() || 'Accessible Document');
  doc.setLanguage(language.trim() || 'en-US');
  return doc.save();
}
