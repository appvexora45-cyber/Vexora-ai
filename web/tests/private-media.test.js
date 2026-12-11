import test from "node:test";
import assert from "node:assert/strict";
import { createPrivateMediaUrl, uploadPrivateMedia } from "../src/core/private-media.js";

const auth = { getSession: async () => ({ user: { id: "user-123" } }), getAccessToken: async () => "jwt" };

test("private media upload uses owner/device-scoped object path and short-lived URL", async () => {
  const calls = [];
  const fetchImpl = async (url, options) => {
    calls.push({ url, options });
    return calls.length === 1 ? new Response("", { status: 200 }) : Response.json({ signedURL: "/object/sign/private/token" });
  };
  const result = await uploadPrivateMedia({
    url: "https://example.supabase.co", publishableKey: "public", auth, deviceId: "device-123",
    blob: new Blob(["image"], { type: "image/png" }), fetchImpl,
    cryptoImpl: { randomUUID: () => "file-123" }
  });
  assert.equal(result.stored, true);
  assert.equal(result.objectPath, "user-123/device-123/file-123.png");
  assert.equal(result.signedUrl, "https://example.supabase.co/object/sign/private/token");
  assert.match(calls[0].url, /user-123\/device-123\/file-123\.png$/);
  assert.equal(JSON.parse(calls[1].options.body).expiresIn, 300);
});

test("signed URL refresh rejects another user's object path", async () => {
  await assert.rejects(createPrivateMediaUrl({
    url: "https://example.supabase.co", publishableKey: "public", auth,
    objectPath: "other-user/device-123/file.png", fetchImpl: async () => { throw new Error("must not fetch"); }
  }), /does not belong/);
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
