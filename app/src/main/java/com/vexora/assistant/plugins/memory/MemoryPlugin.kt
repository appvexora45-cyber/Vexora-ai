package com.vexora.assistant.plugins.memory

import android.content.Context
import com.vexora.assistant.AuthSession

/** App-level memory service. It will become a standalone phone plugin in a later step. */
class MemoryPlugin(context: Context) {
    private val repository = MemoryRepository(MemoryDatabase.get(context).memoryDao())

    suspend fun remember(session: AuthSession, text: String, category: String = "explicit", syncRemote: Boolean = true): Boolean =
        repository.save(session, text, category, syncRemote)

    suspend fun captureConversation(session: AuthSession, text: String, isUserMessage: Boolean = true, syncRemote: Boolean = true) {
        val category = if (isUserMessage && isImportantFact(text)) "profile" else "conversation"
        repository.save(session, text, category, syncRemote)
    }

    suspend fun search(session: AuthSession, query: String) = repository.search(session, query)
    suspend fun list(session: AuthSession) = repository.list(session)
    suspend fun edit(session: AuthSession, id: String, content: String, syncRemote: Boolean = true) = repository.edit(session, id, content, syncRemote)
    suspend fun delete(session: AuthSession, id: String, syncRemote: Boolean = true) = repository.delete(session, id, syncRemote)
    suspend fun deleteAll(session: AuthSession, syncRemote: Boolean = true) = repository.deleteAll(session, syncRemote)
    suspend fun relevantContext(session: AuthSession, query: String) = repository.relevantContext(session, query)
    suspend fun sync(session: AuthSession) = repository.sync(session)

    private fun isImportantFact(text: String): Boolean {
        val s = text.lowercase()
        return listOf(
            "mera naam", "my name", "my job", "my work", "i am ", "i'm ",
            "mujhe pasand", "i like", "i prefer", "mera kaam", "i work",
            "main kaam", "pasand hai", "i study", "my profession", "میرا نام",
            "مجھے پسند", "میرا کام", "میری نوکری", "میرا پیشہ",
            "میں کام کرتا", "میں کام کرتی"
        ).any { s.contains(it) } || Regex("""\bmain\s+.+\s+hoon\b""").containsMatchIn(s)
    }
}
