# Step 11 — Android Device Hardening

## Goal
Improve reliability on real Android devices before calling VEXORA AI production-ready. This step focuses on bounded resource use, lifecycle recovery, permissions, and end-to-end validation without weakening user consent or security gates.

## Work plan
- Bound camera and MediaProjection frame work so slow processing cannot accumulate queued full-resolution frames.
- Harden foreground-service start/stop and MediaProjection revocation handling across Android versions.
- Verify permission-denied, app-backgrounded, app-lock, and process-recreation paths.
- Add observable diagnostics for live voice, camera, screen capture, and provider failures without logging private frame contents or credentials.
- Add deterministic tests for lifecycle policies and failure recovery.
- Run unit tests, lint, and debug APK build; then perform real-device checks for biometric/PIN, camera, screen sharing, OCR, voice, and authenticated Gemini calls.

## Implemented first slice
- Added `FrameProcessingGate` to permit only one screen-frame conversion/forwarding task at a time.
- ScreenShareService drops newly acquired frames while a previous frame is still being processed, rather than queueing more image work.
- The acquired Android Image is closed and the gate released when the coroutine completes, including cancellation-before-execution.
- Added a unit test for exclusive acquisition and release.

## Security invariants
- MediaProjection remains user-consent gated and visibly foregrounded.
- Camera and screen frame contents are not written to logs.
- Existing biometric/PIN and explicit user-action requirements remain unchanged.
- Frame backpressure drops frames; it never delays or queues unbounded capture work.

## Completion evidence
This step is complete only after CI passes and the listed real-device/provider checks have been performed. A successful APK build alone is not proof of device-level completion.
