package com.vexora.assistant.plugins.media

import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import com.vexora.assistant.SupabaseClient
import com.vexora.assistant.core.plugin.*
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Local voice synthesis and authenticated Gemini image/video generation.
 * Provider credentials remain server-side in the Supabase Edge Function.
 */
class CreativeMediaPlugin : VexoraPlugin {
    override val id = "assistant.creative_media"
    override val name = "Creative Media"
    override val icon = "🎬"
    override val category = PluginCategory.PHONE
    override val description = "Voice, AI picture aur short AI video generation."
    override val permissions = emptyList<PluginPermission>()
    override val tools = listOf(
        PluginTool("generate_voice", "Text ko local TTS audio file mein synthesize karein.", listOf(PluginToolInput("text", "Bolne ke liye text", required = true)), PluginRiskLevel.MEDIUM),
        PluginTool("generate_picture", "Gemini se prompt ke mutabiq image generate karein.", listOf(PluginToolInput("prompt", "Image prompt", required = true)), PluginRiskLevel.MEDIUM),
        PluginTool("generate_video", "Gemini Omni se short video job shuru karein.", listOf(PluginToolInput("prompt", "Video prompt", required = true)), PluginRiskLevel.MEDIUM),
        PluginTool("video_status", "Video job ka status check karein aur ready video save karein.", listOf(PluginToolInput("interaction_id", "Video job ID", required = true)), PluginRiskLevel.MEDIUM),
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
            "generate_picture" -> generatePicture(arguments["prompt"].orEmpty(), context)
            "generate_video" -> startVideo(arguments["prompt"].orEmpty(), context)
            "video_status" -> videoStatus(arguments["interaction_id"].orEmpty(), context)
            "creative_media_status" -> PluginResult.Success(
                "Local Android TTS aur authenticated Gemini media backend connected hai. Video provider access/billing account par depend karta hai.",
                mapOf("voice" to "local_android_tts", "picture" to "gemini_3_1_flash_image", "video" to "gemini_omni_1_2_flash")
            )
            else -> PluginResult.Failure("UNKNOWN_TOOL", "Creative media tool nahi mila: $toolName")
        }

    private fun generatePicture(promptRaw: String, context: PluginExecutionContext): PluginResult {
        val prompt = promptRaw.trim()
        if (prompt.isBlank()) return PluginResult.Failure("EMPTY_PROMPT", "Image banane ke liye prompt dein.")
        if (prompt.length > 4000) return PluginResult.Failure("PROMPT_TOO_LONG", "Image prompt 4000 characters se chhota rakhein.")
        return runCatching {
            val result = SupabaseClient(context.appContext).requestMedia(
                JSONObject().put("action", "generate_image").put("prompt", prompt)
            )
            val encoded = result.optString("image_base64")
            if (encoded.isBlank() || encoded.length > 24_000_000) error("Image output missing ya bohat bari hai.")
            val bytes = Base64.decode(encoded, Base64.DEFAULT)
            val mime = result.optString("mime_type", "image/png")
            val ext = if (mime.contains("jpeg")) "jpg" else "png"
            val dir = File(context.appContext.filesDir, "creative_media").apply { mkdirs() }
            val file = File(dir, "vexora-image-${System.currentTimeMillis()}.$ext")
            file.writeBytes(bytes)
            PluginResult.Success("Gemini AI image generate karke app storage mein save kar di.", mapOf(
                "file_path" to file.absolutePath, "mime_type" to mime, "description" to result.optString("text")
            ))
        }.getOrElse { PluginResult.Failure("IMAGE_GENERATION_FAILED", it.message ?: "Image generate nahi ho saki.") }
    }

    private fun startVideo(promptRaw: String, context: PluginExecutionContext): PluginResult {
        val prompt = promptRaw.trim()
        if (prompt.isBlank()) return PluginResult.Failure("EMPTY_PROMPT", "Video banane ke liye prompt dein.")
        if (prompt.length > 3000) return PluginResult.Failure("PROMPT_TOO_LONG", "Video prompt 3000 characters se chhota rakhein.")
        return runCatching {
            val result = SupabaseClient(context.appContext).requestMedia(
                JSONObject().put("action", "start_video").put("prompt", prompt)
            )
            val id = result.optString("interaction_id")
            if (id.isBlank()) error("Video job ID nahi mili.")
            PluginResult.Success("Video generation shuru ho gayi. Kuch dair baad video_status tool se check karein.", mapOf(
                "interaction_id" to id, "status" to result.optString("status", "in_progress")
            ))
        }.getOrElse { PluginResult.Failure("VIDEO_START_FAILED", it.message ?: "Video generation shuru nahi ho saki.") }
    }

    private fun videoStatus(idRaw: String, context: PluginExecutionContext): PluginResult {
        val id = idRaw.trim()
        if (id.isBlank()) return PluginResult.Failure("EMPTY_JOB_ID", "Video job ID dein.")
        return runCatching {
            val result = SupabaseClient(context.appContext).requestMedia(
                JSONObject().put("action", "video_status").put("interaction_id", id)
            )
            val status = result.optString("status", "unknown")
            val encoded = result.optString("video_base64")
            if (encoded.isNotBlank()) {
                if (encoded.length > 48_000_000) error("Video output is too large to save on this device.")
                val dir = File(context.appContext.filesDir, "creative_media").apply { mkdirs() }
                val file = File(dir, "vexora-video-${System.currentTimeMillis()}.mp4")
                file.writeBytes(Base64.decode(encoded, Base64.DEFAULT))
                PluginResult.Success("AI video tayyar hai aur app storage mein save ho gayi.", mapOf(
                    "file_path" to file.absolutePath, "status" to status, "mime_type" to result.optString("mime_type", "video/mp4")
                ))
            } else {
                val uri = result.optString("video_uri")
                if (uri.isNotBlank()) PluginResult.Success("AI video ready hai. Provider ne remote URI return ki.", mapOf("video_uri" to uri, "status" to status))
                else PluginResult.Success("Video abhi process ho rahi hai. Thori dair baad dobara check karein.", mapOf("interaction_id" to id, "status" to status))
            }
        }.getOrElse { PluginResult.Failure("VIDEO_STATUS_FAILED", it.message ?: "Video status check nahi ho saka.") }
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
