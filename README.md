# VEXORA — Kotlin Android Personal AI Assistant

Android 8.0+ (API 26), Kotlin and Jetpack Compose.

## Source layout
- `app/src/main/java/com/vexora/assistant`: application entry point and app UI.
- `core/theme`: one central palette, typography, spacing, theme and reusable UI components.
- `core/navigation`: app destination definitions.
- `core/network`: network contract; implementation is added when backend work is expanded.
- `core/database`: local storage contract; implementation is added with the memory/data step.
- `core/plugin`: stable plugin interface and registry.
- `plugins/<feature>`: isolated feature packages and documentation.
- `supabase/functions`: Supabase Edge Functions source.
- `supabase/migrations`: versioned SQL migrations.
- `assets/branding`: original VEXORA SVG logo.

## Brand tokens
- Background: `#050B14`
- Cyan: `#00E5FF`
- Blue: `#2979FF`

## APK workflow
The workflow is stored at `.github/workflows/android-apk.yml`. It is manual-only (`workflow_dispatch`); pushing code does not start a build. Do not run it until the complete application source is ready.

## Security
Gemini secret keys must stay in Supabase project secrets, never inside the Android APK or repository.
