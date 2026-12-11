# Android Device Continuity Screen

## Existing implementation
`AppScreen.CONTINUITY` rendered by `ContinuityScreen` in `app/src/main/java/com/vexora/assistant/screens/ContinuityScreen.kt`.

## Responsibilities
Device pairing, cross-device drops, paired-device management, private media, and biometric-approved remote-action requests.

## Screen host / entry point
``app/src/main/java/com/vexora/assistant/MainActivity.kt``

## Scope note
This file is the screen-specific inventory/specification for the existing UI. It does not claim that an embedded web panel is an independent route or that this documentation replaces the implementation file.
