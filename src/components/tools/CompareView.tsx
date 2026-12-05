import { useEffect, useState } from 'react';
import { ArrowLeft, Download, GitCompareArrows } from 'lucide-react';
import type { PdfDocumentMeta } from '../../types/workspace';
import { inspectPdfDocument, renderPageToRgba } from '../../engine/pdfRenderer';
import { computeTextDiff, type TextDiffLine } from '../../engine/ocrLayout';
import { computeVisualDiffRGBA } from '../../engine/imaging';
import { createComparisonReportPdf } from '../../engine/pdfOperations';

interface CompareViewProps {
  documents: PdfDocumentMeta[];
  getBytes: (id: string) => Promise<Uint8Array | null>;
  onSaveReport: (name: string, bytes: Uint8Array) => Promise<void>;
  onBack: () => void;
  onToast: (msg: string) => void;
}

export function CompareView({
  documents,
  getBytes,
  onSaveReport,
  onBack,
  onToast,
}: CompareViewProps) {
  const available = documents.filter((d) => !d.inVault);
  const [docAId, setDocAId] = useState(available[0]?.id ?? '');
  const [docBId, setDocBId] = useState(available[1]?.id ?? available[0]?.id ?? '');
  const [viewMode, setViewMode] = useState<'visual-diff' | 'side-by-side' | 'slider' | 'text-diff'>('visual-diff');
  const [sliderPos, setSliderPos] = useState(50);
  const [pageNum, setPageNum] = useState(1);

  const [imgA, setImgA] = useState('');
  const [imgB, setImgB] = useState('');
  const [diffImg, setDiffImg] = useState('');
  const [visualDeltaPct, setVisualDeltaPct] = useState(0);
  const [diffLines, setDiffLines] = useState<TextDiffLine[]>([]);
  const [diffCounts, setDiffCounts] = useState({ added: 0, removed: 0, equal: 0 });
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    if (!docAId || !docBId) return;
    let active = true;
    setLoading(true);
    (async () => {
      try {
        const [bytesA, bytesB] = await Promise.all([getBytes(docAId), getBytes(docBId)]);
        if (!bytesA || !bytesB || !active) return;

        const [inspA, inspB, renA, renB] = await Promise.all([
          inspectPdfDocument(bytesA),
          inspectPdfDocument(bytesB),
          renderPageToRgba(bytesA, pageNum, 460, 600),
          renderPageToRgba(bytesB, pageNum, 460, 600),
        ]);

        if (!active) return;
        const textResult = computeTextDiff(inspA.extractedText, inspB.extractedText);
        const { diffRgba, changedPixelRatio } = computeVisualDiffRGBA(
          renA.rgba,
          renB.rgba,
          460,
          600
        );

        const c = document.createElement('canvas');
        c.width = 460;
        c.height = 600;
        c.getContext('2d')!.putImageData(
          new ImageData(new Uint8ClampedArray(diffRgba), 460, 600),
          0,
          0
        );

        setImgA(renA.dataUrl);
        setImgB(renB.dataUrl);
        setDiffImg(c.toDataURL('image/png'));
        setVisualDeltaPct(changedPixelRatio * 100);
        setDiffLines(textResult.lines);
        setDiffCounts({
          added: textResult.addedCount,
          removed: textResult.removedCount,
          equal: textResult.equalCount,
        });
      } finally {
        if (active) setLoading(false);
      }
    })();
    return () => {
      active = false;
    };
  }, [docAId, docBId, pageNum, getBytes]);

  const handleExportReport = async () => {
    const nameA = available.find((d) => d.id === docAId)?.name ?? 'Document A';
    const nameB = available.find((d) => d.id === docBId)?.name ?? 'Document B';
    const sampleDiffs = diffLines
      .filter((l) => l.type !== 'equal')
      .map((l) => `${l.type === 'added' ? '+ ' : '- '}${l.text}`);
    const bytes = await createComparisonReportPdf(nameA, nameB, {
      ...diffCounts,
      visualDeltaPct,
      sampleDiffs,
    });
    await onSaveReport('PDF Comparison Report.pdf', bytes);
    onToast('Saved Comparison Report PDF to your library.');
  };

  return (
    <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-6 space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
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
            <h1 className="font-display text-2xl font-bold tracking-tight">Compare Two PDFs</h1>
            <p className="text-xs text-[var(--ink-secondary)] mt-0.5">
              On-device LCS line diff plus pixel-level visual overlay highlighting.
            </p>
          </div>
        </div>

        <button
          type="button"
          onClick={handleExportReport}
          className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-[var(--accent)] text-[var(--accent-ink)] text-xs font-semibold min-h-[40px]"
        >
          <Download className="w-4 h-4" />
          Export Report PDF
        </button>
      </div>

      {/* Document Pickers */}
      <div className="grid grid-cols-1 md:grid-cols-2 gap-4 p-4 rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)]">
        <div className="space-y-1">
          <label htmlFor="cmp-a" className="text-xs font-semibold text-[var(--ink-secondary)]">
            Baseline Document (A — Removed in Crimson)
          </label>
          <select
            id="cmp-a"
            value={docAId}
            onChange={(e) => setDocAId(e.target.value)}
            className="w-full h-10 px-3 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-sm"
          >
            {available.map((d) => (
              <option key={d.id} value={d.id}>
                {d.name}
              </option>
            ))}
          </select>
        </div>
        <div className="space-y-1">
          <label htmlFor="cmp-b" className="text-xs font-semibold text-[var(--ink-secondary)]">
            Revised Document (B — Added in Cobalt)
          </label>
          <select
            id="cmp-b"
            value={docBId}
            onChange={(e) => setDocBId(e.target.value)}
            className="w-full h-10 px-3 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-sm"
          >
            {available.map((d) => (
              <option key={d.id} value={d.id}>
                {d.name}
              </option>
            ))}
          </select>
        </div>
      </div>

      {/* Summary & View Mode Switcher */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-1.5 overflow-x-auto">
          {(
            [
              { id: 'visual-diff', label: 'Visual Diff Overlay' },
              { id: 'side-by-side', label: 'Side by Side' },
              { id: 'slider', label: 'Swipe Slider' },
              { id: 'text-diff', label: 'Text Line Diff' },
            ] as const
          ).map((tab) => (
            <button
              key={tab.id}
              type="button"
              onClick={() => setViewMode(tab.id)}
              className={`px-3.5 py-2 rounded-lg text-xs font-semibold whitespace-nowrap min-h-[36px] ${
                viewMode === tab.id
                  ? 'bg-[var(--accent)] text-[var(--accent-ink)]'
                  : 'bg-[var(--surface-card)] border border-[var(--border-hairline)] text-[var(--ink-secondary)]'
              }`}
            >
              {tab.label}
            </button>
          ))}
        </div>

        <div className="flex items-center gap-4 text-xs font-mono tabular-nums">
          <span className="text-blue-700 dark:text-blue-400">+{diffCounts.added} added</span>
          <span className="text-red-600 dark:text-red-400">-{diffCounts.removed} removed</span>
          <span className="text-[var(--ink-muted)]">
            Pixel delta: {visualDeltaPct.toFixed(1)}%
          </span>
          <label className="inline-flex items-center gap-1.5">
            Page
            <input
              type="number"
              min={1}
              max={20}
              value={pageNum}
              onChange={(e) => setPageNum(Math.max(1, Number(e.target.value)))}
              className="w-14 h-8 px-2 rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-card)] text-center"
            />
          </label>
        </div>
      </div>

      {loading ? (
        <div className="h-96 rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] animate-pulse" />
      ) : (
        <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-5">
          {viewMode === 'visual-diff' && diffImg && (
            <div className="flex flex-col items-center gap-3">
              <div className="flex items-center gap-4 text-xs text-[var(--ink-secondary)]">
                <span className="inline-flex items-center gap-1.5">
                  <GitCompareArrows className="w-3.5 h-3.5 text-[var(--accent)]" />
                  Crimson = Removed from A · Cobalt = Added in B
                </span>
              </div>
              <img
                src={diffImg}
                alt="Visual pixel difference overlay"
                className="max-w-md w-full rounded-xl border border-[var(--border-strong)] shadow-xs"
              />
            </div>
          )}

          {viewMode === 'side-by-side' && (
            <div className="grid grid-cols-1 md:grid-cols-2 gap-5">
              <div className="space-y-2">
                <div className="text-xs font-mono text-[var(--ink-muted)]">Baseline (A) — Page {pageNum}</div>
                {imgA && <img src={imgA} alt="Baseline page" className="w-full rounded-xl border border-[var(--border-hairline)]" />}
              </div>
              <div className="space-y-2">
                <div className="text-xs font-mono text-[var(--ink-muted)]">Revised (B) — Page {pageNum}</div>
                {imgB && <img src={imgB} alt="Revised page" className="w-full rounded-xl border border-[var(--border-hairline)]" />}
              </div>
            </div>
          )}

          {viewMode === 'slider' && imgA && imgB && (
            <div className="flex flex-col items-center gap-4">
              <div className="relative max-w-md w-full rounded-xl overflow-hidden border border-[var(--border-strong)]">
                <img src={imgB} alt="Revised document" className="w-full h-auto block" />
                <div
                  className="absolute inset-0 overflow-hidden pointer-events-none"
                  style={{ clipPath: `inset(0 ${100 - sliderPos}% 0 0)` }}
                >
                  <img src={imgA} alt="Baseline document" className="w-full h-full object-cover" />
                </div>
                <div
                  className="absolute top-0 bottom-0 w-0.5 bg-[var(--accent)] pointer-events-none"
                  style={{ left: `${sliderPos}%` }}
                />
              </div>
              <div className="w-full max-w-md flex items-center gap-3 text-xs">
                <span>Doc A</span>
                <input
                  type="range"
                  aria-label="Compare overlay slider"
                  min={0}
                  max={100}
                  value={sliderPos}
                  onChange={(e) => setSliderPos(Number(e.target.value))}
                  className="flex-1 accent-[var(--accent)]"
                />
                <span>Doc B</span>
              </div>
            </div>
          )}

          {viewMode === 'text-diff' && (
            <div className="max-h-[480px] overflow-y-auto font-mono text-xs divide-y divide-[var(--border-hairline)] border border-[var(--border-hairline)] rounded-xl">
              {diffLines.map((line, idx) => (
                <div
                  key={idx}
                  className={`px-3 py-1.5 ${
                    line.type === 'added'
                      ? 'bg-blue-50 dark:bg-blue-950/40 text-blue-900 dark:text-blue-200'
                      : line.type === 'removed'
                      ? 'bg-red-50 dark:bg-red-950/40 text-red-900 dark:text-red-200'
                      : 'text-[var(--ink-secondary)]'
                  }`}
                >
                  <span className="inline-block w-5 select-none opacity-70">
                    {line.type === 'added' ? '+' : line.type === 'removed' ? '-' : ' '}
                  </span>
                  {line.text}
                </div>
              ))}
            </div>
          )}
        </div>
      )}
    </div>
  );
}
