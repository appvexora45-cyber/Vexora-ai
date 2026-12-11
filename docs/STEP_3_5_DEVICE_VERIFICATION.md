# VEXORA Steps 3–5 — Device and Release Verification

This checklist covers the Android and Web behaviors that cannot be fully proven by source-level CI. Run it on a physical Android device before distributing a release build.

## Android assistant entry points
- [ ] Open VEXORA → Settings → Set as default assistant. Confirm Android's system role dialog appears and choose VEXORA.
- [ ] Invoke the system assistant gesture/button. VEXORA should open Voice mode.
- [ ] Add the VEXORA home-screen widget. Test both Open VEXORA and Voice Command.
- [ ] Enable the floating orb after granting Android overlay permission. Tap to open Voice mode; long-press to open controls; drag to reposition; drag to the bottom dismiss area to disable it.
- [ ] Verify app-lock biometric/PIN protection still appears when required.

## Voice and live media
- [ ] In Settings, select Urdu, Roman Urdu (English Pakistan recognition), and English. Reopen Voice mode and confirm the selected locale is displayed.
- [ ] Test Live Voice with microphone permission already granted.
- [ ] Revoke microphone permission, start Live Voice, grant permission, and confirm the session starts without restarting the screen.
- [ ] Deny microphone permission and confirm a readable denial message appears.
- [ ] Open Vision from Chat. Confirm biometric/PIN approval occurs before Live Media opens.
- [ ] Test camera permission grant/denial, front/back camera switching, still-frame capture, screen-share consent, and stop controls.
- [ ] Lock the app while Live Vision is open; confirm vision pauses and requires re-authentication before resuming.

## UI and responsive behavior
- [ ] Check Chat, Voice, Memory, Plugins Hub, Settings, Login, and Sidebar on a compact phone.
- [ ] Check landscape and a larger/tablet window; ensure content remains centered, scrollable, and controls remain reachable above the keyboard.
- [ ] Confirm Memory and Vision shortcuts open their real screens/flows and are not decorative controls.

## Web/PWA and memory sync
- [ ] Install the PWA over HTTPS and open it once online so the app shell is cached.
- [ ] Reload while offline: navigation should load the cached app shell.
- [ ] Request an uncached resource offline: it should return a clear unavailable response, not the HTML app page.
- [ ] Create local memory offline, reconnect, sign in, and sync.
- [ ] Sign in as a second test account and confirm account-partitioned records do not leak between users.
- [ ] Simulate a sync failure and retry; local unsynced records must remain eligible for a later retry.

## Release gate
- [ ] Confirm all GitHub Actions checks pass on the final PR head.
- [ ] Confirm the debug APK build succeeds.
- [ ] Complete the physical-device checks above.
- [ ] Configure required Supabase Edge Function secrets and apply pending migrations separately; this PR does not deploy functions or mutate the database.
- [ ] Only after approval, run the manual Android APK workflow and review the produced artifact before distribution.

The default-assistant role and some background behavior vary by Android version and device manufacturer. Android's system role picker and permission screens remain authoritative; VEXORA does not bypass them.
