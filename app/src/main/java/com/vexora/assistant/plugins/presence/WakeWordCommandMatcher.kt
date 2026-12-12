package com.vexora.assistant.plugins.presence

/** Small, deterministic wake phrase matcher; no microphone dependency. */
object WakeWordCommandMatcher {
    // Include common spoken/ASR spellings for VEXORA. Keep this deterministic
    // and require the wake phrase at the beginning to avoid accidental triggers.
    private val wakePattern = Regex(
        "(?i)^(?:hey|hello|hi)?\\s*(?:vexora|vex\\s+ora|vaxora|vax\\s+ora|exora)(?:\\b|\\s|[,!.])\\s*[,!.]?\\s*(.*)$"
    )

    fun extractCommand(recognizedText: String): String? {
        val match = wakePattern.matchEntire(recognizedText.trim()) ?: return null
        return match.groupValues[1].trim()
    }
}
