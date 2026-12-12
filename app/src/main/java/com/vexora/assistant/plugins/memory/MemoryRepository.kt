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

class MemorySyncHttpException(val statusCode: Int) : IllegalStateException("Memory sync fail hua. ($statusCode)")

data class MemoryItem(
    val id: String,
    val content: String,
    val category: String,
    val createdAt: Long,
    val updatedAt: Long
)

internal object MemoryDateRangeResolver {
    fun resolve(
        query: String,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault()
    ): Pair<Long, Long>? {
        val q = query.lowercase(Locale.ROOT)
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
        val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
        return start to date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    }
}

internal object MemorySyncMerge {
    fun resolve(local: MemoryEntity?, remote: MemoryEntity): MemoryEntity {
        if (local == null) return remote.copy(synced = true)
        if (remote.updatedAt > local.updatedAt) return remote.copy(synced = true)
        if (local.updatedAt > remote.updatedAt) return local

        val sameVersion = local.content == remote.content && local.deletedAt == remote.deletedAt
        if (sameVersion) return remote.copy(synced = true)
        if (local.deletedAt != null && remote.deletedAt == null) return local
        if (remote.deletedAt != null && local.deletedAt == null) return remote.copy(synced = true)
        return local
    }
}

class MemoryRepository(private val dao: MemoryDao) {
    fun isSensitive(text: String): Boolean = MemorySafetyFilter.isSensitive(text)


    suspend fun save(session: AuthSession, text: String, category: String = "conversation", syncRemote: Boolean = true): Boolean {
        val clean = text.trim()
        if (clean.isBlank() || clean.length > 8000 || isSensitive(clean)) return false
        val now = System.currentTimeMillis()
        dao.upsert(MemoryEntity(UUID.randomUUID().toString(), session.userId, clean, category, now, now))
        if (syncRemote) runCatching { sync(session) }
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
        return all.asSequence().filterNot { isSensitive(it.content) }.filter { item ->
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
        pending.chunked(100).forEach { batch ->
            val payload = JSONArray()
            batch.forEach { entry ->
                payload.put(JSONObject()
                    .put("id", entry.id).put("user_id", entry.userId).put("content", entry.content)
                    .put("category", entry.category)
                    .put("created_at", Instant.ofEpochMilli(entry.createdAt).toString())
                    .put("updated_at", Instant.ofEpochMilli(entry.updatedAt).toString())
                    .put("deleted_at", entry.deletedAt?.let { Instant.ofEpochMilli(it).toString() }))
            }
            request("/rest/v1/memory_entries?on_conflict=id", payload, session, "POST", "resolution=merge-duplicates,return=minimal")
            batch.forEach { entry -> dao.markSynced(entry.id, session.userId, entry.updatedAt) }
        }

        // Pull every page. A fixed first-page limit silently loses older memories on large accounts.
        var offset = 0
        val pageSize = 500
        while (true) {
            val remote = request(
                "/rest/v1/memory_entries?select=id,user_id,content,category,created_at,updated_at,deleted_at&order=updated_at.asc,id.asc&limit=$pageSize&offset=$offset",
                null, session, "GET"
            )
            val remoteEntries = (0 until remote.length()).mapNotNull { index ->
                val row = remote.getJSONObject(index)
                if (row.optString("user_id") != session.userId) return@mapNotNull null
                MemoryEntity(
                    id = row.getString("id"),
                    userId = session.userId,
                    content = row.getString("content"),
                    category = row.optString("category", "conversation"),
                    createdAt = Instant.parse(row.getString("created_at")).toEpochMilli(),
                    updatedAt = Instant.parse(row.getString("updated_at")).toEpochMilli(),
                    deletedAt = row.optString("deleted_at").takeIf { it.isNotBlank() && it != "null" }
                        ?.let { Instant.parse(it).toEpochMilli() },
                    synced = true
                )
            }
            remoteEntries.forEach { remoteEntry ->
                val local = dao.find(remoteEntry.id, session.userId)
                val resolved = MemorySyncMerge.resolve(local, remoteEntry)
                if (resolved != local) dao.upsert(resolved)
            }
            if (remote.length() < pageSize) break
            offset += pageSize
        }
    }

    private fun resolveDateRange(query: String): Pair<Long, Long>? =
        MemoryDateRangeResolver.resolve(query)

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
                throw MemorySyncHttpException(code)
            }
            return if (response.isBlank()) JSONArray() else JSONArray(response)
        } catch (e: java.net.UnknownHostException) {
            throw IllegalStateException("Internet band hai. Memory phone mein save hai; sync baad mein hoga.")
        } finally { c.disconnect() }
    }
}
