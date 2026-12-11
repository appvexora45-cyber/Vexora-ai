# Step 13 — Universal VEXORA client

The browser/PWA client lives in `web/` and is isolated from the Kotlin Android application and its Step 1–12 modules.

## Implemented client foundation

- Responsive phone, tablet, foldable-width and desktop layout.
- PWA manifest, install affordances and versioned offline app-shell caching.
- Runtime detection for iOS/iPadOS (including touch iPadOS reporting as Mac), Android browsers and desktop browsers.
- Explicit browser-only fallback: Android Accessibility, native app launching, SMS/calls and other privileged OS actions are not exposed as browser capabilities.
- Local-first IndexedDB storage with localStorage fallback for notes, bounded conversation history and mood/language/voice preferences.
- Pluggable memory sync transport contract with authenticated HTTP adapter, incremental pull, batched push and last-write-wins merge. The backend must enforce authentication, user ownership, encryption at rest and row-level authorization. No service key is shipped to the browser.
- Persona and command starter engine, speech synthesis and optional SpeechRecognition.
- Permission-gated camera and screen-share previews with media-track cleanup.
- Optional assistant endpoint integration with local fallback, plus picture/audio/video generation preview, download and share workflows through a trusted backend.
- Node test suite and CI workflow for web syntax/core tests; Android CI remains separate and continues to run unit tests, lint and debug assembly.

## Configure real AI, media and sync services

Copy `web/config.example.js` to `web/config.js` and configure same-origin HTTPS routes:
- `/api/assistant`: POST JSON `{ message, history, mood }`; returns `{ reply, mood? }`.
- `/api/media/generate`: POST JSON `{ kind: image|audio|video, prompt }`; returns `{ kind, url, mimeType?, filename? }` with an HTTPS media URL.
- `/api/memory`: GET `?since=<unix-ms>` returns `{ records: [...] }`; PUT `{ records: [...] }` persists changes for the authenticated user.

An optional `getSessionToken()` function in `config.js` supplies a short-lived user session token. Never put model-provider API keys or Supabase service-role keys in client JavaScript. Server endpoints must validate input, enforce per-user access, apply rate limits, and return only user-authorized data. The adapter contracts are in `web/src/core/providers.js`; no production backend/auth provider is deployed or configured by this change.

## Run locally

Requires Node.js 22. From the repository root:

```sh
npm --prefix web run check
npm --prefix web test
python3 -m http.server 4173 --directory web
```

Open `http://localhost:4173`. For PWA installation and camera/screen APIs, deploy to HTTPS. On iPhone/iPad, open the site in Safari and use Share → Add to Home Screen. On Android, use Chrome's Install/Add to Home Screen option. On Windows/macOS/Linux, use a supported desktop browser and its Install option.

## Platform limitations and remaining release validation

- iOS Safari's SpeechRecognition and screen capture availability varies by OS version and browser; the UI must fall back to typing and explain unavailable screen sharing.
- Camera, speech and screen-share permissions require a secure context (HTTPS or localhost) and explicit user gesture.
- Browser mode cannot perform Android Accessibility screen clicks, calls, SMS, app launch or other privileged device automation.
- Android Room/DataStore remain the native persistence layer. A future Android sync adapter must implement the same record envelope and conflict policy; no native storage migration is performed by this web module.
- Real assistant/media/sync functionality requires the trusted backend routes above. The current client includes secure transport contracts and UI integration, not a deployed model provider, account system or Supabase schema.
- Physical-device validation is still required on iPhone/iPad Safari, Android Chrome, and desktop Chrome/Edge/Firefox/Safari. PWA install, offline shell, permission prompts, generated media playback/download/share and multi-device conflict behavior must be tested before claiming production universal parity.

## Verification

```sh
npm --prefix web run check
npm --prefix web test
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

The APK artifact workflow is manual-only; Android debug assembly remains a CI verification step. Do not produce a release APK until the full planned implementation and device testing are approved.
