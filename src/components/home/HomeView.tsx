import { useMemo, useRef, useState } from 'react';
import {
  FileText,
  FolderPlus,
  GitCompareArrows,
  Layers,
  Lock,
  Pin,
  ScanLine,
  Search,
  ShieldAlert,
  Star,
  Upload,
} from 'lucide-react';
import type { PdfDocumentMeta, ToolId } from '../../types/workspace';
import { formatBytes, formatRelativeDate } from '../../engine/storage';

interface HomeViewProps {
  documents: PdfDocumentMeta[];
  loading: boolean;
  onOpenDocument: (docId: string) => void;
  onImportFiles: (files: FileList) => void;
  onOpenScanner: () => void;
  onOpenTool: (toolId: ToolId, docId?: string) => void;
  onToggleFavourite: (docId: string) => void;
  onTogglePin: (docId: string) => void;
}

export function HomeView({
  documents,
  loading,
  onOpenDocument,
  onImportFiles,
  onOpenScanner,
  onOpenTool,
  onToggleFavourite,
  onTogglePin,
}: HomeViewProps) {
  const [searchQuery, setSearchQuery] = useState('');
  const [filterScope, setFilterScope] = useState<'all' | 'favourites' | 'scanned'>('all');
  const [dragActive, setDragActive] = useState(false);
  const fileInputRef = useRef<HTMLInputElement>(null);

  const visibleDocs = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    return documents
      .filter((d) => !d.inVault)
      .filter((d) => {
        if (filterScope === 'favourites') return d.favourite;
        if (filterScope === 'scanned') return d.source === 'scanned';
        return true;
      })
      .filter((d) => {
        if (!q) return true;
        return (
          d.name.toLowerCase().includes(q) ||
          d.folder.toLowerCase().includes(q) ||
          d.tags.some((t) => t.toLowerCase().includes(q)) ||
          d.extractedText.toLowerCase().includes(q)
        );
      })
      .sort((a, b) => Number(b.pinned) - Number(a.pinned) || b.lastOpenedAt - a.lastOpenedAt);
  }, [documents, searchQuery, filterScope]);

  const getSearchSnippet = (doc: PdfDocumentMeta): string | null => {
    const q = searchQuery.trim().toLowerCase();
    if (!q) return null;
    const idx = doc.extractedText.toLowerCase().indexOf(q);
    if (idx < 0) return null;
    const start = Math.max(0, idx - 32);
    const end = Math.min(doc.extractedText.length, idx + q.length + 58);
    return `…${doc.extractedText.slice(start, end).replace(/\s+/g, ' ')}…`;
  };

  return (
    <div
      className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-6 md:py-8 space-y-8"
      onDragOver={(e) => {
        e.preventDefault();
        setDragActive(true);
      }}
      onDragLeave={() => setDragActive(false)}
      onDrop={(e) => {
        e.preventDefault();
        setDragActive(false);
        if (e.dataTransfer.files?.length) {
          onImportFiles(e.dataTransfer.files);
        }
      }}
    >
      {/* Header + Primary Import CTA */}
      <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-4">
        <div>
          <h1 className="font-display text-2xl sm:text-3xl font-bold tracking-tight text-balance">
            Documents
          </h1>
          <p className="text-sm text-[var(--ink-secondary)] mt-1">
            All files stay on this device. Open any PDF, scan paper pages, or drop files below.
          </p>
        </div>
        <div className="flex items-center gap-2.5 shrink-0">
          <input
            ref={fileInputRef}
            type="file"
            accept=".pdf,image/png,image/jpeg,image/webp,.txt,.md,.csv"
            multiple
            className="hidden"
            onChange={(e) => {
              if (e.target.files?.length) {
                onImportFiles(e.target.files);
                e.target.value = '';
              }
            }}
          />
          <button
            type="button"
            onClick={() => fileInputRef.current?.click()}
            className="inline-flex items-center gap-2 px-4 py-2.5 min-h-[44px] rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] hover:bg-[var(--surface-elevated)] text-sm font-medium transition-colors whitespace-nowrap"
          >
            <Upload className="w-4 h-4" />
            Import Files
          </button>
          <button
            type="button"
            onClick={onOpenScanner}
            className="inline-flex items-center gap-2 px-4 py-2.5 min-h-[44px] rounded-xl bg-[var(--accent)] hover:bg-[var(--accent-hover)] text-[var(--accent-ink)] text-sm font-semibold transition-colors whitespace-nowrap"
          >
            <ScanLine className="w-4 h-4" />
            Scan Document
          </button>
        </div>
      </div>

      {/* Universal Full-Text Search Bar */}
      <div className="relative">
        <Search className="w-4 h-4 text-[var(--ink-muted)] absolute left-4 top-1/2 -translate-y-1/2 pointer-events-none" />
        <label htmlFor="universal-search" className="sr-only">
          Search documents by filename, tag, or full text inside PDFs
        </label>
        <input
          id="universal-search"
          type="search"
          value={searchQuery}
          onChange={(e) => setSearchQuery(e.target.value)}
          placeholder="Search filenames, tags, or full text inside PDFs (e.g. compliance, INV-2026, AcroForm)…"
          className="w-full h-12 pl-11 pr-4 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] text-sm text-[var(--ink-primary)] placeholder:text-[var(--ink-muted)] focus:outline-none focus:border-[var(--accent)] transition-colors"
        />
      </div>

      {/* Quick Actions Strip */}
      <section aria-label="Quick actions">
        <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
          {[
            {
              label: 'Merge PDFs',
              sub: 'Combine files & images',
              icon: Layers,
              onClick: () => onOpenTool('merge'),
            },
            {
              label: 'Redact PII',
              sub: 'Verified permanent removal',
              icon: ShieldAlert,
              onClick: () => onOpenTool('redact', documents[2]?.id ?? documents[0]?.id),
            },
            {
              label: 'Compare PDFs',
              sub: 'Text & visual pixel diff',
              icon: GitCompareArrows,
              onClick: () => onOpenTool('compare'),
            },
            {
              label: 'Templates',
              sub: 'Invoice, Cornell, Grid',
              icon: FolderPlus,
              onClick: () => onOpenTool('templates'),
            },
          ].map((action) => {
            const Icon = action.icon;
            return (
              <button
                key={action.label}
                type="button"
                onClick={action.onClick}
                className="flex flex-col sm:flex-row items-start gap-2.5 sm:gap-3 p-3.5 sm:p-4 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] hover:border-[var(--border-strong)] hover:bg-[var(--surface-elevated)]/60 text-left transition-colors min-h-[82px]"
              >
                <div className="w-9 h-9 rounded-lg bg-[var(--accent-soft)] text-[var(--accent)] flex items-center justify-center shrink-0">
                  <Icon className="w-4 h-4" />
                </div>
                <div className="min-w-0 w-full">
                  <div className="text-sm font-semibold text-[var(--ink-primary)] leading-snug">
                    {action.label}
                  </div>
                  <div className="text-xs text-[var(--ink-muted)] mt-0.5 leading-snug">
                    {action.sub}
                  </div>
                </div>
              </button>
            );
          })}
        </div>
      </section>

      {/* Drag & Drop visual feedback */}
      {dragActive && (
        <div className="border-2 border-dashed border-[var(--accent)] bg-[var(--accent-soft)] rounded-2xl p-8 text-center">
          <p className="font-display font-semibold text-base text-[var(--accent)]">
            Drop PDFs, images, or text files to import locally
          </p>
        </div>
      )}

      {/* Recent & Pinned Documents */}
      <section aria-label="Recent files" className="space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-3">
            <h2 className="font-display text-lg font-semibold tracking-tight">
              Recent &amp; Pinned
            </h2>
            <span className="text-xs text-[var(--ink-muted)] font-mono tabular-nums">
              {visibleDocs.length} {visibleDocs.length === 1 ? 'file' : 'files'}
            </span>
          </div>

          <div
            role="tablist"
            aria-label="Filter recent files"
            className="inline-flex items-center p-1 rounded-lg bg-[var(--surface-elevated)] border border-[var(--border-hairline)]"
          >
            {(
              [
                { id: 'all', label: 'All' },
                { id: 'favourites', label: 'Favourites' },
                { id: 'scanned', label: 'Scanned' },
              ] as const
            ).map((tab) => (
              <button
                key={tab.id}
                role="tab"
                type="button"
                aria-selected={filterScope === tab.id}
                onClick={() => setFilterScope(tab.id)}
                className={`px-3 py-1.5 text-xs font-medium rounded-md transition-colors whitespace-nowrap min-h-[32px] ${
                  filterScope === tab.id
                    ? 'bg-[var(--surface-card)] text-[var(--ink-primary)] shadow-xs'
                    : 'text-[var(--ink-secondary)] hover:text-[var(--ink-primary)]'
                }`}
              >
                {tab.label}
              </button>
            ))}
          </div>
        </div>

        {loading ? (
          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
            {[1, 2, 3].map((n) => (
              <div
                key={n}
                className="h-36 rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] animate-pulse"
              />
            ))}
          </div>
        ) : visibleDocs.length === 0 ? (
          <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-10 text-center">
            <FileText className="w-10 h-10 text-[var(--ink-muted)] mx-auto mb-3" strokeWidth={1.5} />
            <h3 className="font-display font-semibold text-base mb-1">
              No matching documents
            </h3>
            <p className="text-sm text-[var(--ink-secondary)] max-w-md mx-auto mb-5">
              {searchQuery
                ? `No local files or PDF text matched "${searchQuery}".`
                : 'Import a PDF from your device or scan paper pages directly into your workspace.'}
            </p>
            <button
              type="button"
              onClick={() => {
                if (searchQuery) setSearchQuery('');
                else fileInputRef.current?.click();
              }}
              className="px-4 py-2.5 rounded-xl bg-[var(--accent)] text-[var(--accent-ink)] text-sm font-semibold min-h-[44px]"
            >
              {searchQuery ? 'Clear Search' : 'Import First PDF'}
            </button>
          </div>
        ) : (
          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
            {visibleDocs.map((doc) => {
              const snippet = getSearchSnippet(doc);
              return (
                <div
                  key={doc.id}
                  className="group rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] hover:border-[var(--border-strong)] transition-colors flex flex-col overflow-hidden"
                >
                  <button
                    type="button"
                    onClick={() => onOpenDocument(doc.id)}
                    className="flex gap-4 p-4 text-left flex-1 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--accent)] rounded-t-2xl"
                  >
                    <div className="w-16 h-22 rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-subtle)] overflow-hidden shrink-0 flex items-center justify-center">
                      {doc.thumbnailDataUrl ? (
                        <img
                          src={doc.thumbnailDataUrl}
                          alt={`Preview of ${doc.name}`}
                          className="w-full h-full object-cover"
                        />
                      ) : (
                        <FileText className="w-6 h-6 text-[var(--ink-muted)]" />
                      )}
                    </div>

                    <div className="min-w-0 flex-1">
                      <h3 className="font-display font-semibold text-sm text-[var(--ink-primary)] line-clamp-2 leading-snug group-hover:text-[var(--accent)] transition-colors">
                        {doc.name}
                      </h3>
                      <div className="flex flex-wrap items-center gap-x-1.5 gap-y-0.5 text-xs text-[var(--ink-muted)] mt-2 font-mono tabular-nums">
                        <span>{doc.pageCount}p</span>
                        <span aria-hidden="true">·</span>
                        <span>{formatBytes(doc.sizeBytes)}</span>
                        <span aria-hidden="true">·</span>
                        <span>{formatRelativeDate(doc.updatedAt)}</span>
                      </div>
                      <div className="text-xs text-[var(--ink-secondary)] mt-1.5 truncate">
                        {doc.folder}
                        {doc.tags.length > 0 ? ` · ${doc.tags.join(' · ')}` : ''}
                      </div>
                      {snippet && (
                        <p className="text-xs text-[var(--accent)] mt-2 line-clamp-2 font-mono">
                          {snippet}
                        </p>
                      )}
                    </div>
                  </button>

                  <div className="flex items-center justify-between px-4 py-2 border-t border-[var(--border-hairline)] bg-[var(--surface-subtle)]/40">
                    <span className="text-xs text-[var(--ink-muted)] tabular-nums">
                      {doc.hasUnsavedRecovery
                        ? 'Unsaved edits available'
                        : doc.lastPage > 1
                        ? `Resume page ${doc.lastPage}`
                        : doc.isEncryptedVault
                        ? 'Vault protected'
                        : 'Ready offline'}
                    </span>
                    <div className="flex items-center gap-1">
                      <button
                        type="button"
                        aria-label={doc.pinned ? `Unpin ${doc.name}` : `Pin ${doc.name}`}
                        onClick={() => onTogglePin(doc.id)}
                        className={`p-2 rounded-lg min-w-[36px] min-h-[36px] flex items-center justify-center transition-colors ${
                          doc.pinned
                            ? 'text-[var(--accent)] bg-[var(--accent-soft)]'
                            : 'text-[var(--ink-muted)] hover:text-[var(--ink-primary)]'
                        }`}
                      >
                        <Pin className="w-3.5 h-3.5" />
                      </button>
                      <button
                        type="button"
                        aria-label={
                          doc.favourite ? `Remove ${doc.name} from favourites` : `Favourite ${doc.name}`
                        }
                        onClick={() => onToggleFavourite(doc.id)}
                        className={`p-2 rounded-lg min-w-[36px] min-h-[36px] flex items-center justify-center transition-colors ${
                          doc.favourite
                            ? 'text-amber-600 dark:text-amber-400'
                            : 'text-[var(--ink-muted)] hover:text-[var(--ink-primary)]'
                        }`}
                      >
                        <Star className="w-3.5 h-3.5" fill={doc.favourite ? 'currentColor' : 'none'} />
                      </button>
                    </div>
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </section>

      {/* Vault Shortcut Footer Row */}
      {documents.some((d) => d.inVault) && (
        <div className="flex items-center justify-between p-4 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)]">
          <div className="flex items-center gap-3">
            <Lock className="w-4 h-4 text-[var(--ink-secondary)]" />
            <span className="text-sm text-[var(--ink-secondary)]">
              Private Vault holds {documents.filter((d) => d.inVault).length} AES-256 encrypted file(s).
            </span>
          </div>
          <button
            type="button"
            onClick={() => onOpenTool('protect')}
            className="text-sm font-semibold text-[var(--accent)] hover:underline whitespace-nowrap"
          >
            Manage Vault
          </button>
        </div>
      )}
    </div>
  );
}
