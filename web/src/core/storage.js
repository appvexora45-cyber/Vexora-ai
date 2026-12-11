const DB_NAME = "vexora-universal";
const STORE = "records";
const FALLBACK_KEY = "vexora.records.v1";
const SENSITIVE_VALUE = /(?:password|passcode|secret key|api key|otp|cvv|cvc)\s*[:=]\s*\S+|\b\d{12,19}\b/i;

export function mergeRecords(local = [], remote = []) {
  const byId = new Map();
  for (const record of [...local, ...remote]) {
    if (!record?.id) continue;
    const previous = byId.get(record.id);
    if (!previous || Number(record.updatedAt) >= Number(previous.updatedAt)) byId.set(record.id, record);
  }
  return [...byId.values()].sort((a, b) => Number(b.updatedAt) - Number(a.updatedAt));
}

export class BrowserMemoryStore {
  constructor(env = globalThis) { this.env = env; this.dbPromise = null; this.ownerId = null; }
  setOwner(userId) { this.ownerId = userId ? String(userId) : null; }
  async open() {
    if (!this.env.indexedDB) return null;
    if (!this.dbPromise) this.dbPromise = new Promise((resolve, reject) => {
      const request = this.env.indexedDB.open(DB_NAME, 1);
      request.onupgradeneeded = () => {
        const db = request.result;
        if (!db.objectStoreNames.contains(STORE)) db.createObjectStore(STORE, { keyPath: "id" });
      };
      request.onsuccess = () => resolve(request.result);
      request.onerror = () => reject(request.error);
    }).catch(() => null);
    return this.dbPromise;
  }
  readFallback() {
    try { return JSON.parse(this.env.localStorage?.getItem(FALLBACK_KEY) ?? "[]"); }
    catch { return []; }
  }
  writeFallback(records) {
    try { this.env.localStorage?.setItem(FALLBACK_KEY, JSON.stringify(records)); return true; }
    catch { return false; }
  }
  async list() {
    const db = await this.open();
    const records = !db ? this.readFallback() : await new Promise(resolve => {
      const request = db.transaction(STORE, "readonly").objectStore(STORE).getAll();
      request.onsuccess = () => resolve(request.result ?? []);
      request.onerror = () => resolve(this.readFallback());
    });
    return records.filter(item => (item.ownerId ?? null) === this.ownerId);
  }
  async put(record) {
    const safe = { ...record, ownerId: this.ownerId, updatedAt: Number(record.updatedAt) || Date.now() };
    const db = await this.open();
    if (!db) {
      const all = mergeRecords(this.readFallback(), [safe]);
      return this.writeFallback(all);
    }
    return new Promise(resolve => {
      const request = db.transaction(STORE, "readwrite").objectStore(STORE).put(safe);
      request.onsuccess = () => resolve(true);
      request.onerror = () => resolve(false);
    });
  }
  async saveNote(text) {
    const content = String(text ?? "").trim();
    if (!content || content.length > 4000 || SENSITIVE_VALUE.test(content)) return false;
    const id = this.env.crypto?.randomUUID?.() ?? `note-${Date.now()}-${Math.random().toString(16).slice(2)}`;
    return this.put({ id, kind: "note", content, updatedAt: Date.now(), deletedAt: null, synced: false });
  }
  async notes() {
    return (await this.list()).filter(item => item.kind === "note" && !item.deletedAt);
  }
  async saveMessage(role, content) {
    const clean = String(content ?? "").trim();
    if (!clean || clean.length > 12000 || SENSITIVE_VALUE.test(clean) || !["user", "assistant"].includes(role)) return false;
    const id = this.env.crypto?.randomUUID?.() ?? `message-${Date.now()}-${Math.random().toString(16).slice(2)}`;
    return this.put({ id, kind: "message", role, content: clean, created_at: new Date().toISOString(), updatedAt: Date.now(), deletedAt: null, synced: false });
  }
  async messages(limit = 300) {
    return (await this.list()).filter(item => item.kind === "message" && !item.deletedAt)
      .sort((a, b) => Number(a.updatedAt) - Number(b.updatedAt)).slice(-limit);
  }
  async saveMedia(url, kind = "media") {
    const clean = String(url ?? "").trim();
    if (!/^https:\/\//i.test(clean) || clean.length > 2048 || !["image", "voice", "video", "media"].includes(kind)) return false;
    const id = this.env.crypto?.randomUUID?.() ?? `media-${Date.now()}-${Math.random().toString(16).slice(2)}`;
    return this.put({
      id, kind: "media", mediaKind: kind, url: clean,
      created_at: new Date().toISOString(), updatedAt: Date.now(),
      deletedAt: null, synced: false
    });
  }
  async mediaHistory(limit = 50) {
    return (await this.list()).filter(item => item.kind === "media" && !item.deletedAt)
      .sort((a, b) => Number(a.updatedAt) - Number(b.updatedAt)).slice(-limit);
  }
  async savePreference(key, value) {
    if (!["mood", "language", "voice"].includes(key)) return false;
    const clean = String(value ?? "").trim();
    if (!clean || clean.length > 100) return false;
    return this.put({ id: `preference-${this.ownerId ?? "local"}-${key}`, kind: "preference", key, value: clean, updatedAt: Date.now(), deletedAt: null, synced: false });
  }
  async preferences() {
    const records = (await this.list()).filter(item => item.kind === "preference" && !item.deletedAt);
    return Object.fromEntries(records.map(item => [item.key, item.value]));
  }
}

export class MemorySyncAdapter {
  async pushChanges(_records) { throw new Error("Implement pushChanges in an authenticated sync provider."); }
  async pullChanges(_since) { throw new Error("Implement pullChanges in an authenticated sync provider."); }
}

export async function syncStore(store, adapter, since = 0) {
  if (!adapter || typeof adapter.pushChanges !== "function" || typeof adapter.pullChanges !== "function") {
    throw new TypeError("A valid authenticated sync adapter is required.");
  }
  // Bind this synchronization to the account that started it. A sign-out or
  // account switch during any asynchronous operation must abort before local
  // records can be persisted under the next owner.
  const ownerAtStart = store.ownerId;
  const assertOwnerUnchanged = () => {
    if (store.ownerId !== ownerAtStart) {
      throw new Error("Memory owner changed during sync. Sign in again and retry.");
    }
  };

  const local = await store.list();
  assertOwnerUnchanged();
  const remote = await adapter.pullChanges(since);
  assertOwnerUnchanged();
  const merged = mergeRecords(local, remote);
  const pending = merged.filter(item => !item.synced);

  if (pending.length > 0) {
    const accepted = await adapter.pushChanges(pending);
    assertOwnerUnchanged();
    if (accepted === false) throw new Error("Remote memory sync was not accepted; local records remain unsynced.");
  }

  const persisted = [];
  for (const record of merged) {
    assertOwnerUnchanged();
    const saved = await store.put({ ...record, synced: true });
    assertOwnerUnchanged();
    if (!saved) throw new Error("Local memory sync state could not be saved; retry synchronization.");
    persisted.push({ ...record, synced: true });
  }
  return persisted;
}
