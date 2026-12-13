package com.vexora.assistant.core.voice

import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

/**
 * RecognitionService bridge used by Android's voice-interaction framework.
 * It delegates actual speech decoding to the device's configured/on-device
 * recognizer; VEXORA does not claim to ship its own acoustic model.
 */
class VexoraRecognitionService : RecognitionService() {
    private var delegate: SpeechRecognizer? = null
    private var activeCallback: Callback? = null

    override fun onStartListening(recognizerIntent: Intent, callback: Callback) {
        releaseDelegate()
        activeCallback = callback

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            callback.error(SpeechRecognizer.ERROR_CLIENT)
            activeCallback = null
            return
        }

        runCatching {
            delegate = SpeechRecognizerProvider.create(this).also { recognizer ->
                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        activeCallback?.readyForSpeech(params ?: Bundle())
                    }

                    override fun onBeginningOfSpeech() {
                        activeCallback?.beginningOfSpeech()
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                        activeCallback?.rmsChanged(rmsdB)
                    }

                    override fun onBufferReceived(buffer: ByteArray?) {
                        if (buffer != null) activeCallback?.bufferReceived(buffer)
                    }

                    override fun onEndOfSpeech() {
                        activeCallback?.endOfSpeech()
                    }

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

                    override fun onEvent(eventType: Int, params: Bundle?) {
                        activeCallback?.event(eventType, params ?: Bundle())
                    }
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
            .onFailure { callback.error(SpeechRecognizer.ERROR_CLIENT); releaseDelegate() }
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