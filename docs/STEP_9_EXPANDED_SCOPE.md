# Step 9 expanded scope — implementation status

## Existing implementation
- User-started microphone foreground service, wake phrase matcher, persistent pause/resume/stop notification.
- Floating draggable overlay with idle/listening/thinking/speaking states and dismiss gesture.
- Existing VoiceScreen hands recognized commands into MainActivity and CommandRouter; SecurityPlugin protects sensitive voice commands.
- CommandMemoryBrain and PluginRegistry remain the existing command and plugin sources of truth.

## Added foundations
- MoodPersonaEngine: explicit persona modes, basic tone cues, jokes, and music suggestions.
- PersonaPlugin: exposes mood/joke/song controls in Plugins Hub.
- LiveSessionReducer: testable listening/thinking/speaking, barge-in, mute, camera and screen-share state transitions.
- DualTtsEngine: Android TextToSpeech wrapper with enable, mute, stop, and release controls.

## Not yet a complete media/live pipeline
This change does not add a WebRTC/realtime voice transport, CameraX/Camera2 live preview, MediaProjection consent Activity/service, or configured image/audio/video generation provider. The reducer and TTS wrapper are foundations only. Android TTS is spoken response output, not downloadable voice-generation media. Do not advertise these features as live until the missing integrations and device tests are complete.

## Android consent
- Camera requires runtime CAMERA permission and an active camera lifecycle.
- Screen capture requires the system MediaProjection consent dialog for each session and a foreground service with the mediaProjection type; the user must be able to stop sharing.
- Microphone foreground service requires RECORD_AUDIO and an eligible visible user-start flow on current Android versions.
- Overlay permission is optional; if denied, controls remain available in-app and via notification.

## Media generation
No image, speech-generation, or video-generation backend is configured in this project. Show provider-not-configured rather than pretending generation succeeded.
