import { useEffect, useState } from 'react';
import {
  ArrowLeft,
  ArrowLeftRight,
  Copy,
  Layers,
  Plus,
  RotateCw,
  Save,
  Scissors,
  Trash2,
} from 'lucide-react';
import type { PdfDocumentMeta } from '../../types/workspace';
import {
  mergePdfBuffers,
  organizePdfPages,
  splitPdfByGroups,
  type PagePlanEntry,
  type TemplatePageKind,
} from '../../engine/pdfOperations';
import { renderPageThumbnail } from '../../engine/pdfRenderer';

interface OrganizeMergeSplitViewProps {
  mode: 'organize' | 'merge' | 'split';
  documents: PdfDocumentMeta[];
  initialDocId?: string;
  getBytes: (id: string) => Promise<Uint8Array | null>;
  onSaveNewOrUpdated: (
    targetDocId: string | null,
    name: string,
    bytes: Uint8Array,
    openAfter?: boolean
  ) => Promise<void>;
  onBack: () => void;
  onToast: (msg: string) => void;
}

interface EditablePageCard extends PagePlanEntry {
  uid: string;
  label: string;
  thumb?: string;
}

export function OrganizeMergeSplitView({
  mode,
  documents,
  initialDocId,
  getBytes,
  onSaveNewOrUpdated,
  onBack,
  onToast,
}: OrganizeMergeSplitViewProps) {
  const availableDocs = documents.filter((d) => !d.inVault);
  const [selectedDocId, setSelectedDocId] = useState<string>(
    initialDocId ?? availableDocs[0]?.id ?? ''
  );
  const [cards, setCards] = useState<EditablePageCard[]>([]);
  const [mergeQueue, setMergeQueue] = useState<string[]>(() =>
    availableDocs.slice(0, 2).map((d) => d.id)
  );
  const [mergeName, setMergeName] = useState('Merged Document.pdf');
  const [splitSpec, setSplitSpec] = useState('1-2, 3-4');
  const [splitEveryN, setSplitEveryN] = useState(1);
  const [splitStrategy, setSplitStrategy] = useState<'ranges' | 'every-n'>('ranges');
  const [busy, setBusy] = useState(false);

  // Load page thumbnails for Organize mode
  useEffect(() => {
    if (mode !== 'organize' || !selectedDocId) return;
    let active = true;
    (async () => {
      const bytes = await getBytes(selectedDocId);
      const meta = availableDocs.find((d) => d.id === selectedDocId);
      if (!bytes || !meta || !active) return;

      const list: EditablePageCard[] = [];
      for (let i = 0; i < meta.pageCount; i++) {
        const thumb = await renderPageThumbnail(bytes, i + 1, 160).catch(() => '');
        if (!active) return;
        list.push({
          uid: `p-${i}-${Date.now()}`,
          kind: 'existing',
          sourceIndex: i,
          rotationDelta: 0,
          label: `Page ${i + 1}`,
          thumb,
        });
      }
      if (active) setCards(list);
    })();
    return () => {
      active = false;
    };
  }, [mode, selectedDocId]);

  const handleSaveOrganize = async (asCopy: boolean) => {
    if (!selectedDocId || cards.length === 0) return;
    setBusy(true);
    try {
      const bytes = await getBytes(selectedDocId);
      const meta = availableDocs.find((d) => d.id === selectedDocId);
      if (!bytes || !meta) return;
      const outBytes = await organizePdfPages(bytes, cards);
      await onSaveNewOrUpdated(
        asCopy ? null : selectedDocId,
        asCopy ? `${meta.name.replace(/\.pdf$/i, '')} (Organized).pdf` : meta.name,
        outBytes,
        true
      );
      onToast('Saved organized pages.');
    } finally {
      setBusy(false);
    }
  };

  const handleMerge = async () => {
    if (mergeQueue.length < 2) {
      onToast('Select at least 2 PDFs to merge.');
      return;
    }
    setBusy(true);
    try {
      const buffers: Uint8Array[] = [];
      for (const id of mergeQueue) {
        const b = await getBytes(id);
        if (b) buffers.push(b);
      }
      const merged = await mergePdfBuffers(buffers);
      const name = mergeName.trim().endsWith('.pdf')
        ? mergeName.trim()
        : `${mergeName.trim() || 'Merged Document'}.pdf`;
      await onSaveNewOrUpdated(null, name, merged, true);
      onToast(`Merged ${buffers.length} PDFs into "${name}".`);
    } finally {
      setBusy(false);
    }
  };

  const handleSplit = async () => {
    if (!selectedDocId) return;
    const meta = availableDocs.find((d) => d.id === selectedDocId);
    const bytes = await getBytes(selectedDocId);
    if (!meta || !bytes) return;

    let groups: number[][] = [];
    if (splitStrategy === 'every-n') {
      const step = Math.max(1, splitEveryN);
      for (let p = 1; p <= meta.pageCount; p += step) {
        const grp: number[] = [];
        for (let k = p; k < p + step && k <= meta.pageCount; k++) grp.push(k);
        groups.push(grp);
      }
    } else {
      for (const token of splitSpec.split(',')) {
        const trimmed = token.trim();
        if (!trimmed) continue;
        if (trimmed.includes('-')) {
          const [a, b] = trimmed.split('-').map((n) => parseInt(n.trim(), 10));
          if (Number.isFinite(a) && Number.isFinite(b) && a <= b) {
            const grp: number[] = [];
            for (let p = a; p <= b; p++) grp.push(p);
            groups.push(grp);
          }
        } else {
          const single = parseInt(trimmed, 10);
          if (Number.isFinite(single)) groups.push([single]);
        }
      }
    }

    if (groups.length === 0) {
      onToast('Enter valid page ranges (e.g. 1-2, 3-4).');
      return;
    }

    setBusy(true);
    try {
      const parts = await splitPdfByGroups(bytes, groups);
      const base = meta.name.replace(/\.pdf$/i, '');
      for (let i = 0; i < parts.length; i++) {
        await onSaveNewOrUpdated(null, `${base} — Part ${i + 1}.pdf`, parts[i], false);
      }
      onToast(`Split into ${parts.length} PDF files in your library.`);
      onBack();
    } finally {
      setBusy(false);
    }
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
            <h1 className="font-display text-2xl font-bold tracking-tight">
              {mode === 'organize'
                ? 'Organize Pages'
                : mode === 'merge'
                ? 'Merge PDFs'
                : 'Split & Extract Pages'}
            </h1>
            <p className="text-xs text-[var(--ink-secondary)] mt-0.5">
              100% on-device page tree editing. Source files remain intact until saved.
            </p>
          </div>
        </div>
      </div>

      {/* Document selector for Organize / Split */}
      {mode !== 'merge' && (
        <div className="flex flex-wrap items-center justify-between gap-3 p-4 rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)]">
          <div className="flex items-center gap-3">
            <label htmlFor="org-doc-select" className="text-xs font-semibold text-[var(--ink-secondary)]">
              Target PDF:
            </label>
            <select
              id="org-doc-select"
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

          {mode === 'organize' && (
            <div className="flex flex-wrap items-center gap-2">
              <button
                type="button"
                onClick={() => setCards((prev) => [...prev].reverse())}
                className="inline-flex items-center gap-1.5 px-3 py-2 rounded-xl border border-[var(--border-hairline)] text-xs font-semibold min-h-[38px]"
              >
                <ArrowLeftRight className="w-3.5 h-3.5" />
                Reverse Order
              </button>
              <button
                type="button"
                disabled={busy || cards.length === 0}
                onClick={() => handleSaveOrganize(true)}
                className="inline-flex items-center gap-1.5 px-3 py-2 rounded-xl border border-[var(--border-hairline)] text-xs font-semibold min-h-[38px]"
              >
                <Copy className="w-3.5 h-3.5" />
                Save Copy
              </button>
              <button
                type="button"
                disabled={busy || cards.length === 0}
                onClick={() => handleSaveOrganize(false)}
                className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-[var(--accent)] text-[var(--accent-ink)] text-xs font-semibold min-h-[38px]"
              >
                <Save className="w-3.5 h-3.5" />
                {busy ? 'Applying…' : 'Save & Open'}
              </button>
            </div>
          )}
        </div>
      )}

      {mode === 'organize' && (
        <div className="space-y-4">
          {/* Insert Template Page Bar */}
          <div className="flex flex-wrap items-center gap-2 text-xs">
            <span className="text-[var(--ink-muted)] font-medium">Insert Page:</span>
            {(['blank', 'lined', 'grid', 'dotted', 'cornell'] as TemplatePageKind[]).map((kind) => (
              <button
                key={kind}
                type="button"
                onClick={() =>
                  setCards((prev) => [
                    ...prev,
                    {
                      uid: `tpl-${Date.now()}-${Math.random()}`,
                      kind: 'template',
                      templateKind: kind,
                      label: `${kind.charAt(0).toUpperCase() + kind.slice(1)} Template`,
                    },
                  ])
                }
                className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-card)] hover:border-[var(--accent)] capitalize font-medium"
              >
                <Plus className="w-3.5 h-3.5" />
                {kind}
              </button>
            ))}
          </div>

          <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5 gap-4">
            {cards.map((card, idx) => (
              <div
                key={card.uid}
                className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-3 flex flex-col gap-2.5"
              >
                <div className="aspect-[3/4] rounded-xl bg-[var(--surface-elevated)] border border-[var(--border-hairline)] overflow-hidden flex items-center justify-center">
                  {card.thumb ? (
                    <img
                      src={card.thumb}
                      alt={card.label}
                      style={{ transform: `rotate(${card.rotationDelta ?? 0}deg)` }}
                      className="max-w-full max-h-full object-contain transition-transform"
                    />
                  ) : (
                    <span className="text-xs font-mono text-[var(--ink-muted)] px-2 text-center">
                      {card.label}
                    </span>
                  )}
                </div>
                <div className="flex items-center justify-between text-xs font-mono tabular-nums">
                  <span className="font-semibold">#{idx + 1}</span>
                  <span className="text-[var(--ink-muted)] truncate">{card.label}</span>
                </div>
                <div className="flex items-center justify-between gap-1 pt-1 border-t border-[var(--border-hairline)]">
                  <button
                    type="button"
                    aria-label={`Move page ${idx + 1} left`}
                    disabled={idx === 0}
                    onClick={() =>
                      setCards((prev) => {
                        const next = [...prev];
                        [next[idx - 1], next[idx]] = [next[idx], next[idx - 1]];
                        return next;
                      })
                    }
                    className="px-2 py-1 rounded text-xs border border-[var(--border-hairline)] disabled:opacity-35"
                  >
                    ←
                  </button>
                  <button
                    type="button"
                    aria-label={`Rotate page ${idx + 1}`}
                    onClick={() =>
                      setCards((prev) =>
                        prev.map((c, i) =>
                          i === idx ? { ...c, rotationDelta: ((c.rotationDelta ?? 0) + 90) % 360 } : c
                        )
                      )
                    }
                    className="p-1.5 rounded hover:bg-[var(--surface-elevated)]"
                  >
                    <RotateCw className="w-3.5 h-3.5" />
                  </button>
                  <button
                    type="button"
                    aria-label={`Duplicate page ${idx + 1}`}
                    onClick={() =>
                      setCards((prev) => [
                        ...prev.slice(0, idx + 1),
                        { ...card, uid: `dup-${Date.now()}-${Math.random()}` },
                        ...prev.slice(idx + 1),
                      ])
                    }
                    className="p-1.5 rounded hover:bg-[var(--surface-elevated)]"
                  >
                    <Copy className="w-3.5 h-3.5" />
                  </button>
                  <button
                    type="button"
                    aria-label={`Delete page ${idx + 1}`}
                    disabled={cards.length <= 1}
                    onClick={() => setCards((prev) => prev.filter((_, i) => i !== idx))}
                    className="p-1.5 rounded text-[var(--ink-muted)] hover:text-red-600 disabled:opacity-35"
                  >
                    <Trash2 className="w-3.5 h-3.5" />
                  </button>
                  <button
                    type="button"
                    aria-label={`Move page ${idx + 1} right`}
                    disabled={idx === cards.length - 1}
                    onClick={() =>
                      setCards((prev) => {
                        const next = [...prev];
                        [next[idx], next[idx + 1]] = [next[idx + 1], next[idx]];
                        return next;
                      })
                    }
                    className="px-2 py-1 rounded text-xs border border-[var(--border-hairline)] disabled:opacity-35"
                  >
                    →
                  </button>
                </div>
              </div>
            ))}
          </div>
        </div>
      )}

      {mode === 'merge' && (
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
          <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-5 space-y-3">
            <h2 className="font-display font-semibold text-sm">Library Documents (Tap to Add)</h2>
            <div className="divide-y divide-[var(--border-hairline)]">
              {availableDocs.map((d) => (
                <div key={d.id} className="py-2.5 flex items-center justify-between gap-3">
                  <div className="min-w-0">
                    <div className="text-sm font-medium truncate">{d.name}</div>
                    <div className="text-xs font-mono text-[var(--ink-muted)]">{d.pageCount} pages</div>
                  </div>
                  <button
                    type="button"
                    onClick={() => setMergeQueue((q) => [...q, d.id])}
                    className="px-3 py-1.5 rounded-lg border border-[var(--border-hairline)] hover:border-[var(--accent)] text-xs font-semibold shrink-0"
                  >
                    + Add
                  </button>
                </div>
              ))}
            </div>
          </div>

          <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-5 space-y-4">
            <h2 className="font-display font-semibold text-sm">
              Merge Order ({mergeQueue.length} files)
            </h2>
            <div className="space-y-2">
              {mergeQueue.map((id, idx) => {
                const doc = availableDocs.find((d) => d.id === id);
                if (!doc) return null;
                return (
                  <div
                    key={`${id}-${idx}`}
                    className="flex items-center justify-between gap-2 px-3 py-2.5 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-xs"
                  >
                    <span className="font-mono font-semibold mr-1">{idx + 1}.</span>
                    <span className="flex-1 truncate font-medium">{doc.name}</span>
                    <button
                      type="button"
                      disabled={idx === 0}
                      onClick={() =>
                        setMergeQueue((q) => {
                          const next = [...q];
                          [next[idx - 1], next[idx]] = [next[idx], next[idx - 1]];
                          return next;
                        })
                      }
                      className="px-1.5 py-0.5 rounded border border-[var(--border-hairline)] disabled:opacity-35"
                    >
                      ↑
                    </button>
                    <button
                      type="button"
                      onClick={() => setMergeQueue((q) => q.filter((_, i) => i !== idx))}
                      className="p-1 text-[var(--ink-muted)] hover:text-red-600"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                    </button>
                  </div>
                );
              })}
            </div>

            <div className="space-y-1.5 pt-2">
              <label htmlFor="merge-filename" className="text-xs font-medium text-[var(--ink-secondary)]">
                Output Filename
              </label>
              <input
                id="merge-filename"
                type="text"
                value={mergeName}
                onChange={(e) => setMergeName(e.target.value)}
                className="w-full h-10 px-3 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-sm"
              />
            </div>

            <button
              type="button"
              disabled={busy || mergeQueue.length < 2}
              onClick={handleMerge}
              className="w-full h-11 rounded-xl bg-[var(--accent)] hover:bg-[var(--accent-hover)] disabled:opacity-40 text-[var(--accent-ink)] text-sm font-semibold inline-flex items-center justify-center gap-2"
            >
              <Layers className="w-4 h-4" />
              {busy ? 'Merging PDFs…' : `Merge ${mergeQueue.length} Files`}
            </button>
          </div>
        </div>
      )}

      {mode === 'split' && (
        <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-6 max-w-xl space-y-5">
          <div className="flex items-center gap-2">
            {(
              [
                { id: 'ranges', label: 'Custom Page Ranges' },
                { id: 'every-n', label: 'Every N Pages' },
              ] as const
            ).map((s) => (
              <button
                key={s.id}
                type="button"
                onClick={() => setSplitStrategy(s.id)}
                className={`px-3.5 py-2 rounded-xl text-xs font-semibold ${
                  splitStrategy === s.id
                    ? 'bg-[var(--accent)] text-[var(--accent-ink)]'
                    : 'border border-[var(--border-hairline)] text-[var(--ink-secondary)]'
                }`}
              >
                {s.label}
              </button>
            ))}
          </div>

          {splitStrategy === 'ranges' ? (
            <div className="space-y-1.5">
              <label htmlFor="split-ranges" className="text-xs font-medium text-[var(--ink-secondary)]">
                Comma-separated page ranges (e.g. 1-2, 3-4)
              </label>
              <input
                id="split-ranges"
                type="text"
                value={splitSpec}
                onChange={(e) => setSplitSpec(e.target.value)}
                className="w-full h-11 px-3.5 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-sm font-mono"
              />
            </div>
          ) : (
            <div className="space-y-1.5">
              <label htmlFor="split-every-n" className="text-xs font-medium text-[var(--ink-secondary)]">
                Pages per output file
              </label>
              <input
                id="split-every-n"
                type="number"
                min={1}
                max={100}
                value={splitEveryN}
                onChange={(e) => setSplitEveryN(Math.max(1, Number(e.target.value)))}
                className="w-36 h-11 px-3.5 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-sm font-mono"
              />
            </div>
          )}

          <button
            type="button"
            disabled={busy}
            onClick={handleSplit}
            className="inline-flex items-center gap-2 px-5 py-2.5 rounded-xl bg-[var(--accent)] text-[var(--accent-ink)] text-sm font-semibold min-h-[44px]"
          >
            <Scissors className="w-4 h-4" />
            {busy ? 'Splitting…' : 'Split into Separate PDFs'}
          </button>
        </div>
      )}
    </div>
  );
}
