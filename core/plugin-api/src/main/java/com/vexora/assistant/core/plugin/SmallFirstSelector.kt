package com.vexora.assistant.core.plugin

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager

enum class SizeTier { SMALL, MEDIUM, FULL }
enum class RuntimeMode { OFFLINE, LOW_DATA_ONLINE }
enum class DetailNeed { BRIEF, NORMAL, DETAILED }
enum class NetworkQuality { OFFLINE, SLOW, NORMAL, FAST }

data class RuntimeSignals(
    val network: NetworkQuality,
    val dataSaverEnabled: Boolean = false,
    val dailyDataRemainingPercent: Int? = null,
    val batteryPercent: Int? = null,
    val availableMemoryPercent: Int? = null
) {
    val mode: RuntimeMode get() = if (network == NetworkQuality.OFFLINE) RuntimeMode.OFFLINE else RuntimeMode.LOW_DATA_ONLINE
}

data class Selection(
    val tier: SizeTier,
    val mode: RuntimeMode,
    val maxResponseChars: Int,
    val maxToolRounds: Int,
    val reason: String
)

/** SMALL is the safe default. FULL requires an explicit detailed request and healthy resources. */
class SmallFirstSelector {
    fun select(signals: RuntimeSignals, need: DetailNeed = DetailNeed.BRIEF): Selection {
        val constrained = signals.network == NetworkQuality.OFFLINE ||
            signals.network == NetworkQuality.SLOW || signals.dataSaverEnabled ||
            (signals.dailyDataRemainingPercent != null && signals.dailyDataRemainingPercent <= 15) ||
            (signals.batteryPercent != null && signals.batteryPercent <= 20) ||
            (signals.availableMemoryPercent != null && signals.availableMemoryPercent <= 15)
        val tier = when {
            constrained -> SizeTier.SMALL
            need == DetailNeed.DETAILED && signals.network == NetworkQuality.FAST &&
                (signals.batteryPercent != null && signals.batteryPercent >= 40) &&
                (signals.availableMemoryPercent != null && signals.availableMemoryPercent >= 35) &&
                (signals.dailyDataRemainingPercent == null || signals.dailyDataRemainingPercent >= 40) -> SizeTier.FULL
            need == DetailNeed.NORMAL && signals.network in setOf(NetworkQuality.NORMAL, NetworkQuality.FAST) -> SizeTier.MEDIUM
            else -> SizeTier.SMALL
        }
        val reason = when {
            signals.network == NetworkQuality.OFFLINE -> "Offline mode: local lightweight path."
            signals.network == NetworkQuality.SLOW -> "Slow network: data-saving SMALL path."
            signals.dataSaverEnabled -> "Data Saver enabled: SMALL path."
            signals.dailyDataRemainingPercent != null && signals.dailyDataRemainingPercent <= 15 -> "Daily data limit near: SMALL path."
            signals.batteryPercent != null && signals.batteryPercent <= 20 -> "Battery low: SMALL path."
            signals.availableMemoryPercent != null && signals.availableMemoryPercent <= 15 -> "RAM pressure: SMALL path."
            tier == SizeTier.FULL -> "Detailed request and healthy resources allow FULL."
            tier == SizeTier.MEDIUM -> "Normal connection and moderate detail: MEDIUM."
            else -> "SMALL is the default lightweight choice."
        }
        return Selection(tier, signals.mode,
            when (tier) { SizeTier.SMALL -> 700; SizeTier.MEDIUM -> 2200; SizeTier.FULL -> 8000 },
            when (tier) { SizeTier.SMALL -> 1; SizeTier.MEDIUM -> 2; SizeTier.FULL -> 4 }, reason)
    }
}

/** Android signal sampler. Daily data remaining is supplied by the host's data-budget tracker. */
class AndroidRuntimeSignalsProvider(context: Context, private val dailyDataBudget: DailyDataBudgetTracker? = null) {
    private val app = context.applicationContext
    fun sample(dailyDataRemainingPercent: Int? = null): RuntimeSignals {
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.activeNetwork?.let(cm::getNetworkCapabilities)
        val quality = when {
            caps == null || (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) -> NetworkQuality.OFFLINE
            caps.linkDownstreamBandwidthKbps < 256 -> NetworkQuality.SLOW
            caps.linkDownstreamBandwidthKbps < 5_000 -> NetworkQuality.NORMAL
            else -> NetworkQuality.FAST
        }
        val battery = app.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val batteryPercent = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 }
        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memory = ActivityManager.MemoryInfo().also(am::getMemoryInfo)
        val memoryPercent = if (memory.totalMem > 0) ((memory.availMem * 100) / memory.totalMem).toInt() else null
        val remainingData = dailyDataRemainingPercent ?: dailyDataBudget?.remainingPercent()
        return RuntimeSignals(quality,
            cm.restrictBackgroundStatus != ConnectivityManager.RESTRICT_BACKGROUND_STATUS_DISABLED,
            remainingData, batteryPercent, memoryPercent)
    }
}
