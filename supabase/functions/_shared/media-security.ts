export type ProviderMedia = { data: string; mime: string };

export function validateProviderMediaUrl(raw: string): URL {
  let parsed: URL;
  try { parsed = new URL(raw); } catch { throw new Error("Provider returned an invalid media URL."); }
  const host = parsed.hostname.toLowerCase().replace(/^\[|\]$/g, "");
  const ipv4 = /^(\d{1,3}\.){3}\d{1,3}$/.test(host);
  const ipv6 = host.includes(":");
  const privateIpv4 = ipv4 && (() => {
    const octets = host.split(".").map(Number);
    return octets.some(n => n > 255) || octets[0] === 10 || octets[0] === 127 ||
      (octets[0] === 169 && octets[1] === 254) || (octets[0] === 172 && octets[1] >= 16 && octets[1] <= 31) ||
      (octets[0] === 192 && octets[1] === 168) || octets[0] === 0;
  })();
  if (parsed.protocol !== "https:" || parsed.username || parsed.password ||
      (parsed.port !== "" && parsed.port !== "443") || ipv6 || privateIpv4 ||
      host === "localhost" || host.endsWith(".localhost") || host.endsWith(".local") ||
      host.endsWith(".internal") || host.endsWith(".test") || host.endsWith(".invalid") ||
      host === "metadata.google.internal") {
    throw new Error("Provider returned an unsafe media URL.");
  }
  return parsed;
}

export function toBase64(bytes: Uint8Array): string {
  let binary = "";
  const chunk = 0x8000;
  for (let offset = 0; offset < bytes.length; offset += chunk) {
    binary += String.fromCharCode(...bytes.subarray(offset, Math.min(offset + chunk, bytes.length)));
  }
  return btoa(binary);
}

export async function readProviderMedia(
  rawUrl: string,
  expectedPrefix: string,
  maxBytes: number,
  fetcher: typeof fetch = fetch,
): Promise<ProviderMedia> {
  let url = validateProviderMediaUrl(rawUrl);
  let response: Response;
  for (let redirects = 0; ; redirects++) {
    response = await fetcher(url.toString(), { signal: AbortSignal.timeout(55000), redirect: "manual" });
    if (![301, 302, 303, 307, 308].includes(response.status)) break;
    if (redirects >= 3) throw new Error("Provider media URL redirected too many times.");
    const location = response.headers.get("location");
    if (!location) throw new Error("Provider media redirect did not include a location.");
    url = validateProviderMediaUrl(new URL(location, url).toString());
  }
  if (!response.ok) throw new Error("Provider media download failed.");
  const mime = response.headers.get("content-type")?.split(";")[0].trim().toLowerCase() ?? "";
  if (!mime.startsWith(expectedPrefix)) throw new Error("Provider returned an unexpected media type.");
  const declaredLength = Number(response.headers.get("content-length") ?? 0);
  if (declaredLength > maxBytes) throw new Error("Generated media is too large to download.");
  if (!response.body) throw new Error("Provider media response was empty.");
  const reader = response.body.getReader();
  const chunks: Uint8Array[] = [];
  let total = 0;
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      total += value.byteLength;
      if (total > maxBytes) {
        await reader.cancel();
        throw new Error("Generated media is too large to download.");
      }
      chunks.push(value);
    }
  } finally {
    reader.releaseLock();
  }
  if (!total) throw new Error("Generated media is empty.");
  const bytes = new Uint8Array(total);
  let offset = 0;
  for (const chunk of chunks) { bytes.set(chunk, offset); offset += chunk.byteLength; }
  return { data: toBase64(bytes), mime };
}
