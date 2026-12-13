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
  const key = Deno.env.get("GEMINI_API_KEY");
  if (!key) throw new MediaError("Gemini provider is not configured on this server.", 503);
  const response = await fetch(GEMINI + path, {
    method,
    headers: { "x-goog-api-key": key, "Content-Type": "application/json" },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    signal: AbortSignal.timeout(55000),
  });
  const result = await response.json().catch(() => ({}));
  if (!response.ok) {
    console.error("Gemini media status", response.status, result?.error?.status ?? "unknown");
    if (response.status === 429) throw new MediaError("Gemini request quota is exhausted. Try again later.", 429);
    if (response.status === 401 || response.status === 403) throw new MediaError("Gemini credentials or model access are not configured correctly.", 503);
    throw new MediaError("Gemini media provider request failed.", 502);
  }
  return result;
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
      const model = "gemini-3.8-live";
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
      const result = await gemini("/v1beta/models/gemini-3.8-flash:generateContent", "POST", {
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
      const imageBase64 = typeof payload.image_base64 === "string" ? payload.image_base64 : "";
      const mime = payload.mime_type === "image/png" || payload.mime_type === "image/webp" ? payload.mime_type : "image/jpeg";
      if (imageBase64 && (imageBase64.length > 8_000_000 || !/^[A-Za-z0-9+/=]+$/.test(imageBase64))) return json({ error: "Reference image bohat bari ya invalid hai." }, 400);
      const requestParts: any[] = [{ text: "Generate one image for this request: " + prompt }];
      if (imageBase64) requestParts.push({ inlineData: { mimeType: mime, data: imageBase64 } });
      const result = await gemini("/v1beta/models/gemini-3.1-flash-image:generateContent", "POST", {
        contents: [{ role: "user", parts: requestParts }],
        generationConfig: { responseModalities: ["TEXT", "IMAGE"] },
      });
      const responseParts = result?.candidates?.[0]?.content?.parts ?? [];
      const imagePart = responseParts.find((p: any) => p?.inlineData?.data && typeof p.inlineData.data === "string");
      if (!imagePart) throw new Error("Gemini ne image return nahi ki. Prompt ko dobara try karein.");
      return json({
        image_base64: imagePart.inlineData.data,
        mime_type: imagePart.inlineData.mimeType ?? "image/png",
        text: responseParts.map((p: any) => typeof p?.text === "string" ? p.text : "").join("").slice(0, 1200),
      });
    }

    if (action === "start_video") {
      // Paid video generation is blocked unless the app supplies a separate,
      // explicit user-approved cost consent. The current Android client does
      // not yet expose that approval flow, so requests are safely stopped here.
      if (payload.cost_consent !== true) {
        return json({
          confirmation_required: true,
          code: "VIDEO_COST_CONSENT_REQUIRED",
          model: "gemini-omni-1.2-flash",
          estimated_cost_usd_per_second: 0.10,
          default_duration_seconds: 6,
          estimated_total_cost_usd: 0.60,
          currency: "USD",
          message: "Video generation is paid. Review the estimated cost and explicitly approve it in the app before starting. No video job has been created."
        }, 200);
      }
      serviceRoleConfig();
      const prompt = typeof payload.prompt === "string" ? payload.prompt.trim() : "";
      if (!prompt || prompt.length > 3000) return json({ error: "Video prompt 1 se 3000 characters ka hona chahiye." }, 400);
      const result = await gemini("/v1beta/interactions", "POST", {
        model: "gemini-omni-1.2-flash",
        input: [{ type: "text", text: "Create a short video from this prompt: " + prompt }],
        response_format: { type: "video", duration: "6s", resolution: "720p", aspect_ratio: "16:9" },
        background: true,
        store: true,
      });
      const id = typeof result?.id === "string" ? result.id : typeof result?.name === "string" ? result.name : "";
      if (!id) throw new Error("Video job start nahi hui. Gemini response mein job ID nahi mili.");
      await storeVideoJob(userId, id);
      return json({ interaction_id: id, status: result.status ?? "in_progress" }, 202);
    }

    if (action === "video_status") {
      const id = typeof payload.interaction_id === "string" ? payload.interaction_id : "";
      if (!/^[A-Za-z0-9_:-]{8,220}$/.test(id)) return json({ error: "Video job ID invalid hai." }, 400);
      if (!(await ownsVideoJob(userId, id))) return json({ error: "Video job not found for this account." }, 404);
      const result = await gemini("/v1beta/interactions/" + encodeURIComponent(id), "GET");
      const status = typeof result?.status === "string" ? result.status : "unknown";
      if (status !== "completed") {
        if (status === "failed" || status === "cancelled") return json({ status, error: "Video generation could not be completed." });
        return json({ status, interaction_id: id }, 202);
      }
      const steps = Array.isArray(result?.steps) ? result.steps : [];
      const content = steps.flatMap((s: any) => Array.isArray(s?.content) ? s.content : []);
      const video = content.find((item: any) => item?.type === "video" && typeof item?.data === "string");
      if (video) return json({ status, video_base64: video.data, mime_type: video.mime_type ?? "video/mp4" });
      const uri = content.find((item: any) => item?.type === "video" && typeof item?.uri === "string");
      if (uri) return json({ status, video_uri: uri.uri, mime_type: uri.mime_type ?? "video/mp4" });
      return json({ status, error: "Video ready status mili, lekin downloadable output nahi mila." }, 502);
    }

    return json({ error: "Unknown media action." }, 400);
  } catch (error) {
    const status = error instanceof MediaError ? error.status : 502;
    const message = error instanceof MediaError ? error.message : "Media provider request failed.";
    console.error("VEXORA media request failed", status, error instanceof Error ? error.name : "UnknownError");
    return json({ error: message }, status);
  }
});
