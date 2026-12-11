package com.vexora.assistant.diagnostics

enum class ReadinessState { READY, ACTION_REQUIRED, OPTIONAL }

data class ReadinessItem(
    val key: String,
    val label: String,
    val state: ReadinessState,
    val detail: String
)

object ReadinessReport {
    fun format(items: List<ReadinessItem>): String {
        if (items.isEmpty()) return "Device readiness: no checks were available."
        val ready = items.count { it.state == ReadinessState.READY }
        val required = items.count { it.state == ReadinessState.ACTION_REQUIRED }
        val optional = items.count { it.state == ReadinessState.OPTIONAL }
        val heading = when {
            required > 0 -> "VEXORA setup needs attention ($required action(s) required)."
            optional > 0 -> "VEXORA is ready; $optional optional improvement(s) available."
            else -> "VEXORA device checks passed."
        }
        return buildString {
            appendLine(heading)
            appendLine("$ready ready • $required action required • $optional optional")
            items.forEach { item ->
                val marker = when (item.state) {
                    ReadinessState.READY -> "READY"
                    ReadinessState.ACTION_REQUIRED -> "ACTION"
                    ReadinessState.OPTIONAL -> "OPTIONAL"
                }
                appendLine("$marker — ${item.label}: ${item.detail}")
            }
        }.trim()
    }
}
