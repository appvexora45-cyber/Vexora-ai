const ALLOWED_DROP_KINDS = new Set(["note", "command", "link", "image", "voice", "video", "media"]);
const ALLOWED_REMOTE_ACTIONS = new Set(["open_app", "read_screen", "tap_text", "type_text", "navigate_back", "scroll_forward"]);
const OFFLINE_QUEUE_KEY = "vexora.continuity.offline.v1";
const SENSITIVE_CONTENT = /(?:password|passcode|secret(?: key)?|api key|otp|cvv|cvc)\s*[:=]\s*\S+|\b\d{12,19}\b/i;

function cleanText(value, max = 4000) {
  const text = String(value ?? "").trim();
  if (!text || text.length > max) throw new TypeError("Drop content is empty or too large.");
  if (SENSITIVE_CONTENT.test(text)) throw new TypeError("Sensitive credentials cannot be sent through Drop.");
  return text;
}
export function safePayload(kind, value) {
  if (!ALLOWED_DROP_KINDS.has(kind)) throw new TypeError("Unsupported handoff type.");
  if (kind === "link" || ["image", "voice", "video", "media"].includes(kind)) {
    const url = new URL(cleanText(value, 2048));
    if (url.protocol !== "https:") throw new TypeError("Handoff media must use an HTTPS URL.");
    return { url: url.href };
  }
  return { text: cleanText(value, kind === "command" ? 2000 : 4000) };
}
async function sha256Hex(value, cryptoImpl = globalThis.crypto) {
  const digest = await cryptoImpl.subtle.digest("SHA-256", new TextEncoder().encode(value));
  return [...new Uint8Array(digest)].map(byte => byte.toString(16).padStart(2, "0")).join("");
}
export function makeCode(cryptoImpl = globalThis.crypto) {
  const alphabet = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";
  let code = "";
  while (code.length < 10) {
    const bytes = new Uint8Array(16);
    cryptoImpl.getRandomValues(bytes);
    for (const value of bytes) {
      if (value < 252) code += alphabet[value % 36];
      if (code.length === 10) break;
    }
  }
  return code;
}
export function randomId(cryptoImpl = globalThis.crypto) {
  if (typeof cryptoImpl.randomUUID === "function") return cryptoImpl.randomUUID();
  const bytes = new Uint8Array(16); cryptoImpl.getRandomValues(bytes);
  return [...bytes].map(value => value.toString(16).padStart(2, "0")).join("");
}
export function deviceId(storage, cryptoImpl = globalThis.crypto) {
  let id = storage?.getItem("vexora.continuity.device.v1");
  if (!id) {
    const bytes = new Uint8Array(16);
    cryptoImpl.getRandomValues(bytes);
    id = [...bytes].map(value => value.toString(16).padStart(2, "0")).join("");
    storage?.setItem("vexora.continuity.device.v1", id);
  }
  return id;
}

export class ContinuityClient {
  constructor({ url, publishableKey, auth, storage = globalThis.localStorage, fetchImpl = globalThis.fetch, cryptoImpl = globalThis.crypto, deviceLabel = globalThis.navigator?.userAgent ?? "VEXORA device", platform = "web" } = {}) {
    if (!/^https:\/\//i.test(String(url ?? ""))) throw new TypeError("Supabase URL must use HTTPS.");
    if (!publishableKey || !auth) throw new TypeError("Authenticated Supabase configuration is required.");
    this.url = url.replace(/\/$/, "");
    this.key = publishableKey;
    this.auth = auth;
    this.storage = storage;
    this.fetchImpl = fetchImpl;
    this.crypto = cryptoImpl;
    this.id = deviceId(storage, cryptoImpl);
    this.label = String(deviceLabel).slice(0, 80);
    this.platform = ["android", "ios", "web", "desktop"].includes(platform) ? platform : "unknown";
  }
  async headers(extra = {}) {
    const token = await this.auth.getAccessToken();
    if (!token) throw new Error("Sign in to use VEXORA device continuity.");
    return { apikey: this.key, Authorization: "Bearer " + token, "Content-Type": "application/json", "x-vexora-device-id": this.id, ...extra };
  }
  async request(table, query = "", options = {}) {
    const response = await this.fetchImpl(this.url + "/rest/v1/" + table + query, {
      ...options, headers: await this.headers(options.headers)
    });
    const body = await response.text();
    if (!response.ok) throw new Error("Continuity request failed (" + response.status + ").");
    return body ? JSON.parse(body) : [];
  }
  async register() {
    const session = await this.auth.getSession();
    if (!session?.user?.id) throw new Error("Sign in before registering this device.");
    const rows = await this.request("continuity_devices", "?on_conflict=user_id,device_id", {
      method: "POST",
      headers: { Prefer: "resolution=merge-duplicates,return=representation" },
      body: JSON.stringify([{ user_id: session.user.id, device_id: this.id, label: this.label, platform: this.platform, last_seen_at: new Date().toISOString() }])
    });
    const registered = rows[0] ?? { device_id: this.id };
    if (registered.revoked_at) throw new Error("This device was revoked. Pair it again from an active device.");
    return registered;
  }
  async devices() {
    await this.register();
    return this.request("continuity_devices", "?select=device_id,label,platform,last_seen_at,revoked_at&revoked_at=is.null&device_id=neq." + encodeURIComponent(this.id) + "&order=last_seen_at.desc");
  }
  async createPairingCode() {
    await this.register();
    const code = makeCode(this.crypto);
    const session = await this.auth.getSession();
    const expiresAt = new Date(Date.now() + 5 * 60_000).toISOString();
    await this.request("continuity_pairing_sessions", "", {
      method: "POST", headers: { Prefer: "return=minimal" },
      body: JSON.stringify({ user_id: session.user.id, source_device_id: this.id, code_hash: await sha256Hex(code, this.crypto), expires_at: expiresAt })
    });
    return { code, expiresAt };
  }
  async pairWithCode(rawCode) {
    await this.register();
    const code = cleanText(rawCode, 12).replace(/\s+/g, "").toUpperCase();
    if (!/^[A-Z0-9]{10}$/.test(code)) throw new TypeError("Enter the 10-character pairing code.");
    const hash = await sha256Hex(code, this.crypto);
    const matches = await this.request("continuity_pairing_sessions", "?select=id,user_id,source_device_id,expires_at,consumed_at&code_hash=eq." + hash + "&limit=1");
    const invite = matches[0];
    if (!invite || invite.consumed_at || Date.parse(invite.expires_at) <= Date.now()) throw new Error("Pairing code is invalid, expired, or already used.");
    const session = await this.auth.getSession();
    if (invite.user_id !== session?.user?.id) throw new Error("Both devices must be signed into the same VEXORA account.");
    const consumed = await this.request("continuity_pairing_sessions", "?id=eq." + invite.id + "&consumed_at=is.null&select=id", {
      method: "PATCH", headers: { Prefer: "return=representation" },
      body: JSON.stringify({ consumed_at: new Date().toISOString(), paired_device_id: this.id })
    });
    if (consumed.length !== 1) throw new Error("Pairing code was already used. Create a new code.");
    await this.request("continuity_devices", "?device_id=eq." + invite.source_device_id, {
      method: "PATCH", headers: { Prefer: "return=minimal" },
      body: JSON.stringify({ last_seen_at: new Date().toISOString() })
    });
    return { paired: true, sourceDeviceId: invite.source_device_id };
  }
  readOfflineQueue() {
    try { return JSON.parse(this.storage?.getItem(OFFLINE_QUEUE_KEY) ?? "[]"); }
    catch { return []; }
  }
  writeOfflineQueue(items) {
    this.storage?.setItem(OFFLINE_QUEUE_KEY, JSON.stringify(items.slice(-50)));
  }
  async sendPrivateMediaDrop(kind, objectPath, mimeType, targetDeviceId = null) {
    if (!["image", "voice", "video"].includes(kind)) throw new TypeError("Unsupported private media type.");
    const session = await this.auth.getSession();
    if (!session?.user?.id) throw new Error("Sign in before sending private media.");
    const parts = String(objectPath ?? "").split("/");
    if (parts.length !== 3 || parts[0] !== session.user.id || parts[1] !== this.id || !/^[A-Za-z0-9_.-]{1,128}$/.test(parts[2])) {
      throw new Error("Private media path does not belong to this signed-in device.");
    }
    if (!/^(image\\/(jpeg|png|webp)|audio\\/(webm|mp4|mpeg)|video\\/(mp4|webm))$/.test(String(mimeType ?? ""))) {
      throw new TypeError("Unsupported private media MIME type.");
    }
    const item = { id: randomId(this.crypto), user_id: session.user.id, source_device_id: this.id,
      target_device_id: targetDeviceId, kind, payload: { object_path: objectPath, mime_type: mimeType }, queued_at: new Date().toISOString() };
    if (globalThis.navigator?.onLine === false) {
      const queue = this.readOfflineQueue(); queue.push(item); this.writeOfflineQueue(queue); return { queued: true };
    }
    try {
      await this.register();
      const rows = await this.request("continuity_drop_items", "?on_conflict=id", {
        method: "POST", headers: { Prefer: "resolution=ignore-duplicates,return=representation" }, body: JSON.stringify([item])
      });
      return rows[0];
    } catch (error) {
      if (!(error instanceof TypeError) && !/\\((?:5|429)\\d{2}\\)/.test(error.message)) throw error;
      const queue = this.readOfflineQueue(); queue.push(item); this.writeOfflineQueue(queue); return { queued: true };
    }
  }
  async sendDrop(kind, value, targetDeviceId = null) {
    const payload = safePayload(kind, value);
    const session = await this.auth.getSession();
    if (!session?.user?.id) throw new Error("Sign in before sending a Drop.");
    const dropId = randomId(this.crypto);
    if (globalThis.navigator?.onLine === false) {
      const queued = this.readOfflineQueue();
      queued.push({ id: dropId, user_id: session.user.id, source_device_id: this.id, target_device_id: targetDeviceId, kind, payload, queued_at: new Date().toISOString() });
      this.writeOfflineQueue(queued);
      return { queued: true };
    }
    try {
      await this.register();
      const rows = await this.request("continuity_drop_items", "?on_conflict=id", {
        method: "POST", headers: { Prefer: "resolution=ignore-duplicates,return=representation" },
        body: JSON.stringify([{ id: dropId, user_id: session.user.id, source_device_id: this.id, target_device_id: targetDeviceId, kind, payload }])
      });
      return rows[0];
    } catch (error) {
      if (!(error instanceof TypeError) && !/\((?:5|429)\d{2}\)/.test(error.message)) throw error;
      const queued = this.readOfflineQueue();
      queued.push({ id: dropId, user_id: session.user.id, source_device_id: this.id, target_device_id: targetDeviceId, kind, payload, queued_at: new Date().toISOString() });
      this.writeOfflineQueue(queued);
      return { queued: true };
    }
  }
  async flushOfflineQueue() {
    const queued = this.readOfflineQueue();
    if (!queued.length) return 0;
    const session = await this.auth.getSession();
    if (!session?.user?.id) return 0;
    await this.register();
    let sent = 0;
    while (queued.length) {
      const item = queued[0];
      if (item.user_id !== session.user.id || item.source_device_id !== this.id) {
        queued.shift();
        this.writeOfflineQueue(queued);
        continue;
      }
      await this.request("continuity_drop_items", "?on_conflict=id", {
        method: "POST", headers: { Prefer: "resolution=ignore-duplicates,return=minimal" },
        body: JSON.stringify([{ id: item.id, user_id: item.user_id, source_device_id: this.id, target_device_id: item.target_device_id, kind: item.kind, payload: item.payload }])
      });
      queued.shift();
      sent++;
      this.writeOfflineQueue(queued);
    }
    return sent;
  }
  async inbox() {
    await this.register();
    return this.request("continuity_drop_items", "?select=id,source_device_id,kind,payload,created_at,expires_at&deleted_at=is.null&delivered_at=is.null&expires_at=gt." + encodeURIComponent(new Date().toISOString()) + "&or=(target_device_id.is.null,target_device_id.eq." + this.id + ")&source_device_id=neq." + this.id + "&order=created_at.desc&limit=50");
  }
  async markDelivered(id) {
    return this.request("continuity_drop_items", "?id=eq." + encodeURIComponent(id), {
      method: "PATCH", headers: { Prefer: "return=minimal" },
      body: JSON.stringify({ delivered_at: new Date().toISOString() })
    });
  }
  async syncSessionState({ activeChatId = null, mood = "jarvis", messages = [], mediaHistory = [] } = {}) {
    await this.register();
    const session = await this.auth.getSession();
    const localMessages = messages.filter(item =>
      item && typeof item.id === "string" && ["user", "assistant"].includes(item.role) &&
      typeof item.content === "string" && item.content.length > 0 && item.content.length <= 12000 &&
      !SENSITIVE_CONTENT.test(item.content)
    ).slice(-50).map(item => ({
      id: item.id, role: item.role, content: item.content,
      created_at: item.created_at ?? new Date(Number(item.updatedAt) || Date.now()).toISOString()
    }));
    const remoteRows = await this.request("continuity_session_snapshots",
      "?select=active_chat_id,mood,messages,media_history,updated_at&user_id=eq." + encodeURIComponent(session.user.id) + "&limit=1");
    const remote = remoteRows[0] ?? null;
    const byId = new Map();
    for (const item of [...(remote?.messages ?? []), ...localMessages]) {
      if (item?.id) byId.set(item.id, item);
    }
    const mergedMessages = [...byId.values()]
      .sort((a, b) => Date.parse(a.created_at) - Date.parse(b.created_at)).slice(-50);
    const localMedia = mediaHistory.filter(item => item?.id && /^https:\/\//i.test(item.url ?? ""))
      .slice(-50).map(item => ({ id: item.id, url: item.url, kind: item.mediaKind ?? item.kind ?? "media", created_at: item.created_at ?? new Date().toISOString() }));
    const mediaById = new Map();
    for (const item of [...(remote?.media_history ?? []), ...localMedia]) if (item?.id) mediaById.set(item.id, item);
    const mergedMedia = [...mediaById.values()].sort((a, b) => Date.parse(a.created_at) - Date.parse(b.created_at)).slice(-50);
    const localLatest = Math.max(0, ...messages.map(item => Number(item.updatedAt) || Date.parse(item.created_at) || 0));
    const chosenMood = remote?.updated_at && Date.parse(remote.updated_at) > localLatest ? remote.mood : mood;
    return this.request("rpc/sync_continuity_session_state", "", {
      method: "POST",
      body: JSON.stringify({
        p_device_id: this.id,
        p_active_chat_id: activeChatId ?? remote?.active_chat_id ?? null,
        p_mood: String(chosenMood || "jarvis").slice(0, 40),
        p_messages: mergedMessages,
        p_media_history: mergedMedia
      })
    });
  }
  async latestSessionState() {
    await this.register();
    const session = await this.auth.getSession();
    const rows = await this.request("continuity_session_snapshots",
      "?select=active_chat_id,mood,messages,media_history,updated_at,version&user_id=eq." + encodeURIComponent(session.user.id) + "&limit=1");
    return rows[0] ?? null;
  }
  async requestRemoteAction(targetDeviceId, actionName, argumentsObject = {}) {
    if (!ALLOWED_REMOTE_ACTIONS.has(actionName)) throw new TypeError("Unsupported remote action.");
    await this.register();
    const available = await this.devices();
    if (!available.some(device => device.device_id === targetDeviceId)) throw new Error("Target device is not active or has been revoked.");
    const session = await this.auth.getSession();
    const rows = await this.request("continuity_remote_actions", "", {
      method: "POST", headers: { Prefer: "return=representation" },
      body: JSON.stringify([{ user_id: session.user.id, source_device_id: this.id, target_device_id: targetDeviceId, action_name: actionName, arguments: argumentsObject }])
    });
    return rows[0];
  }
  async pendingRemoteActions() {
    await this.register();
    return this.request("continuity_remote_actions", "?select=id,source_device_id,action_name,arguments,created_at,expires_at&target_device_id=eq." + this.id + "&status=eq.pending&expires_at=gt." + encodeURIComponent(new Date().toISOString()) + "&order=created_at.asc&limit=20");
  }
  async revokeDevice(targetDeviceId) {
    if (targetDeviceId === this.id) throw new Error("Use sign out to remove this device.");
    return this.request("continuity_devices", "?device_id=eq." + encodeURIComponent(targetDeviceId), {
      method: "PATCH", headers: { Prefer: "return=minimal" },
      body: JSON.stringify({ revoked_at: new Date().toISOString() })
    });
  }
}
