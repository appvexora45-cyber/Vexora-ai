import test from "node:test";
import assert from "node:assert/strict";
import { safePayload, makeCode, deviceId } from "../src/core/continuity.js";

test("text handoff payloads are bounded and typed", () => {
  assert.deepEqual(safePayload("note", "  hello  "), { text: "hello" });
  assert.throws(() => safePayload("note", "  "), /empty or too large/);
  assert.throws(() => safePayload("note", "x".repeat(4001)), /empty or too large/);
});

test("links and media require HTTPS URLs", () => {
  assert.deepEqual(safePayload("link", "https://example.com/path"), { url: "https://example.com/path" });
  assert.throws(() => safePayload("link", "javascript:alert(1)"), /HTTPS/);
  assert.throws(() => safePayload("image", "data:image/png;base64,AAAA"), /HTTPS/);
});

test("handoff type is allow-listed", () => {
  assert.throws(() => safePayload("executable", "run this"), /Unsupported/);
});

test("pairing codes are ten characters and use the supplied CSPRNG", () => {
  const crypto = { getRandomValues(bytes) { bytes.fill(35); return bytes; } };
  assert.equal(makeCode(crypto), "ZZZZZZZZZZ");
});

test("device identifiers are stable in the supplied storage", () => {
  const values = new Map();
  const storage = { getItem: key => values.get(key) ?? null, setItem: (key, value) => values.set(key, value) };
  const crypto = { getRandomValues(bytes) { bytes.fill(7); return bytes; } };
  const first = deviceId(storage, crypto);
  assert.equal(first, "07070707070707070707070707070707");
  assert.equal(deviceId(storage, crypto), first);
});

test("sensitive credentials are rejected", () => {
  assert.throws(() => safePayload("note", "password: secret123"), /Sensitive credentials/);
  assert.throws(() => safePayload("note", "OTP=123456"), /Sensitive credentials/);
  assert.throws(() => safePayload("note", "4111111111111111"), /Sensitive credentials/);
});
