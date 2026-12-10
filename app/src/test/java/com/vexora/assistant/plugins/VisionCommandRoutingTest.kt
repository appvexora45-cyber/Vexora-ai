package com.vexora.assistant.plugins

import org.junit.Assert.*
import org.junit.Test

class VisionCommandRoutingTest {
    @Test fun parsesVisionAnalysisCommands() {
        assertEquals(ParsedDeviceCommand.AnalyzeVision(), CommandIntentParser.parse("analyze vision"))
        assertEquals(ParsedDeviceCommand.AnalyzeVision(), CommandIntentParser.parse("analyze_vision"))
        assertEquals(ParsedDeviceCommand.AnalyzeVision(), CommandIntentParser.parse("what do you see"))
        assertEquals(ParsedDeviceCommand.AnalyzeVision("camera"), CommandIntentParser.parse("camera analyze karo"))
        assertEquals(ParsedDeviceCommand.AnalyzeVision("screen"), CommandIntentParser.parse("screen analyze karo"))
    }
    @Test fun parsesOcrAndFindCommands() {
        assertEquals(ParsedDeviceCommand.ReadScreenText, CommandIntentParser.parse("yeh kya likha hai"))
        assertEquals(ParsedDeviceCommand.ReadScreenText, CommandIntentParser.parse("read_screen_text"))
        assertEquals(ParsedDeviceCommand.FindOnScreen("Continue"), CommandIntentParser.parse("find on screen Continue"))
        assertEquals(ParsedDeviceCommand.FindOnScreen("Continue"), CommandIntentParser.parse("find_on_screen Continue"))
    }
    @Test fun parsesOrderedVisionFollowUpAction() {
        assertEquals(
            listOf(ParsedDeviceCommand.FindOnScreen("Continue"), ParsedDeviceCommand.TapLastFoundVisionElement),
            CommandIntentParser.parseSequence("find on screen Continue then click this")
        )
    }
    @Test fun routesVisionIntentsToPluginToolsAndMediaHandoffs() {
        assertEquals("analyze_vision", VisionCommandRoutes.from(ParsedDeviceCommand.AnalyzeVision())?.toolName)
        assertEquals(mapOf("source" to "camera"), VisionCommandRoutes.from(ParsedDeviceCommand.AnalyzeVision("camera"))?.arguments)
        assertEquals(mapOf("query" to "Continue"), VisionCommandRoutes.from(ParsedDeviceCommand.FindOnScreen("Continue"))?.arguments)
        assertEquals("vision_to_picture", VisionCommandRoutes.from(ParsedDeviceCommand.VisionToPicture("oil painting"))?.toolName)
        assertEquals("vision_to_voice", VisionCommandRoutes.from(ParsedDeviceCommand.VisionToVoice)?.toolName)
        assertEquals("vision_to_video", VisionCommandRoutes.from(ParsedDeviceCommand.VisionToVideo("slow pan"))?.toolName)
    }
    @Test fun parsesSnapshotAndMediaHandoffCommands() {
        assertEquals(ParsedDeviceCommand.CaptureVisionSnapshot, CommandIntentParser.parse("capture vision snapshot"))
        assertEquals(ParsedDeviceCommand.VisionToPicture("cyberpunk style"), CommandIntentParser.parse("remix this as cyberpunk style"))
        assertEquals(ParsedDeviceCommand.VisionToVoice, CommandIntentParser.parse("narrate what you see"))
        assertEquals(ParsedDeviceCommand.TapLastFoundVisionElement, CommandIntentParser.parse("ab is par click karo"))
        assertEquals(ParsedDeviceCommand.CaptureVisionSnapshot, CommandIntentParser.parse("isay save kar lo"))
        assertEquals(ParsedDeviceCommand.RememberVisionObservation(""), CommandIntentParser.parse("remember this visual note"))
        assertEquals(ParsedDeviceCommand.RememberVisionObservation("the red car"), CommandIntentParser.parse("remember this visual note: the red car"))
        assertEquals(ParsedDeviceCommand.VisionToVideo("slow cinematic pan"), CommandIntentParser.parse("make a video from this with slow cinematic pan"))
    }
}
