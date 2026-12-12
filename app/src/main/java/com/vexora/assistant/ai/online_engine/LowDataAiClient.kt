package com.vexora.assistant.ai.online_engine

import com.vexora.assistant.network.router.AutoNetworkRouter
import com.vexora.assistant.network.router.NetworkMode
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

fun interface AiTokenProvider {
    /** Return the signed-in user's short-lived Supabase access token; provider keys stay server-side. */
    fun token(): String?
}
data class AiHttpResponse(val statusCode: Int, val body: ByteArray, val contentEncoding: String? = null)
fun interface AiTransport {
    suspend fun post(url: String, request: CompressedRequest, bearerToken: String?, apiKey: String?): AiHttpResponse
    suspend fun postStreaming(
        url: String,
        request: CompressedRequest,
        bearerToken: String?,
        apiKey: String?,
        onChunk: (String) -> Unit
    ): AiHttpResponse = post(url, request, bearerToken, apiKey)
}

class UrlConnectionAiTransport(
    private val connectTimeoutMs: Int = 8_000,
    private val readTimeoutMs: Int = 35_000
) : AiTransport {
    override suspend fun post(url: String, request: CompressedRequest, bearerToken: String?, apiKey: String?): AiHttpResponse =
        withContext(Dispatchers.IO) {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                doOutput = true
                setRequestProperty("Content-Type", request.contentType)
                setRequestProperty("Content-Encoding", request.contentEncoding)
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Accept-Encoding", "gzip")
                apiKey?.takeIf(String::isNotBlank)?.let { setRequestProperty("apikey", it) }
                bearerToken?.takeIf(String::isNotBlank)?.let {
                    setRequestProperty("Authorization", "Bearer $it")
                }
            }
            try {
                connection.outputStream.use { it.write(request.body) }
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val encoding = connection.getHeaderField("Content-Encoding")
                AiHttpResponse(status, stream?.readFully(encoding) ?: ByteArray(0), encoding)
            } finally {
                connection.disconnect()
            }
        }

    override suspend fun postStreaming(
        url: String,
        request: CompressedRequest,
        bearerToken: String?,
        apiKey: String?,
        onChunk: (String) -> Unit
    ): AiHttpResponse = suspendCancellableCoroutine { continuation ->
        val connectionRef = AtomicReference<HttpURLConnection?>(null)
        val workerRef = AtomicReference<Thread?>(null)
        continuation.invokeOnCancellation {
            connectionRef.getAndSet(null)?.disconnect()
            workerRef.get()?.interrupt()
        }
        val worker = Thread({
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = connectTimeoutMs
                    readTimeout = readTimeoutMs
                    doOutput = true
                    setRequestProperty("Content-Type", request.contentType)
                    setRequestProperty("Content-Encoding", request.contentEncoding)
                    setRequestProperty("Accept", "text/event-stream, application/json")
                    setRequestProperty("Accept-Encoding", "identity")
                    apiKey?.takeIf(String::isNotBlank)?.let { setRequestProperty("apikey", it) }
                    bearerToken?.takeIf(String::isNotBlank)?.let { setRequestProperty("Authorization", "Bearer " + it) }
                }
                connectionRef.set(connection)
                if (!continuation.isActive) {
                    connection.disconnect()
                    return@Thread
                }
                connection.outputStream.use { it.write(request.body) }
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                if (stream == null) {
                    if (continuation.isActive) continuation.resume(AiHttpResponse(status, ByteArray(0)))
                    return@Thread
                }
                val contentType = connection.contentType.orEmpty()
                if (!contentType.contains("text/event-stream", ignoreCase = true)) {
                    val body = stream.readBytes()
                    if (continuation.isActive) continuation.resume(AiHttpResponse(status, body, connection.getHeaderField("Content-Encoding")))
                    return@Thread
                }
                var finalEvent = JSONObject()
                stream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                    lines.forEach { line ->
                        if (continuation.isActive && line.startsWith("data:")) {
                            val payload = line.substringAfter("data:").trim()
                            if (payload.isNotEmpty() && payload != "[DONE]") {
                                val event = runCatching { JSONObject(payload) }.getOrNull()
                                if (event != null) {
                                    val delta = event.optString("delta")
                                    if (delta.isNotEmpty()) onChunk(delta)
                                    if (event.optBoolean("done") || event.has("error")) finalEvent = event
                                }
                            }
                        }
                    }
                }
                val error = finalEvent.optString("error")
                if (continuation.isActive) continuation.resume(
                    AiHttpResponse(if (error.isNotBlank()) 502 else status, finalEvent.toString().toByteArray(Charsets.UTF_8))
                )
            } catch (error: Throwable) {
                if (continuation.isActive) continuation.resumeWithException(error)
            } finally {
                connectionRef.getAndSet(null)?.disconnect()
                connection?.disconnect()
            }
        }, "VEXORA-chat-stream").apply { isDaemon = true }
        workerRef.set(worker)
        worker.start()
    }

    private fun InputStream.readFully(encoding: String?): ByteArray {
        val source = if (encoding.equals("gzip", ignoreCase = true)) GZIPInputStream(this) else this
        return source.use { input ->
            val output = ByteArrayOutputStream()
            input.copyTo(output)
            output.toByteArray()
        }
    }
}

sealed interface LowDataAiResult {
    data class Success(
        val reply: String,
        val tier: AiSizeTier,
        val fromCache: Boolean,
        val requestBytes: Int = 0,
        val responseBytes: Int = 0,
        val toolCalls: List<AiToolCall> = emptyList()
    ) : LowDataAiResult
    data class Offline(val reason: String) : LowDataAiResult
    data class Failure(val reason: String, val retryable: Boolean) : LowDataAiResult
}

/** Uses the authenticated Supabase chat Edge Function; provider credentials never enter the APK. */
class LowDataAiClient(
    private val endpoint: String,
    private val model: String,
    private val router: AutoNetworkRouter,
    private val cache: ResponseCache,
    private val tokenProvider: AiTokenProvider,
    private val apiKey: String? = null,
    private val transport: AiTransport = UrlConnectionAiTransport(),
    private val toolRegistry: AiToolRegistry? = null,
    private val onTrafficMeasured: (Long) -> Unit = {}
) {
    suspend fun ask(
        prompt: String,
        requestedTier: AiSizeTier? = null,
        history: List<Pair<String, String>> = emptyList(),
        relevantMemories: List<String> = emptyList(),
        timezone: String = "device local timezone",
        department: String = "chat",
        preferredProvider: String = "auto",
        onChunk: ((String) -> Unit)? = null,
        imageBytes: ByteArray? = null,
        imageMimeType: String? = null
    ): LowDataAiResult {
        if (prompt.isBlank()) return LowDataAiResult.Failure("Prompt is empty.", false)
        val decision = router.evaluateForRequest()
        if (decision.mode != NetworkMode.LOW_DATA_ONLINE) return LowDataAiResult.Offline(decision.reason)
        val snapshot = decision.snapshot
        val tier = ResponseOptimizer.selectTier(
            requestedTier, snapshot.metered, snapshot.downstreamKbps,
            snapshot.lastRequestLatencyMs, snapshot.dataSaverEnabled
        )
        val cacheAllowed = imageBytes == null && canCache(prompt, history, relevantMemories)
        val safeDepartment = if (department == "coding") "coding" else "chat"
        val safeProvider = preferredProvider.takeIf { it.matches(Regex("[a-z_]{2,32}")) } ?: "auto"
        val key = ResponseOptimizer.cacheKey(prompt, tier, model, history, relevantMemories) + "|$safeDepartment|$safeProvider"
        if (cacheAllowed) cache.get(key)?.let {
            if (onChunk != null) onChunk(it.reply)
            return LowDataAiResult.Success(it.reply, tier, fromCache = true)
        }
        val tools = toolRegistry?.definitionsFor(prompt, tier).orEmpty()
        val payload = ResponseOptimizer.buildPayload(
            prompt, tier, model, tools, history, relevantMemories, timezone
        ).put("department", safeDepartment).put("preferred_provider", safeProvider).put("stream", onChunk != null)
        if (imageBytes != null) {
            require(imageBytes.size in 1..(8 * 1024 * 1024)) { "Image attachment must be 8 MB or smaller." }
            require(imageMimeType in setOf("image/jpeg", "image/png", "image/webp")) { "Choose a JPEG, PNG, or WebP image." }
            payload.put("image", JSONObject()
                .put("mime_type", imageMimeType)
                .put("data", Base64.encodeToString(imageBytes, Base64.NO_WRAP)))
        }
        val compressed = CompressedRequest.from(payload)
        val started = System.nanoTime()
        var streamedCharacters = 0
        return try {
            val response = if (onChunk == null) {
                transport.post(endpoint, compressed, tokenProvider.token(), apiKey)
            } else {
                transport.postStreaming(endpoint, compressed, tokenProvider.token(), apiKey) { chunk ->
                    streamedCharacters += chunk.length
                    onChunk(chunk)
                }
            }
            runCatching { onTrafficMeasured(compressed.compressedBytes.toLong() + response.body.size) }
            router.recordRequestLatency((System.nanoTime() - started) / 1_000_000L)
            if (response.statusCode !in 200..299) {
                val json = runCatching { JSONObject(response.body.toString(Charsets.UTF_8)) }.getOrNull()
                val reason = json?.optString("error")?.takeIf(String::isNotBlank)
                    ?: "AI service returned HTTP ${response.statusCode}."
                val retryable = response.statusCode == 408 || response.statusCode == 429 || response.statusCode >= 500
                LowDataAiResult.Failure(reason, retryable)
            } else {
                val json = JSONObject(response.body.toString(Charsets.UTF_8))
                val reply = ResponseOptimizer.parseReply(json)
                    .take(ResponseOptimizer.maxResponseCharacters(tier))
                if (onChunk != null && streamedCharacters == 0 && reply.isNotBlank()) onChunk(reply)
                val calls = parseToolCalls(json)
                if (reply.isBlank() && calls.isEmpty()) {
                    LowDataAiResult.Failure("AI service returned an empty response.", true)
                } else {
                    if (reply.isNotBlank() && cacheAllowed) cache.put(key, CachedAiResponse(reply, System.currentTimeMillis(), model))
                    LowDataAiResult.Success(
                        reply, tier, false, compressed.compressedBytes, response.body.size, calls
                    )
                }
            }
        } catch (error: Exception) {
            runCatching { onTrafficMeasured(compressed.compressedBytes.toLong()) }
            router.recordRequestLatency((System.nanoTime() - started) / 1_000_000L)
            LowDataAiResult.Failure(error.message?.take(180) ?: "Network request failed.", true)
        }
    }

    private fun canCache(prompt: String, history: List<Pair<String, String>>, memories: List<String>): Boolean {
        if (memories.isNotEmpty() || history.size > 1) return false
        val value = prompt.trim().lowercase()
        val dynamicOrSensitive = listOf(
            "today", "now", "current", "latest", "weather", "time", "price", "news",
            "otp", "password", "passcode", "pin", "bank", "account number", "credit card",
            "medical", "medicine", "diagnosis", "private", "secret", "login", "my ",
            "mera ", "meri ", "mujhe ", "i ", "we ", "our ", "above", "previous", "continue"
        )
        if (dynamicOrSensitive.any { value.contains(it) }) return false
        // Cache only self-contained informational questions so prior chat context cannot change the answer.
        return Regex("^(what is|what are|define|meaning of|difference between|how does|how do|how to|who is|who was|where is|convert|calculate|explain)\\b")
            .containsMatchIn(value)
    }

    private fun parseToolCalls(json: JSONObject): List<AiToolCall> {
        val single = json.optJSONObject("function_call")
        if (single != null) {
            val name = single.optString("name")
            if (name.isNotBlank()) {
                val args = single.optJSONObject("args") ?: JSONObject()
                return listOf(AiToolCall("", name, args.toString()))
            }
        }
        val array = json.optJSONArray("tool_calls") ?: return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val name = item.optString("name")
                if (name.isBlank()) continue
                val args = item.opt("arguments")
                add(AiToolCall(
                    item.optString("id"), name,
                    when (args) {
                        is JSONObject -> args.toString()
                        is String -> args
                        else -> "{}"
                    }
                ))
            }
        }
    }
}
