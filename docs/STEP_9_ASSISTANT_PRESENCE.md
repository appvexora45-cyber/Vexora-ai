# Step 9 — Assistant Presence (Wake Word + Floating Orb)

## Components
- `plugins/presence/AssistantPresencePlugin.kt`: Plugin Hub controls and permissions.
- `core/voice/WakeWordService.kt`: user-started microphone foreground service with notification Pause/Resume/Stop.
- `plugins/presence/WakeWordCommandMatcher.kt`: deterministic wake phrase parser.
- `core/overlay/FloatingOrbService.kt`: draggable overlay with idle/listening/thinking/speaking states, tap-to-talk and bottom-edge dismiss.
- `plugins/presence/PresenceStateMachine.kt`: pure state transitions covered by unit tests.
- `VoiceScreen.kt` + `MainActivity.kt`: handoff into the existing voice command handler and orb state updates.

## Setup and permissions
1. Install the APK and open VEXORA.
2. Grant Microphone permission from Android's runtime prompt.
3. Grant Notifications on Android 13+ so the foreground listener has a visible status notification.
4. In Plugins Hub, enable **Assistant Presence**.
5. Tap **Start listening** to start the foreground microphone service.
6. To use the orb, tap **Show orb**, then grant **Display over other apps** in Android settings and return to VEXORA. Tap Show orb again if Android returns without auto-starting it.

The service is intentionally user-started while VEXORA is visible. Android 14+ enforces while-in-use microphone rules; an app generally cannot silently start a microphone foreground service from the background. The persistent notification exposes Pause and Stop. Disabling the plugin stops both services.

## Wake phrase behavior and limitations
- Recognized phrases: “Hey VEXORA”, “Hey Vex Ora”, or “VEXORA”.
- If speech immediately follows the wake phrase, the trailing words are passed to MainActivity and the existing voice command handler; command parsing/action logic is not duplicated.
- If only the wake phrase is spoken, VEXORA opens the voice screen.
- This first implementation uses Android's installed SpeechRecognizer provider, requesting offline recognition where supported. It is not a dedicated always-on low-power DSP wake-word model. Recognition may be intermittent, may require the phone's speech provider/network, and language/offline support depends on the OEM.
- Android may block launching an Activity from a background service. In that case the notification remains tappable and carries the recognized command into VEXORA.
- Floating orb is a regular overlay, not a lock-screen unlock bypass. Sensitive actions must continue through the app's existing SecurityPlugin approval flow.
- Drag the orb to the bottom edge to dismiss it.

## OEM / battery notes
On Vivo/Funtouch OS and some Android builds, background restrictions may stop speech recognition or restart behavior. If needed, allow VEXORA background activity/auto-start and set battery use to Unrestricted in system settings. Exact menu names vary by OS version. Do not disable system privacy indicators or microphone controls.

## Verification
Automated source checks and APK workflow are tracked in GitHub Actions. Real-device checks are still required for the target Vivo/Android model: microphone prompt, foreground notification actions, wake phrase accuracy, overlay permission, drag/dismiss, plugin disable cleanup, and biometric/PIN protection for sensitive commands.
