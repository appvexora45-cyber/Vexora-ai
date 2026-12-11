const ALLOWED_MEDIA = new Set(["image", "audio", "video"]);

function requireEndpoint(endpoint, label) {
  if (typeof endpoint !== "string" || !endpoint.trim()) throw new TypeError(`${label} endpoint is required.`);
  const value = endpoint.trim();
  const relative = value.startsWith("/") && !value.startsWith("//");
  const secure = /^https:\/\//i.test(value);
  const localDev = /^http:\/\/localhost(?::\d+)?\//i.test(value);
  if (!relative && !secure && !localDev) {
    throw new TypeError(`${label} endpoint must use HTTPS (or localhost during development).`);
  }
  return value;
}

async function authHeaders(tokenProvider) {
  const token = await tokenProvider?.();
  return token ? { Authorization: `Bearer ${token}` } : {};
}

async function readJson(response, label) {
  if (!response?.ok) throw new Error(`${label} request failed (${response?.status ?? "network"}).`);
  try { return await response.json(); }
  catch { throw new Error(`${label} returned invalid JSON.`); }
}

/** Secure browser-to-server assistant contract. Provider secrets stay on the server. */
export class AssistantApiClient {
  constructor({ endpoint, tokenProvider, fetchImpl = globalThis.fetch } = {}) {
    this.endpoint = requireEndpoint(endpoint, "Assistant");
    if (typeof fetchImpl !== "function") throw new TypeError("Fetch is unavailable.");
    this.tokenProvider = tokenProvider;
    this.fetchImpl = fetchImpl;
  }
  async sendMessage({ message, history = [], mood = "JARVIS", signal } = {}) {
    const text = String(message ?? "").trim();
    if (!text || text.length > 12000) throw new TypeError("Message must contain 1–12000 characters.");
    const response = await this.fetchImpl(this.endpoint, {
      method: "POST",
      headers: { "Content-Type": "application/json", ...(await authHeaders(this.tokenProvider)) },
      body: JSON.stringify({ message: text, history: history.slice(-30), mood }),
      signal
    });
    const data = await readJson(response, "Assistant");
    if (typeof data.reply !== "string" || !data.reply.trim()) throw new Error("Assistant response is missing reply text.");
    return { reply: data.reply.trim(), mood: typeof data.mood === "string" ? data.mood : mood };
  }
}

/** Image/audio/video generation contract; endpoint must return a hosted HTTPS media URL. */
export class MediaGenerationClient {
  constructor({ endpoint, tokenProvider, fetchImpl = globalThis.fetch } = {}) {
    this.endpoint = requireEndpoint(endpoint, "Media generation");
    if (typeof fetchImpl !== "function") throw new TypeError("Fetch is unavailable.");
    this.tokenProvider = tokenProvider;
    this.fetchImpl = fetchImpl;
  }
  async generate({ kind, prompt, signal } = {}) {
    if (!ALLOWED_MEDIA.has(kind)) throw new TypeError("Media kind must be image, audio, or video.");
    const clean = String(prompt ?? "").trim();
    if (!clean || clean.length > 4000) throw new TypeError("Prompt must contain 1–4000 characters.");
    const response = await this.fetchImpl(this.endpoint, {
      method: "POST",
      headers: { "Content-Type": "application/json", ...(await authHeaders(this.tokenProvider)) },
      body: JSON.stringify({ kind, prompt: clean }),
      signal
    });
    const data = await readJson(response, "Media generation");
    let url;
    try { url = new URL(data.url, globalThis.location?.origin ?? "https://localhost"); }
    catch { throw new Error("Media provider returned an invalid URL."); }
    if ((url.protocol !== "https:" && url.hostname !== "localhost") || url.username || url.password) throw new Error("Generated media must be served over HTTPS without embedded credentials.");
    if (!ALLOWED_MEDIA.has(data.kind ?? kind)) throw new Error("Media provider returned an unsupported media type.");
    return { kind: data.kind ?? kind, url: url.href, mimeType: String(data.mimeType ?? ""), filename: String(data.filename ?? `vexora-${kind}`) };
  }
}

/** Generic authenticated sync transport. Server enforces per-user row ownership and RLS. */
export class HttpMemorySyncAdapter {
  constructor({ endpoint, tokenProvider, fetchImpl = globalThis.fetch } = {}) {
    this.endpoint = requireEndpoint(endpoint, "Memory sync");
    if (typeof fetchImpl !== "function") throw new TypeError("Fetch is unavailable.");
    this.tokenProvider = tokenProvider;
    this.fetchImpl = fetchImpl;
  }
  async pullChanges(since = 0) {
    const url = new URL(this.endpoint, globalThis.location?.origin ?? "https://localhost");
    url.searchParams.set("since", String(Math.max(0, Number(since) || 0)));
    const response = await this.fetchImpl(url.href, { headers: await authHeaders(this.tokenProvider) });
    const data = await readJson(response, "Memory sync");
    if (!Array.isArray(data.records)) throw new Error("Memory sync response must contain a records array.");
    return data.records;
  }
  async pushChanges(records) {
    if (!Array.isArray(records) || records.length > 1000) throw new TypeError("Sync batch must contain at most 1000 records.");
    const response = await this.fetchImpl(this.endpoint, {
      method: "PUT",
      headers: { "Content-Type": "application/json", ...(await authHeaders(this.tokenProvider)) },
      body: JSON.stringify({ records })
    });
    await readJson(response, "Memory sync");
    return true;
  }
}
