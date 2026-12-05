import { useEffect, useState } from 'react';
import { ArrowLeft, CheckCircle2, Play } from 'lucide-react';
import {
  applyScanPipelineRGBA,
  DEFAULT_SCAN_ADJUSTMENTS,
  warpPerspectiveRGBA,
} from '../../engine/imaging';
import { generateSampleScanPhoto, SAMPLE_SCAN_SPECS } from '../../engine/sampleScans';

interface QualityTestHarnessProps {
  onBack: () => void;
}

interface HarnessResult {
  id: string;
  label: string;
  challenge: string;
  filter: string;
  rawUrl: string;
  cleanedUrl: string;
  elapsedMs: number;
}

export function QualityTestHarness({ onBack }: QualityTestHarnessProps) {
  const [results, setResults] = useState<HarnessResult[]>([]);
  const [running, setRunning] = useState(false);

  const runBenchmark = async () => {
    setRunning(true);
    const out: HarnessResult[] = [];

    for (const spec of SAMPLE_SCAN_SPECS) {
      const sample = generateSampleScanPhoto(spec, 420, 550);
      const item = await new Promise<HarnessResult>((resolve) => {
        const img = new Image();
        img.onload = () => {
          const t0 = performance.now();
          const c = document.createElement('canvas');
          c.width = img.width;
          c.height = img.height;
          const ctx = c.getContext('2d')!;
          ctx.drawImage(img, 0, 0);
          const srcRgba = ctx.getImageData(0, 0, c.width, c.height).data;

          const outW = 340;
          const outH = 440;
          const warped = warpPerspectiveRGBA(srcRgba, c.width, c.height, spec.corners, outW, outH);
          const cleaned = applyScanPipelineRGBA(warped, outW, outH, {
            ...DEFAULT_SCAN_ADJUSTMENTS,
            filter: spec.recommendedFilter,
          });
          const elapsedMs = Math.round(performance.now() - t0);

          const outC = document.createElement('canvas');
          outC.width = outW;
          outC.height = outH;
          outC.getContext('2d')!.putImageData(
            new ImageData(new Uint8ClampedArray(cleaned), outW, outH),
            0,
            0
          );

          resolve({
            id: spec.id,
            label: spec.label,
            challenge: spec.challenge,
            filter: spec.recommendedFilter,
            rawUrl: sample.dataUrl,
            cleanedUrl: outC.toDataURL('image/jpeg', 0.9),
            elapsedMs,
          });
        };
        img.src = sample.dataUrl;
      });
      out.push(item);
    }

    setResults(out);
    setRunning(false);
  };

  useEffect(() => {
    runBenchmark();
  }, []);

  const avgMs =
    results.length > 0
      ? Math.round(results.reduce((s, r) => s + r.elapsedMs, 0) / results.length)
      : 0;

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
              Scan Quality Validation Harness
            </h1>
            <p className="text-xs text-[var(--ink-secondary)] mt-0.5">
              Benchmarks perspective homography + illumination division + preset filters across all 6 bundled lighting challenges.
            </p>
          </div>
        </div>

        <button
          type="button"
          disabled={running}
          onClick={runBenchmark}
          className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-[var(--accent)] text-[var(--accent-ink)] text-xs font-semibold min-h-[40px]"
        >
          <Play className="w-3.5 h-3.5" />
          {running ? 'Running Pipeline…' : 'Re-Run All 6 Samples'}
        </button>
      </div>

      {results.length > 0 && (
        <div className="flex flex-wrap items-center gap-6 px-5 py-3.5 rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] text-xs font-mono tabular-nums">
          <div className="flex items-center gap-2 text-emerald-700 dark:text-emerald-400 font-semibold">
            <CheckCircle2 className="w-4 h-4" />
            6 / 6 Samples Processed
          </div>
          <div>Avg Preview Latency: {avgMs} ms (Target &lt; 100 ms)</div>
          <div>Pipeline: Homography + Separable Background Division + Preset Curve</div>
        </div>
      )}

      <div className="grid grid-cols-1 md:grid-cols-2 gap-5">
        {results.map((r) => (
          <div
            key={r.id}
            className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-4 space-y-3"
          >
            <div className="flex items-start justify-between gap-2">
              <div>
                <h2 className="font-display font-semibold text-sm">{r.label}</h2>
                <p className="text-xs text-[var(--ink-muted)] mt-0.5">{r.challenge}</p>
              </div>
              <span className="text-xs font-mono tabular-nums text-[var(--accent)] shrink-0">
                {r.filter} · {r.elapsedMs}ms
              </span>
            </div>
            <div className="grid grid-cols-2 gap-3">
              <div className="space-y-1">
                <div className="text-[11px] font-mono text-[var(--ink-muted)]">Raw Capture</div>
                <img
                  src={r.rawUrl}
                  alt={`Raw ${r.label}`}
                  className="w-full rounded-lg border border-[var(--border-hairline)]"
                />
              </div>
              <div className="space-y-1">
                <div className="text-[11px] font-mono text-[var(--accent)]">Cleaned Output</div>
                <img
                  src={r.cleanedUrl}
                  alt={`Cleaned ${r.label}`}
                  className="w-full rounded-lg border border-[var(--border-hairline)]"
                />
              </div>
            </div>
          </div>
        ))}
      </div>
    </div>
  );
}
