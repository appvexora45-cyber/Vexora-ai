# Android — Voice screen

- **Implementation:** `app/src/main/java/com/vexora/assistant/screens/VoiceScreen.kt`
- **Host:** `MainActivity`, destination `AppScreen.VOICE`.
- **Purpose:** Live voice interaction and voice-command capture, with configured language and assistant-presence state callbacks.
- **Navigation:** Close or recognized command returns to Chat; commands are handed to the MainActivity command handler.
