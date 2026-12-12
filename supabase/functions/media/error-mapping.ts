export type GeminiFailure = { status: number; code: string; message: string };

/** Maps upstream Gemini failures to stable, non-sensitive client responses. */
export function mapGeminiFailure(status: number): GeminiFailure {
  if (status === 400) {
    return { status: 400, code: "GEMINI_INVALID_REQUEST", message: "Gemini rejected the media request. Check the model and request parameters." };
  }
  if (status === 429) {
    return { status: 429, code: "GEMINI_RATE_LIMITED", message: "Gemini request quota is exhausted. Try again later." };
  }
  if (status === 401 || status === 403) {
    return { status: 503, code: "GEMINI_AUTH_UNAVAILABLE", message: "Gemini credentials or model access are not configured correctly." };
  }
  return { status: 502, code: "GEMINI_UPSTREAM_ERROR", message: "Gemini media provider request failed." };
}
