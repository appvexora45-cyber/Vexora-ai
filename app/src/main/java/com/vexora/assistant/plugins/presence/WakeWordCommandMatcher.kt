package com.vexora.assistant.plugins.presence

/** Small, deterministic wake phrase matcher; no microphone dependency. */
object WakeWordCommandMatcher {
    private val wakePattern = Regex("(?i).*?\\b(hey\\s+vexora|hey\\s+vex\\s+ora|vexora|vex\\s+ora)\\b[,.! ]*(.*)$")

    fun extractCommand(recognizedText: String): String? {
        val match = wakePattern.matchEntire(recognizedText.trim()) ?: return null
        return match.groupValues[2].trim()
    }
}
