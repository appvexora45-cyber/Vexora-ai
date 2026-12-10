package com.vexora.assistant.media

import java.io.File

data class VisionFrame(val bytes: ByteArray, val source: String, val capturedAtMillis: Long)

/** Volatile latest-frame cache. Frames persist only after explicit snapshot capture. */
object VisionFrameStore {
    private const val MAX_FRAME_BYTES = 5 * 1024 * 1024
    private const val MIN_FRAME_INTERVAL_MS = 750L
    private const val MAX_FRAME_AGE_MS = 15_000L
    private var latest: VisionFrame? = null
    private var lastAcceptedAt = 0L
    @Volatile private var paused = false

    @Synchronized fun publish(bytes: ByteArray, source: String, nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (paused || bytes.isEmpty() || bytes.size > MAX_FRAME_BYTES) return false
        if (nowMillis - lastAcceptedAt < MIN_FRAME_INTERVAL_MS) return false
        latest = VisionFrame(bytes.copyOf(), source, nowMillis)
        lastAcceptedAt = nowMillis
        return true
    }

    @Synchronized fun latest(nowMillis: Long = System.currentTimeMillis()): VisionFrame? {
        if (paused) return null
        val frame = latest ?: return null
        if (nowMillis - frame.capturedAtMillis > MAX_FRAME_AGE_MS) {
            clear()
            return null
        }
        return frame.copy(bytes = frame.bytes.copyOf())
    }

    @Synchronized fun clear() { latest = null; lastAcceptedAt = 0L }
    @Synchronized fun clearSource(source: String) { if (latest?.source == source) clear() }

    @Synchronized fun setPaused(value: Boolean) {
        paused = value
        if (value) clear()
    }

    fun isPaused(): Boolean = paused

    fun saveSnapshot(directory: File, nowMillis: Long = System.currentTimeMillis()): File? {
        val frame = latest(nowMillis) ?: return null
        if (!directory.exists() && !directory.mkdirs()) return null
        val output = File(directory, "vexora-vision-$nowMillis.jpg")
        output.writeBytes(frame.bytes)
        directory.listFiles()?.filter { it.isFile && it.name.startsWith("vexora-vision-") }
            ?.sortedByDescending { it.lastModified() }?.drop(10)?.forEach { it.delete() }
        return output
    }
}

/** Pure policy helper for frame throttling tests. */
class VisionFrameThrottle(private val minimumIntervalMillis: Long = 750L) {
    private var lastAcceptedAt = Long.MIN_VALUE
    @Synchronized fun shouldAccept(nowMillis: Long): Boolean {
        if (lastAcceptedAt != Long.MIN_VALUE && nowMillis - lastAcceptedAt < minimumIntervalMillis) return false
        lastAcceptedAt = nowMillis
        return true
    }
}
