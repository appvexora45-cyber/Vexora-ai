package com.vexora.assistant.plugins

sealed interface ParsedDeviceCommand {
    data class Dial(val number: String) : ParsedDeviceCommand
    data class CallContact(val name: String) : ParsedDeviceCommand
    data class ComposeSms(val number: String, val message: String) : ParsedDeviceCommand
    data class SendSms(val number: String, val message: String) : ParsedDeviceCommand
    data object TorchOn : ParsedDeviceCommand
    data object TorchOff : ParsedDeviceCommand
    data object RecorderStart : ParsedDeviceCommand
    data object RecorderPause : ParsedDeviceCommand
    data object RecorderResume : ParsedDeviceCommand
    data object RecorderStop : ParsedDeviceCommand
    data object RecorderList : ParsedDeviceCommand
    data class OpenApp(val target: String) : ParsedDeviceCommand
    data object ListApps : ParsedDeviceCommand
    data object ScreenRead : ParsedDeviceCommand
    data class ScreenTap(val text: String) : ParsedDeviceCommand
    data class ScreenType(val text: String) : ParsedDeviceCommand
    data object ScreenBack : ParsedDeviceCommand
    data object ScreenScroll : ParsedDeviceCommand
    data object WifiSettings : ParsedDeviceCommand
    data object SystemSettings : ParsedDeviceCommand
    data class SetMood(val mood: String) : ParsedDeviceCommand
    data object TellJoke : ParsedDeviceCommand
    data object SuggestSong : ParsedDeviceCommand
    data object PlayLocalMusic : ParsedDeviceCommand
    data object OpenLiveMedia : ParsedDeviceCommand
    data class AnalyzeVision(val source: String? = null) : ParsedDeviceCommand
    data object ReadScreenText : ParsedDeviceCommand
    data class FindOnScreen(val query: String) : ParsedDeviceCommand
    data object CaptureVisionSnapshot : ParsedDeviceCommand
    data class RememberVisionObservation(val note: String) : ParsedDeviceCommand
    data class VisionToPicture(val prompt: String) : ParsedDeviceCommand
    data object VisionToVoice : ParsedDeviceCommand
    data object TapLastFoundVisionElement : ParsedDeviceCommand
    data class VisionToVideo(val prompt: String) : ParsedDeviceCommand
}

/** Deterministic parser for local device actions; AI tool calls use the same tool names. */
object CommandIntentParser {
    fun parseSequence(raw: String): List<ParsedDeviceCommand>? {
        val input = raw.trim()
        if (input.isEmpty()) return null

        // Message bodies and typed text are opaque payloads. Conjunctions
        // inside them must never be interpreted as command separators.
        val payloadCommand = parse(input)
        if (payloadCommand is ParsedDeviceCommand.SendSms ||
            payloadCommand is ParsedDeviceCommand.ComposeSms ||
            payloadCommand is ParsedDeviceCommand.ScreenType
        ) return listOf(payloadCommand)

        val parts = input.split(Regex("(?i)\\s+(?:and then|then|phir|uske baad|aur|and)\\s+"))
        if (parts.isEmpty()) return null
        return parts.map { parse(it) ?: return null }
    }

    fun parse(raw: String): ParsedDeviceCommand? {
        val input = raw.trim()
        if (input.lowercase() in setOf("torch on", "turn torch on", "flashlight on", "light on", "torch start", "torch chalao", "torch jalao", "torch on karo", "torch on kar do", "ٹارچ جلاؤ", "ٹارچ آن کرو")) return ParsedDeviceCommand.TorchOn
        if (input.lowercase() in setOf("torch off", "turn torch off", "flashlight off", "light off", "torch stop", "torch band", "torch band karo", "torch band kar do", "torch bujhao", "ٹارچ بند", "ٹارچ بند کرو")) return ParsedDeviceCommand.TorchOff
        if (input.lowercase() in setOf("start recording", "recording shuru", "recording start", "record karo")) return ParsedDeviceCommand.RecorderStart
        if (input.lowercase() in setOf("pause recording", "recording pause", "recording rok do", "recording waqfa")) return ParsedDeviceCommand.RecorderPause
        if (input.lowercase() in setOf("resume recording", "recording resume", "continue recording", "recording jari rakho")) return ParsedDeviceCommand.RecorderResume
        if (input.lowercase() in setOf("stop recording", "recording band", "recording stop", "recording rok")) return ParsedDeviceCommand.RecorderStop
        if (input.lowercase() in setOf("recordings", "recording list", "list recordings", "meri recordings", "recordings dikhao")) return ParsedDeviceCommand.RecorderList
        Regex("^(?:call|dial|phone|call karo|number milao)\\s+([+0-9() .-]{3,32})$", RegexOption.IGNORE_CASE)
            .find(input)?.let { return ParsedDeviceCommand.Dial(it.groupValues[1].trim()) }
        Regex("^(?:call|phone|call karo)\\s+(?:contact\\s+)?(?:to\\s+)?(.+)$", RegexOption.IGNORE_CASE)
            .find(input)?.let { return ParsedDeviceCommand.CallContact(it.groupValues[1].trim()) }
        Regex("^(?:send sms|send message|send text)\\s+(?:to\\s+)?([+0-9() .-]{3,32})\\s+(?:message\\s+)?(.+)$", RegexOption.IGNORE_CASE).find(input)?.let { return ParsedDeviceCommand.SendSms(it.groupValues[1].trim(), it.groupValues[2].trim()) }
        Regex("^(?:sms|text|message)\\s+(?:to\\s+)?([+0-9() .-]{3,32})\\s+(?:message\\s+)?(.+)$", RegexOption.IGNORE_CASE)
            .find(input)?.let { return ParsedDeviceCommand.ComposeSms(it.groupValues[1].trim(), it.groupValues[2].trim()) }
        if (input.lowercase() in setOf("open wifi settings", "open wi-fi settings", "wifi settings kholo", "wi-fi settings kholo")) return ParsedDeviceCommand.WifiSettings
        if (input.lowercase() in setOf("open settings", "settings kholo", "settings khol do")) return ParsedDeviceCommand.SystemSettings
        if (input.lowercase() in setOf("open live media", "camera kholo", "screen sharing kholo")) return ParsedDeviceCommand.OpenLiveMedia
        if (input.lowercase() in setOf("camera analyze karo", "analyze camera", "analyze vision camera")) return ParsedDeviceCommand.AnalyzeVision("camera")
        if (input.lowercase() in setOf("screen analyze karo", "analyze screen", "analyze vision screen")) return ParsedDeviceCommand.AnalyzeVision("screen")
        if (input.lowercase() in setOf("analyze vision", "analyze_vision", "analyze what you see", "what do you see", "scene analyze karo")) return ParsedDeviceCommand.AnalyzeVision()
        if (input.lowercase() in setOf("read screen text", "read_screen_text", "read this text", "what does this say", "yeh kya likha hai", "is mein kya likha hai", "screen ka text parho")) return ParsedDeviceCommand.ReadScreenText
        Regex("^(?:find on screen|find_on_screen|screen par dhoondo)\\s+(.+)$", RegexOption.IGNORE_CASE).find(input)?.let { return ParsedDeviceCommand.FindOnScreen(it.groupValues[1].trim()) }
        if (input.lowercase() in setOf("capture vision snapshot", "capture_vision_snapshot", "save this visual", "save this snapshot", "isay snapshot mein save karo", "isay save kar lo", "isko save karo")) return ParsedDeviceCommand.CaptureVisionSnapshot
        Regex("^(?:remember this visual(?: note)?|remember visual note|remember_vision_observation|visual yaad rakho)\\s*[:,-]?\\s*(.*)$", RegexOption.IGNORE_CASE).find(input)?.let { return ParsedDeviceCommand.RememberVisionObservation(it.groupValues[1].trim()) }
        Regex("^(?:remix this as|vision_to_picture)\\s+(.+)$", RegexOption.IGNORE_CASE).find(input)?.let { return ParsedDeviceCommand.VisionToPicture(it.groupValues[1].trim()) }
        if (input.lowercase() in setOf("narrate what you see", "voice what you see", "vision_to_voice", "is scene ki narration banao")) return ParsedDeviceCommand.VisionToVoice
        if (input.lowercase() in setOf("click this", "tap this", "tap it", "ab is par click karo", "is par click karo", "ab isay click karo")) return ParsedDeviceCommand.TapLastFoundVisionElement
        Regex("^(?:make a video from this(?: with)?|vision_to_video)\\s*(.*)$", RegexOption.IGNORE_CASE).find(input)?.let { return ParsedDeviceCommand.VisionToVideo(it.groupValues[1].trim()) }
        Regex("^open\\s+(.+)$", RegexOption.IGNORE_CASE).find(input)?.let {
            val target = it.groupValues[1].trim()
            if (target.isNotBlank() && !target.startsWith("recording ", true) && !target.startsWith("audio ", true))
                return ParsedDeviceCommand.OpenApp(target)
        }
        if (input.equals("screen read", true) || input.equals("read screen", true)) return ParsedDeviceCommand.ScreenRead
        Regex("^(?:screen\\s+tap|tap screen)\\s+(.+)$", RegexOption.IGNORE_CASE).find(input)?.let { return ParsedDeviceCommand.ScreenTap(it.groupValues[1].trim()) }
        Regex("^(?:screen\\s+type|type screen)\\s+(.+)$", RegexOption.IGNORE_CASE).find(input)?.let { return ParsedDeviceCommand.ScreenType(it.groupValues[1]) }
        if (input.equals("screen back", true) || input.equals("go back", true)) return ParsedDeviceCommand.ScreenBack
        if (input.equals("screen scroll", true) || input.equals("scroll screen", true)) return ParsedDeviceCommand.ScreenScroll
        Regex("^(?:set mood|mood set|mujhe mood)\\s+(jarvis|calm|empathetic|playful|entertainment)$", RegexOption.IGNORE_CASE).find(input)?.let { return ParsedDeviceCommand.SetMood(it.groupValues[1]) }
        if (input.lowercase() in setOf("tell me a joke", "tell joke", "joke sunao", "mazaq sunao", "mazak sunao")) return ParsedDeviceCommand.TellJoke
        if (input.lowercase() in setOf("suggest a song", "suggest song", "song suggest karo", "music suggest karo")) return ParsedDeviceCommand.SuggestSong
        if (input.lowercase() in setOf("play music", "play local music", "open music player", "music chalao", "gaana chalao", "گانا چلاؤ", "موسیقی چلاؤ")) return ParsedDeviceCommand.PlayLocalMusic
        if (input.lowercase() in setOf("installed apps", "list apps", "apps dikhao", "meri apps dikhao", "show apps"))
            return ParsedDeviceCommand.ListApps
        return null
    }
}
