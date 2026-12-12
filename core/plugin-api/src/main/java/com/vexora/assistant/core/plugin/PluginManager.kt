package com.vexora.assistant.core.plugin

import android.content.Context
import org.json.JSONObject
import java.util.Locale

/** Registry, offline intent matcher, enabled state and a durable low-data pending queue. */
class PluginManager(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("vexora_plugin_runtime", Context.MODE_PRIVATE)
    private val plugins = LinkedHashMap<String, BasePlugin>()
    private val enabled = LinkedHashSet<String>()

    /** Compile-time discovery hook: the app composition root supplies feature modules. */
    fun discover(candidates: Iterable<BasePlugin>) { candidates.forEach(::register) }

    @Synchronized fun register(plugin: BasePlugin) {
        require(plugin.id.isNotBlank() && plugin.name.isNotBlank())
        require(plugin.inputSchema.isNotEmpty()) { "A plugin must expose at least one tool schema." }
        check(plugin.id !in plugins) { "Plugin already registered: ${plugin.id}" }
        plugins[plugin.id] = plugin
        if (prefs.getBoolean("enabled:${plugin.id}", true)) enabled += plugin.id
    }

    @Synchronized fun unregister(id: String): Boolean {
        enabled.remove(id)
        return plugins.remove(id) != null
    }

    @Synchronized fun setEnabled(id: String, value: Boolean): Boolean {
        if (id !in plugins) return false
        if (value) enabled += id else enabled -= id
        prefs.edit().putBoolean("enabled:$id", value).apply()
        return true
    }

    @Synchronized fun all(): List<BasePlugin> = plugins.values.toList()
    @Synchronized fun find(id: String): BasePlugin? = plugins[id]
    @Synchronized fun isEnabled(id: String): Boolean = id in enabled
    @Synchronized fun schemas(onlineOnly: Boolean = false, lightweightOnly: Boolean = false): Map<String, Any> =
        plugins.values.filter { it.id in enabled && (!onlineOnly || it.mode != PluginMode.OFFLINE) && (!lightweightOnly || it.isLightweight) }
            .flatMap { p -> p.inputSchema.map { (tool, schema) -> tool to (schema.asJsonSchema() + ("pluginId" to p.id) + ("description" to p.description)) } }.toMap()

    suspend fun execute(pluginId: String, params: Map<String, Any?>, context: PluginContext): PluginResult {
        val plugin = synchronized(this) {
            plugins[pluginId]?.takeIf { pluginId in enabled }
        } ?: return PluginResult.Failure("PLUGIN_UNAVAILABLE", "Plugin missing ya disabled hai: $pluginId")
        if (plugin.mode == PluginMode.ONLINE && !context.isOnline) {
            enqueue(pluginId, params)
            return PluginResult.Success("Internet band hai. Request pending queue mein save kar di hai.")
        }
        val tool = params["tool"] as? String
            ?: return PluginResult.Failure("TOOL_REQUIRED", "Plugin tool name missing hai.")
        val schema = plugin.inputSchema[tool]
            ?: return PluginResult.Failure("TOOL_NOT_FOUND", "Plugin mein tool register nahi: $tool")
        val arguments = params["arguments"] as? Map<*, *> ?: emptyMap<Any, Any>()
        val missing = schema.required.filter { arguments[it] == null || arguments[it].toString().isBlank() }
        if (missing.isNotEmpty()) return PluginResult.Failure("MISSING_ARGUMENTS", "Required parameters missing: " + missing.joinToString())
        return try { plugin.execute(params, context) }
        catch (error: Exception) { PluginResult.Failure("PLUGIN_EXECUTION_FAILED", error.message ?: "Plugin execute nahi ho saka.") }
    }

    /** Explicit online intent route for lightweight tools that do not need a full model round-trip. */
    suspend fun routeOnline(prompt: String, context: PluginContext, lightweightOnly: Boolean = false): PluginResult? {
        if (!context.isOnline) return null
        flushPending(context)
        val text = prompt.lowercase(Locale.ROOT)
        val candidate = synchronized(this) {
            plugins.values.asSequence().filter { it.id in enabled && it.mode == PluginMode.ONLINE && (!lightweightOnly || it.isLightweight) }
                .flatMap { plugin -> plugin.offlineKeywords.entries.map { (tool, words) -> Triple(plugin, tool, words) } }
                .map { (plugin, tool, words) -> Triple(plugin, tool, words.count { text.contains(it.lowercase(Locale.ROOT)) }) }
                .filter { it.third > 0 }.maxByOrNull { it.third }
        } ?: return null
        val (plugin, tool, _) = candidate
        val url = Regex("""https?://[^\s]+""", RegexOption.IGNORE_CASE).find(prompt)?.value
            ?: return PluginResult.Failure("ONLINE_URL_REQUIRED", "Quick lookup ke liye public URL bhi bhejein.")
        return execute(plugin.id, mapOf("tool" to tool, "arguments" to mapOf("url" to url)), context)
    }

    /** Deterministic local matcher; plugins declare their own multilingual keywords. */
    suspend fun routeOffline(prompt: String, context: PluginContext, lightweightOnly: Boolean = false): PluginResult? {
        val text = prompt.lowercase(Locale.ROOT)
        val candidate = synchronized(this) {
            plugins.values.asSequence().filter { it.id in enabled && it.mode != PluginMode.ONLINE && (!lightweightOnly || it.isLightweight) }
                .flatMap { plugin -> plugin.offlineKeywords.entries.map { (tool, words) -> Triple(plugin, tool, words) } }
                .map { (plugin, tool, words) -> Triple(plugin, tool, words.count { text.contains(it.lowercase(Locale.ROOT)) }) }
                .filter { it.third > 0 }.maxByOrNull { it.third }
        }
        if (candidate == null) {
            val onlineCandidate = synchronized(this) {
                plugins.values.asSequence().filter { it.id in enabled && it.mode == PluginMode.ONLINE && (!lightweightOnly || it.isLightweight) }
                    .flatMap { plugin -> plugin.offlineKeywords.entries.map { (tool, words) -> Triple(plugin, tool, words) } }
                    .map { (plugin, tool, words) -> Triple(plugin, tool, words.count { text.contains(it.lowercase(Locale.ROOT)) }) }
                    .filter { it.third > 0 }.maxByOrNull { it.third }
            } ?: return null
            val (onlinePlugin, onlineTool, _) = onlineCandidate
        val url = Regex("""https?://[^\s]+""", RegexOption.IGNORE_CASE).find(prompt)?.value
                ?: return PluginResult.Failure("ONLINE_URL_REQUIRED", "Online lookup offline hai. URL dein; request queue karne ke liye URL zaroori hai.")
            enqueue(onlinePlugin.id, mapOf("tool" to onlineTool, "arguments" to mapOf("url" to url)))
            return PluginResult.Success("Internet band hai. Web lookup pending queue mein save kar diya hai; connection wapas aate hi retry hoga.")
        }
        val (plugin, tool, _) = candidate
        val args: Map<String, Any?> = when (tool) {
            "flashlight_on", "flashlight_off", "wifi_settings", "bluetooth_settings" -> emptyMap()
            "create_alarm" -> {
                val time = Regex("""\b([01]?\d|2[0-3]):([0-5]\d)\b""").find(prompt)
                if (time == null) return PluginResult.Failure("ALARM_TIME_REQUIRED", "Alarm ka time HH:mm format mein batayein.")
                mapOf("hour" to time.groupValues[1].toInt(), "minutes" to time.groupValues[2].toInt(), "message" to "VEXORA Alarm")
            }
            "note_search" -> mapOf("query" to prompt.substringAfterLast("for ", prompt).trim())
            "note_read" -> mapOf("id" to prompt.substringAfterLast(" ", "").trim())
            "note_write" -> mapOf("content" to prompt.substringAfter("note", prompt).trim())
            "file_search" -> mapOf("query" to prompt.substringAfterLast(" ", "").trim())
            "file_read" -> mapOf("path" to prompt.substringAfterLast(" ", "").trim())
            "file_write" -> {
                val match = Regex("""(?:save file|write file|file save)\s+(\S+)\s*[:=]\s*(.+)""", RegexOption.IGNORE_CASE).find(prompt)
                    ?: return PluginResult.Failure("FILE_CONTENT_REQUIRED", "File save ke liye: save file name.txt: content likhein.")
                mapOf("path" to match.groupValues[1], "content" to match.groupValues[2])
            }
            else -> emptyMap()
        }
        return execute(plugin.id, mapOf("tool" to tool, "arguments" to args), context)
    }

    fun enqueue(pluginId: String, params: Map<String, Any?>) {
        val old = runCatching { org.json.JSONArray(prefs.getString("pending", "[]") ?: "[]") }.getOrElse { org.json.JSONArray() }
        old.put(JSONObject().put("pluginId", pluginId).put("params", JSONObject(params)).put("createdAt", System.currentTimeMillis()))
        prefs.edit().putString("pending", old.toString()).apply()
    }

    fun pendingCount(): Int = runCatching { org.json.JSONArray(prefs.getString("pending", "[]")).length() }.getOrDefault(0)

    /** Retry queued online actions after connectivity returns; failed items remain queued. */
    suspend fun flushPending(context: PluginContext): List<PluginResult> {
        if (!context.isOnline) return emptyList()
        val queue = runCatching { org.json.JSONArray(prefs.getString("pending", "[]") ?: "[]") }.getOrElse { org.json.JSONArray() }
        val remaining = org.json.JSONArray()
        val results = mutableListOf<PluginResult>()
        for (index in 0 until queue.length()) {
            val item = queue.optJSONObject(index) ?: continue
            val pluginId = item.optString("pluginId")
            val params = item.optJSONObject("params")?.toMapValues() ?: emptyMap()
            val result = execute(pluginId, params, context)
            results += result
            if (result !is PluginResult.Success) remaining.put(item)
        }
        prefs.edit().putString("pending", remaining.toString()).apply()
        return results
    }

    private fun JSONObject.toMapValues(): Map<String, Any?> =
        keys().asSequence().associateWith { key ->
            when (val value = opt(key)) {
                is JSONObject -> value.toMapValues()
                is org.json.JSONArray -> (0 until value.length()).map { value.opt(it) }
                JSONObject.NULL -> null
                else -> value
            }
        }

    private fun PluginInputSchema.asJsonSchema(): Map<String, Any> = mapOf(
        "type" to "object",
        "properties" to properties.mapValues { (_, p) -> mapOf("type" to p.type, "description" to p.description) + if (p.enum.isNotEmpty()) mapOf("enum" to p.enum) else emptyMap() },
        "required" to required
    )
}
