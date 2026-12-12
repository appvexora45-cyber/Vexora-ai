package com.vexora.assistant.plugins.modular.local_notes_vault

import android.content.Context
import com.vexora.assistant.core.plugin.*
import org.json.JSONArray
import org.json.JSONObject

/** Local-only, app-private note vault. Data never leaves this device. */
class LocalNotesVaultPlugin(context: Context) : BasePlugin {
    private val prefs = context.applicationContext.getSharedPreferences("vexora_local_notes_vault", Context.MODE_PRIVATE)
    override val id = "local_notes_vault"
    override val name = "Local Notes Vault"
    override val description = "Offline private notes: create, search, read and delete notes stored on this device."
    override val mode = PluginMode.OFFLINE
    override val inputSchema = mapOf(
        "note_write" to PluginInputSchema(mapOf("content" to PluginParameter("content", description = "Note text", required = true)), listOf("content")),
        "note_search" to PluginInputSchema(mapOf("query" to PluginParameter("query", description = "Search phrase", required = true)), listOf("query")),
        "note_read" to PluginInputSchema(mapOf("id" to PluginParameter("id", description = "Note id", required = true)), listOf("id")),
        "note_delete" to PluginInputSchema(mapOf("id" to PluginParameter("id", description = "Note id", required = true)), listOf("id")),
        "file_write" to PluginInputSchema(mapOf("path" to PluginParameter("path", description = "Relative filename", required = true), "content" to PluginParameter("content", description = "File contents", required = true)), listOf("path", "content")),
        "file_read" to PluginInputSchema(mapOf("path" to PluginParameter("path", description = "Relative filename", required = true)), listOf("path")),
        "file_search" to PluginInputSchema(mapOf("query" to PluginParameter("query", description = "Filename or content text", required = true)), listOf("query"))
    )
    override val offlineKeywords = mapOf(
        "note_write" to listOf("save note", "remember note", "note likho", "note save"),
        "note_search" to listOf("search notes", "find note", "notes dhoondo"),
        "note_read" to listOf("read note", "note kholo"),
        "note_delete" to listOf("delete note", "note hatao"),
        "file_write" to listOf("save file", "write file", "file save"),
        "file_read" to listOf("read file", "open file"),
        "file_search" to listOf("search files", "find file")
    )

    override suspend fun execute(params: Map<String, Any?>, context: PluginContext): PluginResult {
        val tool = params["tool"] as? String ?: return PluginResult.Failure("TOOL_REQUIRED", "Notes tool missing hai.")
        val args = params["arguments"] as? Map<*, *> ?: emptyMap<Any, Any>()
        val notes = readAll()
        return when (tool) {
            "note_write" -> {
                val body = args["content"]?.toString()?.trim().orEmpty()
                if (body.isBlank()) return PluginResult.Failure("EMPTY_NOTE", "Note khali nahi ho sakta.")
                val id = java.util.UUID.randomUUID().toString()
                notes.put(JSONObject().put("id", id).put("content", body).put("updatedAt", System.currentTimeMillis()))
                prefs.edit().putString("notes", notes.toString()).apply()
                PluginResult.Success("Note device par save ho gaya.", mapOf("id" to id))
            }
            "note_search" -> {
                val query = args["query"]?.toString().orEmpty()
                val found = (0 until notes.length()).map { notes.getJSONObject(it) }.filter { it.optString("content").contains(query, true) }
                PluginResult.Success(if (found.isEmpty()) "Koi matching note nahi mila." else found.joinToString("\n") { "${it.optString("id")}: ${it.optString("content")}" })
            }
            "note_read" -> {
                val note = (0 until notes.length()).map { notes.getJSONObject(it) }.firstOrNull { it.optString("id") == args["id"]?.toString() }
                    ?: return PluginResult.Failure("NOTE_NOT_FOUND", "Note nahi mila.")
                PluginResult.Success(note.optString("content"))
            }
            "note_delete" -> {
                val id = args["id"]?.toString().orEmpty()
                val kept = JSONArray()
                (0 until notes.length()).map { notes.getJSONObject(it) }.filterNot { it.optString("id") == id }.forEach(kept::put)
                if (kept.length() == notes.length()) return PluginResult.Failure("NOTE_NOT_FOUND", "Note nahi mila.")
                prefs.edit().putString("notes", kept.toString()).apply()
                PluginResult.Success("Note delete ho gaya.")
            }
            "file_write" -> {
                val file = safeFile(context.appContext.filesDir, args["path"]?.toString().orEmpty())
                    ?: return PluginResult.Failure("INVALID_PATH", "File path valid nahi.")
                val body = args["content"]?.toString() ?: return PluginResult.Failure("CONTENT_REQUIRED", "File content required hai.")
                if (body.length > 512_000) return PluginResult.Failure("FILE_TOO_LARGE", "File 512 KB se chhoti honi chahiye.")
                file.parentFile?.mkdirs()
                file.writeText(body, Charsets.UTF_8)
                PluginResult.Success("Private app storage mein file save ho gayi.", mapOf("path" to file.relativeTo(context.appContext.filesDir).path))
            }
            "file_read" -> {
                val file = safeFile(context.appContext.filesDir, args["path"]?.toString().orEmpty())
                    ?: return PluginResult.Failure("INVALID_PATH", "File path valid nahi.")
                if (!file.isFile) return PluginResult.Failure("FILE_NOT_FOUND", "File nahi mili.")
                if (file.length() > 512_000) return PluginResult.Failure("FILE_TOO_LARGE", "File read limit 512 KB hai.")
                PluginResult.Success(file.readText(Charsets.UTF_8))
            }
            "file_search" -> {
                val query = args["query"]?.toString().orEmpty()
                val root = java.io.File(context.appContext.filesDir, "vexora-vault")
                val matches = if (root.exists()) root.walkTopDown().filter { it.isFile && (it.name.contains(query, true) || runCatching { it.readText().contains(query, true) }.getOrDefault(false)) }.take(30).map { it.relativeTo(root).path }.toList() else emptyList()
                PluginResult.Success(if (matches.isEmpty()) "Koi file match nahi hui." else matches.joinToString("\\n"))
            }
            else -> PluginResult.Failure("UNKNOWN_TOOL", "Unknown notes tool: $tool")
        }
    }
    private fun readAll() = runCatching { JSONArray(prefs.getString("notes", "[]")) }.getOrElse { JSONArray() }
    private fun safeFile(filesDir: java.io.File, relative: String): java.io.File? {
        if (relative.isBlank() || relative.contains('\\\\') || relative.startsWith("/") || relative.split("/").any { it == ".." || it.isBlank() }) return null
        val root = java.io.File(filesDir, "vexora-vault").canonicalFile
        val file = java.io.File(root, relative).canonicalFile
        return file.takeIf { it.path.startsWith(root.path + java.io.File.separator) }
    }
}
