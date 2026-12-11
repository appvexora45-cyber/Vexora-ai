import test from "node:test";
import assert from "node:assert/strict";
import { SupabaseAuthClient } from "../src/core/auth.js";
import { SupabaseMemorySyncAdapter } from "../src/core/supabase-memory.js";

function memoryStorage() {
  const values = new Map();
  return {
    getItem: key => values.get(key) ?? null,
    setItem: (key, value) => values.set(key, value),
    removeItem: key => values.delete(key)
  };
}

test("Supabase auth signs in with publishable key and persists a refreshable session", async () => {
  const storage = memoryStorage();
  let call;
  const auth = new SupabaseAuthClient({
    url: "https://project.supabase.co",
    publishableKey: "sb_publishable_public",
    storage,
    fetchImpl: async (url, options) => {
      call = { url, options };
      return { ok: true, json: async () => ({
        access_token: "access",
        refresh_token: "refresh",
        expires_in: 3600,
        user: { id: "user-1", email: "vexora@example.com" }
      }) };
    }
  });
  const session = await auth.signIn("vexora@example.com", "correct horse battery");
  assert.equal(session.access_token, "access");
  assert.match(call.url, /grant_type=password/);
  assert.equal(call.options.headers.apikey, "sb_publishable_public");
  assert.equal(await auth.getAccessToken(), "access");
});

test("Supabase memory adapter scopes writes to the authenticated user and pulls records", async () => {
  const calls = [];
  const auth = { getSession: async () => ({ access_token: "jwt", user: { id: "user-1" } }) };
  const adapter = new SupabaseMemorySyncAdapter({
    url: "https://project.supabase.co",
    publishableKey: "sb_publishable_public",
    auth,
    fetchImpl: async (url, options = {}) => {
      calls.push({ url, options });
      if (!options.method || options.method === "GET") {
        return { ok: true, json: async () => [{ record: { id: "note-1", kind: "note", content: "Hello", updatedAt: 10 } }] };
      }
      return { ok: true, json: async () => [] };
    }
  });
  const records = await adapter.pullChanges(0);
  assert.equal(records[0].synced, true);
  assert.equal(records[0].ownerId, "user-1");
  await adapter.pushChanges([{ id: "note-1", ownerId: "user-1", kind: "note", content: "Hello", updatedAt: 10 }]);
  const upload = JSON.parse(calls[1].options.body);
  assert.equal(upload[0].user_id, "user-1");
  assert.equal(upload[0].id, "note-1");
  assert.equal(calls[1].options.headers.Authorization, "Bearer jwt");
  assert.match(calls[1].url, /on_conflict=user_id%2Cid|on_conflict=user_id,id/);
});

test("Supabase memory adapter blocks uploading another account's local records", async () => {
  const auth = { getSession: async () => ({ access_token: "jwt", user: { id: "user-1" } }) };
  const adapter = new SupabaseMemorySyncAdapter({
    url: "https://project.supabase.co",
    publishableKey: "sb_publishable_public",
    auth,
    fetchImpl: async () => ({ ok: true, json: async () => [] })
  });
  await assert.rejects(
    adapter.pushChanges([{ id: "private", ownerId: "user-2", kind: "note", content: "Other account" }]),
    /different|another|local-only|account/i
  );
});

test("expired Supabase session is preserved when refresh fails because the network is unavailable", async () => {
  const storage = memoryStorage();
  const cached = {
    access_token: "expired-access",
    refresh_token: "still-valid-refresh",
    expires_at: 1,
    user: { id: "user-1" }
  };
  storage.setItem("vexora.supabase.session.v1", JSON.stringify(cached));
  const auth = new SupabaseAuthClient({
    url: "https://project.supabase.co",
    publishableKey: "sb_publishable_public",
    storage,
    fetchImpl: async () => { throw new TypeError("Failed to fetch"); }
  });
  assert.deepEqual(await auth.getSession(), cached);
  assert.notEqual(storage.getItem("vexora.supabase.session.v1"), null);
});

test("explicitly rejected Supabase refresh token clears the cached session", async () => {
  const storage = memoryStorage();
  storage.setItem("vexora.supabase.session.v1", JSON.stringify({
    access_token: "expired-access",
    refresh_token: "revoked-refresh",
    expires_at: 1,
    user: { id: "user-1" }
  }));
  const auth = new SupabaseAuthClient({
    url: "https://project.supabase.co",
    publishableKey: "sb_publishable_public",
    storage,
    fetchImpl: async () => ({
      ok: false,
      status: 400,
      json: async () => ({ error: "invalid_grant", message: "Refresh token is invalid" })
    })
  });
  assert.equal(await auth.getSession(), null);
  assert.equal(storage.getItem("vexora.supabase.session.v1"), null);
});

test("Supabase universal memory sync skips media history records", async () => {
  let requestCount = 0;
  const adapter = new SupabaseMemorySyncAdapter({
    url: "https://project.supabase.co",
    publishableKey: "sb_publishable_public",
    auth: { getSession: async () => ({ access_token: "jwt", user: { id: "user-1" } }) },
    fetchImpl: async () => { requestCount++; return new Response("", { status: 201 }); }
  });
  assert.equal(await adapter.pushChanges([
    { id: "media-1", ownerId: "user-1", kind: "media", url: "https://cdn.example.test/a.png" }
  ]), true);
  assert.equal(requestCount, 0);
});
