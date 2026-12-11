package com.vexora.assistant.media

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.AudioManager
import com.google.genai.kotlin.Client
import com.google.genai.kotlin.types.Blob
import com.google.genai.kotlin.types.LiveConnectConfig
import com.google.genai.kotlin.types.Modality
import com.google.genai.kotlin.types.HttpOptions
import com.vexora.assistant.SupabaseClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.withContext

/**
 * Full-duplex Gemini Live audio session. The long-lived Gemini key never leaves
 * the Supabase Edge Function; the device receives a single-use short-lived token.
 */
class GeminiLiveVoiceSession(
    private val context: Context,
    private val supabase: SupabaseClient,
    private val onStatus: (String) -> Unit,
    private val onTranscript: (String) -> Unit
) {
    @SuppressLint("MissingPermission")
    suspend fun run() = withContext(Dispatchers.IO) {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            throw SecurityException("Microphone permission is required for Gemini Live voice.")
        }
        val tokenResponse = supabase.requestMedia(org.json.JSONObject().put("action", "live_token"))
        val token = tokenResponse.optString("token")
        val model = tokenResponse.optString("model").ifBlank { "gemini-3.1-flash-live-preview" }
        check(token.isNotBlank()) { "Gemini Live token nahi mila." }

        val client = Client(apiKey = token, httpOptions = HttpOptions(apiVersion = "v1alpha"))
        client.use {
            val config = LiveConnectConfig(responseModalities = listOf(Modality.AUDIO))
            client.live.connect(model, config).use { session ->
                onStatus("Gemini Live connected. Aap bol sakte hain.")
                session.sendRealtimeInput(text = "You are VEXORA, a friendly personal voice assistant. Reply naturally in the user's language, including Roman Urdu. Keep answers concise and speak them aloud. When the user shares camera or screen frames, describe only what is visible and relevant.")
                GeminiLiveFrameBridge.attach { jpegBytes ->
                    session.sendRealtimeInput(video = Blob(data = jpegBytes, mimeType = "image/jpeg"))
                }

                val minIn = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                check(minIn > 0) { "Microphone audio format unavailable." }
                val recorder = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    16000,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(minIn * 2, 4096)
                )
                var player: AudioTrack? = null
                try {
                    check(recorder.state == AudioRecord.STATE_INITIALIZED) { "Microphone initialize nahi hua." }
                    val minOut = AudioTrack.getMinBufferSize(24000, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
                    check(minOut > 0) { "Audio output format unavailable." }
                    val output = AudioTrack(
                        AudioManager.STREAM_MUSIC, 24000, AudioFormat.CHANNEL_OUT_MONO,
                        AudioFormat.ENCODING_PCM_16BIT, maxOf(minOut, 4096), AudioTrack.MODE_STREAM
                    )
                    player = output
                    check(output.state == AudioTrack.STATE_INITIALIZED) { "Audio output initialize nahi hua." }

                    coroutineScope {
                        val microphoneJob = launch(Dispatchers.IO) {
                            val buffer = ByteArray(2048)
                            try {
                                recorder.startRecording()
                                while (isActive) {
                                    val count = recorder.read(buffer, 0, buffer.size)
                                    if (count < 0) {
                                        throw IllegalStateException("Microphone read failed ($count).")
                                    }
                                    if (count > 0) session.sendRealtimeInput(
                                        audio = Blob(data = buffer.copyOf(count), mimeType = "audio/pcm;rate=16000")
                                    )
                                }
                            } finally {
                                if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                                    runCatching { recorder.stop() }
                                }
                            }
                        }

                        try {
                            output.play()
                            session.receive().collect { message ->
                                message.serverContent?.outputTranscription?.text?.takeIf { it.isNotBlank() }?.let(onTranscript)
                                message.data?.let { bytes ->
                                    withContext(Dispatchers.IO) {
                                        var offset = 0
                                        while (offset < bytes.size) {
                                            val written = output.write(bytes, offset, bytes.size - offset)
                                            if (written < 0) throw IllegalStateException("Audio playback failed ($written).")
                                            if (written == 0) break
                                            offset += written
                                        }
                                    }
                                }
                                if (message.serverContent?.interrupted == true) {
                                    runCatching { output.pause() }
                                    runCatching { output.flush() }
                                    runCatching { output.play() }
                                }
                            }
                        } finally {
                            GeminiLiveFrameBridge.detach()
                            microphoneJob.cancelAndJoin()
                        }
                    }
                } finally {
                    GeminiLiveFrameBridge.detach()
                    if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        runCatching { recorder.stop() }
                    }
                    runCatching { recorder.release() }
                    player?.let { output ->
                        if (output.playState == AudioTrack.PLAYSTATE_PLAYING) runCatching { output.stop() }
                        runCatching { output.release() }
                    }
                }
            }
        }
    }
}
