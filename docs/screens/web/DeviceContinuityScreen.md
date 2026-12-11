# Web/PWA — Device continuity panel

- **Implementation:** `web/index.html` element `#continuity-panel`; behavior in `web/src/app.js` and `web/src/core/continuity.js`.
- **Presentation:** Conditional panel in the dashboard sidebar (not a separate URL or routed page); visible only with a usable signed-in continuity client.
- **Purpose:** Pair devices, send text/link drops, upload private media, list/revoke paired devices, request remote actions, and inspect/receive incoming drops.
- **Safety boundary:** Browser requests do not execute phone actions; the receiving Android device must approve them locally.
