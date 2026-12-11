package com.vexora.assistant.plugins.memory

import com.vexora.assistant.AuthSession
import com.vexora.assistant.SupabaseConfig
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

data class MemoryItem(
    val id: String,
    val content: String,
    val category: String,
    val createdAt: Long,
    val updatedAt: Long
)

class MemoryRepository(private val dao: MemoryDao) {
    fun isSensitive(text: String): Boolean {
        val urduDigits = mapOf('۰' to '0', '۱' to '1', '۲' to '2', '۳' to '3', '۴' to '4', '۵' to '5', '۶' to '6', '۷' to '7', '۸' to '8', '۹' to '9')
        val s = text.map { urduDigits[it] ?: it }.joinToString("").lowercase(Locale.ROOT)
        val patterns = listOf(
            Regex("""\b(password|passcode|pass phrase|secret key|api key)\b"""),
            Regex("""\b(pin|otp|one time password|cvv|cvc)\b"""),
            Regex("""\b(bank details|bank ki details|bank ki maloomat|bank account|account details|account number|bank info|iban|routing number|credit card|debit card|financial details)\b"""),
            Regex("""(پاس\s*ورڈ|پن(?:\s*کوڈ)?|بینک\s*(?:اکاؤنٹ|کی تفصیلات|کی معلومات)|اکاؤنٹ\s*نمبر|کارڈ\s*نمبر|او\s*ٹی\s*پی|خفیہ\s*نمبر)"""),
            Regex("""\b(?:account|acct|bank|card|iban|routing)\D{0,12}\d{6,19}\b"""),
            Regex("""\b\d{12,19}\b"""),
            Regex("""\b\d{4,6}\s*(?:pin|otp)\b"""),
            Regex("""(?:password|passcode|pin|otp)\s*[:=]\s*\S+""")
        )
        return patterns.any { it.containsMatchIn(s) }
    }

    suspend fun save(session: AuthSession, text: String, category: String = "conversation"): Boolean {
        val clean = text.trim()
        if (clean.isBlank() || clean.length > 8000 || isSensitive(clean)) return false
        val now = System.currentTimeMillis()
        dao.upsert(MemoryEntity(UUID.randomUUID().toString(), session.userId, clean, category, now, now))
        runCatching { sync(session) }
        return true
    }

    suspend fun list(session: AuthSession): List<MemoryItem> =
        dao.all(session.userId).map { it.toItem() }

    suspend fun search(session: AuthSession, query: String, limit: Int = 8): List<MemoryItem> {
        val all = dao.all(session.userId)
        val dateRange = resolveDateRange(query)
        val terms = query.lowercase(Locale.ROOT)
            .replace(Regex("""\b(maine|kal|kya|kaha|tha|thi|the|pichle|last|juma|jumma|friday|yesterday|today|aaj|batao|baat|tell|said|yaad|memory|search|mein|ko|ke|baare|bare|what|did|i|say|on|about|is|the)\b"""), " ")
            .replace(Regex("""(پچھلے|گزشتہ|جمعہ|جمعے|بتاؤ|بتائیں|میں نے|کیا|کہا|تھا|تھی|آج|کل|کی بات)"""), " ")
            .replace(Regex("""\b\d{4}-\d{2}-\d{2}\b"""), " ")
            .split(Regex("""\s+""")).filter { it.length > 2 }.distinct()
        val expandedTerms = terms.flatMap { term ->
            when (term) {
                "name" -> listOf("name", "naam")
                "job", "work", "profession" -> listOf("job", "work", "profession", "kaam")
                "like", "prefer", "preference" -> listOf("like", "prefer", "preference", "pasand")
                else -> listOf(term)
            }
        }
        // If a query contains no searchable words and no recognized date, do not
        // fall back to the newest entries: that would send unrelated memories to Gemini.
        if (expandedTerms.isEmpty() && dateRange == null) return emptyList()
        return all.asSequence().filter { item ->
            val dateOk = dateRange == null || (item.createdAt >= dateRange.first && item.createdAt < dateRange.second)
            val text = item.content.lowercase(Locale.ROOT)
            val wordsOk = expandedTerms.isEmpty() || expandedTerms.any { text.contains(it) }
            dateOk && wordsOk
        }.sortedByDescending { it.createdAt }.take(limit).map { it.toItem() }.toList()
    }

    suspend fun edit(session: AuthSession, id: String, content: String, syncRemote: Boolean = true): Boolean {
        val clean = content.trim()
        if (clean.isBlank() || clean.length > 8000 || isSensitive(clean)) return false
        val old = dao.find(id, session.userId) ?: return false
        dao.upsert(old.copy(content = clean, updatedAt = System.currentTimeMillis(), synced = false))
        if (syncRemote) runCatching { sync(session) }
        return true
    }

    suspend fun delete(session: AuthSession, id: String, syncRemote: Boolean = true) {
        val old = dao.find(id, session.userId) ?: return
        dao.upsert(old.copy(deletedAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis(), synced = false))
        if (syncRemote) runCatching { sync(session) }
    }

    suspend fun deleteAll(session: AuthSession, syncRemote: Boolean = true) {
        dao.all(session.userId).forEach { old ->
            val now = System.currentTimeMillis()
            dao.upsert(old.copy(deletedAt = now, updatedAt = now, synced = false))
        }
        if (syncRemote) runCatching { sync(session) }
    }

    suspend fun relevantContext(session: AuthSession, question: String): List<String> =
        search(session, question, 6).filterNot { it.content.trim().equals(question.trim(), ignoreCase = true) }.map { item ->
            val date = Instant.ofEpochMilli(item.createdAt).atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
            "[$date; ${item.category}] ${item.content}"
        }

    suspend fun sync(session: AuthSession) {
        val pending = dao.pending(session.userId)
        if (pending.isNotEmpty()) {
            val payload = JSONArray()
            pending.forEach { e ->
                payload.put(JSONObject()
                    .put("id", e.id).put("user_id", e.userId).put("content", e.content)
                    .put("category", e.category)
                    .put("created_at", Instant.ofEpochMilli(e.createdAt).toString())
                    .put("updated_at", Instant.ofEpochMilli(e.updatedAt).toString())
                    .put("deleted_at", e.deletedAt?.let { Instant.ofEpochMilli(it).toString() }))
            }
            request("/rest/v1/memory_entries?on_conflict=id", payload, session, "POST", "resolution=merge-duplicates,return=minimal")
            dao.markSynced(pending.map { it.id })
        }
        val remote = request(
            "/rest/v1/memory_entries?select=id,user_id,content,category,created_at,updated_at,deleted_at&order=updated_at.desc&limit=500",
            null, session, "GET"
        )
        val merged = (0 until remote.length()).map { i ->
            val o = remote.getJSONObject(i)
            MemoryEntity(
                id = o.getString("id"), userId = o.getString("user_id"),
                content = o.getString("content"), category = o.optString("category", "conversation"),
                createdAt = Instant.parse(o.getString("created_at")).toEpochMilli(),
                updatedAt = Instant.parse(o.getString("updated_at")).toEpochMilli(),
                deletedAt = o.optString("deleted_at").takeIf { it.isNotBlank() && it != "null" }?.let { Instant.parse(it).toEpochMilli() },
                synced = true
            )
        }
        if (merged.isNotEmpty()) dao.upsertAll(merged)
    }

    private fun resolveDateRange(query: String): Pair<Long, Long>? {
        val q = query.lowercase(Locale.ROOT)
        val today = LocalDate.now()
        val explicitDate = Regex("""\b(\d{4}-\d{2}-\d{2})\b""").find(q)?.groupValues?.get(1)
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val date = explicitDate ?: when {
            q.contains("yesterday") || q.contains("kal") || q.contains("کل") -> today.minusDays(1)
            q.contains("pichle juma") || q.contains("pichle jumma") || q.contains("last friday") || q.contains("pichlay jummay") || q.contains("پچھلے جمعہ") || q.contains("پچھلے جمعے") || q.contains("گزشتہ جمعہ") -> {
                val daysBack = ((today.dayOfWeek.value - DayOfWeek.FRIDAY.value + 7) % 7).let { if (it == 0) 7 else it }
                today.minusDays(daysBack.toLong())
            }
            q.contains("today") || q.contains("aaj") || q.contains("آج") -> today
            else -> null
        } ?: return null
        val start = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return start to date.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    private fun MemoryEntity.toItem() = MemoryItem(id, content, category, createdAt, updatedAt)

    private fun request(path: String, body: JSONArray?, session: AuthSession, method: String, prefer: String? = null): JSONArray {
        val c = (URL(SupabaseConfig.URL.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 12000
            readTimeout = 25000
            setRequestProperty("apikey", SupabaseConfig.PUBLISHABLE_KEY)
            setRequestProperty("Authorization", "Bearer ${session.accessToken}")
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            if (prefer != null) setRequestProperty("Prefer", prefer)
        }
        try {
            if (body != null) c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                if (code == 401) throw IllegalStateException("Memory sync ke liye dobara login karein.")
                if (code == 403) throw IllegalStateException("Memory cloud access deny hua.")
                throw IllegalStateException("Memory sync fail hua. ($code)")
            }
            return if (response.isBlank()) JSONArray() else JSONArray(response)
        } catch (e: java.net.UnknownHostException) {
            throw IllegalStateException("Internet band hai. Memory phone mein save hai; sync baad mein hoga.")
        } finally { c.disconnect() }
    }
}
