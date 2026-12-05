/**
 * Bundled On-Device Sample Scan Photos (6 distinct real-world lighting & geometry challenges)
 * Generated procedurally on an HTML5 Canvas so they require ZERO network downloads and
 * exercise perspective warp, illumination shadow division, thermal fade recovery, and glare removal.
 */
import type { Point2D, ScanFilterPreset, ScannedPageItem } from '../types/workspace';
import { DEFAULT_SCAN_ADJUSTMENTS } from './imaging';

export interface SampleScanSpec {
  id: string;
  label: string;
  challenge: string;
  recommendedFilter: ScanFilterPreset;
  detectedType: ScannedPageItem['detectedType'];
  ocrText: string;
  corners: [Point2D, Point2D, Point2D, Point2D];
}

export const SAMPLE_SCAN_SPECS: SampleScanSpec[] = [
  {
    id: 'shadowed-contract',
    label: 'Shadowed Contract',
    challenge: 'Heavy diagonal desk shadow + warm tungsten cast + tilted perspective',
    recommendedFilter: 'magic-color',
    detectedType: 'document',
    ocrText:
      'SERVICE LEVEL ADDENDUM\nDate: 2026-11-12\nClient: Horizon Robotics Inc.\nContact: legal@horizon-robotics.example\nPhone: (206) 555-0139\nTotal Annual Retainer: $18,500.00\nAll deliverables operate offline with zero external dependencies.',
    corners: [
      { x: 0.12, y: 0.08 },
      { x: 0.89, y: 0.13 },
      { x: 0.93, y: 0.92 },
      { x: 0.08, y: 0.88 },
    ],
  },
  {
    id: 'thermal-receipt',
    label: 'Faded Thermal Receipt',
    challenge: 'Low-contrast faded thermal ink on crumpled warm paper',
    recommendedFilter: 'receipt',
    detectedType: 'receipt',
    ocrText:
      'PACIFIC ROASTERS COFFEE\n2026-12-01 08:42 AM\nEspresso Double          $4.75\nOat Cortado              $5.50\nAlmond Croissant         $4.95\nSUBTOTAL                $15.20\nTAX                      $1.37\nTOTAL                   $16.57\nThank you for visiting!',
    corners: [
      { x: 0.22, y: 0.06 },
      { x: 0.78, y: 0.08 },
      { x: 0.80, y: 0.94 },
      { x: 0.20, y: 0.93 },
    ],
  },
  {
    id: 'whiteboard-diagram',
    label: 'Whiteboard Architecture',
    challenge: 'Overhead fluorescent glare + colourful marker strokes',
    recommendedFilter: 'whiteboard',
    detectedType: 'whiteboard',
    ocrText:
      'OFFLINE PDF PIPELINE\nCameraX -> Quad Detect -> Homography -> Illumination Div -> Filter\nTarget: < 100ms preview | 100% On-Device\nOwner: infra@workspace.example',
    corners: [
      { x: 0.08, y: 0.12 },
      { x: 0.92, y: 0.10 },
      { x: 0.90, y: 0.88 },
      { x: 0.10, y: 0.90 },
    ],
  },
  {
    id: 'curved-book',
    label: 'Book Page Gutter Shadow',
    challenge: 'Dark spine gutter shadow on left edge + cream paper tone',
    recommendedFilter: 'document-bw',
    detectedType: 'document',
    ocrText:
      'CHAPTER 4: DIGITAL OPTICS\nAdaptive illumination normalization estimates the slowly varying background field across a curved page spine. Dividing luminance by this field restores uniform paper reflectance while preserving serif stroke contrast.',
    corners: [
      { x: 0.09, y: 0.07 },
      { x: 0.91, y: 0.07 },
      { x: 0.91, y: 0.93 },
      { x: 0.09, y: 0.93 },
    ],
  },
  {
    id: 'faint-notes',
    label: 'Faint Pencil Notes',
    challenge: 'Light graphite handwriting on ruled notebook sheet',
    recommendedFilter: 'handwriting',
    detectedType: 'notes',
    ocrText:
      'Meeting Notes - 2026-12-03\n1. Finalize offline AES-256 vault\n2. Verify redaction zero-residual test\n3. Ship 15 locale templates\nFollow up: design@studio.example',
    corners: [
      { x: 0.10, y: 0.09 },
      { x: 0.90, y: 0.08 },
      { x: 0.89, y: 0.91 },
      { x: 0.11, y: 0.92 },
    ],
  },
  {
    id: 'tilted-invoice',
    label: 'Tilted Stamp Invoice',
    challenge: 'Skewed desk capture with vibrant red/blue approval stamp',
    recommendedFilter: 'true-color',
    detectedType: 'invoice',
    ocrText:
      'CASCADE LOGISTICS INVOICE\nInvoice #: INV-2026-9012\nDate: 2026-11-29\nFreight Dispatch Fee: $640.00\nFuel Surcharge: $85.00\nTOTAL: $725.00\nStatus: APPROVED',
    corners: [
      { x: 0.14, y: 0.10 },
      { x: 0.88, y: 0.06 },
      { x: 0.92, y: 0.89 },
      { x: 0.09, y: 0.93 },
    ],
  },
];

/**
 * Generates a realistic synthetic camera capture data URL for the given sample spec.
 */
export function generateSampleScanPhoto(spec: SampleScanSpec, width = 640, height = 840): {
  dataUrl: string;
  width: number;
  height: number;
} {
  const canvas = document.createElement('canvas');
  canvas.width = width;
  canvas.height = height;
  const ctx = canvas.getContext('2d')!;

  // Wood/slate desk background
  const deskGrad = ctx.createLinearGradient(0, 0, width, height);
  deskGrad.addColorStop(0, '#3a3531');
  deskGrad.addColorStop(1, '#23201d');
  ctx.fillStyle = deskGrad;
  ctx.fillRect(0, 0, width, height);

  // Draw the tilted paper quad using corners
  const pts = spec.corners.map((c) => ({ x: c.x * width, y: c.y * height }));
  ctx.save();
  ctx.beginPath();
  ctx.moveTo(pts[0].x, pts[0].y);
  ctx.lineTo(pts[1].x, pts[1].y);
  ctx.lineTo(pts[2].x, pts[2].y);
  ctx.lineTo(pts[3].x, pts[3].y);
  ctx.closePath();

  // Base paper colour depending on scenario
  const paperColors: Record<string, string> = {
    'shadowed-contract': '#efe7d8',
    'thermal-receipt': '#e6dfd3',
    'whiteboard-diagram': '#d9e1e8',
    'curved-book': '#ede4cf',
    'faint-notes': '#ebe9e1',
    'tilted-invoice': '#eae6dc',
  };
  ctx.fillStyle = paperColors[spec.id] ?? '#ece8df';
  ctx.fill();
  ctx.clip();

  // Draw content inside paper bounds
  const left = Math.min(pts[0].x, pts[3].x) + 34;
  const top = Math.min(pts[0].y, pts[1].y) + 46;
  const contentW = Math.max(pts[1].x, pts[2].x) - left - 34;

  // Faint ruled lines for notebook notes
  if (spec.id === 'faint-notes') {
    ctx.strokeStyle = 'rgba(130, 165, 210, 0.45)';
    ctx.lineWidth = 1;
    for (let y = top + 30; y < height - 80; y += 34) {
      ctx.beginPath();
      ctx.moveTo(left - 12, y);
      ctx.lineTo(left + contentW + 12, y);
      ctx.stroke();
    }
  }

  // Draw text lines with scenario-appropriate ink strength
  const lines = spec.ocrText.split('\n');
  lines.forEach((line, idx) => {
    const y = top + 28 + idx * 42;
    if (spec.id === 'thermal-receipt') {
      ctx.font = idx === 0 ? 'bold 20px monospace' : '16px monospace';
      ctx.fillStyle = 'rgba(78, 76, 72, 0.62)'; // Faded thermal ink!
    } else if (spec.id === 'faint-notes') {
      ctx.font = idx === 0 ? 'italic 22px Georgia, serif' : 'italic 18px Georgia, serif';
      ctx.fillStyle = 'rgba(85, 92, 102, 0.58)'; // Faint graphite pencil
    } else if (spec.id === 'whiteboard-diagram') {
      ctx.font = idx === 0 ? 'bold 24px sans-serif' : 'bold 17px sans-serif';
      ctx.fillStyle = idx === 0 ? '#1d4ed8' : idx === 1 ? '#0f766e' : '#334155';
    } else {
      ctx.font = idx === 0 ? 'bold 21px Georgia, serif' : '16px sans-serif';
      ctx.fillStyle = '#242933';
    }
    ctx.fillText(line, left, y, contentW);
  });

  // Add colourful approval stamp on contract & invoice to test colour protection
  if (spec.id === 'tilted-invoice' || spec.id === 'shadowed-contract') {
    ctx.save();
    ctx.translate(left + contentW * 0.65, top + 380);
    ctx.rotate(-0.22);
    ctx.strokeStyle = spec.id === 'tilted-invoice' ? '#b91c1c' : '#1d4ed8';
    ctx.lineWidth = 4;
    ctx.strokeRect(-72, -26, 144, 52);
    ctx.font = 'bold 20px sans-serif';
    ctx.fillStyle = spec.id === 'tilted-invoice' ? '#b91c1c' : '#1d4ed8';
    ctx.fillText(spec.id === 'tilted-invoice' ? 'APPROVED' : 'VERIFIED', -56, 7);
    ctx.restore();
  }

  // Add realistic diagram boxes for whiteboard
  if (spec.id === 'whiteboard-diagram') {
    ctx.strokeStyle = '#1d4ed8';
    ctx.lineWidth = 3;
    ctx.strokeRect(left, top + 240, 140, 64);
    ctx.strokeStyle = '#0f766e';
    ctx.strokeRect(left + 190, top + 240, 150, 64);
    ctx.fillStyle = '#1e293b';
    ctx.font = 'bold 14px sans-serif';
    ctx.fillText('1. Edge Quad', left + 18, top + 278);
    ctx.fillText('2. Illum Divide', left + 206, top + 278);
  }

  // Overlay challenging real-world lighting defects!
  if (spec.id === 'shadowed-contract') {
    // Strong diagonal shadow across bottom-right half
    const shadow = ctx.createLinearGradient(width * 0.25, height * 0.15, width * 0.85, height * 0.82);
    shadow.addColorStop(0, 'rgba(30, 22, 12, 0)');
    shadow.addColorStop(0.42, 'rgba(30, 22, 12, 0.08)');
    shadow.addColorStop(0.68, 'rgba(20, 18, 22, 0.48)');
    shadow.addColorStop(1, 'rgba(15, 14, 18, 0.56)');
    ctx.fillStyle = shadow;
    ctx.fillRect(0, 0, width, height);
  } else if (spec.id === 'curved-book') {
    // Deep book spine gutter shadow on left edge
    const gutter = ctx.createLinearGradient(pts[0].x, 0, pts[0].x + 170, 0);
    gutter.addColorStop(0, 'rgba(18, 16, 14, 0.65)');
    gutter.addColorStop(0.45, 'rgba(18, 16, 14, 0.24)');
    gutter.addColorStop(1, 'rgba(18, 16, 14, 0)');
    ctx.fillStyle = gutter;
    ctx.fillRect(0, 0, width, height);
  } else if (spec.id === 'whiteboard-diagram') {
    // Overhead glare hotspot + dim vignette edges
    const glare = ctx.createRadialGradient(width * 0.48, height * 0.32, 10, width * 0.48, height * 0.32, 220);
    glare.addColorStop(0, 'rgba(255, 255, 255, 0.55)');
    glare.addColorStop(0.5, 'rgba(220, 230, 240, 0.15)');
    glare.addColorStop(1, 'rgba(30, 40, 55, 0.25)');
    ctx.fillStyle = glare;
    ctx.fillRect(0, 0, width, height);
  } else {
    // Subtle uneven indoor lamp gradient
    const lamp = ctx.createRadialGradient(width * 0.25, height * 0.2, 40, width * 0.65, height * 0.75, width * 0.9);
    lamp.addColorStop(0, 'rgba(255, 245, 220, 0.08)');
    lamp.addColorStop(1, 'rgba(30, 28, 24, 0.30)');
    ctx.fillStyle = lamp;
    ctx.fillRect(0, 0, width, height);
  }

  ctx.restore();
  return {
    dataUrl: canvas.toDataURL('image/jpeg', 0.88),
    width,
    height,
  };
}

export function buildSampleScannedPage(spec: SampleScanSpec): ScannedPageItem {
  const { dataUrl, width, height } = generateSampleScanPhoto(spec);
  return {
    id: `scan-${spec.id}-${Date.now()}`,
    label: spec.label,
    sourceDataUrl: dataUrl,
    sourceWidth: width,
    sourceHeight: height,
    corners: spec.corners,
    rotation: 0,
    adjustments: {
      ...DEFAULT_SCAN_ADJUSTMENTS,
      filter: spec.recommendedFilter,
    },
    ocrText: spec.ocrText,
    detectedType: spec.detectedType,
  };
}
