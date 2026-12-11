# Step 11 — Offline Brain & Local Fallback Intelligence

## Runtime behavior

- `OfflineConnectivityMonitor` publishes `ONLINE` or `OFFLINE_FALLBACK` through an app-wide StateFlow. The chat header displays the mode; transitions are logged under `VEXORA-Network`.
- `OfflineCommandBrain` plans deterministic local commands and preserves their order. `CommandRouter` executes the plan through the existing local action registry, so plugins and Android actions do not need a cloud model.
- The parser recognizes common English, Roman Urdu and Urdu aliases and chained commands separated by `then`, `and then`, `and`, `phir` or `aur`.
- Local persona templates handle supportive, calm, playful, JARVIS and entertainment replies. A local music request opens the installed Android music app; song suggestions are also available offline.
- Short-term memory is indexed locally with bounded storage and categories for commands, preferences, moods and visual observations. Visual snapshots are indexed by local filename/source. Sensitive material is filtered before local indexing.
- Android TextToSpeech prefers an installed voice that does not require network access. `speakOffline` only speaks when such a voice is installed.
- Step 10 OCR, screen-text search, snapshot save and visual-note capture stay on-device. Offline scene reasoning uses local OCR only. Cloud image/video generation is reported unavailable without internet.

## Security and compatibility

- Offline routing still passes direct calls, SMS and protected automation through the existing MainActivity security checks and plugin permission policies.
- Connectivity changes do not stop camera, screen-share, wake-word or other foreground services.
- Existing plugin registry and Step 7–10 modules remain the execution providers; offline routing does not grant permissions or silently perform protected actions.

## Verification

Run:

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug
```

GitHub Actions additionally runs the repository's Android module checks and debug APK workflow for this branch. Physical device tests are still required for network transitions, installed offline TTS voice availability, local music-player availability, camera/screen OCR and biometric/PIN-gated actions.
