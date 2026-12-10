package com.vexora.assistant.core.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Local Android TTS for responses; chat text remains the source of truth. */
class DualTtsEngine(context: Context) : TextToSpeech.OnInitListener {
    private var engine: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    @Volatile private var ready = false
    @Volatile var enabled: Boolean = true
        private set
    @Volatile var muted: Boolean = false
        private set

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        if (ready) engine?.language = Locale.getDefault()
    }
    fun setEnabled(value: Boolean) { enabled = value; if (!value) stop() }
    fun setMuted(value: Boolean) { muted = value; if (value) stop() }
    fun speak(text: String) {
        if (!ready || !enabled || muted || text.isBlank()) return
        engine?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "vexora-" + System.nanoTime())
    }
    fun stop() { engine?.stop() }
    fun close() { ready = false; engine?.stop(); engine?.shutdown(); engine = null }
}
