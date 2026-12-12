package com.vexora.assistant.plugins.accessibility

import java.util.concurrent.atomic.AtomicBoolean

enum class ScreenStepKind { OPEN_APP, FOCUS, ENTER_TEXT, SCROLL_TO, CLICK, WAIT, BACK, SEND, SUBMIT, FINANCIAL, DESTRUCTIVE, DIRECT_CALL, SMS, PROTECTED_SETTINGS }
data class ScreenWorkflowStep(val kind: ScreenStepKind, val target: String = "", val value: String = "", val waitMillis: Long = 250L)
data class ScreenStepStatus(val index: Int, val step: ScreenWorkflowStep, val state: State, val message: String) {
    enum class State { RUNNING, SUCCEEDED, FAILED, CANCELLED, NEEDS_AUTH }
}
data class ScreenWorkflowResult(val statuses: List<ScreenStepStatus>, val completed: Boolean, val cancelled: Boolean)
fun interface ScreenStepRunner { fun run(step: ScreenWorkflowStep): Result<Unit> }

object ScreenActionSecurityPolicy {
    private val protected = setOf(ScreenStepKind.SEND, ScreenStepKind.SUBMIT, ScreenStepKind.FINANCIAL, ScreenStepKind.DESTRUCTIVE, ScreenStepKind.DIRECT_CALL, ScreenStepKind.SMS, ScreenStepKind.PROTECTED_SETTINGS)
    fun requiresAuthentication(step: ScreenWorkflowStep): Boolean {
        if (step.kind in protected) return true
        val target = step.target.lowercase()
        val sensitiveTargets = listOf("send", "submit", "post", "publish", "share", "comment", "pay", "payment", "transfer", "delete", "remove", "erase", "call", "dial", "sms", "message", "password", "security", "settings")
        val sensitiveInput = listOf("password", "passcode", "pin", "otp", "cvv", "bank", "account number").any { it in step.value.lowercase() }
        return (step.kind == ScreenStepKind.CLICK && sensitiveTargets.any { it in target }) ||
            (step.kind == ScreenStepKind.OPEN_APP && listOf("bank", "wallet", "payment", "settings").any { it in target }) ||
            (step.kind == ScreenStepKind.ENTER_TEXT && sensitiveInput)
    }
    fun requiresAuthentication(steps: List<ScreenWorkflowStep>) = steps.any(::requiresAuthentication)
}

class ScreenWorkflowEngine(
    private val runner: ScreenStepRunner, private val maxSteps: Int = 20,
    private val maxWaitMillis: Long = 5_000L, private val retryCount: Int = 2,
    private val sleeper: (Long) -> Unit = Thread::sleep
) {
    private val cancelled = AtomicBoolean(false)
    fun cancel() { cancelled.set(true) }
    fun execute(steps: List<ScreenWorkflowStep>, authenticated: Boolean = false, onStatus: (ScreenStepStatus) -> Unit = {}): ScreenWorkflowResult {
        if (steps.isEmpty() || steps.size > maxSteps) {
            val invalid = ScreenStepStatus(0, ScreenWorkflowStep(ScreenStepKind.WAIT), ScreenStepStatus.State.FAILED, "Workflow empty hai ya $maxSteps steps se zyada hai.")
            onStatus(invalid); return ScreenWorkflowResult(listOf(invalid), false, false)
        }
        val statuses = mutableListOf<ScreenStepStatus>()
        steps.forEachIndexed { index, step ->
            if (cancelled.get() || Thread.currentThread().isInterrupted) {
                val status = ScreenStepStatus(index + 1, step, ScreenStepStatus.State.CANCELLED, "Automation user ne stop kar di.")
                statuses += status; onStatus(status); return ScreenWorkflowResult(statuses, false, true)
            }
            if (ScreenActionSecurityPolicy.requiresAuthentication(step) && !authenticated) {
                val status = ScreenStepStatus(index + 1, step, ScreenStepStatus.State.NEEDS_AUTH, "Is action se pehle biometric/PIN verification zaroori hai.")
                statuses += status; onStatus(status); return ScreenWorkflowResult(statuses, false, false)
            }
            onStatus(ScreenStepStatus(index + 1, step, ScreenStepStatus.State.RUNNING, "Step ${index + 1} shuru ho raha hai."))
            var attempt = 0
            var result: Result<Unit>
            do {
                result = if (step.kind == ScreenStepKind.WAIT) {
                    if (waitInterruptibly(step.waitMillis.coerceIn(0L, maxWaitMillis))) Result.success(Unit)
                    else Result.failure(InterruptedException("Workflow wait cancelled."))
                } else {
                    runCatching { runner.run(step).getOrThrow() }
                }
                if (result.isSuccess || attempt >= retryCount || cancelled.get() || Thread.currentThread().isInterrupted) break
                attempt++
                if (!waitInterruptibly(step.waitMillis.coerceIn(0L, maxWaitMillis))) break
            } while (true)
            if (cancelled.get() || Thread.currentThread().isInterrupted) {
                val status = ScreenStepStatus(index + 1, step, ScreenStepStatus.State.CANCELLED, "Automation user ne stop kar di.")
                statuses += status; onStatus(status); return ScreenWorkflowResult(statuses, false, true)
            }
            val status = if (result.isSuccess) ScreenStepStatus(index + 1, step, ScreenStepStatus.State.SUCCEEDED, "Step ${index + 1} complete.")
                else ScreenStepStatus(index + 1, step, ScreenStepStatus.State.FAILED, result.exceptionOrNull()?.message ?: "Step ${index + 1} fail ho gaya.")
            statuses += status; onStatus(status)
            if (status.state == ScreenStepStatus.State.FAILED) return ScreenWorkflowResult(statuses, false, false)
        }
        return ScreenWorkflowResult(statuses, true, false)
    }
    private fun waitInterruptibly(duration: Long): Boolean {
        var remaining = duration.coerceIn(0L, maxWaitMillis)
        while (remaining > 0L && !cancelled.get() && !Thread.currentThread().isInterrupted) {
            val slice = minOf(remaining, 100L)
            try { sleeper(slice) } catch (_: InterruptedException) { Thread.currentThread().interrupt(); return false }
            remaining -= slice
        }
        return !cancelled.get() && !Thread.currentThread().isInterrupted
    }
}

object ScreenWorkflowParser {
    private val separators = Regex("(?i)\\s+(?:and then|then|phir|uske baad)\\s+")
    fun parse(raw: String): List<ScreenWorkflowStep>? {
        val parts = raw.trim().split(separators).filter { it.isNotBlank() }
        if (parts.size < 2 || parts.size > 20) return null
        return parts.map { part ->
            val input = part.trim()
            when {
                Regex("(?i)^open\\s+(.+)$").matches(input) -> ScreenWorkflowStep(ScreenStepKind.OPEN_APP, target = input.replaceFirst(Regex("(?i)^open\\s+"), "").trim())
                Regex("(?i)^(?:focus|select)\\s+(.+)$").matches(input) -> ScreenWorkflowStep(ScreenStepKind.FOCUS, target = input.replaceFirst(Regex("(?i)^(?:focus|select)\\s+"), "").trim())
                Regex("(?i)^(?:type|enter text|write)\\s+(.+)$").matches(input) -> ScreenWorkflowStep(ScreenStepKind.ENTER_TEXT, value = input.replaceFirst(Regex("(?i)^(?:type|enter text|write)\\s+"), ""))
                Regex("(?i)^scroll(?:\\s+to)?\\s+(?:find\\s+)?(.+)$").matches(input) -> ScreenWorkflowStep(ScreenStepKind.SCROLL_TO, target = input.replaceFirst(Regex("(?i)^scroll(?:\\s+to)?\\s+(?:find\\s+)?"), "").trim())
                Regex("(?i)^(?:tap|click)\\s+(.+)$").matches(input) -> ScreenWorkflowStep(ScreenStepKind.CLICK, target = input.replaceFirst(Regex("(?i)^(?:tap|click)\\s+"), "").trim())
                input.equals("go back", true) || input.equals("back", true) -> ScreenWorkflowStep(ScreenStepKind.BACK)
                Regex("(?i)^wait(?:\\s+(\\d+))?$").matches(input) -> ScreenWorkflowStep(ScreenStepKind.WAIT, waitMillis = Regex("\\d+").find(input)?.value?.toLongOrNull()?.coerceIn(0L, 5_000L) ?: 250L)
                else -> return null
            }
        }.takeIf { list -> list.all { it.target.isNotBlank() || it.value.isNotBlank() || it.kind == ScreenStepKind.BACK || it.kind == ScreenStepKind.WAIT } }
    }
}


/** Process-wide cancellation hook shared by command, voice and UI entry points. */
object ScreenWorkflowControl {
    @Volatile private var active: ScreenWorkflowEngine? = null
    @Synchronized fun attach(engine: ScreenWorkflowEngine) { active = engine }
    @Synchronized fun detach(engine: ScreenWorkflowEngine) { if (active === engine) active = null }
    fun cancelCurrent(): Boolean {
        val engine = active ?: return false
        engine.cancel()
        return true
    }
}
