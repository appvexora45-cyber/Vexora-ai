package com.vexora.assistant.media

import java.io.File

data class VisionFrame(val bytes: ByteArray, val source: String, val capturedAtMillis: Long)

/** Volatile, source-aware latest-frame cache. Frames persist only after explicit snapshot capture. */
object VisionFrameStore {
    private const val MAX_FRAME_BYTES = 5 * 1024 * 1024
    private const val MIN_FRAME_INTERVAL_MS = 750L
    private const val MAX_FRAME_AGE_MS = 15_000L
    private val frames = linkedMapOf<String, VisionFrame>()
    private val lastAcceptedAtBySource = mutableMapOf<String, Long>()
    private var latestSource: String? = null
    @Volatile private var paused = false

    @Synchronized fun publish(bytes: ByteArray, source: String, nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (paused || bytes.isEmpty() || bytes.size > MAX_FRAME_BYTES) return false
        val previous = lastAcceptedAtBySource[source] ?: Long.MIN_VALUE
        if (previous != Long.MIN_VALUE && nowMillis - previous < MIN_FRAME_INTERVAL_MS) return false
        frames[source] = VisionFrame(bytes.copyOf(), source, nowMillis)
        lastAcceptedAtBySource[source] = nowMillis
        latestSource = source
        return true
    }

    @Synchronized fun latest(source: String? = null, nowMillis: Long = System.currentTimeMillis()): VisionFrame? {
        if (paused) return null
        val frame = if (source != null) frames[source] else {
            latestSource?.let { frames[it] } ?: frames.values.maxByOrNull { it.capturedAtMillis }
        } ?: return null
        if (nowMillis - frame.capturedAtMillis > MAX_FRAME_AGE_MS) {
            frames.remove(frame.source)
            if (latestSource == frame.source) latestSource = frames.values.maxByOrNull { it.capturedAtMillis }?.source
            return null
        }
        return frame.copy(bytes = frame.bytes.copyOf())
    }

    @Synchronized fun clear() {
        frames.clear()
        lastAcceptedAtBySource.clear()
        latestSource = null
    }

    @Synchronized fun clearSource(source: String) {
        frames.remove(source)
        lastAcceptedAtBySource.remove(source)
        if (latestSource == source) latestSource = frames.values.maxByOrNull { it.capturedAtMillis }?.source
    }

    @Synchronized fun setPaused(value: Boolean) {
        paused = value
        if (value) clear()
    }

    fun isPaused(): Boolean = paused

    fun saveSnapshot(directory: File, nowMillis: Long = System.currentTimeMillis(), source: String? = null): File? {
        val frame = latest(source, nowMillis) ?: return null
        if (!directory.exists() && !directory.mkdirs()) return null
        val output = File(directory, "vexora-vision-$nowMillis.jpg")
        output.writeBytes(frame.bytes)
        directory.listFiles()?.filter { it.isFile && it.name.startsWith("vexora-vision-") }
            ?.sortedByDescending { it.lastModified() }?.drop(10)?.forEach { it.delete() }
        return output
    }
}

/** Bounds screen capture conversion to one in-flight frame. */
class FrameProcessingGate {
    private val processing = java.util.concurrent.atomic.AtomicBoolean(false)
    fun tryAcquire(): Boolean = processing.compareAndSet(false, true)
    fun release() { processing.set(false) }
    fun isProcessing(): Boolean = processing.get()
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
