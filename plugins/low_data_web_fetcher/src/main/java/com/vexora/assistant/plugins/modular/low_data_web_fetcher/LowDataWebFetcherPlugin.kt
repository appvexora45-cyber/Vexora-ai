package com.vexora.assistant.plugins.modular.low_data_web_fetcher

import android.content.Context
import com.vexora.assistant.core.plugin.*
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

/** Online-only lookup. Requests gzip and caps both download and returned text. */
class LowDataWebFetcherPlugin : BasePlugin {
    override val id = "low_data_web_fetcher"
    override val name = "Low Data Web Fetcher"
    override val description = "Fetch a public HTTP/HTTPS page and return a short text-only extract for low-data connections."
    override val mode = PluginMode.ONLINE
    override val offlineKeywords = mapOf("quick_lookup" to listOf("web lookup", "search web", "quick lookup", "fetch url", "online search"))
    override val inputSchema = mapOf(
        "quick_lookup" to PluginInputSchema(mapOf("url" to PluginParameter("url", description = "Public HTTP or HTTPS URL", required = true)), listOf("url"))
    )

    override suspend fun execute(params: Map<String, Any?>, context: PluginContext): PluginResult {
        if (!context.isOnline) return PluginResult.Failure("OFFLINE", "Web lookup ke liye internet chahiye.")
        val tool = params["tool"] as? String
        val args = params["arguments"] as? Map<*, *> ?: emptyMap<Any, Any>()
        if (tool != "quick_lookup") return PluginResult.Failure("UNKNOWN_TOOL", "Unknown web tool.")
        val raw = args["url"]?.toString().orEmpty()
        val uri = runCatching { java.net.URI(raw) }.getOrNull()
            ?: return PluginResult.Failure("INVALID_URL", "Valid URL dein.")
        if (uri.scheme !in setOf("http", "https") || uri.host.isNullOrBlank()) return PluginResult.Failure("INVALID_URL", "Sirf public HTTP/HTTPS URL supported hai.")
        if (uri.host.equals("localhost", true) || uri.host.endsWith(".local", true) || uri.host.endsWith(".internal", true)) {
            return PluginResult.Failure("PRIVATE_HOST_BLOCKED", "Private/local network hosts fetch nahi kiye ja sakte.")
        }
        return try {
            val address = java.net.InetAddress.getByName(uri.host)
            if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress || address.isSiteLocalAddress) {
                return PluginResult.Failure("PRIVATE_HOST_BLOCKED", "Private/local network hosts fetch nahi kiye ja sakte.")
            }
            val connection = URL(raw).openConnection() as HttpURLConnection
            connection.connectTimeout = 7000
            connection.readTimeout = 9000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept-Encoding", "gzip")
            connection.setRequestProperty("Accept", "text/html,text/plain")
            connection.setRequestProperty("User-Agent", "VEXORA-LowData/1.0")
            connection.connect()
            if (connection.responseCode !in 200..299) return PluginResult.Failure("HTTP_${connection.responseCode}", "Website ne request accept nahi ki.")
            val contentType = connection.contentType.orEmpty().lowercase()
            if (!listOf("text/html", "text/plain", "application/json", "application/xhtml+xml").any { contentType.contains(it) }) {
                connection.disconnect()
                return PluginResult.Failure("UNSUPPORTED_CONTENT", "Sirf readable text, HTML ya JSON pages supported hain.")
            }
            val stream = if (connection.contentEncoding.equals("gzip", true)) GZIPInputStream(connection.inputStream) else connection.inputStream
            val bytes = stream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                while (total < 256 * 1024) {
                    val count = input.read(buffer, 0, minOf(buffer.size, 256 * 1024 - total))
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    total += count
                }
                output.toByteArray()
            }
            val text = bytes.toString(Charsets.UTF_8).replace(Regex("<script[\\s\\S]*?</script>|<style[\\s\\S]*?</style>"), " ")
                .replace(Regex("<[^>]+>"), " ").replace(Regex("&nbsp;|&#160;"), " ")
                .replace(Regex("\\s+"), " ").trim().take(1800)
            connection.disconnect()
            PluginResult.Success(if (text.isBlank()) "Page se readable text nahi mila." else text, mapOf("url" to raw, "bytes" to bytes.size.toString()))
        } catch (error: Exception) {
            PluginResult.Failure("FETCH_FAILED", error.message ?: "Web fetch fail ho gaya.")
        }
    }
}
