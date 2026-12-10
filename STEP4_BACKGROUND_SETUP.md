# VEXORA AI — Step 4: Background Assistant

## Implemented source

- `app/src/main/java/com/vexora/assistant/core/voice/WakeWordService.kt`
  - User-started foreground microphone service.
  - Requests Android speech recognition to listen for “Hello VEXORA”.
  - Requests offline recognition from the device speech provider.
  - When the phrase is recognized, posts a VEXORA notification with the exact reply: “Kya hukm hai mere aaka”.
  - Keeps a persistent Android notification while listening so microphone use is visible.
- `app/src/main/java/com/vexora/assistant/core/overlay/FloatingOrbService.kt`
  - Adds a draggable VEXORA “V” bubble above other apps.
  - Tapping the bubble opens VEXORA.
- `app/src/main/java/com/vexora/assistant/screens/SettingsScreen.kt`
  - Adds switches to enable/disable wake word and floating orb.
- `app/src/main/java/com/vexora/assistant/MainActivity.kt`
  - Requests microphone/notification permissions and Android overlay approval.
  - Saves the two control states locally and stops both services on sign out.
- `app/src/main/AndroidManifest.xml`
  - Declares microphone, foreground-service, notification, overlay permissions and both services.

## User setup on Android

1. Open VEXORA and sign in.
2. Open Sidebar → Settings.
3. Turn on **Hello VEXORA wake word** and allow microphone access.
4. Allow notifications when Android asks. The persistent notification indicates the microphone service is active.
5. Say “Hello VEXORA”. When recognized, VEXORA posts “Kya hukm hai mere aaka”. Tap that notification to open the app.
6. Turn on **Floating VEXORA orb** and approve “Display over other apps” in Android settings. The draggable V icon will appear over other apps.
7. Return to Settings and turn either switch off to stop that feature.

## Important Android limitations

- The wake-word listener uses the speech-recognition service installed on the phone; it is not a dedicated low-power hotword DSP/model. Android's offline preference is requested, but offline recognition depends on the installed provider and downloaded language pack. Some providers/OEMs may stop or limit long-running recognition sessions, and recognition can consume battery.
- Microphone foreground-service notification is intentionally visible while wake-word listening is enabled. Android 12+ requires starting this service from a user-visible app flow; VEXORA starts it from its Settings switch.
- Floating orb requires the special Android “Display over other apps” approval. Android or device power-management settings may stop it.
- Wake-word recognition currently posts a notification; it does not silently open the app or begin a Gemini conversation. Tap the notification to enter VEXORA.
- The feature does not send microphone audio to VEXORA's Supabase or Gemini Edge Function from this service.

## Verification status

- Source changes committed to the existing `main` branch.
- No GitHub Actions workflow, Android build, APK build, emulator, device test, installation, or app launch was run, in accordance with the project instruction to finish all seven code steps first.
