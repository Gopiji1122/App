import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  ArrowLeft,
  ArrowUpRight,
  Bookmark,
  BookOpen,
  Check,
  ChevronLeft,
  ChevronRight,
  Circle,
  Copy,
  Download,
  Eraser,
  FileEdit,
  FileSignature,
  Highlighter,
  ImagePlus,
  Info,
  LayoutGrid,
  MessageSquare,
  Minus,
  MousePointer2,
  Pen,
  Plus,
  Printer,
  Redo2,
  Ruler,
  Save,
  Search,
  Sidebar,
  Square,
  Stamp,
  StickyNote,
  Strikethrough,
  Type,
  Underline,
  Undo2,
  Volume2,
  VolumeX,
  X,
} from 'lucide-react';
import type {
  AnnotationType,
  AppSettings,
  BookmarkItem,
  EditorMode,
  PdfAnnotation,
  PdfDocumentMeta,
  SavedSignature,
  ToolId,
  ViewerLayout,
  ViewerTheme,
} from '../../types/workspace';
import {
  canRedo,
  canUndo,
  createHistory,
  isHistoryDirty,
  markHistorySaved,
  pushHistory,
  redoHistory,
  undoHistory,
} from '../../engine/commandHistory';
import {
  destroyPdfProxy,
  inspectPdfDocument,
  loadPdfProxy,
  renderPdfPageToCanvas,
  type ExtractedWordBox,
} from '../../engine/pdfRenderer';
import { bakeAnnotationsIntoPdf } from '../../engine/pdfOperations';
import { extractSmartEntities } from '../../engine/ocrLayout';
import {
  clearRecoveryDraft,
  downloadBlob,
  formatBytes,
  loadRecoveryDraft,
  saveRecoveryDraft,
} from '../../engine/storage';
import { FormsSidebarPanel } from './FormsSidebarPanel';
import { SignatureStudioModal } from './SignatureStudioModal';

interface PdfWorkspaceViewerProps {
  doc: PdfDocumentMeta;
  bytes: Uint8Array;
  initialMode?: EditorMode;
  settings: AppSettings;
  signatures: SavedSignature[];
  onBack: () => void;
  onSaveDocument: (
    nextBytes: Uint8Array,
    metaPatch: Partial<PdfDocumentMeta>,
    asCopy?: boolean
  ) => Promise<void>;
  onUpdateMetaOnly: (metaPatch: Partial<PdfDocumentMeta>) => void;
  onSaveSignature: (sig: SavedSignature) => void;
  onOpenTool: (toolId: ToolId, docId: string) => void;
  onToast: (message: string) => void;
}

type ActiveTool =
  | 'select'
  | 'highlight'
  | 'underline'
  | 'strikethrough'
  | 'pen'
  | 'rect'
  | 'ellipse'
  | 'arrow'
  | 'text'
  | 'note'
  | 'stamp'
  | 'measure'
  | 'eraser';

const ANNOTATION_COLORS = ['#facc15', '#2563eb', '#dc2626', '#16a34a', '#0f172a'];
const STAMP_PRESETS = ['APPROVED', 'CONFIDENTIAL', 'DRAFT', 'REVIEWED', 'FINAL'];

export function PdfWorkspaceViewer({
  doc,
  bytes,
  initialMode = 'view',
  settings,
  signatures,
  onBack,
  onSaveDocument,
  onUpdateMetaOnly,
  onSaveSignature,
  onOpenTool,
  onToast,
}: PdfWorkspaceViewerProps) {
  const [workingBytes, setWorkingBytes] = useState<Uint8Array>(bytes);
  const [mode, setMode] = useState<EditorMode>(initialMode);
  const [layout, setLayout] = useState<ViewerLayout>(settings.defaultViewerLayout);
  const [viewerTheme, setViewerTheme] = useState<ViewerTheme>(
    doc.viewerTheme ?? settings.defaultViewerTheme
  );
  const [zoom, setZoom] = useState<number>(1.2);
  const [brightness, setBrightness] = useState<number>(100);
  const [currentPage, setCurrentPage] = useState<number>(Math.max(1, doc.lastPage || 1));
  const [pageCount, setPageCount] = useState<number>(doc.pageCount || 1);
  const [sidebarTab, setSidebarTab] = useState<'none' | 'pages' | 'bookmarks' | 'comments' | 'info' | 'forms'>(
    initialMode === 'forms' ? 'forms' : 'pages'
  );

  // Search & text extraction
  const [searchOpen, setSearchOpen] = useState(false);
  const [searchTerm, setSearchTerm] = useState('');
  const [wordBoxes, setWordBoxes] = useState<ExtractedWordBox[]>([]);
  const [pageTexts, setPageTexts] = useState<string[]>([]);
  const [pdfMetadata, setPdfMetadata] = useState<Record<string, string>>({});
  const [matchIndex, setMatchIndex] = useState(0);

  // Reading mode typography
  const [readingFontSize, setReadingFontSize] = useState(17);
  const [readingLineHeight, setReadingLineHeight] = useState(1.7);

  // TTS Read Aloud
  const [speaking, setSpeaking] = useState(false);
  const [speechRate, setSpeechRate] = useState(1.0);

  // Undo/Redo Command History for annotations
  const [history, setHistory] = useState(() => createHistory<PdfAnnotation[]>(doc.annotations ?? []));
  const [recoveryDraft, setRecoveryDraft] = useState<PdfAnnotation[] | null>(null);

  // Active annotation tool & drawing state
  const [activeTool, setActiveTool] = useState<ActiveTool>(
    initialMode === 'annotate' ? 'highlight' : initialMode === 'edit' ? 'text' : 'select'
  );
  const [toolColor, setToolColor] = useState<string>('#facc15');
  const [stampText, setStampText] = useState<string>('APPROVED');
  const [draftAnn, setDraftAnn] = useState<PdfAnnotation | null>(null);
  const [selectedAnnId, setSelectedAnnId] = useState<string | null>(null);
  const [replyDraft, setReplyDraft] = useState('');
  const [showSignModal, setShowSignModal] = useState(initialMode === 'sign');
  const [saving, setSaving] = useState(false);

  // PDF.js proxy state so rendering runs deterministically once loaded
  const [pdfProxy, setPdfProxy] = useState<Awaited<ReturnType<typeof loadPdfProxy>> | null>(null);
  const [renderingPages, setRenderingPages] = useState(true);
  const canvasMapRef = useRef<Map<number, HTMLCanvasElement>>(new Map());
  const imageInsertRef = useRef<HTMLInputElement>(null);
  const onToastRef = useRef(onToast);
  onToastRef.current = onToast;
  const onUpdateMetaRef = useRef(onUpdateMetaOnly);
  onUpdateMetaRef.current = onUpdateMetaOnly;

  // Sync workingBytes when parent updates document bytes
  useEffect(() => {
    setWorkingBytes(bytes);
  }, [bytes]);

  // Check for autosaved recovery draft on mount
  useEffect(() => {
    loadRecoveryDraft(doc.id).then((draft) => {
      if (draft && draft.annotations.length > 0 && JSON.stringify(draft.annotations) !== JSON.stringify(doc.annotations)) {
        setRecoveryDraft(draft.annotations);
      }
    });
  }, [doc.id, doc.annotations]);

  // Load PDF proxy & inspect text/boxes/metadata locally
  useEffect(() => {
    let cancelled = false;
    let loadedProxy: Awaited<ReturnType<typeof loadPdfProxy>> | null = null;

    (async () => {
      setRenderingPages(true);
      try {
        loadedProxy = await loadPdfProxy(workingBytes);
        if (cancelled) {
          await destroyPdfProxy(loadedProxy);
          return;
        }
        setPdfProxy(loadedProxy);
        setPageCount(loadedProxy.numPages);
        setCurrentPage((p) => Math.min(Math.max(1, p), loadedProxy!.numPages));

        const inspected = await inspectPdfDocument(workingBytes);
        if (!cancelled) {
          setWordBoxes(inspected.words);
          setPageTexts(inspected.pageTexts);
          setPdfMetadata(inspected.metadata);
        }
      } catch (err) {
        console.error('Failed to open PDF', err);
        if (!cancelled) onToastRef.current('Unable to parse PDF bytes.');
      }
    })();

    return () => {
      cancelled = true;
      setPdfProxy(null);
      if (loadedProxy) destroyPdfProxy(loadedProxy).catch(() => {});
    };
  }, [workingBytes]);

  // Determine which pages are currently visible
  const visiblePages = useMemo(() => {
    if (layout === 'continuous') {
      return Array.from({ length: pageCount }, (_, i) => i + 1);
    }
    if (layout === 'spread') {
      const start = currentPage % 2 === 0 ? Math.max(1, currentPage - 1) : currentPage;
      const list = [start];
      if (start + 1 <= pageCount) list.push(start + 1);
      return list;
    }
    if (layout === 'single') {
      return [currentPage];
    }
    return [];
  }, [layout, pageCount, currentPage]);

  // Render visible pages onto their canvases cleanly whenever proxy, visible pages, or zoom change
  useEffect(() => {
    if (layout === 'reading' || !pdfProxy) return;
    let cancelled = false;
    const renderAll = async () => {
      for (const p of visiblePages) {
        if (cancelled) return;
        const canvas = canvasMapRef.current.get(p);
        if (!canvas) continue;
        try {
          await renderPdfPageToCanvas(pdfProxy, p, canvas, zoom);
        } catch {
          // Ignore superseded render task
        }
      }
      if (!cancelled) setRenderingPages(false);
    };
    const raf = requestAnimationFrame(() => {
      renderAll();
    });
    return () => {
      cancelled = true;
      cancelAnimationFrame(raf);
    };
  }, [pdfProxy, visiblePages, zoom, layout]);

  // Autosave dirty annotations to recovery store every 2s
  const dirty = isHistoryDirty(history);
  useEffect(() => {
    if (!dirty) return;
    const timer = setTimeout(() => {
      saveRecoveryDraft(doc.id, history.present);
    }, 1800);
    return () => clearTimeout(timer);
  }, [dirty, doc.id, history.present]);

  // Persist last read page & per-document theme quietly only when changed
  useEffect(() => {
    if (currentPage === doc.lastPage && viewerTheme === doc.viewerTheme) return;
    const timer = setTimeout(() => {
      onUpdateMetaRef.current({ lastPage: currentPage, viewerTheme });
    }, 500);
    return () => clearTimeout(timer);
  }, [currentPage, viewerTheme, doc.lastPage, doc.viewerTheme]);

  // Keyboard shortcuts (Ctrl+Z, Ctrl+Y, Ctrl+F, +/-, arrows)
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      const tag = (e.target as HTMLElement)?.tagName;
      if (tag === 'INPUT' || tag === 'TEXTAREA') return;
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'z') {
        e.preventDefault();
        if (e.shiftKey) setHistory((h) => redoHistory(h));
        else setHistory((h) => undoHistory(h));
      } else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'y') {
        e.preventDefault();
        setHistory((h) => redoHistory(h));
      } else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'f') {
        e.preventDefault();
        setSearchOpen(true);
      } else if (e.key === '=' || e.key === '+') {
        setZoom((z) => Math.min(3, +(z + 0.15).toFixed(2)));
      } else if (e.key === '-') {
        setZoom((z) => Math.max(0.5, +(z - 0.15).toFixed(2)));
      } else if (e.key === 'ArrowRight') {
        setCurrentPage((p) => Math.min(pageCount, p + 1));
      } else if (e.key === 'ArrowLeft') {
        setCurrentPage((p) => Math.max(1, p - 1));
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [pageCount]);

  // Stop speech synthesis on unmount
  useEffect(() => {
    return () => {
      if (typeof window !== 'undefined' && 'speechSynthesis' in window) {
        window.speechSynthesis.cancel();
      }
    };
  }, []);

  // Search matches across extracted word boxes
  const searchMatches = useMemo(() => {
    const q = searchTerm.trim().toLowerCase();
    if (!q) return [];
    return wordBoxes.filter((w) => w.text.toLowerCase().includes(q));
  }, [wordBoxes, searchTerm]);

  const smartEntities = useMemo(
    () => extractSmartEntities(pageTexts.join('\n')),
    [pageTexts]
  );

  const commitAnnotation = useCallback((ann: PdfAnnotation) => {
    setHistory((h) => pushHistory(h, [...h.present, ann]));
    setSelectedAnnId(ann.id);
  }, []);

  const removeAnnotation = useCallback((id: string) => {
    setHistory((h) => pushHistory(h, h.present.filter((a) => a.id !== id)));
    setSelectedAnnId((cur) => (cur === id ? null : cur));
  }, []);

  const toggleAnnotationStatus = useCallback((id: string) => {
    setHistory((h) =>
      pushHistory(
        h,
        h.present.map((a) =>
          a.id === id ? { ...a, status: a.status === 'resolved' ? 'open' : 'resolved' } : a
        )
      )
    );
  }, []);

  const addReply = useCallback(
    (annId: string) => {
      if (!replyDraft.trim()) return;
      setHistory((h) =>
        pushHistory(
          h,
          h.present.map((a) =>
            a.id === annId
              ? {
                  ...a,
                  replies: [
                    ...(a.replies ?? []),
                    {
                      id: `rep-${Date.now()}`,
                      author: settings.authorName || 'User',
                      text: replyDraft.trim(),
                      createdAt: Date.now(),
                    },
                  ],
                }
              : a
          )
        )
      );
      setReplyDraft('');
    },
    [replyDraft, settings.authorName]
  );

  // Pointer drawing handlers on a page overlay
  const startOverlayInteraction = (page: number, e: React.PointerEvent<HTMLDivElement>) => {
    if (mode === 'view' || activeTool === 'select' || activeTool === 'eraser') return;
    const rect = e.currentTarget.getBoundingClientRect();
    const nx = Math.max(0, Math.min(1, (e.clientX - rect.left) / rect.width));
    const ny = Math.max(0, Math.min(1, (e.clientY - rect.top) / rect.height));

    if (activeTool === 'note') {
      commitAnnotation({
        id: `ann-${Date.now()}`,
        page,
        type: 'note',
        x: nx,
        y: ny,
        width: 0.04,
        height: 0.04,
        color: '#facc15',
        text: 'Review note — edit in Comments panel',
        author: settings.authorName,
        status: 'open',
        createdAt: Date.now(),
      });
      setSidebarTab('comments');
      return;
    }

    if (activeTool === 'stamp') {
      commitAnnotation({
        id: `ann-${Date.now()}`,
        page,
        type: 'stamp',
        x: Math.max(0.02, nx - 0.1),
        y: Math.max(0.02, ny - 0.03),
        width: 0.22,
        height: 0.06,
        color: toolColor === '#facc15' ? '#dc2626' : toolColor,
        stampLabel: stampText,
        author: settings.authorName,
        createdAt: Date.now(),
      });
      return;
    }

    if (activeTool === 'text') {
      commitAnnotation({
        id: `ann-${Date.now()}`,
        page,
        type: 'text',
        x: nx,
        y: ny,
        width: 0.36,
        height: 0.07,
        color: toolColor === '#facc15' ? '#0f172a' : toolColor,
        text: 'New text block',
        fontSize: 14,
        fontWeight: 'normal',
        author: settings.authorName,
        createdAt: Date.now(),
      });
      return;
    }

    e.currentTarget.setPointerCapture(e.pointerId);
    const annType = activeTool as AnnotationType;
    setDraftAnn({
      id: `ann-${Date.now()}`,
      page,
      type: annType,
      x: nx,
      y: ny,
      width: 0.01,
      height: 0.01,
      color: toolColor,
      opacity: annType === 'highlight' ? 0.35 : 0.95,
      strokeWidth: annType === 'pen' ? 2.5 : 2,
      points:
        annType === 'pen' || annType === 'arrow' || annType === 'measure'
          ? [{ x: nx, y: ny }]
          : undefined,
      author: settings.authorName,
      status: 'open',
      createdAt: Date.now(),
    });
  };

  const moveOverlayInteraction = (e: React.PointerEvent<HTMLDivElement>) => {
    if (!draftAnn) return;
    const rect = e.currentTarget.getBoundingClientRect();
    const nx = Math.max(0, Math.min(1, (e.clientX - rect.left) / rect.width));
    const ny = Math.max(0, Math.min(1, (e.clientY - rect.top) / rect.height));

    if (draftAnn.type === 'pen') {
      setDraftAnn((prev) =>
        prev ? { ...prev, points: [...(prev.points ?? []), { x: nx, y: ny }] } : null
      );
    } else if (draftAnn.type === 'arrow' || draftAnn.type === 'measure') {
      const start = draftAnn.points?.[0] ?? { x: draftAnn.x, y: draftAnn.y };
      const distMm = Math.hypot((nx - start.x) * 215.9, (ny - start.y) * 279.4);
      setDraftAnn((prev) =>
        prev
          ? {
              ...prev,
              points: [start, { x: nx, y: ny }],
              text: prev.type === 'measure' ? `${distMm.toFixed(1)} mm` : undefined,
            }
          : null
      );
    } else {
      setDraftAnn((prev) =>
        prev
          ? {
              ...prev,
              width: Math.max(0.015, Math.abs(nx - prev.x)),
              height:
                prev.type === 'highlight' || prev.type === 'underline' || prev.type === 'strikethrough'
                  ? Math.max(0.024, Math.abs(ny - prev.y))
                  : Math.max(0.015, Math.abs(ny - prev.y)),
            }
          : null
      );
    }
  };

  const endOverlayInteraction = () => {
    if (!draftAnn) return;
    commitAnnotation(draftAnn);
    setDraftAnn(null);
  };

  const handleToggleReadAloud = () => {
    if (!('speechSynthesis' in window)) {
      onToast('On-device speech synthesis is unavailable in this browser.');
      return;
    }
    if (speaking) {
      window.speechSynthesis.cancel();
      setSpeaking(false);
      return;
    }
    const text = pageTexts[currentPage - 1] || doc.extractedText || 'No readable text on this page.';
    const utter = new SpeechSynthesisUtterance(text);
    utter.rate = speechRate;
    utter.onend = () => setSpeaking(false);
    utter.onerror = () => setSpeaking(false);
    window.speechSynthesis.cancel();
    window.speechSynthesis.speak(utter);
    setSpeaking(true);
  };

  const handleSave = async (asCopy = false) => {
    setSaving(true);
    try {
      const bakedBytes =
        history.present.length > 0
          ? await bakeAnnotationsIntoPdf(workingBytes, history.present)
          : workingBytes;
      await onSaveDocument(
        bakedBytes,
        {
          annotations: asCopy ? [] : [],
          lastPage: currentPage,
          viewerTheme,
          hasUnsavedRecovery: false,
        },
        asCopy
      );
      if (!asCopy) {
        setWorkingBytes(bakedBytes);
        setHistory(markHistorySaved(createHistory([])));
        await clearRecoveryDraft(doc.id);
      }
      onToast(asCopy ? 'Saved a new copy to your library.' : 'Saved edits atomically to PDF.');
    } catch (err) {
      console.error(err);
      onToast('Could not save PDF changes.');
    } finally {
      setSaving(false);
    }
  };

  const handleToggleBookmark = () => {
    const exists = doc.bookmarks.some((b) => b.page === currentPage);
    const next: BookmarkItem[] = exists
      ? doc.bookmarks.filter((b) => b.page !== currentPage)
      : [
          ...doc.bookmarks,
          {
            id: `bm-${Date.now()}`,
            page: currentPage,
            title: `Page ${currentPage}`,
            createdAt: Date.now(),
          },
        ];
    onUpdateMetaOnly({ bookmarks: next });
    onToast(exists ? `Removed bookmark on page ${currentPage}.` : `Bookmarked page ${currentPage}.`);
  };

  const handleInsertImageFile = (file: File) => {
    const reader = new FileReader();
    reader.onload = () => {
      commitAnnotation({
        id: `img-${Date.now()}`,
        page: currentPage,
        type: 'image',
        x: 0.25,
        y: 0.3,
        width: 0.35,
        height: 0.22,
        color: '#000000',
        imageDataUrl: String(reader.result),
        author: settings.authorName,
        createdAt: Date.now(),
      });
      onToast('Inserted image onto page. Save to embed permanently.');
    };
    reader.readAsDataURL(file);
  };

  const canvasFilterStyle = useMemo(() => {
    const b = `brightness(${brightness}%)`;
    if (viewerTheme === 'sepia') return `${b} sepia(0.32) contrast(0.96)`;
    if (viewerTheme === 'smart-invert') return `${b} invert(0.92) hue-rotate(180deg)`;
    return b;
  }, [viewerTheme, brightness]);

  const canvasBgClass =
    viewerTheme === 'dark' || viewerTheme === 'smart-invert'
      ? 'bg-[#090c14]'
      : viewerTheme === 'sepia'
      ? 'bg-[#ece5d5]'
      : 'bg-[var(--surface-elevated)]';

  const allAnnotations = useMemo(
    () => (draftAnn ? [...history.present, draftAnn] : history.present),
    [history.present, draftAnn]
  );

  const selectedAnnotation = history.present.find((a) => a.id === selectedAnnId) ?? null;

  return (
    <div className="h-screen flex flex-col bg-[var(--surface-canvas)] text-[var(--ink-primary)] overflow-hidden">
      {/* Top Viewer/Editor Bar */}
      <header className="no-print h-14 px-3 sm:px-4 border-b border-[var(--border-hairline)] bg-[var(--surface-card)] flex items-center justify-between gap-3 shrink-0">
        <div className="flex items-center gap-2 min-w-0">
          <button
            type="button"
            aria-label="Back to library"
            onClick={onBack}
            className="p-2 rounded-xl hover:bg-[var(--surface-elevated)] min-w-[40px] min-h-[40px] flex items-center justify-center shrink-0"
          >
            <ArrowLeft className="w-4 h-4" />
          </button>
          <button
            type="button"
            aria-label="Toggle sidebar"
            onClick={() => setSidebarTab((s) => (s === 'none' ? 'pages' : 'none'))}
            className={`p-2 rounded-xl min-w-[40px] min-h-[40px] flex items-center justify-center shrink-0 ${
              sidebarTab !== 'none'
                ? 'bg-[var(--accent-soft)] text-[var(--accent)]'
                : 'hover:bg-[var(--surface-elevated)]'
            }`}
          >
            <Sidebar className="w-4 h-4" />
          </button>
          <div className="min-w-0">
            <h1 className="font-display font-semibold text-sm truncate max-w-[160px] sm:max-w-[260px]">
              {doc.name}
            </h1>
            <div className="text-[11px] text-[var(--ink-muted)] font-mono tabular-nums truncate">
              Page {currentPage}/{pageCount} · {Math.round(zoom * 100)}%
              {dirty ? ' · Unsaved' : ''}
            </div>
          </div>
        </div>

        {/* Center Mode Switcher */}
        <div
          role="tablist"
          aria-label="Workspace modes"
          className="hidden md:flex items-center gap-1 p-1 rounded-xl bg-[var(--surface-elevated)] border border-[var(--border-hairline)] shrink-0"
        >
          {(
            [
              { id: 'view', label: 'View' },
              { id: 'annotate', label: 'Annotate' },
              { id: 'edit', label: 'Edit' },
              { id: 'forms', label: 'Forms' },
              { id: 'sign', label: 'Sign' },
            ] as const
          ).map((m) => (
            <button
              key={m.id}
              role="tab"
              type="button"
              aria-selected={mode === m.id}
              onClick={() => {
                setMode(m.id);
                if (m.id === 'annotate' && activeTool === 'select') setActiveTool('highlight');
                if (m.id === 'edit') setActiveTool('text');
                if (m.id === 'forms') setSidebarTab('forms');
                if (m.id === 'sign') setShowSignModal(true);
              }}
              className={`px-3 py-1.5 rounded-lg text-xs font-medium transition-colors whitespace-nowrap ${
                mode === m.id
                  ? 'bg-[var(--surface-card)] text-[var(--ink-primary)] shadow-xs'
                  : 'text-[var(--ink-secondary)] hover:text-[var(--ink-primary)]'
              }`}
            >
              {m.label}
            </button>
          ))}
        </div>

        {/* Right Actions: Undo/Redo, Search, Save, Export */}
        <div className="flex items-center gap-1 shrink-0">
          <button
            type="button"
            aria-label="Undo"
            disabled={!canUndo(history)}
            onClick={() => setHistory((h) => undoHistory(h))}
            className="p-2 rounded-lg hover:bg-[var(--surface-elevated)] disabled:opacity-35 min-w-[36px] min-h-[36px] flex items-center justify-center"
          >
            <Undo2 className="w-4 h-4" />
          </button>
          <button
            type="button"
            aria-label="Redo"
            disabled={!canRedo(history)}
            onClick={() => setHistory((h) => redoHistory(h))}
            className="p-2 rounded-lg hover:bg-[var(--surface-elevated)] disabled:opacity-35 min-w-[36px] min-h-[36px] flex items-center justify-center"
          >
            <Redo2 className="w-4 h-4" />
          </button>
          <button
            type="button"
            aria-label="Search in document"
            onClick={() => setSearchOpen((v) => !v)}
            className={`p-2 rounded-lg min-w-[36px] min-h-[36px] flex items-center justify-center ${
              searchOpen ? 'bg-[var(--accent-soft)] text-[var(--accent)]' : 'hover:bg-[var(--surface-elevated)]'
            }`}
          >
            <Search className="w-4 h-4" />
          </button>
          <button
            type="button"
            aria-label="Read aloud"
            onClick={handleToggleReadAloud}
            className={`p-2 rounded-lg min-w-[36px] min-h-[36px] hidden sm:flex items-center justify-center ${
              speaking ? 'bg-[var(--accent-soft)] text-[var(--accent)]' : 'hover:bg-[var(--surface-elevated)]'
            }`}
          >
            {speaking ? <VolumeX className="w-4 h-4" /> : <Volume2 className="w-4 h-4" />}
          </button>
          <button
            type="button"
            aria-label="Print PDF"
            onClick={() => window.print()}
            className="p-2 rounded-lg hover:bg-[var(--surface-elevated)] min-w-[36px] min-h-[36px] hidden sm:flex items-center justify-center"
          >
            <Printer className="w-4 h-4" />
          </button>
          <button
            type="button"
            aria-label="Download PDF"
            onClick={() => downloadBlob(new Blob([workingBytes as unknown as BlobPart], { type: 'application/pdf' }), doc.name)}
            className="p-2 rounded-lg hover:bg-[var(--surface-elevated)] min-w-[36px] min-h-[36px] flex items-center justify-center"
          >
            <Download className="w-4 h-4" />
          </button>
          <button
            type="button"
            disabled={saving}
            onClick={() => handleSave(false)}
            className="inline-flex items-center gap-1.5 px-3 py-2 rounded-xl bg-[var(--accent)] hover:bg-[var(--accent-hover)] text-[var(--accent-ink)] text-xs font-semibold min-h-[36px] whitespace-nowrap ml-1"
          >
            <Save className="w-3.5 h-3.5" />
            {saving ? 'Saving…' : 'Save'}
          </button>
        </div>
      </header>

      {/* Recovery Banner if autosaved draft exists */}
      {recoveryDraft && (
        <div className="no-print px-4 py-2 bg-amber-50 dark:bg-amber-950/50 border-b border-amber-200 dark:border-amber-800 flex items-center justify-between gap-3 text-xs">
          <span>Unsaved annotations from a previous session were recovered locally.</span>
          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={() => {
                setHistory((h) => pushHistory(h, recoveryDraft));
                setRecoveryDraft(null);
                onToast('Restored unsaved annotations.');
              }}
              className="px-3 py-1 rounded-lg bg-amber-600 text-white font-semibold"
            >
              Restore Changes
            </button>
            <button
              type="button"
              onClick={() => {
                setRecoveryDraft(null);
                clearRecoveryDraft(doc.id);
              }}
              className="px-2 py-1 text-[var(--ink-secondary)] hover:underline"
            >
              Discard
            </button>
          </div>
        </div>
      )}

      {/* Contextual Secondary Toolbar (View Controls OR Annotate/Edit Tools) */}
      <div className="no-print px-3 sm:px-4 py-2 border-b border-[var(--border-hairline)] bg-[var(--surface-card)] flex items-center justify-between gap-3 overflow-x-auto shrink-0">
        {mode === 'view' ? (
          <div className="flex items-center gap-3 text-xs whitespace-nowrap">
            {/* Layout */}
            <div className="flex items-center gap-1">
              {(
                [
                  { id: 'continuous', label: 'Scroll' },
                  { id: 'single', label: 'Single' },
                  { id: 'spread', label: 'Spread' },
                  { id: 'reading', label: 'Reading Mode' },
                ] as const
              ).map((l) => (
                <button
                  key={l.id}
                  type="button"
                  onClick={() => setLayout(l.id)}
                  className={`px-2.5 py-1.5 rounded-lg font-medium ${
                    layout === l.id
                      ? 'bg-[var(--accent-soft)] text-[var(--accent)]'
                      : 'text-[var(--ink-secondary)] hover:bg-[var(--surface-elevated)]'
                  }`}
                >
                  {l.id === 'reading' && <BookOpen className="w-3.5 h-3.5 inline mr-1" />}
                  {l.label}
                </button>
              ))}
            </div>

            <span className="h-4 w-px bg-[var(--border-hairline)]" aria-hidden="true" />

            {/* Theme */}
            <div className="flex items-center gap-1">
              {(
                [
                  { id: 'light', label: 'Light' },
                  { id: 'sepia', label: 'Sepia' },
                  { id: 'dark', label: 'Dark' },
                  { id: 'smart-invert', label: 'Night' },
                ] as const
              ).map((t) => (
                <button
                  key={t.id}
                  type="button"
                  onClick={() => setViewerTheme(t.id)}
                  className={`px-2.5 py-1.5 rounded-lg font-medium ${
                    viewerTheme === t.id
                      ? 'bg-[var(--accent-soft)] text-[var(--accent)]'
                      : 'text-[var(--ink-secondary)] hover:bg-[var(--surface-elevated)]'
                  }`}
                >
                  {t.label}
                </button>
              ))}
            </div>

            <span className="h-4 w-px bg-[var(--border-hairline)]" aria-hidden="true" />

            {/* Zoom & Brightness */}
            <div className="flex items-center gap-1 font-mono tabular-nums">
              <button
                type="button"
                aria-label="Zoom out"
                onClick={() => setZoom((z) => Math.max(0.5, +(z - 0.15).toFixed(2)))}
                className="p-1.5 rounded-lg hover:bg-[var(--surface-elevated)]"
              >
                <Minus className="w-3.5 h-3.5" />
              </button>
              <span className="w-11 text-center">{Math.round(zoom * 100)}%</span>
              <button
                type="button"
                aria-label="Zoom in"
                onClick={() => setZoom((z) => Math.min(3, +(z + 0.15).toFixed(2)))}
                className="p-1.5 rounded-lg hover:bg-[var(--surface-elevated)]"
              >
                <Plus className="w-3.5 h-3.5" />
              </button>
            </div>

            <label className="hidden lg:inline-flex items-center gap-1.5 text-[var(--ink-muted)]">
              Dim
              <input
                type="range"
                min={55}
                max={110}
                value={brightness}
                onChange={(e) => setBrightness(Number(e.target.value))}
                className="w-20 accent-[var(--accent)]"
              />
            </label>

            {speaking && (
              <select
                aria-label="Read aloud speed"
                value={speechRate}
                onChange={(e) => setSpeechRate(Number(e.target.value))}
                className="h-7 px-2 rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-xs"
              >
                <option value={0.8}>0.8x</option>
                <option value={1}>1.0x</option>
                <option value={1.25}>1.25x</option>
                <option value={1.5}>1.5x</option>
              </select>
            )}
          </div>
        ) : (
          <div className="flex items-center gap-1.5 text-xs whitespace-nowrap">
            {(
              [
                { id: 'select', label: 'Select', icon: MousePointer2 },
                { id: 'highlight', label: 'Highlight', icon: Highlighter },
                { id: 'underline', label: 'Underline', icon: Underline },
                { id: 'strikethrough', label: 'Strike', icon: Strikethrough },
                { id: 'pen', label: 'Pen', icon: Pen },
                { id: 'rect', label: 'Box', icon: Square },
                { id: 'ellipse', label: 'Oval', icon: Circle },
                { id: 'arrow', label: 'Arrow', icon: ArrowUpRight },
                { id: 'text', label: 'Text', icon: Type },
                { id: 'note', label: 'Note', icon: StickyNote },
                { id: 'stamp', label: 'Stamp', icon: Stamp },
                { id: 'measure', label: 'Measure', icon: Ruler },
                { id: 'eraser', label: 'Eraser', icon: Eraser },
              ] as const
            ).map((t) => {
              const Icon = t.icon;
              return (
                <button
                  key={t.id}
                  type="button"
                  onClick={() => setActiveTool(t.id)}
                  className={`inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg font-medium ${
                    activeTool === t.id
                      ? 'bg-[var(--accent)] text-[var(--accent-ink)]'
                      : 'text-[var(--ink-secondary)] hover:bg-[var(--surface-elevated)]'
                  }`}
                >
                  <Icon className="w-3.5 h-3.5" />
                  <span className="hidden xl:inline">{t.label}</span>
                </button>
              );
            })}

            <span className="h-4 w-px bg-[var(--border-hairline)] mx-1" aria-hidden="true" />

            {/* Colour swatches */}
            <div className="flex items-center gap-1.5">
              {ANNOTATION_COLORS.map((hex) => (
                <button
                  key={hex}
                  type="button"
                  aria-label={`Ink colour ${hex}`}
                  onClick={() => setToolColor(hex)}
                  className={`w-5 h-5 rounded-full border-2 ${
                    toolColor === hex ? 'border-[var(--ink-primary)] scale-110' : 'border-transparent'
                  }`}
                  style={{ backgroundColor: hex }}
                />
              ))}
            </div>

            {activeTool === 'stamp' && (
              <select
                aria-label="Stamp preset"
                value={stampText}
                onChange={(e) => setStampText(e.target.value)}
                className="h-7 px-2 rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-xs ml-1"
              >
                {STAMP_PRESETS.map((s) => (
                  <option key={s} value={s}>
                    {s}
                  </option>
                ))}
              </select>
            )}

            <input
              ref={imageInsertRef}
              type="file"
              accept="image/png,image/jpeg"
              className="hidden"
              onChange={(e) => {
                const file = e.target.files?.[0];
                if (file) handleInsertImageFile(file);
                e.target.value = '';
              }}
            />
            <button
              type="button"
              onClick={() => imageInsertRef.current?.click()}
              className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg border border-[var(--border-hairline)] hover:bg-[var(--surface-elevated)] font-medium ml-1"
            >
              <ImagePlus className="w-3.5 h-3.5" />
              Image
            </button>
            <button
              type="button"
              onClick={() => setShowSignModal(true)}
              className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg border border-[var(--border-hairline)] hover:bg-[var(--surface-elevated)] font-medium"
            >
              <FileSignature className="w-3.5 h-3.5" />
              Sign
            </button>
          </div>
        )}

        {/* Quick Right Tool Links */}
        <div className="flex items-center gap-1.5 shrink-0 text-xs">
          <button
            type="button"
            onClick={handleToggleBookmark}
            aria-label="Bookmark current page"
            className={`p-1.5 rounded-lg ${
              doc.bookmarks.some((b) => b.page === currentPage)
                ? 'text-[var(--accent)] bg-[var(--accent-soft)]'
                : 'text-[var(--ink-muted)] hover:bg-[var(--surface-elevated)]'
            }`}
          >
            <Bookmark className="w-4 h-4" />
          </button>
          <button
            type="button"
            onClick={() => onOpenTool('organize', doc.id)}
            className="hidden sm:inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg border border-[var(--border-hairline)] hover:bg-[var(--surface-elevated)] font-medium whitespace-nowrap"
          >
            <LayoutGrid className="w-3.5 h-3.5" />
            Organize
          </button>
          <button
            type="button"
            onClick={() => handleSave(true)}
            className="hidden lg:inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg border border-[var(--border-hairline)] hover:bg-[var(--surface-elevated)] font-medium whitespace-nowrap"
          >
            <Copy className="w-3.5 h-3.5" />
            Save Copy
          </button>
        </div>
      </div>

      {/* In-Document Search Bar */}
      {searchOpen && (
        <div className="no-print px-4 py-2 border-b border-[var(--border-hairline)] bg-[var(--surface-card)] flex flex-wrap items-center gap-2 text-xs">
          <Search className="w-3.5 h-3.5 text-[var(--ink-muted)]" />
          <input
            type="search"
            value={searchTerm}
            onChange={(e) => {
              setSearchTerm(e.target.value);
              setMatchIndex(0);
            }}
            placeholder="Search text inside this PDF…"
            className="flex-1 min-w-[180px] h-8 px-2.5 rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-xs"
            autoFocus
          />
          <span className="font-mono tabular-nums text-[var(--ink-muted)]">
            {searchMatches.length > 0 ? `${matchIndex + 1} / ${searchMatches.length}` : '0 matches'}
          </span>
          <button
            type="button"
            disabled={searchMatches.length === 0}
            onClick={() => {
              const next = (matchIndex - 1 + searchMatches.length) % searchMatches.length;
              setMatchIndex(next);
              setCurrentPage(searchMatches[next].page);
            }}
            aria-label="Previous search match"
            className="p-1.5 rounded-lg border border-[var(--border-hairline)] disabled:opacity-40"
          >
            <ChevronLeft className="w-3.5 h-3.5" />
          </button>
          <button
            type="button"
            disabled={searchMatches.length === 0}
            onClick={() => {
              const next = (matchIndex + 1) % searchMatches.length;
              setMatchIndex(next);
              setCurrentPage(searchMatches[next].page);
            }}
            aria-label="Next search match"
            className="p-1.5 rounded-lg border border-[var(--border-hairline)] disabled:opacity-40"
          >
            <ChevronRight className="w-3.5 h-3.5" />
          </button>
          <button
            type="button"
            aria-label="Close search"
            onClick={() => {
              setSearchOpen(false);
              setSearchTerm('');
            }}
            className="p-1.5 text-[var(--ink-muted)] hover:text-[var(--ink-primary)]"
          >
            <X className="w-3.5 h-3.5" />
          </button>
        </div>
      )}

      {/* Main Split: Left Sidebar + Document Canvas */}
      <div className="flex-1 flex min-h-0 overflow-hidden">
        {sidebarTab !== 'none' && (
          <aside className="no-print w-72 border-r border-[var(--border-hairline)] bg-[var(--surface-card)] flex flex-col shrink-0 overflow-hidden">
            <div className="grid grid-cols-5 border-b border-[var(--border-hairline)] text-[11px]">
              {(
                [
                  { id: 'pages', label: 'Pages', icon: LayoutGrid },
                  { id: 'bookmarks', label: 'Marks', icon: Bookmark },
                  { id: 'comments', label: 'Notes', icon: MessageSquare },
                  { id: 'forms', label: 'Forms', icon: FileEdit },
                  { id: 'info', label: 'Info', icon: Info },
                ] as const
              ).map((t) => {
                const Icon = t.icon;
                return (
                  <button
                    key={t.id}
                    type="button"
                    onClick={() => setSidebarTab(t.id)}
                    className={`py-2.5 flex flex-col items-center gap-0.5 border-b-2 transition-colors ${
                      sidebarTab === t.id
                        ? 'border-[var(--accent)] text-[var(--accent)] font-semibold'
                        : 'border-transparent text-[var(--ink-muted)] hover:text-[var(--ink-primary)]'
                    }`}
                  >
                    <Icon className="w-3.5 h-3.5" />
                    <span>{t.label}</span>
                  </button>
                );
              })}
            </div>

            <div className="flex-1 overflow-y-auto">
              {sidebarTab === 'pages' && (
                <div className="p-3 space-y-2">
                  {Array.from({ length: pageCount }, (_, i) => i + 1).map((p) => (
                    <button
                      key={p}
                      type="button"
                      onClick={() => setCurrentPage(p)}
                      className={`w-full flex items-center justify-between px-3 py-2.5 rounded-xl border text-left text-xs transition-colors ${
                        currentPage === p
                          ? 'border-[var(--accent)] bg-[var(--accent-soft)] text-[var(--accent)] font-semibold'
                          : 'border-[var(--border-hairline)] hover:bg-[var(--surface-elevated)]'
                      }`}
                    >
                      <span className="font-mono tabular-nums">Page {p}</span>
                      <span className="text-[11px] text-[var(--ink-muted)] truncate max-w-[140px]">
                        {pageTexts[p - 1]?.slice(0, 26) || '—'}
                      </span>
                    </button>
                  ))}
                </div>
              )}

              {sidebarTab === 'bookmarks' && (
                <div className="p-4 space-y-3">
                  <div className="flex items-center justify-between">
                    <span className="text-xs font-semibold">User Bookmarks</span>
                    <button
                      type="button"
                      onClick={handleToggleBookmark}
                      className="text-xs font-semibold text-[var(--accent)] hover:underline"
                    >
                      + Page {currentPage}
                    </button>
                  </div>
                  {doc.bookmarks.length === 0 ? (
                    <p className="text-xs text-[var(--ink-muted)]">
                      No bookmarks yet. Tap the bookmark icon on any page to save your reading spot.
                    </p>
                  ) : (
                    <div className="space-y-2">
                      {doc.bookmarks.map((bm) => (
                        <button
                          key={bm.id}
                          type="button"
                          onClick={() => setCurrentPage(bm.page)}
                          className="w-full p-2.5 rounded-xl border border-[var(--border-hairline)] hover:border-[var(--accent)] text-left flex items-center justify-between text-xs"
                        >
                          <span className="font-medium">{bm.title}</span>
                          <span className="font-mono text-[var(--ink-muted)]">p.{bm.page}</span>
                        </button>
                      ))}
                    </div>
                  )}
                </div>
              )}

              {sidebarTab === 'comments' && (
                <div className="p-4 space-y-3">
                  <div className="flex items-center justify-between">
                    <span className="text-xs font-semibold tabular-nums">
                      Annotations ({history.present.length})
                    </span>
                    {history.present.length > 0 && (
                      <button
                        type="button"
                        onClick={() => {
                          const blob = new Blob([JSON.stringify(history.present, null, 2)], {
                            type: 'application/json',
                          });
                          downloadBlob(blob, `${doc.name.replace(/\.pdf$/i, '')}_annotations.json`);
                        }}
                        className="text-xs text-[var(--accent)] hover:underline"
                      >
                        Export JSON
                      </button>
                    )}
                  </div>
                  {history.present.length === 0 ? (
                    <p className="text-xs text-[var(--ink-muted)]">
                      Switch to Annotate or Edit mode and draw or click on a page to add markups and sticky notes.
                    </p>
                  ) : (
                    <div className="space-y-2.5">
                      {history.present.map((ann) => (
                        <div
                          key={ann.id}
                          className={`p-3 rounded-xl border text-xs space-y-2 ${
                            selectedAnnId === ann.id
                              ? 'border-[var(--accent)] bg-[var(--accent-soft)]/50'
                              : 'border-[var(--border-hairline)]'
                          }`}
                        >
                          <div className="flex items-center justify-between gap-2">
                            <button
                              type="button"
                              onClick={() => {
                                setSelectedAnnId(ann.id);
                                setCurrentPage(ann.page);
                              }}
                              className="font-semibold capitalize text-left"
                            >
                              {ann.type} · p.{ann.page}
                            </button>
                            <div className="flex items-center gap-1">
                              <button
                                type="button"
                                onClick={() => toggleAnnotationStatus(ann.id)}
                                className="px-1.5 py-0.5 rounded text-[10px] border border-[var(--border-hairline)]"
                              >
                                {ann.status === 'resolved' ? 'Resolved' : 'Open'}
                              </button>
                              <button
                                type="button"
                                aria-label={`Delete ${ann.type} annotation`}
                                onClick={() => removeAnnotation(ann.id)}
                                className="text-[var(--ink-muted)] hover:text-red-600 p-1"
                              >
                                <X className="w-3 h-3" />
                              </button>
                            </div>
                          </div>

                          {(ann.type === 'text' || ann.type === 'note') && (
                            <textarea
                              value={ann.text ?? ''}
                              onChange={(e) => {
                                const val = e.target.value;
                                setHistory((h) =>
                                  pushHistory(
                                    h,
                                    h.present.map((item) =>
                                      item.id === ann.id ? { ...item, text: val } : item
                                    )
                                  )
                                );
                              }}
                              rows={2}
                              className="w-full p-2 rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-xs"
                            />
                          )}

                          {ann.replies && ann.replies.length > 0 && (
                            <div className="pl-2.5 border-l border-[var(--border-strong)] space-y-1">
                              {ann.replies.map((r) => (
                                <div key={r.id} className="text-[11px] text-[var(--ink-secondary)]">
                                  <span className="font-semibold">{r.author}:</span> {r.text}
                                </div>
                              ))}
                            </div>
                          )}

                          {selectedAnnId === ann.id && (
                            <div className="flex gap-1.5 pt-1">
                              <input
                                type="text"
                                value={replyDraft}
                                onChange={(e) => setReplyDraft(e.target.value)}
                                placeholder="Add reply…"
                                className="flex-1 h-7 px-2 rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-[11px]"
                              />
                              <button
                                type="button"
                                onClick={() => addReply(ann.id)}
                                className="px-2 rounded-lg bg-[var(--accent)] text-[var(--accent-ink)] text-[11px] font-semibold"
                              >
                                Post
                              </button>
                            </div>
                          )}
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              )}

              {sidebarTab === 'forms' && (
                <FormsSidebarPanel
                  pdfBytes={workingBytes}
                  currentPage={currentPage}
                  autofillProfile={settings.autofill}
                  onBytesUpdated={async (nextBytes, msg) => {
                    setWorkingBytes(nextBytes);
                    await onSaveDocument(nextBytes, {}, false);
                    onToast(msg);
                  }}
                />
              )}

              {sidebarTab === 'info' && (
                <div className="p-4 space-y-4 text-xs">
                  <div className="space-y-1.5">
                    <h4 className="font-display font-semibold text-xs">Document Properties</h4>
                    <div className="space-y-1 font-mono text-[11px] text-[var(--ink-secondary)] tabular-nums">
                      <div>Pages: {pageCount}</div>
                      <div>Size: {formatBytes(workingBytes.byteLength)}</div>
                      {Object.entries(pdfMetadata).map(([k, v]) => (
                        <div key={k} className="truncate">
                          {k}: {v}
                        </div>
                      ))}
                    </div>
                  </div>

                  <div className="space-y-2 pt-3 border-t border-[var(--border-hairline)]">
                    <h4 className="font-display font-semibold text-xs">
                      Smart Extracted Entities ({smartEntities.length})
                    </h4>
                    {smartEntities.length === 0 ? (
                      <p className="text-[var(--ink-muted)]">No dates, emails, phones, or totals detected.</p>
                    ) : (
                      <div className="space-y-1.5">
                        {smartEntities.slice(0, 12).map((ent) => (
                          <button
                            key={`${ent.kind}-${ent.value}`}
                            type="button"
                            onClick={() => {
                              navigator.clipboard?.writeText(ent.value);
                              onToast(`Copied ${ent.label}: ${ent.value}`);
                            }}
                            className="w-full p-2 rounded-lg border border-[var(--border-hairline)] hover:border-[var(--accent)] text-left flex items-center justify-between gap-2"
                          >
                            <span className="font-mono text-[11px] truncate">{ent.value}</span>
                            <span className="text-[10px] text-[var(--ink-muted)] shrink-0">
                              {ent.label}
                            </span>
                          </button>
                        ))}
                      </div>
                    )}
                  </div>
                </div>
              )}
            </div>
          </aside>
        )}

        {/* Main Viewport Canvas or Reflow Reading Mode */}
        <main className={`flex-1 overflow-auto ${canvasBgClass} p-4 sm:p-6`}>
          {layout === 'reading' ? (
            <div className="max-w-2xl mx-auto rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-6 sm:p-10 space-y-6">
              <div className="flex flex-wrap items-center justify-between gap-3 pb-4 border-b border-[var(--border-hairline)] text-xs">
                <span className="font-display font-semibold">
                  Reflow Reading Mode (Original PDF untouched)
                </span>
                <div className="flex items-center gap-3">
                  <label className="inline-flex items-center gap-1.5">
                    Size
                    <input
                      type="range"
                      min={14}
                      max={26}
                      value={readingFontSize}
                      onChange={(e) => setReadingFontSize(Number(e.target.value))}
                      className="w-20 accent-[var(--accent)]"
                    />
                  </label>
                  <label className="inline-flex items-center gap-1.5">
                    Spacing
                    <input
                      type="range"
                      min={1.3}
                      max={2.2}
                      step={0.1}
                      value={readingLineHeight}
                      onChange={(e) => setReadingLineHeight(Number(e.target.value))}
                      className="w-20 accent-[var(--accent)]"
                    />
                  </label>
                </div>
              </div>

              {pageTexts.map((txt, idx) => (
                <article key={idx} className="space-y-2 pb-6 border-b border-[var(--border-hairline)] last:border-0">
                  <div className="text-[11px] font-mono text-[var(--ink-muted)]">
                    Page {idx + 1}
                  </div>
                  <p
                    style={{ fontSize: `${readingFontSize}px`, lineHeight: readingLineHeight }}
                    className="text-[var(--ink-primary)] whitespace-pre-wrap"
                  >
                    {txt || '(No selectable text on this page)'}
                  </p>
                </article>
              ))}
            </div>
          ) : (
            <div
              className={`mx-auto flex ${
                layout === 'spread'
                  ? 'flex-row flex-wrap items-start justify-center gap-5'
                  : 'flex-col items-center gap-6'
              }`}
            >
              {visiblePages.map((pageNum) => {
                const pageAnns = allAnnotations.filter((a) => a.page === pageNum);
                const pageMatches = searchMatches.filter((m) => m.page === pageNum);

                return (
                  <div
                    key={pageNum}
                    onClick={() => setCurrentPage(pageNum)}
                    className={`relative bg-white shadow-md border transition-shadow ${
                      currentPage === pageNum
                        ? 'border-[var(--accent)]/60'
                        : 'border-[var(--border-hairline)]'
                    }`}
                  >
                    <canvas
                      ref={(el) => {
                        if (el) canvasMapRef.current.set(pageNum, el);
                        else canvasMapRef.current.delete(pageNum);
                      }}
                      data-testid={`pdf-canvas-page-${pageNum}`}
                      data-rendered={!renderingPages ? 'true' : 'false'}
                      style={{ filter: canvasFilterStyle }}
                      className="block"
                    />

                    {/* Search Highlights Layer */}
                    {pageMatches.map((m, idx) => (
                      <div
                        key={`match-${idx}`}
                        className="absolute pointer-events-none bg-amber-400/45 border border-amber-500/80 rounded-xs"
                        style={{
                          left: `${m.x * 100}%`,
                          top: `${m.y * 100}%`,
                          width: `${m.width * 100}%`,
                          height: `${m.height * 100}%`,
                        }}
                      />
                    ))}

                    {/* Interactive Annotation & Editing Overlay Layer */}
                    <div
                      onPointerDown={(e) => startOverlayInteraction(pageNum, e)}
                      onPointerMove={moveOverlayInteraction}
                      onPointerUp={endOverlayInteraction}
                      className={`absolute inset-0 ${
                        mode !== 'view' && activeTool !== 'select'
                          ? 'cursor-crosshair touch-none'
                          : ''
                      }`}
                    >
                      {/* Vector SVG Layer for Pen / Arrow / Measure */}
                      <svg
                        viewBox="0 0 1000 1000"
                        preserveAspectRatio="none"
                        className="absolute inset-0 w-full h-full pointer-events-none"
                      >
                        {pageAnns
                          .filter(
                            (a) =>
                              (a.type === 'pen' || a.type === 'arrow' || a.type === 'measure') &&
                              a.points &&
                              a.points.length >= 2
                          )
                          .map((a) => {
                            const d = a
                              .points!.map(
                                (pt, idx) =>
                                  `${idx === 0 ? 'M' : 'L'} ${(pt.x * 1000).toFixed(1)} ${(pt.y * 1000).toFixed(1)}`
                              )
                              .join(' ');
                            return (
                              <path
                                key={a.id}
                                d={d}
                                fill="none"
                                stroke={a.color}
                                strokeWidth={(a.strokeWidth ?? 2.2) * 1.4}
                                strokeLinecap="round"
                                strokeLinejoin="round"
                                strokeDasharray={a.type === 'measure' ? '8 6' : undefined}
                              />
                            );
                          })}
                      </svg>

                      {/* Box / Text / Stamp / Note / Signature / Image Annotations */}
                      {pageAnns.map((ann) => {
                        if (ann.type === 'pen' || ann.type === 'arrow') return null;
                        const handleAnnClick = (e: React.MouseEvent) => {
                          e.stopPropagation();
                          if (activeTool === 'eraser') {
                            removeAnnotation(ann.id);
                          } else {
                            setSelectedAnnId(ann.id);
                          }
                        };

                        if (ann.type === 'measure' && ann.points && ann.points.length >= 2) {
                          const mid = ann.points[1];
                          return (
                            <span
                              key={ann.id}
                              onClick={handleAnnClick}
                              style={{ left: `${mid.x * 100}%`, top: `${mid.y * 100}%` }}
                              className="absolute -translate-y-full px-1.5 py-0.5 rounded bg-slate-900 text-white text-[10px] font-mono cursor-pointer"
                            >
                              {ann.text}
                            </span>
                          );
                        }

                        if (ann.type === 'note') {
                          return (
                            <button
                              key={ann.id}
                              type="button"
                              aria-label={`Sticky note: ${ann.text}`}
                              onClick={handleAnnClick}
                              style={{ left: `${ann.x * 100}%`, top: `${ann.y * 100}%` }}
                              className="absolute w-7 h-7 rounded-md bg-amber-300 border border-amber-500 text-amber-950 flex items-center justify-center shadow-xs"
                            >
                              <StickyNote className="w-3.5 h-3.5" />
                            </button>
                          );
                        }

                        if (ann.type === 'stamp') {
                          return (
                            <div
                              key={ann.id}
                              onClick={handleAnnClick}
                              style={{
                                left: `${ann.x * 100}%`,
                                top: `${ann.y * 100}%`,
                                borderColor: ann.color,
                                color: ann.color,
                              }}
                              className="absolute px-3 py-1 border-2 rounded font-display font-extrabold text-xs tracking-wider uppercase bg-white/80 cursor-pointer"
                            >
                              {ann.stampLabel}
                            </div>
                          );
                        }

                        if (ann.type === 'signature' || ann.type === 'image') {
                          return (
                            <div
                              key={ann.id}
                              onClick={handleAnnClick}
                              style={{
                                left: `${ann.x * 100}%`,
                                top: `${ann.y * 100}%`,
                                width: `${ann.width * 100}%`,
                                height: `${ann.height * 100}%`,
                              }}
                              className={`absolute cursor-pointer ${
                                selectedAnnId === ann.id ? 'ring-2 ring-[var(--accent)]' : ''
                              }`}
                            >
                              {ann.imageDataUrl && (
                                <img
                                  src={ann.imageDataUrl}
                                  alt={ann.type}
                                  className="w-full h-full object-contain"
                                />
                              )}
                            </div>
                          );
                        }

                        if (ann.type === 'text') {
                          return (
                            <div
                              key={ann.id}
                              onClick={handleAnnClick}
                              style={{
                                left: `${ann.x * 100}%`,
                                top: `${ann.y * 100}%`,
                                width: `${ann.width * 100}%`,
                                color: ann.color,
                                fontSize: `${ann.fontSize ?? 14}px`,
                              }}
                              className={`absolute px-1.5 py-0.5 rounded bg-white/85 border cursor-pointer ${
                                selectedAnnId === ann.id
                                  ? 'border-[var(--accent)]'
                                  : 'border-dashed border-slate-300'
                              }`}
                            >
                              {ann.text}
                            </div>
                          );
                        }

                        return (
                          <div
                            key={ann.id}
                            onClick={handleAnnClick}
                            style={{
                              left: `${ann.x * 100}%`,
                              top: `${ann.y * 100}%`,
                              width: `${ann.width * 100}%`,
                              height: `${ann.height * 100}%`,
                              backgroundColor: ann.type === 'highlight' ? ann.color : 'transparent',
                              opacity: ann.type === 'highlight' ? ann.opacity ?? 0.35 : 1,
                              borderColor:
                                ann.type === 'rect' || ann.type === 'ellipse' ? ann.color : 'transparent',
                              borderWidth: ann.type === 'rect' || ann.type === 'ellipse' ? 2 : 0,
                              borderRadius: ann.type === 'ellipse' ? '9999px' : '2px',
                              borderBottom:
                                ann.type === 'underline' ? `2px solid ${ann.color}` : undefined,
                            }}
                            className="absolute cursor-pointer"
                          >
                            {ann.type === 'strikethrough' && (
                              <div
                                className="w-full h-0.5 absolute top-1/2"
                                style={{ backgroundColor: ann.color }}
                              />
                            )}
                          </div>
                        );
                      })}
                    </div>

                    {/* Subtle Page Number Tag */}
                    <div className="no-print absolute bottom-2 right-2 px-2 py-0.5 rounded bg-slate-900/75 text-white text-[10px] font-mono tabular-nums pointer-events-none">
                      {pageNum} / {pageCount}
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </main>
      </div>

      {/* Selected Annotation Floating Contextual Action Bar */}
      {selectedAnnotation && (
        <div className="no-print fixed bottom-16 md:bottom-5 left-1/2 -translate-x-1/2 z-40 px-4 py-2 rounded-2xl border border-[var(--border-strong)] bg-[var(--surface-card)] shadow-lg flex items-center gap-3 text-xs">
          <span className="font-semibold capitalize">{selectedAnnotation.type}</span>
          {(selectedAnnotation.type === 'text' || selectedAnnotation.type === 'note') && (
            <input
              type="text"
              value={selectedAnnotation.text ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setHistory((h) =>
                  pushHistory(
                    h,
                    h.present.map((item) =>
                      item.id === selectedAnnotation.id ? { ...item, text: v } : item
                    )
                  )
                );
              }}
              className="h-8 px-2.5 rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-xs w-48"
            />
          )}
          <button
            type="button"
            onClick={() => removeAnnotation(selectedAnnotation.id)}
            className="text-red-600 font-semibold hover:underline"
          >
            Delete
          </button>
          <button
            type="button"
            onClick={() => setSelectedAnnId(null)}
            className="text-[var(--ink-muted)] hover:text-[var(--ink-primary)]"
          >
            <Check className="w-4 h-4" />
          </button>
        </div>
      )}

      {/* Mobile Bottom Mode Strip */}
      <div className="no-print md:hidden h-12 border-t border-[var(--border-hairline)] bg-[var(--surface-card)] grid grid-cols-5 text-[11px] shrink-0">
        {(
          [
            { id: 'view', label: 'View' },
            { id: 'annotate', label: 'Annotate' },
            { id: 'edit', label: 'Edit' },
            { id: 'forms', label: 'Forms' },
            { id: 'sign', label: 'Sign' },
          ] as const
        ).map((m) => (
          <button
            key={m.id}
            type="button"
            onClick={() => {
              setMode(m.id);
              if (m.id === 'annotate') setActiveTool('highlight');
              if (m.id === 'edit') setActiveTool('text');
              if (m.id === 'forms') setSidebarTab('forms');
              if (m.id === 'sign') setShowSignModal(true);
            }}
            className={`font-medium ${
              mode === m.id ? 'text-[var(--accent)] font-semibold' : 'text-[var(--ink-secondary)]'
            }`}
          >
            {m.label}
          </button>
        ))}
      </div>

      {/* Signature Studio Modal */}
      {showSignModal && (
        <SignatureStudioModal
          savedSignatures={signatures}
          defaultName={settings.autofill.fullName || settings.authorName}
          onClose={() => setShowSignModal(false)}
          onPlaceSignature={({ dataUrl, label, kind, applyAllPages, saveToVault, includeCertStamp }) => {
            if (saveToVault) {
              onSaveSignature({
                id: `sig-${Date.now()}`,
                label,
                kind,
                dataUrl,
                createdAt: Date.now(),
              });
            }
            const pagesToSign = applyAllPages
              ? Array.from({ length: pageCount }, (_, i) => i + 1)
              : [currentPage];

            const newAnns: PdfAnnotation[] = pagesToSign.map((p, idx) => ({
              id: `sig-ann-${Date.now()}-${idx}`,
              page: p,
              type: 'signature',
              x: 0.12,
              y: 0.8,
              width: 0.34,
              height: 0.09,
              color: '#0f172a',
              imageDataUrl: dataUrl,
              author: settings.authorName,
              createdAt: Date.now(),
            }));

            if (includeCertStamp) {
              newAnns.push({
                id: `cert-ann-${Date.now()}`,
                page: currentPage,
                type: 'text',
                x: 0.48,
                y: 0.82,
                width: 0.42,
                height: 0.06,
                color: '#1d4ed8',
                fontSize: 9,
                text: `Signed locally by ${label} · ${new Date().toLocaleString()} (Device time, best-effort)`,
                createdAt: Date.now(),
              });
            }

            setHistory((h) => pushHistory(h, [...h.present, ...newAnns]));
            setShowSignModal(false);
            setMode('annotate');
            onToast(
              applyAllPages
                ? `Placed signature on all ${pageCount} pages. Tap Save to embed.`
                : 'Placed signature on page. Tap Save to embed permanently.'
            );
          }}
        />
      )}
    </div>
  );
}
