# Step 10 — VEXORA Live Vision

## Delivered architecture
- VisionFrameStore keeps only the newest consented JPEG in process memory. It rate-limits accepted frames, rejects oversized payloads, and clears the current frame while security lock masking is active.
- GeminiLiveFrameBridge publishes accepted camera/screen frames to the local vision store and forwards them to Gemini Live only when a user-started live session is connected.
- VisionPlugin adds on-demand scene analysis, ML Kit OCR, text search with approximate frame bounds, explicit private snapshot capture, explicit short-term observation memory, image remix, narration, and video prompt handoff.
- Gemini scene analysis and image remix use the authenticated Supabase media Edge Function; the Gemini API key remains server-side.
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
- Camera frames are user-captured; screen frames require Android MediaProjection consent.
- Frames are held in volatile memory and throttled; no background passive camera capture is introduced.
- When the app security lock engages, the frame cache is cleared and new frames are masked until the app unlocks.
- OCR uses ML Kit Latin text recognition. Other scripts may need an additional language-specific model.
- find_on_screen reports OCR text and image coordinates. It does not guarantee a clickable accessibility node.
- Gemini model availability, account quota and billing determine cloud scene analysis and image/video generation success.
