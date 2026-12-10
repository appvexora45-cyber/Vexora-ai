package com.vexora.assistant.plugins

/** Pure mapping from parsed vision intents to plugin tool calls for testable routing. */
data class VisionCommandRoute(val toolName: String, val arguments: Map<String, String> = emptyMap())

object VisionCommandRoutes {
    fun from(command: ParsedDeviceCommand): VisionCommandRoute? = when (command) {
        is ParsedDeviceCommand.AnalyzeVision -> VisionCommandRoute("analyze_vision", command.source?.let { mapOf("source" to it) } ?: emptyMap())
        ParsedDeviceCommand.ReadScreenText -> VisionCommandRoute("read_screen_text")
        is ParsedDeviceCommand.FindOnScreen -> VisionCommandRoute("find_on_screen", mapOf("query" to command.query))
        ParsedDeviceCommand.CaptureVisionSnapshot -> VisionCommandRoute("capture_vision_snapshot")
        is ParsedDeviceCommand.RememberVisionObservation -> VisionCommandRoute("remember_vision_observation", mapOf("note" to command.note))
        is ParsedDeviceCommand.VisionToPicture -> VisionCommandRoute("vision_to_picture", mapOf("prompt" to command.prompt))
        ParsedDeviceCommand.VisionToVoice -> VisionCommandRoute("vision_to_voice")
        is ParsedDeviceCommand.VisionToVideo -> VisionCommandRoute("vision_to_video", mapOf("prompt" to command.prompt))
        else -> null
    }
}
