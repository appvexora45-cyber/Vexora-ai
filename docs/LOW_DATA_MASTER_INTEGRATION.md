# VEXORA Hybrid Master: Low-Data Integration

## Runtime flow

1. `MainActivity.sendMessage` intercepts conversational plugin commands first. Text and STT transcripts pass `InputChannel.TEXT` / `InputChannel.VOICE` to `PluginAutoProvisioner`.
2. Offline commands are resolved locally by `OfflineCommandRegistry` (A–Z intent index), then the existing `OfflineCommandBrain` and `CommandRouter` execute supported Android actions. The registry never executes privileged actions itself; unsupported actions return an honest explanation or use a registered local plugin.
3. Voice transcripts enter the same command pipeline. `WakeWordService` requests `EXTRA_PREFER_OFFLINE`, but offline speech recognition and language packs depend on the device's speech provider; offline STT is not guaranteed on every Android phone. `OfflineSpeechRecognizer`, `OfflineWakeWordListener`, `OfflineActionExecutor`, `OfflineKnowledgeVault`, and `OfflineMacroStore` remain extension contracts for fully local STT, wake word, vault, and macro modules.
4. Other online chat requests sample connectivity, battery, available RAM and the optional daily data budget through `AndroidRuntimeSignalsProvider`.
5. `SmallFirstSelector` chooses SMALL by default, MEDIUM for a normal-detail request on a healthy connection, and FULL only for an explicit detailed request with healthy resources.
6. `LowDataAiClient` re-checks `AutoNetworkRouter` immediately before sending. It sends the existing authenticated Supabase `chat` Edge Function a compact JSON history body compressed with Gzip.
7. The Edge Function decompresses the request, validates the signed-in Supabase user, keeps provider credentials in server secrets, and applies server-enforced output-token ceilings: SMALL 160, MEDIUM 480, FULL 1200.
8. A bounded app-private response cache bypasses the network for eligible repeat prompts. Sensitive, memory-backed, multi-turn, and live/current-information prompts are not cached.
9. Actual compressed request and response bytes are added to `DailyDataBudgetTracker`. The optional budget influences future selector decisions.
10. The plugin host bridge registers built-in current-screen and current-app adapters. External host apps can register their own `HostSurfaceAdapter`; Android does not permit silent UI injection into arbitrary third-party apps.

## Settings and daily data budget

The Settings screen includes **AI Model & Department Routing** for Chat/Coding and an Auto or explicitly selected configured provider. Selection is read and saved through the authenticated Edge Function; provider secrets are never returned to the APK. This preference requires the `user_ai_preferences` migration below.

The Settings screen also allows the user to set an optional daily AI traffic budget in MB. The default daily limit is unset, so the selector does not assume a quota. The host API can configure it too:

```kotlin
val app = application as VexoraApplication
app.dailyDataBudgetTracker.setDailyLimitBytes(100L * 1024L * 1024L) // 100 MiB/day
val remainingPercent = app.dailyDataBudgetTracker.remainingPercent()
```

The tracker resets its usage counter on the device's local calendar day. At 15% or less remaining, `SmallFirstSelector` forces SMALL. The tracker currently measures low-data AI request/response traffic, not every unrelated database, media, speech-recognition, or background request in the app.

## Backend deployment

The client targets the repository's configured `SupabaseConfig.CHAT_FUNCTION`. Apply `supabase/migrations/202612120003_user_ai_preferences.sql` first so per-user department/provider selections have a table protected by row-level security. The `supabase/functions/chat/index.ts` change in this branch adds Gzip decoding and tier-based output limits. Deploy this function to the same Supabase project configured by the app after reviewing the target project:

```bash
supabase functions deploy chat
```

The existing live provider registry is preserved in `supabase/functions/chat/_shared/provider-registry.ts`; it continues to route across the configured Google, OpenAI, Groq, SambaNova, OpenRouter, Cloudflare, Cohere, DeepSeek, Pollinations, Agnes, and Fish Audio adapters. Ensure every key named in that registry's `secretNames` (and `CLOUDFLARE_ACCOUNT_ID`) remains configured as server-side secrets. Never put provider keys in Android source, build config, or APK. The client sends only the user's short-lived Supabase access token and the public Supabase publishable key.

## Verification scope

Android CI runs Deno type-checking for the chat Edge Function, all app/plugin/module unit tests, Android lint, debug APK assembly, and unsigned release assembly for PRs targeting `integration/hybrid-master`. A green workflow is required before calling the integration verified. Supabase Edge Function deployment and a real authenticated end-to-end request still require the intended Supabase project and its server-side secrets.