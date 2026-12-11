import test from "node:test";
import assert from "node:assert/strict";
import { createPrivateMediaUrl, downloadPrivateMedia, uploadPrivateMedia } from "../src/core/private-media.js";

const auth = { getSession: async () => ({ user: { id: "user-123" } }), getAccessToken: async () => "jwt" };

test("private media upload uses owner/device-scoped path and short-lived URL", async () => {
  const calls = [];
  const fetchImpl = async (url, options) => {
    calls.push({ url, options });
    return calls.length === 1 ? new Response("", { status: 200 }) : Response.json({ signedURL: "/storage/v1/object/sign/private/token" });
  };
  const result = await uploadPrivateMedia({
    url: "https://example.supabase.co", publishableKey: "public", auth, deviceId: "device-123",
    blob: new Blob(["image"], { type: "image/png" }), fetchImpl,
    cryptoImpl: { randomUUID: () => "file-123" }
  });
  assert.equal(result.stored, true);
  assert.equal(result.objectPath, "user-123/device-123/file-123.png");
  assert.equal(result.signedUrl, "https://example.supabase.co/storage/v1/object/sign/private/token");
  assert.match(calls[0].url, /user-123\/device-123\/file-123\.png$/);
  assert.equal(JSON.parse(calls[1].options.body).expiresIn, 300);
});

test("signed URL refresh rejects foreign users, malformed paths, and traversal", async () => {
  for (const objectPath of ["other-user/device-123/file.png", "user-123/../file.png", "user-123/device-123/a/b.png"]) {
    await assert.rejects(createPrivateMediaUrl({
      url: "https://example.supabase.co", publishableKey: "public", auth, objectPath,
      fetchImpl: async () => { throw new Error("must not fetch"); }
    }));
  }
});

test("signed URL lifetime is capped at fifteen minutes", async () => {
  let ttl;
  await createPrivateMediaUrl({
    url: "https://example.supabase.co", publishableKey: "public", auth,
    objectPath: "user-123/device-123/file.png", deviceId: "device-123",
    expiresIn: 99999,
    fetchImpl: async (_url, options) => { ttl = JSON.parse(options.body).expiresIn; return Response.json({ signedURL: "/signed/file" }); }
  });
  assert.equal(ttl, 900);
});

test("download refreshes a signed URL and returns private bytes", async () => {
  const calls = [];
  const result = await downloadPrivateMedia({
    url: "https://example.supabase.co", publishableKey: "public", auth,
    objectPath: "user-123/device-123/file.png", deviceId: "device-123",
    fetchImpl: async (url, options) => {
      calls.push({ url, options });
      return calls.length === 1
        ? Response.json({ signedURL: "/signed/file" })
        : new Response(new Blob(["private image"], { type: "image/png" }), { status: 200 });
    }
  });
  assert.equal(result.blob.size, 13);
  assert.equal(result.mimeType, "image/png");
  assert.equal(calls[1].url, "https://example.supabase.co/signed/file");
});

test("network loss queues the binary locally without exposing a public URL", async () => {
  let queued;
  const result = await uploadPrivateMedia({
    url: "https://example.supabase.co", publishableKey: "public", auth, deviceId: "device-123",
    blob: new Blob(["voice"], { type: "audio/webm" }),
    fetchImpl: async () => { throw new TypeError("offline"); },
    offlineStore: async item => { queued = item; },
    cryptoImpl: { randomUUID: () => "voice-123" }, kind: "voice"
  });
  assert.equal(result.queued, true);
  assert.equal(queued.blob.size, 5);
  assert.equal("signedUrl" in result, false);
});

test("offline media flush preserves another account's encrypted queue items", async () => {
  const foreignPath = "user-2/device-123/foreign.png";
  const ownPath = "user-123/device-123/own.png";
  const removed = [];
  const uploadedUrls = [];
  const result = await (await import("../src/core/private-media.js")).flushOfflineMedia({
    url: "https://example.supabase.co",
    publishableKey: "public",
    auth,
    deviceId: "device-123",
    listOfflineMedia: async () => [
      { objectPath: foreignPath, userId: "user-2", deviceId: "device-123", kind: "image", blob: new Blob(["foreign"], { type: "image/png" }) },
      { objectPath: ownPath, userId: "user-123", deviceId: "device-123", kind: "image", blob: new Blob(["own"], { type: "image/png" }) }
    ],
    removeOfflineMedia: async path => { removed.push(path); },
    cryptoImpl: { randomUUID: () => "uploaded-own" },
    fetchImpl: async (url, options) => {
      uploadedUrls.push(url);
      return uploadedUrls.length === 1
        ? new Response("", { status: 200 })
        : Response.json({ signedURL: "/signed/own" });
    }
  });
  assert.equal(result, 1);
  assert.deepEqual(removed, [ownPath]);
  assert.equal(uploadedUrls.length, 2);
  assert.equal(uploadedUrls.some(url => url.includes("user-2")), false);
});
