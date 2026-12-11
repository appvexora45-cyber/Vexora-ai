import test from "node:test";
import assert from "node:assert/strict";
import { AssistantApiClient, MediaGenerationClient, HttpMemorySyncAdapter } from "../src/core/providers.js";

function response(data, ok = true, status = 200) {
  return { ok, status, json: async () => data };
}

test("assistant client sends bounded messages and bearer auth without exposing provider keys", async () => {
  let request;
  const client = new AssistantApiClient({
    endpoint: "/api/assistant",
    tokenProvider: async () => "session-token",
    fetchImpl: async (url, options) => { request = { url, options }; return response({ reply: "Hello", mood: "CALM" }); }
  });
  assert.deepEqual(await client.sendMessage({ message: "Hi", mood: "JARVIS" }), { reply: "Hello", mood: "CALM" });
  assert.equal(request.options.headers.Authorization, "Bearer session-token");
  assert.equal(JSON.parse(request.options.body).message, "Hi");
  await assert.rejects(() => client.sendMessage({ message: " " }), /1–12000/);
  assert.throws(() => new AssistantApiClient({ endpoint: "http://unsafe.example/api" }), /HTTPS/);
  assert.throws(() => new AssistantApiClient({ endpoint: "//unsafe.example/api" }), /HTTPS/);
});

test("media generation validates media kind, prompt and returned HTTPS URL", async () => {
  const client = new MediaGenerationClient({ endpoint: "/api/media", fetchImpl: async () => response({ url: "https://cdn.example/media.png", kind: "image" }) });
  assert.equal((await client.generate({ kind: "image", prompt: "A blue nebula" })).url, "https://cdn.example/media.png");
  await assert.rejects(() => client.generate({ kind: "script", prompt: "x" }), /image, audio, or video/);
  const unsafe = new MediaGenerationClient({ endpoint: "/api/media", fetchImpl: async () => response({ url: "javascript:alert(1)", kind: "image" }) });
  await assert.rejects(() => unsafe.generate({ kind: "image", prompt: "x" }), /HTTPS/);
});

test("HTTP sync adapter uses auth and validates remote records envelope", async () => {
  const calls = [];
  const adapter = new HttpMemorySyncAdapter({
    endpoint: "/api/memory",
    tokenProvider: async () => "user-session",
    fetchImpl: async (url, options = {}) => { calls.push({ url, options }); return response({ records: [] }); }
  });
  assert.deepEqual(await adapter.pullChanges(123), []);
  await adapter.pushChanges([{ id: "n1", kind: "note" }]);
  assert.equal(new URL(calls[0].url).searchParams.get("since"), "123");
  assert.equal(calls[1].options.headers.Authorization, "Bearer user-session");
  await assert.rejects(() => adapter.pushChanges(Array(1001).fill({ id: "x" })), /1000/);
});
