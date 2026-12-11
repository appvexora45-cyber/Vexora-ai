import test from "node:test";
import assert from "node:assert/strict";
import { AssistantApiClient, MediaGenerationClient } from "../src/core/providers.js";

function response(data, ok = true, status = 200) {
  return { ok, status, json: async () => data };
}

test("assistant client sends bounded chat history with Supabase auth headers", async () => {
  let request;
  const client = new AssistantApiClient({
    endpoint: "https://project.supabase.co/functions/v1/chat",
    tokenProvider: async () => "session-token",
    publishableKey: "sb_publishable_public",
    fetchImpl: async (url, options) => { request = { url, options }; return response({ reply: "Hello from VEXORA" }); }
  });
  const result = await client.sendMessage({
    message: "Hi",
    history: [{ role: "user", content: "Hi" }],
    mood: "CALM"
  });
  assert.equal(result.reply, "Hello from VEXORA");
  assert.equal(request.options.headers.Authorization, "Bearer session-token");
  assert.equal(request.options.headers.apikey, "sb_publishable_public");
  assert.deepEqual(JSON.parse(request.options.body).messages, [{ role: "user", content: "Hi" }]);
  await assert.rejects(() => client.sendMessage({ message: " " }), /1–12000/);
  const unauthenticated = new AssistantApiClient({
    endpoint: "/functions/v1/chat",
    tokenProvider: async () => null,
    fetchImpl: async () => { throw new Error("must not call"); }
  });
  await assert.rejects(() => unauthenticated.sendMessage({ message: "Hi" }), /Sign in/);
  assert.throws(() => new AssistantApiClient({ endpoint: "http://unsafe.example/api" }), /HTTPS/);
  assert.throws(() => new AssistantApiClient({ endpoint: "//unsafe.example/api" }), /HTTPS/);
});

test("media client maps image generation to authenticated Supabase function", async () => {
  let request;
  const client = new MediaGenerationClient({
    endpoint: "https://project.supabase.co/functions/v1/media",
    tokenProvider: async () => "session-token",
    publishableKey: "sb_publishable_public",
    fetchImpl: async (url, options) => {
      request = { url, options };
      return response({ image_base64: "aGVsbG8=", mime_type: "image/png" });
    }
  });
  const media = await client.generate({ kind: "image", prompt: "A blue nebula" });
  assert.equal(request.options.headers.Authorization, "Bearer session-token");
  assert.equal(request.options.headers.apikey, "sb_publishable_public");
  assert.equal(JSON.parse(request.options.body).action, "generate_image");
  assert.equal(media.kind, "image");
  assert.equal(media.mimeType, "image/png");
  assert.match(media.url, /^blob:/);
  await assert.rejects(() => client.generate({ kind: "audio", prompt: "Hello" }), /image or video/);
});

test("media client rejects missing session before calling provider", async () => {
  const client = new MediaGenerationClient({
    endpoint: "/functions/v1/media",
    tokenProvider: async () => null,
    fetchImpl: async () => { throw new Error("must not call"); }
  });
  await assert.rejects(() => client.generate({ kind: "image", prompt: "x" }), /Sign in/);
});
