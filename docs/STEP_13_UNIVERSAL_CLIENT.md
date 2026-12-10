# Step 13 — Universal VEXORA client (foundation)

This slice adds an independent browser/PWA client under `web/`. It does not replace, move, or change the Kotlin Android app or its plugin modules.

## Included in this foundation

- Responsive phone, tablet, foldable-width, and desktop layout.
- PWA manifest and service worker that cache the application shell for offline reopening.
- Runtime capability detection for iOS/iPadOS Safari, Android browsers, and desktop browsers.
- Explicit browser limitation reporting: native Android Accessibility automation is never advertised as available in Web/iOS.
- Browser-local notes, conversation history, and mood/language/voice preferences using IndexedDB with a localStorage fallback.
- A pluggable memory sync contract with last-update merge behavior; no remote sync provider or credentials are configured yet.
- Browser persona/mood starter engine and safe command parser/dispatcher.
- Web Speech API output and optional SpeechRecognition input.
- Permission-gated camera and screen-share previews with track cleanup.
- Node built-in unit tests and a dedicated cross-platform CI workflow.

## Run locally

Use Node.js 22 and serve the folder over localhost (service workers and camera/screen APIs require a secure context):

```sh
cd web
npm test
npm run check
python3 -m http.server 4173
```

Open `http://localhost:4173`. For an installed PWA, deploy the `web/` directory to HTTPS. On iPhone/iPad, open the HTTPS site in Safari and choose Share → Add to Home Screen. On Android/desktop, use the browser's Install option when offered.

## Current limitations / next slices

- This is the cross-platform client foundation, not feature parity with the Android app.
- Authenticated cloud sync, Supabase policy/schema alignment, and conflict/retry handling need a dedicated integration slice.
- Real AI model/API streaming, media generation services, and shared conversation history need secure backend endpoints; browser code must not embed provider secrets.
- iOS Safari support for screen capture and speech recognition varies; capability detection and graceful fallback are intentional.
- Android Accessibility, phone calls/SMS, app launching, and other OS-level automation remain native-app-only.
- Validate camera, screen sharing, PWA install, and offline behavior on physical iPhone, Android, and desktop browsers before calling universal support complete.
