package com.vexora.assistant.core.voice

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

/**
 * Bridge for Android voice-interaction metadata.
 *
 * It deliberately delegates to a different installed recognition provider,
 * never to this app's own service, to prevent recursive service invocation.
 * VEXORA does not bundle or claim to provide an acoustic recognition model.
 */
class VexoraRecognitionService : RecognitionService() {
    private var delegate: SpeechRecognizer? = null
    private var activeCallback: Callback? = null

    override fun onStartListening(recognizerIntent: Intent, callback: Callback) {
        releaseDelegate()
        activeCallback = callback
        val service = packageManager.queryIntentServices(
            Intent(RecognitionService.SERVICE_INTERFACE),
            PackageManager.MATCH_DEFAULT_ONLY
        ).firstOrNull { candidate ->
            candidate.serviceInfo.packageName != packageName &&
                candidate.serviceInfo.permission == "android.permission.BIND_SPEECH_RECOGNITION_SERVICE"
        }?.serviceInfo

        if (service == null) {
            callback.error(SpeechRecognizer.ERROR_CLIENT)
            activeCallback = null
            return
        }

        runCatching {
            val component = ComponentName(service.packageName, service.name)
            delegate = SpeechRecognizer.createSpeechRecognizer(this, component).also { recognizer ->
                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        activeCallback?.readyForSpeech(params ?: Bundle())
                    }
                    override fun onBeginningOfSpeech() { activeCallback?.beginningOfSpeech() }
                    override fun onRmsChanged(rmsdB: Float) { activeCallback?.rmsChanged(rmsdB) }
                    override fun onBufferReceived(buffer: ByteArray?) {
                        if (buffer != null) activeCallback?.bufferReceived(buffer)
                    }
                    override fun onEndOfSpeech() { activeCallback?.endOfSpeech() }
                    override fun onError(error: Int) {
                        activeCallback?.error(error)
                        releaseDelegate()
                    }
                    override fun onResults(results: Bundle?) {
                        activeCallback?.results(results ?: Bundle())
                        releaseDelegate()
                    }
                    override fun onPartialResults(partialResults: Bundle?) {
                        activeCallback?.partialResults(partialResults ?: Bundle())
                    }
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
                recognizer.startListening(recognizerIntent)
            }
        }.onFailure {
            activeCallback?.error(SpeechRecognizer.ERROR_CLIENT)
            releaseDelegate()
        }
    }

    override fun onStopListening(callback: Callback) {
        val recognizer = delegate
        if (recognizer == null) callback.error(SpeechRecognizer.ERROR_CLIENT)
        else runCatching { recognizer.stopListening() }
            .onFailure {
                callback.error(SpeechRecognizer.ERROR_CLIENT)
                releaseDelegate()
            }
    }

    override fun onCancel(callback: Callback) {
        runCatching { delegate?.cancel() }
        releaseDelegate()
    }

    private fun releaseDelegate() {
        runCatching { delegate?.destroy() }
        delegate = null
        activeCallback = null
    }

    override fun onDestroy() {
        releaseDelegate()
        super.onDestroy()
    }
}
