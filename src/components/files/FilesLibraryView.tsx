import { useMemo, useRef, useState } from 'react';
import {
  CheckSquare,
  Download,
  FileText,
  Folder,
  Layers,
  Lock,
  Search,
  Square,
  Star,
  Trash2,
  Unlock,
  Upload,
} from 'lucide-react';
import type { PdfDocumentMeta } from '../../types/workspace';
import { formatBytes, formatRelativeDate } from '../../engine/storage';

interface FilesLibraryViewProps {
  documents: PdfDocumentMeta[];
  vaultUnlocked: boolean;
  onUnlockVault: (passphrase: string) => Promise<boolean>;
  onLockVault: () => void;
  onMoveToVault: (docId: string, passphrase: string) => Promise<void>;
  onRemoveFromVault: (docId: string, passphrase: string) => Promise<void>;
  onOpenDocument: (docId: string) => void;
  onDeleteDocuments: (docIds: string[]) => void;
  onDownloadDocument: (docId: string) => void;
  onMergeSelected: (docIds: string[]) => void;
  onImportFiles: (files: FileList) => void;
  onToggleFavourite: (docId: string) => void;
}

export function FilesLibraryView({
  documents,
  vaultUnlocked,
  onUnlockVault,
  onLockVault,
  onMoveToVault,
  onRemoveFromVault,
  onOpenDocument,
  onDeleteDocuments,
  onDownloadDocument,
  onMergeSelected,
  onImportFiles,
  onToggleFavourite,
}: FilesLibraryViewProps) {
  const [selectedFolder, setSelectedFolder] = useState<string>('All Files');
  const [search, setSearch] = useState('');
  const [selectedIds, setSelectedIds] = useState<string[]>([]);
  const [vaultPassInput, setVaultPassInput] = useState('');
  const [vaultError, setVaultError] = useState('');
  const [vaultModalDoc, setVaultModalDoc] = useState<{ id: string; mode: 'lock' | 'unlock' } | null>(null);
  const fileInputRef = useRef<HTMLInputElement>(null);

  const folders = useMemo(() => {
    const custom = Array.from(new Set(documents.filter((d) => !d.inVault).map((d) => d.folder))).sort();
    return ['All Files', 'Favourites', 'Scanned', 'Private Vault', ...custom];
  }, [documents]);

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return documents.filter((doc) => {
      if (selectedFolder === 'Private Vault') {
        if (!doc.inVault) return false;
      } else {
        if (doc.inVault) return false;
        if (selectedFolder === 'Favourites' && !doc.favourite) return false;
        if (selectedFolder === 'Scanned' && doc.source !== 'scanned') return false;
        if (
          selectedFolder !== 'All Files' &&
          selectedFolder !== 'Favourites' &&
          selectedFolder !== 'Scanned' &&
          doc.folder !== selectedFolder
        ) {
          return false;
        }
      }
      if (!q) return true;
      return (
        doc.name.toLowerCase().includes(q) ||
        doc.tags.some((t) => t.toLowerCase().includes(q)) ||
        doc.extractedText.toLowerCase().includes(q)
      );
    });
  }, [documents, selectedFolder, search]);

  const toggleSelect = (id: string) => {
    setSelectedIds((prev) =>
      prev.includes(id) ? prev.filter((item) => item !== id) : [...prev, id]
    );
  };

  return (
    <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-6 md:py-8 space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-4">
        <div>
          <h1 className="font-display text-2xl sm:text-3xl font-bold tracking-tight">
            On-Device Library
          </h1>
          <p className="text-sm text-[var(--ink-secondary)] mt-1">
            Indexed locally for instant full-text search across PDFs, scans, and your AES-256 vault.
          </p>
        </div>
        <div className="flex items-center gap-2">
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
            className="inline-flex items-center gap-2 px-4 py-2.5 min-h-[44px] rounded-xl bg-[var(--accent)] hover:bg-[var(--accent-hover)] text-[var(--accent-ink)] text-sm font-semibold whitespace-nowrap"
          >
            <Upload className="w-4 h-4" />
            Import Files
          </button>
        </div>
      </div>

      {/* Folder Rail + Search */}
      <div className="flex flex-col md:flex-row md:items-center justify-between gap-3">
        <div className="flex items-center gap-1.5 overflow-x-auto pb-1">
          {folders.map((folder) => {
            const active = selectedFolder === folder;
            return (
              <button
                key={folder}
                type="button"
                onClick={() => {
                  setSelectedFolder(folder);
                  setSelectedIds([]);
                }}
                className={`inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg text-xs font-medium transition-colors whitespace-nowrap shrink-0 min-h-[36px] ${
                  active
                    ? 'bg-[var(--accent)] text-[var(--accent-ink)]'
                    : 'bg-[var(--surface-card)] border border-[var(--border-hairline)] text-[var(--ink-secondary)] hover:text-[var(--ink-primary)]'
                }`}
              >
                {folder === 'Private Vault' ? (
                  <Lock className="w-3.5 h-3.5" />
                ) : folder === 'Favourites' ? (
                  <Star className="w-3.5 h-3.5" />
                ) : (
                  <Folder className="w-3.5 h-3.5" />
                )}
                {folder}
              </button>
            );
          })}
        </div>

        <div className="relative w-full md:w-72 shrink-0">
          <Search className="w-4 h-4 text-[var(--ink-muted)] absolute left-3.5 top-1/2 -translate-y-1/2 pointer-events-none" />
          <label htmlFor="library-search" className="sr-only">
            Search library
          </label>
          <input
            id="library-search"
            type="search"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search full text & tags…"
            className="w-full h-10 pl-10 pr-3 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] text-sm focus:outline-none focus:border-[var(--accent)]"
          />
        </div>
      </div>

      {/* Batch Action Bar */}
      {selectedIds.length > 0 && (
        <div className="flex flex-wrap items-center justify-between gap-3 px-4 py-3 rounded-xl bg-[var(--accent-soft)] border border-[var(--accent)]/30">
          <span className="text-sm font-medium text-[var(--ink-primary)] tabular-nums">
            {selectedIds.length} selected
          </span>
          <div className="flex items-center gap-2">
            {selectedIds.length >= 2 && (
              <button
                type="button"
                onClick={() => {
                  onMergeSelected(selectedIds);
                  setSelectedIds([]);
                }}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-[var(--accent)] text-[var(--accent-ink)] text-xs font-semibold min-h-[36px]"
              >
                <Layers className="w-3.5 h-3.5" />
                Merge Selected
              </button>
            )}
            <button
              type="button"
              onClick={() => {
                onDeleteDocuments(selectedIds);
                setSelectedIds([]);
              }}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-red-600 text-white text-xs font-semibold min-h-[36px]"
            >
              <Trash2 className="w-3.5 h-3.5" />
              Delete
            </button>
            <button
              type="button"
              onClick={() => setSelectedIds([])}
              className="px-3 py-1.5 rounded-lg text-xs font-medium text-[var(--ink-secondary)] hover:text-[var(--ink-primary)] min-h-[36px]"
            >
              Clear
            </button>
          </div>
        </div>
      )}

      {/* Private Vault Gate */}
      {selectedFolder === 'Private Vault' && !vaultUnlocked ? (
        <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-8 max-w-md mx-auto text-center space-y-4">
          <div className="w-12 h-12 rounded-xl bg-[var(--accent-soft)] text-[var(--accent)] flex items-center justify-center mx-auto">
            <Lock className="w-6 h-6" />
          </div>
          <h2 className="font-display text-lg font-bold">Unlock Private Vault</h2>
          <p className="text-sm text-[var(--ink-secondary)]">
            Files in the Private Vault are encrypted at rest with AES-256-GCM using your local passphrase.
          </p>
          <form
            className="space-y-3"
            onSubmit={async (e) => {
              e.preventDefault();
              setVaultError('');
              if (!vaultPassInput.trim()) {
                setVaultError('Enter your vault passphrase.');
                return;
              }
              const ok = await onUnlockVault(vaultPassInput.trim());
              if (!ok) {
                setVaultError('Passphrase did not match your configured vault key.');
              } else {
                setVaultPassInput('');
              }
            }}
          >
            <label htmlFor="vault-pass" className="sr-only">
              Vault passphrase
            </label>
            <input
              id="vault-pass"
              type="password"
              value={vaultPassInput}
              onChange={(e) => setVaultPassInput(e.target.value)}
              placeholder="Enter vault passphrase (or set one now)"
              className="w-full h-11 px-3.5 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-sm"
            />
            {vaultError && <p className="text-xs text-red-600 dark:text-red-400">{vaultError}</p>}
            <button
              type="submit"
              className="w-full h-11 rounded-xl bg-[var(--accent)] hover:bg-[var(--accent-hover)] text-[var(--accent-ink)] text-sm font-semibold"
            >
              Unlock Vault
            </button>
          </form>
        </div>
      ) : (
        <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] overflow-hidden">
          {selectedFolder === 'Private Vault' && vaultUnlocked && (
            <div className="flex items-center justify-between px-4 py-2.5 border-b border-[var(--border-hairline)] bg-[var(--surface-subtle)]">
              <span className="text-xs font-medium text-[var(--ink-secondary)]">
                Vault unlocked for this session
              </span>
              <button
                type="button"
                onClick={onLockVault}
                className="inline-flex items-center gap-1.5 text-xs font-semibold text-[var(--accent)] hover:underline"
              >
                <Lock className="w-3.5 h-3.5" />
                Lock Now
              </button>
            </div>
          )}

          {filtered.length === 0 ? (
            <div className="p-10 text-center">
              <FileText className="w-9 h-9 text-[var(--ink-muted)] mx-auto mb-2.5" strokeWidth={1.5} />
              <p className="text-sm font-medium text-[var(--ink-primary)]">
                No files in {selectedFolder}
              </p>
              <p className="text-xs text-[var(--ink-muted)] mt-1">
                {selectedFolder === 'Private Vault'
                  ? 'Use the lock icon on any file in All Files to move it into AES-256 encrypted storage.'
                  : 'Import PDFs or scan documents to populate this folder.'}
              </p>
            </div>
          ) : (
            <div className="divide-y divide-[var(--border-hairline)]">
              {filtered.map((doc) => {
                const isSelected = selectedIds.includes(doc.id);
                return (
                  <div
                    key={doc.id}
                    className={`flex items-center gap-3 px-4 py-3 hover:bg-[var(--surface-elevated)]/50 transition-colors ${
                      isSelected ? 'bg-[var(--accent-soft)]/60' : ''
                    }`}
                  >
                    <button
                      type="button"
                      aria-label={`Select ${doc.name}`}
                      onClick={() => toggleSelect(doc.id)}
                      className="p-1.5 rounded-lg text-[var(--ink-muted)] hover:text-[var(--ink-primary)] min-w-[36px] min-h-[36px] flex items-center justify-center shrink-0"
                    >
                      {isSelected ? (
                        <CheckSquare className="w-4 h-4 text-[var(--accent)]" />
                      ) : (
                        <Square className="w-4 h-4" />
                      )}
                    </button>

                    <button
                      type="button"
                      onClick={() => onOpenDocument(doc.id)}
                      className="flex-1 min-w-0 text-left py-1"
                    >
                      <div className="font-display font-semibold text-sm text-[var(--ink-primary)] truncate">
                        {doc.name}
                      </div>
                      <div className="flex flex-wrap items-center gap-x-1.5 text-xs text-[var(--ink-muted)] mt-0.5 font-mono tabular-nums">
                        <span>{doc.folder}</span>
                        <span aria-hidden="true">·</span>
                        <span>{doc.pageCount} pages</span>
                        <span aria-hidden="true">·</span>
                        <span>{formatBytes(doc.sizeBytes)}</span>
                        <span aria-hidden="true">·</span>
                        <span>{formatRelativeDate(doc.updatedAt)}</span>
                      </div>
                    </button>

                    <div className="flex items-center gap-1 shrink-0">
                      <button
                        type="button"
                        aria-label={`Favourite ${doc.name}`}
                        onClick={() => onToggleFavourite(doc.id)}
                        className={`p-2 rounded-lg min-w-[38px] min-h-[38px] flex items-center justify-center ${
                          doc.favourite
                            ? 'text-amber-600 dark:text-amber-400'
                            : 'text-[var(--ink-muted)] hover:text-[var(--ink-primary)]'
                        }`}
                      >
                        <Star className="w-4 h-4" fill={doc.favourite ? 'currentColor' : 'none'} />
                      </button>

                      <button
                        type="button"
                        aria-label={
                          doc.inVault
                            ? `Remove ${doc.name} from vault`
                            : `Encrypt ${doc.name} into Private Vault`
                        }
                        onClick={() =>
                          setVaultModalDoc({ id: doc.id, mode: doc.inVault ? 'unlock' : 'lock' })
                        }
                        className="p-2 rounded-lg text-[var(--ink-muted)] hover:text-[var(--ink-primary)] min-w-[38px] min-h-[38px] flex items-center justify-center"
                      >
                        {doc.inVault ? <Unlock className="w-4 h-4" /> : <Lock className="w-4 h-4" />}
                      </button>

                      <button
                        type="button"
                        aria-label={`Download ${doc.name}`}
                        onClick={() => onDownloadDocument(doc.id)}
                        className="p-2 rounded-lg text-[var(--ink-muted)] hover:text-[var(--ink-primary)] min-w-[38px] min-h-[38px] flex items-center justify-center"
                      >
                        <Download className="w-4 h-4" />
                      </button>

                      <button
                        type="button"
                        aria-label={`Delete ${doc.name}`}
                        onClick={() => onDeleteDocuments([doc.id])}
                        className="p-2 rounded-lg text-[var(--ink-muted)] hover:text-red-600 min-w-[38px] min-h-[38px] flex items-center justify-center"
                      >
                        <Trash2 className="w-4 h-4" />
                      </button>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </div>
      )}

      {/* Move to / from AES-256 Vault Dialog */}
      {vaultModalDoc && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label="Private Vault Encryption"
          className="fixed inset-0 z-50 bg-black/50 backdrop-blur-xs flex items-center justify-center p-4"
        >
          <div className="w-full max-w-md rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-6 space-y-4">
            <h3 className="font-display font-bold text-base">
              {vaultModalDoc.mode === 'lock'
                ? 'Encrypt File into Private Vault (AES-256-GCM)'
                : 'Decrypt & Move Back to Library'}
            </h3>
            <p className="text-xs text-[var(--ink-secondary)]">
              {vaultModalDoc.mode === 'lock'
                ? 'Enter a passphrase to encrypt this PDF locally using Web Crypto PBKDF2 + AES-256-GCM.'
                : 'Enter your vault passphrase to decrypt this PDF and return it to your regular library.'}
            </p>
            <form
              className="space-y-3"
              onSubmit={async (e) => {
                e.preventDefault();
                setVaultError('');
                if (!vaultPassInput.trim()) {
                  setVaultError('Passphrase is required.');
                  return;
                }
                try {
                  if (vaultModalDoc.mode === 'lock') {
                    await onMoveToVault(vaultModalDoc.id, vaultPassInput.trim());
                  } else {
                    await onRemoveFromVault(vaultModalDoc.id, vaultPassInput.trim());
                  }
                  setVaultPassInput('');
                  setVaultModalDoc(null);
                } catch {
                  setVaultError('Decryption failed — check your passphrase.');
                }
              }}
            >
              <input
                type="password"
                value={vaultPassInput}
                onChange={(e) => setVaultPassInput(e.target.value)}
                placeholder="Passphrase"
                className="w-full h-11 px-3.5 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-sm"
                autoFocus
              />
              {vaultError && <p className="text-xs text-red-600">{vaultError}</p>}
              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => {
                    setVaultModalDoc(null);
                    setVaultError('');
                  }}
                  className="px-4 py-2 rounded-xl border border-[var(--border-hairline)] text-sm font-medium min-h-[40px]"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="px-4 py-2 rounded-xl bg-[var(--accent)] text-[var(--accent-ink)] text-sm font-semibold min-h-[40px]"
                >
                  {vaultModalDoc.mode === 'lock' ? 'Encrypt & Move' : 'Decrypt & Restore'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}
