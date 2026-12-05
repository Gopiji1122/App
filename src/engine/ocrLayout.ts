/**
 * On-Device OCR Layout Helpers, Smart Entity Extraction, Redaction Pattern Engine, and Text Diff Engine.
 * Runs 100% locally with zero network requests.
 */

export interface ExtractedEntity {
  kind: 'email' | 'phone' | 'date' | 'amount' | 'url' | 'id';
  value: string;
  label: string;
}

export interface RedactionPatternPreset {
  id: string;
  label: string;
  description: string;
  regex: RegExp;
}

export const REDACTION_PATTERN_PRESETS: RedactionPatternPreset[] = [
  {
    id: 'email',
    label: 'Email addresses',
    description: 'Matches standard email addresses (e.g. billing@acme.example)',
    regex: /\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b/g,
  },
  {
    id: 'phone',
    label: 'Phone numbers',
    description: 'Matches international and North American phone formats',
    regex: /(?:\+?\d{1,3}[\s.-]?)?\(?\d{3}\)?[\s.-]\d{3}[\s.-]\d{4}\b/g,
  },
  {
    id: 'ssn-id',
    label: 'Tax IDs / Account numbers',
    description: 'Matches SSN/EIN/ID patterns (e.g. 94-3829104, 123-45-6789)',
    regex: /\b(?:\d{3}-\d{2}-\d{4}|\d{2}-\d{7}|ACCT-\d{4,10}|TAX-\d{4,10})\b/g,
  },
  {
    id: 'date',
    label: 'Dates',
    description: 'Matches ISO and formatted calendar dates',
    regex: /\b(?:\d{4}-\d{2}-\d{2}|(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*\s+\d{1,2},?\s+\d{4})\b/gi,
  },
  {
    id: 'amount',
    label: 'Currency amounts',
    description: 'Matches dollar, euro, and pound monetary values',
    regex: /(?:\$|€|£)\s?\d{1,3}(?:,\d{3})*(?:\.\d{2})?\b/g,
  },
];

export function extractSmartEntities(text: string): ExtractedEntity[] {
  const results: ExtractedEntity[] = [];
  const seen = new Set<string>();

  const addMatches = (
    kind: ExtractedEntity['kind'],
    label: string,
    regex: RegExp
  ) => {
    const matches = text.match(regex) ?? [];
    for (const raw of matches) {
      const value = raw.trim();
      const key = `${kind}:${value}`;
      if (!seen.has(key)) {
        seen.add(key);
        results.push({ kind, value, label });
      }
    }
  };

  addMatches('email', 'Email', /\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b/g);
  addMatches('phone', 'Phone', /(?:\+?\d{1,3}[\s.-]?)?\(?\d{3}\)?[\s.-]\d{3}[\s.-]\d{4}\b/g);
  addMatches('amount', 'Amount', /(?:\$|€|£)\s?\d{1,3}(?:,\d{3})*(?:\.\d{2})?\b/g);
  addMatches('date', 'Date', /\b(?:\d{4}-\d{2}-\d{2}|(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*\s+\d{1,2},?\s+\d{4})\b/gi);
  addMatches('url', 'URL', /\bhttps?:\/\/[^\s)>,]+/gi);
  addMatches('id', 'ID', /\b(?:\d{3}-\d{2}-\d{4}|\d{2}-\d{7}|INV-\d{4}-\d{4}|ACCT-\d{4,10})\b/g);

  return results;
}

export function findPatternMatches(
  text: string,
  presetIds: string[],
  customQuery?: string
): string[] {
  const found = new Set<string>();
  for (const preset of REDACTION_PATTERN_PRESETS) {
    if (presetIds.includes(preset.id)) {
      const matches = text.match(preset.regex) ?? [];
      for (const m of matches) found.add(m.trim());
    }
  }
  if (customQuery && customQuery.trim().length > 0) {
    const escaped = customQuery.trim().replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
    const regex = new RegExp(escaped, 'gi');
    const matches = text.match(regex) ?? [];
    for (const m of matches) found.add(m.trim());
  }
  return Array.from(found);
}

/**
 * Suggests a clean smart file name from extracted OCR/PDF text using local heuristics.
 */
export function suggestSmartFileName(text: string, fallbackPrefix = 'Scan'): string {
  const lines = text
    .split(/\r?\n/)
    .map((l) => l.trim())
    .filter((l) => l.length > 3 && l.length < 64);

  const dateMatch = text.match(/\b(\d{4}-\d{2}-\d{2})\b/);
  const datePart = dateMatch ? dateMatch[1] : new Date().toISOString().slice(0, 10);

  const titleCandidate = (lines[0] ?? fallbackPrefix)
    .replace(/[^a-zA-Z0-9\s_-]/g, '')
    .replace(/\s+/g, ' ')
    .trim()
    .slice(0, 36);

  return `${titleCandidate || fallbackPrefix} (${datePart}).pdf`;
}

export interface TextDiffLine {
  type: 'equal' | 'added' | 'removed';
  text: string;
  lineA?: number;
  lineB?: number;
}

/**
 * Longest Common Subsequence (LCS) line diff for on-device PDF Compare.
 */
export function computeTextDiff(textA: string, textB: string): {
  lines: TextDiffLine[];
  addedCount: number;
  removedCount: number;
  equalCount: number;
} {
  const a = textA
    .split(/\r?\n/)
    .map((l) => l.trim())
    .filter((l) => l.length > 0);
  const b = textB
    .split(/\r?\n/)
    .map((l) => l.trim())
    .filter((l) => l.length > 0);

  const m = a.length;
  const n = b.length;
  const dp: number[][] = Array.from({ length: m + 1 }, () => new Array(n + 1).fill(0));

  for (let i = m - 1; i >= 0; i--) {
    for (let j = n - 1; j >= 0; j--) {
      if (a[i] === b[j]) {
        dp[i][j] = dp[i + 1][j + 1] + 1;
      } else {
        dp[i][j] = Math.max(dp[i + 1][j], dp[i][j + 1]);
      }
    }
  }

  const lines: TextDiffLine[] = [];
  let i = 0;
  let j = 0;
  let addedCount = 0;
  let removedCount = 0;
  let equalCount = 0;

  while (i < m && j < n) {
    if (a[i] === b[j]) {
      lines.push({ type: 'equal', text: a[i], lineA: i + 1, lineB: j + 1 });
      equalCount++;
      i++;
      j++;
    } else if (dp[i + 1][j] >= dp[i][j + 1]) {
      lines.push({ type: 'removed', text: a[i], lineA: i + 1 });
      removedCount++;
      i++;
    } else {
      lines.push({ type: 'added', text: b[j], lineB: j + 1 });
      addedCount++;
      j++;
    }
  }

  while (i < m) {
    lines.push({ type: 'removed', text: a[i], lineA: i + 1 });
    removedCount++;
    i++;
  }
  while (j < n) {
    lines.push({ type: 'added', text: b[j], lineB: j + 1 });
    addedCount++;
    j++;
  }

  return { lines, addedCount, removedCount, equalCount };
}

/**
 * Simple on-device receipt parser extracting merchant, date, tax, and total for local CSV export.
 */
export function parseReceiptToCsv(text: string): {
  merchant: string;
  date: string;
  subtotal: string;
  tax: string;
  total: string;
  csv: string;
} {
  const lines = text.split(/\r?\n/).map((l) => l.trim()).filter(Boolean);
  const merchant = lines[0] ?? 'Unknown Merchant';
  const dateMatch = text.match(/\b(\d{4}-\d{2}-\d{2}|(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*\s+\d{1,2},?\s+\d{4})\b/i);
  const totalMatch = text.match(/\b(?:TOTAL|AMOUNT DUE|BALANCE)\s*:?\s*(\$?\d[\d,]*\.\d{2})/i);
  const taxMatch = text.match(/\b(?:TAX|VAT|GST)\s*:?\s*(\$?\d[\d,]*\.\d{2})/i);
  const subMatch = text.match(/\b(?:SUBTOTAL)\s*:?\s*(\$?\d[\d,]*\.\d{2})/i);

  const date = dateMatch?.[1] ?? new Date().toISOString().slice(0, 10);
  const subtotal = subMatch?.[1] ?? '';
  const tax = taxMatch?.[1] ?? '';
  const total = totalMatch?.[1] ?? '';

  const esc = (v: string) => `"${v.replace(/"/g, '""')}"`;
  const csv = [
    'Merchant,Date,Subtotal,Tax,Total',
    [merchant, date, subtotal, tax, total].map(esc).join(','),
  ].join('\n');

  return { merchant, date, subtotal, tax, total, csv };
}
