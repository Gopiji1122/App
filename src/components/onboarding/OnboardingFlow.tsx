import { useState } from 'react';
import { ArrowRight, FileCheck2, ScanLine, ShieldCheck } from 'lucide-react';
import { BRAND } from '../../config/brand';

interface OnboardingFlowProps {
  onComplete: () => void;
}

const SLIDES = [
  {
    icon: ShieldCheck,
    title: 'Works offline — nothing leaves your device',
    description:
      'Every PDF render, redaction, scan cleanup, signature, and vault encryption runs locally inside your browser and IndexedDB storage. Zero accounts, zero servers, zero tracking.',
    detail: '100% on-device · Airplane-mode ready · Permissive open-source engines',
  },
  {
    icon: FileCheck2,
    title: 'Read, annotate, sign, redact, and compare in one place',
    description:
      'Open multi-page documents with reflow reading mode, fill and build AcroForms, run verified pixel-level redactions, and inspect visual diffs side by side.',
    detail: 'Atomic working copies · Unlimited session undo/redo · Autosave recovery',
  },
  {
    icon: ScanLine,
    title: 'Studio-grade document scanning & cleanup',
    description:
      'Correct tilted perspectives with 4-corner homography, divide out uneven lighting and shadows, apply 12 optical filter presets, and export searchable PDFs.',
    detail: '3 sample PDFs and 6 scan test photos bundled for instant offline exploration',
  },
];

export function OnboardingFlow({ onComplete }: OnboardingFlowProps) {
  const [step, setStep] = useState(0);
  const current = SLIDES[step];
  const Icon = current.icon;

  return (
    <div className="min-h-screen flex flex-col items-center justify-center bg-[var(--surface-canvas)] text-[var(--ink-primary)] p-6">
      <div className="w-full max-w-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] rounded-2xl p-8 md:p-10">
        <div className="flex items-center justify-between mb-10">
          <span className="font-display font-bold text-base tracking-tight text-[var(--ink-primary)]">
            {BRAND.appName}
          </span>
          <button
            type="button"
            onClick={onComplete}
            className="text-sm font-medium text-[var(--ink-muted)] hover:text-[var(--ink-primary)] transition-colors px-3 py-1.5 rounded-lg min-h-[40px]"
          >
            Skip
          </button>
        </div>

        <div className="mb-8">
          <div className="w-12 h-12 rounded-xl bg-[var(--accent-soft)] text-[var(--accent)] flex items-center justify-center mb-6">
            <Icon className="w-6 h-6" strokeWidth={2} />
          </div>
          <h1 className="font-display text-2xl md:text-3xl font-bold tracking-tight text-balance mb-4 leading-tight">
            {current.title}
          </h1>
          <p className="text-[15px] leading-relaxed text-[var(--ink-secondary)] mb-6">
            {current.description}
          </p>
          <p className="text-xs text-[var(--ink-muted)] font-mono">
            {current.detail}
          </p>
        </div>

        <div className="flex items-center justify-between pt-6 border-t border-[var(--border-hairline)]">
          <div className="flex items-center gap-2" aria-label={`Step ${step + 1} of ${SLIDES.length}`}>
            {SLIDES.map((_, idx) => (
              <button
                key={idx}
                type="button"
                aria-label={`Go to slide ${idx + 1}`}
                onClick={() => setStep(idx)}
                className={`h-2 rounded-full transition-all ${
                  idx === step
                    ? 'w-7 bg-[var(--accent)]'
                    : 'w-2 bg-[var(--border-strong)] hover:bg-[var(--ink-muted)]'
                }`}
              />
            ))}
          </div>

          <button
            type="button"
            onClick={() => {
              if (step < SLIDES.length - 1) setStep(step + 1);
              else onComplete();
            }}
            className="inline-flex items-center gap-2 px-5 py-2.5 min-h-[44px] rounded-xl bg-[var(--accent)] hover:bg-[var(--accent-hover)] text-[var(--accent-ink)] text-sm font-semibold transition-colors whitespace-nowrap"
          >
            {step < SLIDES.length - 1 ? 'Continue' : 'Open Workspace'}
            <ArrowRight className="w-4 h-4" />
          </button>
        </div>
      </div>
    </div>
  );
}
