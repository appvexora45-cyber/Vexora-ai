# Android — Splash screen

- **Implementation:** `app/src/main/java/com/vexora/assistant/screens/SplashScreen.kt`
- **Host:** `MainActivity`, destination `AppScreen.SPLASH`.
- **Purpose:** Initial VEXORA entry screen; continues into the app, routes unauthenticated users to Login, and can require the configured app-lock authentication before continuing.
- **Navigation:** Continue → Login (no session) or restored authenticated flow; back handling is managed by MainActivity.
