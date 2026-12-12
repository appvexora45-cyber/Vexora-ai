import { assert, assertEquals, assertRejects } from "jsr:@std/assert";
import { clearProviderCooldownsForTest, getProviderRegistry, routeChat } from "./provider-registry.ts";

const emptyTools = { functionDeclarations: [] };
const messages = [{ role: "user", parts: [{ text: "Hello" }] }];
const system = "You are VEXORA.";

function setSecret(name: string, value: string | null) {
  if (value === null) Deno.env.delete(name);
  else Deno.env.set(name, value);
}

Deno.test("Gemini's two key slots stay one provider and fail over to OpenRouter Free", async () => {
  const names = ["GEMINI_API_KEY_LITE", "GEMINI_API_KEY_2", "OPENROUTER_API_KEY_6"];
  const old = names.map(name => Deno.env.get(name) ?? null);
  const originalFetch = globalThis.fetch;
  let geminiCalls = 0;
  try {
    setSecret(names[0], "test-gemini-one");
    setSecret(names[1], "test-gemini-two");
    setSecret(names[2], "test-openrouter");
    globalThis.fetch = (async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("generativelanguage.googleapis.com")) {
        geminiCalls++;
        return new Response(JSON.stringify({ error: { message: "rate limited" } }), { status: 429 });
      }
      return new Response(JSON.stringify({ choices: [{ message: { content: "OpenRouter free backup reply" } }] }), { status: 200 });
    }) as typeof fetch;
    const result = await routeChat({ department: "chat", preferredProvider: "auto", system, messages, tools: emptyTools });
    assertEquals(geminiCalls, 2);
    assertEquals(result.provider, "openrouter");
    assertEquals(result.reply, "OpenRouter free backup reply");
    assertEquals(result.fallbacks.length, 2);
    const google = getProviderRegistry().find(item => item.id === "google");
    assert(google?.active);
    assertEquals(google?.secret_names.length, 2);
  } finally {
    clearProviderCooldownsForTest();
    globalThis.fetch = originalFetch;
    names.forEach((name, index) => setSecret(name, old[index]));
  }
});

Deno.test("coding department rejects chat-only providers instead of cross-department fallback", async () => {
  const old = Deno.env.get("GROQ_API_KEY_4") ?? null;
  try {
    setSecret("GROQ_API_KEY_4", "test-groq");
    await assertRejects(
      () => routeChat({ department: "coding", preferredProvider: "groq", system, messages, tools: emptyTools }),
      Error,
      "not compatible"
    );
  } finally {
    setSecret("GROQ_API_KEY_4", old);
  }
});

Deno.test("paid providers are excluded from automatic routing but can be explicitly selected", async () => {
  const old = Deno.env.get("VEXORA_AI_OPENAI_3") ?? null;
  const originalFetch = globalThis.fetch;
  let calls = 0;
  try {
    setSecret("VEXORA_AI_OPENAI_3", "test-openai");
    globalThis.fetch = (async () => {
      calls++;
      return new Response(JSON.stringify({ output_text: "Explicit OpenAI selection" }), { status: 200 });
    }) as typeof fetch;
    await assertRejects(
      () => routeChat({ department: "chat", preferredProvider: "auto", system, messages, tools: emptyTools }),
      Error,
      "No compatible AI provider"
    );
    assertEquals(calls, 0);
    const result = await routeChat({ department: "chat", preferredProvider: "openai", system, messages, tools: emptyTools });
    assertEquals(result.provider, "openai");
    assertEquals(calls, 1);
  } finally {
    globalThis.fetch = originalFetch;
    setSecret("VEXORA_AI_OPENAI_3", old);
  }
});


Deno.test("code-fix mode selects the dedicated free Flint fixer", async () => {
  const old = Deno.env.get("OPENROUTER_API_KEY_6") ?? null;
  const originalFetch = globalThis.fetch;
  try {
    setSecret("OPENROUTER_API_KEY_6", "test-openrouter");
    globalThis.fetch = (async () => new Response(
      JSON.stringify({ choices: [{ message: { content: "Fixed code safely." } }] }),
      { status: 200 }
    )) as typeof fetch;
    const result = await routeChat({ department: "coding", preferredProvider: "auto", taskMode: "code_fix", system, messages, tools: emptyTools });
    assertEquals(result.provider, "openrouter");
    assertEquals(result.model, "recursive/flint-v1.1:free");
    const fixer = getProviderRegistry().find(item => item.id === "openrouter");
    assertEquals((fixer as any)?.coding_role, "code_fixer");
  } finally {
    globalThis.fetch = originalFetch;
    setSecret("OPENROUTER_API_KEY_6", old);
  }
});

Deno.test("the 12 registered API-key slots are unique and slots 13-15 remain reserved", async () => {
  const registry = getProviderRegistry();
  const apiKeyNames = registry.flatMap((provider) => provider.secret_names)
    .filter((name) => name !== "CLOUDFLARE_ACCOUNT_ID");
  assertEquals(apiKeyNames.length, 12);
  assertEquals(new Set(apiKeyNames).size, 12);

  const catalogText = await Deno.readTextFile(new URL("../../model-catalog.json", import.meta.url));
  const catalog = JSON.parse(catalogText);
  assertEquals(catalog.total_slots, 15);
  assertEquals(catalog.slots.length, 15);
  for (const slotNumber of [13, 14, 15]) {
    const slot = catalog.slots.find((item: { slot: number }) => item.slot === slotNumber);
    assertEquals(slot?.status, "reserved");
    assertEquals(slot?.enabled, false);
    assertEquals(slot?.secret_name, null);
  }

  const fish = registry.find((provider) => provider.id === "fish_audio");
  const fishCatalog = catalog.providers.find((provider: { provider: string }) => provider.provider === "fish_audio");
  assertEquals((fish?.model_ids as Record<string, string> | undefined)?.["voice"], fishCatalog?.models?.voice);
});

Deno.test("rate-limited provider key is cooled down and skipped on the next request", async () => {
  clearProviderCooldownsForTest();
  const names = ["GEMINI_API_KEY_LITE", "GEMINI_API_KEY_2", "OPENROUTER_API_KEY_6"];
  const old = names.map(name => Deno.env.get(name) ?? null);
  const originalFetch = globalThis.fetch;
  let geminiCalls = 0;
  try {
    names.forEach((name, index) => setSecret(name, "cooldown-test-" + index));
    globalThis.fetch = (async (input: RequestInfo | URL) => {
      if (String(input).includes("generativelanguage.googleapis.com")) {
        geminiCalls++;
        return new Response(JSON.stringify({ error: { message: "rate limited" } }), { status: 429 });
      }
      return new Response(JSON.stringify({ choices: [{ message: { content: "backup reply" } }] }), { status: 200 });
    }) as typeof fetch;
    const first = await routeChat({ department: "chat", preferredProvider: "auto", system, messages, tools: emptyTools });
    assertEquals(first.provider, "openrouter");
    assertEquals(geminiCalls, 2);
    const second = await routeChat({ department: "chat", preferredProvider: "auto", system, messages, tools: emptyTools });
    assertEquals(second.provider, "openrouter");
    assertEquals(geminiCalls, 2);
    assert(second.fallbacks.includes("google: cooldown"));
    const google = getProviderRegistry().find(item => item.id === "google");
    assertEquals(google?.status, "cooldown");
    assertEquals((google as any)?.cooldown_reason, "rate_limited");
  } finally {
    globalThis.fetch = originalFetch;
    names.forEach((name, index) => setSecret(name, old[index]));
  }
});

Deno.test("provider daily quota and admin disable controls are enforced before network calls", async () => {
  const names = ["GEMINI_API_KEY_LITE", "GEMINI_API_KEY_2", "GROQ_API_KEY_4", "OPENROUTER_API_KEY_6"];
  const old = names.map(name => Deno.env.get(name) ?? null);
  const originalFetch = globalThis.fetch;
  const called: string[] = [];
  try {
    names.forEach((name, index) => setSecret(name, "control-test-" + index));
    globalThis.fetch = (async (input: RequestInfo | URL) => {
      const url = String(input);
      called.push(url);
      if (url.includes("generativelanguage.googleapis.com")) {
        return new Response(JSON.stringify({ candidates: [{ content: { parts: [{ text: "Gemini" }] } }] }), { status: 200 });
      }
      return new Response(JSON.stringify({ choices: [{ message: { content: "Backup" } }] }), { status: 200 });
    }) as typeof fetch;

    const quotaFallback = await routeChat({
      department: "chat", preferredProvider: "auto", system, messages, tools: emptyTools,
      providerControls: { google: { enabled: true, daily_request_limit: 1 } },
      usageToday: { google: 1 },
    });
    assertEquals(quotaFallback.provider, "groq");
    assertEquals(called.some(url => url.includes("generativelanguage.googleapis.com")), false);

    called.length = 0;
    const disabledFallback = await routeChat({
      department: "chat", preferredProvider: "auto", system, messages, tools: emptyTools,
      providerControls: { google: { enabled: false }, groq: { enabled: false } },
    });
    assertEquals(disabledFallback.provider, "openrouter");
    assertEquals(called.some(url => url.includes("generativelanguage.googleapis.com") || url.includes("api.groq.com")), false);
  } finally {
    globalThis.fetch = originalFetch;
    names.forEach((name, index) => setSecret(name, old[index]));
  }
});

Deno.test("Gemini Lite server model override is used without adding another API-key slot", async () => {
  const names = ["GEMINI_API_KEY_LITE", "GEMINI_API_KEY_2", "GEMINI_MODEL_LITE"];
  const old = names.map(name => Deno.env.get(name) ?? null);
  const originalFetch = globalThis.fetch;
  let requestedUrl = "";
  try {
    setSecret(names[0], "test-gemini-lite");
    setSecret(names[1], null);
    setSecret(names[2], "gemini-lite-test-model");
    clearProviderCooldownsForTest();
    globalThis.fetch = (async (input: RequestInfo | URL) => {
      requestedUrl = String(input);
      return new Response(JSON.stringify({
        candidates: [{ content: { parts: [{ text: "Gemini Lite override reply" }] } }]
      }), { status: 200 });
    }) as typeof fetch;
    const result = await routeChat({
      department: "chat", preferredProvider: "google", system, messages, tools: emptyTools
    });
    assertEquals(result.model, "gemini-lite-test-model");
    assert(requestedUrl.includes("/models/gemini-lite-test-model:generateContent"));
    assertEquals(result.reply, "Gemini Lite override reply");
  } finally {
    clearProviderCooldownsForTest();
    globalThis.fetch = originalFetch;
    names.forEach((name, index) => setSecret(name, old[index]));
  }
});
