import test from "node:test";
import assert from "node:assert/strict";
import { ContinuityClient } from "../src/core/continuity.js";

test("paired device list excludes the current browser device", async () => {
  const values = new Map();
  const storage = {
    getItem: key => values.get(key) ?? null,
    setItem: (key, value) => values.set(key, value)
  };
  const crypto = { getRandomValues(bytes) { bytes.fill(4); return bytes; } };
  const calls = [];
  const fetchImpl = async (url) => {
    calls.push(url);
    if (url.includes("continuity_devices?on_conflict")) {
      return { ok: true, text: async () => '[{"device_id":"04040404040404040404040404040404","revoked_at":null}]' };
    }
    return { ok: true, text: async () => "[]" };
  };
  const auth = {
    getSession: async () => ({ user: { id: "user-1" } }),
    getAccessToken: async () => "test-token"
  };
  const client = new ContinuityClient({
    url: "https://example.supabase.co",
    publishableKey: "sb_publishable_test",
    auth, storage, fetchImpl, cryptoImpl: crypto, platform: "desktop"
  });
  await client.devices();
  assert.match(calls[1], /device_id=neq\.04040404040404040404040404040404/);
});
