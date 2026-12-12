package com.vexora.assistant.plugins

enum class OfflineCommandAvailability {
    LOCAL_ACTION,
    SCREEN_AUTOMATION,
    SETTINGS_SHORTCUT,
    NEEDS_ADAPTER
}

data class OfflineAlphabetCommand(
    val phrase: String,
    val actionId: String?,
    val availability: OfflineCommandAvailability,
    val note: String
)

data class OfflineAlphabetGroup(
    val letter: Char,
    val title: String,
    val commands: List<OfflineAlphabetCommand>
)

/**
 * Discoverable A-Z offline command map.
 *
 * This is intentionally a capability catalogue, not an executor. Commands marked
 * NEEDS_ADAPTER are shown honestly and must not be sent to UniversalActionRegistry
 * until a real Android/plugin handler has been implemented and tested.
 */
object OfflineAlphabetCommandCatalog {
    val groups: List<OfflineAlphabetGroup> = listOf(
        group('A', "Apps", cmd("open WhatsApp", "open_app", OfflineCommandAvailability.LOCAL_ACTION, "Installed app launcher"), cmd("list apps", "list_apps", OfflineCommandAvailability.LOCAL_ACTION, "Installed app list")),
        group('B', "Bluetooth", cmd("open Bluetooth settings", "open_system_settings", OfflineCommandAvailability.SETTINGS_SHORTCUT, "Opens Android settings; does not silently toggle Bluetooth"), cmd("connect Bluetooth device", null, OfflineCommandAvailability.NEEDS_ADAPTER, "Needs a device-pairing flow")),
        group('C', "Camera", cmd("open camera", "open_live_media", OfflineCommandAvailability.LOCAL_ACTION, "Opens VEXORA live media screen"), cmd("analyze camera", null, OfflineCommandAvailability.NEEDS_ADAPTER, "Needs an active camera/vision session")),
        group('D', "Display and date", cmd("open display settings", "open_system_settings", OfflineCommandAvailability.SETTINGS_SHORTCUT, "Android settings shortcut"), cmd("open date and time settings", "open_system_settings", OfflineCommandAvailability.SETTINGS_SHORTCUT, "Android settings shortcut")),
        group('E', "Email", cmd("open email", "open_app", OfflineCommandAvailability.LOCAL_ACTION, "Opens an installed email app"), cmd("type email draft", null, OfflineCommandAvailability.SCREEN_AUTOMATION, "Requires Accessibility permission and a visible editor")),
        group('F', "Flashlight", cmd("turn flashlight on", "torch_on", OfflineCommandAvailability.LOCAL_ACTION, "Uses the torch plugin"), cmd("turn flashlight off", "torch_off", OfflineCommandAvailability.LOCAL_ACTION, "Uses the torch plugin")),
        group('G', "Gallery", cmd("open gallery", "open_app", OfflineCommandAvailability.LOCAL_ACTION, "Opens an installed gallery/photos app"), cmd("search gallery", null, OfflineCommandAvailability.NEEDS_ADAPTER, "Needs a gallery-specific UI adapter")),
        group('H', "Home and help", cmd("go to home screen", null, OfflineCommandAvailability.NEEDS_ADAPTER, "Requires a dedicated global HOME action"), cmd("help with offline commands", null, OfflineCommandAvailability.LOCAL_ACTION, "Can be answered from this local catalogue")),
        group('I', "Internet", cmd("open internet settings", "open_wifi_settings", OfflineCommandAvailability.SETTINGS_SHORTCUT, "Opens Wi-Fi/network settings"), cmd("check internet mode", null, OfflineCommandAvailability.LOCAL_ACTION, "Reads the local connectivity monitor")),
        group('J', "Jokes", cmd("tell me a joke", "tell_joke", OfflineCommandAvailability.LOCAL_ACTION, "Local persona response"), cmd("suggest a song", "suggest_song", OfflineCommandAvailability.LOCAL_ACTION, "Local persona response")),
        group('K', "Keyboard", cmd("type text into focused field", "screen_type", OfflineCommandAvailability.SCREEN_AUTOMATION, "Requires Accessibility permission and a focused editable field"), cmd("open keyboard settings", "open_system_settings", OfflineCommandAvailability.SETTINGS_SHORTCUT, "Android settings shortcut")),
        group('L', "Local media", cmd("play local music", "open_local_music", OfflineCommandAvailability.LOCAL_ACTION, "Opens installed local music player"), cmd("open files", "open_app", OfflineCommandAvailability.LOCAL_ACTION, "Opens an installed file manager")),
        group('M', "Messages", cmd("compose SMS", "compose_sms", OfflineCommandAvailability.LOCAL_ACTION, "Uses the SMS composer/permission flow"), cmd("send SMS", "send_sms", OfflineCommandAvailability.LOCAL_ACTION, "Requires explicit send approval and Android permission")),
        group('N', "Notifications", cmd("open notification settings", "open_system_settings", OfflineCommandAvailability.SETTINGS_SHORTCUT, "Android settings shortcut"), cmd("read notifications", null, OfflineCommandAvailability.NEEDS_ADAPTER, "Needs a separately enabled notification-listener service")),
        group('O', "Open", cmd("open an installed app", "open_app", OfflineCommandAvailability.LOCAL_ACTION, "App launcher"), cmd("show installed apps", "list_apps", OfflineCommandAvailability.LOCAL_ACTION, "App launcher")),
        group('P', "Phone", cmd("dial a phone number", "dial_phone", OfflineCommandAvailability.LOCAL_ACTION, "Opens the phone/dialer flow"), cmd("call a contact", "call_contact", OfflineCommandAvailability.LOCAL_ACTION, "Contact match and call approval flow")),
        group('Q', "Quick controls", cmd("open quick settings", "open_system_settings", OfflineCommandAvailability.SETTINGS_SHORTCUT, "Opens Android system settings; quick-panel expansion is device-dependent"), cmd("stop screen automation", null, OfflineCommandAvailability.LOCAL_ACTION, "Use the existing screen-workflow cancellation control")),
        group('R', "Recorder", cmd("start recording", "recording_start", OfflineCommandAvailability.LOCAL_ACTION, "Recorder plugin"), cmd("list recordings", "recording_list", OfflineCommandAvailability.LOCAL_ACTION, "Recorder plugin")),
        group('S', "Screen", cmd("read screen", "screen_read", OfflineCommandAvailability.SCREEN_AUTOMATION, "Requires Accessibility permission"), cmd("scroll screen", "screen_scroll", OfflineCommandAvailability.SCREEN_AUTOMATION, "Requires Accessibility permission")),
        group('T', "Torch", cmd("torch on", "torch_on", OfflineCommandAvailability.LOCAL_ACTION, "Torch plugin"), cmd("torch off", "torch_off", OfflineCommandAvailability.LOCAL_ACTION, "Torch plugin")),
        group('U', "Utilities", cmd("open system settings", "open_system_settings", OfflineCommandAvailability.SETTINGS_SHORTCUT, "Android settings shortcut"), cmd("open calculator", "open_app", OfflineCommandAvailability.LOCAL_ACTION, "Opens an installed calculator")),
        group('V', "Vision", cmd("read visible screen text", "read_screen_text", OfflineCommandAvailability.SCREEN_AUTOMATION, "Requires Accessibility permission"), cmd("analyze what is visible", null, OfflineCommandAvailability.NEEDS_ADAPTER, "Needs an active vision model/session")),
        group('W', "Wi-Fi", cmd("open Wi-Fi settings", "open_wifi_settings", OfflineCommandAvailability.SETTINGS_SHORTCUT, "Android Wi-Fi settings"), cmd("open web browser", "open_app", OfflineCommandAvailability.LOCAL_ACTION, "Opens an installed browser; web content itself needs internet")),
        group('X', "eXit", cmd("go back", "screen_back", OfflineCommandAvailability.SCREEN_AUTOMATION, "Requires Accessibility permission"), cmd("cancel current automation", null, OfflineCommandAvailability.LOCAL_ACTION, "Use the existing screen-workflow cancellation control")),
        group('Y', "YouTube and TikTok", cmd("open TikTok", "open_app", OfflineCommandAvailability.LOCAL_ACTION, "Opens the installed app"), cmd("scroll to next video", "screen_scroll", OfflineCommandAvailability.SCREEN_AUTOMATION, "Requires Accessibility permission; target app must expose a scrollable node")),
        group('Z', "Zero-data and ZIP", cmd("check zero-data/offline status", null, OfflineCommandAvailability.LOCAL_ACTION, "Reads connectivity state without a cloud request"), cmd("zip a file", null, OfflineCommandAvailability.NEEDS_ADAPTER, "Needs a local file/archive plugin"))
    )

    private val byPhrase = groups.flatMap { group -> group.commands.map { group.letter to it } }
        .associateBy { normalize(it.second.phrase) }

    fun findExact(phrase: String): Pair<Char, OfflineAlphabetCommand>? = byPhrase[normalize(phrase)]

    /** Builds a request only for a command backed by an existing local action handler. */
    fun actionRequestForExact(
        phrase: String,
        parameters: Map<String, String> = emptyMap()
    ): ActionRequest? {
        val command = findExact(phrase)?.second ?: return null
        if (command.availability != OfflineCommandAvailability.LOCAL_ACTION) return null
        val actionId = command.actionId ?: return null
        val required = when (actionId) {
            "open_app" -> listOf("app")
            "dial_phone" -> listOf("number")
            "call_contact" -> listOf("name")
            "compose_sms", "send_sms" -> listOf("number", "message")
            else -> emptyList()
        }
        if (required.any { parameters[it].isNullOrBlank() }) return null
        return ActionRequest(actionId, parameters)
    }

    fun commandsFor(letter: Char): OfflineAlphabetGroup? =
        groups.firstOrNull { it.letter == letter.uppercaseChar() }

    fun isCompleteAlphabet(): Boolean =
        groups.map { it.letter } == ('A'..'Z').toList() && groups.all { it.commands.size >= 2 }

    fun availabilitySummary(): Map<OfflineCommandAvailability, Int> =
        groups.flatMap { it.commands }.groupingBy { it.availability }.eachCount()

    private fun group(letter: Char, title: String, vararg commands: OfflineAlphabetCommand) =
        OfflineAlphabetGroup(letter, title, commands.toList())

    private fun cmd(
        phrase: String,
        actionId: String?,
        availability: OfflineCommandAvailability,
        note: String
    ) = OfflineAlphabetCommand(phrase, actionId, availability, note)

    private fun normalize(value: String) = value.lowercase().trim().replace(Regex("\\s+"), " ")
}
