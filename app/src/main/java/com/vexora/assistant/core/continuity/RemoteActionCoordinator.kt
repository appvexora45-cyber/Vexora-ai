package com.vexora.assistant.core.continuity

data class RemoteActionEnvelope(
    val id: String,
    val targetDeviceId: String,
    val actionName: String,
    val argumentsJson: String,
    val expiresAtEpochMillis: Long
)

sealed interface RemoteActionResult {
    data class Executed(val summary: String) : RemoteActionResult
    data object Rejected : RemoteActionResult
    data object Expired : RemoteActionResult
    data object WrongDevice : RemoteActionResult
    data object Unsupported : RemoteActionResult
    data object Replay : RemoteActionResult
    data class Failed(val reason: String) : RemoteActionResult
}

fun interface LocalStep7Approval {
    suspend fun authenticate(actionName: String): Boolean
}

fun interface RemoteActionReplayGuard {
    suspend fun consumeOnce(actionId: String): Boolean
}

fun interface ApprovedRemoteActionExecutor {
    suspend fun execute(actionName: String, argumentsJson: String): String
}

/**
 * Remote requests are never executable by receipt alone. Every request is checked
 * for target, expiry, allow-list and replay, then gated by the target device's
 * local Step 7 biometric/PIN approval before dispatch.
 */
class RemoteActionCoordinator(
    private val nowMillis: () -> Long = System::currentTimeMillis
) {
    private val allowed = setOf(
        "open_app", "set_torch", "read_screen", "tap_text", "type_text",
        "navigate_back", "scroll_forward", "continue_session"
    )

    suspend fun dispatch(
        request: RemoteActionEnvelope,
        localDeviceId: String,
        approval: LocalStep7Approval,
        replayGuard: RemoteActionReplayGuard,
        executor: ApprovedRemoteActionExecutor
    ): RemoteActionResult {
        if (request.targetDeviceId != localDeviceId) return RemoteActionResult.WrongDevice
        if (request.expiresAtEpochMillis <= nowMillis()) return RemoteActionResult.Expired
        if (request.expiresAtEpochMillis > nowMillis() + 2 * 60_000L) return RemoteActionResult.Expired
        if (request.id.isBlank() || request.argumentsJson.length > 16_384 || request.actionName !in allowed) {
            return RemoteActionResult.Unsupported
        }
        val approved = try { approval.authenticate(request.actionName) } catch (_: Exception) { false }
        if (!approved) return RemoteActionResult.Rejected
        val firstDelivery = try { replayGuard.consumeOnce(request.id) } catch (_: Exception) { false }
        if (!firstDelivery) return RemoteActionResult.Replay
        return try {
            RemoteActionResult.Executed(executor.execute(request.actionName, request.argumentsJson))
        } catch (error: Exception) {
            RemoteActionResult.Failed(error.message ?: "Remote action failed.")
        }
    }
}
