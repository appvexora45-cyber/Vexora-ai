package com.vexora.assistant.plugins.accessibility

import com.vexora.assistant.core.plugin.*

/** Explicit, user-enabled accessibility fallback. No background auto-clicking. */
class AccessibilityAutomationPlugin : VexoraPlugin {
    override val id = "phone.accessibility"
    override val name = "Screen Automation"
    override val icon = "accessibility"
    override val category = PluginCategory.PHONE
    override val description = "User-enabled screen reading, tap, text entry, back and scroll fallback."
    override val permissions = listOf(PluginPermission("Accessibility service", null, true, "User must enable VEXORA manually in Android Accessibility settings."))
    override val tools = listOf(
        PluginTool("read_screen", "Read visible screen text on explicit request.", riskLevel = PluginRiskLevel.HIGH),
        PluginTool("tap_text", "Tap a visible element by its text.", listOf(PluginToolInput("text", "Visible text", required = true)), PluginRiskLevel.HIGH),
        PluginTool("type_text", "Type into the currently focused field.", listOf(PluginToolInput("text", "Text to enter", required = true)), PluginRiskLevel.HIGH),
        PluginTool("navigate_back", "Perform Android Back action.", riskLevel = PluginRiskLevel.MEDIUM),
        PluginTool("scroll_forward", "Scroll the active screen forward.", riskLevel = PluginRiskLevel.MEDIUM)
    )
    override suspend fun execute(toolName: String, arguments: Map<String, String>, context: PluginExecutionContext): PluginResult =
        perform(toolName, arguments)

    fun perform(toolName: String, arguments: Map<String, String>): PluginResult {
        val service = VexoraAccessibilityService.current
            ?: return PluginResult.Failure("ACCESSIBILITY_NOT_ENABLED", "Pehle Android Settings mein VEXORA Accessibility service enable karein.")
        return try { when (toolName) {
            "read_screen" -> service.readVisibleText().let { if (it.isBlank()) PluginResult.Failure("NO_SCREEN_TEXT", "Visible screen text nahi mila.") else PluginResult.Success(it) }
            "tap_text" -> if (service.tapText(arguments["text"].orEmpty())) PluginResult.Success("Screen par text tap kar diya.") else PluginResult.Failure("TARGET_NOT_FOUND", "Visible text ya clickable target nahi mila.")
            "type_text" -> if (service.typeIntoFocusedField(arguments["text"].orEmpty())) PluginResult.Success("Focused field mein text enter kar diya.") else PluginResult.Failure("NO_FOCUSED_FIELD", "Koi supported text field focused nahi hai.")
            "navigate_back" -> if (service.goBack()) PluginResult.Success("Back action perform ho gaya.") else PluginResult.Failure("BACK_FAILED", "Back action nahi ho saka.")
            "scroll_forward" -> if (service.scrollForward()) PluginResult.Success("Screen scroll kar di.") else PluginResult.Failure("SCROLL_FAILED", "Scrollable screen nahi mili.")
            else -> PluginResult.Failure("UNKNOWN_TOOL", "Accessibility tool nahi mila: $toolName")
        } } catch (error: Exception) {
            PluginResult.Failure("ACCESSIBILITY_ACTION_FAILED", error.message ?: "Screen action nahi ho saka.")
        }
    }
}
