import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  Camera,
  Check,
  Crop,
  Download,
  FileCheck2,
  ImagePlus,
  Pipette,
  RotateCw,
  ScanLine,
  Sliders,
  Sparkles,
  SplitSquareHorizontal,
  Trash2,
} from 'lucide-react';
import {
  applyScanPipelineRGBA,
  DEFAULT_SCAN_ADJUSTMENTS,
  detectDocumentCorners,
  FILTER_PRESET_INFO,
  warpPerspectiveRGBA,
} from '../../engine/imaging';
import { buildSampleScannedPage, SAMPLE_SCAN_SPECS } from '../../engine/sampleScans';
import { createSearchablePdfFromImages } from '../../engine/pdfOperations';
import {
  extractSmartEntities,
  parseReceiptToCsv,
  suggestSmartFileName,
} from '../../engine/ocrLayout';
import { downloadBlob } from '../../engine/storage';
import type { Point2D, ScanAdjustments, ScannedPageItem } from '../../types/workspace';

interface ScannerStudioProps {
  onSaveScannedPdf: (name: string, bytes: Uint8Array, extractedText: string) => Promise<void>;
  onToast: (message: string) => void;
}

export function ScannerStudio({ onSaveScannedPdf, onToast }: ScannerStudioProps) {
  const [pages, setPages] = useState<ScannedPageItem[]>(() => [
    buildSampleScannedPage(SAMPLE_SCAN_SPECS[0]),
  ]);
  const [activeIndex, setActiveIndex] = useState(0);
  const [studioTab, setStudioTab] = useState<'enhance' | 'crop' | 'ocr' | 'capture'>('enhance');
  const [compareSplit, setCompareSplit] = useState<number>(50);
  const [compareEnabled, setCompareEnabled] = useState<boolean>(false);
  const [eyedropperActive, setEyedropperActive] = useState<boolean>(false);
  const [processMs, setProcessMs] = useState<number>(0);
  const [pageSize, setPageSize] = useState<'a4' | 'letter' | 'auto'>('a4');
  const [outputName, setOutputName] = useState<string>('');
  const [exporting, setExporting] = useState(false);

  // Camera state
  const [cameraActive, setCameraActive] = useState(false);
  const [cameraError, setCameraError] = useState('');
  const videoRef = useRef<HTMLVideoElement>(null);
  const streamRef = useRef<MediaStream | null>(null);

  // Canvases for preview pipeline
  const warpedRawUrlRef = useRef<string>('');
  const [rawPreviewUrl, setRawPreviewUrl] = useState<string>('');
  const [cleanedPreviewUrl, setCleanedPreviewUrl] = useState<string>('');
  const [draggingCorner, setDraggingCorner] = useState<number | null>(null);

  const fileInputRef = useRef<HTMLInputElement>(null);
  const cropStageRef = useRef<HTMLDivElement>(null);

  const activePage = pages[activeIndex] ?? pages[0];

  // Auto-suggest smart file name whenever pages/OCR change
  useEffect(() => {
    if (!activePage) return;
    setOutputName(suggestSmartFileName(activePage.ocrText, activePage.label));
  }, [activePage?.id]);

  // Stop camera cleanly on unmount or tab switch
  const stopCamera = useCallback(() => {
    if (streamRef.current) {
      streamRef.current.getTracks().forEach((t) => t.stop());
      streamRef.current = null;
    }
    setCameraActive(false);
  }, []);

  useEffect(() => () => stopCamera(), [stopCamera]);

  const startCamera = async () => {
    setCameraError('');
    if (!navigator.mediaDevices?.getUserMedia) {
      setCameraError('Camera API unavailable in this environment. Import photos or select a bundled sample below.');
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        video: { facingMode: { ideal: 'environment' }, width: { ideal: 1280 }, height: { ideal: 960 } },
        audio: false,
      });
      streamRef.current = stream;
      setCameraActive(true);
      setTimeout(() => {
        if (videoRef.current) {
          videoRef.current.srcObject = stream;
          videoRef.current.play().catch(() => {});
        }
      }, 50);
    } catch {
      setCameraError('Camera permission denied or no camera attached. Use Gallery Import or Bundled Samples below.');
    }
  };

  const captureCameraFrame = () => {
    const video = videoRef.current;
    if (!video || !video.videoWidth) return;
    const c = document.createElement('canvas');
    c.width = video.videoWidth;
    c.height = video.videoHeight;
    const ctx = c.getContext('2d')!;
    ctx.drawImage(video, 0, 0);
    const imgData = ctx.getImageData(0, 0, c.width, c.height);
    const corners = detectDocumentCorners(imgData.data, c.width, c.height);
    const newItem: ScannedPageItem = {
      id: `cam-${Date.now()}`,
      label: `Camera Capture ${pages.length + 1}`,
      sourceDataUrl: c.toDataURL('image/jpeg', 0.92),
      sourceWidth: c.width,
      sourceHeight: c.height,
      corners,
      rotation: 0,
      adjustments: { ...DEFAULT_SCAN_ADJUSTMENTS, filter: 'magic-color' },
      ocrText: 'Captured document page (edit or paste OCR text in the OCR tab to embed searchable text).',
      detectedType: 'document',
    };
    setPages((prev) => [...prev, newItem]);
    setActiveIndex(pages.length);
    stopCamera();
    setStudioTab('enhance');
    onToast('Captured frame and detected document corners.');
  };

  const handleGalleryImport = (files: FileList) => {
    Array.from(files).forEach((file) => {
      const reader = new FileReader();
      reader.onload = () => {
        const img = new Image();
        img.onload = () => {
          const maxDim = 900;
          const scale = Math.min(1, maxDim / Math.max(img.width, img.height));
          const w = Math.max(64, Math.floor(img.width * scale));
          const h = Math.max(64, Math.floor(img.height * scale));
          const c = document.createElement('canvas');
          c.width = w;
          c.height = h;
          const ctx = c.getContext('2d')!;
          ctx.drawImage(img, 0, 0, w, h);
          const data = ctx.getImageData(0, 0, w, h).data;
          const corners = detectDocumentCorners(data, w, h);
          const item: ScannedPageItem = {
            id: `img-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
            label: file.name.replace(/\.[^.]+$/, ''),
            sourceDataUrl: c.toDataURL('image/jpeg', 0.9),
            sourceWidth: w,
            sourceHeight: h,
            corners,
            rotation: 0,
            adjustments: { ...DEFAULT_SCAN_ADJUSTMENTS },
            ocrText: `Imported scan: ${file.name}\nDate: ${new Date().toISOString().slice(0, 10)}`,
            detectedType: 'document',
          };
          setPages((prev) => {
            const next = [...prev, item];
            setActiveIndex(next.length - 1);
            return next;
          });
          setStudioTab('enhance');
        };
        img.src = String(reader.result);
      };
      reader.readAsDataURL(file);
    });
  };

  const updateActivePage = useCallback(
    (updater: (p: ScannedPageItem) => ScannedPageItem) => {
      setPages((prev) =>
        prev.map((item, idx) => (idx === activeIndex ? updater(item) : item))
      );
    },
    [activeIndex]
  );

  const updateAdjustments = useCallback(
    (patch: Partial<ScanAdjustments>) => {
      updateActivePage((p) => ({
        ...p,
        adjustments: { ...p.adjustments, ...patch },
      }));
    },
    [updateActivePage]
  );

  // Run the real Perspective Warp + Illumination Division + Filter Pipeline whenever active page parameters change
  useEffect(() => {
    if (!activePage) return;
    let cancelled = false;
    const img = new Image();
    img.onload = () => {
      if (cancelled) return;
      const t0 = performance.now();

      // Load source into proxy canvas (max 540px wide for instant <100ms live preview)
      const proxyScale = Math.min(1, 520 / img.width);
      const sw = Math.max(64, Math.floor(img.width * proxyScale));
      const sh = Math.max(64, Math.floor(img.height * proxyScale));
      const srcCanvas = document.createElement('canvas');
      srcCanvas.width = sw;
      srcCanvas.height = sh;
      const srcCtx = srcCanvas.getContext('2d')!;
      srcCtx.drawImage(img, 0, 0, sw, sh);
      const srcRgba = srcCtx.getImageData(0, 0, sw, sh).data;

      // Perspective homography output dimensions
      const outW = 460;
      const outH = 600;
      const warpedRgba = warpPerspectiveRGBA(
        srcRgba,
        sw,
        sh,
        activePage.corners,
        outW,
        outH
      );

      // Build raw warped preview
      const rawCanvas = document.createElement('canvas');
      rawCanvas.width = outW;
      rawCanvas.height = outH;
      rawCanvas.getContext('2d')!.putImageData(
        new ImageData(new Uint8ClampedArray(warpedRgba), outW, outH),
        0,
        0
      );
      const rawUrl = rawCanvas.toDataURL('image/jpeg', 0.88);
      warpedRawUrlRef.current = rawUrl;

      // Run optical illumination + filter DSP pipeline
      const cleanedRgba = applyScanPipelineRGBA(
        warpedRgba,
        outW,
        outH,
        activePage.adjustments
      );

      // Apply rotation if needed
      const rot = activePage.rotation;
      const outCanvas = document.createElement('canvas');
      const rotated = rot === 90 || rot === 270;
      outCanvas.width = rotated ? outH : outW;
      outCanvas.height = rotated ? outW : outH;
      const outCtx = outCanvas.getContext('2d')!;

      const tempCanvas = document.createElement('canvas');
      tempCanvas.width = outW;
      tempCanvas.height = outH;
      tempCanvas.getContext('2d')!.putImageData(
        new ImageData(new Uint8ClampedArray(cleanedRgba), outW, outH),
        0,
        0
      );

      outCtx.save();
      outCtx.translate(outCanvas.width / 2, outCanvas.height / 2);
      outCtx.rotate((rot * Math.PI) / 180);
      outCtx.drawImage(tempCanvas, -outW / 2, -outH / 2);
      outCtx.restore();

      const elapsed = Math.round(performance.now() - t0);
      if (!cancelled) {
        setRawPreviewUrl(rawUrl);
        setCleanedPreviewUrl(outCanvas.toDataURL('image/jpeg', 0.92));
        setProcessMs(elapsed);
      }
    };
    img.src = activePage.sourceDataUrl;
    return () => {
      cancelled = true;
    };
  }, [activePage]);

  // White-point eyedropper handler on the preview image
  const handleEyedropperClick = (e: React.MouseEvent<HTMLImageElement>) => {
    if (!eyedropperActive || !rawPreviewUrl) return;
    const rect = e.currentTarget.getBoundingClientRect();
    const rx = (e.clientX - rect.left) / rect.width;
    const ry = (e.clientY - rect.top) / rect.height;
    const img = new Image();
    img.onload = () => {
      const c = document.createElement('canvas');
      c.width = img.width;
      c.height = img.height;
      const ctx = c.getContext('2d')!;
      ctx.drawImage(img, 0, 0);
      const px = ctx.getImageData(
        Math.floor(rx * img.width),
        Math.floor(ry * img.height),
        1,
        1
      ).data;
      updateAdjustments({ whitePoint: { r: px[0], g: px[1], b: px[2] } });
      setEyedropperActive(false);
      onToast(`Paper white-point calibrated to rgb(${px[0]}, ${px[1]}, ${px[2]}).`);
    };
    img.src = rawPreviewUrl;
  };

  // Drag corner handle in Crop tab
  const handleCornerPointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    if (draggingCorner === null || !cropStageRef.current) return;
    const rect = cropStageRef.current.getBoundingClientRect();
    const nx = Math.max(0.01, Math.min(0.99, (e.clientX - rect.left) / rect.width));
    const ny = Math.max(0.01, Math.min(0.99, (e.clientY - rect.top) / rect.height));
    updateActivePage((p) => {
      const next: [Point2D, Point2D, Point2D, Point2D] = [...p.corners] as [
        Point2D,
        Point2D,
        Point2D,
        Point2D,
      ];
      next[draggingCorner] = { x: nx, y: ny };
      return { ...p, corners: next };
    });
  };

  // Render full-resolution cleaned page for every item and build Searchable PDF
  const handleExportPdf = async () => {
    if (pages.length === 0) return;
    setExporting(true);
    try {
      const renderedPages: Array<{ dataUrl: string; ocrText: string }> = [];
      for (const page of pages) {
        const dataUrl = await new Promise<string>((resolve) => {
          const img = new Image();
          img.onload = () => {
            const c = document.createElement('canvas');
            c.width = img.width;
            c.height = img.height;
            const ctx = c.getContext('2d')!;
            ctx.drawImage(img, 0, 0);
            const srcRgba = ctx.getImageData(0, 0, c.width, c.height).data;
            const outW = 920;
            const outH = 1200;
            const warped = warpPerspectiveRGBA(srcRgba, c.width, c.height, page.corners, outW, outH);
            const cleaned = applyScanPipelineRGBA(warped, outW, outH, page.adjustments);
            const out = document.createElement('canvas');
            out.width = outW;
            out.height = outH;
            out.getContext('2d')!.putImageData(
              new ImageData(new Uint8ClampedArray(cleaned), outW, outH),
              0,
              0
            );
            resolve(out.toDataURL('image/jpeg', 0.9));
          };
          img.src = page.sourceDataUrl;
        });
        renderedPages.push({ dataUrl, ocrText: page.ocrText });
      }

      const bytes = await createSearchablePdfFromImages(renderedPages, pageSize);
      const finalName = outputName.trim().endsWith('.pdf')
        ? outputName.trim()
        : `${outputName.trim() || 'Scanned Document'}.pdf`;
      const combinedText = pages.map((p) => p.ocrText).join('\n\n');
      await onSaveScannedPdf(finalName, bytes, combinedText);
    } catch (err) {
      console.error(err);
      onToast('Export failed while creating PDF.');
    } finally {
      setExporting(false);
    }
  };

  const detectedEntities = useMemo(
    () => extractSmartEntities(activePage?.ocrText ?? ''),
    [activePage?.ocrText]
  );

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 py-6 space-y-6">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-4">
        <div>
          <h1 className="font-display text-2xl sm:text-3xl font-bold tracking-tight">
            Document Scanner
          </h1>
          <p className="text-sm text-[var(--ink-secondary)] mt-1">
            4-corner homography warp, background illumination division, 12 optical presets, and searchable PDF output.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2 shrink-0">
          <input
            ref={fileInputRef}
            type="file"
            accept="image/*"
            multiple
            className="hidden"
            onChange={(e) => {
              if (e.target.files?.length) {
                handleGalleryImport(e.target.files);
                e.target.value = '';
              }
            }}
          />
          <button
            type="button"
            onClick={() => fileInputRef.current?.click()}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] hover:bg-[var(--surface-elevated)] text-xs font-semibold min-h-[40px]"
          >
            <ImagePlus className="w-4 h-4" />
            Import Photo
          </button>
          <button
            type="button"
            onClick={() => {
              setStudioTab('capture');
              startCamera();
            }}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] hover:bg-[var(--surface-elevated)] text-xs font-semibold min-h-[40px]"
          >
            <Camera className="w-4 h-4" />
            Live Camera
          </button>
          <button
            type="button"
            disabled={exporting || pages.length === 0}
            onClick={handleExportPdf}
            className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-[var(--accent)] hover:bg-[var(--accent-hover)] disabled:opacity-50 text-[var(--accent-ink)] text-xs font-semibold min-h-[40px]"
          >
            <FileCheck2 className="w-4 h-4" />
            {exporting ? 'Building PDF…' : `Save Searchable PDF (${pages.length})`}
          </button>
        </div>
      </div>

      {/* Bundled Sample Test Captures Bar */}
      <div className="flex items-center gap-2 overflow-x-auto pb-1">
        <span className="text-xs font-medium text-[var(--ink-muted)] shrink-0">
          Test Captures:
        </span>
        {SAMPLE_SCAN_SPECS.map((spec) => (
          <button
            key={spec.id}
            type="button"
            onClick={() => {
              const item = buildSampleScannedPage(spec);
              setPages((prev) => [...prev, item]);
              setActiveIndex(pages.length);
              setStudioTab('enhance');
              onToast(`Loaded "${spec.label}" (${spec.challenge}).`);
            }}
            className="px-3 py-1.5 rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-card)] hover:border-[var(--accent)] text-xs font-medium whitespace-nowrap shrink-0 min-h-[34px]"
          >
            + {spec.label}
          </button>
        ))}
      </div>

      {/* Main 2-Column Studio Workspace */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        {/* Left: Visual Preview / Crop / Camera Stage */}
        <div className="lg:col-span-7 rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] overflow-hidden">
          <div className="flex flex-wrap items-center justify-between gap-2 px-4 py-3 border-b border-[var(--border-hairline)]">
            <div className="flex items-center gap-1">
              {(
                [
                  { id: 'enhance', label: 'Enhance', icon: Sliders },
                  { id: 'crop', label: '4-Corner Crop', icon: Crop },
                  { id: 'ocr', label: 'OCR & Extract', icon: Sparkles },
                  { id: 'capture', label: 'Camera', icon: Camera },
                ] as const
              ).map((t) => {
                const Icon = t.icon;
                return (
                  <button
                    key={t.id}
                    type="button"
                    onClick={() => {
                      setStudioTab(t.id);
                      if (t.id !== 'capture') stopCamera();
                    }}
                    className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-medium min-h-[34px] ${
                      studioTab === t.id
                        ? 'bg-[var(--accent)] text-[var(--accent-ink)]'
                        : 'text-[var(--ink-secondary)] hover:bg-[var(--surface-elevated)]'
                    }`}
                  >
                    <Icon className="w-3.5 h-3.5" />
                    {t.label}
                  </button>
                );
              })}
            </div>

            {studioTab === 'enhance' && (
              <div className="flex items-center gap-2 text-xs">
                <span className="font-mono tabular-nums text-[var(--ink-muted)]">
                  {processMs} ms
                </span>
                <button
                  type="button"
                  onClick={() => setCompareEnabled((v) => !v)}
                  className={`inline-flex items-center gap-1 px-2.5 py-1 rounded-lg border text-xs font-medium ${
                    compareEnabled
                      ? 'border-[var(--accent)] bg-[var(--accent-soft)] text-[var(--accent)]'
                      : 'border-[var(--border-hairline)] text-[var(--ink-secondary)]'
                  }`}
                >
                  <SplitSquareHorizontal className="w-3.5 h-3.5" />
                  Compare
                </button>
                <button
                  type="button"
                  aria-label="Rotate page 90 degrees"
                  onClick={() =>
                    updateActivePage((p) => ({
                      ...p,
                      rotation: ((p.rotation + 90) % 360) as 0 | 90 | 180 | 270,
                    }))
                  }
                  className="p-1.5 rounded-lg border border-[var(--border-hairline)] hover:bg-[var(--surface-elevated)]"
                >
                  <RotateCw className="w-3.5 h-3.5" />
                </button>
              </div>
            )}
          </div>

          <div className="p-5 bg-[var(--surface-elevated)]/60 flex flex-col items-center justify-center min-h-[460px]">
            {studioTab === 'capture' && (
              <div className="w-full max-w-md space-y-4 text-center">
                {cameraActive ? (
                  <>
                    <div className="relative rounded-xl overflow-hidden bg-black border border-[var(--border-strong)]">
                      <video ref={videoRef} playsInline muted className="w-full h-auto block" />
                      <div className="absolute inset-6 border-2 border-[var(--accent)]/80 rounded-lg pointer-events-none" />
                      <div className="absolute bottom-3 left-1/2 -translate-x-1/2 px-3 py-1 rounded-lg bg-black/70 text-white text-xs">
                        Align document inside frame · Hold steady
                      </div>
                    </div>
                    <div className="flex justify-center gap-3">
                      <button
                        type="button"
                        onClick={captureCameraFrame}
                        className="inline-flex items-center gap-2 px-5 py-2.5 rounded-xl bg-[var(--accent)] text-[var(--accent-ink)] text-sm font-semibold min-h-[44px]"
                      >
                        <ScanLine className="w-4 h-4" />
                        Capture Page
                      </button>
                      <button
                        type="button"
                        onClick={stopCamera}
                        className="px-4 py-2.5 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] text-sm font-medium min-h-[44px]"
                      >
                        Stop
                      </button>
                    </div>
                  </>
                ) : (
                  <div className="p-6 rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] space-y-3">
                    <Camera className="w-9 h-9 text-[var(--ink-muted)] mx-auto" />
                    <h3 className="font-display font-semibold text-sm">On-Device Camera Scanner</h3>
                    <p className="text-xs text-[var(--ink-secondary)]">
                      {cameraError || 'Start your device camera for live document capture, or import photos directly.'}
                    </p>
                    <div className="flex justify-center gap-2 pt-2">
                      <button
                        type="button"
                        onClick={startCamera}
                        className="px-4 py-2 rounded-xl bg-[var(--accent)] text-[var(--accent-ink)] text-xs font-semibold min-h-[40px]"
                      >
                        Enable Camera
                      </button>
                      <button
                        type="button"
                        onClick={() => fileInputRef.current?.click()}
                        className="px-4 py-2 rounded-xl border border-[var(--border-hairline)] text-xs font-semibold min-h-[40px]"
                      >
                        Pick from Gallery
                      </button>
                    </div>
                  </div>
                )}
              </div>
            )}

            {studioTab === 'crop' && activePage && (
              <div className="space-y-3 w-full flex flex-col items-center">
                <div
                  ref={cropStageRef}
                  onPointerMove={handleCornerPointerMove}
                  onPointerUp={() => setDraggingCorner(null)}
                  onPointerLeave={() => setDraggingCorner(null)}
                  className="relative max-w-[380px] w-full select-none touch-none rounded-xl overflow-hidden border border-[var(--border-strong)]"
                >
                  <img
                    src={activePage.sourceDataUrl}
                    alt="Original capture for 4-corner perspective adjustment"
                    className="w-full h-auto block pointer-events-none"
                  />
                  <svg
                    viewBox="0 0 100 100"
                    preserveAspectRatio="none"
                    className="absolute inset-0 w-full h-full pointer-events-none"
                  >
                    <polygon
                      points={activePage.corners
                        .map((c) => `${(c.x * 100).toFixed(2)},${(c.y * 100).toFixed(2)}`)
                        .join(' ')}
                      fill="rgba(37, 99, 235, 0.14)"
                      stroke="#2563eb"
                      strokeWidth="0.7"
                    />
                  </svg>
                  {activePage.corners.map((corner, idx) => (
                    <button
                      key={idx}
                      type="button"
                      aria-label={`Drag corner ${idx + 1}`}
                      onPointerDown={(e) => {
                        e.stopPropagation();
                        setDraggingCorner(idx);
                      }}
                      style={{
                        left: `${corner.x * 100}%`,
                        top: `${corner.y * 100}%`,
                      }}
                      className="absolute -translate-x-1/2 -translate-y-1/2 w-6 h-6 rounded-full bg-[var(--accent)] border-2 border-white shadow-md cursor-grab active:cursor-grabbing"
                    />
                  ))}
                </div>
                <div className="flex items-center gap-3 text-xs">
                  <button
                    type="button"
                    onClick={() => {
                      const img = new Image();
                      img.onload = () => {
                        const c = document.createElement('canvas');
                        c.width = img.width;
                        c.height = img.height;
                        const ctx = c.getContext('2d')!;
                        ctx.drawImage(img, 0, 0);
                        const detected = detectDocumentCorners(
                          ctx.getImageData(0, 0, c.width, c.height).data,
                          c.width,
                          c.height
                        );
                        updateActivePage((p) => ({ ...p, corners: detected }));
                        onToast('Auto-detected document edges.');
                      };
                      img.src = activePage.sourceDataUrl;
                    }}
                    className="px-3.5 py-2 rounded-xl bg-[var(--surface-card)] border border-[var(--border-hairline)] font-semibold hover:border-[var(--accent)]"
                  >
                    Auto-Detect Edges
                  </button>
                  <button
                    type="button"
                    onClick={() => setStudioTab('enhance')}
                    className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl bg-[var(--accent)] text-[var(--accent-ink)] font-semibold"
                  >
                    <Check className="w-3.5 h-3.5" />
                    Apply Perspective Warp
                  </button>
                </div>
              </div>
            )}

            {(studioTab === 'enhance' || studioTab === 'ocr') && cleanedPreviewUrl && (
              <div className="space-y-3 flex flex-col items-center w-full">
                <div className="relative max-w-[390px] w-full rounded-xl overflow-hidden shadow-md border border-[var(--border-hairline)] bg-white">
                  <img
                    src={cleanedPreviewUrl}
                    alt={`Cleaned scan preview of ${activePage.label}`}
                    onClick={handleEyedropperClick}
                    className={`w-full h-auto block ${eyedropperActive ? 'cursor-crosshair' : ''}`}
                  />

                  {compareEnabled && rawPreviewUrl && (
                    <>
                      <div
                        className="absolute inset-0 overflow-hidden pointer-events-none"
                        style={{ clipPath: `inset(0 ${100 - compareSplit}% 0 0)` }}
                      >
                        <img
                          src={rawPreviewUrl}
                          alt="Original unenhanced capture"
                          className="w-full h-full object-cover"
                        />
                      </div>
                      <div
                        className="absolute top-0 bottom-0 w-0.5 bg-[var(--accent)] pointer-events-none"
                        style={{ left: `${compareSplit}%` }}
                      />
                      <span className="absolute top-2 left-2 px-2 py-0.5 rounded bg-black/70 text-white text-[10px] font-mono">
                        Original
                      </span>
                      <span className="absolute top-2 right-2 px-2 py-0.5 rounded bg-[var(--accent)] text-white text-[10px] font-mono">
                        Cleaned
                      </span>
                    </>
                  )}
                </div>

                {compareEnabled && (
                  <div className="w-full max-w-[390px] flex items-center gap-3 text-xs">
                    <span className="text-[var(--ink-muted)]">Before</span>
                    <input
                      type="range"
                      aria-label="Before and after comparison split"
                      min={5}
                      max={95}
                      value={compareSplit}
                      onChange={(e) => setCompareSplit(Number(e.target.value))}
                      className="flex-1 accent-[var(--accent)]"
                    />
                    <span className="text-[var(--ink-muted)]">After</span>
                  </div>
                )}

                {eyedropperActive && (
                  <p className="text-xs font-medium text-[var(--accent)]">
                    Click any paper background spot on the preview to calibrate pure white-point.
                  </p>
                )}
              </div>
            )}
          </div>

          {/* Multi-Page Scan Tray */}
          <div className="px-4 py-3 border-t border-[var(--border-hairline)] flex items-center gap-2.5 overflow-x-auto">
            {pages.map((p, idx) => (
              <div
                key={p.id}
                className={`relative flex items-center gap-2 px-2.5 py-2 rounded-xl border text-xs shrink-0 ${
                  idx === activeIndex
                    ? 'border-[var(--accent)] bg-[var(--accent-soft)]'
                    : 'border-[var(--border-hairline)] bg-[var(--surface-canvas)]'
                }`}
              >
                <button
                  type="button"
                  onClick={() => setActiveIndex(idx)}
                  className="text-left font-medium max-w-[130px] truncate"
                >
                  {idx + 1}. {p.label}
                </button>
                {pages.length > 1 && (
                  <button
                    type="button"
                    aria-label={`Remove scanned page ${p.label}`}
                    onClick={() => {
                      setPages((prev) => prev.filter((_, i) => i !== idx));
                      setActiveIndex((cur) => Math.max(0, Math.min(cur, pages.length - 2)));
                    }}
                    className="text-[var(--ink-muted)] hover:text-red-600 p-0.5"
                  >
                    <Trash2 className="w-3.5 h-3.5" />
                  </button>
                )}
              </div>
            ))}
          </div>
        </div>

        {/* Right: Optical Filter Presets, Manual Sliders, OCR & Export */}
        <div className="lg:col-span-5 space-y-5">
          {studioTab === 'ocr' && activePage ? (
            <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-5 space-y-4">
              <div className="flex items-center justify-between">
                <div>
                  <h2 className="font-display font-semibold text-sm">
                    On-Device OCR Text Layer
                  </h2>
                  <p className="text-xs text-[var(--ink-muted)]">
                    Best-effort offline layout &amp; text layer embedded invisibly into Searchable PDF.
                  </p>
                </div>
              </div>

              <textarea
                aria-label="Extracted OCR text layer"
                value={activePage.ocrText}
                onChange={(e) => {
                  const val = e.target.value;
                  updateActivePage((p) => ({ ...p, ocrText: val }));
                }}
                rows={7}
                className="w-full p-3 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-xs font-mono leading-relaxed"
              />

              <div className="space-y-2">
                <h3 className="text-xs font-semibold text-[var(--ink-secondary)]">
                  Smart Extracted Entities ({detectedEntities.length})
                </h3>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                  {detectedEntities.map((ent) => (
                    <button
                      key={`${ent.kind}-${ent.value}`}
                      type="button"
                      onClick={() => {
                        navigator.clipboard?.writeText(ent.value);
                        onToast(`Copied ${ent.label}: ${ent.value}`);
                      }}
                      className="p-2.5 rounded-xl border border-[var(--border-hairline)] hover:border-[var(--accent)] text-left text-xs"
                    >
                      <div className="text-[10px] text-[var(--ink-muted)]">{ent.label}</div>
                      <div className="font-mono font-medium truncate">{ent.value}</div>
                    </button>
                  ))}
                </div>
              </div>

              <div className="flex flex-wrap gap-2 pt-2 border-t border-[var(--border-hairline)]">
                <button
                  type="button"
                  onClick={() => {
                    const parsed = parseReceiptToCsv(activePage.ocrText);
                    downloadBlob(new Blob([parsed.csv], { type: 'text/csv' }), 'receipt-extract.csv');
                    onToast(`Exported receipt CSV (${parsed.merchant} · ${parsed.total || 'parsed'}).`);
                  }}
                  className="inline-flex items-center gap-1.5 px-3 py-2 rounded-xl border border-[var(--border-hairline)] hover:bg-[var(--surface-elevated)] text-xs font-semibold"
                >
                  <Download className="w-3.5 h-3.5" />
                  Export Receipt CSV
                </button>
                <button
                  type="button"
                  onClick={() => {
                    downloadBlob(
                      new Blob([activePage.ocrText], { type: 'text/plain' }),
                      `${activePage.label}.txt`
                    );
                  }}
                  className="inline-flex items-center gap-1.5 px-3 py-2 rounded-xl border border-[var(--border-hairline)] hover:bg-[var(--surface-elevated)] text-xs font-semibold"
                >
                  <Download className="w-3.5 h-3.5" />
                  Export Plain Text
                </button>
              </div>
            </div>
          ) : (
            activePage && (
              <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-5 space-y-5">
                {/* 12 Optical Filter Presets */}
                <div className="space-y-2.5">
                  <div className="flex items-center justify-between">
                    <h2 className="font-display font-semibold text-sm">Optical Filter Presets</h2>
                    <button
                      type="button"
                      onClick={() => setEyedropperActive((v) => !v)}
                      className={`inline-flex items-center gap-1 px-2.5 py-1 rounded-lg text-xs font-medium border ${
                        eyedropperActive
                          ? 'border-[var(--accent)] bg-[var(--accent-soft)] text-[var(--accent)]'
                          : 'border-[var(--border-hairline)] text-[var(--ink-secondary)]'
                      }`}
                    >
                      <Pipette className="w-3.5 h-3.5" />
                      White-Point
                    </button>
                  </div>

                  <div className="grid grid-cols-3 gap-2">
                    {FILTER_PRESET_INFO.map((preset) => {
                      const active = activePage.adjustments.filter === preset.id;
                      return (
                        <button
                          key={preset.id}
                          type="button"
                          onClick={() => updateAdjustments({ filter: preset.id })}
                          className={`px-2.5 py-2 rounded-xl border text-left transition-colors min-h-[42px] ${
                            active
                              ? 'border-[var(--accent)] bg-[var(--accent-soft)] text-[var(--accent)] font-semibold'
                              : 'border-[var(--border-hairline)] text-[var(--ink-secondary)] hover:text-[var(--ink-primary)]'
                          }`}
                        >
                          <div className="text-xs truncate">{preset.label}</div>
                        </button>
                      );
                    })}
                  </div>
                </div>

                {/* Non-Destructive Manual Adjustments */}
                <div className="space-y-3 pt-4 border-t border-[var(--border-hairline)]">
                  <div className="flex items-center justify-between">
                    <h3 className="font-display font-semibold text-xs text-[var(--ink-secondary)]">
                      Manual Adjustments (Non-Destructive)
                    </h3>
                    <button
                      type="button"
                      onClick={() =>
                        updateActivePage((p) => ({
                          ...p,
                          adjustments: { ...DEFAULT_SCAN_ADJUSTMENTS, filter: p.adjustments.filter },
                        }))
                      }
                      className="text-xs text-[var(--accent)] hover:underline"
                    >
                      Reset
                    </button>
                  </div>

                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-x-4 gap-y-2.5 text-xs">
                    {(
                      [
                        ['intensity', 'Filter Intensity', 0, 100],
                        ['backgroundWhitening', 'Background Whitening', 0, 100],
                        ['inkBoost', 'Ink Boost', 0, 100],
                        ['sharpness', 'Text Sharpness', 0, 100],
                        ['brightness', 'Brightness', -50, 50],
                        ['contrast', 'Contrast', -50, 50],
                        ['shadows', 'Shadow Lift', -50, 50],
                        ['temperature', 'Warmth / Tint', -50, 50],
                      ] as const
                    ).map(([key, label, min, max]) => (
                      <label key={key} className="space-y-1 block">
                        <div className="flex justify-between">
                          <span className="text-[var(--ink-secondary)]">{label}</span>
                          <span className="font-mono tabular-nums text-[var(--ink-muted)]">
                            {activePage.adjustments[key]}
                          </span>
                        </div>
                        <input
                          type="range"
                          min={min}
                          max={max}
                          value={activePage.adjustments[key]}
                          onChange={(e) => updateAdjustments({ [key]: Number(e.target.value) })}
                          className="w-full accent-[var(--accent)]"
                        />
                      </label>
                    ))}
                  </div>
                </div>
              </div>
            )
          )}

          {/* Export Output Settings */}
          <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-5 space-y-3">
            <h3 className="font-display font-semibold text-sm">Output PDF Settings</h3>
            <div className="space-y-2.5 text-xs">
              <div className="space-y-1">
                <label htmlFor="scan-filename" className="text-[var(--ink-secondary)] font-medium">
                  Smart Suggested Filename
                </label>
                <input
                  id="scan-filename"
                  type="text"
                  value={outputName}
                  onChange={(e) => setOutputName(e.target.value)}
                  className="w-full h-10 px-3 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-sm"
                />
              </div>
              <div className="flex items-center justify-between gap-3">
                <span className="text-[var(--ink-secondary)] font-medium">Page Size</span>
                <div className="flex items-center gap-1">
                  {(['a4', 'letter', 'auto'] as const).map((sz) => (
                    <button
                      key={sz}
                      type="button"
                      onClick={() => setPageSize(sz)}
                      className={`px-3 py-1.5 rounded-lg uppercase font-mono text-[11px] ${
                        pageSize === sz
                          ? 'bg-[var(--accent)] text-[var(--accent-ink)] font-semibold'
                          : 'border border-[var(--border-hairline)] text-[var(--ink-secondary)]'
                      }`}
                    >
                      {sz}
                    </button>
                  ))}
                </div>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
