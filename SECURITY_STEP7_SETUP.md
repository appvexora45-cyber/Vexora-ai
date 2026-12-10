# VEXORA Security Plugin — Step 7

## Implemented in this commit series

- AndroidX BiometricPrompt is used for a device biometric check.
- Android 11+ allows Android's system prompt to fall back to the device PIN, pattern, or password.
- Optional app lock can require biometric/device credential on app entry and after the app goes to the background.
- Android 8–10 uses biometric prompt with a separate Android device-credential fallback.
- Sensitive text commands that look like delete, payment, password, PIN, or security-setting actions require device authentication before they are forwarded.
- Delete chat, delete memory, delete-all memories, delete reminder, and delete recording function calls are gated by device authentication.
- Security settings are stored locally with AES/GCM and an Android Keystore AES key.
- No biometric templates, face images, voice samples, PINs, passwords, or biometric data are collected or uploaded by VEXORA.

## Important limitations — not implemented yet

- The direct voice mode remains OFF. Android speech recognition transcribes speech; it does not verify the speaker's identity. Do not treat speech-to-text as voice authentication.
- Until speaker verification is ready, voice-screen commands require a fingerprint/device-credential check each time. This is a temporary safe fallback, not the requested seamless direct mode.
- No voice sample enrollment, on-device speaker matching, anti-spoof/liveness check, or voice-profile deletion screen is included yet.
- No face recognition or blink/liveness flow is included. The selected unlock path for this stage is Android BiometricPrompt with device-credential fallback.
- SMS and phone-call direct actions are not implemented in the existing command router. Therefore, the requested 3-second cancel window is not active.
- Low-risk app launch, volume, and TikTok controls are not added by this security patch.
- A user must enroll a fingerprint/biometric and set a secure screen lock in Android Settings. VEXORA cannot create or export the phone's biometric template.

## Free on-device speaker-model research (not bundled or activated)

Candidate runtime: sherpa-onnx speaker identification. Its official speaker-model release page lists models from 3D-Speaker and WeSpeaker:
- 3D-Speaker ERes2Net speaker verification: `3dspeaker-eres2net_sv_en_voxceleb_16k`
- 3D-Speaker CAMPPlus speaker verification: `3dspeaker-campplus_sv_en_voxceleb_16k`

Downloads:
- https://github.com/k2-fsa/sherpa-onnx/releases/tag/speaker-recongition-models
- https://k2-fsa.github.io/sherpa/onnx/speaker-identification/apk.html

These are candidate models only. Their license must be checked per model asset. English-labelled model performance must be validated with the user's actual Urdu/Roman Urdu/English speech, the phone microphone, background noise, and other speakers. Speaker similarity alone is not proof of liveness; do not use it to authorize SMS, calls, payments, passwords, or security changes. Those actions must continue to require Android biometric/device credential authentication.

## Manual test checklist (after installing a test build)

1. Enroll a fingerprint and set a phone PIN/pattern/password in Android Settings.
2. Open VEXORA → Sidebar → Settings → Test Fingerprint / PIN.
3. Turn App unlock protection ON, leave VEXORA, then reopen it; the app should return to its lock screen and request verification.
4. Confirm a registered fingerprint succeeds.
5. On Android 11+, choose the device credential fallback and confirm the phone PIN succeeds.
6. Cancel or fail the prompt; confirm the protected action does not proceed.
7. Try deleting a chat, a memory, all memories, a reminder, and a recording; each must ask for device authentication.
8. Try an ordinary non-destructive typed chat message; it should not ask for biometric authentication. Voice-screen commands should ask for device verification until speaker recognition is integrated.
9. Confirm VEXORA has not requested camera access for face recognition and has not uploaded any face or voice samples.
10. Confirm direct voice mode is shown as OFF until real speaker verification and liveness checks are implemented.

## Build/test status

The GitHub Actions source-check workflow runs Gradle unit tests and lint only. It does not build an APK. Do not install or launch an APK until the source-check workflow is green and the remaining security features are implemented and reviewed.
