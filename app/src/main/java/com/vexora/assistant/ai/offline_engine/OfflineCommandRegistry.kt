package com.vexora.assistant.ai.offline_engine

data class OfflineCommandDefinition(
    val letter: Char,
    val title: String,
    val actionId: String,
    val description: String,
    val phrases: List<String>
)

data class OfflineCommandMatch(
    val definition: OfflineCommandDefinition,
    val matchedPhrase: String
)

/**
 * Local A-Z command registry. It resolves an intent only; platform-specific actions
 * are executed by OfflineActionExecutor after permission and capability checks.
 */
object OfflineCommandRegistry {
    val commands: List<OfflineCommandDefinition> = listOf(
        cmd('A', "Set alarm", "device.alarm.create", "Create a local alarm.", "alarm lagao", "alarm set karo", "subah alarm", "set alarm", "wake me up"),
        cmd('A', "Open apps", "app.open", "Open an installed app by name.", "app kholo", "application open", "open app"),
        cmd('B', "Bluetooth settings", "device.bluetooth.settings", "Open Bluetooth controls.", "bluetooth kholo", "bluetooth on karo", "bluetooth settings"),
        cmd('B', "Battery status", "device.battery.status", "Read battery and charging status.", "battery kitni hai", "battery status", "charge kitna hai"),
        cmd('C', "Open camera", "app.camera.open", "Launch the camera.", "camera kholo", "photo lo", "open camera"),
        cmd('C', "Open contacts", "app.contacts.open", "Launch contacts.", "contacts kholo", "number dikhao", "open contacts"),
        cmd('D', "Device information", "device.info", "Show device model and Android version.", "device info", "phone ki details", "mobile details", "device information"),
        cmd('D', "Do not disturb", "device.dnd.settings", "Open Do Not Disturb settings.", "silent mode", "do not disturb", "dnd kholo"),
        cmd('E', "Open email", "app.email.open", "Launch the default email app.", "email kholo", "mail kholo", "open email"),
        cmd('E', "Accessibility settings", "device.accessibility.settings", "Open accessibility settings.", "accessibility kholo", "screen reader settings"),
        cmd('F', "Flashlight", "device.flashlight.toggle", "Toggle the camera flashlight when permitted.", "torch on", "flashlight on", "torch band", "flashlight kholo"),
        cmd('F', "Open files", "app.files.open", "Launch the file manager.", "files kholo", "file manager", "downloads kholo"),
        cmd('G', "Open gallery", "app.gallery.open", "Launch photos or gallery.", "gallery kholo", "photos kholo", "open gallery"),
        cmd('G', "Location settings", "device.location.settings", "Open location settings.", "location on karo", "gps kholo", "location settings"),
        cmd('H', "Hotspot settings", "device.hotspot.settings", "Open hotspot settings.", "hotspot kholo", "hotspot on karo", "wifi hotspot"),
        cmd('H', "Home screen", "device.home", "Return to the home screen.", "home screen", "ghar jao", "go home"),
        cmd('I', "Internet settings", "device.internet.settings", "Open network and internet settings.", "internet settings", "network kholo", "data settings"),
        cmd('I', "Installed apps", "device.apps.list", "Show installed applications.", "installed apps", "apps ki list", "mere apps dikhao"),
        cmd('J', "Jot a note", "vault.note.create", "Create a local note.", "note likho", "jaldi note", "jot this down", "save note"),
        cmd('J', "Jump to downloads", "app.downloads.open", "Open the downloads folder.", "downloads open", "download folder", "download dikhao"),
        cmd('K', "Keyboard settings", "device.keyboard.settings", "Open keyboard and input settings.", "keyboard settings", "keyboard kholo", "input method"),
        cmd('K', "Keep screen on settings", "device.display.timeout", "Open screen timeout settings.", "screen timeout", "screen jaldi band hoti", "keep screen on"),
        cmd('L', "Location permission settings", "device.app.location.permissions", "Open app location permission controls.", "location permission", "app location access"),
        cmd('L', "Lock screen", "device.screen.lock", "Lock the device when permitted.", "phone lock karo", "screen lock", "lock phone"),
        cmd('M', "Open messages", "app.messages.open", "Launch the SMS app.", "messages kholo", "sms kholo", "open messages"),
        cmd('M', "Run macro", "macro.run", "Run a saved local macro by name.", "macro chalao", "quick macro", "night mode macro", "run macro"),
        cmd('N', "Open notes vault", "vault.search", "Search saved local notes and files.", "offline vault", "meri notes mein dhoondo", "saved notes search", "notes mein search"),
        cmd('N', "Create reminder", "device.reminder.create", "Create a local reminder.", "reminder lagao", "yaad dilana", "create reminder"),
        cmd('O', "Open app by name", "app.open", "Launch an installed app.", "open", "kholo", "chalao", "start app"),
        cmd('O', "Optimize battery", "device.battery.settings", "Open battery optimization settings.", "battery optimize", "battery bachao", "power settings"),
        cmd('P', "Power saver", "device.power_saver.settings", "Open battery saver controls.", "power saver", "battery saver", "power saving mode"),
        cmd('P', "Phone information", "device.info", "Show phone information.", "phone info", "mere phone ki details", "about phone"),
        cmd('Q', "System settings", "device.settings", "Open Android system settings when the quick settings panel is unavailable.", "quick settings", "control panel kholo", "quick panel"),
        cmd('Q', "QR scanner", "app.qr_scanner.open", "Open a QR scanning feature if installed.", "qr scan", "qr code scan karo", "scanner kholo"),
        cmd('R', "Voice recorder", "app.recorder.open", "Launch the recorder.", "recording kholo", "voice recorder", "record audio"),
        cmd('R', "Create reminder", "device.reminder.create", "Create a local reminder.", "reminder", "mujhe yaad dilao", "remind me"),
        cmd('S', "Open settings", "device.settings", "Open Android settings.", "settings kholo", "setting kholo", "open settings"),
        cmd('S', "Take screenshot", "device.screenshot", "Capture the screen where OS policy permits.", "screenshot lo", "screen shot", "take screenshot"),
        cmd('T', "Set timer", "device.timer.create", "Create a local timer.", "timer lagao", "10 minute timer", "set timer"),
        cmd('T', "Toggle torch", "device.flashlight.toggle", "Toggle flashlight.", "torch", "flashlight", "light on karo"),
        cmd('U', "USB settings", "device.usb.settings", "Open USB preferences.", "usb settings", "usb kholo", "usb connection"),
        cmd('U', "Usage and data status", "device.usage.status", "Show daily mobile-data usage and app usage.", "data kitna use hua", "usage status", "daily data"),
        cmd('V', "Volume controls", "device.volume.settings", "Open volume controls.", "volume badhao", "awaaz kam karo", "volume settings"),
        cmd('V', "VPN settings", "device.vpn.settings", "Open VPN settings.", "vpn kholo", "vpn settings"),
        cmd('W', "Wi-Fi settings", "device.wifi.settings", "Open Wi-Fi controls.", "wifi kholo", "wifi on karo", "wireless settings"),
        cmd('W', "Open wallet", "app.wallet.open", "Launch a wallet app if installed.", "wallet kholo", "payments app"),
        cmd('X', "Exit current app", "device.back", "Navigate back or leave the current screen.", "exit app", "back jao", "wapas jao", "close current screen"),
        cmd('X', "App information", "device.app.info", "Open details for the current app.", "app info", "application details"),
        cmd('Y', "Open YouTube", "app.youtube.open", "Launch YouTube if installed.", "youtube kholo", "videos kholo", "open youtube"),
        cmd('Y', "Open your downloads", "app.downloads.open", "Open downloaded files.", "mere downloads", "downloaded files"),
        cmd('Z', "Zip files", "files.zip.create", "Create a ZIP archive from selected files.", "zip banao", "files compress karo", "create zip"),
        cmd('Z', "Zero-data status", "network.zero_data.status", "Show offline mode and data budget status.", "zero data status", "offline status", "kitna data bacha")
    )

    private val indexed: List<Pair<OfflineCommandDefinition, String>> = commands.flatMap { definition ->
        (definition.phrases + definition.title.lowercase()).map { definition to normalize(it) }
    }.distinctBy { it.second }

    init {
        require(commands.map { it.letter }.toSet() == ('A'..'Z').toSet()) {
            "Offline command registry must cover every letter A-Z"
        }
        require(commands.all { it.phrases.isNotEmpty() && it.actionId.isNotBlank() })
    }

    fun match(raw: String): OfflineCommandMatch? {
        val query = normalize(raw)
        if (query.isBlank()) return null
        return indexed
            .asSequence()
            .filter { (_, phrase) -> phrase.isNotBlank() && (query == phrase || query.contains(phrase) || (query.split(' ').size >= 2 && phrase.contains(query))) }
            .sortedWith(compareByDescending<Pair<OfflineCommandDefinition, String>> { it.second.length }
                .thenBy { it.first.letter })
            .firstOrNull()
            ?.let { OfflineCommandMatch(it.first, it.second) }
    }

    fun commandsFor(letter: Char): List<OfflineCommandDefinition> =
        commands.filter { it.letter.equals(letter, ignoreCase = true) }

    fun normalize(value: String): String = value
        .lowercase()
        .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
        .replace(Regex("\\bwi\\s+fi\\b"), "wifi")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun cmd(letter: Char, title: String, actionId: String, description: String, vararg phrases: String) =
        OfflineCommandDefinition(letter, title, actionId, description, phrases.toList())
}
