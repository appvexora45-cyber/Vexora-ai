# VEXORA Step 3 — Supabase Auth, Gemini Chat and Chat History

Project: `rykwytouxvwbguhoebiq` (Vexora-ai)

## What is already deployed
- Supabase Edge Function `chat` is deployed with JWT verification enabled.
- Existing `vexora-ai` Edge Function was left untouched.
- `public.chats` and `public.messages` were created with RLS enabled.
- Both tables grant data access to the `authenticated` role only. Policies bind rows to `auth.uid()`.

## Auth dashboard setup
1. Open Supabase Dashboard → Authentication → Providers.
2. Enable Email. Choose whether email confirmation is required; if enabled, confirm the signup email before first login.
3. Enable Google and GitHub. Add each provider's OAuth Client ID and Client Secret.
4. For both OAuth applications, set the provider callback/authorization redirect URI to:
   `https://rykwytouxvwbguhoebiq.supabase.co/auth/v1/callback`
5. In Supabase Dashboard → Authentication → URL Configuration → Redirect URLs, add:
   `vexora://auth`
6. Keep the app's callback exactly `vexora://auth`. Android manifest has the `vexora` scheme and `auth` host.

## Gemini secret
1. Create/copy a Gemini API key from Google AI Studio.
2. Open Supabase Dashboard → Edge Functions → Secrets.
3. Add/update secret named `GEMINI_API_KEY` with the key value.
4. Never add the Gemini key to Android source, Gradle config, GitHub Actions variables that are exposed to the app, or the APK.
5. The `chat` function uses the Gemini `gemini-2.5-flash` model and returns a clear message for free-tier quota errors.

The previous `vexora-ai` function also reads `GEMINI_API_KEY`; this Step 3 implementation does not change that function.

## Deploy from local Supabase CLI (optional)
From the repository root, after installing/logging in to Supabase CLI:
```sh
supabase link --project-ref rykwytouxvwbguhoebiq
supabase functions deploy chat --project-ref rykwytouxvwbguhoebiq
```
The function is already deployed once from this workflow. Keep JWT verification enabled.

## Database schema
Migration: `supabase/migrations/202612100001_vexora_chat_history_rls.sql`

Tables:
- `chats`: owner, title, created_at, updated_at
- `messages`: chat_id, owner, role, content, created_at

RLS ensures a signed-in user can only select, insert, rename, or delete their own chat rows and messages belonging to those chats.

## Android implementation
- Email/password sign-in uses Supabase Auth REST.
- Google and GitHub use OAuth Authorization Code + PKCE.
- Access and refresh tokens are encrypted with AES-GCM; the AES key is stored in Android Keystore.
- Expiring sessions are refreshed before protected API calls.
- Gemini is called only through `/functions/v1/chat` with the user's Supabase JWT.
- Chat history is read/written through PostgREST under the user's JWT and RLS policies.
- The exact user message `hello` receives `Kya hukm hai mere aaka` from the Edge Function.

## Manual test checklist
1. Install a debug APK only after CI build; test on a real device if OAuth browser callback is required.
2. Try a wrong password: the app should show a readable Roman Urdu error and remain open.
3. Sign in with email/password.
4. Force close and reopen: the saved session should restore or refresh without asking again.
5. Sign out, then sign in with Google and GitHub after configuring their provider credentials.
6. Send `hello`: expected reply is exactly `Kya hukm hai mere aaka`.
7. Send a Roman Urdu message, Urdu-script message, and English message; check reply language/script.
8. Turn off internet and send a message: app should show a readable connection error, not crash.
9. Create two chats, rename one, delete one, reopen the remaining chat and verify message timestamps/history.
10. Sign in as a second test user and verify the first user's chats/messages are not visible.
11. Trigger Gemini quota exhaustion (if possible): app should show the free-tier limit message.
12. Verify Gemini API key does not appear in the APK or repository.

## Known setup item
Provider OAuth Client IDs/Secrets and the Gemini secret are managed in the Supabase Dashboard. They are not readable through the connected project tools, so verify that they are set before end-to-end testing.
