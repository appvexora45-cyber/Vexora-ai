import test from "node:test";
import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import vm from "node:vm";

async function loadWorker({ cachedShell = null, fetchImpl = async () => { throw new Error("offline"); } } = {}) {
  const source = await readFile(new globalThis.URL("../sw.js", import.meta.url), "utf8");
  const handlers = {};
  const records = new Map();
  if (cachedShell) records.set("./index.html", cachedShell);
  const cache = {
    addAll: async () => {},
    put: async (key, value) => records.set(typeof key === "string" ? key : key.url, value)
  };
  const caches = {
    open: async () => cache,
    keys: async () => ["vexora-web-shell-v3"],
    delete: async () => true,
    match: async key => records.get(typeof key === "string" ? key : key.url) ?? null
  };
  const self = {
    location: { origin: "https://vexora.test" },
    clients: { claim: async () => {} },
    skipWaiting: () => {},
    addEventListener: (name, handler) => { handlers[name] = handler; }
  };
  vm.runInNewContext(source, { self, caches, fetch: fetchImpl, URL: globalThis.URL, Response: globalThis.Response, Promise: globalThis.Promise });
  return { handlers };
}

test("offline navigation falls back to the cached app shell", async () => {
  const worker = await loadWorker({ cachedShell: new globalThis.Response("cached app shell") });
  let pending;
  worker.handlers.fetch({
    request: { method: "GET", url: "https://vexora.test/chat", mode: "navigate" },
    respondWith: promise => { pending = promise; }
  });
  const response = await pending;
  assert.equal(response.status, 200);
  assert.equal(await response.text(), "cached app shell");
});

test("an uncached offline asset returns 503 instead of HTML", async () => {
  const worker = await loadWorker();
  let pending;
  worker.handlers.fetch({
    request: { method: "GET", url: "https://vexora.test/src/missing.js", mode: "same-origin" },
    respondWith: promise => { pending = promise; }
  });
  const response = await pending;
  assert.equal(response.status, 503);
  assert.match(response.headers.get("content-type"), /text\/plain/);
  assert.match(await response.text(), /unavailable offline/i);
});
