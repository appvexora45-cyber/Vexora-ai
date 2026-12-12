package com.vexora.assistant.ai.online_engine
data class CachedAiResponse(val reply: String, val createdAtEpochMs: Long, val model: String)
interface ResponseCache {
    fun get(key: String, nowEpochMs: Long = System.currentTimeMillis()): CachedAiResponse?
    fun put(key: String, value: CachedAiResponse)
    fun clear()
}
/** Bounded process-local LRU cache. Cache hits bypass the network completely. */
class InMemoryResponseCache(private val maxEntries: Int = 100, private val ttlMs: Long = 6 * 60 * 60 * 1_000L) : ResponseCache {
    init { require(maxEntries > 0); require(ttlMs > 0) }
    private val entries = object : LinkedHashMap<String, CachedAiResponse>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedAiResponse>?): Boolean = size > maxEntries
    }
    @Synchronized override fun get(key: String, nowEpochMs: Long): CachedAiResponse? {
        val value = entries[key] ?: return null
        if (nowEpochMs < value.createdAtEpochMs || nowEpochMs - value.createdAtEpochMs > ttlMs) { entries.remove(key); return null }
        return value
    }
    @Synchronized override fun put(key: String, value: CachedAiResponse) { entries[key] = value }
    @Synchronized override fun clear() { entries.clear() }
}
