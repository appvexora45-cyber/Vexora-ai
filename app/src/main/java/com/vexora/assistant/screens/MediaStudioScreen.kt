package com.vexora.assistant.screens

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexora.assistant.SupabaseClient
import com.vexora.assistant.core.theme.VexoraColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream

private enum class StudioKind { IMAGE, VIDEO, VOICE }

@Composable
fun MediaStudioScreen(onBack: () -> Unit, onGeneratedMedia: (String, String, String) -> Unit = { _, _, _ -> }) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mediaDirectory = remember { File(context.filesDir, "generated_media").apply { mkdirs() } }
    val savedMedia = remember { mutableStateListOf<File>().apply {
        addAll(mediaDirectory.listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() }.orEmpty())
    } }
    var kind by remember { mutableStateOf(StudioKind.IMAGE) }
    var prompt by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Image, video ya voice create karein. Generated file ko Downloads mein save kar sakte hain.") }
    var outputFile by remember { mutableStateOf<File?>(null) }
    var outputMime by remember { mutableStateOf("") }
    var outputName by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().background(VexoraColors.Background).verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("← Back", color = VexoraColors.Cyan) }
            Spacer(Modifier.weight(1f))
            Text("VEXORA MEDIA STUDIO", color = VexoraColors.Cyan, fontWeight = FontWeight.Black, fontSize = 13.sp)
        }
        Card(colors = CardDefaults.cardColors(containerColor = VexoraColors.Surface), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Create with AI", color = VexoraColors.TextPrimary, style = MaterialTheme.typography.titleLarge)
                Text("Image: Pollinations · Video: Agnes AI · Voice: Fish Audio", color = VexoraColors.TextSecondary, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = kind == StudioKind.IMAGE, onClick = { kind = StudioKind.IMAGE }, label = { Text("Image") })
                    FilterChip(selected = kind == StudioKind.VIDEO, onClick = { kind = StudioKind.VIDEO }, label = { Text("Video") })
                    FilterChip(selected = kind == StudioKind.VOICE, onClick = { kind = StudioKind.VOICE }, label = { Text("Voice") })
                }
                OutlinedTextField(
                    value = prompt, onValueChange = { prompt = it },
                    modifier = Modifier.fillMaxWidth(), minLines = 3, maxLines = 6,
                    label = { Text(if (kind == StudioKind.VOICE) "Text to speak" else "Describe what to create") },
                    placeholder = { Text(if (kind == StudioKind.VOICE) "Enter the words for VEXORA to speak…" else "Describe your image or video…") },
                    enabled = !busy
                )
                Button(
                    onClick = {
                        scope.launch {
                            busy = true
                            outputFile = null
                            status = if (kind == StudioKind.VIDEO) "Agnes video job start ho rahi hai…" else "Provider se media generate ho raha hai…"
                            try {
                                val result = withContext(Dispatchers.IO) { generateStudioMedia(context, kind, prompt.trim()) }
                                outputFile = result.file
                                if (savedMedia.none { it.absolutePath == result.file.absolutePath }) savedMedia.add(0, result.file)
                                outputMime = result.mime
                                outputName = result.name
                                onGeneratedMedia(result.file.absolutePath, result.name, result.mime)
                                status = "Ready: " + result.name + ". Neeche Download button dabayein."
                            } catch (error: Exception) {
                                status = "Generation failed: " + (error.message ?: "Provider unavailable.")
                            } finally { busy = false }
                        }
                    },
                    enabled = !busy && prompt.trim().isNotEmpty(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (busy) "Generating…" else "Generate " + kind.name.lowercase().replaceFirstChar { it.uppercase() }) }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = VexoraColors.Surface), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Generated files & downloads", color = VexoraColors.TextPrimary, style = MaterialTheme.typography.titleMedium)
                Text(status, color = VexoraColors.TextSecondary, fontSize = 12.sp)
                if (outputFile != null) {
                    Text(outputName + " · " + outputMime, color = VexoraColors.Cyan, fontSize = 11.sp)
                    Button(
                        onClick = {
                            scope.launch {
                                try {
                                    val uri = withContext(Dispatchers.IO) { saveToDownloads(context, outputFile!!, outputName, outputMime) }
                                    status = "Downloaded to Downloads/VEXORA AI. File URI: " + uri
                                } catch (error: Exception) {
                                    status = "Download failed: " + (error.message ?: "Storage unavailable.")
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Download to phone") }
                }
                Divider(color = VexoraColors.Outline)
                Text("SAVED MEDIA LIBRARY · ${savedMedia.size} FILE(S)", color = VexoraColors.Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                if (savedMedia.isEmpty()) {
                    Text("Generated images, videos and voice files will appear here.", color = VexoraColors.TextSecondary, fontSize = 11.sp)
                } else {
                    savedMedia.forEach { saved ->
                        val savedMime = when (saved.extension.lowercase()) {
                            "png" -> "image/png"
                            "jpg", "jpeg" -> "image/jpeg"
                            "webp" -> "image/webp"
                            "mp4", "webm" -> "video/mp4"
                            "mp3" -> "audio/mpeg"
                            "wav" -> "audio/wav"
                            else -> "application/octet-stream"
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(saved.name, color = VexoraColors.TextPrimary, fontSize = 11.sp, maxLines = 2)
                                Text(savedMime, color = VexoraColors.TextSecondary, fontSize = 9.sp)
                            }
                            TextButton(onClick = {
                                outputFile = saved
                                outputName = saved.name
                                outputMime = savedMime
                                status = "Selected: ${saved.name}. Download button dabayein."
                            }) { Text("Select", color = VexoraColors.Cyan, fontSize = 10.sp) }
                            TextButton(onClick = {
                                scope.launch {
                                    status = runCatching {
                                        withContext(Dispatchers.IO) { saveToDownloads(context, saved, saved.name, savedMime) }
                                        "Downloaded: ${saved.name}"
                                    }.getOrElse { "Download failed: ${it.message}" }
                                }
                            }) { Text("Download", color = VexoraColors.Cyan, fontSize = 10.sp) }
                        }
                    }
                }
                Text("Files are stored in app-private VEXORA media storage. Provider quota, account access and free-tier limits may apply.", color = VexoraColors.TextSecondary, fontSize = 10.sp)
            }
        }
    }
}

private data class StudioOutput(val file: File, val mime: String, val name: String)

private fun generateStudioMedia(context: Context, kind: StudioKind, prompt: String): StudioOutput {
    require(prompt.isNotBlank()) { "Prompt/text khali hai." }
    val client = SupabaseClient(context)
    val media = when (kind) {
        StudioKind.IMAGE -> {
            val result = client.requestMedia(JSONObject().put("action", "generate_image").put("prompt", prompt))
            val encoded = result.optString("image_base64")
            require(encoded.isNotBlank()) { result.optString("error", "Image provider returned no output.") }
            Triple(encoded, result.optString("mime_type", "image/png"), "vexora-image-" + System.currentTimeMillis() + ".png")
        }
        StudioKind.VOICE -> {
            val result = client.requestMedia(JSONObject().put("action", "generate_voice").put("text", prompt))
            val encoded = result.optString("audio_base64")
            require(encoded.isNotBlank()) { result.optString("error", "Voice provider returned no output.") }
            Triple(encoded, result.optString("mime_type", "audio/mpeg"), "vexora-voice-" + System.currentTimeMillis() + ".mp3")
        }
        StudioKind.VIDEO -> {
            val started = client.requestMedia(JSONObject().put("action", "start_video").put("prompt", prompt))
            val id = started.optString("interaction_id")
            require(id.isNotBlank()) { started.optString("error", "Agnes did not return a video job ID.") }
            var ready: JSONObject? = null
            for (attempt in 0 until 45) {
                if (attempt > 0) Thread.sleep(6500)
                val result = client.requestMedia(JSONObject().put("action", "video_status").put("interaction_id", id))
                val state = result.optString("status")
                if (state == "failed" || state == "cancelled") throw IllegalStateException(result.optString("error", "Agnes video generation failed."))
                if (state == "completed" && result.has("video_base64")) { ready = result; break }
            }
            val result = ready ?: throw IllegalStateException("Video is still processing. Try the status check again later.")
            Triple(result.optString("video_base64"), result.optString("mime_type", "video/mp4"), "vexora-video-" + System.currentTimeMillis() + ".mp4")
        }
    }
    require(media.first.isNotBlank()) { "Provider returned an empty file." }
    val bytes = Base64.decode(media.first, Base64.DEFAULT)
    require(bytes.isNotEmpty()) { "Generated file is empty." }
    val mediaDirectory = File(context.filesDir, "generated_media")
    if (!mediaDirectory.exists() && !mediaDirectory.mkdirs()) {
        throw IllegalStateException("Generated media folder create nahi ho saka.")
    }
    val file = File(mediaDirectory, media.third)
    file.writeBytes(bytes)
    return StudioOutput(file, media.second, media.third)
}

@android.annotation.TargetApi(Build.VERSION_CODES.Q)
private fun saveToDownloads(context: Context, file: File, name: String, mime: String): Uri {
    require(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) { "Android 10 or newer is required for direct Downloads saving." }
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, name)
        put(MediaStore.Downloads.MIME_TYPE, mime)
        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/VEXORA AI")
        put(MediaStore.Downloads.IS_PENDING, 1)
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        ?: throw IllegalStateException("Downloads folder mein file create nahi ho saki.")
    try {
        resolver.openOutputStream(uri)?.use { output -> FileInputStream(file).use { input -> input.copyTo(output) } }
            ?: throw IllegalStateException("Download output stream unavailable.")
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return uri
    } catch (error: Exception) {
        resolver.delete(uri, null, null)
        throw error
    }
}
