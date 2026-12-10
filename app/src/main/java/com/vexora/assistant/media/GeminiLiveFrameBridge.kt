package com.vexora.assistant.media

/**
 * Process-local bridge for consented camera/screen JPEG frames to the active
 * Gemini Live session and the volatile on-demand vision cache.
 */
object GeminiLiveFrameBridge {
    @Volatile private var sender: (suspend (ByteArray) -> Unit)? = null
    private val sendMutex = kotlinx.coroutines.sync.Mutex()

    fun attach(frameSender: suspend (ByteArray) -> Unit) {
        sender = frameSender
    }

    fun detach() {
        sender = null
    }

    suspend fun sendJpegFrame(bytes: ByteArray, source: String = "camera"): Boolean {
        if (bytes.isEmpty() || bytes.size > 5 * 1024 * 1024 || VisionFrameStore.isPaused()) return false
        VisionFrameStore.publish(bytes, source)
        val activeSender = sender ?: return false
        if (!sendMutex.tryLock()) return false
        return try {
            activeSender(bytes)
            true
        } finally {
            sendMutex.unlock()
        }
    }

    fun isConnected(): Boolean = sender != null
}
