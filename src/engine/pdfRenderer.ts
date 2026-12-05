/**
 * Local PDF Rendering, Text Geometry Extraction, True Redaction, Compression, and Export Engine.
 * Powered by pdfjs-dist (Apache-2.0) with a Vite-bundled local worker (100% offline).
 */
import * as pdfjsLib from 'pdfjs-dist';
import pdfWorkerUrl from 'pdfjs-dist/build/pdf.worker.min.mjs?url';
import { PDFDocument } from 'pdf-lib';
import JSZip from 'jszip';

pdfjsLib.GlobalWorkerOptions.workerSrc = pdfWorkerUrl;

export interface ExtractedWordBox {
  page: number; // 1-indexed
  text: string;
  // Normalized 0..1 coordinates from top-left
  x: number;
  y: number;
  width: number;
  height: number;
}

export interface RedactionBox {
  page: number; // 1-indexed
  x: number; // 0..1
  y: number; // 0..1
  width: number; // 0..1
  height: number; // 0..1
  label?: string;
}

export interface PdfDocumentInspection {
  pageCount: number;
  extractedText: string;
  pageTexts: string[];
  words: ExtractedWordBox[];
  outline: Array<{ title: string; page: number }>;
  metadata: Record<string, string>;
}

/**
 * Loads a PDFDocumentProxy safely from a cloned Uint8Array (prevents detached ArrayBuffer errors).
 */
export async function loadPdfProxy(bytes: Uint8Array) {
  const copy = new Uint8Array(bytes.byteLength);
  copy.set(bytes);
  const loadingTask = pdfjsLib.getDocument({
    data: copy,
    useSystemFonts: true,
  });
  return loadingTask.promise;
}

export async function destroyPdfProxy(
  proxy: Awaited<ReturnType<typeof loadPdfProxy>> | null | undefined
): Promise<void> {
  if (!proxy) return;
  const p = proxy as unknown as { destroy?: () => Promise<void>; cleanup?: () => Promise<void> };
  if (typeof p.destroy === 'function') {
    await p.destroy();
  } else if (typeof p.cleanup === 'function') {
    await p.cleanup();
  }
}

/**
 * Renders a single 1-indexed PDF page onto an HTMLCanvasElement at the requested scale.
 */
export async function renderPdfPageToCanvas(
  pdfProxy: Awaited<ReturnType<typeof loadPdfProxy>>,
  pageNumber: number,
  canvas: HTMLCanvasElement,
  scale = 1.5
): Promise<{ width: number; height: number }> {
  const page = await pdfProxy.getPage(pageNumber);
  const dpr = Math.min(window.devicePixelRatio || 1, 2);
  const viewport = page.getViewport({ scale });
  const renderViewport = page.getViewport({ scale: scale * dpr });

  canvas.width = Math.max(1, Math.floor(renderViewport.width));
  canvas.height = Math.max(1, Math.floor(renderViewport.height));
  canvas.style.width = `${Math.floor(viewport.width)}px`;
  canvas.style.height = `${Math.floor(viewport.height)}px`;

  const ctx = canvas.getContext('2d');
  if (!ctx) throw new Error('Canvas 2D context unavailable');
  ctx.fillStyle = '#ffffff';
  ctx.fillRect(0, 0, canvas.width, canvas.height);

  await page.render({
    canvasContext: ctx,
    viewport: renderViewport,
    canvas,
  }).promise;

  return { width: Math.floor(viewport.width), height: Math.floor(viewport.height) };
}

/**
 * Generates a lightweight JPEG thumbnail data URL for a specific 1-indexed page.
 */
export async function renderPageThumbnail(
  bytes: Uint8Array,
  pageNumber = 1,
  targetWidth = 220
): Promise<string> {
  const pdf = await loadPdfProxy(bytes);
  try {
    const page = await pdf.getPage(Math.min(pageNumber, pdf.numPages));
    const base = page.getViewport({ scale: 1 });
    const scale = targetWidth / Math.max(1, base.width);
    const viewport = page.getViewport({ scale });

    const canvas = document.createElement('canvas');
    canvas.width = Math.max(1, Math.floor(viewport.width));
    canvas.height = Math.max(1, Math.floor(viewport.height));
    const ctx = canvas.getContext('2d');
    if (!ctx) return '';
    ctx.fillStyle = '#ffffff';
    ctx.fillRect(0, 0, canvas.width, canvas.height);
    await page.render({ canvasContext: ctx, viewport, canvas }).promise;
    return canvas.toDataURL('image/jpeg', 0.78);
  } finally {
    await destroyPdfProxy(pdf);
  }
}

/**
 * Extracts full text, per-page text, normalized word bounding boxes, outline, and metadata.
 */
export async function inspectPdfDocument(bytes: Uint8Array): Promise<PdfDocumentInspection> {
  const pdf = await loadPdfProxy(bytes);
  try {
    const pageCount = pdf.numPages;
    const pageTexts: string[] = [];
    const words: ExtractedWordBox[] = [];

    for (let p = 1; p <= pageCount; p++) {
      const page = await pdf.getPage(p);
      const viewport = page.getViewport({ scale: 1 });
      const textContent = await page.getTextContent();
      const lineParts: string[] = [];

      for (const item of textContent.items) {
        if (!('str' in item) || !item.str.trim()) continue;
        lineParts.push(item.str);

        const tx = item.transform;
        const fontHeight = Math.hypot(tx[2], tx[3]) || item.height || 12;
        const x = tx[4];
        const yFromBottom = tx[5];
        const yFromTop = viewport.height - yFromBottom - fontHeight;
        const w = item.width || item.str.length * fontHeight * 0.55;

        words.push({
          page: p,
          text: item.str,
          x: Math.max(0, Math.min(1, x / viewport.width)),
          y: Math.max(0, Math.min(1, yFromTop / viewport.height)),
          width: Math.max(0.01, Math.min(1, w / viewport.width)),
          height: Math.max(0.012, Math.min(1, (fontHeight * 1.25) / viewport.height)),
        });
      }

      pageTexts.push(lineParts.join(' '));
    }

    const outline: Array<{ title: string; page: number }> = [];
    try {
      const rawOutline = await pdf.getOutline();
      if (rawOutline) {
        for (const entry of rawOutline) {
          let pageNum = 1;
          if (Array.isArray(entry.dest)) {
            const idx = await pdf.getPageIndex(entry.dest[0]).catch(() => 0);
            pageNum = idx + 1;
          }
          outline.push({ title: entry.title, page: pageNum });
        }
      }
    } catch {
      // Outline optional
    }

    const meta: Record<string, string> = {};
    try {
      const m = await pdf.getMetadata();
      const info = (m.info ?? {}) as Record<string, unknown>;
      for (const k of ['Title', 'Author', 'Subject', 'Creator', 'Producer', 'PDFFormatVersion']) {
        if (info[k]) meta[k] = String(info[k]);
      }
    } catch {
      // Metadata optional
    }

    return {
      pageCount,
      extractedText: pageTexts.join('\n\n'),
      pageTexts,
      words,
      outline,
      metadata: meta,
    };
  } finally {
    await destroyPdfProxy(pdf);
  }
}

/**
 * TRUE REDACTION + VERIFICATION PASS
 * Permanently destroys underlying text operators, vectors, and pixel data on redacted pages by
 * rasterizing affected pages with solid opaque redaction blocks burned into the image buffer,
 * stripping metadata if requested, and immediately running a PDF.js residual text audit.
 */
export async function applyTrueRedaction(
  bytes: Uint8Array,
  redactions: RedactionBox[],
  targetTerms: string[],
  sanitizeMetadata = true
): Promise<{
  redactedBytes: Uint8Array;
  residualCount: number;
  residualTerms: string[];
  pagesRasterized: number;
}> {
  const srcProxy = await loadPdfProxy(bytes);
  const srcLib = await PDFDocument.load(bytes, { ignoreEncryption: true });
  const outDoc = await PDFDocument.create();

  const affectedPages = new Set(redactions.map((r) => r.page));

  try {
    for (let p = 1; p <= srcProxy.numPages; p++) {
      if (!affectedPages.has(p)) {
        const [copied] = await outDoc.copyPages(srcLib, [p - 1]);
        outDoc.addPage(copied);
        continue;
      }

      // Render affected page at crisp 2.2x DPI to canvas
      const page = await srcProxy.getPage(p);
      const baseViewport = page.getViewport({ scale: 1 });
      const renderScale = 2.2;
      const viewport = page.getViewport({ scale: renderScale });

      const canvas = document.createElement('canvas');
      canvas.width = Math.floor(viewport.width);
      canvas.height = Math.floor(viewport.height);
      const ctx = canvas.getContext('2d');
      if (!ctx) throw new Error('Canvas unavailable during redaction');

      ctx.fillStyle = '#ffffff';
      ctx.fillRect(0, 0, canvas.width, canvas.height);
      await page.render({ canvasContext: ctx, viewport, canvas }).promise;

      // Permanently overwrite pixel data inside every redaction region on this page
      const pageBoxes = redactions.filter((r) => r.page === p);
      for (const box of pageBoxes) {
        const padX = Math.max(4, canvas.width * 0.005);
        const padY = Math.max(3, canvas.height * 0.004);
        const rx = Math.max(0, Math.floor(box.x * canvas.width - padX));
        const ry = Math.max(0, Math.floor(box.y * canvas.height - padY));
        const rw = Math.min(canvas.width - rx, Math.ceil(box.width * canvas.width + padX * 2));
        const rh = Math.min(canvas.height - ry, Math.ceil(box.height * canvas.height + padY * 2));
        ctx.fillStyle = '#000000';
        ctx.fillRect(rx, ry, rw, rh);
      }

      // Embed destroyed-pixel image into a clean PDF page (zero underlying text stream remains!)
      const jpgDataUrl = canvas.toDataURL('image/jpeg', 0.92);
      const base64 = jpgDataUrl.split(',')[1];
      const imgBytes = Uint8Array.from(atob(base64), (c) => c.charCodeAt(0));
      const embedded = await outDoc.embedJpg(imgBytes);
      const newPage = outDoc.addPage([baseViewport.width, baseViewport.height]);
      newPage.drawImage(embedded, {
        x: 0,
        y: 0,
        width: baseViewport.width,
        height: baseViewport.height,
      });
    }
  } finally {
    await destroyPdfProxy(srcProxy);
  }

  if (sanitizeMetadata) {
    outDoc.setTitle('');
    outDoc.setAuthor('');
    outDoc.setSubject('');
    outDoc.setKeywords([]);
    outDoc.setCreator('');
    outDoc.setProducer('PDF Workspace (Redacted & Sanitized)');
    outDoc.setCreationDate(new Date(0));
    outDoc.setModificationDate(new Date(0));
  }

  const redactedBytes = await outDoc.save({ useObjectStreams: true });

  // Automatic verification pass: inspect output bytes with PDF.js for any residual target terms
  const verified = await inspectPdfDocument(redactedBytes);
  const fullLower = verified.extractedText.toLowerCase();
  const residualTerms = targetTerms.filter(
    (term) => term.trim().length > 0 && fullLower.includes(term.trim().toLowerCase())
  );

  return {
    redactedBytes,
    residualCount: residualTerms.length,
    residualTerms,
    pagesRasterized: affectedPages.size,
  };
}

export type CompressionPreset = 'maximum' | 'balanced' | 'small' | 'tiny';

/**
 * Compresses a PDF by downsampling and re-encoding pages at controlled scale & JPEG quality,
 * with optional grayscale conversion. Returns real before/after byte sizes.
 */
export async function compressPdfBytes(
  bytes: Uint8Array,
  preset: CompressionPreset,
  grayscale = false
): Promise<{ bytes: Uint8Array; originalSize: number; compressedSize: number }> {
  const originalSize = bytes.byteLength;
  const config: Record<CompressionPreset, { scale: number; quality: number }> = {
    maximum: { scale: 1.8, quality: 0.88 },
    balanced: { scale: 1.35, quality: 0.72 },
    small: { scale: 1.0, quality: 0.56 },
    tiny: { scale: 0.78, quality: 0.42 },
  };
  const { scale, quality } = config[preset];

  const proxy = await loadPdfProxy(bytes);
  const outDoc = await PDFDocument.create();

  try {
    for (let p = 1; p <= proxy.numPages; p++) {
      const page = await proxy.getPage(p);
      const base = page.getViewport({ scale: 1 });
      const vp = page.getViewport({ scale });
      const canvas = document.createElement('canvas');
      canvas.width = Math.max(1, Math.floor(vp.width));
      canvas.height = Math.max(1, Math.floor(vp.height));
      const ctx = canvas.getContext('2d');
      if (!ctx) continue;

      ctx.fillStyle = '#ffffff';
      ctx.fillRect(0, 0, canvas.width, canvas.height);
      await page.render({ canvasContext: ctx, viewport: vp, canvas }).promise;

      if (grayscale) {
        const imgData = ctx.getImageData(0, 0, canvas.width, canvas.height);
        const d = imgData.data;
        for (let i = 0; i < d.length; i += 4) {
          const g = Math.round(0.299 * d[i] + 0.587 * d[i + 1] + 0.114 * d[i + 2]);
          d[i] = d[i + 1] = d[i + 2] = g;
        }
        ctx.putImageData(imgData, 0, 0);
      }

      const jpg = canvas.toDataURL('image/jpeg', quality);
      const raw = Uint8Array.from(atob(jpg.split(',')[1]), (c) => c.charCodeAt(0));
      const embedded = await outDoc.embedJpg(raw);
      const outPage = outDoc.addPage([base.width, base.height]);
      outPage.drawImage(embedded, { x: 0, y: 0, width: base.width, height: base.height });
    }
  } finally {
    await destroyPdfProxy(proxy);
  }

  const outBytes = await outDoc.save({ useObjectStreams: true });
  return {
    bytes: outBytes,
    originalSize,
    compressedSize: outBytes.byteLength,
  };
}

/**
 * Exports all pages of a PDF as PNG, JPG, or WebP bundled in a ZIP archive (or single image if 1 page).
 */
export async function exportPdfToImagesArchive(
  bytes: Uint8Array,
  format: 'png' | 'jpeg' | 'webp',
  scale = 1.6,
  baseName = 'document'
): Promise<{ blob: Blob; filename: string }> {
  const proxy = await loadPdfProxy(bytes);
  const mime = format === 'png' ? 'image/png' : format === 'webp' ? 'image/webp' : 'image/jpeg';
  const ext = format === 'jpeg' ? 'jpg' : format;

  try {
    if (proxy.numPages === 1) {
      const page = await proxy.getPage(1);
      const vp = page.getViewport({ scale });
      const canvas = document.createElement('canvas');
      canvas.width = Math.floor(vp.width);
      canvas.height = Math.floor(vp.height);
      const ctx = canvas.getContext('2d')!;
      ctx.fillStyle = '#ffffff';
      ctx.fillRect(0, 0, canvas.width, canvas.height);
      await page.render({ canvasContext: ctx, viewport: vp, canvas }).promise;
      const blob = await new Promise<Blob>((resolve) =>
        canvas.toBlob((b) => resolve(b ?? new Blob()), mime, 0.9)
      );
      return { blob, filename: `${baseName.replace(/\.pdf$/i, '')}_page1.${ext}` };
    }

    const zip = new JSZip();
    for (let p = 1; p <= proxy.numPages; p++) {
      const page = await proxy.getPage(p);
      const vp = page.getViewport({ scale });
      const canvas = document.createElement('canvas');
      canvas.width = Math.floor(vp.width);
      canvas.height = Math.floor(vp.height);
      const ctx = canvas.getContext('2d')!;
      ctx.fillStyle = '#ffffff';
      ctx.fillRect(0, 0, canvas.width, canvas.height);
      await page.render({ canvasContext: ctx, viewport: vp, canvas }).promise;
      const dataUrl = canvas.toDataURL(mime, 0.9);
      zip.file(`page_${String(p).padStart(3, '0')}.${ext}`, dataUrl.split(',')[1], { base64: true });
    }

    const zipBlob = await zip.generateAsync({ type: 'blob' });
    return { blob: zipBlob, filename: `${baseName.replace(/\.pdf$/i, '')}_pages.zip` };
  } finally {
    await destroyPdfProxy(proxy);
  }
}

/**
 * Renders a PDF page into raw RGBA pixels at fixed dimensions for pixel-level Visual Diff in Compare.
 */
export async function renderPageToRgba(
  bytes: Uint8Array,
  pageNumber: number,
  targetWidth = 520,
  targetHeight = 680
): Promise<{ rgba: Uint8ClampedArray; dataUrl: string }> {
  const proxy = await loadPdfProxy(bytes);
  try {
    const clampedPage = Math.max(1, Math.min(pageNumber, proxy.numPages));
    const page = await proxy.getPage(clampedPage);
    const base = page.getViewport({ scale: 1 });
    const scale = Math.min(targetWidth / base.width, targetHeight / base.height);
    const vp = page.getViewport({ scale });

    const canvas = document.createElement('canvas');
    canvas.width = targetWidth;
    canvas.height = targetHeight;
    const ctx = canvas.getContext('2d')!;
    ctx.fillStyle = '#ffffff';
    ctx.fillRect(0, 0, targetWidth, targetHeight);
    await page.render({ canvasContext: ctx, viewport: vp, canvas }).promise;

    const imgData = ctx.getImageData(0, 0, targetWidth, targetHeight);
    return { rgba: imgData.data, dataUrl: canvas.toDataURL('image/png') };
  } finally {
    await destroyPdfProxy(proxy);
  }
}
