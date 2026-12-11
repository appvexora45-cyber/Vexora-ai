import test from "node:test";
import assert from "node:assert/strict";
import { safePayload } from "../src/core/continuity.js";

test("sensitive credentials are rejected", () => {
  assert.throws(() => safePayload("note", "password: secret123"), /Sensitive credentials/);
  assert.throws(() => safePayload("note", "OTP=123456"), /Sensitive credentials/);
  assert.throws(() => safePayload("note", "4111111111111111"), /Sensitive credentials/);
});
