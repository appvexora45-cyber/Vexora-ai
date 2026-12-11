# Android Chat Screen

## Existing implementation
`AppScreen.CHAT` rendered by `ChatScreen` in `app/src/main/java/com/vexora/assistant/screens/ChatScreen.kt`.

## Responsibilities
Primary assistant conversation, command composer, chat messages, voice/plugin/memory navigation, and live-media entry.

## Screen host / entry point
``app/src/main/java/com/vexora/assistant/MainActivity.kt``

## Scope note
This file is the screen-specific inventory/specification for the existing UI. It does not claim that an embedded web panel is an independent route or that this documentation replaces the implementation file.

## Branding
The compact chat header uses the Android launcher mark derived from assets/branding/vexora-launcher-icon.svg, paired with the VEXORA AI wordmark. See docs/screens/BRANDING.md.
