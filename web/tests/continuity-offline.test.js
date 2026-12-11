import test from "node:test";
import assert from "node:assert/strict";
import { ContinuityClient } from "../src/core/continuity.js";

test("offline Drops persist locally and replay after reconnection", async () => {
  const values = new Map();
  const storage = { getItem: key => values.get(key) ?? null, setItem: (key, value) => values.set(key, value) };
  const crypto = {
    randomUUID: () => "offline-drop-id",
    getRandomValues: bytes => { bytes.fill(3); return bytes; }
  };
  const requests = [];
  const fetchImpl = async (url, options) => {
    requests.push({ url, options });
    return { ok: true, text: async () => "[]" };
  };
  const auth = { getSession: async () => ({ user: { id: "user-1" } }), getAccessToken: async () => "token" };
  const client = new ContinuityClient({
    url: "https://example.supabase.co", publishableKey: "sb_publishable_test",
    auth, storage, fetchImpl, cryptoImpl: crypto, platform: "desktop"
  });
  const previous = globalThis.navigator;
  Object.defineProperty(globalThis, "navigator", { configurable: true, value: { onLine: false } });
  try {
    const result = await client.sendDrop("note", "continue this on my laptop");
    assert.deepEqual(result, { queued: true });
    assert.equal(client.readOfflineQueue().length, 1);
    Object.defineProperty(globalThis, "navigator", { configurable: true, value: { onLine: true } });
    const sent = await client.flushOfflineQueue();
    assert.equal(sent, 1);
    assert.equal(client.readOfflineQueue().length, 0);
    assert.equal(requests.filter(item => item.url.includes("continuity_drop_items")).length, 1);
  } finally {
    if (previous) Object.defineProperty(globalThis, "navigator", { configurable: true, value: previous });
    else delete globalThis.navigator;
  }
});
