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

async function mediaJobHeaders() {
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  const url = Deno.env.get("SUPABASE_URL");
  if (!serviceKey || !url) throw new Error("Media job authorization server config missing hai.");
  return {
    baseUrl: url.replace(/\/$/, ""),
    headers: {
      apikey: serviceKey,
      Authorization: "Bearer " + serviceKey,
      "Content-Type": "application/json",
    },
  };
}

async function recordMediaJob(userId: string, interactionId: string): Promise<void> {
  const { baseUrl, headers } = await mediaJobHeaders();
  const response = await fetch(baseUrl + "/rest/v1/vexora_media_jobs", {
    method: "POST",
    headers: { ...headers, Prefer: "return=minimal" },
    body: JSON.stringify({ interaction_id: interactionId, user_id: userId }),
    signal: AbortSignal.timeout(10000),
  });
  if (!response.ok) {
    console.error("media.job_record_failed", response.status);
    throw new Error("Video job ownership save nahi ho saki.");
  }
}

async function ownsMediaJob(userId: string, interactionId: string): Promise<boolean> {
  const { baseUrl, headers } = await mediaJobHeaders();
  const url = new URL(baseUrl + "/rest/v1/vexora_media_jobs");
  url.searchParams.set("select", "interaction_id");
  url.searchParams.set("interaction_id", "eq." + interactionId);
  url.searchParams.set("user_id", "eq." + userId);
  url.searchParams.set("limit", "1");
  const response = await fetch(url, {
    headers,
    signal: AbortSignal.timeout(10000),
  });
  if (!response.ok) {
    console.error("media.job_owner_check_failed", response.status);
    throw new Error("Video job owner verify nahi ho saka.");
  }
  const rows = await response.json();
  return Array.isArray(rows) && rows.length > 0;
}

async function gemini(path: string, method: string, body?: unknown) {
  const key = Deno.env.get("GEMINI_API_KEY");
  if (!key) throw new Error("GEMINI_API_KEY server secret configure nahi hai.");
  const response = await fetch(GEMINI + path, {
    method,
    headers: { "x-goog-api-key": key, "Content-Type": "application/json" },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    signal: AbortSignal.timeout(55000),
  });
  const result = await response.json().catch(() => ({}));
  if (!response.ok) {
    console.error("Gemini media status", response.status, result?.error?.status ?? "unknown");
    if (response.status === 429) throw new Error("Gemini ki request limit poori hai. Baad mein try karein.");
    if (response.status === 401 || response.status === 403) throw new Error("Gemini API key ya model access check karein.");
    throw new Error(typeof result?.error?.message === "string" ? result.error.message.slice(0, 350) : "Gemini media request fail hui.");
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
      const imageBase64 = typeof payload.image_base64 === "string" ? payload.image_base64 : "";
      const mime = payload.mime_type === "image/png" || payload.mime_type === "image/webp" ? payload.mime_type : "image/jpeg";
      if (imageBase64 && (imageBase64.length > 8_000_000 || !/^[A-Za-z0-9+/=]+$/.test(imageBase64))) return json({ error: "Reference image bohat bari ya invalid hai." }, 400);
      const parts: any[] = [{ text: "Generate one image for this request: " + prompt }];
      if (imageBase64) parts.push({ inlineData: { mimeType: mime, data: imageBase64 } });
      const result = await gemini("/v1beta/models/gemini-3.1-flash-image:generateContent", "POST", {
        contents: [{ role: "user", parts }],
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
      await recordMediaJob(userId, id);
      return json({ interaction_id: id, status: result.status ?? "in_progress" }, 202);
    }

    if (action === "video_status") {
      const id = typeof payload.interaction_id === "string" ? payload.interaction_id : "";
      if (!/^[A-Za-z0-9_:-]{8,220}$/.test(id)) return json({ error: "Video job ID invalid hai." }, 400);
      if (!(await ownsMediaJob(userId, id))) return json({ error: "Video job nahi mila." }, 404);
      const result = await gemini("/v1beta/interactions/" + encodeURIComponent(id), "GET");
      const status = typeof result?.status === "string" ? result.status : "unknown";
      if (status !== "completed") {
        if (status === "failed" || status === "cancelled") return json({ status, error: "Video generation complete nahi ho saki.", details: result?.error?.message ?? null });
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
    const message = error instanceof Error ? error.message : "Media request fail hui.";
    return json({ error: message.slice(0, 500) }, 502);
  }
});
