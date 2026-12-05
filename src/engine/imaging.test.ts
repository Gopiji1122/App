import test from 'node:test';
import assert from 'node:assert/strict';
import {
  applyHomography,
  applyScanPipelineRGBA,
  computeHomography,
  computeVisualDiffRGBA,
  DEFAULT_SCAN_ADJUSTMENTS,
  orderCorners,
  removeSignatureBackgroundRGBA,
  warpPerspectiveRGBA,
} from './imaging';

test('orderCorners sorts arbitrary quad points into TL, TR, BR, BL', () => {
  const ordered = orderCorners([
    { x: 0.9, y: 0.9 },
    { x: 0.1, y: 0.85 },
    { x: 0.88, y: 0.12 },
    { x: 0.08, y: 0.1 },
  ]);
  assert.deepEqual(ordered[0], { x: 0.08, y: 0.1 });
  assert.deepEqual(ordered[1], { x: 0.88, y: 0.12 });
  assert.deepEqual(ordered[2], { x: 0.9, y: 0.9 });
  assert.deepEqual(ordered[3], { x: 0.1, y: 0.85 });
});

test('computeHomography maps destination corners back to source corners accurately', () => {
  const src: [
    { x: number; y: number },
    { x: number; y: number },
    { x: number; y: number },
    { x: number; y: number },
  ] = [
    { x: 10, y: 12 },
    { x: 90, y: 18 },
    { x: 96, y: 94 },
    { x: 6, y: 88 },
  ];
  const dst: [
    { x: number; y: number },
    { x: number; y: number },
    { x: number; y: number },
    { x: number; y: number },
  ] = [
    { x: 0, y: 0 },
    { x: 100, y: 0 },
    { x: 100, y: 100 },
    { x: 0, y: 100 },
  ];
  const H = computeHomography(src, dst);
  for (let i = 0; i < 4; i++) {
    const mapped = applyHomography(H, dst[i].x, dst[i].y);
    assert.ok(Math.abs(mapped.x - src[i].x) < 1e-4);
    assert.ok(Math.abs(mapped.y - src[i].y) < 1e-4);
  }
});

test('warpPerspectiveRGBA crops an inset bright sheet cleanly', () => {
  const w = 40;
  const h = 40;
  const src = new Uint8ClampedArray(w * h * 4);
  // Dark outer desk, bright inner paper from 25%..75%
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      const inside = x >= 10 && x <= 30 && y >= 10 && y <= 30;
      const val = inside ? 240 : 20;
      const idx = (y * w + x) * 4;
      src[idx] = src[idx + 1] = src[idx + 2] = val;
      src[idx + 3] = 255;
    }
  }
  const warped = warpPerspectiveRGBA(
    src,
    w,
    h,
    [
      { x: 0.28, y: 0.28 },
      { x: 0.72, y: 0.28 },
      { x: 0.72, y: 0.72 },
      { x: 0.28, y: 0.72 },
    ],
    20,
    20
  );
  // Center pixel should be bright paper
  const mid = (10 * 20 + 10) * 4;
  assert.ok(warped[mid] > 230, `expected bright warped paper, got ${warped[mid]}`);
});

test('applyScanPipelineRGBA brightens shadowed paper while preserving dark ink contrast', () => {
  const w = 48;
  const h = 48;
  const src = new Uint8ClampedArray(w * h * 4);
  // Simulate uneven shadow (left side bright 220, right side shadowed 125) + dark text stripe in center
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      const bg = x < 24 ? 220 : 125;
      const isInk = y >= 22 && y <= 24 && x >= 8 && x <= 40;
      const val = isInk ? Math.round(bg * 0.22) : bg;
      const idx = (y * w + x) * 4;
      src[idx] = src[idx + 1] = src[idx + 2] = val;
      src[idx + 3] = 255;
    }
  }

  const cleaned = applyScanPipelineRGBA(src, w, h, {
    ...DEFAULT_SCAN_ADJUSTMENTS,
    filter: 'magic-color',
    backgroundWhitening: 90,
    intensity: 100,
  });

  const shadowedPaperIdx = (8 * w + 40) * 4;
  const shadowedInkIdx = (23 * w + 36) * 4;
  assert.ok(
    cleaned[shadowedPaperIdx] > 215,
    `shadowed paper should become bright white, got ${cleaned[shadowedPaperIdx]}`
  );
  assert.ok(
    cleaned[shadowedInkIdx] < 100,
    `dark ink under shadow should stay dark, got ${cleaned[shadowedInkIdx]}`
  );
});

test('removeSignatureBackgroundRGBA makes white paper transparent and retains dark ink', () => {
  const src = new Uint8ClampedArray([
    245, 245, 245, 255, // paper pixel
    25, 30, 40, 255, // dark ink pixel
  ]);
  const res = removeSignatureBackgroundRGBA(src, 2, 1);
  assert.equal(res[3], 0);
  assert.equal(res[7], 255);
});

test('computeVisualDiffRGBA detects changed pixels accurately', () => {
  const a = new Uint8ClampedArray(4 * 4).fill(255);
  const b = new Uint8ClampedArray(4 * 4).fill(255);
  // Change 1 of 4 pixels to dark ink
  b[0] = 10;
  b[1] = 10;
  b[2] = 10;
  const { changedPixelRatio } = computeVisualDiffRGBA(a, b, 2, 2);
  assert.equal(changedPixelRatio, 0.25);
});
