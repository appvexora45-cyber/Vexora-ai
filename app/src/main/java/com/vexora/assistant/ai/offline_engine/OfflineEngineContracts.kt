package com.vexora.assistant.ai.offline_engine

/** Stable seam between intent resolution and Android-specific feature modules. */
interface OfflineActionExecutor {
    suspend fun execute(actionId: String, originalCommand: String): OfflineActionResult
}

sealed interface OfflineActionResult {
    data class Completed(val spokenReply: String) : OfflineActionResult
    data class NeedsPermission(val permission: String, val explanation: String) : OfflineActionResult
    data class Unsupported(val reason: String) : OfflineActionResult
    data class Failed(val reason: String) : OfflineActionResult
}

/** Local speech engines can implement this without coupling the command parser to Android APIs. */
interface OfflineSpeechRecognizer {
    suspend fun recognizeOnce(): String?
}

/** Wake-word implementation forwards the captured utterance into the same offline parser. */
fun interface OfflineWakeWordListener {
    fun onCommandRecognized(command: String)
}

interface OfflineKnowledgeVault {
    suspend fun search(query: String, limit: Int = 5): List<OfflineVaultHit>
    suspend fun save(title: String, text: String): String
}

data class OfflineVaultHit(val title: String, val excerpt: String, val localUri: String? = null)

interface OfflineMacroStore {
    suspend fun find(name: String): OfflineMacro?
    suspend fun save(macro: OfflineMacro)
}

data class OfflineMacro(val name: String, val actionIds: List<String>)
