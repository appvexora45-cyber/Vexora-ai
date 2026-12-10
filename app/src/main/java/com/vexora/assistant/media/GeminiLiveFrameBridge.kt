package com.vexora.assistant.media

/**
 * Process-local bridge for consented camera/screen JPEG frames to the active
 * Gemini Live session and the volatile on-demand vision cache.
 */
object GeminiLiveFrameBridge {
    @Volatile private var sender: (suspend (ByteArray) -> Unit)? = null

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
        activeSender(bytes)
        return true
    }

    fun isConnected(): Boolean = sender != null
}
