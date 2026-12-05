import { useCallback, useEffect, useState } from 'react';
import {
  FileText,
  FolderOpen,
  Grid2x2,
  Home,
  ScanLine,
  Settings,
  ShieldCheck,
} from 'lucide-react';
import { BRAND } from './config/brand';
import type {
  ActiveWorkspaceView,
  AppSettings,
  AppTab,
  EditorMode,
  PdfDocumentMeta,
  QuickRecipe,
  SavedSignature,
  ToolId,
} from './types/workspace';
import {
  deleteDocumentById,
  deleteRecipe,
  deleteSignature,
  downloadBlob,
  getDocumentBytes,
  listDocuments,
  listRecipes,
  listSignatures,
  loadSettings,
  saveDocument,
  saveRecipe,
  saveSettings,
  saveSignature,
} from './engine/storage';
import {
  convertTextToPdf,
  createBundledSamplePdfs,
  createSearchablePdfFromImages,
  mergePdfBuffers,
} from './engine/pdfOperations';
import { inspectPdfDocument, renderPageThumbnail } from './engine/pdfRenderer';
import { decryptBytesAes256, encryptBytesAes256, hashPassphrase } from './engine/crypto';
import { OnboardingFlow } from './components/onboarding/OnboardingFlow';
import { HomeView } from './components/home/HomeView';
import { ToolsCatalogView } from './components/tools/ToolsCatalogView';
import { FilesLibraryView } from './components/files/FilesLibraryView';
import { SettingsView } from './components/settings/SettingsView';
import { PdfWorkspaceViewer } from './components/viewer/PdfWorkspaceViewer';
import { ScannerStudio } from './components/scanner/ScannerStudio';
import { QualityTestHarness } from './components/scanner/QualityTestHarness';
import { OrganizeMergeSplitView } from './components/tools/OrganizeMergeSplitView';
import { RedactAndProtectView } from './components/tools/RedactAndProtectView';
import { CompareView } from './components/tools/CompareView';
import { OptimizeConvertAutomationView } from './components/tools/OptimizeConvertAutomationView';

export default function App() {
  const [settings, setSettings] = useState<AppSettings>(() => {
    const loaded = loadSettings();
    const params = new URLSearchParams(window.location.search);
    if (params.get('autostart') === '1') {
      return { ...loaded, hasCompletedOnboarding: true };
    }
    return loaded;
  });

  const [documents, setDocuments] = useState<PdfDocumentMeta[]>([]);
  const [signatures, setSignatures] = useState<SavedSignature[]>([]);
  const [recipes, setRecipes] = useState<QuickRecipe[]>([]);
  const [loadingLibrary, setLoadingLibrary] = useState(true);
  const [view, setView] = useState<ActiveWorkspaceView>({ type: 'tab', tab: 'home' });
  const [openDocBytes, setOpenDocBytes] = useState<Uint8Array | null>(null);

  // Private Vault session state
  const [vaultPassphrase, setVaultPassphrase] = useState<string | null>(null);

  // Toast / Undo snackbar
  const [toast, setToast] = useState<{
    message: string;
    undoAction?: () => void;
  } | null>(null);

  const showToast = useCallback((message: string, undoAction?: () => void) => {
    setToast({ message, undoAction });
  }, []);

  useEffect(() => {
    if (!toast) return;
    const t = setTimeout(() => setToast(null), toast.undoAction ? 6000 : 3400);
    return () => clearTimeout(t);
  }, [toast]);

  // Apply theme classes & RTL direction to <html>
  useEffect(() => {
    const root = document.documentElement;
    root.classList.remove('dark', 'amoled');
    if (settings.theme === 'dark') root.classList.add('dark');
    if (settings.theme === 'amoled') root.classList.add('dark', 'amoled');
    root.dir = settings.rtlPreview ? 'rtl' : 'ltr';
  }, [settings.theme, settings.rtlPreview]);

  const updateSettings = useCallback((patch: Partial<AppSettings>) => {
    setSettings((prev) => {
      const next = { ...prev, ...patch };
      saveSettings(next);
      return next;
    });
  }, []);

  const seedSamplesIfNeeded = useCallback(async (force = false) => {
    const existing = await listDocuments();
    if (!force && existing.length > 0) {
      setDocuments(existing);
      return;
    }
    const samples = await createBundledSamplePdfs();
    const now = Date.now();
    const created: PdfDocumentMeta[] = [];

    for (let i = 0; i < samples.length; i++) {
      const s = samples[i];
      const meta: PdfDocumentMeta = {
        id: s.id,
        name: s.name,
        folder: s.folder,
        tags: s.tags,
        favourite: s.favourite,
        pinned: s.pinned,
        inVault: false,
        pageCount: s.pageCount,
        sizeBytes: s.bytes.byteLength,
        createdAt: now - (3 - i) * 3600_000,
        updatedAt: now - (3 - i) * 1800_000,
        lastOpenedAt: now - i * 600_000,
        lastPage: 1,
        viewerTheme: 'light',
        bookmarks: [],
        annotations: [],
        extractedText: s.extractedText,
        source: 'sample',
      };
      await saveDocument(meta, s.bytes);
      created.push(meta);
    }

    setDocuments(created);

    // Hydrate page-1 thumbnails progressively without blocking first paint
    (async () => {
      for (const s of samples) {
        const thumb = await renderPageThumbnail(s.bytes, 1, 200).catch(() => '');
        if (!thumb) continue;
        setDocuments((prev) =>
          prev.map((d) => {
            if (d.id !== s.id) return d;
            const patched = { ...d, thumbnailDataUrl: thumb };
            saveDocument(patched);
            return patched;
          })
        );
      }
    })();
  }, []);

  // Initial local hydration
  useEffect(() => {
    (async () => {
      try {
        await seedSamplesIfNeeded(false);
        const [sigs, recs] = await Promise.all([listSignatures(), listRecipes()]);
        setSignatures(sigs);
        setRecipes(recs);
      } finally {
        setLoadingLibrary(false);
      }
    })();
  }, [seedSamplesIfNeeded]);

  const readDecryptedBytes = useCallback(
    async (docId: string): Promise<Uint8Array | null> => {
      const raw = await getDocumentBytes(docId);
      if (!raw) return null;
      const meta = documents.find((d) => d.id === docId);
      if (meta?.inVault && meta.isEncryptedVault && meta.vaultSalt && meta.vaultIv) {
        if (!vaultPassphrase) return null;
        return decryptBytesAes256(raw, vaultPassphrase, meta.vaultSalt, meta.vaultIv);
      }
      return raw;
    },
    [documents, vaultPassphrase]
  );

  const handleOpenDocument = useCallback(
    async (docId: string, initialMode: EditorMode = 'view') => {
      const meta = documents.find((d) => d.id === docId);
      if (!meta) return;
      if (meta.inVault && !vaultPassphrase) {
        showToast('Unlock Private Vault in Files first.');
        setView({ type: 'tab', tab: 'files' });
        return;
      }
      const bytes = await readDecryptedBytes(docId);
      if (!bytes) {
        showToast('Unable to load local PDF binary.');
        return;
      }
      const updatedMeta = { ...meta, lastOpenedAt: Date.now() };
      await saveDocument(updatedMeta);
      setDocuments((prev) => prev.map((d) => (d.id === docId ? updatedMeta : d)));
      setOpenDocBytes(bytes);
      setView({ type: 'viewer', docId, initialMode });
    },
    [documents, vaultPassphrase, readDecryptedBytes, showToast]
  );

  const createOrUpdatePdfInLibrary = useCallback(
    async (
      targetDocId: string | null,
      name: string,
      bytes: Uint8Array,
      openAfter = false,
      extra?: Partial<PdfDocumentMeta>
    ) => {
      const [inspected, thumb] = await Promise.all([
        inspectPdfDocument(bytes).catch(() => ({
          pageCount: 1,
          extractedText: '',
        })),
        renderPageThumbnail(bytes, 1, 200).catch(() => ''),
      ]);

      const now = Date.now();
      const existing = targetDocId ? documents.find((d) => d.id === targetDocId) : undefined;
      const id = existing ? existing.id : `doc-${now}-${Math.random().toString(36).slice(2, 6)}`;

      const meta: PdfDocumentMeta = {
        id,
        name: name.endsWith('.pdf') ? name : `${name}.pdf`,
        folder: existing?.folder ?? extra?.folder ?? 'Personal',
        tags: existing?.tags ?? extra?.tags ?? ['Local'],
        favourite: existing?.favourite ?? false,
        pinned: existing?.pinned ?? false,
        inVault: existing?.inVault ?? false,
        isEncryptedVault: existing?.isEncryptedVault,
        vaultSalt: existing?.vaultSalt,
        vaultIv: existing?.vaultIv,
        pageCount: inspected.pageCount,
        sizeBytes: bytes.byteLength,
        createdAt: existing?.createdAt ?? now,
        updatedAt: now,
        lastOpenedAt: now,
        lastPage: existing?.lastPage ?? 1,
        viewerTheme: existing?.viewerTheme ?? settings.defaultViewerTheme,
        bookmarks: existing?.bookmarks ?? [],
        annotations: extra?.annotations ?? existing?.annotations ?? [],
        extractedText: settings.enableFullTextIndex
          ? extra?.extractedText || inspected.extractedText
          : '',
        source: existing?.source ?? extra?.source ?? 'created',
        thumbnailDataUrl: thumb || existing?.thumbnailDataUrl,
        ...extra,
      };

      let storeBytes = bytes;
      if (meta.inVault && vaultPassphrase) {
        const enc = await encryptBytesAes256(bytes, vaultPassphrase);
        storeBytes = enc.ciphertext;
        meta.isEncryptedVault = true;
        meta.vaultSalt = enc.saltBase64;
        meta.vaultIv = enc.ivBase64;
      }

      await saveDocument(meta, storeBytes);
      setDocuments((prev) => {
        const filtered = prev.filter((d) => d.id !== id);
        return [meta, ...filtered];
      });

      if (openAfter) {
        setOpenDocBytes(bytes);
        setView({ type: 'viewer', docId: id, initialMode: 'view' });
      }
    },
    [documents, settings.defaultViewerTheme, settings.enableFullTextIndex, vaultPassphrase]
  );

  const handleImportFiles = useCallback(
    async (files: FileList) => {
      let importedCount = 0;
      for (const file of Array.from(files)) {
        const lower = file.name.toLowerCase();
        if (lower.endsWith('.pdf')) {
          const buf = new Uint8Array(await file.arrayBuffer());
          await createOrUpdatePdfInLibrary(null, file.name, buf, false, {
            source: 'imported',
            folder: 'Imported',
          });
          importedCount++;
        } else if (file.type.startsWith('image/')) {
          const dataUrl = await new Promise<string>((resolve) => {
            const r = new FileReader();
            r.onload = () => resolve(String(r.result));
            r.readAsDataURL(file);
          });
          const pdfBytes = await createSearchablePdfFromImages([{ dataUrl }], 'a4');
          await createOrUpdatePdfInLibrary(
            null,
            `${file.name.replace(/\.[^.]+$/, '')}.pdf`,
            pdfBytes,
            false,
            { source: 'imported', folder: 'Imported', tags: ['Image'] }
          );
          importedCount++;
        } else if (lower.endsWith('.txt') || lower.endsWith('.md') || lower.endsWith('.csv')) {
          const text = await file.text();
          const mode = lower.endsWith('.md') ? 'markdown' : lower.endsWith('.csv') ? 'csv' : 'text';
          const pdfBytes = await convertTextToPdf(file.name, text, mode);
          await createOrUpdatePdfInLibrary(
            null,
            `${file.name.replace(/\.[^.]+$/, '')}.pdf`,
            pdfBytes,
            false,
            { source: 'imported', folder: 'Imported', extractedText: text }
          );
          importedCount++;
        }
      }
      if (importedCount > 0) {
        showToast(`Imported ${importedCount} file${importedCount === 1 ? '' : 's'} locally.`);
      }
    },
    [createOrUpdatePdfInLibrary, showToast]
  );

  const handleDeleteDocuments = useCallback(
    async (ids: string[]) => {
      const backups: Array<{ meta: PdfDocumentMeta; bytes: Uint8Array | null }> = [];
      for (const id of ids) {
        const meta = documents.find((d) => d.id === id);
        if (meta) {
          const bytes = await getDocumentBytes(id);
          backups.push({ meta, bytes });
        }
        await deleteDocumentById(id);
      }
      setDocuments((prev) => prev.filter((d) => !ids.includes(d.id)));
      showToast(`Deleted ${ids.length} document${ids.length === 1 ? '' : 's'}.`, async () => {
        for (const b of backups) {
          await saveDocument(b.meta, b.bytes ?? undefined);
        }
        const refreshed = await listDocuments();
        setDocuments(refreshed);
      });
    },
    [documents, showToast]
  );

  const handleMoveToVault = useCallback(
    async (docId: string, passphrase: string) => {
      const meta = documents.find((d) => d.id === docId);
      const raw = await getDocumentBytes(docId);
      if (!meta || !raw) return;

      const hash = await hashPassphrase(passphrase);
      if (!settings.vaultPinHash) {
        updateSettings({ vaultPinHash: hash });
      }
      const enc = await encryptBytesAes256(raw, passphrase);
      const updated: PdfDocumentMeta = {
        ...meta,
        inVault: true,
        isEncryptedVault: true,
        vaultSalt: enc.saltBase64,
        vaultIv: enc.ivBase64,
        thumbnailDataUrl: undefined, // Privacy: no thumbnail for vaulted files
      };
      await saveDocument(updated, enc.ciphertext);
      setVaultPassphrase(passphrase);
      setDocuments((prev) => prev.map((d) => (d.id === docId ? updated : d)));
      showToast(`Encrypted "${meta.name}" into Private Vault (AES-256-GCM).`);
    },
    [documents, settings.vaultPinHash, updateSettings, showToast]
  );

  const handleRemoveFromVault = useCallback(
    async (docId: string, passphrase: string) => {
      const meta = documents.find((d) => d.id === docId);
      const raw = await getDocumentBytes(docId);
      if (!meta || !raw || !meta.vaultSalt || !meta.vaultIv) return;
      const plain = await decryptBytesAes256(raw, passphrase, meta.vaultSalt, meta.vaultIv);
      const thumb = await renderPageThumbnail(plain, 1, 200).catch(() => '');
      const updated: PdfDocumentMeta = {
        ...meta,
        inVault: false,
        isEncryptedVault: false,
        vaultSalt: undefined,
        vaultIv: undefined,
        thumbnailDataUrl: thumb,
      };
      await saveDocument(updated, plain);
      setDocuments((prev) => prev.map((d) => (d.id === docId ? updated : d)));
      showToast(`Restored "${meta.name}" to your library.`);
    },
    [documents, showToast]
  );

  const handleUnlockVault = useCallback(
    async (passphrase: string): Promise<boolean> => {
      const hash = await hashPassphrase(passphrase);
      if (!settings.vaultPinHash) {
        updateSettings({ vaultPinHash: hash });
        setVaultPassphrase(passphrase);
        showToast('Private Vault passphrase configured and unlocked.');
        return true;
      }
      if (hash === settings.vaultPinHash) {
        setVaultPassphrase(passphrase);
        showToast('Private Vault unlocked for this session.');
        return true;
      }
      return false;
    },
    [settings.vaultPinHash, updateSettings, showToast]
  );

  const handleToggleFlag = useCallback(
    async (docId: string, field: 'favourite' | 'pinned') => {
      const meta = documents.find((d) => d.id === docId);
      if (!meta) return;
      const updated = { ...meta, [field]: !meta[field] };
      await saveDocument(updated);
      setDocuments((prev) => prev.map((d) => (d.id === docId ? updated : d)));
    },
    [documents]
  );

  // First-run Onboarding Gate
  if (!settings.hasCompletedOnboarding) {
    return <OnboardingFlow onComplete={() => updateSettings({ hasCompletedOnboarding: true })} />;
  }

  // Fullscreen PDF Viewer / Editor Mode
  if (view.type === 'viewer' && openDocBytes) {
    const activeDoc = documents.find((d) => d.id === view.docId);
    if (activeDoc) {
      return (
        <>
          <PdfWorkspaceViewer
            doc={activeDoc}
            bytes={openDocBytes}
            initialMode={view.initialMode}
            settings={settings}
            signatures={signatures}
            onBack={() => {
              setView({ type: 'tab', tab: 'home' });
              setOpenDocBytes(null);
            }}
            onSaveDocument={async (nextBytes, metaPatch, asCopy) => {
              await createOrUpdatePdfInLibrary(
                asCopy ? null : activeDoc.id,
                asCopy ? `${activeDoc.name.replace(/\.pdf$/i, '')} (Copy).pdf` : activeDoc.name,
                nextBytes,
                false,
                metaPatch
              );
              if (!asCopy) setOpenDocBytes(nextBytes);
            }}
            onUpdateMetaOnly={(metaPatch) => {
              const updated = { ...activeDoc, ...metaPatch };
              saveDocument(updated);
              setDocuments((prev) => prev.map((d) => (d.id === activeDoc.id ? updated : d)));
            }}
            onSaveSignature={async (sig) => {
              await saveSignature(sig);
              setSignatures((prev) => [sig, ...prev]);
            }}
            onOpenTool={(toolId, docId) => setView({ type: 'tool', toolId, docId })}
            onToast={showToast}
          />
          {toast && (
            <div
              role="status"
              className="fixed bottom-6 right-6 z-50 px-4 py-2.5 rounded-xl bg-slate-900 text-white text-xs font-medium shadow-lg"
            >
              {toast.message}
            </div>
          )}
        </>
      );
    }
  }

  const activeTab: AppTab = view.type === 'tab' ? view.tab : 'tools';

  const navItems: Array<{ id: AppTab; label: string; icon: typeof Home; isPrimary?: boolean }> = [
    { id: 'home', label: 'Home', icon: Home },
    { id: 'tools', label: 'Tools', icon: Grid2x2 },
    { id: 'scan', label: 'Scan', icon: ScanLine, isPrimary: true },
    { id: 'files', label: 'Files', icon: FolderOpen },
    { id: 'settings', label: 'Settings', icon: Settings },
  ];

  return (
    <div className="min-h-screen flex flex-col md:flex-row bg-[var(--surface-canvas)] text-[var(--ink-primary)]">
      {/* Desktop / Tablet Left Navigation Rail */}
      <aside className="hidden md:flex md:w-60 lg:w-64 flex-col border-r border-[var(--border-hairline)] bg-[var(--surface-card)] shrink-0 sticky top-0 h-screen">
        <div className="h-16 px-5 flex items-center gap-2.5 border-b border-[var(--border-hairline)]">
          <div className="w-8 h-8 rounded-lg bg-[var(--accent)] text-[var(--accent-ink)] flex items-center justify-center shrink-0">
            <FileText className="w-4 h-4" strokeWidth={2.2} />
          </div>
          <span className="font-display font-bold text-base tracking-tight whitespace-nowrap">
            {BRAND.appName}
          </span>
        </div>

        <nav aria-label="Main navigation" className="flex-1 p-3 space-y-1">
          {navItems.map((item) => {
            const Icon = item.icon;
            const isActive = view.type === 'tab' && view.tab === item.id;
            return (
              <button
                key={item.id}
                type="button"
                aria-current={isActive ? 'page' : undefined}
                onClick={() => setView({ type: 'tab', tab: item.id })}
                className={`w-full flex items-center gap-3 px-3.5 py-2.5 rounded-xl text-sm font-medium transition-colors min-h-[44px] whitespace-nowrap ${
                  item.isPrimary && !isActive
                    ? 'bg-[var(--accent)] text-[var(--accent-ink)] hover:bg-[var(--accent-hover)] my-2 font-semibold'
                    : isActive
                    ? 'bg-[var(--accent-soft)] text-[var(--accent)] font-semibold'
                    : 'text-[var(--ink-secondary)] hover:bg-[var(--surface-elevated)] hover:text-[var(--ink-primary)]'
                }`}
              >
                <Icon className="w-4 h-4 shrink-0" />
                <span>{item.label}</span>
              </button>
            );
          })}
        </nav>

        <div className="p-4 border-t border-[var(--border-hairline)]">
          <div className="flex items-start gap-2.5 text-xs text-[var(--ink-muted)] leading-relaxed">
            <ShieldCheck className="w-4 h-4 text-[var(--accent)] shrink-0 mt-0.5" />
            <span>{BRAND.privacyStatement}</span>
          </div>
        </div>
      </aside>

      {/* Mobile Compact Top Header */}
      <header className="md:hidden sticky top-0 z-30 h-13 px-4 border-b border-[var(--border-hairline)] bg-[var(--surface-card)]/95 backdrop-blur-md flex items-center justify-between">
        <div className="flex items-center gap-2">
          <div className="w-7 h-7 rounded-lg bg-[var(--accent)] text-[var(--accent-ink)] flex items-center justify-center">
            <FileText className="w-3.5 h-3.5" />
          </div>
          <span className="font-display font-bold text-sm tracking-tight">{BRAND.appName}</span>
        </div>
        <span className="text-[11px] font-mono text-[var(--ink-muted)]">Offline</span>
      </header>

      {/* Main Content Area */}
      <main className="flex-1 min-w-0 pb-20 md:pb-8">
        {view.type === 'tab' && view.tab === 'home' && (
          <HomeView
            documents={documents}
            loading={loadingLibrary}
            onOpenDocument={(id) => handleOpenDocument(id, 'view')}
            onImportFiles={handleImportFiles}
            onOpenScanner={() => setView({ type: 'tab', tab: 'scan' })}
            onOpenTool={(toolId, docId) => setView({ type: 'tool', toolId, docId })}
            onToggleFavourite={(id) => handleToggleFlag(id, 'favourite')}
            onTogglePin={(id) => handleToggleFlag(id, 'pinned')}
          />
        )}

        {view.type === 'tab' && view.tab === 'tools' && (
          <ToolsCatalogView
            documents={documents}
            onOpenTool={(toolId, docId) => setView({ type: 'tool', toolId, docId })}
            onOpenViewerMode={(docId, mode) => handleOpenDocument(docId, mode)}
            onOpenScanner={() => setView({ type: 'tab', tab: 'scan' })}
          />
        )}

        {view.type === 'tab' && view.tab === 'scan' && (
          <ScannerStudio
            onSaveScannedPdf={async (name, bytes, extractedText) => {
              await createOrUpdatePdfInLibrary(null, name, bytes, true, {
                folder: 'Scans',
                tags: ['Scanned', 'Searchable'],
                source: 'scanned',
                extractedText,
              });
              showToast(`Saved searchable scan "${name}".`);
            }}
            onToast={(m) => showToast(m)}
          />
        )}

        {view.type === 'tab' && view.tab === 'files' && (
          <FilesLibraryView
            documents={documents}
            vaultUnlocked={vaultPassphrase !== null}
            onUnlockVault={handleUnlockVault}
            onLockVault={() => {
              setVaultPassphrase(null);
              showToast('Private Vault locked.');
            }}
            onMoveToVault={handleMoveToVault}
            onRemoveFromVault={handleRemoveFromVault}
            onOpenDocument={(id) => handleOpenDocument(id, 'view')}
            onDeleteDocuments={handleDeleteDocuments}
            onDownloadDocument={async (id) => {
              const meta = documents.find((d) => d.id === id);
              const bytes = await readDecryptedBytes(id);
              if (meta && bytes) {
                downloadBlob(new Blob([bytes as unknown as BlobPart], { type: 'application/pdf' }), meta.name);
              }
            }}
            onMergeSelected={async (ids) => {
              const buffers: Uint8Array[] = [];
              for (const id of ids) {
                const b = await readDecryptedBytes(id);
                if (b) buffers.push(b);
              }
              if (buffers.length >= 2) {
                const merged = await mergePdfBuffers(buffers);
                await createOrUpdatePdfInLibrary(null, 'Batch Merged.pdf', merged, true);
                showToast(`Merged ${buffers.length} selected PDFs.`);
              }
            }}
            onImportFiles={handleImportFiles}
            onToggleFavourite={(id) => handleToggleFlag(id, 'favourite')}
          />
        )}

        {view.type === 'tab' && view.tab === 'settings' && (
          <SettingsView
            settings={settings}
            signatures={signatures}
            onUpdateSettings={updateSettings}
            onDeleteSignature={async (id) => {
              await deleteSignature(id);
              setSignatures((prev) => prev.filter((s) => s.id !== id));
              showToast('Deleted saved signature.');
            }}
            onOpenTool={(toolId) => setView({ type: 'tool', toolId })}
            onResetSampleLibrary={async () => {
              await seedSamplesIfNeeded(true);
              showToast('Restored bundled sample PDF library.');
            }}
          />
        )}

        {view.type === 'tool' && view.toolId === 'quality-harness' && (
          <QualityTestHarness onBack={() => setView({ type: 'tab', tab: 'tools' })} />
        )}

        {view.type === 'tool' &&
          (view.toolId === 'organize' || view.toolId === 'merge' || view.toolId === 'split') && (
            <OrganizeMergeSplitView
              mode={view.toolId}
              documents={documents}
              initialDocId={view.docId}
              getBytes={readDecryptedBytes}
              onSaveNewOrUpdated={createOrUpdatePdfInLibrary}
              onBack={() => setView({ type: 'tab', tab: 'tools' })}
              onToast={(m) => showToast(m)}
            />
          )}

        {view.type === 'tool' && (view.toolId === 'redact' || view.toolId === 'protect') && (
          <RedactAndProtectView
            mode={view.toolId}
            documents={documents}
            initialDocId={view.docId}
            getBytes={readDecryptedBytes}
            onSaveNewOrUpdated={createOrUpdatePdfInLibrary}
            onMoveToVault={handleMoveToVault}
            onBack={() => setView({ type: 'tab', tab: 'tools' })}
            onToast={(m) => showToast(m)}
          />
        )}

        {view.type === 'tool' && view.toolId === 'compare' && (
          <CompareView
            documents={documents}
            getBytes={readDecryptedBytes}
            onSaveReport={(name, bytes) => createOrUpdatePdfInLibrary(null, name, bytes, true)}
            onBack={() => setView({ type: 'tab', tab: 'tools' })}
            onToast={(m) => showToast(m)}
          />
        )}

        {view.type === 'tool' &&
          (view.toolId === 'compress' ||
            view.toolId === 'watermark' ||
            view.toolId === 'page-numbers' ||
            view.toolId === 'convert-in' ||
            view.toolId === 'convert-out' ||
            view.toolId === 'templates' ||
            view.toolId === 'recipes' ||
            view.toolId === 'accessibility') && (
            <OptimizeConvertAutomationView
              toolId={view.toolId}
              documents={documents}
              recipes={recipes}
              initialDocId={view.docId}
              getBytes={readDecryptedBytes}
              onSavePdf={createOrUpdatePdfInLibrary}
              onSaveRecipe={async (r) => {
                await saveRecipe(r);
                setRecipes((prev) => [r, ...prev]);
              }}
              onDeleteRecipe={async (id) => {
                await deleteRecipe(id);
                setRecipes((prev) => prev.filter((r) => r.id !== id));
              }}
              onBack={() => setView({ type: 'tab', tab: 'tools' })}
              onToast={(m) => showToast(m)}
            />
          )}
      </main>

      {/* Mobile Fixed Bottom Navigation Bar (5 destinations, center Scan primary action) */}
      <nav
        aria-label="Mobile navigation"
        className="md:hidden fixed bottom-0 left-0 right-0 z-40 h-16 bg-[var(--surface-card)]/95 backdrop-blur-md border-t border-[var(--border-hairline)] grid grid-cols-5 items-center px-1"
      >
        {navItems.map((item) => {
          const Icon = item.icon;
          const isActive = activeTab === item.id && view.type === 'tab';
          if (item.isPrimary) {
            return (
              <button
                key={item.id}
                type="button"
                aria-label="Scan document"
                onClick={() => setView({ type: 'tab', tab: 'scan' })}
                className="flex flex-col items-center justify-center"
              >
                <span className="w-11 h-11 rounded-2xl bg-[var(--accent)] text-[var(--accent-ink)] flex items-center justify-center shadow-sm">
                  <Icon className="w-5 h-5" />
                </span>
              </button>
            );
          }
          return (
            <button
              key={item.id}
              type="button"
              aria-current={isActive ? 'page' : undefined}
              onClick={() => setView({ type: 'tab', tab: item.id })}
              className={`flex flex-col items-center justify-center gap-0.5 min-h-[48px] ${
                isActive ? 'text-[var(--accent)] font-semibold' : 'text-[var(--ink-muted)]'
              }`}
            >
              <Icon className="w-5 h-5" strokeWidth={isActive ? 2.2 : 1.8} />
              <span className="text-[10px] tracking-tight">{item.label}</span>
            </button>
          );
        })}
      </nav>

      {/* Global Toast / Undo Snackbar */}
      {toast && (
        <div
          role="status"
          className="fixed bottom-20 md:bottom-6 right-4 md:right-6 z-50 px-4 py-3 rounded-xl bg-slate-900 text-white text-xs font-medium shadow-lg flex items-center gap-3 max-w-sm"
        >
          <span className="flex-1">{toast.message}</span>
          {toast.undoAction && (
            <button
              type="button"
              onClick={() => {
                toast.undoAction?.();
                setToast(null);
              }}
              className="text-blue-400 font-semibold hover:underline shrink-0"
            >
              Undo
            </button>
          )}
        </div>
      )}
    </div>
  );
}
