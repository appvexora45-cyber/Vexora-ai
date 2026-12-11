const DEFAULT_BUCKET = "vexora-private-media";
const MAX_SIGNED_URL_SECONDS = 15 * 60;
const OFFLINE_DB = "vexora-private-media-offline";
const OFFLINE_STORE = "pending";
const OFFLINE_KEYS = "keys";

function openOfflineDb() {
  if (!globalThis.indexedDB) throw new Error("Offline media storage is unavailable in this browser.");
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(OFFLINE_DB, 2);
    request.onupgradeneeded = () => {
      const db = request.result;
      if (!db.objectStoreNames.contains(OFFLINE_STORE)) db.createObjectStore(OFFLINE_STORE, { keyPath: "objectPath" });
      if (!db.objectStoreNames.contains(OFFLINE_KEYS)) db.createObjectStore(OFFLINE_KEYS, { keyPath: "id" });
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error ?? new Error("Could not open offline media storage."));
  });
}

async function offlineEncryptionKey(db) {
  const existing = await new Promise((resolve, reject) => {
    const request = db.transaction(OFFLINE_KEYS, "readonly").objectStore(OFFLINE_KEYS).get("media-key");
    request.onsuccess = () => resolve(request.result?.key ?? null);
    request.onerror = () => reject(request.error ?? new Error("Could not read offline encryption key."));
  });
  if (existing) return existing;
  const key = await crypto.subtle.generateKey({ name: "AES-GCM", length: 256 }, false, ["encrypt", "decrypt"]);
  await new Promise((resolve, reject) => {
    const tx = db.transaction(OFFLINE_KEYS, "readwrite");
    tx.objectStore(OFFLINE_KEYS).put({ id: "media-key", key });
    tx.oncomplete = resolve;
    tx.onerror = () => reject(tx.error ?? new Error("Could not store offline encryption key."));
  });
  return key;
}

/** Store media encrypted at rest in origin-private IndexedDB until connectivity returns. */
export async function storeOfflineMedia(item) {
  if (!globalThis.crypto?.subtle) throw new Error("Secure offline media encryption is unavailable in this browser.");
  const db = await openOfflineDb();
  try {
    const key = await offlineEncryptionKey(db);
    const iv = crypto.getRandomValues(new Uint8Array(12));
    const plaintext = await item.blob.arrayBuffer();
    const ciphertext = await crypto.subtle.encrypt({ name: "AES-GCM", iv }, key, plaintext);
    await new Promise((resolve, reject) => {
      const tx = db.transaction(OFFLINE_STORE, "readwrite");
      tx.objectStore(OFFLINE_STORE).put({
        objectPath: item.objectPath, userId: item.userId, deviceId: item.deviceId,
        kind: item.kind, queuedAt: item.queuedAt, mimeType: item.blob.type,
        iv: Array.from(iv), ciphertext: Array.from(new Uint8Array(ciphertext))
      });
      tx.oncomplete = resolve;
      tx.onerror = () => reject(tx.error ?? new Error("Could not queue offline media."));
      tx.onabort = () => reject(tx.error ?? new Error("Offline media queue aborted."));
    });
  } finally { db.close(); }
}

export async function listOfflineMedia() {
  if (!globalThis.crypto?.subtle) throw new Error("Secure offline media decryption is unavailable in this browser.");
  const db = await openOfflineDb();
  try {
    const records = await new Promise((resolve, reject) => {
      const request = db.transaction(OFFLINE_STORE, "readonly").objectStore(OFFLINE_STORE).getAll();
      request.onsuccess = () => resolve(request.result);
      request.onerror = () => reject(request.error ?? new Error("Could not read offline media queue."));
    });
    if (!records.length) return [];
    const key = await offlineEncryptionKey(db);
    return await Promise.all(records.map(async record => {
      const plaintext = await crypto.subtle.decrypt(
        { name: "AES-GCM", iv: new Uint8Array(record.iv) }, key, new Uint8Array(record.ciphertext)
      );
      return {
        objectPath: record.objectPath, userId: record.userId, deviceId: record.deviceId,
        kind: record.kind, queuedAt: record.queuedAt,
        blob: new Blob([plaintext], { type: record.mimeType })
      };
    }));
  } finally { db.close(); }
}

export async function removeOfflineMedia(objectPath) {
  const db = await openOfflineDb();
  try {
    await new Promise((resolve, reject) => {
      const tx = db.transaction(OFFLINE_STORE, "readwrite");
      tx.objectStore(OFFLINE_STORE).delete(objectPath);
      tx.oncomplete = resolve;
      tx.onerror = () => reject(tx.error ?? new Error("Could not remove queued media."));
    });
  } finally { db.close(); }
}

function safeSegment(value, label) {
  const text = String(value ?? "");
  if (!/^[a-zA-Z0-9_-]{1,128}$/.test(text)) throw new TypeError(`Invalid ${label}.`);
  return text;
}
function validatedObjectPath(objectPath, userId) {
  const parts = String(objectPath ?? "").split("/");
  if (parts.length !== 3 || parts.some(part => !/^[a-zA-Z0-9_.-]{1,128}$/.test(part) || part === "." || part === "..") ||
      parts[0] !== userId || !/^[a-zA-Z0-9_-]{1,128}$/.test(parts[1])) {
    throw new Error("Media object does not belong to the signed-in user or has an invalid path.");
  }
  return parts.join("/");
}
function extensionFor(type) {
  const known = new Map([["image/jpeg","jpg"],["image/png","png"],["image/webp","webp"],["audio/webm","webm"],["audio/mp4","m4a"],["audio/mpeg","mp3"],["video/mp4","mp4"],["video/webm","webm"]]);
  const extension = known.get(type);
  if (!extension) throw new TypeError("Unsupported private media type.");
  return extension;
}
function isNetworkFailure(error) {
  return error instanceof TypeError || error?.name === "NetworkError" || error?.name === "AbortError";
}
function secureBase(url) {
  const base = String(url ?? "").replace(/\/$/, "");
  if (!/^https:\/\//i.test(base)) throw new TypeError("Secure Supabase configuration is required.");
  return base;
}

/**
 * Upload bytes using the signed-in user's JWT. RLS checks user ownership and
 * that the second path segment is an active registered device.
 */
export async function uploadPrivateMedia({
  url, publishableKey, auth, deviceId, blob, kind = "media",
  fetchImpl = globalThis.fetch, bucket = DEFAULT_BUCKET, expiresIn = 300,
  offlineStore = storeOfflineMedia, cryptoImpl = globalThis.crypto
} = {}) {
  const session = await auth?.getSession?.();
  const userId = safeSegment(session?.user?.id, "user id");
  const device = safeSegment(deviceId, "device id");
  if (!(blob instanceof Blob) || blob.size < 1 || blob.size > 100 * 1024 * 1024) throw new TypeError("Media must be a non-empty file up to 100 MB.");
  if (!["image","voice","video","media"].includes(kind)) throw new TypeError("Unsupported media kind.");
  const extension = extensionFor(blob.type);
  const objectPath = `${userId}/${device}/${cryptoImpl.randomUUID()}.${extension}`;
  const base = secureBase(url);
  if (!publishableKey) throw new TypeError("Supabase publishable key is required.");
  const token = await auth.getAccessToken();
  if (!token) throw new Error("Sign in to upload private media.");
  const headers = { apikey: publishableKey, Authorization: `Bearer ${token}`, "x-vexora-device-id": device };
  let uploaded;
  try {
    uploaded = await fetchImpl(`${base}/storage/v1/object/${bucket}/${objectPath}`, {
      method: "POST", headers: { ...headers, "Content-Type": blob.type, "x-upsert": "false" }, body: blob
    });
  } catch (error) {
    if (!isNetworkFailure(error)) throw error;
    await offlineStore({ objectPath, blob, kind, queuedAt: new Date().toISOString(), userId, deviceId: device });
    return { stored: false, queued: true, objectPath, kind, size: blob.size, mimeType: blob.type };
  }
  if (!uploaded.ok) throw new Error(`Private media upload failed (${uploaded.status}).`);
  const signed = await createPrivateMediaUrl({ url: base, publishableKey, auth, objectPath, deviceId: device, fetchImpl, bucket, expiresIn });
  return { stored: true, bucket, objectPath, signedUrl: signed.signedUrl, expiresAt: signed.expiresAt, kind, size: blob.size, mimeType: blob.type };
}

export async function createPrivateMediaUrl({
  url, publishableKey, auth, objectPath, deviceId, fetchImpl = globalThis.fetch,
  bucket = DEFAULT_BUCKET, expiresIn = 300
} = {}) {
  const session = await auth?.getSession?.();
  const userId = safeSegment(session?.user?.id, "user id");
  const path = validatedObjectPath(objectPath, userId);
  const device = safeSegment(deviceId, "device id");
  const token = await auth.getAccessToken();
  if (!token) throw new Error("Sign in to access private media.");
  const base = secureBase(url);
  if (!publishableKey) throw new TypeError("Supabase publishable key is required.");
  const ttl = Math.max(60, Math.min(Number(expiresIn) || 300, MAX_SIGNED_URL_SECONDS));
  const response = await fetchImpl(`${base}/storage/v1/object/sign/${bucket}/${path}`, {
    method: "POST",
    headers: { apikey: publishableKey, Authorization: `Bearer ${token}`, "Content-Type": "application/json", "x-vexora-device-id": device },
    body: JSON.stringify({ expiresIn: ttl })
  });
  if (!response.ok) throw new Error(`Private media URL refresh failed (${response.status}).`);
  const result = await response.json();
  const rawUrl = result.signedURL ?? result.signedUrl;
  if (typeof rawUrl !== "string" || !rawUrl) throw new Error("Storage did not return a signed URL.");
  const resolved = new URL(rawUrl, base);
  if (resolved.origin !== new URL(base).origin) throw new Error("Storage returned an unexpected signed URL origin.");
  return { signedUrl: resolved.href, expiresAt: new Date(Date.now() + ttl * 1000).toISOString() };
}

/** Downloads bytes only after refreshing a short-lived URL under the current user JWT. */
export async function downloadPrivateMedia(options = {}) {
  const signed = await createPrivateMediaUrl(options);
  const response = await (options.fetchImpl ?? globalThis.fetch)(signed.signedUrl, { method: "GET" });
  if (!response.ok) throw new Error(`Private media download failed (${response.status}).`);
  const blob = await response.blob();
  if (!blob.size || blob.size > 100 * 1024 * 1024) throw new Error("Downloaded media is empty or exceeds the 100 MB limit.");
  return { blob, mimeType: blob.type || "application/octet-stream", expiresAt: signed.expiresAt };
}

/** Retry this browser's queued blobs after reconnect; foreign owner/device items are discarded. */
export async function flushOfflineMedia(options = {}) {
  const session = await options.auth?.getSession?.();
  const userId = String(session?.user?.id ?? "");
  const device = String(options.deviceId ?? "");
  if (!userId || !device) throw new Error("Sign in and register this device before syncing offline media.");
  const queued = await (options.listOfflineMedia ?? listOfflineMedia)();
  const removeQueued = options.removeOfflineMedia ?? removeOfflineMedia;
  let uploaded = 0;
  for (const item of queued) {
    // Keep other accounts' or devices' encrypted items until their owner reconnects.
    if (item.userId !== userId || item.deviceId !== device) continue;
    const result = await uploadPrivateMedia({ ...options, blob: item.blob, kind: item.kind, offlineStore: async () => {} });
    if (result.stored) {
      if (options.continuityClient) await options.continuityClient.sendPrivateMediaDrop(item.kind, result.objectPath, item.blob.type);
      await removeQueued(item.objectPath);
      uploaded++;
    }
  }
  return uploaded;
}
