package com.vexora.assistant.plugins.persona

import com.vexora.assistant.core.plugin.*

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
        PluginTool("persona_status", "Current mood check karein.")
    )
    override suspend fun execute(toolName: String, arguments: Map<String, String>, context: PluginExecutionContext): PluginResult =
        when (toolName) {
            "set_mood" -> {
                val mood = engine.setMood(arguments["mood"].orEmpty())
                if (mood == null) PluginResult.Failure("INVALID_MOOD", "Mood JARVIS, CALM, EMPATHETIC, PLAYFUL ya ENTERTAINMENT hona chahiye.")
                else PluginResult.Success("VEXORA mood $mood par set ho gaya.", mapOf("mood" to mood.name))
            }
            "tell_joke" -> PluginResult.Success(engine.joke())
            "suggest_song" -> PluginResult.Success(engine.songSuggestion())
            "persona_status" -> PluginResult.Success("Current VEXORA mood: ${engine.mood}.", mapOf("mood" to engine.mood.name))
            else -> PluginResult.Failure("UNKNOWN_TOOL", "Persona tool nahi mila: $toolName")
        }
}
