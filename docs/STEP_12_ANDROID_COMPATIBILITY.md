# Step 12 — Android device and adaptive-screen compatibility

## Device support

Screen Operator uses standard Android Accessibility APIs. It is intended to work across Samsung, Xiaomi, Google Pixel, OPPO, Vivo and standard AOSP-based devices that meet the app's Android API requirements. Actual behavior depends on Android version, the target app's accessibility tree, user-granted permissions and manufacturer power-management policies.

## Permissions and background behavior

- The user must explicitly enable VEXORA under Android Settings → Accessibility. Exact menu labels vary by device and OS version.
- Floating controls require Android overlay permission where used.
- Android and some manufacturers may restrict background services or overlay behavior. If a user-started service stops, review app battery usage, background activity and optional auto-start settings if the device provides them.
- VEXORA must explain missing permissions and restrictions; it must not silently bypass platform controls or imply that a manufacturer-specific setting is mandatory.

## Adaptive layouts

- Compact phones use available window width with scrollable content.
- Wider phones, landscape, tablets, split-screen and foldable windows use centered content with bounded maximum widths to avoid excessively stretched text.
- Chat bubbles have a wider bounded maximum on large windows.
- Verify portrait/landscape, split-screen resizing, fold/unfold transitions, display scaling and Android font scaling.

## Verification

GitHub Actions on Step 12 runs Android module unit tests, lint and `:app:assembleDebug`, and separately uploads a debug APK artifact. CI does not verify OEM-specific behavior. Before merging, test Accessibility enablement, overlay permission, cancellation, sensitive-action authentication and adaptive layouts on physical devices from more than one manufacturer where possible.
