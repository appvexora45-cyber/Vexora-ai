# Step 11 — Android Device Hardening

## Implemented follow-through
- Added a one-in-flight `FrameProcessingGate` around MediaProjection frame conversion/forwarding.
- Frames acquired while another frame is processing are closed immediately instead of being queued.
- The acquired `Image` is closed and the gate released from the coroutine completion callback, including cancellation.
- Added a regression test proving exclusive acquisition and release.

## Invariants
- MediaProjection remains explicitly consent-gated and foreground-visible.
- Frame contents are not written to logs.
- Backpressure drops frames rather than accumulating full-resolution images.

## Verification
- Android CI runs unit tests, lint and debug assembly for this branch. Physical-device checks remain separate.
