package com.vexora.assistant.core.voice

import java.util.Locale

data class VoiceCandidate(
    val name: String,
    val languageTag: String,
    val quality: Int,
    val networkRequired: Boolean,
    val features: Set<String> = emptySet()
)

data class VoiceSelection(val voiceName: String, val femaleMatched: Boolean)

/** Deterministic selector; prefer a locally installed female voice for the requested language. */
object VoiceSelectionPolicy {
    private val femaleNameHints = listOf("female", "woman", "samantha", "zira", "susan", "karen", "victoria", "aria", "jenny", "ava")

    fun isFemale(candidate: VoiceCandidate): Boolean {
        val metadata = (candidate.features + candidate.name).joinToString(" ").lowercase(Locale.ROOT)
        return metadata.contains("gender=female") ||
            metadata.contains("gender_female") ||
            femaleNameHints.any { it in metadata }
    }

    fun select(candidates: List<VoiceCandidate>, languageTag: String, preferFemale: Boolean): VoiceSelection? {
        if (candidates.isEmpty()) return null
        val requestedLanguage = Locale.forLanguageTag(languageTag).language
        val matching = candidates.filter {
            requestedLanguage.isBlank() || Locale.forLanguageTag(it.languageTag).language == requestedLanguage
        }.ifEmpty { candidates }
        val ordered = matching.sortedWith(
            compareBy<VoiceCandidate> { it.networkRequired }
                .thenByDescending { it.quality }
                .thenBy { it.name }
        )
        val selected = if (preferFemale) ordered.firstOrNull(::isFemale) ?: ordered.first() else ordered.first()
        return VoiceSelection(selected.name, preferFemale && isFemale(selected))
    }
}
