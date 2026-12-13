package com.vexora.assistant.plugins

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandTextMatchersTest {
    @Test
    fun wholeWordMatchingDoesNotMatchPinInsideShopping() {
        assertFalse(CommandTextMatchers.containsWholePhrase("shopping", "pin"))
        assertFalse(CommandTextMatchers.containsWholePhrase("pinned", "pin"))
        assertTrue(CommandTextMatchers.containsWholePhrase("enter pin", "pin"))
    }

    @Test
    fun remindersRequireAnExplicitCommandPhrase() {
        assertFalse(CommandTextMatchers.isExplicitReminderCreate("I need an alarm"))
        assertFalse(CommandTextMatchers.isExplicitReminderCreate("The reminder is helpful"))
        assertFalse(CommandTextMatchers.isExplicitReminderCreate("uthana"))
        assertTrue(CommandTextMatchers.isExplicitReminderCreate("remind me in 10 minutes"))
        assertTrue(CommandTextMatchers.isExplicitReminderCreate("set alarm for 7 baje"))
    }
}