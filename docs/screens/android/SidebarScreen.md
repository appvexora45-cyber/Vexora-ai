# Android Sidebar Screen

## Existing implementation
`AppScreen.SIDEBAR` rendered by `SidebarScreen` in `app/src/main/java/com/vexora/assistant/screens/SidebarScreen.kt`.

## Responsibilities
Chat list and navigation to plugins, memory, settings, new chat, and existing conversations.

## Screen host / entry point
``app/src/main/java/com/vexora/assistant/MainActivity.kt``

## Scope note
This file is the screen-specific inventory/specification for the existing UI. It does not claim that an embedded web panel is an independent route or that this documentation replaces the implementation file.

## Branding
The workspace header uses the compact Android launcher mark derived from assets/branding/vexora-launcher-icon.svg. See docs/screens/BRANDING.md.
