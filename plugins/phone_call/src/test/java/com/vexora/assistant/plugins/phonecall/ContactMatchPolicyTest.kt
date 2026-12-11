package com.vexora.assistant.plugins.phonecall

import org.junit.Assert.*
import org.junit.Test

class ContactMatchPolicyTest {
    @Test fun exactNameWinsOverPartialMatches() {
        val result = ContactMatchPolicy.resolve(
            "Ammi",
            listOf(
                ContactMatch("Ammi Khan", "03001111111"),
                ContactMatch("Ammi", "03002222222")
            )
        )
        assertEquals(ContactMatchResolution.Resolved(ContactMatch("Ammi", "03002222222")), result)
    }

    @Test fun asksForClarificationWhenSeveralNamesMatch() {
        val result = ContactMatchPolicy.resolve(
            "Ammi",
            listOf(ContactMatch("Ammi Khan", "03001111111"), ContactMatch("Ammi Raza", "03002222222"))
        )
        assertTrue(result is ContactMatchResolution.Ambiguous)
        assertEquals(2, (result as ContactMatchResolution.Ambiguous).matches.size)
    }

    @Test fun doesNotPickFirstWhenNoExactOrUniqueMatchExists() {
        assertEquals(
            ContactMatchResolution.NotFound,
            ContactMatchPolicy.resolve("Abu", listOf(ContactMatch("Ammi", "03001111111")))
        )
    }
}
