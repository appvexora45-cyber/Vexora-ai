package com.vexora.assistant.plugins

import org.junit.Assert.*
import org.junit.Test

class WhatsAppMessageCommandParserTest {
    @Test fun parsesRomanUrduAndWhatsAppPrefix() {
        val result = WhatsAppMessageCommandParser.parse("WhatsApp par Mubashir ko hello message bhej dena")
        assertEquals("Mubashir", result?.recipient)
        assertEquals("hello", result?.message)
    }

    @Test fun parsesMessageBodyAfterLabel() {
        val result = WhatsAppMessageCommandParser.parse("Ali ko message bhejo: Kal milte hain")
        assertEquals("Ali", result?.recipient)
        assertEquals("Kal milte hain", result?.message)
    }

    @Test fun rejectsMissingRecipientOrMessageAndOversizedContent() {
        assertNull(WhatsAppMessageCommandParser.parse("WhatsApp par message bhejo"))
        assertNull(WhatsAppMessageCommandParser.parse("Ali ko message bhejo: "))
        assertNull(WhatsAppMessageCommandParser.parse("A".repeat(101) + " ko hello message bhejo"))
    }
}
