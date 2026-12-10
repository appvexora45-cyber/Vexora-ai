# VEXORA — Native Android AI Assistant

Kotlin + Jetpack Compose. Minimum Android version: Android 8.0 (API 26).

## Development rules
- Work directly on the `main` branch.
- Complete the full application source before creating an APK.
- Do not run GitHub Actions or build an APK during the coding phase.
- Keep Gemini credentials on the Supabase server; never embed secret API keys in the Android app.

## Step 1 scope
- Futuristic dark assistant interface and sign-in/sign-up.
- Supabase email/password authentication and Google/GitHub OAuth handoff.
- Gemini chat through the existing Supabase Edge Function.
- Voice, memory, background assistant, vision, offline mode and plugin systems are planned for later steps.

## Supabase setup
The app currently uses the Supabase project and Edge Function already configured in `SupabaseConfig.kt`.
Add `vexora://auth/callback` to Supabase Authentication → URL Configuration → Additional Redirect URLs.
Enable Google and GitHub providers in Supabase only if you want those sign-in methods.

## Build policy
No APK or GitHub Actions build is run during the seven-step source-code phase. Build and test only after the complete source is ready.
