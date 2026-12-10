package com.vexora.assistant.plugins.media

import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.vexora.assistant.core.plugin.*
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Local voice-file synthesis plus explicit provider status for image/video generation.
 * Image/video generation is never faked: it requires a configured remote generative provider.
 */
class CreativeMediaPlugin : VexoraPlugin {
    override val id = "assistant.creative_media"
    override val name = "Creative Media"
    override val icon = "🎬"
    override val category = PluginCategory.PHONE
    override val description = "Local voice audio synthesis and image/video provider readiness."
    override val permissions = emptyList<PluginPermission>()
    override val tools = listOf(
        PluginTool("generate_voice", "Text ko local TTS audio file mein synthesize karein.", listOf(PluginToolInput("text", "Bolne ke liye text", required = true)), PluginRiskLevel.MEDIUM),
        PluginTool("generate_picture", "Prompt se image generate karein; configured image provider zaroori hai.", listOf(PluginToolInput("prompt", "Image prompt", required = true)), PluginRiskLevel.MEDIUM),
        PluginTool("generate_video", "Prompt se video generate karein; configured video provider zaroori hai.", listOf(PluginToolInput("prompt", "Video prompt", required = true)), PluginRiskLevel.MEDIUM),
        PluginTool("creative_media_status", "Voice, picture aur video generation readiness check karein.")
    )

    override suspend fun execute(toolName: String, arguments: Map<String, String>, context: PluginExecutionContext): PluginResult =
        when (toolName) {
            "generate_voice" -> {
                val text = arguments["text"].orEmpty().trim()
                if (text.isBlank()) PluginResult.Failure("EMPTY_TEXT", "Voice banane ke liye text dein.")
                else runCatching { synthesize(text, context) }.fold(
                    onSuccess = { PluginResult.Success("Voice audio file tayyar hai.", mapOf("file_path" to it.absolutePath)) },
                    onFailure = { PluginResult.Failure("VOICE_SYNTHESIS_FAILED", it.message ?: "Voice audio generate nahi ho saka.") }
                )
            }
            "generate_picture" -> PluginResult.Failure("IMAGE_PROVIDER_NOT_CONFIGURED", "Image generation ke liye VEXORA ke backend mein approved image-generation provider aur API credentials configure karna baqi hai.")
            "generate_video" -> PluginResult.Failure("VIDEO_PROVIDER_NOT_CONFIGURED", "Video generation ke liye VEXORA ke backend mein approved video-generation provider aur API credentials configure karna baqi hai.")
            "creative_media_status" -> PluginResult.Success("Local Android TTS available; cloud picture/video providers are not configured.", mapOf("voice" to "local_android_tts", "picture" to "provider_required", "video" to "provider_required"))
            else -> PluginResult.Failure("UNKNOWN_TOOL", "Creative media tool nahi mila: $toolName")
        }

    private suspend fun synthesize(text: String, context: PluginExecutionContext): File =
        suspendCancellableCoroutine { continuation ->
            val outputDir = File(context.appContext.filesDir, "creative_media").apply { mkdirs() }
            val output = File(outputDir, "vexora-voice-${UUID.randomUUID()}.wav")
            var tts: TextToSpeech? = null
            val utteranceId = "vexora-${UUID.randomUUID()}"
            tts = TextToSpeech(context.appContext) { status ->
                if (status != TextToSpeech.SUCCESS) {
                    tts?.shutdown()
                    if (continuation.isActive) continuation.resumeWithException(IllegalStateException("Android TTS initialization failed."))
                } else {
                    val engine = tts
                    if (engine == null) {
                        if (continuation.isActive) continuation.resumeWithException(IllegalStateException("Android TTS unavailable."))
                    } else {
                    engine.language = Locale.getDefault()
                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(id: String?) = Unit
                        override fun onDone(id: String?) {
                            engine.shutdown()
                            if (continuation.isActive) continuation.resume(output)
                        }
                        override fun onError(id: String?) {
                            engine.shutdown()
                            if (continuation.isActive) continuation.resumeWithException(IllegalStateException("Android TTS could not synthesize audio."))
                        }
                    })
                    val result = engine.synthesizeToFile(text, Bundle(), output, utteranceId)
                    if (result != TextToSpeech.SUCCESS) {
                        engine.shutdown()
                        if (continuation.isActive) continuation.resumeWithException(IllegalStateException("Android TTS rejected the voice request."))
                    }
                    }
                }
            }
            continuation.invokeOnCancellation { tts?.stop(); tts?.shutdown(); output.delete() }
        }
}
