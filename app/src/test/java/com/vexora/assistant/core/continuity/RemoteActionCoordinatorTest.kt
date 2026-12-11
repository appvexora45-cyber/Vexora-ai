package com.vexora.assistant.core.continuity

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RemoteActionCoordinatorTest {
    private val now = 1_000_000L
    private fun request(
        target: String = "phone-1",
        action: String = "open_app",
        expiry: Long = now + 30_000L
    ) = RemoteActionEnvelope("action-1", target, action, "{\"app\":\"Settings\"}", expiry)

    @Test fun wrongDeviceNeverAuthenticatesOrExecutes() = runBlocking {
        var executed = false
        val result = RemoteActionCoordinator { now }.dispatch(
            request(target = "other-phone"), "phone-1",
            LocalStep7Approval { fail("must not authenticate"); false },
            RemoteActionReplayGuard { true },
            ApprovedRemoteActionExecutor { _, _ -> executed = true; "ok" }
        )
        assertEquals(RemoteActionResult.WrongDevice, result)
        assertFalse(executed)
    }

    @Test fun expiredRequestIsRejected() = runBlocking {
        val result = RemoteActionCoordinator { now }.dispatch(
            request(expiry = now - 1), "phone-1",
            LocalStep7Approval { true }, RemoteActionReplayGuard { true },
            ApprovedRemoteActionExecutor { _, _ -> "ok" }
        )
        assertEquals(RemoteActionResult.Expired, result)
    }

    @Test fun unsupportedActionNeverExecutes() = runBlocking {
        var executed = false
        val result = RemoteActionCoordinator { now }.dispatch(
            request(action = "transfer_money"), "phone-1",
            LocalStep7Approval { true }, RemoteActionReplayGuard { true },
            ApprovedRemoteActionExecutor { _, _ -> executed = true; "ok" }
        )
        assertEquals(RemoteActionResult.Unsupported, result)
        assertFalse(executed)
    }

    @Test fun biometricOrPinDenialBlocksExecution() = runBlocking {
        var executed = false
        val result = RemoteActionCoordinator { now }.dispatch(
            request(), "phone-1",
            LocalStep7Approval { false }, RemoteActionReplayGuard { true },
            ApprovedRemoteActionExecutor { _, _ -> executed = true; "ok" }
        )
        assertEquals(RemoteActionResult.Rejected, result)
        assertFalse(executed)
    }

    @Test fun replayIsBlockedAfterLocalApproval() = runBlocking {
        val result = RemoteActionCoordinator { now }.dispatch(
            request(), "phone-1",
            LocalStep7Approval { true }, RemoteActionReplayGuard { false },
            ApprovedRemoteActionExecutor { _, _ -> "should not run" }
        )
        assertEquals(RemoteActionResult.Replay, result)
    }

    @Test fun approvedActionExecutesOnce() = runBlocking {
        var executed = false
        val result = RemoteActionCoordinator { now }.dispatch(
            request(), "phone-1",
            LocalStep7Approval { true }, RemoteActionReplayGuard { true },
            ApprovedRemoteActionExecutor { name, _ -> executed = name == "open_app"; "opened" }
        )
        assertEquals(RemoteActionResult.Executed("opened"), result)
        assertTrue(executed)
    }
    @Test fun malformedOrSensitiveArgumentsAreRejectedBeforeApproval() = runBlocking {
        var authenticated = false
        var executed = false
        val result = RemoteActionCoordinator { now }.dispatch(
            RemoteActionEnvelope("bad-args", "phone-1", "type_text", "{\"text\":\"password: secret123\"}", now + 30_000L),
            "phone-1",
            LocalStep7Approval { authenticated = true; true },
            RemoteActionReplayGuard { true },
            ApprovedRemoteActionExecutor { _, _ -> executed = true; "ok" }
        )
        assertEquals(RemoteActionResult.Unsupported, result)
        assertFalse(authenticated)
        assertFalse(executed)
    }

    @Test fun requiredArgumentsMustBePresent() = runBlocking {
        val result = RemoteActionCoordinator { now }.dispatch(
            RemoteActionEnvelope("missing-args", "phone-1", "open_app", "{}", now + 30_000L),
            "phone-1", LocalStep7Approval { true }, RemoteActionReplayGuard { true },
            ApprovedRemoteActionExecutor { _, _ -> "should not run" }
        )
        assertEquals(RemoteActionResult.Unsupported, result)
    }

}
