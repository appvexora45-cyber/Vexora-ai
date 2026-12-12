# Step 15 — Release & Real-Device Testing Runbook

This guide separates CI evidence from checks that require a configured Supabase project, physical devices, or browser installations. Do not mark a manual check complete from a CI pass.

## 1. Apply backend changes

1. Confirm the target Supabase project reference before running any command.
2. Apply migrations in order: `202612120001_step15_private_media_storage.sql`, `202612120002_step15_active_device_rls.sql`, then `202612120003_step15_session_snapshot_retention.sql`, using the Supabase CLI or SQL editor.
3. Deploy the existing `chat` and `media` Edge Functions after reviewing their environment requirements.
4. Set `GEMINI_API_KEY` as a Supabase project secret. Never put it in `web/config.js`, Android resources, source control, or browser storage.
5. Run `SUPABASE_PROJECT_REF=... SUPABASE_DB_URL=... bash scripts/verify-release-security.sh`. Confirm the Edge Function runtime provides the built-in `SUPABASE_SERVICE_ROLE_KEY`; it is used only server-side to enforce video-job ownership.
6. In Supabase Dashboard, verify Authentication → Settings → Password Security → leaked-password protection is enabled.
7. Verify Edge Function logs contain no request bodies, tokens, signed URLs, or secret values.

## 2. Android debug APK

1. Open the Step 15 pull request and wait for Android unit tests, lint, assembleDebug, debug artifact upload, and the unsigned assembleRelease verification to pass.
2. Open the successful `VEXORA Android source checks` run → Artifacts → `VEXORA-debug-apk`. The artifact includes `app-debug.apk`, `app-debug.apk.sha256`, and `build-info.txt`.
3. Verify the downloaded APK with `sha256sum -c app-debug.apk.sha256`; confirm the commit SHA in `build-info.txt` matches the intended PR head before installing.
4. Install the APK on Android 8.0+; test Pixel/AOSP and at least one Samsung/Xiaomi/OPPO/Vivo device. From Settings → Continuity, upload an image/audio/video, receive it on the paired device, and download/open it. Test offline upload queueing and reconnect replay.
5. Exercise permission denial then recovery for camera, microphone, notifications, phone, SMS, and Accessibility. Confirm no action bypasses explicit confirmation/biometric or device PIN.
6. Test portrait/landscape, split-screen, tablet, and fold/unfold transitions; verify keyboard, navigation, and error states.
7. The main CI workflow also runs `:app:assembleRelease` without a signing key to verify the release variant. For a signed release, add GitHub Actions secrets `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD`. Run the Android workflow manually with `build_release=true`. The workflow decodes the keystore to a temporary runner file; no keystore is committed.

## 3. iPhone / iPad PWA

1. Deploy `web/` to HTTPS with only the Supabase project URL and publishable key configured.
2. Open the deployed site in Safari, sign in, then Share → Add to Home Screen.
3. Verify safe-area layout, keyboard/viewport resizing, offline app-shell behavior, camera/microphone permission denial and recovery.
4. Verify screen capture only where Safari exposes it; Android Accessibility and native phone control are not available to an iOS PWA.

## 4. Desktop PWA

1. Open the HTTPS deployment in current Chrome/Edge, Firefox, and Safari on macOS where available.
2. Install the PWA where supported; test narrow/wide windows, zoom, keyboard navigation, screen-reader labels, offline shell, reconnect, and media permission recovery.
3. Confirm unsupported APIs produce a clear message rather than a false success.

## 5. Two-device continuity and security

Use two physical devices signed into the same test account, plus a separate account for isolation checks.

1. Register both devices and pair with a one-time code; confirm the code expires after five minutes and cannot be replayed.
2. Approve a remote action on the target using biometric or device PIN. Repeat with denial/cancel and confirm no action executes.
3. Revoke device B from device A; verify B cannot read inbox, download media, refresh signed URLs, or issue remote actions.
4. Upload image, voice, and video files. Confirm objects are private and stored under the authenticated user/device path.
5. Refresh a signed URL after expiry; attempt to refresh another user's path and expect denial.
6. Go offline, queue a media transfer, reconnect, and verify retry without duplicate delivery or cross-account leakage.
7. Edit the same conversation from both devices while offline; reconnect and inspect deterministic merge/conflict behavior and retained messages.

## 6. Release decision

Release only when:
- Android unit tests + lint + debug APK artifact pass.
- Web lint + syntax checks + tests pass.
- Database migration and security verification script pass.
- Leaked-password protection is manually confirmed enabled.
- Real-device Android, iOS/iPadOS Safari, desktop browser, two-device approval/revocation, and media upload/download checks are recorded.
- Gemini chat, live vision, and image/voice/video provider calls are tested with real project secrets and quota.

CI does not certify physical device compatibility, live Gemini quotas, deployed Supabase settings, or production signing. Record device model, OS/browser version, build SHA, date, and result for each manual test.
