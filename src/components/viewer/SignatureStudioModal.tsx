import { useEffect, useRef, useState } from 'react';
import { Check, Eraser, ImagePlus, PenTool, Type, X } from 'lucide-react';
import { removeSignatureBackgroundRGBA } from '../../engine/imaging';
import type { SavedSignature } from '../../types/workspace';

interface SignatureStudioModalProps {
  savedSignatures: SavedSignature[];
  defaultName: string;
  onClose: () => void;
  onPlaceSignature: (payload: {
    dataUrl: string;
    label: string;
    kind: SavedSignature['kind'];
    applyAllPages: boolean;
    saveToVault: boolean;
    includeCertStamp: boolean;
  }) => void;
}

const INK_COLORS = [
  { label: 'Obsidian Ink', value: '#0f172a' },
  { label: 'Royal Blue', value: '#1d4ed8' },
  { label: 'Slate Gray', value: '#334155' },
];

const SCRIPT_FONTS = [
  { label: 'Executive Italic', css: 'italic 44px Georgia, "Times New Roman", serif' },
  { label: 'Brush Script', css: 'italic 46px "Brush Script MT", "Segoe Script", cursive' },
  { label: 'Clean Monogram', css: '600 36px "Plus Jakarta Sans", sans-serif' },
];

export function SignatureStudioModal({
  savedSignatures,
  defaultName,
  onClose,
  onPlaceSignature,
}: SignatureStudioModalProps) {
  const [tab, setTab] = useState<'draw' | 'type' | 'upload' | 'saved'>(
    savedSignatures.length > 0 ? 'saved' : 'draw'
  );
  const [inkColor, setInkColor] = useState('#0f172a');
  const [typedText, setTypedText] = useState(defaultName || 'Jordan Ellis');
  const [fontIdx, setFontIdx] = useState(0);
  const [kind, setKind] = useState<SavedSignature['kind']>('signature');
  const [applyAllPages, setApplyAllPages] = useState(false);
  const [saveToVault, setSaveToVault] = useState(true);
  const [includeCertStamp, setIncludeCertStamp] = useState(false);
  const [uploadedDataUrl, setUploadedDataUrl] = useState<string>('');
  const [hasDrawn, setHasDrawn] = useState(false);

  const canvasRef = useRef<HTMLCanvasElement>(null);
  const drawingRef = useRef(false);
  const lastPtRef = useRef<{ x: number; y: number } | null>(null);

  useEffect(() => {
    if (tab !== 'draw') return;
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (ctx) {
      ctx.lineCap = 'round';
      ctx.lineJoin = 'round';
    }
  }, [tab]);

  const clearCanvas = () => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    ctx?.clearRect(0, 0, canvas.width, canvas.height);
    setHasDrawn(false);
  };

  const getPointerPos = (e: React.PointerEvent<HTMLCanvasElement>) => {
    const canvas = canvasRef.current!;
    const rect = canvas.getBoundingClientRect();
    return {
      x: ((e.clientX - rect.left) / rect.width) * canvas.width,
      y: ((e.clientY - rect.top) / rect.height) * canvas.height,
    };
  };

  const handlePointerDown = (e: React.PointerEvent<HTMLCanvasElement>) => {
    e.currentTarget.setPointerCapture(e.pointerId);
    drawingRef.current = true;
    lastPtRef.current = getPointerPos(e);
    setHasDrawn(true);
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLCanvasElement>) => {
    if (!drawingRef.current || !lastPtRef.current) return;
    const canvas = canvasRef.current!;
    const ctx = canvas.getContext('2d')!;
    const pos = getPointerPos(e);
    ctx.strokeStyle = inkColor;
    ctx.lineWidth = e.pressure && e.pressure > 0 ? Math.max(2, e.pressure * 5.5) : 3.2;
    ctx.beginPath();
    ctx.moveTo(lastPtRef.current.x, lastPtRef.current.y);
    ctx.lineTo(pos.x, pos.y);
    ctx.stroke();
    lastPtRef.current = pos;
  };

  const handlePointerUp = () => {
    drawingRef.current = false;
    lastPtRef.current = null;
  };

  const handleImageUpload = (file: File) => {
    const reader = new FileReader();
    reader.onload = () => {
      const img = new Image();
      img.onload = () => {
        const c = document.createElement('canvas');
        const maxW = 520;
        const scale = Math.min(1, maxW / img.width);
        c.width = Math.max(1, Math.floor(img.width * scale));
        c.height = Math.max(1, Math.floor(img.height * scale));
        const ctx = c.getContext('2d')!;
        ctx.drawImage(img, 0, 0, c.width, c.height);
        const imgData = ctx.getImageData(0, 0, c.width, c.height);
        const cleaned = removeSignatureBackgroundRGBA(imgData.data, c.width, c.height);
        ctx.putImageData(new ImageData(new Uint8ClampedArray(cleaned), c.width, c.height), 0, 0);
        setUploadedDataUrl(c.toDataURL('image/png'));
      };
      img.src = String(reader.result);
    };
    reader.readAsDataURL(file);
  };

  const buildTypedDataUrl = (): string => {
    const c = document.createElement('canvas');
    c.width = 520;
    c.height = 160;
    const ctx = c.getContext('2d')!;
    ctx.clearRect(0, 0, c.width, c.height);
    ctx.fillStyle = inkColor;
    ctx.font = SCRIPT_FONTS[fontIdx].css;
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    ctx.fillText(typedText.trim() || 'Signature', c.width / 2, c.height / 2);
    return c.toDataURL('image/png');
  };

  const handleConfirm = () => {
    let dataUrl = '';
    let label = kind === 'initials' ? 'Initials' : 'Signature';

    if (tab === 'draw') {
      if (!hasDrawn || !canvasRef.current) return;
      dataUrl = canvasRef.current.toDataURL('image/png');
      label = `${defaultName} (Drawn)`;
    } else if (tab === 'type') {
      if (!typedText.trim()) return;
      dataUrl = buildTypedDataUrl();
      label = typedText.trim();
    } else if (tab === 'upload') {
      if (!uploadedDataUrl) return;
      dataUrl = uploadedDataUrl;
      label = 'Captured Signature';
    } else {
      return;
    }

    onPlaceSignature({
      dataUrl,
      label,
      kind,
      applyAllPages,
      saveToVault,
      includeCertStamp,
    });
  };

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label="Signature Studio"
      className="fixed inset-0 z-50 bg-black/55 backdrop-blur-xs flex items-center justify-center p-4"
    >
      <div className="w-full max-w-xl rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] overflow-hidden flex flex-col max-h-[90vh]">
        <div className="flex items-center justify-between px-5 py-4 border-b border-[var(--border-hairline)]">
          <div>
            <h2 className="font-display font-bold text-base">Signature Studio</h2>
            <p className="text-xs text-[var(--ink-muted)]">
              Stored locally on your device. Transparent PNG output.
            </p>
          </div>
          <button
            type="button"
            aria-label="Close signature studio"
            onClick={onClose}
            className="p-2 rounded-lg text-[var(--ink-muted)] hover:text-[var(--ink-primary)] min-w-[38px] min-h-[38px] flex items-center justify-center"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        {/* Mode Tabs */}
        <div className="flex items-center gap-1 px-5 pt-4">
          {(
            [
              { id: 'draw', label: 'Draw', icon: PenTool },
              { id: 'type', label: 'Type', icon: Type },
              { id: 'upload', label: 'Paper Capture', icon: ImagePlus },
              { id: 'saved', label: `Saved (${savedSignatures.length})`, icon: Check },
            ] as const
          ).map((item) => {
            const Icon = item.icon;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => setTab(item.id)}
                className={`inline-flex items-center gap-1.5 px-3 py-2 rounded-lg text-xs font-medium min-h-[36px] transition-colors ${
                  tab === item.id
                    ? 'bg-[var(--accent)] text-[var(--accent-ink)]'
                    : 'bg-[var(--surface-elevated)] text-[var(--ink-secondary)] hover:text-[var(--ink-primary)]'
                }`}
              >
                <Icon className="w-3.5 h-3.5" />
                {item.label}
              </button>
            );
          })}
        </div>

        <div className="p-5 space-y-4 overflow-y-auto">
          {tab === 'draw' && (
            <div className="space-y-3">
              <div className="flex items-center justify-between">
                <div className="flex items-center gap-2">
                  {INK_COLORS.map((c) => (
                    <button
                      key={c.value}
                      type="button"
                      aria-label={c.label}
                      onClick={() => setInkColor(c.value)}
                      className={`w-7 h-7 rounded-full border-2 transition-transform ${
                        inkColor === c.value ? 'border-[var(--accent)] scale-110' : 'border-transparent'
                      }`}
                      style={{ backgroundColor: c.value }}
                    />
                  ))}
                </div>
                <button
                  type="button"
                  onClick={clearCanvas}
                  className="inline-flex items-center gap-1.5 text-xs font-medium text-[var(--ink-secondary)] hover:text-[var(--ink-primary)]"
                >
                  <Eraser className="w-3.5 h-3.5" />
                  Clear
                </button>
              </div>
              <div className="rounded-xl border border-[var(--border-strong)] bg-white overflow-hidden">
                <canvas
                  ref={canvasRef}
                  width={540}
                  height={180}
                  onPointerDown={handlePointerDown}
                  onPointerMove={handlePointerMove}
                  onPointerUp={handlePointerUp}
                  onPointerCancel={handlePointerUp}
                  className="w-full h-44 touch-none cursor-crosshair block"
                />
              </div>
            </div>
          )}

          {tab === 'type' && (
            <div className="space-y-3">
              <input
                type="text"
                value={typedText}
                onChange={(e) => setTypedText(e.target.value)}
                placeholder="Type your signature or initials"
                className="w-full h-11 px-3.5 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-sm"
              />
              <div className="grid grid-cols-1 sm:grid-cols-3 gap-2">
                {SCRIPT_FONTS.map((f, idx) => (
                  <button
                    key={f.label}
                    type="button"
                    onClick={() => setFontIdx(idx)}
                    className={`p-3 rounded-xl border text-center bg-white text-slate-900 ${
                      fontIdx === idx ? 'border-[var(--accent)] ring-1 ring-[var(--accent)]' : 'border-slate-200'
                    }`}
                  >
                    <div
                      className="truncate text-lg"
                      style={{ font: f.css.replace(/\d+px/, '22px'), color: inkColor }}
                    >
                      {typedText || 'Signature'}
                    </div>
                    <div className="text-[11px] text-slate-500 mt-1">{f.label}</div>
                  </button>
                ))}
              </div>
            </div>
          )}

          {tab === 'upload' && (
            <div className="space-y-3">
              <p className="text-xs text-[var(--ink-secondary)]">
                Upload a photo of a handwritten signature on paper. Our on-device luminance-to-alpha filter removes the paper background automatically.
              </p>
              <input
                type="file"
                accept="image/png,image/jpeg,image/webp"
                onChange={(e) => {
                  const file = e.target.files?.[0];
                  if (file) handleImageUpload(file);
                }}
                className="block w-full text-xs text-[var(--ink-secondary)] file:mr-3 file:py-2 file:px-4 file:rounded-lg file:border-0 file:bg-[var(--accent-soft)] file:text-[var(--accent)] file:font-semibold"
              />
              {uploadedDataUrl && (
                <div className="h-32 rounded-xl border border-[var(--border-hairline)] bg-[repeating-conic-gradient(#e2e8f0_0%_25%,#ffffff_0%_50%)] bg-[length:16px_16px] flex items-center justify-center p-3">
                  <img
                    src={uploadedDataUrl}
                    alt="Transparent extracted signature"
                    className="max-h-full max-w-full object-contain"
                  />
                </div>
              )}
            </div>
          )}

          {tab === 'saved' && (
            <div className="space-y-3">
              {savedSignatures.length === 0 ? (
                <p className="text-xs text-[var(--ink-muted)] py-6 text-center">
                  No saved signatures yet. Draw or type one to store it locally.
                </p>
              ) : (
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                  {savedSignatures.map((sig) => (
                    <button
                      key={sig.id}
                      type="button"
                      onClick={() =>
                        onPlaceSignature({
                          dataUrl: sig.dataUrl,
                          label: sig.label,
                          kind: sig.kind,
                          applyAllPages,
                          saveToVault: false,
                          includeCertStamp,
                        })
                      }
                      className="p-3 rounded-xl border border-[var(--border-hairline)] hover:border-[var(--accent)] bg-[var(--surface-canvas)] text-left space-y-2"
                    >
                      <div className="h-16 bg-white rounded-lg border border-slate-200 flex items-center justify-center p-2">
                        <img
                          src={sig.dataUrl}
                          alt={sig.label}
                          className="max-h-full max-w-full object-contain"
                        />
                      </div>
                      <div className="text-xs font-medium truncate">
                        {sig.label} · {sig.kind}
                      </div>
                    </button>
                  ))}
                </div>
              )}
            </div>
          )}

          {/* Placement Options */}
          <div className="pt-3 border-t border-[var(--border-hairline)] space-y-2.5">
            <div className="flex flex-wrap items-center gap-4 text-xs">
              <label className="inline-flex items-center gap-2 cursor-pointer">
                <input
                  type="checkbox"
                  checked={applyAllPages}
                  onChange={(e) => setApplyAllPages(e.target.checked)}
                  className="accent-[var(--accent)]"
                />
                Sign / initial all pages
              </label>
              <label className="inline-flex items-center gap-2 cursor-pointer">
                <input
                  type="checkbox"
                  checked={saveToVault}
                  onChange={(e) => setSaveToVault(e.target.checked)}
                  className="accent-[var(--accent)]"
                />
                Save for reuse locally
              </label>
              <label className="inline-flex items-center gap-2 cursor-pointer">
                <input
                  type="checkbox"
                  checked={includeCertStamp}
                  onChange={(e) => setIncludeCertStamp(e.target.checked)}
                  className="accent-[var(--accent)]"
                />
                Add device timestamp stamp (Best-effort)
              </label>
            </div>
            <div className="flex items-center gap-2 text-xs">
              <span className="text-[var(--ink-muted)]">Kind:</span>
              {(['signature', 'initials', 'stamp'] as const).map((k) => (
                <button
                  key={k}
                  type="button"
                  onClick={() => setKind(k)}
                  className={`px-2.5 py-1 rounded-md capitalize ${
                    kind === k
                      ? 'bg-[var(--accent-soft)] text-[var(--accent)] font-semibold'
                      : 'text-[var(--ink-secondary)]'
                  }`}
                >
                  {k}
                </button>
              ))}
            </div>
          </div>
        </div>

        {tab !== 'saved' && (
          <div className="flex items-center justify-end gap-2 px-5 py-3.5 border-t border-[var(--border-hairline)] bg-[var(--surface-subtle)]/50">
            <button
              type="button"
              onClick={onClose}
              className="px-4 py-2 rounded-xl border border-[var(--border-hairline)] text-sm font-medium min-h-[40px]"
            >
              Cancel
            </button>
            <button
              type="button"
              onClick={handleConfirm}
              disabled={
                (tab === 'draw' && !hasDrawn) ||
                (tab === 'type' && !typedText.trim()) ||
                (tab === 'upload' && !uploadedDataUrl)
              }
              className="px-4 py-2 rounded-xl bg-[var(--accent)] hover:bg-[var(--accent-hover)] disabled:opacity-40 text-[var(--accent-ink)] text-sm font-semibold min-h-[40px]"
            >
              Place on Document
            </button>
          </div>
        )}
      </div>
    </div>
  );
}
