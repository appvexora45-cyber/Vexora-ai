package com.vexora.assistant.plugins

sealed interface ParsedDeviceCommand {
    data class Dial(val number: String) : ParsedDeviceCommand
    data class CallContact(val name: String) : ParsedDeviceCommand
    data class ComposeSms(val number: String, val message: String) : ParsedDeviceCommand
    data class OpenApp(val target: String) : ParsedDeviceCommand
    data object ListApps : ParsedDeviceCommand
}

/** Deterministic parser for local device actions; AI tool calls use the same tool names. */
object CommandIntentParser {
    fun parseSequence(raw: String): List<ParsedDeviceCommand>? {
        val parts = raw.trim().split(Regex("(?i)\\\\s+(?:and then|then|phir|uske baad)\\\\s+"))
        if (parts.isEmpty()) return null
        return parts.map { parse(it) ?: return null }
    }

    fun parse(raw: String): ParsedDeviceCommand? {
        val input = raw.trim()
        Regex("^(?:call|dial|phone|call karo|number milao)\\s+([+0-9() .-]{3,32})$", RegexOption.IGNORE_CASE)
            .find(input)?.let { return ParsedDeviceCommand.Dial(it.groupValues[1].trim()) }
        Regex("^(?:call|phone|call karo)\\s+(?:to\\s+)?(.+)$", RegexOption.IGNORE_CASE)
            .find(input)?.let { return ParsedDeviceCommand.CallContact(it.groupValues[1].trim()) }
        Regex("^(?:sms|text|message)\\s+(?:to\\s+)?([+0-9() .-]{3,32})\\s+(?:message\\s+)?(.+)$", RegexOption.IGNORE_CASE)
            .find(input)?.let { return ParsedDeviceCommand.ComposeSms(it.groupValues[1].trim(), it.groupValues[2].trim()) }
        Regex("^open\\s+(.+)$", RegexOption.IGNORE_CASE).find(input)?.let {
            val target = it.groupValues[1].trim()
            if (target.isNotBlank() && !target.startsWith("recording ", true) && !target.startsWith("audio ", true))
                return ParsedDeviceCommand.OpenApp(target)
        }
        if (input.lowercase() in setOf("installed apps", "list apps", "apps dikhao", "meri apps dikhao", "show apps"))
            return ParsedDeviceCommand.ListApps
        return null
    }
}
