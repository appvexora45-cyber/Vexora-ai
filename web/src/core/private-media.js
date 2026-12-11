const DEFAULT_BUCKET = "vexora-private-media";
const MAX_SIGNED_URL_SECONDS = 15 * 60;
const OFFLINE_DB = "vexora-private-media-offline";
const OFFLINE_STORE = "pending";

function openOfflineDb() {
  if (!globalThis.indexedDB) throw new Error("Offline media storage is unavailable in this browser.");
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(OFFLINE_DB, 1);
    request.onupgradeneeded = () => request.result.createObjectStore(OFFLINE_STORE, { keyPath: "objectPath" });
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error ?? new Error("Could not open offline media storage."));
  });
}

export async function storeOfflineMedia(item) {
  const db = await openOfflineDb();
  try {
    await new Promise((resolve, reject) => {
      const tx = db.transaction(OFFLINE_STORE, "readwrite");
      tx.objectStore(OFFLINE_STORE).put(item);
      tx.oncomplete = resolve;
      tx.onerror = () => reject(tx.error ?? new Error("Could not queue offline media."));
      tx.onabort = () => reject(tx.error ?? new Error("Offline media queue aborted."));
    });
  } finally { db.close(); }
}

export async function listOfflineMedia() {
  const db = await openOfflineDb();
  try {
    return await new Promise((resolve, reject) => {
      const request = db.transaction(OFFLINE_STORE, "readonly").objectStore(OFFLINE_STORE).getAll();
      request.onsuccess = () => resolve(request.result);
      request.onerror = () => reject(request.error ?? new Error("Could not read offline media queue."));
    });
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
function extensionFor(type) {
  const known = new Map([["image/jpeg","jpg"],["image/png","png"],["image/webp","webp"],["audio/webm","webm"],["audio/mp4","m4a"],["audio/mpeg","mp3"],["video/mp4","mp4"],["video/webm","webm"]]);
  const extension = known.get(type);
  if (!extension) throw new TypeError("Unsupported private media type.");
  return extension;
}
function isNetworkFailure(error) {
  return error instanceof TypeError || error?.name === "NetworkError" || error?.name === "AbortError";
}

/**
 * Uploads bytes to a private bucket using the caller's JWT. RLS must enforce
 * the first path segment as auth.uid(). Signed URLs are short-lived and never
 * persisted in continuity records; persist only the opaque object path.
 */
export async function uploadPrivateMedia({
  url, publishableKey, auth, deviceId, blob, kind = "media",
  fetchImpl = globalThis.fetch, bucket = DEFAULT_BUCKET, expiresIn = 300,
  offlineStore = storeOfflineMedia,
  cryptoImpl = globalThis.crypto
} = {}) {
  const session = await auth?.getSession?.();
  const userId = safeSegment(session?.user?.id, "user id");
  const device = safeSegment(deviceId, "device id");
  if (!(blob instanceof Blob) || blob.size < 1 || blob.size > 100 * 1024 * 1024) throw new TypeError("Media must be a non-empty file up to 100 MB.");
  if (!["image","voice","video","media"].includes(kind)) throw new TypeError("Unsupported media kind.");
  const extension = extensionFor(blob.type);
  const objectPath = `${userId}/${device}/${cryptoImpl.randomUUID()}.${extension}`;
  const base = String(url ?? "").replace(/\/$/, "");
  if (!/^https:\/\//i.test(base) || !publishableKey) throw new TypeError("Secure Supabase configuration is required.");
  const token = await auth.getAccessToken();
  if (!token) throw new Error("Sign in to upload private media.");
  const headers = { apikey: publishableKey, Authorization: `Bearer ${token}` };
  try {
    const uploaded = await fetchImpl(`${base}/storage/v1/object/${bucket}/${objectPath}`, {
      method: "POST", headers: { ...headers, "Content-Type": blob.type, "x-upsert": "false" }, body: blob
    });
    if (!uploaded.ok) throw new Error(`Private media upload failed (${uploaded.status}).`);
    const signed = await createPrivateMediaUrl({ url: base, publishableKey, auth, objectPath, fetchImpl, bucket, expiresIn });
    return { stored: true, bucket, objectPath, signedUrl: signed.signedUrl, expiresAt: signed.expiresAt, kind, size: blob.size, mimeType: blob.type };
  } catch (error) {
    if (!isNetworkFailure(error)) throw error;
    await offlineStore({ objectPath, blob, kind, queuedAt: new Date().toISOString(), userId, deviceId: device });
    return { stored: false, queued: true, objectPath, kind, size: blob.size, mimeType: blob.type };
  }
}

export async function createPrivateMediaUrl({
  url, publishableKey, auth, objectPath, fetchImpl = globalThis.fetch,
  bucket = DEFAULT_BUCKET, expiresIn = 300
} = {}) {
  const session = await auth?.getSession?.();
  const userId = safeSegment(session?.user?.id, "user id");
  const path = String(objectPath ?? "");
  if (!path.startsWith(userId + "/") || path.split("/").length !== 3 || path.includes("..")) throw new Error("Media object does not belong to the signed-in user.");
  const ttl = Math.max(60, Math.min(Number(expiresIn) || 300, MAX_SIGNED_URL_SECONDS));
  const token = await auth.getAccessToken();
  if (!token) throw new Error("Sign in to access private media.");
  const base = String(url ?? "").replace(/\/$/, "");
  const response = await fetchImpl(`${base}/storage/v1/object/sign/${bucket}/${path}`, {
    method: "POST",
    headers: { apikey: publishableKey, Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
    body: JSON.stringify({ expiresIn: ttl })
  });
  if (!response.ok) throw new Error(`Private media URL refresh failed (${response.status}).`);
  const result = await response.json();
  const signedUrl = result.signedURL ?? result.signedUrl;
  if (typeof signedUrl !== "string" || !signedUrl) throw new Error("Storage did not return a signed URL.");
  return { signedUrl: signedUrl.startsWith("http") ? signedUrl : base + signedUrl, expiresAt: new Date(Date.now() + ttl * 1000).toISOString() };
}

/** Retry this browser's queued blobs after reconnect; foreign owner/device items are discarded. */
export async function flushOfflineMedia(options = {}) {
  const session = await options.auth?.getSession?.();
  const userId = String(session?.user?.id ?? "");
  const device = String(options.deviceId ?? "");
  if (!userId || !device) throw new Error("Sign in and register this device before syncing offline media.");
  const queued = await listOfflineMedia();
  let uploaded = 0;
  for (const item of queued) {
    if (item.userId !== userId || item.deviceId !== device) {
      await removeOfflineMedia(item.objectPath);
      continue;
    }
    const result = await uploadPrivateMedia({ ...options, blob: item.blob, kind: item.kind, offlineStore: async () => {} });
    if (result.stored) {
      await removeOfflineMedia(item.objectPath);
      uploaded++;
    }
  }
  return uploaded;
}
