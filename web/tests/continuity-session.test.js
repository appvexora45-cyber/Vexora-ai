import test from "node:test";
import assert from "node:assert/strict";
import { ContinuityClient } from "../src/core/continuity.js";

test("session sync merges remote and local messages and calls the authenticated RPC", async () => {
  const values = new Map();
  const storage = { getItem: key => values.get(key) ?? null, setItem: (key, value) => values.set(key, value) };
  const crypto = { getRandomValues(bytes) { bytes.fill(9); return bytes; } };
  const calls = [];
  const fetchImpl = async (url, options) => {
    calls.push({ url, options });
    if (url.includes("continuity_devices")) return { ok: true, text: async () => '[{"device_id":"09090909090909090909090909090909","revoked_at":null}]' };
    if (url.includes("continuity_session_snapshots")) return { ok: true, text: async () => JSON.stringify([{
      mood: "calm", updated_at: "2026-01-01T00:00:00.000Z",
      messages: [{ id: "remote-1", role: "assistant", content: "from phone", created_at: "2026-01-01T00:00:00.000Z" }],
      media_history: []
    }]) };
    if (url.includes("rpc/sync_continuity_session_state")) return { ok: true, text: async () => '{"version":2}' };
    throw new Error("Unexpected URL " + url);
  };
  const auth = { getSession: async () => ({ user: { id: "user-1" } }), getAccessToken: async () => "test-token" };
  const client = new ContinuityClient({
    url: "https://example.supabase.co", publishableKey: "sb_publishable_test",
    auth, storage, fetchImpl, cryptoImpl: crypto, platform: "desktop"
  });
  const result = await client.syncSessionState({
    mood: "jarvis",
    messages: [{ id: "local-1", role: "user", content: "from laptop", updatedAt: Date.now() }],
    mediaHistory: [{ id: "media-1", url: "https://example.com/media.png", mediaKind: "image" }]
  });
  assert.deepEqual(result, { version: 2 });
  const rpc = calls.find(call => call.url.includes("rpc/sync_continuity_session_state"));
  const body = JSON.parse(rpc.options.body);
  assert.equal(body.p_mood, "jarvis");
  assert.deepEqual(body.p_messages.map(message => message.id).sort(), ["local-1", "remote-1"]);
  assert.equal(body.p_media_history[0].url, "https://example.com/media.png");
});
