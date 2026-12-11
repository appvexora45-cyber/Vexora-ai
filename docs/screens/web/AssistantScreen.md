# Web/PWA Assistant Screen

## Existing implementation
Main assistant view in `web/index.html` (`.main-panel`), wired by `web/src/app.js`.

## Responsibilities
Single-page browser assistant view: welcome/quick actions, orb and telemetry, event log, creative media tools, and command composer with voice/camera/screen-share controls.

## Screen host / entry point
``web/index.html``

## Scope note
This file is the screen-specific inventory/specification for the existing UI. It does not claim that an embedded web panel is an independent route or that this documentation replaces the implementation file.

## Branding
The compact web header and favicon use web/icons/vexora.svg; the full logo is used as the social preview artwork at web/icons/vexora-logo.svg. The PWA manifest and service worker reference the same compact icon. See docs/screens/BRANDING.md.
