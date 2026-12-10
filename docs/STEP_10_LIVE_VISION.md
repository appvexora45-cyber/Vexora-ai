# Step 10 — VEXORA Live Vision

## Delivered architecture
- VisionFrameStore keeps only the newest consented JPEG in process memory. CameraX samples the active user-opened preview at about 1 FPS; MediaProjection samples a user-consented screen at about 1 FPS. Frames are throttled, capped at 5 MB, expire after 15 seconds, and are cleared while security lock masking is active.
- GeminiLiveFrameBridge publishes accepted camera/screen frames to the local vision store and forwards them to Gemini Live only when a user-started live session is connected.
- VisionPlugin adds Gemini scene/object/UI analysis, on-device ML Kit OCR, text search with approximate frame bounds, explicit private snapshot capture, privacy-filtered short-term memory, explicit long-term memory, reference-image remix, generated narration, and scene-description video handoff.
- Gemini scene analysis and image remix use the authenticated Supabase media Edge Function; the Gemini API key remains server-side. The chat Edge Function exposes the matching vision tool declarations to the Command Brain.
- Screen text is not passively read or stored. Snapshots are only persisted after the user invokes the capture tool and are capped to the newest ten files.
- Visual tap actions are not executed automatically. The user must explicitly request the existing accessibility action, which remains subject to the app's security approval path.

## Commands
- analyze vision / what do you see
- read screen text / yeh kya likha hai
- find on screen Continue
- capture vision snapshot
- remember this visual note
- remix this as cyberpunk style
- narrate what you see
- make a video from this with slow cinematic pan

## Privacy and limits
- Camera frames are sampled only while the user has opened the biometric-gated Live Media screen and granted camera permission; screen frames require Android MediaProjection consent. Backgrounding Live Media pauses the frame cache and requires reauthentication before resuming when app lock is enabled.
- Frames are held in volatile memory and throttled; no background passive camera capture is introduced.
- When the app security lock engages, the frame cache is cleared and new frames are masked until the app unlocks.
- OCR uses ML Kit Latin text recognition. Other scripts, including Urdu script, may need an additional language-specific model. Gemini visual analysis can still describe the overall scene.
- find_on_screen reports OCR text and image coordinates. It does not guarantee a clickable accessibility node.
- Gemini model availability, account quota and billing determine cloud scene analysis and image/video generation success.
