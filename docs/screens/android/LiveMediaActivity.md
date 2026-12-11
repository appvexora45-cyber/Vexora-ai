# Android — Live media activity

- **Implementation:** `app/src/main/java/com/vexora/assistant/media/LiveMediaActivity.kt`
- **Host:** Separate Android Activity declared in `app/src/main/AndroidManifest.xml`; launched by the Chat screen's live-media action.
- **Purpose:** Native live camera/vision and screen-sharing interaction, including permission-gated screen capture.
- **Navigation:** Separate Activity; returns to the prior app Activity when closed.
