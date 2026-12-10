package com.vexora.assistant.plugins.persona

enum class VexoraMood { JARVIS, CALM, EMPATHETIC, PLAYFUL, ENTERTAINMENT }
data class PersonaReply(val mood: VexoraMood, val text: String)

/** Deterministic local persona; all templates work without a model or network. */
class MoodPersonaEngine(initial: VexoraMood = VexoraMood.JARVIS) {
    var mood: VexoraMood = initial
        private set
    private var jokeIndex = 0
    private var songIndex = 0
    private val moodHistory = ArrayDeque<VexoraMood>().apply { addLast(initial) }

    fun setMood(value: String): VexoraMood? {
        val normalized = value.trim().uppercase().replace('-', '_').replace(' ', '_')
        val parsed = runCatching { VexoraMood.valueOf(normalized) }.getOrNull() ?: return null
        setCurrentMood(parsed)
        return mood
    }

    private fun setCurrentMood(value: VexoraMood) {
        mood = value
        if (moodHistory.lastOrNull() != value) moodHistory.addLast(value)
        while (moodHistory.size > 20) moodHistory.removeFirst()
    }

    fun recentMoodHistory(): List<VexoraMood> = moodHistory.toList().asReversed()

    fun respondToTone(text: String): VexoraMood {
        val value = text.lowercase()
        val next = when {
            listOf("sad", "upset", "pareshan", "udaas", "dard", "sorry", "lonely", "tanha", "اداس", "پریشان").any(value::contains) -> VexoraMood.EMPATHETIC
            listOf("joke", "funny", "mazaq", "mazak", "haha", "lol", "ہنساؤ").any(value::contains) -> VexoraMood.PLAYFUL
            listOf("calm", "relax", "sukoon", "tension", "stress", "calm down", "سکون").any(value::contains) -> VexoraMood.CALM
            listOf("song", "music", "movie", "entertain", "gaana", "گانا", "موسیقی").any(value::contains) -> VexoraMood.ENTERTAINMENT
            else -> mood
        }
        setCurrentMood(next)
        return mood
    }

    fun joke(): String = JOKES[(jokeIndex++ % JOKES.size)]
    fun songSuggestion(): String = SONG_SUGGESTIONS[(songIndex++ % SONG_SUGGESTIONS.size)]
    fun reply(text: String): PersonaReply {
        respondToTone(text)
        val response = when (mood) {
            VexoraMood.JARVIS -> listOf("Ji, command receive ho gayi. Main action check kar raha hoon.", "Certainly. Main aapka agla qadam tayyar karta hoon.").random()
            VexoraMood.CALM -> listOf("Aahista se karte hain. Ek waqt mein ek qadam.", "Pehle gehri saans lein. Main yahin hoon, madad karta hoon.").random()
            VexoraMood.EMPATHETIC -> listOf("Mujhe afsos hai ke aap pareshan hain. Aap batayein, main sun raha hoon.", "Aapki baat aham hai. Jaldi ki zaroorat nahi; main sun raha hoon.").random()
            VexoraMood.PLAYFUL -> joke()
            VexoraMood.ENTERTAINMENT -> songSuggestion()
        }
        return PersonaReply(mood, response)
    }

    companion object {
        private val JOKES = listOf(
            "Computer ne chai kyun nahi pi? Uska system already garam tha!",
            "Wi-Fi udaas kyun tha? Uska connection toot gaya tha.",
            "Programmer ne thandi chai kyun pi? Kyun ke us mein Java tha!",
            "Mobile gym kyun gaya? Uski battery weak ho rahi thi!"
        )
        private val SONG_SUGGESTIONS = listOf(
            "Aaj ke mood ke liye soft acoustic playlist try karein.",
            "Energy chahiye to upbeat pop ya instrumental playlist chala sakte hain.",
            "Relax karne ke liye halka instrumental ya nature sounds sun sakte hain."
        )
    }
}
