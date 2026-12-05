import { useState } from 'react';
import {
  CheckCircle2,
  ClipboardCheck,
  Globe,
  Moon,
  Scale,
  ShieldCheck,
  Sliders,
  Sun,
  Trash2,
  UserCheck,
} from 'lucide-react';
import { BRAND, FEATURE_CHECKLIST, OPEN_SOURCE_LICENSES } from '../../config/brand';
import type {
  AppSettings,
  AppTheme,
  SavedSignature,
  ToolId,
  ViewerLayout,
  ViewerTheme,
} from '../../types/workspace';

interface SettingsViewProps {
  settings: AppSettings;
  signatures: SavedSignature[];
  onUpdateSettings: (patch: Partial<AppSettings>) => void;
  onDeleteSignature: (id: string) => void;
  onOpenTool: (toolId: ToolId) => void;
  onResetSampleLibrary: () => void;
}

const LANGUAGES = [
  'English (en)',
  'Español (es)',
  'Français (fr)',
  'Deutsch (de)',
  'Português (pt)',
  'Italiano (it)',
  'Nederlands (nl)',
  'Polski (pl)',
  'Türkçe (tr)',
  'हिन्दी (hi)',
  'العربية (ar - RTL)',
  'עברית (he - RTL)',
  '日本語 (ja)',
  '한국어 (ko)',
  '中文 (zh)',
];

export function SettingsView({
  settings,
  signatures,
  onUpdateSettings,
  onDeleteSignature,
  onOpenTool,
  onResetSampleLibrary,
}: SettingsViewProps) {
  const [section, setSection] = useState<'general' | 'autofill' | 'licenses' | 'features'>('general');

  return (
    <div className="max-w-5xl mx-auto px-4 sm:px-6 lg:px-8 py-6 md:py-8 space-y-6">
      <div>
        <h1 className="font-display text-2xl sm:text-3xl font-bold tracking-tight">Settings</h1>
        <p className="text-sm text-[var(--ink-secondary)] mt-1">
          {BRAND.privacyStatement} Configure themes, viewer defaults, autofill profile, and inspect open-source licenses.
        </p>
      </div>

      {/* Offline Privacy Attestation Banner */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 p-5 rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)]">
        <div className="flex items-start gap-3.5">
          <div className="w-10 h-10 rounded-xl bg-[var(--accent-soft)] text-[var(--accent)] flex items-center justify-center shrink-0">
            <ShieldCheck className="w-5 h-5" />
          </div>
          <div>
            <h2 className="font-display font-semibold text-sm text-[var(--ink-primary)]">
              {BRAND.privacyStatement}
            </h2>
            <p className="text-xs text-[var(--ink-secondary)] mt-0.5 leading-relaxed">
              Zero backend APIs, zero cloud uploads, zero analytics SDKs. Storage: {BRAND.storageEngine}.
            </p>
          </div>
        </div>
        <button
          type="button"
          onClick={() => onOpenTool('quality-harness')}
          className="inline-flex items-center gap-2 px-3.5 py-2 rounded-xl border border-[var(--border-hairline)] hover:bg-[var(--surface-elevated)] text-xs font-semibold whitespace-nowrap min-h-[40px]"
        >
          <Sliders className="w-3.5 h-3.5" />
          Scan Quality Harness
        </button>
      </div>

      {/* Sub-navigation Tabs */}
      <div
        role="tablist"
        aria-label="Settings sections"
        className="flex items-center gap-1.5 overflow-x-auto pb-1"
      >
        {(
          [
            { id: 'general', label: 'Appearance & Defaults', icon: Sun },
            { id: 'autofill', label: 'Autofill & Signatures', icon: UserCheck },
            { id: 'licenses', label: 'Open-Source Licenses', icon: Scale },
            { id: 'features', label: 'Feature Checklist', icon: ClipboardCheck },
          ] as const
        ).map((tab) => {
          const Icon = tab.icon;
          return (
            <button
              key={tab.id}
              role="tab"
              type="button"
              aria-selected={section === tab.id}
              onClick={() => setSection(tab.id)}
              className={`inline-flex items-center gap-2 px-4 py-2 rounded-lg text-xs font-medium whitespace-nowrap shrink-0 min-h-[38px] transition-colors ${
                section === tab.id
                  ? 'bg-[var(--accent)] text-[var(--accent-ink)]'
                  : 'bg-[var(--surface-card)] border border-[var(--border-hairline)] text-[var(--ink-secondary)] hover:text-[var(--ink-primary)]'
              }`}
            >
              <Icon className="w-3.5 h-3.5" />
              {tab.label}
            </button>
          );
        })}
      </div>

      {section === 'general' && (
        <div className="space-y-5">
          {/* App Theme */}
          <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-5 space-y-4">
            <h3 className="font-display font-semibold text-sm">App Appearance</h3>
            <div className="grid grid-cols-3 gap-3">
              {(
                [
                  { id: 'light', label: 'Light', sub: 'Crisp studio paper', icon: Sun },
                  { id: 'dark', label: 'Dark', sub: 'Slate low-glare', icon: Moon },
                  { id: 'amoled', label: 'AMOLED Black', sub: 'True #000000 OLED', icon: Moon },
                ] as Array<{ id: AppTheme; label: string; sub: string; icon: typeof Sun }>
              ).map((t) => {
                const Icon = t.icon;
                const active = settings.theme === t.id;
                return (
                  <button
                    key={t.id}
                    type="button"
                    onClick={() => onUpdateSettings({ theme: t.id })}
                    className={`p-3.5 rounded-xl border text-left transition-colors ${
                      active
                        ? 'border-[var(--accent)] bg-[var(--accent-soft)]'
                        : 'border-[var(--border-hairline)] hover:border-[var(--border-strong)]'
                    }`}
                  >
                    <Icon className="w-4 h-4 mb-2 text-[var(--accent)]" />
                    <div className="text-sm font-semibold">{t.label}</div>
                    <div className="text-xs text-[var(--ink-muted)] mt-0.5">{t.sub}</div>
                  </button>
                );
              })}
            </div>
          </div>

          {/* Viewer Defaults */}
          <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-5 grid grid-cols-1 sm:grid-cols-2 gap-4">
            <div className="space-y-1.5">
              <label htmlFor="default-viewer-theme" className="text-xs font-semibold text-[var(--ink-secondary)]">
                Default Document Reading Theme
              </label>
              <select
                id="default-viewer-theme"
                value={settings.defaultViewerTheme}
                onChange={(e) =>
                  onUpdateSettings({ defaultViewerTheme: e.target.value as ViewerTheme })
                }
                className="w-full h-10 px-3 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-sm"
              >
                <option value="light">Light (Original paper)</option>
                <option value="sepia">Sepia (Warm reading)</option>
                <option value="dark">Dark canvas</option>
                <option value="smart-invert">Night Smart Invert</option>
              </select>
            </div>

            <div className="space-y-1.5">
              <label htmlFor="default-viewer-layout" className="text-xs font-semibold text-[var(--ink-secondary)]">
                Default Page Layout
              </label>
              <select
                id="default-viewer-layout"
                value={settings.defaultViewerLayout}
                onChange={(e) =>
                  onUpdateSettings({ defaultViewerLayout: e.target.value as ViewerLayout })
                }
                className="w-full h-10 px-3 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-sm"
              >
                <option value="continuous">Vertical Continuous Scroll</option>
                <option value="single">Single Page</option>
                <option value="spread">Two-Page Spread</option>
                <option value="reading">Reflow Reading Mode</option>
              </select>
            </div>

            <div className="space-y-1.5">
              <label htmlFor="author-name" className="text-xs font-semibold text-[var(--ink-secondary)]">
                Annotation Author Name
              </label>
              <input
                id="author-name"
                type="text"
                value={settings.authorName}
                onChange={(e) => onUpdateSettings({ authorName: e.target.value })}
                className="w-full h-10 px-3 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-sm"
              />
            </div>

            <div className="space-y-1.5">
              <label htmlFor="locale-select" className="text-xs font-semibold text-[var(--ink-secondary)] flex items-center gap-1.5">
                <Globe className="w-3.5 h-3.5" />
                Localization &amp; Language Pack Structure (15 Locales)
              </label>
              <select
                id="locale-select"
                value={settings.language}
                onChange={(e) => {
                  const val = e.target.value;
                  onUpdateSettings({
                    language: val,
                    rtlPreview: val.includes('RTL'),
                  });
                }}
                className="w-full h-10 px-3 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-sm"
              >
                {LANGUAGES.map((lang) => (
                  <option key={lang} value={lang}>
                    {lang}
                  </option>
                ))}
              </select>
            </div>
          </div>

          {/* Toggles */}
          <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] divide-y divide-[var(--border-hairline)]">
            {[
              {
                label: 'On-device full-text search index',
                sub: 'Index extracted PDF text locally in IndexedDB for instant search',
                checked: settings.enableFullTextIndex,
                onChange: (v: boolean) => onUpdateSettings({ enableFullTextIndex: v }),
              },
              {
                label: 'RTL layout mirroring preview',
                sub: 'Verify right-to-left interface alignment across all screens',
                checked: settings.rtlPreview,
                onChange: (v: boolean) => onUpdateSettings({ rtlPreview: v }),
              },
              {
                label: 'Reduce motion',
                sub: 'Disable spring animations and page transitions',
                checked: settings.reduceMotion,
                onChange: (v: boolean) => onUpdateSettings({ reduceMotion: v }),
              },
            ].map((row) => (
              <label
                key={row.label}
                className="flex items-center justify-between gap-4 p-4 cursor-pointer"
              >
                <div>
                  <div className="text-sm font-medium text-[var(--ink-primary)]">{row.label}</div>
                  <div className="text-xs text-[var(--ink-muted)] mt-0.5">{row.sub}</div>
                </div>
                <input
                  type="checkbox"
                  checked={row.checked}
                  onChange={(e) => row.onChange(e.target.checked)}
                  className="w-5 h-5 accent-[var(--accent)]"
                />
              </label>
            ))}
          </div>

          <div className="flex justify-end">
            <button
              type="button"
              onClick={onResetSampleLibrary}
              className="px-4 py-2 rounded-xl border border-[var(--border-hairline)] text-xs font-medium text-[var(--ink-secondary)] hover:text-[var(--ink-primary)] min-h-[40px]"
            >
              Restore Bundled Sample PDFs
            </button>
          </div>
        </div>
      )}

      {section === 'autofill' && (
        <div className="space-y-6">
          <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-5 space-y-4">
            <div>
              <h3 className="font-display font-semibold text-sm">On-Device Form Autofill Profile</h3>
              <p className="text-xs text-[var(--ink-muted)] mt-0.5">
                Used to populate AcroForm fields in one tap. Stored only on this device.
              </p>
            </div>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              {(
                [
                  ['fullName', 'Full Legal Name'],
                  ['organization', 'Organization / Company'],
                  ['email', 'Email Address'],
                  ['phone', 'Phone Number'],
                  ['title', 'Job Title'],
                  ['address', 'Street Address'],
                  ['cityStateZip', 'City / State / Postal Code'],
                ] as const
              ).map(([key, label]) => (
                <div key={key} className="space-y-1">
                  <label htmlFor={`af-${key}`} className="text-xs font-medium text-[var(--ink-secondary)]">
                    {label}
                  </label>
                  <input
                    id={`af-${key}`}
                    type="text"
                    value={settings.autofill[key]}
                    onChange={(e) =>
                      onUpdateSettings({
                        autofill: { ...settings.autofill, [key]: e.target.value },
                      })
                    }
                    className="w-full h-10 px-3 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-sm"
                  />
                </div>
              ))}
            </div>
          </div>

          <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-5 space-y-3">
            <h3 className="font-display font-semibold text-sm">
              Saved Signatures ({signatures.length})
            </h3>
            {signatures.length === 0 ? (
              <p className="text-xs text-[var(--ink-muted)]">
                No signatures saved yet. Open any PDF and choose the Sign tool to create reusable signatures or initials.
              </p>
            ) : (
              <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-3 gap-3">
                {signatures.map((sig) => (
                  <div
                    key={sig.id}
                    className="p-3 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] flex flex-col gap-2"
                  >
                    <div className="h-20 bg-white rounded-lg border border-slate-200 flex items-center justify-center p-2">
                      <img
                        src={sig.dataUrl}
                        alt={sig.label}
                        className="max-h-full max-w-full object-contain"
                      />
                    </div>
                    <div className="flex items-center justify-between">
                      <span className="text-xs font-medium truncate">
                        {sig.label} · {sig.kind}
                      </span>
                      <button
                        type="button"
                        aria-label={`Delete signature ${sig.label}`}
                        onClick={() => onDeleteSignature(sig.id)}
                        className="p-1.5 text-[var(--ink-muted)] hover:text-red-600"
                      >
                        <Trash2 className="w-3.5 h-3.5" />
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>
      )}

      {section === 'licenses' && (
        <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] overflow-hidden">
          <div className="p-5 border-b border-[var(--border-hairline)]">
            <h3 className="font-display font-semibold text-sm">
              Permissive Open-Source Licenses (Zero AGPL/GPL Dependencies)
            </h3>
            <p className="text-xs text-[var(--ink-muted)] mt-1">
              Every bundled library uses MIT, Apache-2.0, ISC, or BSD permissive licensing.
            </p>
          </div>
          <div className="divide-y divide-[var(--border-hairline)]">
            {OPEN_SOURCE_LICENSES.map((lib) => (
              <div key={lib.name} className="p-4 flex flex-col sm:flex-row sm:items-center justify-between gap-2">
                <div>
                  <div className="text-sm font-semibold text-[var(--ink-primary)]">
                    {lib.name}{' '}
                    <span className="font-mono text-xs font-normal text-[var(--ink-muted)]">
                      v{lib.version} · {lib.license}
                    </span>
                  </div>
                  <p className="text-xs text-[var(--ink-secondary)] mt-0.5">{lib.purpose}</p>
                </div>
                <span className="text-xs font-mono text-[var(--ink-muted)] shrink-0">
                  {lib.license}
                </span>
              </div>
            ))}
          </div>
        </div>
      )}

      {section === 'features' && (
        <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] overflow-hidden">
          <div className="p-5 border-b border-[var(--border-hairline)]">
            <h3 className="font-display font-semibold text-sm">
              Feature Checklist &amp; Honest Capability Status
            </h3>
            <p className="text-xs text-[var(--ink-muted)] mt-1">
              Every feature is implemented locally on-device. Best-effort capabilities are explicitly labelled.
            </p>
          </div>
          <div className="divide-y divide-[var(--border-hairline)]">
            {FEATURE_CHECKLIST.map((item) => (
              <div key={item.name} className="p-4 space-y-1">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <CheckCircle2 className="w-4 h-4 text-emerald-600 dark:text-emerald-400 shrink-0" />
                    <span className="text-sm font-semibold text-[var(--ink-primary)]">
                      {item.name}
                    </span>
                  </div>
                  <span
                    className={`text-xs font-mono font-medium ${
                      item.status === 'Full'
                        ? 'text-emerald-700 dark:text-emerald-400'
                        : 'text-amber-700 dark:text-amber-400'
                    }`}
                  >
                    {item.category} · {item.status}
                  </span>
                </div>
                <p className="text-xs text-[var(--ink-secondary)] pl-6">{item.notes}</p>
                <p className="text-[11px] font-mono text-[var(--ink-muted)] pl-6">{item.location}</p>
              </div>
            ))}
          </div>
        </div>
      )}
    </div>
  );
}
