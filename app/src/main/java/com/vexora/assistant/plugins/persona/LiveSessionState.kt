package com.vexora.assistant.plugins.persona

enum class LiveSessionMode { IDLE, CONNECTING, LISTENING, THINKING, SPEAKING, CAMERA_ACTIVE, SCREEN_SHARING, PAUSED, ENDED, ERROR }
data class LiveSessionState(val mode: LiveSessionMode = LiveSessionMode.IDLE, val microphoneMuted: Boolean = false, val cameraEnabled: Boolean = false, val screenSharing: Boolean = false, val error: String? = null)

object LiveSessionReducer {
    fun reduce(state: LiveSessionState, event: Event): LiveSessionState = when (event) {
        Event.Start -> state.copy(mode = LiveSessionMode.CONNECTING, error = null)
        Event.Connected -> state.copy(mode = LiveSessionMode.LISTENING)
        Event.UserSpeech -> if (state.microphoneMuted) state else state.copy(mode = LiveSessionMode.LISTENING)
        Event.Thinking -> state.copy(mode = LiveSessionMode.THINKING)
        Event.Speaking -> state.copy(mode = LiveSessionMode.SPEAKING)
        Event.BargeIn -> state.copy(mode = LiveSessionMode.LISTENING)
        Event.ToggleMute -> state.copy(microphoneMuted = !state.microphoneMuted)
        Event.CameraStarted -> state.copy(cameraEnabled = true, mode = LiveSessionMode.CAMERA_ACTIVE)
        Event.CameraStopped -> state.copy(cameraEnabled = false, mode = LiveSessionMode.LISTENING)
        Event.ScreenShareStarted -> state.copy(screenSharing = true, mode = LiveSessionMode.SCREEN_SHARING)
        Event.ScreenShareStopped -> state.copy(screenSharing = false, mode = LiveSessionMode.LISTENING)
        Event.Pause -> state.copy(mode = LiveSessionMode.PAUSED)
        Event.Fail -> state.copy(mode = LiveSessionMode.ERROR, error = "Live session could not continue.")
        Event.End -> LiveSessionState(mode = LiveSessionMode.ENDED)
    }
    sealed interface Event {
        data object Start : Event
        data object Connected : Event
        data object UserSpeech : Event
        data object Thinking : Event
        data object Speaking : Event
        data object BargeIn : Event
        data object ToggleMute : Event
        data object CameraStarted : Event
        data object CameraStopped : Event
        data object ScreenShareStarted : Event
        data object ScreenShareStopped : Event
        data object Pause : Event
        data object Fail : Event
        data object End : Event
    }
}
