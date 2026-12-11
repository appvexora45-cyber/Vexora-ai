// Copy to config.js and set same-origin HTTPS backend routes.
// Never put model-provider API keys or Supabase service-role keys in this file.
window.VEXORA_CONFIG = Object.freeze({
  assistantEndpoint: "/api/assistant",
  mediaGenerationEndpoint: "/api/media/generate",
  memorySyncEndpoint: "/api/memory"
});
