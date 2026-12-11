# VEXORA — Kotlin Android Personal AI Assistant

Android 8.0+ (API 26), Kotlin and Jetpack Compose.

## Source layout
- `app/src/main/java/com/vexora/assistant`: application entry point and app UI.
- `core/plugin-api`: shared plugin contract and registry.
- `plugins/<feature>`: isolated Android phone plugins.
- `supabase/functions`: authenticated Supabase Edge Functions.
- `supabase/migrations`: versioned database and storage migrations.
- `web/`: independent responsive browser/PWA client.

## Checks
- Android CI generates the Gradle 8.10.2 wrapper, then runs `./gradlew :app:testDebugUnitTest`, `./gradlew :app:lintDebug`, and `./gradlew :app:assembleDebug` (plus plugin-module tests/lint).
- Web: `npm --prefix web run lint && npm --prefix web run check && npm --prefix web test`

## Security
Gemini keys remain in Supabase project secrets. Browser and Android clients use only the Supabase publishable/anon key and the signed-in user's access token. Private media is stored in the `vexora-private-media` bucket under `<user-id>/<registered-device-id>/...`; store object paths, not signed URLs, in continuity records. Signed URLs are capped at 15 minutes.

## Step 15 release
See [docs/STEP_15_RELEASE_RUNBOOK.md](docs/STEP_15_RELEASE_RUNBOOK.md). Apply `supabase/migrations/202612120001_step15_private_media_storage.sql` and `supabase/migrations/202612120002_step15_active_device_rls.sql` in order, configure `GEMINI_API_KEY` as a Supabase secret, then run `bash scripts/verify-release-security.sh` with `SUPABASE_PROJECT_REF` and `SUPABASE_DB_URL` set. The verification script reports the leaked-password protection dashboard check as manual because it is not exposed through the public database API.
