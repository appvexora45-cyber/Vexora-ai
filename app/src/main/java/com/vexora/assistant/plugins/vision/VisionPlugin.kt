package com.vexora.assistant.plugins.vision

import android.content.Context
import android.graphics.Rect
import android.graphics.BitmapFactory
import android.util.Base64
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.vexora.assistant.SupabaseClient
import com.vexora.assistant.plugins.memory.MemoryPlugin
import com.vexora.assistant.plugins.memory.VisionObservationMemoryPolicy
import com.vexora.assistant.core.plugin.PluginCategory
import com.vexora.assistant.core.plugin.PluginExecutionContext
import com.vexora.assistant.core.plugin.PluginPermission
import com.vexora.assistant.core.plugin.PluginResult
import com.vexora.assistant.core.plugin.PluginRiskLevel
import com.vexora.assistant.core.plugin.PluginTool
import com.vexora.assistant.core.plugin.PluginToolInput
import com.vexora.assistant.core.plugin.VexoraPlugin
import com.vexora.assistant.media.VisionFrameStore
import com.vexora.assistant.plugins.media.CreativeMediaPlugin
import com.vexora.assistant.plugins.memory.CommandMemoryBrain
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/** On-demand OCR, authenticated visual reasoning and explicit snapshot/media handoff. */
class VisionPlugin(context: Context) : VexoraPlugin {
    private val app = context.applicationContext
    private val memoryPlugin by lazy { MemoryPlugin(app) }
    private val memory by lazy { CommandMemoryBrain(app, memoryPlugin) }
    @Volatile private var lastFoundText: String? = null
    @Volatile private var lastFoundSource: String? = null
    fun lastFoundElementText(): String? {
        if (lastFoundSource != "screen") return null
        return VisionFrameStore.latest("screen")?.let { lastFoundText }
    }

    override val id = "assistant.vision"
    override val name = "Live Vision"
    override val icon = "eye"
    override val category = PluginCategory.ONLINE
    override val description = "Consent-based camera/screen OCR, scene understanding and visual memory."
    override val permissions = emptyList<PluginPermission>()
    override val tools = listOf(
        PluginTool("analyze_vision", "Analyze the latest consented camera or screen frame with OCR and Gemini visual reasoning."),
        PluginTool("read_screen_text", "Extract visible text from the latest camera or shared-screen frame."),
        PluginTool("find_on_screen", "Find a text label or UI phrase in the latest frame.", listOf(PluginToolInput("query", "Text to find", required = true))),
        PluginTool("capture_vision_snapshot", "Explicitly save the latest visual frame in private app storage.", riskLevel = PluginRiskLevel.MEDIUM),
        PluginTool("remember_vision_observation", "Explicitly save a short, privacy-filtered visual observation to short-term memory.", listOf(PluginToolInput("note", "Observation to remember", required = true)), PluginRiskLevel.MEDIUM),
        PluginTool("vision_to_picture", "Create an image variation using the latest frame as a visual reference.", listOf(PluginToolInput("prompt", "Desired variation", required = true)), PluginRiskLevel.MEDIUM),
        PluginTool("vision_to_voice", "Create a spoken narration of the latest visual scene.", listOf(PluginToolInput("style", "Narration style", required = false)), PluginRiskLevel.MEDIUM),
        PluginTool("vision_to_video", "Start a video generation job based on the latest scene description.", listOf(PluginToolInput("prompt", "Video direction", required = true)), PluginRiskLevel.MEDIUM)
    )

    override suspend fun execute(toolName: String, arguments: Map<String, String>, context: PluginExecutionContext): PluginResult =
        withContext(Dispatchers.IO) {
            if (VisionFrameStore.isPaused()) return@withContext PluginResult.Failure("VISION_PAUSED", "Security lock active hai. Vision frames masked hain.")
            val requestedSource = arguments["source"]
            val preferScreen = toolName == "read_screen_text" || toolName == "find_on_screen" || (toolName == "analyze_vision" && requestedSource != "camera")
            val frame = when {
                requestedSource == "camera" || requestedSource == "screen" -> VisionFrameStore.latest(requestedSource)
                preferScreen -> VisionFrameStore.latest("screen") ?: VisionFrameStore.latest()
                else -> VisionFrameStore.latest()
            } ?: return@withContext PluginResult.Failure("NO_VISION_FRAME", "Abhi is source ka naya frame nahi mila. Live Media khol kar camera capture karein ya screen sharing start karein.")
            val offlineMode = arguments["offline_mode"] == "true"
            if (offlineMode && toolName in setOf("vision_to_picture", "vision_to_video")) {
                return@withContext PluginResult.Failure("OFFLINE_ONLY", "Image/video generation ke liye internet aur cloud provider zaroori hai. Offline mode mein local OCR aur screen checks available hain.")
            }
            if (offlineMode && toolName in setOf("analyze_vision", "vision_to_voice")) {
                val localText = extractText(frame.bytes)
                val summary = if (localText.isBlank()) {
                    "Offline Vision: frame mil gaya, lekin readable text nahi mila. Cloud scene understanding offline available nahi."
                } else {
                    "Offline Vision OCR (${frame.source}):\\n" + localText.take(3500) + "\\n\\nCloud scene understanding offline available nahi."
                }
                if (localText.isNotBlank()) memory.recordVisionObservation("Offline OCR: " + localText.take(700))
                return@withContext PluginResult.Success(summary, mapOf("source" to frame.source, "ocr_text" to localText.take(3500), "mode" to "OFFLINE_FALLBACK"))
            }
            try {
                when (toolName) {
                    "read_screen_text" -> {
                        val text = extractText(frame.bytes)
                        if (text.isBlank()) PluginResult.Success("Is frame mein readable text nahi mila.", mapOf("source" to frame.source))
                        else {
                            memory.recordVisionObservation("OCR: " + text.take(700))
                            PluginResult.Success(text.take(5000), mapOf("source" to frame.source, "ocr_text" to text.take(5000)))
                        }
                    }
                    "find_on_screen" -> {
                        val query = arguments["query"].orEmpty().trim()
                        if (query.isBlank()) return@withContext PluginResult.Failure("EMPTY_QUERY", "Screen par dhoondhne ke liye text dein.")
                        val match = recognize(frame.bytes).textBlocks.firstOrNull { it.text.contains(query, ignoreCase = true) }
                        if (match == null) { lastFoundText = null; lastFoundSource = null; PluginResult.Success("Latest frame mein '$query' nahi mila.", mapOf("found" to "false")) }
                        else {
                            lastFoundText = query
                            lastFoundSource = frame.source
                            val bounds = match.boundingBox ?: Rect()
                            val actionHint = if (frame.source == "screen") "Ab 'click this' kahein; biometric/security approval zaroori hogi." else "Camera frame par tap action available nahi; screen-share frame chahiye."
                            PluginResult.Success("Mila: ${match.text}. $actionHint", mapOf(
                                "found" to "true", "text" to match.text,
                                "bounds" to "${bounds.left},${bounds.top},${bounds.right},${bounds.bottom}"
                            ))
                        }
                    }
                    "capture_vision_snapshot" -> {
                        val file = VisionFrameStore.saveSnapshot(File(app.filesDir, "vision_snapshots"), source = frame.source)
                            ?: return@withContext PluginResult.Failure("SNAPSHOT_FAILED", "Snapshot save nahi ho saka.")
                        memory.recordVisionObservation("Snapshot saved: ${file.name} from ${frame.source}")
                        PluginResult.Success("Visual snapshot private app storage mein save ho gaya aur local memory index mein add kar diya.", mapOf("file_path" to file.absolutePath, "source" to frame.source))
                    }
                    "remember_vision_observation" -> {
                        val note = arguments["note"].orEmpty().trim().ifBlank { extractText(frame.bytes).take(700) }
                        val safeNote = VisionObservationMemoryPolicy.sanitize(note)
                            ?: return@withContext PluginResult.Failure("UNSAFE_OBSERVATION", "Yeh visual note sensitive lagti hai, is liye memory mein save nahi ki.")
                        memory.recordVisionObservation(safeNote)
                        val longTermSaved = runCatching {
                            memory.rememberExplicitly(SupabaseClient(app).validSession(), safeNote)
                        }.getOrDefault(false)
                        PluginResult.Success(if (longTermSaved) {
                            "Visual observation privacy filter ke baad short-term aur long-term memory mein save ho gayi."
                        } else {
                            "Visual observation short-term memory mein save ho gayi; long-term sync abhi available nahi."
                        })
                    }
                    "analyze_vision" -> {
                        val ocr = extractText(frame.bytes)
                        val mood = arguments["mood"].orEmpty().ifBlank { "JARVIS" }
                        val tone = when (mood.uppercase()) {
                            "CALM" -> "Use calm, reassuring language."
                            "EMPATHETIC" -> "Use empathetic and supportive language."
                            "PLAYFUL" -> "Use light playful wording without distracting from accuracy."
                            "ENTERTAINMENT" -> "Use engaging, lively wording."
                            else -> "Use precise JARVIS-style action clarity."
                        }
                        val response = SupabaseClient(app).requestMedia(
                            JSONObject().put("action", "analyze_image")
                                .put("prompt", "Describe visible objects, surroundings and relevant UI elements. Read important text, explain what is happening, and never infer hidden/private facts. If this is a screen, identify visible buttons or labels but do not click anything. Reply concisely in the user's language. " + tone)
                                .put("image_base64", Base64.encodeToString(frame.bytes, Base64.NO_WRAP))
                                .put("mime_type", "image/jpeg")
                        )
                        val description = response.optString("analysis").ifBlank { "Visual analysis response empty hai." }
                        val combined = buildString {
                            append(description)
                            if (ocr.isNotBlank()) append("\n\nOCR text:\n").append(ocr.take(3000))
                        }.take(5000)
                        memory.recordVisionObservation(combined.take(900))
                        PluginResult.Success(combined, mapOf("source" to frame.source, "ocr_text" to ocr.take(3000), "visual_analysis" to description.take(3000)))
                    }
                    "vision_to_picture" -> {
                        val prompt = arguments["prompt"].orEmpty().trim().ifBlank { "Create a polished artistic variation of this scene." }
                        val result = SupabaseClient(app).requestMedia(
                            JSONObject().put("action", "generate_image").put("prompt", prompt)
                                .put("image_base64", Base64.encodeToString(frame.bytes, Base64.NO_WRAP))
                                .put("mime_type", "image/jpeg")
                        )
                        val encoded = result.optString("image_base64")
                        if (encoded.isBlank()) error("Image generator ne output nahi diya.")
                        val dir = File(app.filesDir, "creative_media").apply { mkdirs() }
                        val output = File(dir, "vexora-vision-remix-${System.currentTimeMillis()}.png")
                        output.writeBytes(Base64.decode(encoded, Base64.DEFAULT))
                        PluginResult.Success("Latest vision frame se image variation generate karke save kar di.", mapOf("file_path" to output.absolutePath, "mime_type" to result.optString("mime_type", "image/png")))
                    }
                    "vision_to_voice" -> {
                        val mood = arguments["mood"].orEmpty()
                        val narration = visualDescription(frame.bytes, "Write a concise spoken narration of the visible scene and important text. Use a $mood tone.")
                        when (val generated = withContext(Dispatchers.Main) {
                            CreativeMediaPlugin().execute("generate_voice", mapOf("text" to narration), PluginExecutionContext(app))
                        }) {
                            is PluginResult.Success -> PluginResult.Success("Visual narration: $narration\n\n${generated.message}", generated.data)
                            else -> generated
                        }
                    }
                    "vision_to_video" -> {
                        val scene = visualDescription(frame.bytes, "Describe the visible scene for a short cinematic video prompt. Include visible objects, setting, colors and readable text; do not invent unseen details.")
                        val prompt = listOf(scene, arguments["prompt"].orEmpty().trim()).filter { it.isNotBlank() }.joinToString(". ")
                        CreativeMediaPlugin().execute("generate_video", mapOf("prompt" to prompt), PluginExecutionContext(app))
                    }
                    else -> PluginResult.Failure("UNKNOWN_VISION_TOOL", "Vision tool nahi mila: $toolName")
                }
            } catch (error: Exception) {
                PluginResult.Failure("VISION_FAILED", error.message ?: "Vision analysis fail ho gayi.")
            }
        }

    private fun recognize(bytes: ByteArray): Text {
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: throw IllegalArgumentException("Vision frame JPEG decode nahi ho saki.")
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0)))
        } finally {
            recognizer.close()
            bitmap.recycle()
        }
    }

    private fun extractText(bytes: ByteArray): String = recognize(bytes).textBlocks.joinToString("\n") { it.text }.trim()

    private fun visualDescription(bytes: ByteArray, prompt: String): String {
        val ocr = extractText(bytes)
        val response = SupabaseClient(app).requestMedia(
            JSONObject().put("action", "analyze_image").put("prompt", prompt)
                .put("image_base64", Base64.encodeToString(bytes, Base64.NO_WRAP))
                .put("mime_type", "image/jpeg")
        )
        return response.optString("analysis").ifBlank { ocr }.ifBlank { "A user-shared visual scene." }
    }


}
