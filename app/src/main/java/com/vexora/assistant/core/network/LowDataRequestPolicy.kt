package com.vexora.assistant.core.network

import java.security.MessageDigest
import java.util.LinkedHashMap

data class PreparedLowDataPrompt(
    val compactPrompt: String,
    val maxOutputTokens: Int,
    val cacheKey: String
)

/**
 * Lightweight prompt preparation and opt-in in-memory cache for non-personal,
 * deterministic responses. Callers must explicitly opt in to caching.
 */
object LowDataRequestPolicy {
    const val DEFAULT_MAX_INPUT_CHARS = 4_000
    const val DEFAULT_MAX_OUTPUT_TOKENS = 384

    fun prepare(
        prompt: String,
        model: String,
        locale: String,
        promptVersion: String,
        maxInputChars: Int = DEFAULT_MAX_INPUT_CHARS
    ): PreparedLowDataPrompt? {
        if (prompt.isBlank() || model.isBlank() || locale.isBlank() || promptVersion.isBlank()) return null
        val compact = prompt.trim().replace(Regex("\\s+"), " ")
        if (compact.length > maxInputChars.coerceAtLeast(1)) return null
        val material = listOf(model, locale, promptVersion, compact).joinToString("\u0000")
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(material.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return PreparedLowDataPrompt(compact, DEFAULT_MAX_OUTPUT_TOKENS, digest)
    }
}

class LowDataResponseCache(
    private val maxEntries: Int = 64,
    private val ttlMillis: Long = 10 * 60 * 1000L,
    private val nowMillis: () -> Long = System::currentTimeMillis
) {
    private data class Entry(val response: String, val expiresAt: Long)
    private val entries = object : LinkedHashMap<String, Entry>(16, 0.75f, true) {}

    init {
        require(maxEntries > 0)
        require(ttlMillis > 0)
    }

    @Synchronized
    fun get(key: String): String? {
        val entry = entries[key] ?: return null
        if (entry.expiresAt <= nowMillis()) {
            entries.remove(key)
            return null
        }
        return entry.response
    }

    /** allowCache must be false for private chat, credentials, personal or financial data. */
    @Synchronized
    fun put(key: String, response: String, allowCache: Boolean) {
        if (!allowCache || key.isBlank() || response.isBlank()) return
        entries[key] = Entry(response, nowMillis() + ttlMillis)
        while (entries.size > maxEntries) {
            val oldest = entries.entries.iterator()
            if (!oldest.hasNext()) break
            oldest.next()
            oldest.remove()
        }
    }

    @Synchronized
    fun clear() = entries.clear()

    @Synchronized
    fun size(): Int = entries.size
}
