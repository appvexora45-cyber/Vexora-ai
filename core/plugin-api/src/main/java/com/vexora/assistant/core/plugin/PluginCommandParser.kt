package com.vexora.assistant.core.plugin

import java.util.Locale

enum class InputChannel { TEXT, VOICE }
enum class ProvisionAction { START, ATTACH, STOP, STATUS }
enum class HostTargetType { CURRENT_SCREEN, CURRENT_APP, NAMED_TARGET }
data class HostTarget(val type: HostTargetType, val value: String? = null)
data class PluginCommand(
    val action: ProvisionAction,
    val pluginId: String? = null,
    val target: HostTarget? = null,
    val channel: InputChannel = InputChannel.TEXT,
    val detailNeed: DetailNeed = DetailNeed.BRIEF
)

/** Deterministic parser for typed text and future STT transcripts. */
class PluginCommandParser {
    fun parse(raw: String, plugins: List<BasePlugin>, channel: InputChannel = InputChannel.TEXT, selectedPluginId: String? = null): PluginCommand? {
        val text = raw.trim().lowercase(Locale.ROOT)
        if (text.isBlank()) return null
        val detail = when {
            listOf("detailed", "full mode", "tafseel", "detail mein").any { text.contains(it) } -> DetailNeed.DETAILED
            listOf("explain", "thora detail", "normal detail").any { text.contains(it) } -> DetailNeed.NORMAL
            else -> DetailNeed.BRIEF
        }
        if (listOf("plugin status", "plugins status", "active plugins", "kaunse plugins active", "plugins dikhao").any { text.contains(it) }) {
            return PluginCommand(ProvisionAction.STATUS, channel = channel, detailNeed = detail)
        }

        val stopIntent = listOf("stop", "disable", "band karo", "band kar do", "rok do", "off karo").any { text.contains(it) }
        val attachIntent = listOf("attach", "support", "is app", "is screen", "screen ke sath", "app ke sath", "yahan lagao", "jod do").any { text.contains(it) }
        val startIntent = listOf("start", "run", "launch", "chalu karo", "shuru karo", "plugin chalao", "chalao", "activate", "enable").any { text.contains(it) }
        val action = when {
            stopIntent -> ProvisionAction.STOP
            attachIntent -> ProvisionAction.ATTACH
            startIntent -> ProvisionAction.START
            else -> return null
        }
        val target = if (action == ProvisionAction.ATTACH) when {
            listOf("current app", "this app", "is app", "app ke sath").any { text.contains(it) } -> HostTarget(HostTargetType.CURRENT_APP)
            listOf("current screen", "this screen", "is screen", "screen ke sath", "here", "yahan").any { text.contains(it) } -> HostTarget(HostTargetType.CURRENT_SCREEN)
            else -> Regex("""(?:to|with|for)\s+([a-z0-9_. -]{2,50})$""", RegexOption.IGNORE_CASE)
                .find(raw)?.groupValues?.get(1)?.trim()?.let { HostTarget(HostTargetType.NAMED_TARGET, it) }
                ?: HostTarget(HostTargetType.CURRENT_SCREEN)
        } else null

        val plugin = plugins.firstOrNull { candidate ->
            val id = candidate.id.lowercase(Locale.ROOT).replace('_', ' ')
            val name = candidate.name.lowercase(Locale.ROOT)
            text.contains(id) || text.contains(name)
        } ?: selectedPluginId?.let { id -> plugins.firstOrNull { it.id.equals(id, true) } }

        if (plugin == null) {
            // Generic "plugin start/stop/attach" is still a command; the provisioner returns
            // the installed plugin list instead of silently sending it to cloud chat.
            return if (text.contains("plugin") || selectedPluginId != null)
                PluginCommand(action, target = target, channel = channel, detailNeed = detail)
            else null
        }
        return PluginCommand(action, plugin.id, target, channel, detail)
    }
}
