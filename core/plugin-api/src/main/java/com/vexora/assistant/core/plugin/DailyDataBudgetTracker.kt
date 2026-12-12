package com.vexora.assistant.core.plugin

import android.content.Context
import java.time.LocalDate

/**
 * Optional user-configured daily mobile-data budget.
 * A zero/unset limit means the app does not assume a quota.
 */
class DailyDataBudgetTracker(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("vexora_daily_data_budget", Context.MODE_PRIVATE)

    @Synchronized
    fun setDailyLimitBytes(limitBytes: Long) {
        require(limitBytes >= 0) { "Daily data limit cannot be negative." }
        rollDayIfNeeded()
        prefs.edit().putLong(KEY_LIMIT, limitBytes).apply()
    }

    @Synchronized
    fun recordUsage(bytes: Long) {
        if (bytes <= 0) return
        rollDayIfNeeded()
        val current = prefs.getLong(KEY_USED, 0L)
        val next = if (Long.MAX_VALUE - current < bytes) Long.MAX_VALUE else current + bytes
        prefs.edit().putLong(KEY_USED, next).apply()
    }

    @Synchronized
    fun remainingPercent(): Int? {
        rollDayIfNeeded()
        val limit = prefs.getLong(KEY_LIMIT, 0L)
        if (limit <= 0L) return null
        val used = prefs.getLong(KEY_USED, 0L).coerceAtLeast(0L)
        val remaining = (limit - used).coerceAtLeast(0L)
        return ((remaining.toDouble() / limit.toDouble()) * 100.0).toInt().coerceIn(0, 100)
    }

    @Synchronized
    fun usageBytesToday(): Long {
        rollDayIfNeeded()
        return prefs.getLong(KEY_USED, 0L).coerceAtLeast(0L)
    }

    @Synchronized
    fun dailyLimitBytes(): Long {
        rollDayIfNeeded()
        return prefs.getLong(KEY_LIMIT, 0L).coerceAtLeast(0L)
    }

    private fun rollDayIfNeeded() {
        val today = LocalDate.now().toString()
        if (prefs.getString(KEY_DAY, null) != today) {
            prefs.edit().putString(KEY_DAY, today).putLong(KEY_USED, 0L).apply()
        }
    }

    private companion object {
        const val KEY_DAY = "day"
        const val KEY_LIMIT = "limit_bytes"
        const val KEY_USED = "used_bytes"
    }
}
