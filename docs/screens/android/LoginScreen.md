# Android Login Screen

## Existing implementation
`AppScreen.LOGIN` rendered by `LoginScreen` in `app/src/main/java/com/vexora/assistant/screens/LoginScreen.kt`.

## Responsibilities
Email/password authentication and OAuth entry; displays authentication errors and loading state.

## Screen host / entry point
``app/src/main/java/com/vexora/assistant/MainActivity.kt``

## Scope note
This file is the screen-specific inventory/specification for the existing UI. It does not claim that an embedded web panel is an independent route or that this documentation replaces the implementation file.

## Branding
The sign-in header displays the full brand artwork from assets/branding/vexora-logo.svg through its identical Android assets mirror. See docs/screens/BRANDING.md.
