package com.vexora.assistant.plugins.persona

enum class VexoraMood { JARVIS, CALM, EMPATHETIC, PLAYFUL, ENTERTAINMENT }
data class PersonaReply(val mood: VexoraMood, val text: String)

class MoodPersonaEngine(initial: VexoraMood = VexoraMood.JARVIS) {
    var mood: VexoraMood = initial
        private set
    private var jokeIndex = 0
    private var songIndex = 0

    fun setMood(value: String): VexoraMood? {
        val normalized = value.trim().uppercase().replace('-', '_').replace(' ', '_')
        val parsed = runCatching { VexoraMood.valueOf(normalized) }.getOrNull() ?: return null
        mood = parsed
        return mood
    }

    fun respondToTone(text: String): VexoraMood {
        val value = text.lowercase()
        mood = when {
            listOf("sad", "upset", "pareshan", "udaas", "dard", "sorry").any(value::contains) -> VexoraMood.EMPATHETIC
            listOf("joke", "funny", "mazaq", "mazak", "haha").any(value::contains) -> VexoraMood.PLAYFUL
            listOf("calm", "relax", "sukoon", "tension").any(value::contains) -> VexoraMood.CALM
            listOf("song", "music", "movie", "entertain").any(value::contains) -> VexoraMood.ENTERTAINMENT
            else -> mood
        }
        return mood
    }

    fun joke(): String = JOKES[(jokeIndex++ % JOKES.size)]
    fun songSuggestion(): String = SONG_SUGGESTIONS[(songIndex++ % SONG_SUGGESTIONS.size)]
    fun reply(text: String): PersonaReply {
        respondToTone(text)
        return PersonaReply(mood, when (mood) {
            VexoraMood.JARVIS -> "Ji, command receive ho gayi. Main action check kar raha hoon."
            VexoraMood.CALM -> "Aahista se karte hain. Main aapki madad ke liye yahan hoon."
            VexoraMood.EMPATHETIC -> "Mujhe afsos hai ke aap pareshan hain. Aap batayein, main sun raha hoon."
            VexoraMood.PLAYFUL -> joke()
            VexoraMood.ENTERTAINMENT -> songSuggestion()
        })
    }
    companion object {
        private val JOKES = listOf("Computer ne chai kyun nahi pi? Uska system already garam tha!", "Wi-Fi udaas kyun tha? Uska connection toot gaya tha.")
        private val SONG_SUGGESTIONS = listOf("Aaj ke mood ke liye soft acoustic playlist try karein.", "Energy chahiye to upbeat pop ya instrumental playlist chala sakte hain.")
    }
}
