/**
 * On-Device Persistence Layer (IndexedDB for PDF binary blobs, metadata, recovery drafts, signatures, recipes;
 * localStorage for instant synchronous settings hydration).
 * 100% local — zero network transmission.
 */
import type {
  AppSettings,
  PdfAnnotation,
  PdfDocumentMeta,
  QuickRecipe,
  SavedSignature,
} from '../types/workspace';

const DB_NAME = 'pdf-workspace-local-v1';
const DB_VERSION = 1;
const SETTINGS_KEY = 'pdf-workspace-settings-v1';

const STORE_DOCS = 'documents';
const STORE_BLOBS = 'blobs';
const STORE_RECOVERY = 'recovery';
const STORE_SIGNATURES = 'signatures';
const STORE_RECIPES = 'recipes';

export const DEFAULT_SETTINGS: AppSettings = {
  theme: 'light',
  defaultViewerTheme: 'light',
  defaultViewerLayout: 'continuous',
  authorName: 'Workspace User',
  enableFullTextIndex: true,
  enableHaptics: true,
  reduceMotion: false,
  rtlPreview: false,
  language: 'en',
  hasCompletedOnboarding: false,
  keepScreenOnHint: false,
  autofill: {
    fullName: 'Jordan Ellis',
    email: 'jordan.ellis@northstar-labs.example',
    phone: '(415) 555-0172',
    organization: 'Northstar Systems LLC',
    title: 'Principal Engineer',
    address: '440 Market St, Suite 800',
    cityStateZip: 'San Francisco, CA 94105',
  },
};

export const DEFAULT_RECIPES: QuickRecipe[] = [
  {
    id: 'recipe-archive-pack',
    name: 'Client Archive Pack',
    description: 'Sanitize metadata -> Add page numbers -> Balanced compression',
    steps: ['sanitize', 'page-numbers', 'compress'],
    compressionLevel: 'balanced',
    createdAt: Date.now() - 86400000,
  },
  {
    id: 'recipe-draft-review',
    name: 'Confidential Draft Stamp',
    description: 'Apply CONFIDENTIAL watermark -> Add page numbers',
    steps: ['watermark', 'page-numbers'],
    watermarkText: 'CONFIDENTIAL',
    createdAt: Date.now() - 43200000,
  },
];

let dbPromise: Promise<IDBDatabase> | null = null;

function openDb(): Promise<IDBDatabase> {
  if (dbPromise) return dbPromise;
  dbPromise = new Promise((resolve, reject) => {
    const req = indexedDB.open(DB_NAME, DB_VERSION);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains(STORE_DOCS)) db.createObjectStore(STORE_DOCS, { keyPath: 'id' });
      if (!db.objectStoreNames.contains(STORE_BLOBS)) db.createObjectStore(STORE_BLOBS);
      if (!db.objectStoreNames.contains(STORE_RECOVERY)) db.createObjectStore(STORE_RECOVERY);
      if (!db.objectStoreNames.contains(STORE_SIGNATURES)) db.createObjectStore(STORE_SIGNATURES, { keyPath: 'id' });
      if (!db.objectStoreNames.contains(STORE_RECIPES)) db.createObjectStore(STORE_RECIPES, { keyPath: 'id' });
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
  return dbPromise;
}

function idbRequest<T>(req: IDBRequest<T>): Promise<T> {
  return new Promise((resolve, reject) => {
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

export function loadSettings(): AppSettings {
  try {
    const raw = localStorage.getItem(SETTINGS_KEY);
    if (!raw) return DEFAULT_SETTINGS;
    const parsed = JSON.parse(raw) as Partial<AppSettings>;
    return {
      ...DEFAULT_SETTINGS,
      ...parsed,
      autofill: { ...DEFAULT_SETTINGS.autofill, ...(parsed.autofill ?? {}) },
    };
  } catch {
    return DEFAULT_SETTINGS;
  }
}

export function saveSettings(settings: AppSettings): void {
  try {
    localStorage.setItem(SETTINGS_KEY, JSON.stringify(settings));
  } catch {
    // Ignore storage quota errors
  }
}

export async function listDocuments(): Promise<PdfDocumentMeta[]> {
  const db = await openDb();
  const tx = db.transaction(STORE_DOCS, 'readonly');
  const all = await idbRequest(tx.objectStore(STORE_DOCS).getAll());
  return (all as PdfDocumentMeta[]).sort((a, b) => b.lastOpenedAt - a.lastOpenedAt);
}

export async function saveDocument(meta: PdfDocumentMeta, bytes?: Uint8Array): Promise<void> {
  const db = await openDb();
  const tx = db.transaction([STORE_DOCS, STORE_BLOBS], 'readwrite');
  tx.objectStore(STORE_DOCS).put(meta);
  if (bytes) {
    // Store an independent copy for atomic safety
    const clone = new Uint8Array(bytes.byteLength);
    clone.set(bytes);
    tx.objectStore(STORE_BLOBS).put(clone, meta.id);
  }
  await new Promise<void>((resolve, reject) => {
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
}

export async function getDocumentBytes(id: string): Promise<Uint8Array | null> {
  const db = await openDb();
  const tx = db.transaction(STORE_BLOBS, 'readonly');
  const res = await idbRequest(tx.objectStore(STORE_BLOBS).get(id));
  if (!res) return null;
  if (res instanceof Uint8Array) return new Uint8Array(res);
  if (res instanceof ArrayBuffer) return new Uint8Array(res);
  return null;
}

export async function deleteDocumentById(id: string): Promise<void> {
  const db = await openDb();
  const tx = db.transaction([STORE_DOCS, STORE_BLOBS, STORE_RECOVERY], 'readwrite');
  tx.objectStore(STORE_DOCS).delete(id);
  tx.objectStore(STORE_BLOBS).delete(id);
  tx.objectStore(STORE_RECOVERY).delete(id);
  await new Promise<void>((resolve, reject) => {
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
}

export async function saveRecoveryDraft(docId: string, annotations: PdfAnnotation[]): Promise<void> {
  const db = await openDb();
  const tx = db.transaction(STORE_RECOVERY, 'readwrite');
  tx.objectStore(STORE_RECOVERY).put({ annotations, savedAt: Date.now() }, docId);
  await new Promise<void>((resolve) => {
    tx.oncomplete = () => resolve();
    tx.onerror = () => resolve();
  });
}

export async function loadRecoveryDraft(
  docId: string
): Promise<{ annotations: PdfAnnotation[]; savedAt: number } | null> {
  const db = await openDb();
  const tx = db.transaction(STORE_RECOVERY, 'readonly');
  const res = await idbRequest(tx.objectStore(STORE_RECOVERY).get(docId));
  return (res as { annotations: PdfAnnotation[]; savedAt: number }) ?? null;
}

export async function clearRecoveryDraft(docId: string): Promise<void> {
  const db = await openDb();
  const tx = db.transaction(STORE_RECOVERY, 'readwrite');
  tx.objectStore(STORE_RECOVERY).delete(docId);
}

export async function listSignatures(): Promise<SavedSignature[]> {
  const db = await openDb();
  const tx = db.transaction(STORE_SIGNATURES, 'readonly');
  const res = await idbRequest(tx.objectStore(STORE_SIGNATURES).getAll());
  return (res as SavedSignature[]).sort((a, b) => b.createdAt - a.createdAt);
}

export async function saveSignature(sig: SavedSignature): Promise<void> {
  const db = await openDb();
  const tx = db.transaction(STORE_SIGNATURES, 'readwrite');
  tx.objectStore(STORE_SIGNATURES).put(sig);
}

export async function deleteSignature(id: string): Promise<void> {
  const db = await openDb();
  const tx = db.transaction(STORE_SIGNATURES, 'readwrite');
  tx.objectStore(STORE_SIGNATURES).delete(id);
}

export async function listRecipes(): Promise<QuickRecipe[]> {
  const db = await openDb();
  const tx = db.transaction(STORE_RECIPES, 'readonly');
  const res = (await idbRequest(tx.objectStore(STORE_RECIPES).getAll())) as QuickRecipe[];
  if (res.length === 0) {
    for (const r of DEFAULT_RECIPES) {
      await saveRecipe(r);
    }
    return DEFAULT_RECIPES;
  }
  return res.sort((a, b) => b.createdAt - a.createdAt);
}

export async function saveRecipe(recipe: QuickRecipe): Promise<void> {
  const db = await openDb();
  const tx = db.transaction(STORE_RECIPES, 'readwrite');
  tx.objectStore(STORE_RECIPES).put(recipe);
}

export async function deleteRecipe(id: string): Promise<void> {
  const db = await openDb();
  const tx = db.transaction(STORE_RECIPES, 'readwrite');
  tx.objectStore(STORE_RECIPES).delete(id);
}

export function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}

export function formatRelativeDate(ts: number): string {
  const diff = Date.now() - ts;
  if (diff < 60_000) return 'Just now';
  if (diff < 3_600_000) return `${Math.floor(diff / 60_000)}m ago`;
  if (diff < 86_400_000) return `${Math.floor(diff / 3_600_000)}h ago`;
  return new Date(ts).toLocaleDateString(undefined, { month: 'short', day: 'numeric' });
}

export function downloadBlob(blob: Blob, filename: string): void {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1500);
}
