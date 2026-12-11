package com.vexora.assistant.core.voice

import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import com.vexora.assistant.MainActivity

/** Minimal system assistant entry point; all user actions continue inside the normal VEXORA UI. */
class VexoraVoiceInteractionService : VoiceInteractionService()

class VexoraVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession =
        VexoraAssistantSession(this)
}

private class VexoraAssistantSession(context: android.content.Context) : VoiceInteractionSession(context) {
    private val appContext = context

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        startVoiceActivity(
            Intent(appContext, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("vexora_widget_voice", true)
            }
        )
    }
}
