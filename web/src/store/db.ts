const DB_NAME = 'norte-financeiro-db';
const DB_VERSION = 1;
const STORE_STATE = 'app_state';
const STORE_SNAPSHOTS = 'safety_snapshots';
const STORE_SECURITY = 'security';
const STATE_KEY = 'current';
const PIN_KEY = 'pin_config';
const LS_FALLBACK_STATE = 'norte_financeiro_state_v1';
const LS_FALLBACK_SNAPSHOTS = 'norte_financeiro_snapshots_v1';
const LS_FALLBACK_PIN = 'norte_financeiro_pin_v1';
const MAX_SNAPSHOTS = 3;

export interface SafetySnapshot {
  id: string;
  createdAtIso: string;
  label: string;
  json: string;
}

export interface PinConfig {
  salt: string;
  hash: string;
  length: number;
}

function openDb(): Promise<IDBDatabase | null> {
  if (typeof indexedDB === 'undefined') return Promise.resolve(null);
  return new Promise((resolve) => {
    try {
      const req = indexedDB.open(DB_NAME, DB_VERSION);
      req.onupgradeneeded = () => {
        const db = req.result;
        if (!db.objectStoreNames.contains(STORE_STATE)) db.createObjectStore(STORE_STATE);
        if (!db.objectStoreNames.contains(STORE_SNAPSHOTS)) db.createObjectStore(STORE_SNAPSHOTS, { keyPath: 'id' });
        if (!db.objectStoreNames.contains(STORE_SECURITY)) db.createObjectStore(STORE_SECURITY);
      };
      req.onsuccess = () => resolve(req.result);
      req.onerror = () => resolve(null);
    } catch {
      resolve(null);
    }
  });
}

export async function loadPersistedStateJson(): Promise<string | null> {
  const db = await openDb();
  if (db) {
    const val = await new Promise<string | null>((resolve) => {
      try {
        const tx = db.transaction(STORE_STATE, 'readonly');
        const req = tx.objectStore(STORE_STATE).get(STATE_KEY);
        req.onsuccess = () => resolve(typeof req.result === 'string' ? req.result : null);
        req.onerror = () => resolve(null);
      } catch {
        resolve(null);
      }
    });
    if (val) return val;
  }
  try {
    return localStorage.getItem(LS_FALLBACK_STATE);
  } catch {
    return null;
  }
}

export async function savePersistedStateJson(json: string): Promise<boolean> {
  let saved = false;
  const db = await openDb();
  if (db) {
    saved = await new Promise<boolean>((resolve) => {
      try {
        const tx = db.transaction(STORE_STATE, 'readwrite');
        tx.objectStore(STORE_STATE).put(json, STATE_KEY);
        tx.oncomplete = () => resolve(true);
        tx.onerror = () => resolve(false);
      } catch {
        resolve(false);
      }
    });
  }
  try {
    localStorage.setItem(LS_FALLBACK_STATE, json);
    saved = true;
  } catch {
    // quota ou modo restrito
  }
  return saved;
}

export async function listSafetySnapshots(): Promise<SafetySnapshot[]> {
  const db = await openDb();
  if (db) {
    const items = await new Promise<SafetySnapshot[]>((resolve) => {
      try {
        const tx = db.transaction(STORE_SNAPSHOTS, 'readonly');
        const req = tx.objectStore(STORE_SNAPSHOTS).getAll();
        req.onsuccess = () => resolve(Array.isArray(req.result) ? req.result : []);
        req.onerror = () => resolve([]);
      } catch {
        resolve([]);
      }
    });
    if (items.length > 0) {
      return items.sort((a, b) => b.createdAtIso.localeCompare(a.createdAtIso));
    }
  }
  try {
    const raw = localStorage.getItem(LS_FALLBACK_SNAPSHOTS);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

export async function saveSafetySnapshot(json: string, label: string): Promise<void> {
  const snap: SafetySnapshot = {
    id: `snap-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
    createdAtIso: new Date().toISOString(),
    label,
    json,
  };
  const current = await listSafetySnapshots();
  const next = [snap, ...current].slice(0, MAX_SNAPSHOTS);

  const db = await openDb();
  if (db) {
    await new Promise<void>((resolve) => {
      try {
        const tx = db.transaction(STORE_SNAPSHOTS, 'readwrite');
        const store = tx.objectStore(STORE_SNAPSHOTS);
        store.clear();
        for (const item of next) store.put(item);
        tx.oncomplete = () => resolve();
        tx.onerror = () => resolve();
      } catch {
        resolve();
      }
    });
  }
  try {
    localStorage.setItem(LS_FALLBACK_SNAPSHOTS, JSON.stringify(next));
  } catch {
    // ignore
  }
}

export async function loadPinConfig(): Promise<PinConfig | null> {
  const db = await openDb();
  if (db) {
    const val = await new Promise<PinConfig | null>((resolve) => {
      try {
        const tx = db.transaction(STORE_SECURITY, 'readonly');
        const req = tx.objectStore(STORE_SECURITY).get(PIN_KEY);
        req.onsuccess = () => resolve(req.result ?? null);
        req.onerror = () => resolve(null);
      } catch {
        resolve(null);
      }
    });
    if (val && typeof val.hash === 'string' && typeof val.salt === 'string') return val;
  }
  try {
    const raw = localStorage.getItem(LS_FALLBACK_PIN);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as PinConfig;
    return parsed && typeof parsed.hash === 'string' ? parsed : null;
  } catch {
    return null;
  }
}

export async function savePinConfig(config: PinConfig | null): Promise<void> {
  const db = await openDb();
  if (db) {
    await new Promise<void>((resolve) => {
      try {
        const tx = db.transaction(STORE_SECURITY, 'readwrite');
        const store = tx.objectStore(STORE_SECURITY);
        if (config) store.put(config, PIN_KEY);
        else store.delete(PIN_KEY);
        tx.oncomplete = () => resolve();
        tx.onerror = () => resolve();
      } catch {
        resolve();
      }
    });
  }
  try {
    if (config) localStorage.setItem(LS_FALLBACK_PIN, JSON.stringify(config));
    else localStorage.removeItem(LS_FALLBACK_PIN);
  } catch {
    // ignore
  }
}

function fallbackHash(input: string): string {
  let h1 = 0xdeadbeef ^ input.length;
  let h2 = 0x41c6ce57 ^ input.length;
  for (let i = 0; i < input.length; i++) {
    const ch = input.charCodeAt(i);
    h1 = Math.imul(h1 ^ ch, 2654435761);
    h2 = Math.imul(h2 ^ ch, 1597334677);
  }
  h1 = Math.imul(h1 ^ (h1 >>> 16), 2246822507) ^ Math.imul(h2 ^ (h2 >>> 13), 3266489909);
  h2 = Math.imul(h2 ^ (h2 >>> 16), 2246822507) ^ Math.imul(h1 ^ (h1 >>> 13), 3266489909);
  return `fb-${(h2 >>> 0).toString(16).padStart(8, '0')}${(h1 >>> 0).toString(16).padStart(8, '0')}`;
}

export async function hashPin(pin: string, salt: string): Promise<string> {
  const raw = `${salt}:${pin}:norte-financeiro`;
  if (typeof crypto !== 'undefined' && crypto.subtle && typeof TextEncoder !== 'undefined') {
    const buf = new TextEncoder().encode(raw);
    const digest = await crypto.subtle.digest('SHA-256', buf);
    return Array.from(new Uint8Array(digest))
      .map((b) => b.toString(16).padStart(2, '0'))
      .join('');
  }
  return fallbackHash(raw);
}

export function generateSalt(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.getRandomValues === 'function') {
    const bytes = new Uint8Array(12);
    crypto.getRandomValues(bytes);
    return Array.from(bytes)
      .map((b) => b.toString(16).padStart(2, '0'))
      .join('');
  }
  return `${Date.now().toString(36)}-${Math.random().toString(36).slice(2)}`;
}
