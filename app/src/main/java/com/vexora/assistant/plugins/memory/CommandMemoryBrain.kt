package com.vexora.assistant.plugins.memory

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import com.vexora.assistant.plugins.accessibility.ScreenWorkflowParser
import com.vexora.assistant.plugins.accessibility.ScreenActionSecurityPolicy

data class RecentCommand(val text: String, val timestamp: Long, val category: String = "command")

object VisionObservationMemoryPolicy {
    fun sanitize(note: String): String? {
        val clean = note.trim().take(900)
        return clean.takeIf { it.isNotBlank() && !MemorySafetyFilter.isSensitive(it) }
    }
}

object MemorySafetyFilter {
    fun isSensitive(value: String): Boolean {
        val urduDigits = mapOf('۰' to '0', '۱' to '1', '۲' to '2', '۳' to '3', '۴' to '4', '۵' to '5', '۶' to '6', '۷' to '7', '۸' to '8', '۹' to '9')
        val s = value.map { urduDigits[it] ?: it }.joinToString("").lowercase(Locale.ROOT)
        val patterns = listOf(
            Regex("""\b(password|passcode|pass phrase|secret key|api key)\b"""),
            Regex("""\b(pin|otp|one time password|cvv|cvc)\b"""),
            Regex("""\b(bank details|bank ki details|bank ki maloomat|bank account|account details|account number|bank info|iban|routing number|credit card|debit card|financial details)\b"""),
            Regex("""(پاس\s*ورڈ|پن(?:\s*کوڈ)?|بینک\s*(?:اکاؤنٹ|کی تفصیلات|کی معلومات)|اکاؤنٹ\s*نمبر|کارڈ\s*نمبر|او\s*ٹی\s*پی|خفیہ\s*نمبر)"""),
            Regex("""\b(?:account|acct|bank|card|iban|routing)\D{0,12}\d{6,19}\b"""),
            Regex("""\b\d{12,19}\b"""),
            Regex("""\b\d{4,6}\s*(?:pin|otp)\b"""),
            Regex("""(?:password|passcode|pin|otp)\s*[:=]\s*\S+"""),
            Regex("""(?:mera|meri|mere)\s+(?:pin|password|passcode|otp)\s+(?:hai|is|:|=)?\s*\d{3,12}"""),
            Regex("""(?:my|the)\s+(?:pin|password|passcode|otp)\s+(?:is|:|=)?\s*\d{3,12}"""),
            Regex("""\b(?:pin|passcode|otp)\s+(?:is\s+)?\d{3,12}\b""")
        )
        val sensitiveAction = listOf(
            "call ", "phone ", "dial ", "place call", "send sms", "send message", "send text",
            "sms to ", "message to ", "text to ", "screen read", "read screen", "screen tap",
            "tap screen", "screen type", "type screen", "read screen text", "find on screen",
            "analyze screen", "screen analyze", "camera analyze", "ocr:"
        ).any { it in s }
        return sensitiveAction || patterns.any { it.containsMatchIn(s) }
    }
}

/** Deterministic ranked search over locally persisted short-term notes, preferences and visual observations. */
object OfflineMemorySearch {
    fun search(entries: List<RecentCommand>, query: String, limit: Int = 8): List<RecentCommand> {
        val stopWords: Set<String> = setOf("what", "do", "you", "remember", "about", "my", "me", "tell", "show", "find", "recall", "please", "i", "the", "a", "an", "is", "are", "was", "were", "did", "say", "said", "to", "for", "of", "and", "in", "on", "with", "have", "mujhe", "batao", "kya", "maine", "ko", "ka", "ki", "ke", "yaad")
        val terms: List<String> = query.lowercase(Locale.ROOT)
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { term: String -> term.length > 1 && term !in stopWords }
            .distinct()
        if (terms.isEmpty()) return emptyList()

        val ranked: List<Triple<RecentCommand, Int, Long>> = entries.mapNotNull { entry: RecentCommand ->
            if (MemorySafetyFilter.isSensitive(entry.text)) return@mapNotNull null
            val content: String = entry.text.lowercase(Locale.ROOT)
            val score: Int = terms.fold(0) { total: Int, term: String ->
                val points: Int = when {
                    content == term -> 5
                    content.startsWith(term) -> 4
                    Regex("(^|[^\\p{L}\\p{N}])" + Regex.escape(term) + "([^\\p{L}\\p{N}]|$)").containsMatchIn(content) -> 3
                    content.contains(term) -> 1
                    else -> 0
                }
                total + points
            }
            if (score > 0) Triple(entry, score, entry.timestamp) else null
        }
        return ranked.sortedWith(
            compareByDescending<Triple<RecentCommand, Int, Long>> { item -> item.second }
                .thenByDescending { item -> item.third }
        ).take(limit.coerceIn(1, 50)).map { item -> item.first }
    }
}

/** Short-term offline index; bounded storage and sensitive-action filtering are preserved. */
internal object MemoryAccountScope {
    fun storageKey(userId: String?): String = "recent_commands_${userId?.takeIf { it.isNotBlank() } ?: "guest"}"
}

class ShortTermMemory(context: Context, private val maxEntries: Int = 100) {
    private val prefs = context.applicationContext.getSharedPreferences("vexora_short_term_memory", Context.MODE_PRIVATE)
    private fun storageKey(userId: String?) = MemoryAccountScope.storageKey(userId)
    @Synchronized fun record(text: String, timestamp: Long = System.currentTimeMillis(), category: String = "command", userId: String? = null) {
        val clean = text.trim()
        if (clean.isBlank() || clean.length > 2000 || MemorySafetyFilter.isSensitive(clean)) return
        val items = read(userId).toMutableList()
        items.add(RecentCommand(clean, timestamp, category.take(24)))
        val json = JSONArray()
        items.takeLast(maxEntries.coerceAtLeast(1)).forEach {
            json.put(JSONObject().put("text", it.text).put("timestamp", it.timestamp).put("category", it.category))
        }
        prefs.edit().putString(storageKey(userId), json.toString()).apply()
    }
    @Synchronized fun recent(limit: Int = 10, userId: String? = null): List<RecentCommand> = read(userId).takeLast(limit.coerceIn(0, maxEntries.coerceAtLeast(1))).asReversed()
    @Synchronized fun search(query: String, limit: Int = 8, userId: String? = null): List<RecentCommand> = OfflineMemorySearch.search(read(userId), query, limit)
    @Synchronized fun clear(userId: String? = null) { prefs.edit().remove(storageKey(userId)).apply() }
    private fun read(userId: String?): List<RecentCommand> = runCatching {
        val json = JSONArray(prefs.getString(storageKey(userId), "[]") ?: "[]")
        (0 until json.length()).map { i -> json.getJSONObject(i).let {
            RecentCommand(it.getString("text"), it.getLong("timestamp"), it.optString("category", "command"))
        } }
    }.getOrDefault(emptyList())
}

class CommandMemoryBrain(context: Context, private val longTerm: MemoryPlugin? = null) {
    val shortTerm = ShortTermMemory(context)
    fun recordCommand(text: String, userId: String? = null) {
        val clean = text.trim().lowercase(Locale.ROOT)
        if (listOf("read screen", "read screen text", "screen read", "find on screen", "analyze screen", "screen analyze", "camera analyze", "what does this say").any { clean.startsWith(it) }) return
        shortTerm.record(text, category = "command", userId = userId)
    }
    fun recordPreference(text: String, userId: String? = null) = shortTerm.record(text, category = "preference", userId = userId)
    fun recordWorkflow(text: String, userId: String? = null): Boolean {
        val clean = text.trim().take(1200)
        val steps = ScreenWorkflowParser.parse(clean) ?: return false
        if (MemorySafetyFilter.isSensitive(clean) || ScreenActionSecurityPolicy.requiresAuthentication(steps)) return false
        shortTerm.record("Screen workflow routine: $clean", category = "workflow", userId = userId)
        return true
    }
    fun latestWorkflow(userId: String? = null): String? = shortTerm.recent(100, userId)
        .firstOrNull { it.category == "workflow" }
        ?.text?.removePrefix("Screen workflow routine: ")
    fun rememberLocally(note: String, userId: String? = null): Boolean {
        val clean = note.trim()
        if (clean.isBlank() || clean.length > 2000 || MemorySafetyFilter.isSensitive(clean)) return false
        shortTerm.record(clean, category = "explicit", userId = userId)
        return true
    }
    fun recordMood(mood: String, userId: String? = null) = shortTerm.record("Mood: $mood", category = "mood", userId = userId)
    fun recordVisionObservation(note: String, userId: String? = null) {
        val clean = VisionObservationMemoryPolicy.sanitize(note) ?: return
        shortTerm.record("Visual observation: $clean", category = "visual", userId = userId)
    }
    fun recentVisionContext(limit: Int = 5, userId: String? = null): List<String> = shortTerm.recent(100, userId)
        .filter { it.category == "visual" || it.text.startsWith("Visual observation:", ignoreCase = true) }
        .take(limit.coerceIn(1, 10)).map { "[${it.timestamp}] ${it.text}" }
    fun recallLocal(query: String, limit: Int = 8, userId: String? = null): List<String> {
        val matches = shortTerm.search(query, limit, userId)
        val recallAll = listOf("what do you remember", "remember about me", "show my memory", "meri memory", "mujhe kya yaad", "yaad hai").any { query.contains(it, true) }
        val selected = if (matches.isEmpty() && recallAll) shortTerm.recent(limit, userId).filterNot { MemorySafetyFilter.isSensitive(it.text) } else matches
        return selected.map { "[${it.timestamp}; ${it.category}] ${it.text}" }
    }
    fun recentContext(query: String, limit: Int = 5, userId: String? = null): List<String> = shortTerm.search(query, limit, userId)
        .filterNot { MemorySafetyFilter.isSensitive(it.text) }
        .map { "[${it.timestamp}; ${it.category}] ${it.text}" }
    suspend fun rememberExplicitly(session: com.vexora.assistant.AuthSession, note: String): Boolean =
        longTerm?.remember(session, note, "explicit") ?: false
    suspend fun recallOffline(session: com.vexora.assistant.AuthSession?, query: String, limit: Int = 8): List<String> {
        val roomMatches = if (session != null) runCatching { longTerm?.relevantContext(session, query).orEmpty() }.getOrDefault(emptyList()) else emptyList()
        return (roomMatches + recallLocal(query, limit, session?.userId)).distinct().take(limit.coerceIn(1, 20))
    }
    suspend fun recall(session: com.vexora.assistant.AuthSession, query: String): List<String> =
        (longTerm?.relevantContext(session, query).orEmpty() + recallLocal(query, userId = session.userId)).distinct().take(12)
}
