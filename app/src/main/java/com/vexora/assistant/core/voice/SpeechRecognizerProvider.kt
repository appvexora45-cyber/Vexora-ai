package com.vexora.assistant.core.voice

import android.content.Context
import android.os.Build
import android.speech.SpeechRecognizer

/**
 * Uses Android's installed RecognitionService rather than registering an in-app
 * provider without a speech engine. Prefer on-device recognition when available,
 * then fall back to the device's configured system provider.
 */
object SpeechRecognizerProvider {
    internal fun shouldUseOnDevice(apiLevel: Int, onDeviceAvailable: Boolean): Boolean =
        apiLevel >= Build.VERSION_CODES.S && onDeviceAvailable

    fun create(context: Context): SpeechRecognizer {
        // Keep the API 31 call inside an explicit SDK guard so minSdk 26 remains supported.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val onDeviceAvailable = runCatching {
                SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
            }.getOrDefault(false)
            if (onDeviceAvailable) {
                runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) }
                    .getOrNull()
                    ?.let { return it }
            }
        }
        return SpeechRecognizer.createSpeechRecognizer(context)
    }
}
