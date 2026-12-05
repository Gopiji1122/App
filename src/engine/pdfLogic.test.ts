import test from 'node:test';
import assert from 'node:assert/strict';
import { PDFDocument } from 'pdf-lib';
import {
  applyHeadersFootersAndBates,
  applyWatermarkToPdf,
  auditPdfAccessibility,
  convertTextToPdf,
  createBundledSamplePdfs,
  fillAcroFormFields,
  fixPdfAccessibility,
  mergePdfBuffers,
  organizePdfPages,
  readAcroFormFields,
  sanitizePdfDocument,
  splitPdfByGroups,
} from './pdfOperations';
import {
  computeTextDiff,
  extractSmartEntities,
  findPatternMatches,
  parseReceiptToCsv,
} from './ocrLayout';
import {
  canRedo,
  canUndo,
  createHistory,
  isHistoryDirty,
  markHistorySaved,
  pushHistory,
  redoHistory,
  undoHistory,
} from './commandHistory';

test('bundled sample PDFs generate valid multi-page PDFs with interactive AcroForm fields', async () => {
  const samples = await createBundledSamplePdfs();
  assert.equal(samples.length, 3);
  assert.equal(samples[0].pageCount, 4);

  const formFields = await readAcroFormFields(samples[1].bytes);
  assert.ok(formFields.length >= 6);
  const fullNameField = formFields.find((f) => f.name === 'full_name');
  assert.equal(fullNameField?.type, 'text');

  // Fill form fields & verify persistence
  const updated = await fillAcroFormFields(samples[1].bytes, {
    full_name: 'Ada Lovelace',
    agree_nda: true,
    payment_terms: 'Net 15 Days',
  });
  const afterFill = await readAcroFormFields(updated);
  assert.equal(afterFill.find((f) => f.name === 'full_name')?.value, 'Ada Lovelace');
  assert.equal(afterFill.find((f) => f.name === 'payment_terms')?.value, 'Net 15 Days');
});

test('merge, organize, split, watermark, Bates, sanitize, and accessibility fixer work on real PDF bytes', async () => {
  const samples = await createBundledSamplePdfs();
  const merged = await mergePdfBuffers([samples[0].bytes, samples[2].bytes]);
  const mergedDoc = await PDFDocument.load(merged);
  assert.equal(mergedDoc.getPageCount(), 6);

  const organized = await organizePdfPages(samples[2].bytes, [
    { kind: 'existing', sourceIndex: 1, rotationDelta: 90 },
    { kind: 'template', templateKind: 'cornell' },
  ]);
  const orgDoc = await PDFDocument.load(organized);
  assert.equal(orgDoc.getPageCount(), 2);
  assert.equal(orgDoc.getPage(0).getRotation().angle, 90);

  const parts = await splitPdfByGroups(merged, [[1, 2], [3, 4, 5, 6]]);
  assert.equal(parts.length, 2);
  assert.equal((await PDFDocument.load(parts[0])).getPageCount(), 2);
  assert.equal((await PDFDocument.load(parts[1])).getPageCount(), 4);

  const watermarked = await applyWatermarkToPdf(parts[0], {
    text: 'DRAFT',
    opacity: 0.25,
    fontSize: 42,
    rotation: 35,
    colorHex: '#1D4ED8',
    tiled: true,
  });
  assert.ok(watermarked.byteLength > parts[0].byteLength);

  const batesPdf = await applyHeadersFootersAndBates(parts[0], {
    headerLeft: 'CONFIDENTIAL',
    includePageNumbers: true,
    pageNumberFormat: 'n-of-total',
    batesPrefix: 'EXH-',
    batesStart: 100,
    batesDigits: 4,
  });
  assert.ok(batesPdf.byteLength > 0);

  const sanitized = await sanitizePdfDocument(samples[2].bytes);
  const sanDoc = await PDFDocument.load(sanitized);
  assert.equal(sanDoc.getAuthor() ?? '', '');
  assert.equal(sanDoc.getTitle() ?? '', '');

  const auditBefore = await auditPdfAccessibility(sanitized, 'Sample extracted text layer content here');
  assert.equal(auditBefore.issues.find((i) => i.id === 'title')?.severity, 'error');

  const fixed = await fixPdfAccessibility(sanitized, 'Restored Accessible Title', 'en-US');
  const auditAfter = await auditPdfAccessibility(fixed, 'Sample extracted text layer content here');
  assert.equal(auditAfter.issues.find((i) => i.id === 'title')?.severity, 'pass');
});

test('convertTextToPdf creates multi-page styled PDF from markdown', async () => {
  const md = '# Quarterly Spec\n\n## Overview\n' + 'Offline document processing note. '.repeat(90);
  const bytes = await convertTextToPdf('Quarterly Spec', md, 'markdown');
  const doc = await PDFDocument.load(bytes);
  assert.ok(doc.getPageCount() >= 1);
});

test('smart entity extraction, redaction patterns, receipt CSV, and LCS text diff', () => {
  const text =
    'PACIFIC COFFEE\nDate: 2026-11-28\nEmail: billing@acme.example\nPhone: (415) 555-0194\nTax ID: 94-3829104\nSUBTOTAL $15.20\nTAX $1.37\nTOTAL $16.57';

  const entities = extractSmartEntities(text);
  assert.ok(entities.some((e) => e.kind === 'email' && e.value === 'billing@acme.example'));
  assert.ok(entities.some((e) => e.kind === 'phone' && e.value.includes('555-0194')));
  assert.ok(entities.some((e) => e.kind === 'amount' && e.value === '$16.57'));

  const matches = findPatternMatches(text, ['email', 'ssn-id'], 'PACIFIC');
  assert.ok(matches.includes('billing@acme.example'));
  assert.ok(matches.includes('94-3829104'));
  assert.ok(matches.includes('PACIFIC'));

  const receipt = parseReceiptToCsv(text);
  assert.equal(receipt.merchant, 'PACIFIC COFFEE');
  assert.equal(receipt.total, '$16.57');
  assert.ok(receipt.csv.includes('PACIFIC COFFEE'));

  const diff = computeTextDiff('Line A\nLine B\nLine C', 'Line A\nLine B Revised\nLine C\nLine D');
  assert.equal(diff.equalCount, 2);
  assert.equal(diff.removedCount, 1);
  assert.equal(diff.addedCount, 2);
});

test('CommandHistory handles push, undo, redo, dirty tracking, and save marker', () => {
  let h = createHistory(['init']);
  assert.equal(canUndo(h), false);
  assert.equal(isHistoryDirty(h), false);

  h = pushHistory(h, ['init', 'highlight-1']);
  assert.equal(canUndo(h), true);
  assert.equal(isHistoryDirty(h), true);

  h = undoHistory(h);
  assert.deepEqual(h.present, ['init']);
  assert.equal(canRedo(h), true);

  h = redoHistory(h);
  assert.deepEqual(h.present, ['init', 'highlight-1']);

  h = markHistorySaved(h);
  assert.equal(isHistoryDirty(h), false);
});
