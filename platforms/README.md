# VEXORA platform applications

VEXORA uses one account and one Supabase backend, with a frontend optimized for each device class.

| Experience | Implementation | Target |
| --- | --- | --- |
| Android phone | Existing Kotlin + Jetpack Compose app in `app/` | Android 8.0+ |
| Android tablet | Existing Android APK runs on tablets; dedicated tablet layout is not yet implemented/verified | Android tablets (layout follow-up) |
| iPhone | Native SwiftUI client in `ios/` | iOS 17+ |
| iPad | Same native SwiftUI target with a wide-screen split layout | iPadOS 17+ |
| Desktop | Electron shell in `desktop/` loading the responsive web client | Windows, macOS, Linux |
| Web | Existing responsive browser/PWA client in `web/` | Modern browsers |

The Android and browser clients remain in place. The Apple client and desktop shell are additive; they do not replace or rewrite the existing clients. The existing Android phone UI has not yet been verified for a dedicated tablet layout; tablet-specific Android navigation and two-pane layouts remain a follow-up.

## Shared backend contract

All clients use the existing Supabase Auth and Edge Function endpoints:

- Auth: `/auth/v1/token?grant_type=password`, `/auth/v1/signup`, `/auth/v1/token?grant_type=refresh_token`
- Chat: `/functions/v1/chat`
- Media: `/functions/v1/media` (the iOS starter does not yet expose media controls)

Client applications may contain only the Supabase project URL and publishable/anon key. Provider keys, service-role keys, and other privileged credentials must stay in Supabase server-side secrets. Never put provider keys in app bundles, desktop preload scripts, web config, or Git history.

The iOS starter stores its Supabase session in the iOS Keychain. The Android app retains its existing native session handling. The web/PWA client retains its existing browser auth/session implementation. Users sign in with the same Supabase account to reach the same account-scoped backend.

## Configure the iOS client

The XcodeGen project is `ios/project.yml`. Install XcodeGen, then generate the Xcode project:

```sh
brew install xcodegen
xcodegen generate --spec ios/project.yml
```

The generated target reads these build settings into Info.plist:

- `VEXORA_SUPABASE_URL`
- `VEXORA_SUPABASE_PUBLISHABLE_KEY`

Override the placeholder values at build time or through a local, untracked Xcode configuration. Do not commit private credentials. A publishable key is intended for client use, but still configure it from the correct Supabase project.

Build an unsigned simulator app:

```sh
xcodebuild -project ios/VEXORA.xcodeproj -scheme VEXORA -destination 'generic/platform=iOS Simulator' CODE_SIGNING_ALLOWED=NO build
```

## Run the desktop client

The desktop shell loads `web/index.html` from the repository and applies a desktop window size. Configure the existing `web/config.js` with the same Supabase project URL, publishable key, and Edge Function endpoints used by the browser client.

```sh
cd desktop
npm install
npm start
```

The desktop shell uses context isolation, disables Node integration in the renderer, and opens external HTTPS links in the system browser. It does not grant Android accessibility, call/SMS, or other privileged phone actions.

## Feature parity and platform boundaries

The iOS starter supports Supabase sign-in, account creation, session refresh, chat, and image/video/voice generation through the shared media Edge Function. Android-only phone controls, Android Accessibility automation, wake-word background services, and the full Android plugin-management hub are intentionally not exposed as if they worked on iPhone or desktop. iPad shares the iPhone app target and switches to a wide-screen layout. The desktop shell uses the web/PWA client: it supports the web client's chat, authentication, voice input/output and upload analysis, but does not yet provide the native Android plugin hub or the full Media Studio generation workflow.

## Backend migration note

The platform clients must point to the same active Supabase project. Do not silently change the existing Android or web project URL as part of platform scaffolding. Update each client configuration together only after the target project and its Edge Functions/migrations have been verified.
