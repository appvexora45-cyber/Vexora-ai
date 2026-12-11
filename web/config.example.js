// Copy to config.js. Supabase publishable keys are public client keys.
// Never add GEMINI_API_KEY, sb_secret_*, or service_role keys to browser code.
window.VEXORA_CONFIG = Object.freeze({
  supabaseUrl: "https://YOUR_PROJECT_REF.supabase.co",
  supabasePublishableKey: "sb_publishable_YOUR_PUBLIC_KEY",
  assistantEndpoint: "https://YOUR_PROJECT_REF.supabase.co/functions/v1/chat",
  mediaGenerationEndpoint: "https://YOUR_PROJECT_REF.supabase.co/functions/v1/media"
});
