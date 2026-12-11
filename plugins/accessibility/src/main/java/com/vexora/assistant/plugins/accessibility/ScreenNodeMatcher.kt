package com.vexora.assistant.plugins.accessibility

data class ScreenNodeDescriptor(
    val text: String? = null, val contentDescription: String? = null,
    val viewId: String? = null, val role: String? = null,
    val clickable: Boolean = false, val editable: Boolean = false,
    val visible: Boolean = true, val depth: Int = 0
)
data class ScreenNodeQuery(
    val text: String? = null, val contentDescription: String? = null,
    val viewId: String? = null, val role: String? = null,
    val clickable: Boolean? = null, val editable: Boolean? = null
) {
    fun isValid() = listOf(text, contentDescription, viewId, role).any { !it.isNullOrBlank() }
}
object ScreenNodeMatcher {
    fun score(node: ScreenNodeDescriptor, query: ScreenNodeQuery): Int {
        if (!node.visible || !query.isValid()) return 0
        if (query.clickable != null && node.clickable != query.clickable) return 0
        if (query.editable != null && node.editable != query.editable) return 0
        val clickableBonus = if (query.clickable == true && node.clickable) 8 else 0
        val editableBonus = if (query.editable == true && node.editable) 8 else 0
        val score = match(node.text, query.text, 100, 65) +
            match(node.contentDescription, query.contentDescription, 95, 60) +
            matchViewId(node.viewId, query.viewId) +
            match(node.role, query.role, 35, 20) +
            clickableBonus + editableBonus
        return (score - node.depth.coerceAtMost(20)).coerceAtLeast(0)
    }
    fun bestMatch(nodes: List<ScreenNodeDescriptor>, query: ScreenNodeQuery): Int? =
        nodes.indices.mapNotNull { index -> score(nodes[index], query).takeIf { it > 0 }?.let { index to it } }
            .maxWithOrNull(compareBy<Pair<Int, Int>> { it.second }.thenBy { -nodes[it.first].depth })?.first
    private fun match(actual: String?, expected: String?, exact: Int, partial: Int): Int {
        if (actual.isNullOrBlank() || expected.isNullOrBlank()) return 0
        val a = actual.trim().lowercase(); val e = expected.trim().lowercase()
        return when { a == e -> exact; a.contains(e) -> partial; else -> 0 }
    }
    private fun matchViewId(actual: String?, expected: String?): Int {
        if (actual.isNullOrBlank() || expected.isNullOrBlank()) return 0
        val a = actual.lowercase(); val e = expected.lowercase()
        return when { a == e -> 110; a.endsWith("/$e") || a.endsWith(":id/$e") -> 90; a.contains(e) -> 45; else -> 0 }
    }
}
