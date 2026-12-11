import test from "node:test";
import assert from "node:assert/strict";
import { detectPlatform, capabilityGuidance } from "../src/core/platform.js";
import { MoodPersonaEngine, MOODS } from "../src/core/persona.js";
import { parseCommand, dispatchCommand } from "../src/core/commands.js";
import { mergeRecords, BrowserMemoryStore, syncStore } from "../src/core/storage.js";
import { SupabaseMemorySyncAdapter } from "../src/core/supabase-memory.js";

test("detects iPadOS touch Macs as iOS and reports browser-only accessibility", () => {
  const result = detectPlatform({ navigator: { userAgent: "Mozilla/5.0", platform: "MacIntel", maxTouchPoints: 5 } });
  assert.equal(result.kind, "ios");
  assert.equal(result.nativeAccessibility, false);
  assert.ok(capabilityGuidance(result).some(item => item.includes("native Android")));
});

test("detects Android browser capabilities without assuming native actions", () => {
  const result = detectPlatform({ navigator: { userAgent: "Android Mobile", mediaDevices: { getUserMedia() {} } } });
  assert.equal(result.kind, "android-browser");
  assert.equal(result.camera, true);
  assert.equal(result.nativeAccessibility, false);
});

test("detects native Android only when an explicit bridge is present", () => {
  const result = detectPlatform({ navigator: { userAgent: "Android" }, VEXORA_NATIVE_BRIDGE: { performAccessibilityAction() {} } });
  assert.equal(result.kind, "android-native");
  assert.equal(result.nativeAccessibility, true);
});

test("persona accepts supported moods and detects empathetic and playful intent", () => {
  const persona = new MoodPersonaEngine();
  assert.equal(MOODS.length, 5);
  assert.equal(persona.detectMood("I feel sad and lonely"), "EMPATHETIC");
  assert.equal(persona.detectMood("tell me a joke"), "PLAYFUL");
  assert.equal(persona.setMood("jarvis"), true);
  assert.equal(persona.setMood("unknown"), false);
});

test("command parser and dispatcher route explicit mood, joke and help commands", () => {
  const persona = new MoodPersonaEngine();
  assert.deepEqual(parseCommand("set mood to calm"), { type: "set_mood", mood: "CALM" });
  assert.match(dispatchCommand(parseCommand("tell me a joke"), persona), /chai|Wi-Fi|Programmer/);
  assert.match(dispatchCommand(parseCommand("help"), persona), /Native Android/);
});

test("sync merge uses latest update and preserves independent records", () => {
  const merged = mergeRecords(
    [{ id: "a", content: "old", updatedAt: 1 }, { id: "b", content: "keep", updatedAt: 2 }],
    [{ id: "a", content: "new", updatedAt: 3 }, { id: "c", content: "remote", updatedAt: 1 }]
  );
  assert.equal(merged.length, 3);
  assert.equal(merged.find(item => item.id === "a").content, "new");
});

test("browser store rejects obvious credential values before persisting", async () => {
  const store = new BrowserMemoryStore({ localStorage: { getItem: () => "[]", setItem: () => {} } });
  assert.equal(await store.saveNote("password: hunter2"), false);
  assert.equal(await store.saveMessage("user", "otp: 123456"), false);
  assert.equal(await store.saveNote("Remember to buy milk"), true);
});

test("music intent accepts a natural language request", () => {
  const persona = new MoodPersonaEngine();
  assert.match(dispatchCommand(parseCommand("Suggest music for work"), persona), /playlist|music|instrumental/i);
});

test("browser memory records remain isolated between local and signed-in accounts", async () => {
  const values = new Map();
  const storage = {
    getItem: key => values.get(key) ?? null,
    setItem: (key, value) => values.set(key, value)
  };
  const store = new BrowserMemoryStore({ localStorage: storage, indexedDB: null });
  store.setOwner("user-1");
  assert.equal(await store.saveNote("Private note for account one"), true);
  store.setOwner("user-2");
  assert.equal((await store.list()).length, 0);
  assert.equal(await store.saveNote("Private note for account two"), true);
  store.setOwner("user-1");
  assert.deepEqual((await store.list()).map(item => item.content), ["Private note for account one"]);
  store.setOwner(null);
  assert.equal((await store.list()).length, 0);
});

test("browser media history is restored and remains account scoped", async () => {
  const values = new Map();
  const storage = {
    getItem: key => values.get(key) ?? null,
    setItem: (key, value) => values.set(key, value)
  };
  const store = new BrowserMemoryStore({ localStorage: storage, indexedDB: null });
  store.setOwner("user-1");
  assert.equal(await store.saveMedia("https://cdn.example.test/image.png", "image"), true);
  assert.equal((await store.mediaHistory()).length, 1);
  store.setOwner("user-2");
  assert.equal((await store.mediaHistory()).length, 0);
});


test("failed remote sync never marks local records as synced", async () => {
  const writes = [];
  const store = {
    ownerId: "user-1",
    list: async () => [{ id: "local-1", kind: "note", content: "offline note", updatedAt: 1, synced: false, ownerId: "user-1" }],
    put: async record => { writes.push(record); return true; }
  };
  const adapter = {
    pullChanges: async () => [],
    pushChanges: async () => { throw new Error("temporary network failure"); }
  };
  await assert.rejects(() => syncStore(store, adapter), /temporary network failure/);
  assert.deepEqual(writes, []);
});

test("sync refuses to run without an authenticated adapter contract", async () => {
  await assert.rejects(() => syncStore({ list: async () => [] }, null), /authenticated sync adapter/);
});

test("explicit remote rejection keeps every local record unsynced", async () => {
  const writes = [];
  const store = {
    ownerId: "user-1",
    list: async () => [{ id: "note-1", content: "keep offline", updatedAt: 1, synced: false }],
    put: async record => { writes.push(record); return true; }
  };
  const adapter = { pullChanges: async () => [], pushChanges: async () => false };
  await assert.rejects(() => syncStore(store, adapter), /not accepted/);
  assert.deepEqual(writes, []);
});

test("account switch during remote sync aborts before writing under the new owner", async () => {
  const writes = [];
  const store = {
    ownerId: "user-a",
    list: async () => [{ id: "private-a", content: "user A", updatedAt: 1, synced: false }],
    put: async record => { writes.push(record); return true; }
  };
  const adapter = {
    pullChanges: async () => { store.ownerId = "user-b"; return []; },
    pushChanges: async () => { throw new Error("must not push after account switch"); }
  };
  await assert.rejects(() => syncStore(store, adapter), /owner changed/);
  assert.deepEqual(writes, []);
});

test("local persistence failure is reported instead of silently claiming sync success", async () => {
  const store = {
    ownerId: "user-1",
    list: async () => [{ id: "note-1", content: "note", updatedAt: 1, synced: true }],
    put: async () => false
  };
  const adapter = { pullChanges: async () => [], pushChanges: async () => true };
  await assert.rejects(() => syncStore(store, adapter), /Local memory sync state could not be saved/);
});

test("Supabase pull rejects an account switch before assigning downloaded records", async () => {
  let current = { access_token: "token-a", user: { id: "user-a" } };
  const adapter = new SupabaseMemorySyncAdapter({
    url: "https://example.supabase.co",
    publishableKey: "sb_publishable_test",
    auth: { getSession: async () => current },
    fetchImpl: async (_url, options) => {
      assert.equal(options.headers.Authorization, "Bearer token-a");
      current = { access_token: "token-b", user: { id: "user-b" } };
      return { ok: true, json: async () => [{ record: { id: "private-a", content: "A" } }] };
    }
  });
  await assert.rejects(() => adapter.pullChanges(), /account changed/);
});

test("Supabase push uses the same account snapshot for ownership and authorization", async () => {
  let current = { access_token: "token-a", user: { id: "user-a" } };
  let requestBody;
  const adapter = new SupabaseMemorySyncAdapter({
    url: "https://example.supabase.co",
    publishableKey: "sb_publishable_test",
    auth: { getSession: async () => current },
    fetchImpl: async (_url, options) => {
      assert.equal(options.headers.Authorization, "Bearer token-a");
      requestBody = JSON.parse(options.body);
      current = { access_token: "token-b", user: { id: "user-b" } };
      return { ok: true };
    }
  });
  await assert.rejects(
    () => adapter.pushChanges([{ id: "private-a", kind: "note", ownerId: "user-a", updatedAt: 1 }]),
    /account changed/
  );
  assert.equal(requestBody[0].user_id, "user-a");
});
