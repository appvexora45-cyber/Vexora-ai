package com.vexora.assistant.plugins.accessibility

import com.vexora.assistant.core.plugin.*

/** Explicit, user-enabled accessibility fallback. Actions are never triggered passively. */
class AccessibilityAutomationPlugin : VexoraPlugin {
    override val id = "phone.accessibility"
    override val name = "Screen Automation"
    override val icon = "accessibility"
    override val category = PluginCategory.PHONE
    override val description = "User-enabled screen reading, semantic node matching, tap, text entry, back and scroll."
    override val permissions = listOf(
        PluginPermission("Accessibility service", null, true, "Enable VEXORA manually in Android Accessibility settings.")
    )
    override val tools = listOf(
        PluginTool("read_screen", "Read visible screen text on explicit request.", riskLevel = PluginRiskLevel.HIGH),
        PluginTool("tap_text", "Tap a visible element by text.", listOf(PluginToolInput("text", "Visible text", required = true)), PluginRiskLevel.HIGH),
        PluginTool("tap_target", "Resolve and tap by text, content description, view ID or role.", listOf(
            PluginToolInput("text", "Visible text"),
            PluginToolInput("content_description", "Accessibility description"),
            PluginToolInput("view_id", "Android view resource ID"),
            PluginToolInput("role", "Android widget class or role")
        ), PluginRiskLevel.HIGH),
        PluginTool("type_text", "Enter text into the currently focused editable field.", listOf(PluginToolInput("text", "Text to enter", required = true)), PluginRiskLevel.HIGH),
        PluginTool("navigate_back", "Perform Android Back action.", riskLevel = PluginRiskLevel.MEDIUM),
        PluginTool("scroll_forward", "Scroll the active screen forward.", riskLevel = PluginRiskLevel.MEDIUM),
        PluginTool("scroll_until", "Scroll a bounded number of times until a target becomes visible.", listOf(
            PluginToolInput("text", "Target text", required = true),
            PluginToolInput("max_scrolls", "Maximum scroll attempts")
        ), PluginRiskLevel.HIGH)
    )

    override suspend fun execute(toolName: String, arguments: Map<String, String>, context: PluginExecutionContext): PluginResult =
        perform(toolName, arguments)

    fun perform(toolName: String, arguments: Map<String, String>): PluginResult {
        val service = VexoraAccessibilityService.current
            ?: return PluginResult.Failure(
                "ACCESSIBILITY_NOT_ENABLED",
                "Android Settings > Accessibility > Installed apps (wording varies by device) mein VEXORA enable karein. If automation is unavailable, confirm the service is enabled, the target app permits accessibility interaction, and device battery/background restrictions are not stopping VEXORA."
            )
        return try {
            when (toolName) {
                "read_screen" -> service.readVisibleText().let {
                    if (it.isBlank()) PluginResult.Failure("NO_SCREEN_TEXT", "Visible screen text nahi mila.")
                    else PluginResult.Success(it)
                }
                "tap_text" -> if (service.tapText(arguments["text"].orEmpty())) PluginResult.Success("Screen target tap ho gaya.")
                    else PluginResult.Failure("TARGET_NOT_FOUND", "Visible text ya clickable target nahi mila.")
                "tap_target" -> {
                    val query = ScreenNodeQuery(
                        text = arguments["text"], contentDescription = arguments["content_description"],
                        viewId = arguments["view_id"], role = arguments["role"], clickable = true
                    )
                    if (service.tapTarget(query)) PluginResult.Success("Matched screen element tap ho gaya.")
                    else PluginResult.Failure("TARGET_NOT_FOUND", "Text, description, view ID ya role se matching clickable element nahi mila.")
                }
                "type_text" -> if (service.typeIntoFocusedField(arguments["text"].orEmpty())) PluginResult.Success("Focused field mein text enter kar diya.")
                    else PluginResult.Failure("NO_FOCUSED_FIELD", "Koi supported editable field focused nahi hai.")
                "navigate_back" -> if (service.goBack()) PluginResult.Success("Back action perform ho gaya.")
                    else PluginResult.Failure("BACK_FAILED", "Back action nahi ho saka.")
                "scroll_forward" -> if (service.scrollForward()) PluginResult.Success("Screen scroll kar di.")
                    else PluginResult.Failure("SCROLL_FAILED", "Scrollable screen nahi mili.")
                "scroll_until" -> {
                    val target = arguments["text"].orEmpty()
                    val count = arguments["max_scrolls"]?.toIntOrNull() ?: 5
                    if (service.scrollUntilTarget(ScreenNodeQuery(text = target), count)) PluginResult.Success("Target visible ho gaya.")
                    else PluginResult.Failure("TARGET_NOT_FOUND", "Bounded scroll ke baad target nahi mila.")
                }
                else -> PluginResult.Failure("UNKNOWN_TOOL", "Accessibility tool nahi mila: $toolName")
            }
        } catch (error: Exception) {
            PluginResult.Failure("ACCESSIBILITY_ACTION_FAILED", error.message ?: "Screen action nahi ho saka.")
        }
    }
}
