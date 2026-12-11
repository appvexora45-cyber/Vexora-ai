import test from "node:test";
import assert from "node:assert/strict";
import { ContinuityClient } from "../src/core/continuity.js";

test("private media Drop binds object path to current device and includes device header", async () => {
  const values = new Map();
  const storage = { getItem: key => values.get(key) ?? null, setItem: (key, value) => values.set(key, value) };
  const crypto = { getRandomValues: bytes => { bytes.fill(7); return bytes; }, randomUUID: () => "drop-1" };
  const calls = [];
  const client = new ContinuityClient({
    url: "https://example.supabase.co", publishableKey: "public",
    auth: { getSession: async () => ({ user: { id: "user-1" } }), getAccessToken: async () => "jwt" },
    storage, cryptoImpl: crypto, fetchImpl: async (url, options) => {
      calls.push({ url, options }); return { ok: true, text: async () => '[{"id":"drop-1"}]' };
    }
  });
  await client.sendPrivateMediaDrop("image", `user-1/${client.id}/image.png`, "image/png");
  assert.equal(calls.length, 2);
  assert.equal(calls[0].options.headers["x-vexora-device-id"], client.id);
  const row = JSON.parse(calls[1].options.body)[0];
  assert.equal(row.payload.object_path, `user-1/${client.id}/image.png`);
  await assert.rejects(client.sendPrivateMediaDrop("image", "user-1/other-device/file.png", "image/png"), /does not belong/);
});
