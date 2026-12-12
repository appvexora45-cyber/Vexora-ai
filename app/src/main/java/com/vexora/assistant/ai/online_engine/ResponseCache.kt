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

/** Persistent cache backed by app-private SharedPreferences; no network or permissions required. */
class SharedPreferencesResponseCache(
    context: android.content.Context,
    private val maxEntries: Int = 200,
    private val ttlMs: Long = 24 * 60 * 60 * 1_000L
) : ResponseCache {
    private val preferences = context.applicationContext.getSharedPreferences("vexora_ai_response_cache", android.content.Context.MODE_PRIVATE)
    private val orderKey = "__lru_order"

    init { require(maxEntries > 0); require(ttlMs > 0) }

    @Synchronized
    override fun get(key: String, nowEpochMs: Long): CachedAiResponse? {
        val raw = preferences.getString(key, null) ?: return null
        val value = runCatching {
            val json = org.json.JSONObject(raw)
            CachedAiResponse(json.getString("reply"), json.getLong("created_at"), json.getString("model"))
        }.getOrNull()
        if (value == null || nowEpochMs < value.createdAtEpochMs || nowEpochMs - value.createdAtEpochMs > ttlMs) {
            remove(key)
            return null
        }
        val order = readOrder().apply { remove(key); add(key) }
        preferences.edit().putString(orderKey, org.json.JSONArray(order).toString()).apply()
        return value
    }

    @Synchronized
    override fun put(key: String, value: CachedAiResponse) {
        val json = org.json.JSONObject().apply {
            put("reply", value.reply); put("created_at", value.createdAtEpochMs); put("model", value.model)
        }
        val order = readOrder().apply { remove(key); add(key) }
        val editor = preferences.edit().putString(key, json.toString())
        while (order.size > maxEntries) editor.remove(order.removeAt(0))
        editor.putString(orderKey, org.json.JSONArray(order).toString()).apply()
    }

    @Synchronized
    override fun clear() { preferences.edit().clear().apply() }

    private fun remove(key: String) {
        val order = readOrder().apply { remove(key) }
        preferences.edit().remove(key).putString(orderKey, org.json.JSONArray(order).toString()).apply()
    }

    private fun readOrder(): MutableList<String> {
        val array = runCatching { org.json.JSONArray(preferences.getString(orderKey, "[]")) }.getOrNull()
            ?: return mutableListOf()
        return MutableList(array.length()) { index -> array.optString(index) }.filter(String::isNotBlank).toMutableList()
    }
}
