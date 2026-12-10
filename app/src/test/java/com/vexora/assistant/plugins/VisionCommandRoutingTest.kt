package com.vexora.assistant.plugins

import org.junit.Assert.*
import org.junit.Test

class VisionCommandRoutingTest {
    @Test fun parsesVisionAnalysisCommands() {
        assertEquals(ParsedDeviceCommand.AnalyzeVision, CommandIntentParser.parse("analyze vision"))
        assertEquals(ParsedDeviceCommand.AnalyzeVision, CommandIntentParser.parse("what do you see"))
    }
    @Test fun parsesOcrAndFindCommands() {
        assertEquals(ParsedDeviceCommand.ReadScreenText, CommandIntentParser.parse("yeh kya likha hai"))
        assertEquals(ParsedDeviceCommand.FindOnScreen("Continue"), CommandIntentParser.parse("find on screen Continue"))
    }
    @Test fun parsesSnapshotAndMediaHandoffCommands() {
        assertEquals(ParsedDeviceCommand.CaptureVisionSnapshot, CommandIntentParser.parse("capture vision snapshot"))
        assertEquals(ParsedDeviceCommand.VisionToPicture("cyberpunk style"), CommandIntentParser.parse("remix this as cyberpunk style"))
        assertEquals(ParsedDeviceCommand.VisionToVoice, CommandIntentParser.parse("narrate what you see"))
        assertEquals(ParsedDeviceCommand.VisionToVideo("slow cinematic pan"), CommandIntentParser.parse("make a video from this with slow cinematic pan"))
    }
}
