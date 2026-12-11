# Web/PWA Device Continuity Panel

## Existing implementation
Hidden/expandable `#continuity-panel` section in the sidebar of `web/index.html`, wired by `web/src/app.js`.

## Responsibilities
Pairing codes, device pairing, text/link/media drops, private-media upload, paired-device list, remote-action request form, and incoming drops. This is a panel within the single-page view, not a separate URL route.

## Screen host / entry point
``web/index.html``

## Scope note
This file is the screen-specific inventory/specification for the existing UI. It does not claim that an embedded web panel is an independent route or that this documentation replaces the implementation file.
