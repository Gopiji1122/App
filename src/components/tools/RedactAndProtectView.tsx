import { useEffect, useMemo, useState } from 'react';
import {
  ArrowLeft,
  CheckCircle2,
  Lock,
  ShieldAlert,
  ShieldCheck,
  Sparkles,
} from 'lucide-react';
import type { PdfDocumentMeta } from '../../types/workspace';
import {
  applyTrueRedaction,
  inspectPdfDocument,
  renderPageThumbnail,
  type ExtractedWordBox,
  type RedactionBox,
} from '../../engine/pdfRenderer';
import { sanitizePdfDocument } from '../../engine/pdfOperations';
import { findPatternMatches, REDACTION_PATTERN_PRESETS } from '../../engine/ocrLayout';

interface RedactAndProtectViewProps {
  mode: 'redact' | 'protect';
  documents: PdfDocumentMeta[];
  initialDocId?: string;
  getBytes: (id: string) => Promise<Uint8Array | null>;
  onSaveNewOrUpdated: (
    targetDocId: string | null,
    name: string,
    bytes: Uint8Array,
    openAfter?: boolean
  ) => Promise<void>;
  onMoveToVault: (docId: string, passphrase: string) => Promise<void>;
  onBack: () => void;
  onToast: (msg: string) => void;
}

export function RedactAndProtectView({
  mode,
  documents,
  initialDocId,
  getBytes,
  onSaveNewOrUpdated,
  onMoveToVault,
  onBack,
  onToast,
}: RedactAndProtectViewProps) {
  const availableDocs = documents.filter((d) => !d.inVault);
  const defaultInvoice =
    availableDocs.find((d) => d.tags.includes('Redact'))?.id ?? availableDocs[0]?.id ?? '';
  const [selectedDocId, setSelectedDocId] = useState<string>(initialDocId || defaultInvoice);

  // Redaction state
  const [selectedPresets, setSelectedPresets] = useState<string[]>(['email', 'phone', 'ssn-id']);
  const [customTerm, setCustomTerm] = useState('');
  const [sanitizeAlso, setSanitizeAlso] = useState(true);
  const [words, setWords] = useState<ExtractedWordBox[]>([]);
  const [fullText, setFullText] = useState('');
  const [previewThumb, setPreviewThumb] = useState('');
  const [manualBoxes, setManualBoxes] = useState<RedactionBox[]>([]);
  const [busy, setBusy] = useState(false);
  const [verification, setVerification] = useState<{
    residualCount: number;
    pagesRasterized: number;
    outputName: string;
    redactedCount: number;
  } | null>(null);

  // Protect / Vault state
  const [vaultPass, setVaultPass] = useState('');

  useEffect(() => {
    if (!selectedDocId) return;
    let active = true;
    (async () => {
      const bytes = await getBytes(selectedDocId);
      if (!bytes || !active) return;
      const [inspected, thumb] = await Promise.all([
        inspectPdfDocument(bytes),
        renderPageThumbnail(bytes, 1, 360),
      ]);
      if (!active) return;
      setWords(inspected.words);
      setFullText(inspected.extractedText);
      setPreviewThumb(thumb);
      setVerification(null);
      setManualBoxes([]);
    })();
    return () => {
      active = false;
    };
  }, [selectedDocId, getBytes]);

  const matchedTerms = useMemo(
    () => findPatternMatches(fullText, selectedPresets, customTerm),
    [fullText, selectedPresets, customTerm]
  );

  const autoBoxes: RedactionBox[] = useMemo(() => {
    if (matchedTerms.length === 0) return [];
    const lowerTerms = matchedTerms.map((t) => t.toLowerCase());
    return words
      .filter((w) => {
        const wl = w.text.toLowerCase();
        return lowerTerms.some((term) => wl.includes(term) || term.includes(wl) && wl.length >= 4);
      })
      .map((w) => ({
        page: w.page,
        x: w.x,
        y: w.y,
        width: w.width,
        height: w.height,
        label: w.text,
      }));
  }, [words, matchedTerms]);

  const allBoxes = useMemo(() => [...autoBoxes, ...manualBoxes], [autoBoxes, manualBoxes]);

  const handleApplyRedaction = async () => {
    if (!selectedDocId || allBoxes.length === 0) {
      onToast('Select at least one pattern, search term, or manual region to redact.');
      return;
    }
    setBusy(true);
    try {
      const bytes = await getBytes(selectedDocId);
      const meta = availableDocs.find((d) => d.id === selectedDocId);
      if (!bytes || !meta) return;

      const result = await applyTrueRedaction(bytes, allBoxes, matchedTerms, sanitizeAlso);
      const outName = `${meta.name.replace(/\.pdf$/i, '')} (Redacted).pdf`;
      await onSaveNewOrUpdated(null, outName, result.redactedBytes, false);

      setVerification({
        residualCount: result.residualCount,
        pagesRasterized: result.pagesRasterized,
        outputName: outName,
        redactedCount: allBoxes.length,
      });
      onToast(
        result.residualCount === 0
          ? `Redaction verified: 0 residual matches found in "${outName}".`
          : `Redaction complete (${result.residualCount} partial terms still visible on unaffected pages).`
      );
    } finally {
      setBusy(false);
    }
  };

  const handleSanitizeOnly = async () => {
    if (!selectedDocId) return;
    setBusy(true);
    try {
      const bytes = await getBytes(selectedDocId);
      const meta = availableDocs.find((d) => d.id === selectedDocId);
      if (!bytes || !meta) return;
      const cleaned = await sanitizePdfDocument(bytes);
      const outName = `${meta.name.replace(/\.pdf$/i, '')} (Sanitized).pdf`;
      await onSaveNewOrUpdated(null, outName, cleaned, true);
      onToast('Metadata, author, dates, and keywords stripped cleanly.');
    } finally {
      setBusy(false);
    }
  };

  const handleEncryptVault = async () => {
    if (!selectedDocId || !vaultPass.trim()) {
      onToast('Enter a passphrase to encrypt this PDF into your Private Vault.');
      return;
    }
    setBusy(true);
    try {
      await onMoveToVault(selectedDocId, vaultPass.trim());
      setVaultPass('');
      onBack();
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-6 space-y-6">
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
          <h1 className="font-display text-2xl font-bold tracking-tight">
            {mode === 'redact' ? 'True Redaction & Verification' : 'Protect, Vault & Sanitize'}
          </h1>
          <p className="text-xs text-[var(--ink-secondary)] mt-0.5">
            {mode === 'redact'
              ? 'Permanently destroys underlying PDF text operators and pixel regions, followed by an automated zero-residual verification pass.'
              : 'Encrypt PDFs with AES-256-GCM inside your local Private Vault or strip hidden document metadata.'}
          </p>
        </div>
      </div>

      {/* Document selector */}
      <div className="p-4 rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-3">
          <label htmlFor="sec-doc-select" className="text-xs font-semibold text-[var(--ink-secondary)]">
            Document:
          </label>
          <select
            id="sec-doc-select"
            value={selectedDocId}
            onChange={(e) => setSelectedDocId(e.target.value)}
            className="h-10 px-3 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-sm"
          >
            {availableDocs.map((d) => (
              <option key={d.id} value={d.id}>
                {d.name} ({d.pageCount}p)
              </option>
            ))}
          </select>
        </div>
        <span className="text-xs font-mono text-[var(--ink-muted)]">
          Source file is never overwritten · Saves verified output copy
        </span>
      </div>

      {mode === 'redact' ? (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
          {/* Controls */}
          <div className="lg:col-span-7 space-y-5">
            <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-5 space-y-4">
              <h2 className="font-display font-semibold text-sm">
                1. Select Sensitive Pattern Presets
              </h2>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
                {REDACTION_PATTERN_PRESETS.map((preset) => {
                  const checked = selectedPresets.includes(preset.id);
                  return (
                    <label
                      key={preset.id}
                      className={`p-3 rounded-xl border cursor-pointer flex items-start gap-2.5 text-xs transition-colors ${
                        checked
                          ? 'border-[var(--accent)] bg-[var(--accent-soft)]'
                          : 'border-[var(--border-hairline)]'
                      }`}
                    >
                      <input
                        type="checkbox"
                        checked={checked}
                        onChange={(e) =>
                          setSelectedPresets((prev) =>
                            e.target.checked
                              ? [...prev, preset.id]
                              : prev.filter((id) => id !== preset.id)
                          )
                        }
                        className="mt-0.5 accent-[var(--accent)]"
                      />
                      <div>
                        <div className="font-semibold text-[var(--ink-primary)]">{preset.label}</div>
                        <div className="text-[11px] text-[var(--ink-muted)] mt-0.5">
                          {preset.description}
                        </div>
                      </div>
                    </label>
                  );
                })}
              </div>

              <div className="space-y-1.5 pt-2">
                <label htmlFor="custom-redact" className="text-xs font-medium text-[var(--ink-secondary)]">
                  Additional exact search phrase to redact
                </label>
                <input
                  id="custom-redact"
                  type="text"
                  value={customTerm}
                  onChange={(e) => setCustomTerm(e.target.value)}
                  placeholder="e.g. Marcus Chen, Meridian, Confidential"
                  className="w-full h-10 px-3 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-sm"
                />
              </div>

              <label className="inline-flex items-center gap-2 text-xs cursor-pointer pt-1">
                <input
                  type="checkbox"
                  checked={sanitizeAlso}
                  onChange={(e) => setSanitizeAlso(e.target.checked)}
                  className="accent-[var(--accent)]"
                />
                Also sanitize metadata (author, subject, keywords, timestamps)
              </label>
            </div>

            {/* Matched Targets Summary */}
            <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-5 space-y-3">
              <div className="flex items-center justify-between">
                <h2 className="font-display font-semibold text-sm">
                  2. Matched Regions Ready for Destruction
                </h2>
                <span className="font-mono text-xs tabular-nums text-[var(--accent)] font-semibold">
                  {allBoxes.length} region{allBoxes.length === 1 ? '' : 's'}
                </span>
              </div>

              {matchedTerms.length === 0 && manualBoxes.length === 0 ? (
                <p className="text-xs text-[var(--ink-muted)]">
                  No matches found for selected patterns. Try enabling Email/Phone presets on the Invoice sample or click the preview on the right to add manual redaction boxes.
                </p>
              ) : (
                <div className="flex flex-wrap gap-2 text-xs font-mono">
                  {matchedTerms.map((term) => (
                    <span
                      key={term}
                      className="px-2 py-1 rounded bg-slate-900 text-white dark:bg-slate-800"
                    >
                      {term}
                    </span>
                  ))}
                  {manualBoxes.length > 0 && (
                    <span className="text-[var(--ink-secondary)] self-center">
                      + {manualBoxes.length} manual area box(es)
                    </span>
                  )}
                </div>
              )}

              <button
                type="button"
                disabled={busy || allBoxes.length === 0}
                onClick={handleApplyRedaction}
                className="w-full h-11 rounded-xl bg-red-600 hover:bg-red-700 disabled:opacity-40 text-white text-sm font-semibold inline-flex items-center justify-center gap-2"
              >
                <ShieldAlert className="w-4 h-4" />
                {busy ? 'Destroying Content & Running Verification…' : 'Apply Permanent Redaction & Verify'}
              </button>
            </div>

            {/* Verification Pass Output */}
            {verification && (
              <div
                data-testid="redaction-verification-result"
                className="rounded-2xl border border-emerald-500/40 bg-emerald-50/70 dark:bg-emerald-950/30 p-5 space-y-2"
              >
                <div className="flex items-center gap-2 text-emerald-700 dark:text-emerald-400 font-display font-bold text-sm">
                  <CheckCircle2 className="w-5 h-5" />
                  {verification.residualCount === 0
                    ? 'Verification Pass: No residual data found'
                    : `Verification Pass: ${verification.residualCount} residual match(es) detected`}
                </div>
                <p className="text-xs text-[var(--ink-secondary)] font-mono tabular-nums">
                  Saved "{verification.outputName}" · {verification.redactedCount} regions permanently overwritten across {verification.pagesRasterized} page(s).
                </p>
              </div>
            )}
          </div>

          {/* Interactive Page 1 Preview showing Redaction Boxes */}
          <div className="lg:col-span-5 rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-4 space-y-3">
            <div className="flex items-center justify-between text-xs">
              <span className="font-display font-semibold">Page 1 Redaction Preview</span>
              <span className="text-[var(--ink-muted)]">Click preview to add manual box</span>
            </div>
            {previewThumb && (
              <div
                onClick={(e) => {
                  const rect = e.currentTarget.getBoundingClientRect();
                  const nx = (e.clientX - rect.left) / rect.width;
                  const ny = (e.clientY - rect.top) / rect.height;
                  setManualBoxes((prev) => [
                    ...prev,
                    {
                      page: 1,
                      x: Math.max(0, nx - 0.12),
                      y: Math.max(0, ny - 0.025),
                      width: 0.24,
                      height: 0.05,
                      label: 'Manual region',
                    },
                  ]);
                }}
                className="relative rounded-xl overflow-hidden border border-[var(--border-strong)] cursor-crosshair bg-white"
              >
                <img src={previewThumb} alt="Page 1 redaction preview" className="w-full h-auto block" />
                {allBoxes
                  .filter((b) => b.page === 1)
                  .map((b, idx) => (
                    <div
                      key={idx}
                      style={{
                        left: `${b.x * 100}%`,
                        top: `${b.y * 100}%`,
                        width: `${b.width * 100}%`,
                        height: `${b.height * 100}%`,
                      }}
                      className="absolute bg-black/85 border border-red-500"
                    />
                  ))}
              </div>
            )}
          </div>
        </div>
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
          <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-6 space-y-4">
            <div className="w-10 h-10 rounded-xl bg-[var(--accent-soft)] text-[var(--accent)] flex items-center justify-center">
              <Lock className="w-5 h-5" />
            </div>
            <div>
              <h2 className="font-display font-bold text-base">
                Encrypt into AES-256-GCM Private Vault
              </h2>
              <p className="text-xs text-[var(--ink-secondary)] mt-1 leading-relaxed">
                Uses native Web Crypto PBKDF2-SHA256 (100,000 iterations) + AES-256-GCM to encrypt the PDF binary at rest inside IndexedDB. Hidden from main lists until unlocked.
              </p>
            </div>
            <input
              type="password"
              value={vaultPass}
              onChange={(e) => setVaultPass(e.target.value)}
              placeholder="Enter vault encryption passphrase"
              className="w-full h-11 px-3.5 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-sm"
            />
            <button
              type="button"
              disabled={busy || !vaultPass.trim()}
              onClick={handleEncryptVault}
              className="w-full h-11 rounded-xl bg-[var(--accent)] hover:bg-[var(--accent-hover)] disabled:opacity-40 text-[var(--accent-ink)] text-sm font-semibold inline-flex items-center justify-center gap-2"
            >
              <ShieldCheck className="w-4 h-4" />
              Encrypt &amp; Move to Vault
            </button>
          </div>

          <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-6 space-y-4">
            <div className="w-10 h-10 rounded-xl bg-[var(--accent-soft)] text-[var(--accent)] flex items-center justify-center">
              <Sparkles className="w-5 h-5" />
            </div>
            <div>
              <h2 className="font-display font-bold text-base">Sanitize Document Metadata</h2>
              <p className="text-xs text-[var(--ink-secondary)] mt-1 leading-relaxed">
                Strips Title, Author, Subject, Keywords, Creator, Producer, and Creation/Modification timestamps, writing a clean anonymized PDF copy.
              </p>
            </div>
            <button
              type="button"
              disabled={busy}
              onClick={handleSanitizeOnly}
              className="w-full h-11 rounded-xl border border-[var(--border-strong)] hover:bg-[var(--surface-elevated)] text-sm font-semibold"
            >
              {busy ? 'Sanitizing…' : 'Create Sanitized Copy'}
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
