# Android Splash Screen

## Existing implementation
`AppScreen.SPLASH` rendered by `SplashScreen` in `app/src/main/java/com/vexora/assistant/screens/SplashScreen.kt`.

## Responsibilities
Startup/locked-entry surface. Completes startup and routes to Login when signed out or restores the authenticated session. App-lock biometric/PIN gating is orchestrated by `MainActivity`.

## Screen host / entry point
``app/src/main/java/com/vexora/assistant/MainActivity.kt``

## Scope note
This file is the screen-specific inventory/specification for the existing UI. It does not claim that an embedded web panel is an independent route or that this documentation replaces the implementation file.
