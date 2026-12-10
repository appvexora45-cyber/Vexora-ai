package com.vexora.assistant.plugins.presence

/** Pure state transitions shared by service/orb UI and unit tests. */
enum class PresenceMode { IDLE, LISTENING, THINKING, SPEAKING, PAUSED }

object PresenceStateMachine {
    fun afterWakeWord(): PresenceMode = PresenceMode.LISTENING
    fun afterCommandCaptured(): PresenceMode = PresenceMode.THINKING
    fun afterResponseStarted(): PresenceMode = PresenceMode.SPEAKING
    fun afterResponseFinished(backgroundEnabled: Boolean): PresenceMode =
        if (backgroundEnabled) PresenceMode.LISTENING else PresenceMode.IDLE
    fun afterPause(): PresenceMode = PresenceMode.PAUSED
    fun afterStop(): PresenceMode = PresenceMode.IDLE
}
