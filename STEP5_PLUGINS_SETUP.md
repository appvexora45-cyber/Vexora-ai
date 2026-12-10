# VEXORA AI — Step 5 Device Plugins

## Included plugins

Each plugin independently implements `VexoraPlugin`:
- `app/src/main/java/com/vexora/assistant/plugins/torch/TorchPlugin.kt`
- `app/src/main/java/com/vexora/assistant/plugins/reminder/ReminderPlugin.kt`
- `app/src/main/java/com/vexora/assistant/plugins/recorder/RecorderPlugin.kt`

The shared command router is `app/src/main/java/com/vexora/assistant/plugins/CommandRouter.kt`. Basic device commands are handled locally before any network request. Complex language is sent to the authenticated Supabase `chat` Edge Function, which uses Gemini function declarations and returns a structured device function call for the Android app to execute.

## Permissions

- Torch: request Camera permission only when a torch command is issued. Devices without a flash return a clear message.
- Reminders: Android 13+ notification permission is requested when the user confirms a reminder.
- Recorder: notification permission (Android 13+) and microphone permission are requested when recording starts.
- Exact alarms: if Android permits exact alarms, the app uses `setExactAndAllowWhileIdle`. Otherwise it falls back to `setAndAllowWhileIdle`, which can be delayed by battery management. The app declares `SCHEDULE_EXACT_ALARM`; the user can enable Alarms & reminders special access in Android Settings if the device exposes that option.

## Commands to try

### Torch
- `torch on`
- `torch band karo`
- `flashlight on`
- Urdu: `ٹارچ آن`, `ٹارچ بند کرو`

### Reminders
- `10 minute baad paani yaad dilana`
- `kal subah 8 baje uthana`
- `reminders list`
- `reminder edit 1 10 minute baad`
- `reminder delete 1`

The app repeats the title and time and waits for yes/haan before saving or changing a reminder. If time is unclear, it asks a follow-up question.

### Recorder
- `recording shuru karo`
- `recording band karo`
- `recordings list`
- `play recording 1`
- `rename recording 1 to meeting`
- `delete recording 1`
- `share recording 1`

Recording is always started by an explicit command and uses a foreground service with an ongoing notification. The Chat screen also shows a red `REC` indicator while active. Files are stored in the app's private recordings folder; use Share to send a copy elsewhere.

## Android phone test checklist

1. Torch ON and OFF from both Chat and Voice. Test a device without flash if available.
2. Deny Camera permission once; confirm VEXORA explains why the command cannot run. Grant it and retry.
3. Set a 1-minute reminder. Confirm VEXORA repeats the correct title/time and does not save before yes/haan.
4. Try a reminder without a time; confirm it asks a follow-up and does not schedule it.
5. Check reminder notification delivery. Reboot the phone before a future reminder and confirm it is restored.
6. List, edit and delete reminders.
7. Start recording; confirm the ongoing notification and red REC indicator are visible.
8. Stop recording; confirm the indicator and ongoing notification disappear.
9. List recordings; play, rename, delete and share a recording.
10. Try the basic commands with mobile data and Wi-Fi disabled. They should still work locally.
11. Try a longer/ambiguous device instruction with internet enabled; verify Gemini chooses a function call and VEXORA executes it only after any required permission/confirmation.
12. Confirm that the wake-word listener pauses while the recorder or Voice screen is using the microphone and resumes afterwards.

## Notes

- Android speech recognition offline support depends on the installed recognition provider and language packs. `EXTRA_PREFER_OFFLINE` is requested, but offline recognition is not guaranteed on every phone.
- Reminder delivery may be delayed if exact-alarm access is unavailable or battery restrictions defer inexact alarms.
- No APK build, install, launch, or physical-device test was performed as part of this source-code step.
