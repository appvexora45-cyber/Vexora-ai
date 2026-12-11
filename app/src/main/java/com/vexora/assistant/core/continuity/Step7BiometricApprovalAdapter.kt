package com.vexora.assistant.core.continuity

import android.content.Context
import androidx.fragment.app.FragmentActivity
import com.vexora.assistant.plugins.security.SecurityPlugin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

class Step7BiometricApprovalAdapter(
    private val activity: FragmentActivity,
    private val securityPlugin: SecurityPlugin
) : LocalStep7Approval {
    override suspend fun authenticate(actionName: String): Boolean = withContext(Dispatchers.Main.immediate) {
        suspendCancellableCoroutine { continuation ->
            securityPlugin.authenticate(
                activity,
                title = "VEXORA remote action",
                subtitle = "Confirm locally before running: $actionName"
            ) { approved ->
                if (continuation.isActive) continuation.resume(approved)
            }
        }
    }
}

class SharedPreferencesRemoteActionReplayGuard(context: Context) : RemoteActionReplayGuard {
    private val prefs = context.applicationContext.getSharedPreferences("vexora_remote_action_replay", Context.MODE_PRIVATE)
    private val lock = Any()

    override suspend fun consumeOnce(actionId: String): Boolean = synchronized(lock) {
        if (actionId.isBlank()) return@synchronized false
        val existing = prefs.getStringSet("consumed_ids", emptySet()).orEmpty().toMutableSet()
        if (actionId in existing) return@synchronized false
        existing.add(actionId)
        val bounded = existing.toList().takeLast(500).toSet()
        prefs.edit().putStringSet("consumed_ids", bounded).commit()
    }
}
