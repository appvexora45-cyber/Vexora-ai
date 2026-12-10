# VEXORA — Kotlin Android Personal AI Assistant

Android 8.0+ (API 26), Kotlin and Jetpack Compose.

## Source layout
- `app/src/main/java/com/vexora/assistant`: application entry point and app UI.
- `core/theme`: one central palette, typography, spacing, theme and reusable UI components.
- `core/navigation`: app destination definitions.
- `core/network`: network contract; implementation is added when backend work is expanded.
- `core/database`: local storage contract; implementation is added with the memory/data step.
- `core/plugin-api`: shared `VexoraPlugin` contract, tool/permission metadata, result types and `PluginRegistry`.
- `plugins/torch`: independent Android library module for the phone flashlight plugin.
- `plugins/<feature>`: future isolated phone plugin modules (SMS, calls, reminders, recorder, memory and screen operator).
- `supabase/functions`: Supabase Edge Functions source.
- `supabase/migrations`: versioned SQL migrations.
- `assets/branding`: original VEXORA SVG logo.

## Plugin architecture — Step A
- Gradle modules: `:core:plugin-api` and `:plugins:torch`.
- `VexoraApplication` creates one app-wide `PluginRegistry` at startup.
- The registry accepts both PHONE and ONLINE categories; online connector modules will be added in later steps.
- `executeSafely()` converts plugin exceptions into a failure result so a plugin error does not crash the host app.
- Torch tools: `torch_on`, `torch_off`, `torch_toggle`, `torch_status`.
- Android CAMERA permission is declared in the app manifest. The plugin returns `PermissionRequired`; the host UI must request runtime permission before retrying.

## Brand tokens
- Background: `#050B14`
- Cyan: `#00E5FF`
- Blue: `#2979FF`

## Test commands (run only when the full source is ready)
- Plugin API unit tests: `./gradlew :core:plugin-api:test`
- App/module compilation check: `./gradlew :app:assembleDebug`
- Do not trigger APK build workflow until all planned code steps are complete.

## APK workflow
The workflow is stored at `.github/workflows/android-apk.yml`. It is manual-only (`workflow_dispatch`); pushing code does not start a build. Do not run it until the complete application source is ready.

## Security
Gemini secret keys must stay in Supabase project secrets, never inside the Android APK or repository.


## Step 12 Android compatibility

Screen Operator targets standard Android Accessibility APIs across Samsung, Xiaomi, Pixel, OPPO, Vivo and AOSP-based devices, subject to OS permissions and device policies. Compose layouts center and constrain content on larger windows while remaining full-width and scrollable on compact phones. See [Step 12 Android compatibility](docs/STEP_12_ANDROID_COMPATIBILITY.md) for device, permission and tablet/foldable test guidance.


## Step 13 — Universal Web/PWA foundation

A separate browser client now lives in `web/`; it does not replace or modify the Kotlin Android app. It includes a responsive PWA shell, offline app-shell caching, browser capability detection, local-first notes, a pluggable sync contract, persona/command starter logic, browser speech, and permission-gated camera/screen previews. See [Step 13 Universal Client](docs/STEP_13_UNIVERSAL_CLIENT.md).

Run its checks with `npm --prefix web test` and `npm --prefix web run check`. Serve `web/` over localhost for development, or deploy it to HTTPS for PWA installation and media APIs. On iPhone/iPad, use Safari Share → Add to Home Screen.

The Android source-check workflow runs unit tests, lint, and `:app:assembleDebug` on the Step 13 branch. The separate APK artifact workflow remains manual-only so release APKs are not generated on every code push.
