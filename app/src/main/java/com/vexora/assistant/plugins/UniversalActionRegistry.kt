package com.vexora.assistant.plugins

data class ActionRequest(val actionId: String, val parameters: Map<String, String> = emptyMap())
sealed interface ActionOutcome {
    data class Success(val message: String) : ActionOutcome
    data class Failure(val message: String, val stopSequence: Boolean = true) : ActionOutcome
}
fun interface ActionHandler { fun execute(parameters: Map<String, String>): ActionOutcome }

/** Central, ordered dispatcher for deterministic local actions and multi-step commands. */
class UniversalActionRegistry {
    private val handlers = LinkedHashMap<String, ActionHandler>()
    @Synchronized fun register(actionId: String, handler: ActionHandler) {
        require(actionId.isNotBlank())
        check(!handlers.containsKey(actionId)) { "Action already registered: $actionId" }
        handlers[actionId] = handler
    }
    @Synchronized fun unregister(actionId: String): Boolean = handlers.remove(actionId) != null
    @Synchronized fun contains(actionId: String): Boolean = handlers.containsKey(actionId)
    fun executeCommand(request: ActionRequest): ActionOutcome {
        val handler = synchronized(this) { handlers[request.actionId] }
            ?: return ActionOutcome.Failure("Action registered nahi: ${request.actionId}")
        return try { handler.execute(request.parameters) }
        catch (error: Exception) { ActionOutcome.Failure(error.message ?: "Action execute nahi ho saka.") }
    }
    fun executeSequence(requests: List<ActionRequest>): List<ActionOutcome> {
        if (requests.isEmpty()) return emptyList()
        val results = mutableListOf<ActionOutcome>()
        for (request in requests) {
            val result = executeCommand(request)
            results += result
            if (result is ActionOutcome.Failure && result.stopSequence) break
        }
        return results
    }
}
