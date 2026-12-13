package com.vexora.assistant.plugins

import java.util.Locale

/** Shared Unicode-aware word-boundary matching for voice command intents. */
internal object CommandTextMatchers {
    fun containsWholePhrase(value: String, phrase: String): Boolean =
        Regex("(?<![\\p{L}\\p{N}_])" + Regex.escape(phrase.lowercase(Locale.ROOT)) + "(?![\\p{L}\\p{N}_])")
            .containsMatchIn(value.lowercase(Locale.ROOT))

    fun isExplicitReminderCreate(raw: String): Boolean {
        val value = raw.lowercase(Locale.ROOT).trim()
        val explicitPhrases = listOf(
            "remind me", "set reminder", "set a reminder", "create reminder", "create a reminder",
            "add reminder", "add a reminder", "yaad dilana", "yaad dila dena", "yaad karwana",
            "wake me up", "set alarm", "set an alarm", "alarm lagao", "alarm laga do",
            "alarm set karo", "یاد دلانا", "یاد دہانی مقرر کرو", "مجھے یاد دلانا", "الارم لگاؤ"
        )
        return explicitPhrases.any { phrase ->
            ("^(?:(?:please|can you|could you)\\\\s+)?" + Regex.escape(phrase) + "(?![\\\\p{L}\\\\p{N}_])")
                .toRegex().containsMatchIn(value)
        }
    }
}