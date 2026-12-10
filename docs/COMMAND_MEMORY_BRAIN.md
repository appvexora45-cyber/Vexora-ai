# VEXORA Command & Memory Brain

## Module map

```text
app/src/main/java/com/vexora/assistant/
├── MainActivity.kt                         # text/voice entry, security approval, app state
├── core/
│   ├── plugin/VexoraPluginBootstrap.kt     # registers modules at application startup
│   └── widget/VexoraCommandWidgetProvider.kt
├── plugins/
│   ├── CommandIntentParser.kt              # intent + parameter parsing, ordered sequences
│   ├── UniversalActionRegistry.kt          # executeCommand + ordered executeSequence
│   ├── CommandRouter.kt                    # command/function-call bridge and plugin gate
│   └── memory/CommandMemoryBrain.kt        # short-term context + long-term MemoryPlugin bridge
└── screens/
    ├── PluginsHubScreen.kt
    └── SettingsScreen.kt

core/plugin-api/                            # VexoraPlugin, PluginRegistry, risk/permission metadata
plugins/
├── torch/                                  # flashlight
├── phone_call/                             # dial, direct-call fallback, contact lookup
├── sms/                                    # compose and explicit direct-send fallback
├── app_launcher/                           # launch app by visible label/package, settings intents
├── accessibility/                          # opt-in screen read/tap/type/back/scroll service
├── device-actions/                         # compatibility module retained
└── security/                               # biometric / device credential approval
```

## Command flow

1. Home-screen widget, Voice screen, or chat supplies raw text/speech transcription.
2. Voice-originated commands pass through the owner authentication flow.
3. `CommandIntentParser.parseSequence` extracts action parameters and ordered steps.
4. `UniversalActionRegistry.executeCommand` runs one action; `executeSequence` runs steps in order and stops on failure.
5. The dispatcher checks the shared `PluginRegistry` enabled state before a phone, torch, app, or accessibility action.
6. Plugins use Android APIs/Intents and return success, permission, or failure messages.

## Supported command examples

| Command | Result |
|---|---|
| `call +923001234567` | Opens Dialer with number; user places call |
| `call Ammi` / `call contact Ammi` | Requests Contacts permission, resolves name, then direct-call permission or Dialer fallback |
| `sms to 03001234567 message Salam` | Opens SMS composer; user taps Send |
| `send sms to 03001234567 message Salam` | Explicit direct-send request; biometric/PIN approval; if SEND_SMS is unavailable, opens composer |
| `open WhatsApp` / `open com.whatsapp` | Opens a launchable installed app |
| `list apps` | Lists visible launchable apps |
| `open settings` / `open wifi settings` | Opens Android settings screen |
| `turn torch on` / `flashlight off` | Controls flashlight through Torch plugin |
| `start recording` / `stop recording` | Existing Recorder service through central dispatcher |
| `screen read`, `screen tap Continue`, `screen type hello`, `screen back`, `screen scroll` | Opt-in Accessibility fallback; biometric/PIN approval required |
| `turn torch on then open WhatsApp` | Executes actions in order; stops if an action fails |

## Permissions and safety

- `CALL_PHONE`: checked at action time. If missing, `ACTION_DIAL` is used instead of silently failing.
- `READ_CONTACTS`: requested only for contact-name lookup.
- `SEND_SMS`: checked for explicit direct send. Without it, `ACTION_SENDTO` opens a prefilled composer.
- App launching uses `PackageManager` launcher queries and `getLaunchIntentForPackage`; unavailable/hidden apps return a clear error.
- Direct calls, direct SMS, and screen-reading/mutation functions require biometric or Android device-credential approval in the app.
- Accessibility is optional. The user must manually enable VEXORA in Android Accessibility settings. It reads the visible tree only on request; it does not passively save screen events.
- Short-term memory keeps a bounded recent-command context with timestamps. Credential-like data, long digit sequences, calls, SMS content, and screen automation commands are excluded. Explicit notes continue through the existing MemoryPlugin.

## Home-screen widget and background behavior

Add the VEXORA widget from the Android launcher's Widgets picker. The Voice Command button opens VEXORA's authenticated Voice screen; Open VEXORA opens the app. For Vivo and other aggressive battery managers, allow Auto-start, set VEXORA battery use to Unrestricted/No restrictions, and allow background power consumption. Exact setting labels vary by model and Android version.

## Verification and APK

Run the CI-equivalent tasks from the project root:

```bash
./gradlew :core:plugin-api:testDebugUnitTest \
  :app:testDebugUnitTest \
  :plugins:security:testDebugUnitTest \
  :plugins:phone_call:testDebugUnitTest \
  :plugins:sms:testDebugUnitTest \
  :plugins:app_launcher:testDebugUnitTest \
  :plugins:accessibility:testDebugUnitTest
./gradlew :app:lintDebug
./gradlew :app:assembleDebug
```

Debug APK output: `app/build/outputs/apk/debug/app-debug.apk`.

A successful CI build verifies compilation, unit tests, lint, and APK packaging. Real-device checks are still required for SIM calling/SMS permissions, installed-app visibility, the home-screen widget, fingerprint/PIN prompts, and OEM accessibility/background behavior.
