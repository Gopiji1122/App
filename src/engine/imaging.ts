/**
 * On-Device Document Scanner & Image-Quality DSP Pipeline
 * Pure TypeScript pixel-buffer implementation (zero external services, testable in Node.js).
 *
 * Covers:
 *  - Exact 8-DOF 4-corner perspective homography & bilinear inverse warp
 *  - Automatic document quadrilateral edge detection
 *  - Illumination field estimation (separable box-blur background division)
 *  - Paper white-point neutralization & colour-cast removal
 *  - Sauvola-style adaptive local thresholding (Document B&W)
 *  - Unsharp masking & ink-preserving contrast enhancement
 *  - 12 scanner filter presets + non-destructive manual adjustments
 *  - Signature background-to-alpha transparency removal
 *  - Pixel-level visual diff engine for PDF Compare
 */

import type { Point2D, ScanAdjustments, ScanFilterPreset } from '../types/workspace';

export const DEFAULT_SCAN_ADJUSTMENTS: ScanAdjustments = {
  filter: 'magic-color',
  intensity: 85,
  brightness: 0,
  contrast: 8,
  exposure: 0,
  shadows: 10,
  sharpness: 30,
  saturation: 5,
  temperature: 0,
  backgroundWhitening: 88,
  inkBoost: 38,
  whitePoint: null,
};

export const FILTER_PRESET_INFO: Array<{
  id: ScanFilterPreset;
  label: string;
  description: string;
}> = [
  { id: 'auto', label: 'Auto', description: 'Content-aware cleanup & illumination fix' },
  { id: 'magic-color', label: 'Magic Colour', description: 'Uniform white paper with vivid stamps & ink' },
  { id: 'true-color', label: 'True Colour', description: 'Accurate colour with soft shadow removal' },
  { id: 'document-bw', label: 'Document B&W', description: 'Crisp adaptive monochrome for high OCR clarity' },
  { id: 'grayscale', label: 'Grayscale', description: 'Smooth tonal grayscale without banding' },
  { id: 'ink-boost', label: 'Ink Boost', description: 'Darkens faint print & light pencil strokes' },
  { id: 'receipt', label: 'Receipt', description: 'Thermal paper fade recovery & high contrast' },
  { id: 'whiteboard', label: 'Whiteboard', description: 'Glare suppression with saturated markers' },
  { id: 'handwriting', label: 'Handwriting', description: 'Pen-ink isolation and stroke strengthening' },
  { id: 'photo', label: 'Photo', description: 'Protects photographic gradients & tones' },
  { id: 'sepia', label: 'Sepia', description: 'Warm archival reading tone' },
  { id: 'original', label: 'Original', description: 'Geometric perspective correction only' },
];

function clamp255(v: number): number {
  return v < 0 ? 0 : v > 255 ? 255 : Math.round(v);
}

/**
 * Solves an 8x8 linear system Ax = b via Gaussian elimination with partial pivoting.
 * Returns the 3x3 projective homography matrix mapping dst -> src.
 */
export function computeHomography(
  src: [Point2D, Point2D, Point2D, Point2D],
  dst: [Point2D, Point2D, Point2D, Point2D]
): number[] {
  // We compute H such that [sx, sy, 1]^T ~ H * [dx, dy, 1]^T (inverse mapping dst -> src)
  const A: number[][] = [];
  const b: number[] = [];

  for (let i = 0; i < 4; i++) {
    const x = dst[i].x;
    const y = dst[i].y;
    const u = src[i].x;
    const v = src[i].y;
    A.push([x, y, 1, 0, 0, 0, -u * x, -u * y]);
    b.push(u);
    A.push([0, 0, 0, x, y, 1, -v * x, -v * y]);
    b.push(v);
  }

  const n = 8;
  for (let col = 0; col < n; col++) {
    let pivotRow = col;
    let maxVal = Math.abs(A[col][col]);
    for (let row = col + 1; row < n; row++) {
      const val = Math.abs(A[row][col]);
      if (val > maxVal) {
        maxVal = val;
        pivotRow = row;
      }
    }
    if (pivotRow !== col) {
      [A[col], A[pivotRow]] = [A[pivotRow], A[col]];
      [b[col], b[pivotRow]] = [b[pivotRow], b[col]];
    }
    const diag = A[col][col];
    if (Math.abs(diag) < 1e-12) {
      // Fallback to identity if degenerate quad
      return [1, 0, 0, 0, 1, 0, 0, 0, 1];
    }
    for (let j = col; j < n; j++) A[col][j] /= diag;
    b[col] /= diag;

    for (let row = 0; row < n; row++) {
      if (row === col) continue;
      const factor = A[row][col];
      for (let j = col; j < n; j++) {
        A[row][j] -= factor * A[col][j];
      }
      b[row] -= factor * b[col];
    }
  }

  return [b[0], b[1], b[2], b[3], b[4], b[5], b[6], b[7], 1];
}

export function applyHomography(H: number[], x: number, y: number): Point2D {
  const denom = H[6] * x + H[7] * y + H[8];
  if (Math.abs(denom) < 1e-10) return { x, y };
  return {
    x: (H[0] * x + H[1] * y + H[2]) / denom,
    y: (H[3] * x + H[4] * y + H[5]) / denom,
  };
}

/**
 * Orders 4 arbitrary points into [TL, TR, BR, BL].
 */
export function orderCorners(points: [Point2D, Point2D, Point2D, Point2D]): [Point2D, Point2D, Point2D, Point2D] {
  const sortedBySum = [...points].sort((a, b) => (a.x + a.y) - (b.x + b.y));
  const tl = sortedBySum[0];
  const br = sortedBySum[3];
  const remaining = [sortedBySum[1], sortedBySum[2]];
  const sortedByDiff = remaining.sort((a, b) => (a.y - a.x) - (b.y - b.x));
  const tr = sortedByDiff[0];
  const bl = sortedByDiff[1];
  return [tl, tr, br, bl];
}

/**
 * Sub-pixel bilinear inverse perspective warp from a 4-corner normalized quadrilateral.
 */
export function warpPerspectiveRGBA(
  src: Uint8ClampedArray,
  srcW: number,
  srcH: number,
  normalizedCorners: [Point2D, Point2D, Point2D, Point2D],
  outW: number,
  outH: number
): Uint8ClampedArray {
  const ordered = orderCorners(normalizedCorners);
  const srcPts: [Point2D, Point2D, Point2D, Point2D] = [
    { x: ordered[0].x * (srcW - 1), y: ordered[0].y * (srcH - 1) },
    { x: ordered[1].x * (srcW - 1), y: ordered[1].y * (srcH - 1) },
    { x: ordered[2].x * (srcW - 1), y: ordered[2].y * (srcH - 1) },
    { x: ordered[3].x * (srcW - 1), y: ordered[3].y * (srcH - 1) },
  ];
  const dstPts: [Point2D, Point2D, Point2D, Point2D] = [
    { x: 0, y: 0 },
    { x: outW - 1, y: 0 },
    { x: outW - 1, y: outH - 1 },
    { x: 0, y: outH - 1 },
  ];

  const H = computeHomography(srcPts, dstPts);
  const out = new Uint8ClampedArray(outW * outH * 4);

  for (let y = 0; y < outH; y++) {
    for (let x = 0; x < outW; x++) {
      const denom = H[6] * x + H[7] * y + H[8];
      const sx = (H[0] * x + H[1] * y + H[2]) / denom;
      const sy = (H[3] * x + H[4] * y + H[5]) / denom;

      const x0 = Math.floor(sx);
      const y0 = Math.floor(sy);
      const x1 = Math.min(srcW - 1, Math.max(0, x0 + 1));
      const y1 = Math.min(srcH - 1, Math.max(0, y0 + 1));
      const cx0 = Math.min(srcW - 1, Math.max(0, x0));
      const cy0 = Math.min(srcH - 1, Math.max(0, y0));
      const fx = Math.max(0, Math.min(1, sx - x0));
      const fy = Math.max(0, Math.min(1, sy - y0));

      const i00 = (cy0 * srcW + cx0) * 4;
      const i10 = (cy0 * srcW + x1) * 4;
      const i01 = (y1 * srcW + cx0) * 4;
      const i11 = (y1 * srcW + x1) * 4;

      const w00 = (1 - fx) * (1 - fy);
      const w10 = fx * (1 - fy);
      const w01 = (1 - fx) * fy;
      const w11 = fx * fy;

      const oIdx = (y * outW + x) * 4;
      out[oIdx] = clamp255(src[i00] * w00 + src[i10] * w10 + src[i01] * w01 + src[i11] * w11);
      out[oIdx + 1] = clamp255(src[i00 + 1] * w00 + src[i10 + 1] * w10 + src[i01 + 1] * w01 + src[i11 + 1] * w11);
      out[oIdx + 2] = clamp255(src[i00 + 2] * w00 + src[i10 + 2] * w10 + src[i01 + 2] * w01 + src[i11 + 2] * w11);
      out[oIdx + 3] = 255;
    }
  }

  return out;
}

/**
 * Automatic document quadrilateral detection via brightness-vs-border contrast analysis.
 * Detects bright paper sheet against darker desk/surface backgrounds.
 */
export function detectDocumentCorners(
  rgba: Uint8ClampedArray,
  width: number,
  height: number
): [Point2D, Point2D, Point2D, Point2D] {
  // Sample border luminance to estimate background desk tone
  let borderSum = 0;
  let borderCount = 0;
  const step = Math.max(1, Math.floor(Math.min(width, height) / 40));

  for (let x = 0; x < width; x += step) {
    for (const y of [2, height - 3]) {
      const idx = (y * width + x) * 4;
      borderSum += 0.299 * rgba[idx] + 0.587 * rgba[idx + 1] + 0.114 * rgba[idx + 2];
      borderCount++;
    }
  }
  const borderAvg = borderCount > 0 ? borderSum / borderCount : 80;
  const paperThreshold = Math.min(220, Math.max(115, borderAvg + 28));

  // Track extreme corners of paper-like pixels
  let bestTL: Point2D | null = null;
  let bestTR: Point2D | null = null;
  let bestBR: Point2D | null = null;
  let bestBL: Point2D | null = null;
  let minSum = Infinity;
  let maxSum = -Infinity;
  let minDiff = Infinity;
  let maxDiff = -Infinity;
  let paperHits = 0;

  const stride = Math.max(2, Math.floor(Math.min(width, height) / 140));
  for (let y = stride; y < height - stride; y += stride) {
    for (let x = stride; x < width - stride; x += stride) {
      const idx = (y * width + x) * 4;
      const lum = 0.299 * rgba[idx] + 0.587 * rgba[idx + 1] + 0.114 * rgba[idx + 2];
      if (lum > paperThreshold) {
        paperHits++;
        const nx = x / width;
        const ny = y / height;
        const s = nx + ny;
        const d = ny - nx;
        if (s < minSum) { minSum = s; bestTL = { x: nx, y: ny }; }
        if (s > maxSum) { maxSum = s; bestBR = { x: nx, y: ny }; }
        if (d < minDiff) { minDiff = d; bestTR = { x: nx, y: ny }; }
        if (d > maxDiff) { maxDiff = d; bestBL = { x: nx, y: ny }; }
      }
    }
  }

  const totalSamples = Math.floor(width / stride) * Math.floor(height / stride);
  if (
    bestTL && bestTR && bestBR && bestBL &&
    paperHits > totalSamples * 0.12 &&
    paperHits < totalSamples * 0.94
  ) {
    return orderCorners([bestTL, bestTR, bestBR, bestBL]);
  }

  // Fallback clean inset quad
  return [
    { x: 0.06, y: 0.06 },
    { x: 0.94, y: 0.06 },
    { x: 0.94, y: 0.94 },
    { x: 0.06, y: 0.94 },
  ];
}

/**
 * Fast O(N) separable box blur on a single-channel Float32Array.
 * Used for background illumination field estimation and unsharp masking.
 */
export function separableBoxBlur(
  input: Float32Array,
  width: number,
  height: number,
  radius: number
): Float32Array {
  const r = Math.max(1, Math.min(radius, Math.floor(Math.min(width, height) / 3)));
  const temp = new Float32Array(width * height);
  const out = new Float32Array(width * height);
  const kernelSize = 2 * r + 1;

  // Horizontal pass
  for (let y = 0; y < height; y++) {
    const rowOffset = y * width;
    let sum = 0;
    for (let k = -r; k <= r; k++) {
      const cx = Math.max(0, Math.min(width - 1, k));
      sum += input[rowOffset + cx];
    }
    for (let x = 0; x < width; x++) {
      temp[rowOffset + x] = sum / kernelSize;
      const removeIdx = Math.max(0, x - r);
      const addIdx = Math.min(width - 1, x + r + 1);
      sum += input[rowOffset + addIdx] - input[rowOffset + removeIdx];
    }
  }

  // Vertical pass
  for (let x = 0; x < width; x++) {
    let sum = 0;
    for (let k = -r; k <= r; k++) {
      const cy = Math.max(0, Math.min(height - 1, k));
      sum += temp[cy * width + x];
    }
    for (let y = 0; y < height; y++) {
      out[y * width + x] = sum / kernelSize;
      const removeY = Math.max(0, y - r);
      const addY = Math.min(height - 1, y + r + 1);
      sum += temp[addY * width + x] - temp[removeY * width + x];
    }
  }

  return out;
}

/**
 * Runs the full non-destructive document image-quality pipeline on an RGBA pixel buffer.
 */
export function applyScanPipelineRGBA(
  src: Uint8ClampedArray,
  width: number,
  height: number,
  adjustments: ScanAdjustments
): Uint8ClampedArray {
  const totalPixels = width * height;
  const out = new Uint8ClampedArray(src.length);

  // Resolve "auto" preset heuristically based on colour variance in the document
  let activeFilter: ScanFilterPreset = adjustments.filter;
  if (activeFilter === 'auto') {
    let chromaSum = 0;
    const step = Math.max(1, Math.floor(totalPixels / 2000));
    let count = 0;
    for (let p = 0; p < totalPixels; p += step) {
      const i = p * 4;
      const maxC = Math.max(src[i], src[i + 1], src[i + 2]);
      const minC = Math.min(src[i], src[i + 1], src[i + 2]);
      chromaSum += maxC - minC;
      count++;
    }
    const meanChroma = count > 0 ? chromaSum / count : 0;
    activeFilter = meanChroma < 14 ? 'ink-boost' : 'magic-color';
  }

  if (activeFilter === 'original') {
    out.set(src);
    return out;
  }

  // Build luminance plane for background illumination division & sharpening
  const lum = new Float32Array(totalPixels);
  for (let p = 0; p < totalPixels; p++) {
    const i = p * 4;
    lum[p] = 0.299 * src[i] + 0.587 * src[i + 1] + 0.114 * src[i + 2];
  }

  // Illumination field estimation (large kernel blur)
  const bgRadius = Math.max(8, Math.round(Math.min(width, height) * 0.055));
  const bgField = separableBoxBlur(lum, width, height, bgRadius);

  // Optional unsharp mask plane when sharpness > 0
  const sharpAmount = Math.max(0, adjustments.sharpness) / 100;
  const sharpBlur = sharpAmount > 0.02 ? separableBoxBlur(lum, width, height, 2) : null;

  // White point scaling if user picked a paper white-point via eyedropper
  const wp = adjustments.whitePoint;
  const wpScaleR = wp && wp.r > 20 ? 250 / wp.r : 1;
  const wpScaleG = wp && wp.g > 20 ? 250 / wp.g : 1;
  const wpScaleB = wp && wp.b > 20 ? 250 / wp.b : 1;

  const intensity = Math.max(0, Math.min(1, adjustments.intensity / 100));
  const whitening = Math.max(0, Math.min(1, adjustments.backgroundWhitening / 100));
  const inkBoost = Math.max(0, Math.min(1, adjustments.inkBoost / 100));
  const brightnessOffset = adjustments.brightness * 1.8;
  const exposureMult = Math.pow(2, adjustments.exposure / 50);
  const contrastFactor = (100 + adjustments.contrast * 1.4) / 100;
  const shadowLift = adjustments.shadows * 0.6;
  const satMult = 1 + adjustments.saturation / 60;
  const tempShift = adjustments.temperature * 0.6;

  for (let p = 0; p < totalPixels; p++) {
    const i = p * 4;
    const origR = src[i];
    const origG = src[i + 1];
    const origB = src[i + 2];

    let r = origR * wpScaleR;
    let g = origG * wpScaleG;
    let b = origB * wpScaleB;

    const localBg = Math.max(35, bgField[p]);
    const localLum = lum[p];

    // 1. Illumination division (removes uneven light, fold & hand shadows cleanly)
    const needsIllumFix =
      activeFilter === 'magic-color' ||
      activeFilter === 'true-color' ||
      activeFilter === 'document-bw' ||
      activeFilter === 'ink-boost' ||
      activeFilter === 'receipt' ||
      activeFilter === 'whiteboard' ||
      activeFilter === 'handwriting';

    if (needsIllumFix) {
      const targetPaper = activeFilter === 'true-color' ? 242 : 252;
      const rawGain = Math.min(2.6, targetPaper / localBg);
      const strength =
        activeFilter === 'true-color'
          ? 0.55 * whitening
          : activeFilter === 'whiteboard' || activeFilter === 'receipt'
          ? Math.max(0.8, whitening)
          : whitening;
      const gain = 1 + (rawGain - 1) * strength;
      r *= gain;
      g *= gain;
      b *= gain;
    }

    // 2. Preset-specific colour & tonal curves
    const curLum = 0.299 * r + 0.587 * g + 0.114 * b;

    if (activeFilter === 'document-bw') {
      // Sauvola-inspired local adaptive thresholding with anti-aliased stroke edges
      const ratio = localLum / localBg;
      const threshold = 0.87 - inkBoost * 0.08;
      let bw: number;
      if (ratio < threshold - 0.08) {
        bw = 12;
      } else if (ratio > threshold + 0.05) {
        bw = 255;
      } else {
        const t = (ratio - (threshold - 0.08)) / 0.13;
        bw = 12 + t * 243;
      }
      r = g = b = bw;
    } else if (activeFilter === 'grayscale') {
      const gray = curLum;
      r = g = b = gray;
    } else if (activeFilter === 'sepia') {
      const gray = curLum;
      r = Math.min(255, gray * 1.07 + 12);
      g = Math.min(255, gray * 0.96 + 4);
      b = Math.min(255, gray * 0.82);
    } else if (activeFilter === 'magic-color') {
      // Push near-paper background cleanly to pure white while protecting vivid ink/stamps
      const chroma = Math.max(r, g, b) - Math.min(r, g, b);
      if (curLum > 192 && chroma < 34) {
        const push = Math.min(1, (curLum - 192) / 36);
        r = r + (255 - r) * push;
        g = g + (255 - g) * push;
        b = b + (255 - b) * push;
      } else if (curLum < 165) {
        // Ink darkening without crushing coloured stamps
        const darkScale = 1 - inkBoost * 0.28;
        r *= darkScale;
        g *= darkScale;
        b *= darkScale;
      }
      // Subtle saturation boost for logos/stamps
      const mean = (r + g + b) / 3;
      r = mean + (r - mean) * 1.22;
      g = mean + (g - mean) * 1.22;
      b = mean + (b - mean) * 1.22;
    } else if (activeFilter === 'receipt') {
      // Thermal fade recovery: stretch dark-ish faint ink downward, clean background white
      const ratio = localLum / localBg;
      const stretched = ratio < 0.92 ? Math.pow(ratio / 0.92, 2.2) * 230 : 255;
      r = g = b = stretched;
    } else if (activeFilter === 'ink-boost') {
      const darkPull = curLum < 185 ? 1 - (0.35 + inkBoost * 0.25) : 1;
      r *= darkPull;
      g *= darkPull;
      b *= darkPull;
      if (curLum > 225) {
        r = g = b = 255;
      }
    } else if (activeFilter === 'whiteboard') {
      const chroma = Math.max(r, g, b) - Math.min(r, g, b);
      if (curLum > 205 && chroma < 28) {
        r = g = b = 255;
      } else {
        const mean = (r + g + b) / 3;
        r = mean + (r - mean) * 1.45;
        g = mean + (g - mean) * 1.45;
        b = mean + (b - mean) * 1.45;
      }
    } else if (activeFilter === 'handwriting') {
      const chroma = Math.max(r, g, b) - Math.min(r, g, b);
      if (curLum > 210 && chroma < 18) {
        r = g = b = 255;
      } else {
        // Strengthen pen ink strokes
        r *= 0.72;
        g *= 0.72;
        b *= 0.72;
      }
    }

    // 3. Unsharp mask text sharpening
    if (sharpBlur) {
      const detail = (lum[p] - sharpBlur[p]) * sharpAmount * 1.6;
      r += detail;
      g += detail;
      b += detail;
    }

    // 4. Manual non-destructive adjustments (exposure, shadows, contrast, brightness, temperature, saturation)
    r *= exposureMult;
    g *= exposureMult;
    b *= exposureMult;

    if (shadowLift !== 0 && curLum < 130) {
      const sWeight = (130 - curLum) / 130;
      r += shadowLift * sWeight;
      g += shadowLift * sWeight;
      b += shadowLift * sWeight;
    }

    r = (r - 128) * contrastFactor + 128 + brightnessOffset + tempShift;
    g = (g - 128) * contrastFactor + 128 + brightnessOffset;
    b = (b - 128) * contrastFactor + 128 + brightnessOffset - tempShift;

    if (satMult !== 1 && activeFilter !== 'document-bw' && activeFilter !== 'grayscale') {
      const m = 0.299 * r + 0.587 * g + 0.114 * b;
      r = m + (r - m) * satMult;
      g = m + (g - m) * satMult;
      b = m + (b - m) * satMult;
    }

    // 5. Blend with original according to preset intensity slider
    out[i] = clamp255(origR + (clamp255(r) - origR) * intensity);
    out[i + 1] = clamp255(origG + (clamp255(g) - origG) * intensity);
    out[i + 2] = clamp255(origB + (clamp255(b) - origB) * intensity);
    out[i + 3] = 255;
  }

  return out;
}

/**
 * Removes paper background from a photographed/imported signature, returning a transparent RGBA buffer.
 */
export function removeSignatureBackgroundRGBA(
  src: Uint8ClampedArray,
  width: number,
  height: number
): Uint8ClampedArray {
  const out = new Uint8ClampedArray(src.length);
  const total = width * height;
  for (let p = 0; p < total; p++) {
    const i = p * 4;
    const r = src[i];
    const g = src[i + 1];
    const b = src[i + 2];
    const lum = 0.299 * r + 0.587 * g + 0.114 * b;
    if (lum > 210) {
      out[i] = 0;
      out[i + 1] = 0;
      out[i + 2] = 0;
      out[i + 3] = 0;
    } else if (lum > 165) {
      const alpha = Math.round(((210 - lum) / 45) * 255);
      out[i] = Math.round(r * 0.5);
      out[i + 1] = Math.round(g * 0.5);
      out[i + 2] = Math.round(b * 0.5);
      out[i + 3] = alpha;
    } else {
      out[i] = Math.round(r * 0.4);
      out[i + 1] = Math.round(g * 0.4);
      out[i + 2] = Math.round(b * 0.4);
      out[i + 3] = 255;
    }
  }
  return out;
}

/**
 * Computes a pixel-level visual difference map between two rendered PDF page buffers.
 * Unchanged areas appear softly faded; changed pixels highlight in crimson (removed) or cobalt (added).
 */
export function computeVisualDiffRGBA(
  rgbaA: Uint8ClampedArray,
  rgbaB: Uint8ClampedArray,
  width: number,
  height: number
): { diffRgba: Uint8ClampedArray; changedPixelRatio: number } {
  const out = new Uint8ClampedArray(width * height * 4);
  let changed = 0;
  const total = width * height;

  for (let p = 0; p < total; p++) {
    const i = p * 4;
    const lumA = 0.299 * rgbaA[i] + 0.587 * rgbaA[i + 1] + 0.114 * rgbaA[i + 2];
    const lumB = 0.299 * rgbaB[i] + 0.587 * rgbaB[i + 1] + 0.114 * rgbaB[i + 2];
    const delta = Math.abs(lumA - lumB);

    if (delta > 26) {
      changed++;
      if (lumB < lumA) {
        // Darker ink added in Doc B -> Cobalt highlight
        out[i] = 29;
        out[i + 1] = 78;
        out[i + 2] = 216;
        out[i + 3] = 235;
      } else {
        // Content removed from Doc A -> Crimson highlight
        out[i] = 220;
        out[i + 1] = 38;
        out[i + 2] = 38;
        out[i + 3] = 235;
      }
    } else {
      // Muted background context
      const avg = Math.round((lumA + lumB) * 0.5);
      const soft = Math.min(255, Math.round(avg * 0.35 + 166));
      out[i] = soft;
      out[i + 1] = soft;
      out[i + 2] = soft;
      out[i + 3] = 255;
    }
  }

  return {
    diffRgba: out,
    changedPixelRatio: total > 0 ? changed / total : 0,
  };
}
