# Step 9 expanded scope — implementation status

## Implemented in the Android project
- Gemini Live full-duplex audio session using 16 kHz microphone PCM and 24 kHz streamed model audio.
- Short-lived, single-use Gemini Live token is minted by the authenticated Supabase `media` Edge Function; the long-lived Gemini API key stays server-side.
- CameraX front/back preview and still-frame capture with runtime camera permission.
- MediaProjection screen-capture consent flow, foreground service, persistent stop notification, and lifecycle cleanup.
- Floating orb and wake-word service controls, pause/resume/stop actions, and voice entry points.
- Dual text + Android TTS responses, mood/persona controls, jokes, music suggestions, command routing, memory brain, plugin controls, and biometric/PIN-gated sensitive actions.
- Android TTS file synthesis.
- Gemini image generation through the authenticated Supabase media function using `gemini-3.1-flash-image`.
- Gemini Omni video generation jobs through the Interactions API using `gemini-omni-1.2-flash`; job ownership is recorded in `vexora_media_jobs` and status requests are scoped to the signed-in user.
- Media Edge Function source and database migration are checked into this repository.

## Important boundaries
- Gemini Live voice is a real-time audio session. It does not yet send CameraX or MediaProjection frames into that same remote session; camera preview and screen capture currently remain local-only.
- The wake phrase currently depends on Android SpeechRecognizer/OEM speech services. It is not a low-power DSP/hardware hotword engine and may be restricted by battery optimisation.
- Gemini video generation depends on the Gemini API project having access and billing/usage capacity for `gemini-omni-1.2-flash`. The backend reports provider errors rather than pretending a video was created.
- Image/video generation is server-side and uses the existing `GEMINI_API_KEY` Edge Function secret. Do not put provider secrets in the Android app or GitHub source.
- Sensitive device actions still require explicit user intent and the relevant Android permissions/biometric confirmation. Accessibility automation is limited by Android protected surfaces and app-specific UI.
- Voice-file synthesis is the Android device's installed TTS engine; it is not voice cloning or a custom trained voice.

## Required final validation
- GitHub Actions source checks, unit tests, Android lint, and debug APK build must pass on the latest commit.
- Install and test on a physical Android phone: Live microphone/audio playback, camera permission and preview, screen-share consent/stop, biometric/PIN, overlay, wake-word behaviour, and battery restrictions.
- Verify provider credentials, Gemini model access, and billing with real authenticated requests. A successful APK build does not prove provider entitlement or real-device behaviour.
