const ALLOWED_MEDIA = new Set(["image", "video"]);

function requireEndpoint(endpoint, label) {
  if (typeof endpoint !== "string" || !endpoint.trim()) throw new TypeError(label + " endpoint is required.");
  const value = endpoint.trim();
  const relative = value.startsWith("/") && !value.startsWith("//");
  const secure = /^https:\/\//i.test(value);
  const localDev = /^http:\/\/localhost(?::\d+)?\//i.test(value);
  if (!relative && !secure && !localDev) throw new TypeError(label + " endpoint must use HTTPS (or localhost during development).");
  return value;
}

async function authHeaders(tokenProvider, publishableKey) {
  const token = await tokenProvider?.();
  if (!token) throw new Error("Sign in to VEXORA before using cloud AI.");
  return { Authorization: "Bearer " + token, ...(publishableKey ? { apikey: publishableKey } : {}) };
}

async function readJson(response, label) {
  let data = {};
  try { data = await response.json(); } catch {}
  if (!response?.ok) throw new Error(data.error || data.message || (label + " request failed (" + (response?.status ?? "network") + ")."));
  return data;
}

export class AssistantApiClient {
  constructor({ endpoint, tokenProvider, publishableKey, fetchImpl = globalThis.fetch } = {}) {
    this.endpoint = requireEndpoint(endpoint, "Assistant");
    if (typeof fetchImpl !== "function") throw new TypeError("Fetch is unavailable.");
    this.tokenProvider = tokenProvider;
    this.publishableKey = publishableKey;
    this.fetchImpl = fetchImpl;
  }
  async sendMessage({ message, history = [], mood = "JARVIS", signal } = {}) {
    const text = String(message ?? "").trim();
    if (!text || text.length > 12000) throw new TypeError("Message must contain 1–12000 characters.");
    const messages = history.filter(item => ["user", "assistant"].includes(item?.role) && typeof item.content === "string")
      .slice(-30).map(item => ({ role: item.role, content: item.content.slice(0, 12000) }));
    if (!messages.length || messages[messages.length - 1].role !== "user" || messages[messages.length - 1].content !== text) {
      messages.push({ role: "user", content: text });
    }
    const response = await this.fetchImpl(this.endpoint, {
      method: "POST",
      headers: { "Content-Type": "application/json", ...(await authHeaders(this.tokenProvider, this.publishableKey)) },
      body: JSON.stringify({ messages: messages.slice(-30), timezone: Intl.DateTimeFormat().resolvedOptions().timeZone || "UTC" }),
      signal
    });
    const data = await readJson(response, "Assistant");
    if (typeof data.reply !== "string" || !data.reply.trim()) {
      if (data.function_call?.name) return { reply: "Yeh device action browser mein available nahi. Iske liye VEXORA Android app use karein.", mood };
      throw new Error("Assistant response is missing reply text.");
    }
    return { reply: data.reply.trim(), mood };
  }
}

function base64Blob(value, mimeType) {
  const binary = atob(value);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return new Blob([bytes], { type: mimeType });
}

export class MediaGenerationClient {
  constructor({ endpoint, tokenProvider, publishableKey, fetchImpl = globalThis.fetch } = {}) {
    this.endpoint = requireEndpoint(endpoint, "Media generation");
    if (typeof fetchImpl !== "function") throw new TypeError("Fetch is unavailable.");
    this.tokenProvider = tokenProvider;
    this.publishableKey = publishableKey;
    this.fetchImpl = fetchImpl;
  }
  async call(action, prompt, interactionId, signal) {
    const response = await this.fetchImpl(this.endpoint, {
      method: "POST",
      headers: { "Content-Type": "application/json", ...(await authHeaders(this.tokenProvider, this.publishableKey)) },
      body: JSON.stringify({ action, ...(prompt ? { prompt } : {}), ...(interactionId ? { interaction_id: interactionId } : {}) }),
      signal
    });
    return readJson(response, "Media generation");
  }
  async generate({ kind, prompt, signal } = {}) {
    if (!ALLOWED_MEDIA.has(kind)) throw new TypeError("Media kind must be image or video. Voice preview uses browser speech.");
    const clean = String(prompt ?? "").trim();
    if (!clean || clean.length > 4000) throw new TypeError("Prompt must contain 1–4000 characters.");
    if (kind === "image") {
      const data = await this.call("generate_image", clean, null, signal);
      if (typeof data.image_base64 !== "string") throw new Error("Image provider returned no image data.");
      const blob = base64Blob(data.image_base64, data.mime_type || "image/png");
      return { kind, url: URL.createObjectURL(blob), mimeType: blob.type, filename: "vexora-image" };
    }
    const started = await this.call("start_video", clean, null, signal);
    const id = started.interaction_id;
    if (typeof id !== "string") throw new Error("Video provider did not return a job ID.");
    for (let attempt = 0; attempt < 45; attempt++) {
      if (attempt) await new Promise(resolve => setTimeout(resolve, 4000));
      const status = await this.call("video_status", null, id, signal);
      if (status.status === "failed" || status.status === "cancelled") throw new Error(status.error || "Video generation failed.");
      if (status.status !== "completed") continue;
      if (typeof status.video_base64 === "string") {
        const blob = base64Blob(status.video_base64, status.mime_type || "video/mp4");
        return { kind, url: URL.createObjectURL(blob), mimeType: blob.type, filename: "vexora-video.mp4" };
      }
      if (typeof status.video_uri === "string") {
        const url = new URL(status.video_uri);
        if (url.protocol !== "https:" || url.username || url.password) throw new Error("Video provider returned an unsafe URL.");
        return { kind, url: url.href, mimeType: status.mime_type || "video/mp4", filename: "vexora-video.mp4" };
      }
      throw new Error("Video completed but no playable output was returned.");
    }
    throw new Error("Video generation is still processing. Please retry the status check later.");
  }
}
