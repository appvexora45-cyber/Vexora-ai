import "jsr:@supabase/functions-js/edge-runtime.d.ts";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type, x-client-info",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), {
  status, headers: { ...cors, "Content-Type": "application/json" },
});
const windows = new Map<string, number[]>();
const GEMINI = "https://generativelanguage.googleapis.com";

class MediaError extends Error {
  constructor(message: string, readonly status: number = 502) {
    super(message);
    this.name = "MediaError";
  }
}

function serviceRoleConfig() {
  const url = Deno.env.get("SUPABASE_URL");
  const key = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !key) throw new MediaError("Media job ownership storage is not configured.", 503);
  return { url: url.replace(/\/$/, ""), key };
}

async function storeVideoJob(userId: string, interactionId: string) {
  const { url, key } = serviceRoleConfig();
  const response = await fetch(url + "/rest/v1/vexora_media_jobs", {
    method: "POST",
    headers: { apikey: key, Authorization: "Bearer " + key, "Content-Type": "application/json", Prefer: "return=minimal" },
    body: JSON.stringify({ interaction_id: interactionId, user_id: userId }),
    signal: AbortSignal.timeout(10000),
  });
  if (!response.ok) throw new MediaError("Video job ownership could not be saved securely.", 503);
}

async function ownsVideoJob(userId: string, interactionId: string): Promise<boolean> {
  const { url, key } = serviceRoleConfig();
  const query = "?select=interaction_id&interaction_id=eq." + encodeURIComponent(interactionId) +
    "&user_id=eq." + encodeURIComponent(userId) + "&limit=1";
  const response = await fetch(url + "/rest/v1/vexora_media_jobs" + query, {
    headers: { apikey: key, Authorization: "Bearer " + key },
    signal: AbortSignal.timeout(10000),
  });
  if (!response.ok) throw new MediaError("Video job ownership could not be verified.", 503);
  const rows = await response.json();
  return Array.isArray(rows) && rows.length === 1;
}

async function verifiedUser(req: Request): Promise<string | null> {
  const token = req.headers.get("authorization")?.split(" ").slice(1).join(" ").trim();
  const url = Deno.env.get("SUPABASE_URL");
  const key = req.headers.get("apikey") ?? Deno.env.get("SUPABASE_ANON_KEY") ?? "";
  if (!token || !url || !key) return null;
  const baseUrl = url.endsWith("/") ? url.slice(0, -1) : url;
  const response = await fetch(baseUrl + "/auth/v1/user", {
    headers: { Authorization: "Bearer " + token, apikey: key },
    signal: AbortSignal.timeout(10000),
  });
  if (!response.ok) return null;
  const user = await response.json();
  return typeof user?.id === "string" ? user.id : null;
}

async function gemini(path: string, method: string, body?: unknown) {
  const keys = [Deno.env.get("GEMINI_API_KEY_LITE"), Deno.env.get("GEMINI_API_KEY_2")].filter((value): value is string => !!value);
  if (!keys.length) throw new MediaError("Gemini provider is not configured on this server.", 503);
  let lastError: MediaError | null = null;
  for (const key of keys) {
    const response = await fetch(GEMINI + path, {
      method,
      headers: { "x-goog-api-key": key, "Content-Type": "application/json" },
      ...(body === undefined ? {} : { body: JSON.stringify(body) }),
      signal: AbortSignal.timeout(55000),
    });
    const result = await response.json().catch(() => ({}));
    if (response.ok) return result;
    console.error("Gemini media status", response.status, result?.error?.status ?? "unknown");
    lastError = new MediaError(response.status === 429 ? "Gemini request quota is exhausted." : "Gemini credentials or model access are unavailable.", response.status === 429 ? 429 : response.status >= 500 ? 502 : 503);
    if (response.status !== 429 && response.status < 500 && response.status !== 401 && response.status !== 403) break;
  }
  throw lastError ?? new MediaError("Gemini media provider request failed.", 502);
}
function toBase64(bytes: Uint8Array): string {
  let binary = "";
  const chunk = 0x8000;
  for (let offset = 0; offset < bytes.length; offset += chunk) {
    binary += String.fromCharCode(...bytes.subarray(offset, Math.min(offset + chunk, bytes.length)));
  }
  return btoa(binary);
}
async function readProviderMedia(url: string, expectedPrefix: string, maxBytes: number): Promise<{ data: string; mime: string }> {
  const parsed = new URL(url);
  if (parsed.protocol !== "https:" || parsed.username || parsed.password) throw new MediaError("Provider returned an unsafe media URL.", 502);
  const response = await fetch(parsed.toString(), { signal: AbortSignal.timeout(55000) });
  if (!response.ok) throw new MediaError("Provider media download failed.", 502);
  const mime = response.headers.get("content-type")?.split(";")[0] ?? expectedPrefix;
  if (!mime.startsWith(expectedPrefix)) throw new MediaError("Provider returned an unexpected media type.", 502);
  const bytes = new Uint8Array(await response.arrayBuffer());
  if (!bytes.length || bytes.length > maxBytes) throw new MediaError("Generated media is empty or too large to download.", 413);
  return { data: toBase64(bytes), mime };
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json({ error: "Method not allowed." }, 405);

  let userId: string | null;
  try { userId = await verifiedUser(req); } catch { return json({ error: "Login session verify nahi ho saki." }, 503); }
  if (!userId) return json({ error: "Pehle VEXORA mein sign in karein." }, 401);

  const now = Date.now();
  const recent = (windows.get(userId) ?? []).filter((t) => t > now - 60_000);
  if (recent.length >= 12) return json({ error: "Media requests bohat zyada hain. Ek minute baad try karein." }, 429);
  recent.push(now); windows.set(userId, recent);

  let payload: Record<string, unknown>;
  try {
    const raw = await req.text();
    if (raw.length > 12_000_000) return json({ error: "Media request bohat bari hai." }, 413);
    payload = JSON.parse(raw);
  } catch { return json({ error: "Media request format invalid hai." }, 400); }

  const action = typeof payload.action === "string" ? payload.action : "";
  try {
    if (action === "live_token") {
      const model = "gemini-3.1-flash-live-preview";
      const expiry = new Date(Date.now() + 30 * 60 * 1000).toISOString();
      const newSessionExpiry = new Date(Date.now() + 60 * 1000).toISOString();
      const token = await gemini("/v1alpha/auth_tokens", "POST", {
        uses: 1,
        expireTime: expiry,
        newSessionExpireTime: newSessionExpiry,
        liveConnectConstraints: {
          model: "models/" + model,
          config: { responseModalities: ["AUDIO"], sessionResumption: {} },
        },
      });
      if (typeof token?.name !== "string") throw new Error("Gemini ne temporary live token nahi diya.");
      return json({ token: token.name, model, expires_at: expiry });
    }

    if (action === "analyze_image") {
      const prompt = typeof payload.prompt === "string" ? payload.prompt.trim() : "";
      const imageBase64 = typeof payload.image_base64 === "string" ? payload.image_base64 : "";
      const mime = payload.mime_type === "image/png" || payload.mime_type === "image/webp" ? payload.mime_type : "image/jpeg";
      if (!prompt || prompt.length > 2500) return json({ error: "Vision prompt 1 se 2500 characters ka hona chahiye." }, 400);
      if (!imageBase64 || imageBase64.length > 8_000_000 || !/^[A-Za-z0-9+/=]+$/.test(imageBase64)) return json({ error: "Vision image missing ya bohat bari hai." }, 400);
      const result = await gemini("/v1beta/models/gemini-2.5-flash:generateContent", "POST", {
        contents: [{ role: "user", parts: [{ text: prompt }, { inlineData: { mimeType: mime, data: imageBase64 } }] }],
        generationConfig: { responseModalities: ["TEXT"] },
      });
      const parts = result?.candidates?.[0]?.content?.parts ?? [];
      const analysis = parts.map((p: any) => typeof p?.text === "string" ? p.text : "").join("").trim();
      if (!analysis) throw new Error("Gemini ne visual analysis text return nahi kiya.");
      return json({ analysis: analysis.slice(0, 4500) });
    }

    if (action === "generate_image") {
      const prompt = typeof payload.prompt === "string" ? payload.prompt.trim() : "";
      if (!prompt || prompt.length > 4000) return json({ error: "Image prompt 1 se 4000 characters ka hona chahiye." }, 400);
      const key = Deno.env.get("POLLINATIONS_API_KEY_10");
      if (!key) throw new MediaError("Pollinations image provider is not configured in Supabase Secrets.", 503);
      const endpoint = "https://gen.pollinations.ai/image/" + encodeURIComponent(prompt) + "?model=" + encodeURIComponent("black-forest-labs/flux.1-schnell");
      const response = await fetch(endpoint, { headers: { Authorization: "Bearer " + key }, signal: AbortSignal.timeout(55000) });
      if (!response.ok) {
        console.error("Pollinations image status", response.status);
        throw new MediaError(response.status === 402 ? "Pollinations key budget is exhausted. Check its dashboard budget." : response.status === 429 ? "Pollinations image rate limit reached. Try again later." : "Pollinations image generation is unavailable.", response.status === 429 ? 429 : response.status >= 500 ? 502 : 503);
      }
      const bytes = new Uint8Array(await response.arrayBuffer());
      const mime = response.headers.get("content-type")?.split(";")[0] ?? "image/jpeg";
      if (!mime.startsWith("image/") || !bytes.length || bytes.length > 12_000_000) throw new MediaError("Pollinations returned invalid or oversized image data.", 502);
      return json({ image_base64: toBase64(bytes), mime_type: mime, provider: "pollinations", model: "black-forest-labs/flux.1-schnell" });
    }

    if (action === "start_video") {
      serviceRoleConfig();
      const prompt = typeof payload.prompt === "string" ? payload.prompt.trim() : "";
      if (!prompt || prompt.length > 3000) return json({ error: "Video prompt 1 se 3000 characters ka hona chahiye." }, 400);
      const key = Deno.env.get("AGNES_API_KEY_11");
      if (!key) throw new MediaError("Agnes video provider is not configured in Supabase Secrets.", 503);
      const response = await fetch("https://apihub.agnes-ai.com/v1/videos", {
        method: "POST", headers: { Authorization: "Bearer " + key, "Content-Type": "application/json" },
        body: JSON.stringify({ model: "agnes-video-2.5-flash", prompt, mode: "text", seconds: "5", size: "720P", aspect_ratio: "16:9", n: 1 }),
        signal: AbortSignal.timeout(55000)
      });
      const result = await response.json().catch(() => ({}));
      if (!response.ok) {
        console.error("Agnes video start status", response.status);
        throw new MediaError(response.status === 429 ? "Agnes video rate limit reached. Try again later." : "Agnes video generation could not be started.", response.status === 429 ? 429 : response.status >= 500 ? 502 : 503);
      }
      const id = typeof result?.video_id === "string" ? result.video_id : typeof result?.id === "string" ? result.id : "";
      if (!id) throw new MediaError("Agnes did not return a video_id.", 502);
      await storeVideoJob(userId, id);
      return json({ interaction_id: id, status: result.status ?? "queued", provider: "agnes", model: "agnes-video-2.5-flash" }, 202);
    }

    if (action === "video_status") {
      const id = typeof payload.interaction_id === "string" ? payload.interaction_id : "";
      if (!/^[A-Za-z0-9_:-]{8,220}$/.test(id)) return json({ error: "Video job ID invalid hai." }, 400);
      if (!(await ownsVideoJob(userId, id))) return json({ error: "Video job not found for this account." }, 404);
      const key = Deno.env.get("AGNES_API_KEY_11");
      if (!key) throw new MediaError("Agnes video provider is not configured in Supabase Secrets.", 503);
      const response = await fetch("https://apihub.agnes-ai.com/agnesapi?video_id=" + encodeURIComponent(id) + "&model_name=agnes-video-2.5-flash", {
        headers: { Authorization: "Bearer " + key }, signal: AbortSignal.timeout(30000)
      });
      const result = await response.json().catch(() => ({}));
      if (!response.ok) throw new MediaError("Agnes video status is temporarily unavailable.", response.status === 429 ? 429 : 502);
      const status = String(result?.status ?? result?.data?.status ?? "processing").toLowerCase();
      if (!["completed","success","succeeded","done"].includes(status)) {
        if (["failed","error","cancelled"].includes(status)) return json({ status, error: "Agnes video generation failed. Try a new prompt." }, 502);
        return json({ status, interaction_id: id }, 202);
      }
      const videoUrl = [result?.video_url,result?.url,result?.data?.video_url,result?.data?.url,result?.output?.video_url].find((value:any)=>typeof value==="string" && value.startsWith("https://"));
      if (!videoUrl) throw new MediaError("Agnes marked the video complete but returned no downloadable URL.", 502);
      const media = await readProviderMedia(videoUrl, "video/", 48_000_000);
      return json({ status: "completed", video_base64: media.data, mime_type: media.mime, provider: "agnes", model: "agnes-video-2.5-flash" });
    }

    if (action === "generate_voice") {
      const text = typeof payload.text === "string" ? payload.text.trim() : "";
      if (!text || text.length > 5000) return json({ error: "Voice text 1 se 5000 characters ka hona chahiye." }, 400);
      const key = Deno.env.get("FISH_AUDIO_API_KEY_12");
      const referenceId = Deno.env.get("FISH_AUDIO_REFERENCE_ID_12") || "933563129e564b19a115bedd57b7406a";
      if (!key) throw new MediaError("Fish Audio API key is not configured in Supabase Secrets.", 503);
      if (!referenceId) throw new MediaError("Fish Audio needs a voice reference ID. Add FISH_AUDIO_REFERENCE_ID_12 from your chosen Fish Audio voice.", 503);
      const response = await fetch("https://api.fish.audio/v1/tts", {
        method: "POST", headers: { Authorization: "Bearer " + key, "Content-Type": "application/json", model: "s3-pro-free" },
        body: JSON.stringify({ text, reference_id: referenceId, format: "mp3" }), signal: AbortSignal.timeout(55000)
      });
      if (!response.ok) {
        console.error("Fish Audio TTS status", response.status);
        throw new MediaError(response.status === 429 ? "Fish Audio rate limit reached. Try again later." : "Fish Audio voice generation is unavailable.", response.status === 429 ? 429 : response.status >= 500 ? 502 : 503);
      }
      const bytes = new Uint8Array(await response.arrayBuffer());
      if (!bytes.length || bytes.length > 16_000_000) throw new MediaError("Fish Audio returned empty or oversized audio.", 502);
      return json({ audio_base64: toBase64(bytes), mime_type: "audio/mpeg", provider: "fish_audio", model: "s3-pro-free" });
    }

    return json({ error: "Unknown media action." }, 400);
  } catch (error) {
    const status = error instanceof MediaError ? error.status : 502;
    const message = error instanceof MediaError ? error.message : "Media provider request failed.";
    console.error("VEXORA media request failed", status, error instanceof Error ? error.name : "UnknownError");
    return json({ error: message }, status);
  }
});
