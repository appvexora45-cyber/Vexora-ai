# Android — Login screen

- **Implementation:** `app/src/main/java/com/vexora/assistant/screens/LoginScreen.kt`
- **Host:** `MainActivity`, destination `AppScreen.LOGIN`.
- **Purpose:** Supabase sign-in and OAuth entry, including loading and authentication-error states.
- **Navigation:** Successful authentication proceeds to Chat (or the pending voice destination); back returns to Splash.
