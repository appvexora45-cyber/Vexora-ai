# HISSA 3 — Steps 14–22

## Chat media and attachments
- Image and video attachment metadata is associated with the exact chat message.
- Binary objects remain in the private `vexora-private-media` bucket and use the authenticated device-scoped Storage policy.
- The chat screen renders image previews, video playback cards, and document cards.
- Save/share downloads bytes through authenticated private Storage access and shares Android content URIs.
- The composer + menu supports picture, video, camera photo, and common document types (PDF, TXT, DOC/DOCX, XLS/XLSX, PPT/PPTX).

## Voice in chat
- The chat composer microphone performs Android speech-to-text and places the recognized words into the message field.
- Gemini Live voice has Start/Stop controls in the chat screen. The long-lived Gemini API key remains server-side; the app receives a short-lived token.
- The unused standalone LiveVoiceActivity was removed.

## Zero-budget media generation policy
- Gemini chat exposes `generate_picture` and `generate_video` function declarations.
- Image and video generation requests are rejected server-side before contacting paid generation models.
- This is intentional: the official Gemini API pricing table does not list a free tier for its image-generation models or Gemini Omni video generation.
- Video playback/save/share works for video attachments already stored in the private bucket. Automatic polling for generated video jobs is not activated while paid job creation is disabled.

## Verification limits
- Android unit tests, lint, debug APK assembly, and unsigned release assembly run in GitHub Actions.
- A real-device test with a signed-in account is still required to confirm camera picker, upload, playback, gallery save, and Android Sharesheet behavior.
