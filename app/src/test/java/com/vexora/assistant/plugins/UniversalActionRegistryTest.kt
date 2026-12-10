package com.vexora.assistant.plugins

import org.junit.Assert.*
import org.junit.Test

class UniversalActionRegistryTest {
    @Test fun dispatchesActionsInOrder() {
        val registry = UniversalActionRegistry()
        val calls = mutableListOf<String>()
        registry.register("first") { calls += "first"; ActionOutcome.Success("one") }
        registry.register("second") { calls += "second"; ActionOutcome.Success("two") }
        val result = registry.executeSequence(listOf(ActionRequest("first"), ActionRequest("second")))
        assertEquals(listOf("first", "second"), calls)
        assertEquals(2, result.size)
    }
    @Test fun stopsAfterFailureByDefault() {
        val registry = UniversalActionRegistry()
        val calls = mutableListOf<String>()
        registry.register("fail") { calls += "fail"; ActionOutcome.Failure("blocked") }
        registry.register("later") { calls += "later"; ActionOutcome.Success("ok") }
        registry.executeSequence(listOf(ActionRequest("fail"), ActionRequest("later")))
        assertEquals(listOf("fail"), calls)
    }
    @Test fun reportsUnknownAction() {
        val result = UniversalActionRegistry().executeCommand(ActionRequest("missing"))
        assertTrue(result is ActionOutcome.Failure)
    }
}
