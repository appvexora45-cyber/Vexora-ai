package com.vexora.assistant.plugins.recorder

import android.content.Context
import android.Manifest
import com.vexora.assistant.core.plugin.PluginCategory
import com.vexora.assistant.core.plugin.PluginExecutionContext
import com.vexora.assistant.core.plugin.PluginPermission
import com.vexora.assistant.core.plugin.PluginResult
import com.vexora.assistant.core.plugin.PluginRiskLevel
import com.vexora.assistant.core.plugin.PluginTool
import com.vexora.assistant.core.plugin.PluginToolInput
import com.vexora.assistant.core.plugin.VexoraPlugin
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.FileProvider
import androidx.core.content.ContextCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** App-level recorder service facade. It will become a standalone phone plugin later. */
class RecorderPlugin(private val context: Context) {
    private val folder = File(context.filesDir, "recordings").apply { mkdirs() }

    fun start(): String {
        val file = File(folder, "VEXORA_${System.currentTimeMillis()}.m4a")
        return try {
            ContextCompat.startForegroundService(
                context,
                Intent(context, RecorderService::class.java)
                    .setAction(RecorderService.ACTION_START)
                    .putExtra(RecorderService.EXTRA_PATH, file.absolutePath)
            )
            "Recording shuru ho gayi hai. Screen par REC aur notification dono nazar aayenge."
        } catch (error: Exception) {
            "Recording shuru nahi ho saki: ${error.message ?: "permission ya microphone masla"}"
        }
    }

    fun pause(): String {
        val state = context.getSharedPreferences("vexora_recorder_state", Context.MODE_PRIVATE)
        if (!state.getBoolean("recording_active", false)) return "Abhi koi recording active nahi hai."
        if (state.getBoolean("recording_paused", false)) return "Recording pehle se pause hai."
        context.startService(Intent(context, RecorderService::class.java).setAction(RecorderService.ACTION_PAUSE))
        return "Recording pause karne ki request bhej di hai."
    }

    fun resume(): String {
        val state = context.getSharedPreferences("vexora_recorder_state", Context.MODE_PRIVATE)
        if (!state.getBoolean("recording_active", false)) return "Abhi koi recording active nahi hai."
        if (!state.getBoolean("recording_paused", false)) return "Recording pehle se chal rahi hai."
        context.startService(Intent(context, RecorderService::class.java).setAction(RecorderService.ACTION_RESUME))
        return "Recording resume karne ki request bhej di hai."
    }

    fun stop(): String {
        context.startService(
            Intent(context, RecorderService::class.java).setAction(RecorderService.ACTION_STOP)
        )
        return "Recording band karne ki request bhej di hai."
    }

    fun list(): List<File> =
        folder.listFiles()?.filter { it.isFile && it.extension == "m4a" }
            ?.sortedByDescending { it.lastModified() }.orEmpty()

    fun rename(number: Int, name: String): String {
        val file = list().getOrNull(number - 1) ?: return "Is number ki recording nahi mili."
        val safe = name.trim().replace(Regex("[^A-Za-z0-9 _-]"), "").take(50).trim()
        if (safe.isBlank()) return "Naya naam batayein."
        val target = File(folder, "$safe.m4a")
        if (target.exists()) return "Is naam ki recording pehle se maujood hai."
        return if (file.renameTo(target)) "Recording ka naam $safe rakh diya."
        else "Recording rename nahi ho saki."
    }

    fun delete(number: Int): String {
        val file = list().getOrNull(number - 1) ?: return "Is number ki recording nahi mili."
        return if (file.delete()) "Recording delete kar di." else "Recording delete nahi ho saki."
    }

    fun play(number: Int): String {
        val file = list().getOrNull(number - 1) ?: return "Is number ki recording nahi mili."
        return try {
            val uri = FileProvider.getUriForFile(
                context, context.packageName + ".fileprovider", file
            )
            context.startActivity(
                Intent(Intent.ACTION_VIEW).setDataAndType(uri, "audio/mp4")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            "Recording player mein khol di."
        } catch (_: Exception) {
            "Recording play nahi ho saki. Audio player check karein."
        }
    }

    fun share(number: Int): String {
        val file = list().getOrNull(number - 1) ?: return "Is number ki recording nahi mili."
        return try {
            val uri = FileProvider.getUriForFile(
                context, context.packageName + ".fileprovider", file
            )
            val intent = Intent(Intent.ACTION_SEND).setType("audio/mp4")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(
                Intent.createChooser(intent, "Share VEXORA recording")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            "Share menu khol diya."
        } catch (_: Exception) {
            "Recording share nahi ho saki."
        }
    }

    fun formattedList(): String =
        list().takeIf { it.isNotEmpty() }
            ?.mapIndexed { index, file ->
                "${index + 1}. ${file.nameWithoutExtension} — " +
                    SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())
                        .format(Date(file.lastModified()))
            }?.joinToString("\n") ?: "Abhi koi recording saved nahi hai."
}


/** Registered recorder capability exposed to the shared Plugins Hub and dispatcher. */
class RecorderVexoraPlugin(context: Context) : VexoraPlugin {
    private val recorder = RecorderPlugin(context.applicationContext)

    override val id = "phone.recorder"
    override val name = "Voice Recorder"
    override val icon = "mic"
    override val category = PluginCategory.PHONE
    override val description = "Locally record, pause, resume, play, rename, share, and delete audio."
    override val permissions = listOf(
        PluginPermission(
            name = "Microphone",
            androidPermission = Manifest.permission.RECORD_AUDIO,
            required = true,
            rationale = "Microphone access is needed only while recording audio."
        ),
        PluginPermission(
            name = "Notifications",
            androidPermission = if (android.os.Build.VERSION.SDK_INT >= 33) Manifest.permission.POST_NOTIFICATIONS else null,
            required = false,
            rationale = "Shows the persistent recording status and stop control."
        )
    )
    override val tools = listOf(
        PluginTool("recording_start", "Start a local audio recording", riskLevel = PluginRiskLevel.MEDIUM),
        PluginTool("recording_pause", "Pause the active audio recording"),
        PluginTool("recording_resume", "Resume a paused audio recording"),
        PluginTool("recording_stop", "Stop and save the active audio recording", riskLevel = PluginRiskLevel.MEDIUM),
        PluginTool("recording_list", "List saved audio recordings"),
        PluginTool("recording_play", "Play a saved recording", listOf(PluginToolInput("number", "Recording number", required = true))),
        PluginTool("recording_rename", "Rename a saved recording", listOf(PluginToolInput("number", "Recording number", required = true), PluginToolInput("name", "New recording name", required = true))),
        PluginTool("recording_delete", "Delete a saved recording", listOf(PluginToolInput("number", "Recording number", required = true)), PluginRiskLevel.HIGH),
        PluginTool("recording_share", "Share a saved recording", listOf(PluginToolInput("number", "Recording number", required = true)), PluginRiskLevel.MEDIUM)
    )

    override suspend fun onDisable() {
        recorder.stop()
    }

    override suspend fun execute(
        toolName: String,
        arguments: Map<String, String>,
        context: PluginExecutionContext
    ): PluginResult {
        if (toolName == "recording_start" && context.appContext.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return PluginResult.PermissionRequired(
                permissions = listOf(permissions.first()),
                message = "Recording shuru karne se pehle microphone permission allow karein."
            )
        }
        val message = when (toolName) {
            "recording_start" -> recorder.start()
            "recording_pause" -> recorder.pause()
            "recording_resume" -> recorder.resume()
            "recording_stop" -> recorder.stop()
            "recording_list" -> recorder.formattedList()
            "recording_play" -> recorder.play(arguments["number"]?.toIntOrNull() ?: 0)
            "recording_rename" -> recorder.rename(arguments["number"]?.toIntOrNull() ?: 0, arguments["name"].orEmpty())
            "recording_delete" -> recorder.delete(arguments["number"]?.toIntOrNull() ?: 0)
            "recording_share" -> recorder.share(arguments["number"]?.toIntOrNull() ?: 0)
            else -> return PluginResult.Failure("UNKNOWN_TOOL", "Recorder tool nahi mila: $toolName")
        }
        return PluginResult.Success(message)
    }
}
