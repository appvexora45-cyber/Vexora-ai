import { mapGeminiFailure } from "./error-mapping.ts";

Deno.test("Gemini invalid request remains HTTP 400", () => {
  const result = mapGeminiFailure(400);
  if (result.status !== 400 || result.code !== "GEMINI_INVALID_REQUEST") throw new Error(JSON.stringify(result));
});

Deno.test("Gemini quota errors remain retryable HTTP 429", () => {
  const result = mapGeminiFailure(429);
  if (result.status !== 429 || result.code !== "GEMINI_RATE_LIMITED") throw new Error(JSON.stringify(result));
});

Deno.test("Gemini authentication failures stay server-side configuration errors", () => {
  const result = mapGeminiFailure(403);
  if (result.status !== 503 || result.code !== "GEMINI_AUTH_UNAVAILABLE") throw new Error(JSON.stringify(result));
});

Deno.test("unexpected Gemini upstream errors are masked as 502", () => {
  const result = mapGeminiFailure(500);
  if (result.status !== 502 || result.code !== "GEMINI_UPSTREAM_ERROR") throw new Error(JSON.stringify(result));
});
