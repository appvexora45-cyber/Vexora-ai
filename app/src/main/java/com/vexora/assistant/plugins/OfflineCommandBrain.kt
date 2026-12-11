package com.vexora.assistant.plugins

/** Local-only command planner. It never invokes a cloud model and preserves command order. */
object OfflineCommandBrain {
    fun plan(raw: String): List<ActionRequest>? {
        val parsed = CommandIntentParser.parseSequence(raw) ?: return null
        return parsed.map { command ->
            when (command) {
                ParsedDeviceCommand.TorchOn -> ActionRequest("torch_on")
                ParsedDeviceCommand.TorchOff -> ActionRequest("torch_off")
                ParsedDeviceCommand.RecorderStart -> ActionRequest("recording_start")
                ParsedDeviceCommand.RecorderPause -> ActionRequest("recording_pause")
                ParsedDeviceCommand.RecorderResume -> ActionRequest("recording_resume")
                ParsedDeviceCommand.RecorderStop -> ActionRequest("recording_stop")
                ParsedDeviceCommand.RecorderList -> ActionRequest("recording_list")
                is ParsedDeviceCommand.Dial -> ActionRequest("dial_phone", mapOf("number" to command.number))
                is ParsedDeviceCommand.CallContact -> ActionRequest("call_contact", mapOf("name" to command.name))
                is ParsedDeviceCommand.ComposeSms -> ActionRequest("compose_sms", mapOf("number" to command.number, "message" to command.message))
                is ParsedDeviceCommand.SendSms -> ActionRequest("send_sms", mapOf("number" to command.number, "message" to command.message))
                is ParsedDeviceCommand.OpenApp -> ActionRequest("open_app", mapOf("app" to command.target))
                ParsedDeviceCommand.ListApps -> ActionRequest("list_apps")
                ParsedDeviceCommand.WifiSettings -> ActionRequest("open_wifi_settings")
                ParsedDeviceCommand.SystemSettings -> ActionRequest("open_system_settings")
                ParsedDeviceCommand.ScreenRead -> ActionRequest("screen_read")
                is ParsedDeviceCommand.ScreenTap -> ActionRequest("screen_tap", mapOf("text" to command.text))
                is ParsedDeviceCommand.ScreenType -> ActionRequest("screen_type", mapOf("text" to command.text))
                ParsedDeviceCommand.ScreenBack -> ActionRequest("screen_back")
                ParsedDeviceCommand.ScreenScroll -> ActionRequest("screen_scroll")
                is ParsedDeviceCommand.SetMood -> ActionRequest("set_mood", mapOf("mood" to command.mood))
                ParsedDeviceCommand.TellJoke -> ActionRequest("tell_joke")
                ParsedDeviceCommand.SuggestSong -> ActionRequest("suggest_song")
                ParsedDeviceCommand.PlayLocalMusic -> ActionRequest("open_local_music")
                ParsedDeviceCommand.OpenLiveMedia -> ActionRequest("open_live_media")
                is ParsedDeviceCommand.AnalyzeVision -> ActionRequest("analyze_vision", mapOf("source" to command.source.orEmpty()))
                ParsedDeviceCommand.ReadScreenText -> ActionRequest("read_screen_text")
                is ParsedDeviceCommand.FindOnScreen -> ActionRequest("find_on_screen", mapOf("query" to command.query))
                ParsedDeviceCommand.CaptureVisionSnapshot -> ActionRequest("capture_vision_snapshot")
                is ParsedDeviceCommand.RememberVisionObservation -> ActionRequest("remember_vision_observation", mapOf("note" to command.note))
                is ParsedDeviceCommand.VisionToPicture -> ActionRequest("vision_to_picture", mapOf("prompt" to command.prompt))
                ParsedDeviceCommand.VisionToVoice -> ActionRequest("vision_to_voice")
                ParsedDeviceCommand.TapLastFoundVisionElement -> ActionRequest("tap_last_found_vision_element")
                is ParsedDeviceCommand.VisionToVideo -> ActionRequest("vision_to_video", mapOf("prompt" to command.prompt))
            }
        }
    }
}

/** Honest explanation for cloud-only features while the phone is offline. */
object OfflineFeaturePolicy {
    fun unavailable(feature: String): String =
        "$feature ke liye internet zaroori hai. VEXORA Offline Fallback mode mein hai; local commands, saved memory aur Android TTS available hain."
}
