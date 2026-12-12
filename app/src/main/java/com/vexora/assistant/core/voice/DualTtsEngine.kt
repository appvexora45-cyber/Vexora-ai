package com.vexora.assistant.core.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Local Android TTS for responses; chat text remains the source of truth. */
class DualTtsEngine(context: Context) : TextToSpeech.OnInitListener {
    private var engine: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    @Volatile private var ready = false
    @Volatile var offlineVoiceAvailable: Boolean = false
        private set
    @Volatile var femaleVoiceAvailable: Boolean = false
        private set
    @Volatile var femaleVoicePreferred: Boolean = true
        private set
    @Volatile var enabled: Boolean = true
        private set
    @Volatile var muted: Boolean = false
        private set
    @Volatile private var languageTag: String = Locale.getDefault().toLanguageTag()

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        if (ready) configureVoice()
    }

    private fun configureVoice(offlineOnly: Boolean = false) {
        val voices = engine?.voices.orEmpty()
        val candidates = voices.filter { !offlineOnly || !it.isNetworkConnectionRequired }.map { voice ->
            VoiceCandidate(
                name = voice.name,
                languageTag = voice.locale.toLanguageTag(),
                quality = voice.quality,
                networkRequired = voice.isNetworkConnectionRequired,
                features = voice.features.orEmpty()
            )
        }
        val selection = VoiceSelectionPolicy.select(candidates, languageTag, femaleVoicePreferred)
        val selected = selection?.let { choice -> voices.firstOrNull { it.name == choice.voiceName } }
        if (selected != null) {
            engine?.voice = selected
            offlineVoiceAvailable = !selected.isNetworkConnectionRequired
            femaleVoiceAvailable = selection.femaleMatched
        } else {
            engine?.language = Locale.forLanguageTag(languageTag)
            offlineVoiceAvailable = false
            femaleVoiceAvailable = false
        }
    }

    fun setFemaleVoicePreferred(value: Boolean) {
        femaleVoicePreferred = value
        if (ready) configureVoice()
    }

    fun setLanguageTag(value: String) {
        if (value.isBlank()) return
        languageTag = value
        if (ready) configureVoice()
    }

    fun setEnabled(value: Boolean) { enabled = value; if (!value) stop() }
    fun setMuted(value: Boolean) { muted = value; if (value) stop() }

    fun speak(text: String) {
        if (!ready || !enabled || muted || text.isBlank()) return
        configureVoice()
        engine?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "vexora-" + System.nanoTime())
    }

    fun speakOffline(text: String): Boolean {
        if (!ready || !enabled || muted || text.isBlank()) return false
        configureVoice(offlineOnly = true)
        if (!offlineVoiceAvailable) return false
        engine?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "vexora-offline-" + System.nanoTime())
        return true
    }

    fun stop() { engine?.stop() }
    fun close() {
        ready = false
        offlineVoiceAvailable = false
        femaleVoiceAvailable = false
        engine?.stop()
        engine?.shutdown()
        engine = null
    }
}
