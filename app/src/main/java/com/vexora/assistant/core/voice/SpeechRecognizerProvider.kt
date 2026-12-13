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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { createOnDeviceRecognizerIfAvailable(context) }
                .getOrNull()
                ?.let { return it }
        }
        return SpeechRecognizer.createSpeechRecognizer(context)
    }

    @android.annotation.TargetApi(Build.VERSION_CODES.S)
    private fun createOnDeviceRecognizerIfAvailable(context: Context): SpeechRecognizer? {
        if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) return null
        return SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
    }
}