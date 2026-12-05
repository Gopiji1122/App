import { useEffect, useState } from 'react';
import {
  Accessibility,
  ArrowDownToLine,
  ArrowLeft,
  ArrowUpFromLine,
  CheckCircle2,
  FilePlus2,
  Hash,
  Minimize2,
  Play,
  Plus,
  Stamp,
  Trash2,
  Workflow,
} from 'lucide-react';
import type { PdfDocumentMeta, QuickRecipe, ToolId } from '../../types/workspace';
import {
  applyHeadersFootersAndBates,
  applyWatermarkToPdf,
  auditPdfAccessibility,
  convertTextToPdf,
  createReadyTemplatePdf,
  createSearchablePdfFromImages,
  fixPdfAccessibility,
  sanitizePdfDocument,
  type AccessibilityIssue,
  type ReadyTemplateId,
} from '../../engine/pdfOperations';
import {
  compressPdfBytes,
  exportPdfToImagesArchive,
  inspectPdfDocument,
  type CompressionPreset,
} from '../../engine/pdfRenderer';
import { downloadBlob, formatBytes } from '../../engine/storage';

interface OptimizeConvertAutomationViewProps {
  toolId: Exclude<ToolId, 'organize' | 'merge' | 'split' | 'redact' | 'protect' | 'compare' | 'quality-harness'>;
  documents: PdfDocumentMeta[];
  recipes: QuickRecipe[];
  initialDocId?: string;
  getBytes: (id: string) => Promise<Uint8Array | null>;
  onSavePdf: (
    targetDocId: string | null,
    name: string,
    bytes: Uint8Array,
    openAfter?: boolean
  ) => Promise<void>;
  onSaveRecipe: (recipe: QuickRecipe) => void;
  onDeleteRecipe: (id: string) => void;
  onBack: () => void;
  onToast: (msg: string) => void;
}

export function OptimizeConvertAutomationView({
  toolId,
  documents,
  recipes,
  initialDocId,
  getBytes,
  onSavePdf,
  onSaveRecipe,
  onDeleteRecipe,
  onBack,
  onToast,
}: OptimizeConvertAutomationViewProps) {
  const available = documents.filter((d) => !d.inVault);
  const [selectedDocId, setSelectedDocId] = useState(initialDocId || available[0]?.id || '');
  const [busy, setBusy] = useState(false);

  // Compress state
  const [compPreset, setCompPreset] = useState<CompressionPreset>('balanced');
  const [compGrayscale, setCompGrayscale] = useState(false);
  const [compResult, setCompResult] = useState<{ before: number; after: number } | null>(null);

  // Watermark state
  const [wmText, setWmText] = useState('CONFIDENTIAL');
  const [wmOpacity, setWmOpacity] = useState(0.24);
  const [wmRotation, setWmRotation] = useState(35);
  const [wmTiled, setWmTiled] = useState(true);
  const [wmColor, setWmColor] = useState('#1d4ed8');

  // Headers / Footers / Bates state
  const [headerLeft, setHeaderLeft] = useState('');
  const [footerLeft, setFooterLeft] = useState('Confidential — Offline Copy');
  const [includePageNums, setIncludePageNums] = useState(true);
  const [batesPrefix, setBatesPrefix] = useState('DOC-');
  const [batesStart, setBatesStart] = useState(1);

  // Convert-In state
  const [convInMode, setConvInMode] = useState<'markdown' | 'text' | 'csv' | 'html' | 'images'>('markdown');
  const [convTitle, setConvTitle] = useState('Offline Engineering Notes');
  const [convContent, setConvContent] = useState(
    '# Offline Architecture Spec\n\n## Core Principles\n- Zero server calls or cloud uploads.\n- Deterministic local PDF rendering.\n- Permissive open-source libraries only.'
  );
  const [convImages, setConvImages] = useState<string[]>([]);

  // Convert-Out state
  const [exportFormat, setExportFormat] = useState<'png' | 'jpeg' | 'webp' | 'txt' | 'md' | 'html' | 'csv'>('png');
  const [exportScale, setExportScale] = useState(1.6);

  // Accessibility state
  const [a11yIssues, setA11yIssues] = useState<AccessibilityIssue[]>([]);
  const [a11yTitle, setA11yTitle] = useState('');
  const [a11yLang, setA11yLang] = useState('en-US');

  // Recipe builder state
  const [newRecipeName, setNewRecipeName] = useState('');
  const [newRecipeSteps, setNewRecipeSteps] = useState<QuickRecipe['steps']>(['sanitize', 'page-numbers']);

  useEffect(() => {
    if (toolId !== 'accessibility' || !selectedDocId) return;
    (async () => {
      const bytes = await getBytes(selectedDocId);
      const meta = available.find((d) => d.id === selectedDocId);
      if (!bytes || !meta) return;
      const audit = await auditPdfAccessibility(bytes, meta.extractedText);
      setA11yIssues(audit.issues);
      setA11yTitle(audit.title || meta.name.replace(/\.pdf$/i, ''));
    })();
  }, [toolId, selectedDocId]);

  const titles: Record<typeof toolId, string> = {
    compress: 'Compress & Optimize PDF',
    watermark: 'Watermark PDF',
    'page-numbers': 'Headers, Footers & Bates Numbering',
    'convert-in': 'Create / Convert to PDF (On-Device)',
    'convert-out': 'Export from PDF (On-Device)',
    templates: 'Document Templates',
    recipes: 'Quick Action Recipes',
    accessibility: 'Accessibility Checker & Guided Fixer',
  };

  const needsDocPicker =
    toolId === 'compress' ||
    toolId === 'watermark' ||
    toolId === 'page-numbers' ||
    toolId === 'convert-out' ||
    toolId === 'recipes' ||
    toolId === 'accessibility';

  return (
    <div className="max-w-5xl mx-auto px-4 sm:px-6 lg:px-8 py-6 space-y-6">
      <div className="flex items-center gap-3">
        <button
          type="button"
          onClick={onBack}
          aria-label="Back"
          className="p-2 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] min-w-[40px] min-h-[40px] flex items-center justify-center"
        >
          <ArrowLeft className="w-4 h-4" />
        </button>
        <div>
          <h1 className="font-display text-2xl font-bold tracking-tight">{titles[toolId]}</h1>
          <p className="text-xs text-[var(--ink-secondary)] mt-0.5">
            Runs completely offline on your device. Original files stay untouched.
          </p>
        </div>
      </div>

      {needsDocPicker && (
        <div className="p-4 rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] flex flex-wrap items-center gap-3">
          <label htmlFor="tool-doc-picker" className="text-xs font-semibold text-[var(--ink-secondary)]">
            Target Document:
          </label>
          <select
            id="tool-doc-picker"
            value={selectedDocId}
            onChange={(e) => {
              setSelectedDocId(e.target.value);
              setCompResult(null);
            }}
            className="h-10 px-3 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-sm"
          >
            {available.map((d) => (
              <option key={d.id} value={d.id}>
                {d.name} ({d.pageCount}p · {formatBytes(d.sizeBytes)})
              </option>
            ))}
          </select>
        </div>
      )}

      {/* COMPRESS */}
      {toolId === 'compress' && (
        <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-6 space-y-5">
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
            {(
              [
                { id: 'maximum', label: 'Maximum Quality', sub: '1.8x DPI · 88% JPEG' },
                { id: 'balanced', label: 'Balanced', sub: '1.35x DPI · 72% JPEG' },
                { id: 'small', label: 'Small File', sub: '1.0x DPI · 56% JPEG' },
                { id: 'tiny', label: 'Tiny Archive', sub: '0.78x DPI · 42% JPEG' },
              ] as const
            ).map((p) => (
              <button
                key={p.id}
                type="button"
                onClick={() => setCompPreset(p.id)}
                className={`p-3.5 rounded-xl border text-left ${
                  compPreset === p.id
                    ? 'border-[var(--accent)] bg-[var(--accent-soft)]'
                    : 'border-[var(--border-hairline)]'
                }`}
              >
                <div className="text-sm font-semibold">{p.label}</div>
                <div className="text-[11px] font-mono text-[var(--ink-muted)] mt-1">{p.sub}</div>
              </button>
            ))}
          </div>

          <label className="inline-flex items-center gap-2 text-xs cursor-pointer">
            <input
              type="checkbox"
              checked={compGrayscale}
              onChange={(e) => setCompGrayscale(e.target.checked)}
              className="accent-[var(--accent)]"
            />
            Convert pages to grayscale for smaller file size
          </label>

          {compResult && (
            <div className="p-4 rounded-xl bg-[var(--accent-soft)] text-xs font-mono tabular-nums">
              Original: {formatBytes(compResult.before)} → Output: {formatBytes(compResult.after)}
            </div>
          )}

          <button
            type="button"
            disabled={busy || !selectedDocId}
            onClick={async () => {
              setBusy(true);
              try {
                const bytes = await getBytes(selectedDocId);
                const meta = available.find((d) => d.id === selectedDocId);
                if (!bytes || !meta) return;
                const res = await compressPdfBytes(bytes, compPreset, compGrayscale);
                setCompResult({ before: res.originalSize, after: res.compressedSize });
                await onSavePdf(
                  null,
                  `${meta.name.replace(/\.pdf$/i, '')} (${compPreset}).pdf`,
                  res.bytes,
                  false
                );
                onToast(`Saved compressed PDF (${formatBytes(res.compressedSize)}).`);
              } finally {
                setBusy(false);
              }
            }}
            className="inline-flex items-center gap-2 px-5 py-2.5 rounded-xl bg-[var(--accent)] text-[var(--accent-ink)] text-sm font-semibold min-h-[44px]"
          >
            <Minimize2 className="w-4 h-4" />
            {busy ? 'Compressing…' : 'Compress & Save Copy'}
          </button>
        </div>
      )}

      {/* WATERMARK */}
      {toolId === 'watermark' && (
        <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-6 space-y-4 max-w-xl">
          <div className="space-y-1.5">
            <label htmlFor="wm-text" className="text-xs font-semibold text-[var(--ink-secondary)]">
              Watermark Text
            </label>
            <input
              id="wm-text"
              type="text"
              value={wmText}
              onChange={(e) => setWmText(e.target.value)}
              className="w-full h-10 px-3 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-sm"
            />
          </div>
          <div className="grid grid-cols-2 gap-4 text-xs">
            <label className="space-y-1">
              <span>Opacity ({Math.round(wmOpacity * 100)}%)</span>
              <input
                type="range"
                min={0.08}
                max={0.7}
                step={0.02}
                value={wmOpacity}
                onChange={(e) => setWmOpacity(Number(e.target.value))}
                className="w-full accent-[var(--accent)]"
              />
            </label>
            <label className="space-y-1">
              <span>Rotation ({wmRotation}°)</span>
              <input
                type="range"
                min={-60}
                max={60}
                value={wmRotation}
                onChange={(e) => setWmRotation(Number(e.target.value))}
                className="w-full accent-[var(--accent)]"
              />
            </label>
          </div>
          <div className="flex items-center justify-between text-xs">
            <label className="inline-flex items-center gap-2 cursor-pointer">
              <input
                type="checkbox"
                checked={wmTiled}
                onChange={(e) => setWmTiled(e.target.checked)}
                className="accent-[var(--accent)]"
              />
              Tiled diagonal pattern across page
            </label>
            <label className="inline-flex items-center gap-2">
              Colour
              <input
                type="color"
                value={wmColor}
                onChange={(e) => setWmColor(e.target.value)}
                className="w-8 h-7 rounded cursor-pointer"
              />
            </label>
          </div>
          <button
            type="button"
            disabled={busy || !wmText.trim()}
            onClick={async () => {
              setBusy(true);
              try {
                const bytes = await getBytes(selectedDocId);
                const meta = available.find((d) => d.id === selectedDocId);
                if (!bytes || !meta) return;
                const out = await applyWatermarkToPdf(bytes, {
                  text: wmText.trim(),
                  opacity: wmOpacity,
                  fontSize: 44,
                  rotation: wmRotation,
                  colorHex: wmColor,
                  tiled: wmTiled,
                });
                await onSavePdf(
                  null,
                  `${meta.name.replace(/\.pdf$/i, '')} (Watermarked).pdf`,
                  out,
                  true
                );
                onToast('Watermark applied.');
              } finally {
                setBusy(false);
              }
            }}
            className="inline-flex items-center gap-2 px-5 py-2.5 rounded-xl bg-[var(--accent)] text-[var(--accent-ink)] text-sm font-semibold min-h-[44px]"
          >
            <Stamp className="w-4 h-4" />
            {busy ? 'Applying…' : 'Apply Watermark & Open'}
          </button>
        </div>
      )}

      {/* HEADERS / FOOTERS / BATES */}
      {toolId === 'page-numbers' && (
        <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-6 space-y-4 max-w-xl">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 text-xs">
            <label className="space-y-1">
              <span className="font-medium text-[var(--ink-secondary)]">Header Left</span>
              <input
                type="text"
                value={headerLeft}
                onChange={(e) => setHeaderLeft(e.target.value)}
                placeholder="e.g. Exhibit A"
                className="w-full h-10 px-3 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-sm"
              />
            </label>
            <label className="space-y-1">
              <span className="font-medium text-[var(--ink-secondary)]">Footer Left</span>
              <input
                type="text"
                value={footerLeft}
                onChange={(e) => setFooterLeft(e.target.value)}
                className="w-full h-10 px-3 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-sm"
              />
            </label>
            <label className="space-y-1">
              <span className="font-medium text-[var(--ink-secondary)]">Bates Prefix (optional)</span>
              <input
                type="text"
                value={batesPrefix}
                onChange={(e) => setBatesPrefix(e.target.value)}
                placeholder="DOC-"
                className="w-full h-10 px-3 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-sm font-mono"
              />
            </label>
            <label className="space-y-1">
              <span className="font-medium text-[var(--ink-secondary)]">Bates Start Number</span>
              <input
                type="number"
                min={1}
                value={batesStart}
                onChange={(e) => setBatesStart(Math.max(1, Number(e.target.value)))}
                className="w-full h-10 px-3 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-sm font-mono"
              />
            </label>
          </div>
          <label className="inline-flex items-center gap-2 text-xs cursor-pointer">
            <input
              type="checkbox"
              checked={includePageNums}
              onChange={(e) => setIncludePageNums(e.target.checked)}
              className="accent-[var(--accent)]"
            />
            Add centered "Page N of Total" footer
          </label>
          <div>
            <button
              type="button"
              disabled={busy}
              onClick={async () => {
                setBusy(true);
                try {
                  const bytes = await getBytes(selectedDocId);
                  const meta = available.find((d) => d.id === selectedDocId);
                  if (!bytes || !meta) return;
                  const out = await applyHeadersFootersAndBates(bytes, {
                    headerLeft,
                    footerLeft,
                    includePageNumbers: includePageNums,
                    pageNumberFormat: 'n-of-total',
                    batesPrefix,
                    batesStart,
                    batesDigits: 5,
                  });
                  await onSavePdf(
                    null,
                    `${meta.name.replace(/\.pdf$/i, '')} (Numbered).pdf`,
                    out,
                    true
                  );
                  onToast('Applied headers, page numbers, and Bates stamping.');
                } finally {
                  setBusy(false);
                }
              }}
              className="inline-flex items-center gap-2 px-5 py-2.5 rounded-xl bg-[var(--accent)] text-[var(--accent-ink)] text-sm font-semibold min-h-[44px]"
            >
              <Hash className="w-4 h-4" />
              {busy ? 'Stamping…' : 'Apply & Open PDF'}
            </button>
          </div>
        </div>
      )}

      {/* CONVERT IN */}
      {toolId === 'convert-in' && (
        <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-6 space-y-4">
          <div className="flex flex-wrap gap-1.5">
            {(
              [
                { id: 'markdown', label: 'Markdown' },
                { id: 'text', label: 'Plain Text' },
                { id: 'csv', label: 'CSV Table' },
                { id: 'html', label: 'HTML' },
                { id: 'images', label: 'Images (JPG/PNG)' },
              ] as const
            ).map((m) => (
              <button
                key={m.id}
                type="button"
                onClick={() => setConvInMode(m.id)}
                className={`px-3.5 py-2 rounded-lg text-xs font-semibold ${
                  convInMode === m.id
                    ? 'bg-[var(--accent)] text-[var(--accent-ink)]'
                    : 'border border-[var(--border-hairline)] text-[var(--ink-secondary)]'
                }`}
              >
                {m.label}
              </button>
            ))}
          </div>

          <div className="space-y-1">
            <label htmlFor="conv-title" className="text-xs font-medium text-[var(--ink-secondary)]">
              Document Title
            </label>
            <input
              id="conv-title"
              type="text"
              value={convTitle}
              onChange={(e) => setConvTitle(e.target.value)}
              className="w-full h-10 px-3 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-sm"
            />
          </div>

          {convInMode === 'images' ? (
            <div className="space-y-3">
              <input
                type="file"
                accept="image/png,image/jpeg,image/webp"
                multiple
                onChange={(e) => {
                  const files = Array.from(e.target.files ?? []);
                  files.forEach((f) => {
                    const r = new FileReader();
                    r.onload = () => setConvImages((prev) => [...prev, String(r.result)]);
                    r.readAsDataURL(f);
                  });
                }}
                className="block text-xs text-[var(--ink-secondary)] file:mr-3 file:py-2 file:px-4 file:rounded-lg file:border-0 file:bg-[var(--accent-soft)] file:text-[var(--accent)] file:font-semibold"
              />
              {convImages.length > 0 && (
                <div className="grid grid-cols-4 gap-2">
                  {convImages.map((src, i) => (
                    <img
                      key={i}
                      src={src}
                      alt={`Queued image ${i + 1}`}
                      className="h-24 w-full object-cover rounded-lg border border-[var(--border-hairline)]"
                    />
                  ))}
                </div>
              )}
            </div>
          ) : (
            <textarea
              aria-label="Source content to convert to PDF"
              rows={9}
              value={convContent}
              onChange={(e) => setConvContent(e.target.value)}
              className="w-full p-3 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-xs font-mono"
            />
          )}

          <button
            type="button"
            disabled={busy}
            onClick={async () => {
              setBusy(true);
              try {
                const bytes =
                  convInMode === 'images'
                    ? await createSearchablePdfFromImages(
                        convImages.map((d) => ({ dataUrl: d })),
                        'a4'
                      )
                    : await convertTextToPdf(convTitle || 'Converted Document', convContent, convInMode);
                const filename = `${(convTitle.trim() || 'Converted').replace(/\.pdf$/i, '')}.pdf`;
                await onSavePdf(null, filename, bytes, true);
                onToast(`Created "${filename}" locally.`);
              } finally {
                setBusy(false);
              }
            }}
            className="inline-flex items-center gap-2 px-5 py-2.5 rounded-xl bg-[var(--accent)] text-[var(--accent-ink)] text-sm font-semibold min-h-[44px]"
          >
            <ArrowDownToLine className="w-4 h-4" />
            {busy ? 'Generating PDF…' : 'Create PDF & Open'}
          </button>
        </div>
      )}

      {/* CONVERT OUT */}
      {toolId === 'convert-out' && (
        <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-6 space-y-4 max-w-xl">
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-2.5">
            {(
              [
                ['png', 'PNG Images'],
                ['jpeg', 'JPG Images'],
                ['webp', 'WebP Images'],
                ['txt', 'Plain Text'],
                ['md', 'Markdown'],
                ['html', 'HTML Page'],
                ['csv', 'CSV Lines'],
              ] as const
            ).map(([id, label]) => (
              <button
                key={id}
                type="button"
                onClick={() => setExportFormat(id)}
                className={`p-3 rounded-xl border text-xs font-semibold ${
                  exportFormat === id
                    ? 'border-[var(--accent)] bg-[var(--accent-soft)] text-[var(--accent)]'
                    : 'border-[var(--border-hairline)] text-[var(--ink-secondary)]'
                }`}
              >
                {label}
              </button>
            ))}
          </div>

          {(exportFormat === 'png' || exportFormat === 'jpeg' || exportFormat === 'webp') && (
            <label className="block space-y-1 text-xs">
              <span className="text-[var(--ink-secondary)]">
                Image Resolution Scale ({Math.round(exportScale * 72)} DPI)
              </span>
              <input
                type="range"
                min={1}
                max={2.5}
                step={0.25}
                value={exportScale}
                onChange={(e) => setExportScale(Number(e.target.value))}
                className="w-full accent-[var(--accent)]"
              />
            </label>
          )}

          <button
            type="button"
            disabled={busy || !selectedDocId}
            onClick={async () => {
              setBusy(true);
              try {
                const bytes = await getBytes(selectedDocId);
                const meta = available.find((d) => d.id === selectedDocId);
                if (!bytes || !meta) return;
                const base = meta.name.replace(/\.pdf$/i, '');

                if (exportFormat === 'png' || exportFormat === 'jpeg' || exportFormat === 'webp') {
                  const res = await exportPdfToImagesArchive(bytes, exportFormat, exportScale, base);
                  downloadBlob(res.blob, res.filename);
                  onToast(`Exported ${res.filename}.`);
                } else {
                  const insp = await inspectPdfDocument(bytes);
                  let content = insp.extractedText;
                  let mime = 'text/plain';
                  if (exportFormat === 'md') {
                    content = insp.pageTexts
                      .map((p, i) => `## Page ${i + 1}\n\n${p}`)
                      .join('\n\n---\n\n');
                    mime = 'text/markdown';
                  } else if (exportFormat === 'html') {
                    content = `<!doctype html><html><head><meta charset="utf-8"><title>${base}</title></head><body><h1>${base}</h1>${insp.pageTexts
                      .map((p, i) => `<section><h2>Page ${i + 1}</h2><p>${p.replace(/</g, '&lt;')}</p></section>`)
                      .join('')}</body></html>`;
                    mime = 'text/html';
                  } else if (exportFormat === 'csv') {
                    content =
                      'Page,Text\n' +
                      insp.pageTexts
                        .map((p, i) => `${i + 1},"${p.replace(/"/g, '""')}"`)
                        .join('\n');
                    mime = 'text/csv';
                  }
                  downloadBlob(new Blob([content], { type: mime }), `${base}.${exportFormat}`);
                  onToast(`Exported ${base}.${exportFormat}.`);
                }
              } finally {
                setBusy(false);
              }
            }}
            className="inline-flex items-center gap-2 px-5 py-2.5 rounded-xl bg-[var(--accent)] text-[var(--accent-ink)] text-sm font-semibold min-h-[44px]"
          >
            <ArrowUpFromLine className="w-4 h-4" />
            {busy ? 'Exporting…' : `Export as ${exportFormat.toUpperCase()}`}
          </button>
        </div>
      )}

      {/* TEMPLATES */}
      {toolId === 'templates' && (
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-4">
          {(
            [
              { id: 'invoice', title: 'Fillable Invoice', desc: 'Interactive AcroForm billing template' },
              { id: 'cornell-notes', title: 'Cornell Study Notes', desc: '3-page structured cues & summary grid' },
              { id: 'lined-notes', title: 'Lined Notebook', desc: '3-page classic margin lined paper' },
              { id: 'grid-paper', title: 'Engineering Grid', desc: '3-page technical square graph paper' },
              { id: 'contract-sign', title: 'Contract Signature Page', desc: 'Dual-party execution & date blocks' },
              { id: 'checklist', title: 'Interactive Checklist', desc: '10 fillable checkbox + task fields' },
            ] as Array<{ id: ReadyTemplateId; title: string; desc: string }>
          ).map((tpl) => (
            <button
              key={tpl.id}
              type="button"
              disabled={busy}
              onClick={async () => {
                setBusy(true);
                try {
                  const res = await createReadyTemplatePdf(tpl.id);
                  await onSavePdf(null, res.name, res.bytes, true);
                  onToast(`Created "${res.name}".`);
                } finally {
                  setBusy(false);
                }
              }}
              className="p-5 rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] hover:border-[var(--accent)] text-left space-y-2 transition-colors"
            >
              <div className="w-9 h-9 rounded-lg bg-[var(--accent-soft)] text-[var(--accent)] flex items-center justify-center">
                <FilePlus2 className="w-4 h-4" />
              </div>
              <div className="font-display font-semibold text-sm">{tpl.title}</div>
              <div className="text-xs text-[var(--ink-secondary)]">{tpl.desc}</div>
            </button>
          ))}
        </div>
      )}

      {/* QUICK ACTION RECIPES */}
      {toolId === 'recipes' && (
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
          <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-5 space-y-3">
            <h2 className="font-display font-semibold text-sm">Saved One-Tap Recipes</h2>
            <div className="space-y-3">
              {recipes.map((recipe) => (
                <div
                  key={recipe.id}
                  className="p-4 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] flex items-center justify-between gap-3"
                >
                  <div className="min-w-0">
                    <div className="font-semibold text-sm">{recipe.name}</div>
                    <div className="text-xs text-[var(--ink-muted)] mt-0.5">
                      {recipe.steps.join(' → ')}
                    </div>
                  </div>
                  <div className="flex items-center gap-1.5 shrink-0">
                    <button
                      type="button"
                      disabled={busy || !selectedDocId}
                      onClick={async () => {
                        setBusy(true);
                        try {
                          let current = await getBytes(selectedDocId);
                          const meta = available.find((d) => d.id === selectedDocId);
                          if (!current || !meta) return;
                          for (const step of recipe.steps) {
                            if (step === 'sanitize') current = await sanitizePdfDocument(current);
                            else if (step === 'watermark') {
                              current = await applyWatermarkToPdf(current, {
                                text: recipe.watermarkText || 'PROCESSED',
                                opacity: 0.22,
                                fontSize: 40,
                                rotation: 35,
                                colorHex: '#1d4ed8',
                                tiled: true,
                              });
                            } else if (step === 'page-numbers') {
                              current = await applyHeadersFootersAndBates(current, {
                                includePageNumbers: true,
                                pageNumberFormat: 'n-of-total',
                              });
                            } else if (step === 'compress' || step === 'grayscale') {
                              const res = await compressPdfBytes(
                                current,
                                recipe.compressionLevel ?? 'balanced',
                                step === 'grayscale'
                              );
                              current = res.bytes;
                            }
                          }
                          await onSavePdf(
                            null,
                            `${meta.name.replace(/\.pdf$/i, '')} (${recipe.name}).pdf`,
                            current,
                            true
                          );
                          onToast(`Executed recipe "${recipe.name}".`);
                        } finally {
                          setBusy(false);
                        }
                      }}
                      className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg bg-[var(--accent)] text-[var(--accent-ink)] text-xs font-semibold min-h-[34px]"
                    >
                      <Play className="w-3 h-3" />
                      Run
                    </button>
                    <button
                      type="button"
                      aria-label={`Delete recipe ${recipe.name}`}
                      onClick={() => onDeleteRecipe(recipe.id)}
                      className="p-1.5 text-[var(--ink-muted)] hover:text-red-600"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                    </button>
                  </div>
                </div>
              ))}
            </div>
          </div>

          <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-5 space-y-4">
            <h2 className="font-display font-semibold text-sm flex items-center gap-2">
              <Workflow className="w-4 h-4 text-[var(--accent)]" />
              Create New Workflow Recipe
            </h2>
            <input
              type="text"
              value={newRecipeName}
              onChange={(e) => setNewRecipeName(e.target.value)}
              placeholder="Recipe name (e.g. Board Packet Prep)"
              className="w-full h-10 px-3 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-sm"
            />
            <div className="space-y-2 text-xs">
              {(
                [
                  ['sanitize', 'Sanitize Metadata'],
                  ['watermark', 'Apply Watermark'],
                  ['page-numbers', 'Add Page Numbers'],
                  ['compress', 'Balanced Compression'],
                  ['grayscale', 'Grayscale Conversion'],
                ] as const
              ).map(([stepId, label]) => (
                <label key={stepId} className="flex items-center gap-2 cursor-pointer">
                  <input
                    type="checkbox"
                    checked={newRecipeSteps.includes(stepId)}
                    onChange={(e) =>
                      setNewRecipeSteps((prev) =>
                        e.target.checked ? [...prev, stepId] : prev.filter((s) => s !== stepId)
                      )
                    }
                    className="accent-[var(--accent)]"
                  />
                  {label}
                </label>
              ))}
            </div>
            <button
              type="button"
              disabled={!newRecipeName.trim() || newRecipeSteps.length === 0}
              onClick={() => {
                onSaveRecipe({
                  id: `rec-${Date.now()}`,
                  name: newRecipeName.trim(),
                  description: newRecipeSteps.join(' -> '),
                  steps: newRecipeSteps,
                  watermarkText: 'CONFIDENTIAL',
                  compressionLevel: 'balanced',
                  createdAt: Date.now(),
                });
                setNewRecipeName('');
                onToast('Saved custom workflow recipe.');
              }}
              className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-[var(--accent)] disabled:opacity-40 text-[var(--accent-ink)] text-xs font-semibold min-h-[40px]"
            >
              <Plus className="w-3.5 h-3.5" />
              Save Recipe
            </button>
          </div>
        </div>
      )}

      {/* ACCESSIBILITY CHECKER */}
      {toolId === 'accessibility' && (
        <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-6 space-y-5">
          <div className="divide-y divide-[var(--border-hairline)] border border-[var(--border-hairline)] rounded-xl overflow-hidden">
            {a11yIssues.map((issue) => (
              <div key={issue.id} className="p-4 flex items-start justify-between gap-3 text-xs">
                <div>
                  <div className="font-semibold text-[var(--ink-primary)]">{issue.rule}</div>
                  <div className="text-[var(--ink-secondary)] mt-0.5">{issue.detail}</div>
                </div>
                <span
                  className={`font-mono font-semibold uppercase shrink-0 ${
                    issue.severity === 'pass'
                      ? 'text-emerald-600 dark:text-emerald-400'
                      : issue.severity === 'warning'
                      ? 'text-amber-600 dark:text-amber-400'
                      : 'text-red-600 dark:text-red-400'
                  }`}
                >
                  {issue.severity}
                </span>
              </div>
            ))}
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 text-xs">
            <label className="space-y-1">
              <span className="font-semibold text-[var(--ink-secondary)]">Accessible Document Title</span>
              <input
                type="text"
                value={a11yTitle}
                onChange={(e) => setA11yTitle(e.target.value)}
                className="w-full h-10 px-3 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-sm"
              />
            </label>
            <label className="space-y-1">
              <span className="font-semibold text-[var(--ink-secondary)]">Primary Language Tag (BCP-47)</span>
              <input
                type="text"
                value={a11yLang}
                onChange={(e) => setA11yLang(e.target.value)}
                className="w-full h-10 px-3 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-sm font-mono"
              />
            </label>
          </div>

          <button
            type="button"
            disabled={busy}
            onClick={async () => {
              setBusy(true);
              try {
                const bytes = await getBytes(selectedDocId);
                const meta = available.find((d) => d.id === selectedDocId);
                if (!bytes || !meta) return;
                const fixed = await fixPdfAccessibility(bytes, a11yTitle, a11yLang);
                await onSavePdf(selectedDocId, meta.name, fixed, false);
                const recheck = await auditPdfAccessibility(fixed, meta.extractedText);
                setA11yIssues(recheck.issues);
                onToast('Applied accessibility metadata fixes.');
              } finally {
                setBusy(false);
              }
            }}
            className="inline-flex items-center gap-2 px-5 py-2.5 rounded-xl bg-[var(--accent)] text-[var(--accent-ink)] text-sm font-semibold min-h-[44px]"
          >
            <Accessibility className="w-4 h-4" />
            <CheckCircle2 className="w-4 h-4" />
            Apply Guided Fixes
          </button>
        </div>
      )}
    </div>
  );
}
