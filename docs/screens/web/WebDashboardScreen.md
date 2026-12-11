# Web/PWA — Assistant dashboard screen

- **Implementation:** `web/index.html` and `web/src/app.js` (single-page PWA; no separate web router/screens).
- **Rendered areas:** Top bar/auth/install controls; workspace and capability sidebar; welcome/command-center telemetry; conversation/event log; creative-media generator; chat composer with voice, camera, and screen-share actions.
- **Purpose:** Main browser assistant workspace with local-first operation, browser capability detection, optional authenticated cloud services, and assistant interactions.
- **Navigation/state:** The Assistant workspace is the page's primary view. The top-bar Memory control opens the Memory & Notes panel; the sidebar contains the conditional Device Continuity panel.
