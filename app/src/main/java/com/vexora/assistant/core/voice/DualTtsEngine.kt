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
    @Volatile var enabled: Boolean = true
        private set
    @Volatile var muted: Boolean = false
        private set

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        if (ready) {
            val locale = Locale.getDefault()
            val offlineVoice = engine?.voices
                ?.filter { !it.isNetworkConnectionRequired && it.locale.language == locale.language }
                ?.maxByOrNull { it.quality }
            if (offlineVoice != null) {
                engine?.voice = offlineVoice
                offlineVoiceAvailable = true
            } else {
                engine?.language = locale
                offlineVoiceAvailable = false
            }
        }
    }
    fun setEnabled(value: Boolean) { enabled = value; if (!value) stop() }
    fun setMuted(value: Boolean) { muted = value; if (value) stop() }
    fun speak(text: String) {
        if (!ready || !enabled || muted || text.isBlank()) return
        engine?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "vexora-" + System.nanoTime())
    }
    fun speakOffline(text: String): Boolean {
        if (!offlineVoiceAvailable) return false
        speak(text)
        return true
    }
    fun stop() { engine?.stop() }
    fun close() { ready = false; offlineVoiceAvailable = false; engine?.stop(); engine?.shutdown(); engine = null }
}
