# Step 13 — Universal VEXORA client and Supabase backend

The browser/PWA client lives in `web/` and is isolated from the Kotlin Android application and its Step 1–12 modules.

## Implemented client foundation

- Responsive phone, tablet, foldable-width and desktop layout, PWA manifest and offline app-shell caching.
- iOS/iPadOS, Android browser/native-bridge and desktop capability detection with safe fallbacks for Android-only actions.
- Local-first IndexedDB storage with localStorage fallback for notes, bounded conversation history and preferences.
- Supabase email/password sign-up, sign-in, token refresh and sign-out using the project's public publishable key.
- Authenticated browser chat requests to the `chat` Edge Function; Gemini credentials remain server-side.
- Authenticated image/video generation through the `media` Edge Function. Browser voice preview uses Web Speech synthesis; audio-file generation is not enabled by the current media function.
- Cross-device memory sync through `public.universal_memory_records`, with authenticated-user ownership, RLS policies and explicit Data API grants.
- Permission-gated camera and screen-share previews, speech input/output, plus browser-only safe fallbacks.
- Node tests and CI syntax checks. Android CI continues to run tests, lint and debug assembly separately.

## Supabase project

The VEXORA AI project is `rykwytouxvwbguhoebiq` in `ap-south-1`. The web client configuration in `web/config.js` contains only the HTTPS project URL and a public publishable key. It contains no Gemini key, Supabase secret key, or service-role key.

Database table:
- `public.universal_memory_records`: per-user browser notes, conversation records and preferences.
- Primary key: `(user_id, id)`; JSON record payload and update timestamps support cross-device merge.
- RLS is enabled. SELECT/INSERT/UPDATE/DELETE policies restrict every row to `auth.uid() = user_id`.
- Authenticated Data API grants are explicit because new public tables are not automatically exposed by current Supabase defaults.

Existing `chats`, `messages`, and `memory_entries` tables and the existing `chat`, `media`, and `vexora-ai` Edge Functions were inspected and preserved.

## Required server-side configuration

The Edge Functions expect a Gemini provider secret named `GEMINI_API_KEY` in Supabase Edge Function secrets. This secret must be configured in Supabase Dashboard and must never be copied into `web/config.js`, Android resources, or GitHub source. The current connected Supabase tools do not expose secret-management or function-invocation actions, so the secret's live availability and provider requests cannot be verified from this code workflow.

Supabase Auth email confirmation and leaked-password protection should be reviewed in the Dashboard. The project advisor currently reports leaked-password protection disabled.

## Run locally

Requires Node.js 22:

```sh
npm --prefix web run check
npm --prefix web test
python3 -m http.server 4173 --directory web
```

Open `http://localhost:4173`. Supabase Auth, Edge Functions, PWA installation, camera and screen-share APIs require HTTPS when deployed.

## Remaining production validation

- Configure/confirm `GEMINI_API_KEY` in Supabase Edge Function secrets; test signed-in chat, image generation and video generation with a real account.
- Configure Auth email/redirect URLs for the deployed web origin and verify email-confirmation behavior.
- Test sign-up/sign-in/sign-out, token refresh, memory sync and user-to-user isolation on two browsers/devices.
- Physical-device validation remains required on iPhone/iPad Safari, Android Chrome and desktop browsers. iOS speech recognition and screen sharing vary by OS/browser.
- Browser mode cannot perform Android Accessibility clicks, calls, SMS, app launch or privileged OS automation.
- No release APK is generated in this step. Android debug assembly is CI verification only; the final APK remains deferred until the planned implementation and device tests are complete.
