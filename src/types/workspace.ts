export type AppTab = 'home' | 'tools' | 'scan' | 'files' | 'settings';
export type AppTheme = 'light' | 'dark' | 'amoled';
export type ViewerTheme = 'light' | 'dark' | 'sepia' | 'smart-invert';
export type ViewerLayout = 'continuous' | 'single' | 'spread' | 'reading';

export type ActiveWorkspaceView =
  | { type: 'tab'; tab: AppTab }
  | { type: 'viewer'; docId: string; initialMode?: EditorMode }
  | { type: 'tool'; toolId: ToolId; docId?: string };

export type EditorMode = 'view' | 'annotate' | 'edit' | 'forms' | 'sign';

export type ToolId =
  | 'organize'
  | 'merge'
  | 'split'
  | 'compress'
  | 'redact'
  | 'protect'
  | 'compare'
  | 'convert-in'
  | 'convert-out'
  | 'watermark'
  | 'page-numbers'
  | 'templates'
  | 'recipes'
  | 'accessibility'
  | 'quality-harness';

export interface BookmarkItem {
  id: string;
  page: number;
  title: string;
  note?: string;
  createdAt: number;
}

export type AnnotationType =
  | 'highlight'
  | 'underline'
  | 'strikethrough'
  | 'pen'
  | 'rect'
  | 'ellipse'
  | 'arrow'
  | 'line'
  | 'text'
  | 'note'
  | 'stamp'
  | 'signature'
  | 'image'
  | 'measure'
  | 'redaction-mark';

export interface AnnotationReply {
  id: string;
  author: string;
  text: string;
  createdAt: number;
}

export interface PdfAnnotation {
  id: string;
  page: number; // 1-indexed
  type: AnnotationType;
  // Normalized coordinates (0..1 relative to page width/height) so annotations stay exact at any zoom/DPI
  x: number;
  y: number;
  width: number;
  height: number;
  color: string;
  opacity?: number;
  strokeWidth?: number;
  points?: Array<{ x: number; y: number }>; // normalized 0..1 for pen/arrow/line/measure
  text?: string;
  fontSize?: number;
  fontWeight?: 'normal' | 'bold';
  fontStyle?: 'normal' | 'italic';
  stampLabel?: string;
  imageDataUrl?: string;
  author?: string;
  status?: 'open' | 'resolved';
  replies?: AnnotationReply[];
  createdAt: number;
}

export interface PdfDocumentMeta {
  id: string;
  name: string;
  folder: string;
  tags: string[];
  favourite: boolean;
  pinned: boolean;
  inVault: boolean;
  isEncryptedVault?: boolean;
  vaultSalt?: string;
  vaultIv?: string;
  pageCount: number;
  sizeBytes: number;
  createdAt: number;
  updatedAt: number;
  lastOpenedAt: number;
  lastPage: number;
  viewerTheme: ViewerTheme;
  bookmarks: BookmarkItem[];
  annotations: PdfAnnotation[];
  extractedText: string; // Full-text search index
  source: 'sample' | 'imported' | 'scanned' | 'created';
  thumbnailDataUrl?: string;
  hasUnsavedRecovery?: boolean;
}

export interface SavedSignature {
  id: string;
  label: string;
  kind: 'signature' | 'initials' | 'stamp';
  dataUrl: string;
  createdAt: number;
}

export interface AutofillProfile {
  fullName: string;
  email: string;
  phone: string;
  organization: string;
  title: string;
  address: string;
  cityStateZip: string;
}

export interface QuickRecipe {
  id: string;
  name: string;
  description: string;
  steps: Array<'grayscale' | 'watermark' | 'page-numbers' | 'compress' | 'sanitize'>;
  watermarkText?: string;
  compressionLevel?: 'balanced' | 'small' | 'tiny';
  createdAt: number;
}

export interface AppSettings {
  theme: AppTheme;
  defaultViewerTheme: ViewerTheme;
  defaultViewerLayout: ViewerLayout;
  authorName: string;
  enableFullTextIndex: boolean;
  enableHaptics: boolean;
  reduceMotion: boolean;
  rtlPreview: boolean;
  language: string;
  hasCompletedOnboarding: boolean;
  vaultPinHash?: string;
  keepScreenOnHint: boolean;
  autofill: AutofillProfile;
}

export type ScanFilterPreset =
  | 'auto'
  | 'original'
  | 'magic-color'
  | 'true-color'
  | 'document-bw'
  | 'grayscale'
  | 'ink-boost'
  | 'photo'
  | 'whiteboard'
  | 'receipt'
  | 'handwriting'
  | 'sepia';

export interface ScanAdjustments {
  filter: ScanFilterPreset;
  intensity: number; // 0..100
  brightness: number; // -50..50
  contrast: number; // -50..50
  exposure: number; // -50..50
  shadows: number; // -50..50
  sharpness: number; // 0..100
  saturation: number; // -50..50
  temperature: number; // -50..50
  backgroundWhitening: number; // 0..100
  inkBoost: number; // 0..100
  whitePoint?: { r: number; g: number; b: number } | null;
}

export interface Point2D {
  x: number; // 0..1 normalized
  y: number; // 0..1 normalized
}

export interface ScannedPageItem {
  id: string;
  label: string;
  sourceDataUrl: string;
  sourceWidth: number;
  sourceHeight: number;
  corners: [Point2D, Point2D, Point2D, Point2D]; // TL, TR, BR, BL
  rotation: 0 | 90 | 180 | 270;
  adjustments: ScanAdjustments;
  ocrText: string;
  detectedType: 'document' | 'receipt' | 'invoice' | 'notes' | 'whiteboard' | 'id-card';
}
