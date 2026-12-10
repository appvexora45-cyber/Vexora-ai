package com.vexora.assistant.plugins.accessibility

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.ArrayDeque

/** Opt-in, on-demand screen access. No passive screen text is persisted. */
class VexoraAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile var current: VexoraAccessibilityService? = null
            private set
        private const val MAX_DEPTH = 20
        private const val MAX_NODES = 500
        private const val MAX_TEXT_ITEMS = 120
    }

    override fun onServiceConnected() { super.onServiceConnected(); current = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) { /* Explicit user commands only. */ }
    override fun onInterrupt() {}
    override fun onDestroy() { if (current === this) current = null; super.onDestroy() }

    fun readVisibleText(): String {
        val root = rootInActiveWindow ?: return ""
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        val output = linkedSetOf<String>()
        queue.add(root to 0)
        var visited = 0
        try {
            while (queue.isNotEmpty() && visited < MAX_NODES && output.size < MAX_TEXT_ITEMS) {
                val (node, depth) = queue.removeFirst()
                visited++
                try {
                    if (node.isVisibleToUser) {
                        node.text?.toString()?.trim()?.takeIf { it.isNotBlank() }?.let(output::add)
                        node.contentDescription?.toString()?.trim()?.takeIf { it.isNotBlank() }?.let(output::add)
                    }
                    if (depth < MAX_DEPTH) {
                        for (index in 0 until node.childCount) {
                            val child = runCatching { node.getChild(index) }.getOrNull() ?: continue
                            queue.add(child to depth + 1)
                        }
                    }
                } finally { node.recycle() }
            }
        } finally { while (queue.isNotEmpty()) queue.removeFirst().first.recycle() }
        return output.take(MAX_TEXT_ITEMS).joinToString("\n")
    }

    fun tapText(target: String): Boolean = tapTarget(ScreenNodeQuery(text = target, clickable = true))

    fun tapTarget(query: ScreenNodeQuery): Boolean {
        if (!query.isValid()) return false
        var candidate = resolveNode(query) ?: return false
        repeat(8) {
            val parent = try {
                if (candidate.isClickable && candidate.isEnabled) {
                    return try { candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK) } finally { candidate.recycle() }
                }
                candidate.parent
            } catch (_: Exception) { null } finally {
                // Parent is a separately owned node; the current candidate is always released.
            }
            candidate.recycle()
            candidate = parent ?: return false
        }
        candidate.recycle()
        return false
    }

    fun focusTarget(query: ScreenNodeQuery): Boolean {
        if (!query.isValid()) return false
        val node = resolveNode(query.copy(editable = true)) ?: return false
        return try { node.isEnabled && node.performAction(AccessibilityNodeInfo.ACTION_FOCUS) }
        finally { node.recycle() }
    }

    fun typeIntoFocusedField(value: String): Boolean {
        if (value.isEmpty()) return false
        val root = rootInActiveWindow ?: return false
        val focused = try { root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) } finally { root.recycle() }
            ?: return false
        return try {
            if (!focused.isEditable || !focused.isEnabled) return false
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
            }
            focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        } finally { focused.recycle() }
    }

    fun goBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    fun scrollForward(): Boolean {
        val root = rootInActiveWindow ?: return false
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.add(root to 0)
        var visited = 0
        try {
            while (queue.isNotEmpty() && visited < MAX_NODES) {
                val (node, depth) = queue.removeFirst()
                visited++
                try {
                    if (node.isVisibleToUser && node.isScrollable && node.isEnabled) {
                        return node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                    }
                    if (depth < MAX_DEPTH) for (index in 0 until node.childCount) {
                        runCatching { node.getChild(index) }.getOrNull()?.let { queue.add(it to depth + 1) }
                    }
                } finally { node.recycle() }
            }
        } finally { while (queue.isNotEmpty()) queue.removeFirst().first.recycle() }
        return false
    }

    /** Scrolls a bounded number of times while looking for a visible target. */
    fun scrollUntilTarget(query: ScreenNodeQuery, maxScrolls: Int = 5): Boolean {
        if (!query.isValid()) return false
        repeat(maxScrolls.coerceIn(1, 8)) {
            val node = resolveNode(query)
            if (node != null) { node.recycle(); return true }
            if (!scrollForward()) return false
        }
        val node = resolveNode(query) ?: return false
        node.recycle()
        return true
    }

    private fun resolveNode(query: ScreenNodeQuery): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.add(root to 0)
        var visited = 0
        var bestScore = 0
        var best: AccessibilityNodeInfo? = null
        try {
            while (queue.isNotEmpty() && visited < MAX_NODES) {
                val (node, depth) = queue.removeFirst()
                visited++
                try {
                    val descriptor = ScreenNodeDescriptor(
                        text = node.text?.toString(),
                        contentDescription = node.contentDescription?.toString(),
                        viewId = runCatching { node.viewIdResourceName }.getOrNull(),
                        role = node.className?.toString(),
                        clickable = node.isClickable,
                        editable = node.isEditable,
                        visible = node.isVisibleToUser && node.isEnabled,
                        depth = depth
                    )
                    val score = ScreenNodeMatcher.score(descriptor, query)
                    if (score > bestScore) {
                        best?.recycle()
                        best = AccessibilityNodeInfo.obtain(node)
                        bestScore = score
                    }
                    if (depth < MAX_DEPTH) for (index in 0 until node.childCount) {
                        runCatching { node.getChild(index) }.getOrNull()?.let { queue.add(it to depth + 1) }
                    }
                } finally { node.recycle() }
            }
        } finally { while (queue.isNotEmpty()) queue.removeFirst().first.recycle() }
        return best
    }
}
