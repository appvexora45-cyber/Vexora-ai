package com.vexora.assistant.media

/**
 * Process-local bridge for consented camera/screen JPEG frames to the active
 * Gemini Live session. No frames are retained by this bridge.
 */
object GeminiLiveFrameBridge {
    @Volatile private var sender: (suspend (ByteArray) -> Unit)? = null

    fun attach(frameSender: suspend (ByteArray) -> Unit) {
        sender = frameSender
    }

    fun detach() {
        sender = null
    }

    suspend fun sendJpegFrame(bytes: ByteArray): Boolean {
        val activeSender = sender ?: return false
        if (bytes.isEmpty()) return false
        activeSender(bytes)
        return true
    }

    fun isConnected(): Boolean = sender != null
}
