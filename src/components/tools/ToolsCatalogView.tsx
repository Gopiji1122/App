import { useMemo, useState } from 'react';
import {
  Accessibility,
  ArrowDownToLine,
  ArrowUpFromLine,
  FileCheck2,
  FileEdit,
  FilePlus2,
  FileSignature,
  GitCompareArrows,
  Hash,
  Highlighter,
  Layers,
  LayoutGrid,
  Lock,
  Minimize2,
  ScanLine,
  Scissors,
  Search,
  ShieldAlert,
  Sliders,
  Stamp,
  Workflow,
} from 'lucide-react';
import type { EditorMode, PdfDocumentMeta, ToolId } from '../../types/workspace';

interface ToolsCatalogViewProps {
  documents: PdfDocumentMeta[];
  onOpenTool: (toolId: ToolId, docId?: string) => void;
  onOpenViewerMode: (docId: string, mode: EditorMode) => void;
  onOpenScanner: () => void;
}

interface ToolEntry {
  id: string;
  name: string;
  summary: string;
  group: string;
  icon: typeof FileEdit;
  badge?: 'Best-effort';
  action: () => void;
}

export function ToolsCatalogView({
  documents,
  onOpenTool,
  onOpenViewerMode,
  onOpenScanner,
}: ToolsCatalogViewProps) {
  const [query, setQuery] = useState('');
  const [activeGroup, setActiveGroup] = useState<string>('All');
  const firstDocId = documents.find((d) => !d.inVault)?.id ?? documents[0]?.id;
  const formDocId = documents.find((d) => d.tags.includes('Form'))?.id ?? firstDocId;
  const invoiceDocId = documents.find((d) => d.tags.includes('Redact'))?.id ?? firstDocId;

  const tools: ToolEntry[] = useMemo(
    () => [
      // Edit & Review
      {
        id: 'annotate',
        name: 'Annotate & Markup',
        summary: 'Highlighter, pen, shapes, sticky notes, comments, stamps, and measurement',
        group: 'Edit & Review',
        icon: Highlighter,
        action: () => firstDocId && onOpenViewerMode(firstDocId, 'annotate'),
      },
      {
        id: 'edit-content',
        name: 'Edit Text & Images',
        summary: 'Insert text blocks, place images, watermarks, and edit page overlays',
        group: 'Edit & Review',
        icon: FileEdit,
        badge: 'Best-effort',
        action: () => firstDocId && onOpenViewerMode(firstDocId, 'edit'),
      },
      {
        id: 'watermark',
        name: 'Watermark',
        summary: 'Add single or tiled text watermarks with custom opacity and rotation',
        group: 'Edit & Review',
        icon: Stamp,
        action: () => onOpenTool('watermark', firstDocId),
      },
      {
        id: 'page-numbers',
        name: 'Headers, Footers & Bates',
        summary: 'Apply page numbering templates, running headers, and legal Bates numbers',
        group: 'Edit & Review',
        icon: Hash,
        action: () => onOpenTool('page-numbers', firstDocId),
      },

      // Forms & Sign
      {
        id: 'forms',
        name: 'Fill & Create Forms',
        summary: 'Auto-detect AcroForm fields, autofill from local profile, or add new form fields',
        group: 'Forms & Sign',
        icon: FileCheck2,
        action: () => formDocId && onOpenViewerMode(formDocId, 'forms'),
      },
      {
        id: 'sign',
        name: 'Sign & Initials',
        summary: 'Draw, type, or capture paper signatures with transparent background removal',
        group: 'Forms & Sign',
        icon: FileSignature,
        action: () => formDocId && onOpenViewerMode(formDocId, 'sign'),
      },

      // Organize Pages
      {
        id: 'organize',
        name: 'Organize Pages',
        summary: 'Reorder, rotate, delete, duplicate, reverse, and insert lined/grid/Cornell pages',
        group: 'Organize',
        icon: LayoutGrid,
        action: () => onOpenTool('organize', firstDocId),
      },
      {
        id: 'merge',
        name: 'Merge PDFs',
        summary: 'Combine multiple PDFs from your library or device in any order',
        group: 'Organize',
        icon: Layers,
        action: () => onOpenTool('merge'),
      },
      {
        id: 'split',
        name: 'Split & Extract Pages',
        summary: 'Split by custom ranges or every N pages into separate local PDFs',
        group: 'Organize',
        icon: Scissors,
        action: () => onOpenTool('split', firstDocId),
      },

      // Protect & Redact
      {
        id: 'redact',
        name: 'True Redaction',
        summary: 'Permanently destroy text & pixels by pattern/area with zero-residual audit',
        group: 'Protect & Security',
        icon: ShieldAlert,
        action: () => onOpenTool('redact', invoiceDocId),
      },
      {
        id: 'protect',
        name: 'Vault & Sanitize',
        summary: 'AES-256-GCM Private Vault encryption, App Lock, and metadata sanitizer',
        group: 'Protect & Security',
        icon: Lock,
        action: () => onOpenTool('protect', firstDocId),
      },

      // Optimize & Compare
      {
        id: 'compress',
        name: 'Compress & Optimize',
        summary: 'Reduce PDF size with quality presets, grayscale mode, and live byte savings',
        group: 'Optimize & Compare',
        icon: Minimize2,
        action: () => onOpenTool('compress', firstDocId),
      },
      {
        id: 'compare',
        name: 'Compare Two PDFs',
        summary: 'Line-by-line text diff plus pixel-level visual overlay slider & PDF report',
        group: 'Optimize & Compare',
        icon: GitCompareArrows,
        action: () => onOpenTool('compare'),
      },
      {
        id: 'accessibility',
        name: 'Accessibility Checker',
        summary: 'Audit title, language tag, and selectable text layer with one-click fixes',
        group: 'Optimize & Compare',
        icon: Accessibility,
        badge: 'Best-effort',
        action: () => onOpenTool('accessibility', firstDocId),
      },

      // Convert
      {
        id: 'convert-in',
        name: 'Create / Import to PDF',
        summary: 'Convert images, Markdown, plain text, CSV, or HTML into clean PDFs offline',
        group: 'Convert',
        icon: ArrowDownToLine,
        action: () => onOpenTool('convert-in'),
      },
      {
        id: 'convert-out',
        name: 'Export from PDF',
        summary: 'Export pages as PNG/JPG/WebP ZIP, plain text, Markdown, HTML, or CSV',
        group: 'Convert',
        icon: ArrowUpFromLine,
        action: () => onOpenTool('convert-out', firstDocId),
      },

      // Scanner & Automation
      {
        id: 'scanner',
        name: 'Document Scanner',
        summary: '4-corner perspective warp, shadow division, 12 optical filters & searchable PDF',
        group: 'Scanner & Automation',
        icon: ScanLine,
        action: onOpenScanner,
      },
      {
        id: 'quality-harness',
        name: 'Scan Quality Test Harness',
        summary: 'Inspect before/after illumination & filter output across 6 bundled test photos',
        group: 'Scanner & Automation',
        icon: Sliders,
        action: () => onOpenTool('quality-harness'),
      },
      {
        id: 'recipes',
        name: 'Quick Action Recipes',
        summary: 'Chain multi-step automated workflows (sanitize -> watermark -> compress)',
        group: 'Scanner & Automation',
        icon: Workflow,
        action: () => onOpenTool('recipes', firstDocId),
      },
      {
        id: 'templates',
        name: 'Document Templates',
        summary: 'Generate invoices, Cornell notes, grid paper, checklists & signature sheets',
        group: 'Scanner & Automation',
        icon: FilePlus2,
        action: () => onOpenTool('templates'),
      },
    ],
    [firstDocId, formDocId, invoiceDocId, onOpenScanner, onOpenTool, onOpenViewerMode]
  );

  const groups = useMemo(
    () => ['All', ...Array.from(new Set(tools.map((t) => t.group)))],
    [tools]
  );

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    return tools.filter((t) => {
      if (activeGroup !== 'All' && t.group !== activeGroup) return false;
      if (!q) return true;
      return (
        t.name.toLowerCase().includes(q) ||
        t.summary.toLowerCase().includes(q) ||
        t.group.toLowerCase().includes(q)
      );
    });
  }, [tools, query, activeGroup]);

  const grouped = useMemo(() => {
    const map = new Map<string, ToolEntry[]>();
    for (const t of filtered) {
      const list = map.get(t.group) ?? [];
      list.push(t);
      map.set(t.group, list);
    }
    return Array.from(map.entries());
  }, [filtered]);

  return (
    <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-6 md:py-8 space-y-6">
      <div>
        <h1 className="font-display text-2xl sm:text-3xl font-bold tracking-tight">
          PDF Tools
        </h1>
        <p className="text-sm text-[var(--ink-secondary)] mt-1">
          Every viewer, editor, redaction, conversion, and scanning tool runs locally with zero paywalls.
        </p>
      </div>

      {/* Search & Group Filter */}
      <div className="space-y-3">
        <div className="relative">
          <Search className="w-4 h-4 text-[var(--ink-muted)] absolute left-4 top-1/2 -translate-y-1/2 pointer-events-none" />
          <label htmlFor="tools-search" className="sr-only">
            Search PDF tools
          </label>
          <input
            id="tools-search"
            type="search"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Find a tool (e.g. redact, Bates, merge, compress, Cornell, compare)…"
            className="w-full h-11 pl-11 pr-4 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] text-sm text-[var(--ink-primary)] placeholder:text-[var(--ink-muted)] focus:outline-none focus:border-[var(--accent)]"
          />
        </div>

        <div className="flex items-center gap-1.5 overflow-x-auto pb-1">
          {groups.map((grp) => (
            <button
              key={grp}
              type="button"
              onClick={() => setActiveGroup(grp)}
              className={`px-3.5 py-2 rounded-lg text-xs font-medium transition-colors whitespace-nowrap shrink-0 min-h-[36px] ${
                activeGroup === grp
                  ? 'bg-[var(--accent)] text-[var(--accent-ink)]'
                  : 'bg-[var(--surface-card)] border border-[var(--border-hairline)] text-[var(--ink-secondary)] hover:text-[var(--ink-primary)]'
              }`}
            >
              {grp}
            </button>
          ))}
        </div>
      </div>

      {grouped.length === 0 ? (
        <div className="rounded-2xl border border-[var(--border-hairline)] bg-[var(--surface-card)] p-10 text-center">
          <p className="text-sm text-[var(--ink-secondary)]">No tools matched "{query}".</p>
          <button
            type="button"
            onClick={() => {
              setQuery('');
              setActiveGroup('All');
            }}
            className="mt-3 text-sm font-semibold text-[var(--accent)] hover:underline"
          >
            Show all tools
          </button>
        </div>
      ) : (
        <div className="space-y-8">
          {grouped.map(([groupName, entries]) => (
            <section key={groupName} className="space-y-3">
              <h2 className="font-display text-sm font-semibold text-[var(--ink-secondary)] tracking-tight">
                {groupName}
              </h2>
              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-3.5">
                {entries.map((tool) => {
                  const Icon = tool.icon;
                  return (
                    <button
                      key={tool.id}
                      type="button"
                      onClick={tool.action}
                      className="flex items-start gap-3.5 p-4 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-card)] hover:border-[var(--accent)]/60 hover:bg-[var(--surface-elevated)]/50 text-left transition-colors min-h-[88px]"
                    >
                      <div className="w-10 h-10 rounded-xl bg-[var(--accent-soft)] text-[var(--accent)] flex items-center justify-center shrink-0 mt-0.5">
                        <Icon className="w-5 h-5" strokeWidth={1.9} />
                      </div>
                      <div className="min-w-0 flex-1">
                        <div className="flex items-center justify-between gap-2">
                          <span className="font-display font-semibold text-sm text-[var(--ink-primary)] truncate">
                            {tool.name}
                          </span>
                          {tool.badge && (
                            <span className="text-[11px] font-mono text-[var(--ink-muted)] shrink-0">
                              {tool.badge}
                            </span>
                          )}
                        </div>
                        <p className="text-xs text-[var(--ink-secondary)] mt-1 leading-relaxed">
                          {tool.summary}
                        </p>
                      </div>
                    </button>
                  );
                })}
              </div>
            </section>
          ))}
        </div>
      )}
    </div>
  );
}
