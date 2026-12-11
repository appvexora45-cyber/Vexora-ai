package com.vexora.assistant.plugins

import org.junit.Assert.*
import org.junit.Test

class CommandIntentParserTest {
    @Test fun parsesPhoneNumberDial() {
        assertEquals(ParsedDeviceCommand.Dial("+923001234567"), CommandIntentParser.parse("call +923001234567"))
    }
    @Test fun parsesContactName() {
        assertEquals(ParsedDeviceCommand.CallContact("Ammi"), CommandIntentParser.parse("call Ammi"))
    }
    @Test fun parsesSmsRecipientAndMessage() {
        assertEquals(ParsedDeviceCommand.ComposeSms("03001234567", "Assalam o alaikum"), CommandIntentParser.parse("sms to 03001234567 message Assalam o alaikum"))
    }
    @Test fun parsesAppName() {
        assertEquals(ParsedDeviceCommand.OpenApp("WhatsApp"), CommandIntentParser.parse("open WhatsApp"))
    }
    @Test fun parsesOrderedMultiStepCommands() {
        assertEquals(
            listOf(ParsedDeviceCommand.CallContact("Ammi"), ParsedDeviceCommand.OpenApp("WhatsApp")),
            CommandIntentParser.parseSequence("call Ammi then open WhatsApp")
        )
    }
    @Test fun parsesRecorderCommandsForCentralDispatcher() {
        assertEquals(ParsedDeviceCommand.RecorderStart, CommandIntentParser.parse("start recording"))
        assertEquals(ParsedDeviceCommand.RecorderPause, CommandIntentParser.parse("pause recording"))
        assertEquals(ParsedDeviceCommand.RecorderResume, CommandIntentParser.parse("resume recording"))
        assertEquals(ParsedDeviceCommand.RecorderStop, CommandIntentParser.parse("stop recording"))
        assertEquals(ParsedDeviceCommand.RecorderList, CommandIntentParser.parse("list recordings"))
    }
    @Test fun parsesTorchCommandsForCentralDispatcher() {
        assertEquals(ParsedDeviceCommand.TorchOn, CommandIntentParser.parse("turn torch on"))
        assertEquals(ParsedDeviceCommand.TorchOff, CommandIntentParser.parse("flashlight off"))
    }
    @Test fun parsesExplicitDirectSmsAndContactCalls() {
        assertEquals(ParsedDeviceCommand.SendSms("03001234567", "Hello"), CommandIntentParser.parse("send sms to 03001234567 message Hello"))
        assertEquals(ParsedDeviceCommand.CallContact("Ammi"), CommandIntentParser.parse("call contact Ammi"))
    }
    @Test fun doesNotSplitSmsBodyOnAndOrAur() {
        assertEquals(
            listOf(ParsedDeviceCommand.SendSms("03001234567", "bread and milk")),
            CommandIntentParser.parseSequence("send sms to 03001234567 message bread and milk")
        )
        assertEquals(
            listOf(ParsedDeviceCommand.ComposeSms("03001234567", "chai aur biscuit")),
            CommandIntentParser.parseSequence("sms to 03001234567 message chai aur biscuit")
        )
    }

    @Test fun doesNotSplitTypedScreenTextOnAndOrAur() {
        assertEquals(
            listOf(ParsedDeviceCommand.ScreenType("bread and milk")),
            CommandIntentParser.parseSequence("screen type bread and milk")
        )
    }

    @Test fun parsesScreenAutomationCommands() {
        assertEquals(ParsedDeviceCommand.ScreenTap("Continue"), CommandIntentParser.parse("screen tap Continue"))
        assertEquals(ParsedDeviceCommand.ScreenBack, CommandIntentParser.parse("screen back"))
        assertEquals(ParsedDeviceCommand.ScreenType("hello"), CommandIntentParser.parse("screen type hello"))
    }
    @Test fun parsesSettingsIntents() {
        assertEquals(ParsedDeviceCommand.WifiSettings, CommandIntentParser.parse("open wifi settings"))
        assertEquals(ParsedDeviceCommand.SystemSettings, CommandIntentParser.parse("open settings"))
    }
    @Test fun parsesMoodAndCreativePresenceCommands() {
        assertEquals(ParsedDeviceCommand.SetMood("playful"), CommandIntentParser.parse("set mood playful"))
        assertEquals(ParsedDeviceCommand.TellJoke, CommandIntentParser.parse("joke sunao"))
        assertEquals(ParsedDeviceCommand.SuggestSong, CommandIntentParser.parse("suggest a song"))
        assertEquals(ParsedDeviceCommand.OpenLiveMedia, CommandIntentParser.parse("open live media"))
    }
    @Test fun parsesOfflineSynonymsAndNaturalMultiStepConnector() {
        assertEquals(ParsedDeviceCommand.TorchOn, CommandIntentParser.parse("light on"))
        assertEquals(ParsedDeviceCommand.TorchOff, CommandIntentParser.parse("torch stop"))
        assertEquals(
            listOf(ParsedDeviceCommand.TorchOn, ParsedDeviceCommand.TellJoke),
            CommandIntentParser.parseSequence("torch on and joke sunao")
        )
    }

    @Test fun doesNotTreatRecordingAsAnApp() {
        assertNull(CommandIntentParser.parse("open recording 2"))
    }
}
