# Step 11 — Android Device Readiness and Reliability

## Delivered slice
- Adds a read-only Device Readiness plugin to the shared plugin registry.
- Reports microphone and camera permission state, camera hardware presence, notification access, optional floating-orb overlay access, optional VEXORA accessibility-service state, and battery-optimization status.
- Clearly separates required setup from optional enhancements. The check never opens settings, grants permissions, disables battery optimization, or enables accessibility automatically.
- Screen-share consent and Gemini account/API entitlement are deliberately not guessed: Android requires a user-driven MediaProjection consent flow, while provider readiness requires an authenticated live request.

## Command / tool
- Plugin tool: `run_readiness_check`
- Plugin id: `assistant.device_readiness`

## Verification
- Pure report-formatting unit tests cover all-clear, required-action, optional, and empty-report cases.
- Android runtime checks still require a physical device. This plugin is diagnostic only and does not prove that Gemini Live/image/video provider calls or OEM background-service behavior work.
