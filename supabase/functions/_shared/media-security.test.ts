import { assertEquals, assertRejects } from "jsr:@std/assert";
import { readProviderMedia, validateProviderMediaUrl } from "./media-security.ts";

Deno.test("provider media URLs require safe public HTTPS hosts", () => {
  assertEquals(validateProviderMediaUrl("https://cdn.example.com/video.mp4").hostname, "cdn.example.com");
  for (const url of [
    "http://cdn.example.com/video.mp4",
    "https://user:pass@cdn.example.com/video.mp4",
    "https://localhost/video.mp4",
    "https://service.internal/video.mp4",
    "https://127.0.0.1/video.mp4",
    "https://10.0.0.8/video.mp4",
    "https://192.168.1.20/video.mp4",
    "https://[::1]/video.mp4",
    "https://cdn.example.com:8443/video.mp4",
  ]) {
    let rejected = false;
    try { validateProviderMediaUrl(url); } catch { rejected = true; }
    if (!rejected) throw new Error("Expected unsafe URL to be rejected: " + url);
  }
});

Deno.test("provider media reader validates MIME and returns bounded base64", async () => {
  const fetcher = (async () => new Response(new Uint8Array([1, 2, 3]), {
    status: 200, headers: { "content-type": "video/mp4", "content-length": "3" },
  })) as typeof fetch;
  const result = await readProviderMedia("https://cdn.example.com/video.mp4", "video/", 10, fetcher);
  assertEquals(result.mime, "video/mp4");
  assertEquals(result.data, "AQID");
});

Deno.test("provider media reader rejects MIME mismatch and oversized bodies", async () => {
  const wrongMime = (async () => new Response("not video", { headers: { "content-type": "text/plain" } })) as typeof fetch;
  await assertRejects(() => readProviderMedia("https://cdn.example.com/video", "video/", 100, wrongMime), Error, "unexpected media type");
  const tooLarge = (async () => new Response(new Uint8Array(11), { headers: { "content-type": "video/mp4" } })) as typeof fetch;
  await assertRejects(() => readProviderMedia("https://cdn.example.com/video", "video/", 10, tooLarge), Error, "too large");
});

Deno.test("provider media reader validates each redirect destination", async () => {
  let calls = 0;
  const redirectToPrivate = (async () => {
    calls++;
    return new Response(null, { status: 302, headers: { location: "https://127.0.0.1/private" } });
  }) as typeof fetch;
  await assertRejects(() => readProviderMedia("https://cdn.example.com/video", "video/", 100, redirectToPrivate), Error, "unsafe media URL");
  assertEquals(calls, 1);
});
