package com.vexora.assistant.plugins.persona

import com.vexora.assistant.core.plugin.*
import android.content.Intent
import android.net.Uri

/** Local persona controls; generation tools are not exposed without a configured provider. */
class PersonaPlugin : VexoraPlugin {
    private val engine = MoodPersonaEngine()
    override val id = "assistant.persona"
    override val name = "Mood & Persona"
    override val icon = "✨"
    override val category = PluginCategory.PHONE
    override val description = "VEXORA ka response mood, jokes aur music suggestions manage karta hai."
    override val permissions = emptyList<PluginPermission>()
    override val tools = listOf(
        PluginTool("set_mood", "Assistant mood set karein.", listOf(PluginToolInput("mood", "JARVIS, CALM, EMPATHETIC, PLAYFUL, ENTERTAINMENT", required = true))),
        PluginTool("tell_joke", "Ek halka phulka joke sunayein."),
        PluginTool("suggest_song", "Mood ke mutabiq music suggestion dein."),
        PluginTool("play_or_suggest_song", "Music search ko installed browser ya music app mein kholein.", listOf(PluginToolInput("query", "Song ya artist ka naam", required = true))),
        PluginTool("persona_status", "Current mood check karein.")
    )
    fun currentMoodName(): String = engine.mood.name
    fun offlineReply(text: String): String = engine.reply(text).text

    fun executeLocal(toolName: String, arguments: Map<String, String>): String? = when (toolName) {
        "set_mood" -> engine.setMood(arguments["mood"].orEmpty())?.let { "VEXORA mood $it par set ho gaya." }
        "tell_joke" -> engine.joke()
        "suggest_song" -> engine.songSuggestion()
        "persona_status" -> "Current VEXORA mood: ${engine.mood}."
        else -> null
    }

    override suspend fun execute(toolName: String, arguments: Map<String, String>, context: PluginExecutionContext): PluginResult =
        when (toolName) {
            "set_mood" -> {
                val mood = engine.setMood(arguments["mood"].orEmpty())
                if (mood == null) PluginResult.Failure("INVALID_MOOD", "Mood JARVIS, CALM, EMPATHETIC, PLAYFUL ya ENTERTAINMENT hona chahiye.")
                else PluginResult.Success("VEXORA mood $mood par set ho gaya.", mapOf("mood" to mood.name))
            }
            "tell_joke" -> PluginResult.Success(engine.joke())
            "suggest_song" -> PluginResult.Success(engine.songSuggestion())
            "play_or_suggest_song" -> {
                val query = arguments["query"].orEmpty().trim().ifBlank { engine.songSuggestion() }
                runCatching {
                    context.appContext.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(query))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    PluginResult.Success("Music search khol di: $query")
                }.getOrElse { PluginResult.Failure("MUSIC_INTENT_FAILED", "Music search open nahi ho saki.") }
            }
            "persona_status" -> PluginResult.Success("Current VEXORA mood: ${engine.mood}.", mapOf("mood" to engine.mood.name))
            else -> PluginResult.Failure("UNKNOWN_TOOL", "Persona tool nahi mila: $toolName")
        }
}
