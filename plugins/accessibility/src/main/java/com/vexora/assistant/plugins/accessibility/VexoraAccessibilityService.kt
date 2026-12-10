package com.vexora.assistant.plugins.accessibility

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/** Opt-in fallback only. Screen text is read on demand and is never persisted here. */
class VexoraAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile var current: VexoraAccessibilityService? = null
            private set
    }
    override fun onServiceConnected() { super.onServiceConnected(); current = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) { /* No passive screen capture. */ }
    override fun onInterrupt() {}
    override fun onDestroy() { if (current === this) current = null; super.onDestroy() }

    fun readVisibleText(): String {
        val root = rootInActiveWindow ?: return ""
        val output = mutableListOf<String>()
        collectText(root, output, 0)
        return output.distinct().take(100).joinToString("\n")
    }
    private fun collectText(node: AccessibilityNodeInfo, output: MutableList<String>, depth: Int) {
        if (depth > 18 || output.size >= 100) return
        node.text?.toString()?.trim()?.takeIf { it.isNotBlank() }?.let(output::add)
        node.contentDescription?.toString()?.trim()?.takeIf { it.isNotBlank() }?.let(output::add)
        for (i in 0 until node.childCount) node.getChild(i)?.let { child ->
            collectText(child, output, depth + 1)
        }
    }
    fun tapText(target: String): Boolean {
        if (target.isBlank()) return false
        val root = rootInActiveWindow ?: return false
        val node = root.findAccessibilityNodeInfosByText(target).firstOrNull() ?: return false
        var candidate: AccessibilityNodeInfo? = node
        while (candidate != null) {
            if (candidate.isClickable) return candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            candidate = candidate.parent
        }
        return false
    }
    fun typeIntoFocusedField(value: String): Boolean {
        if (value.isEmpty()) return false
        val root = rootInActiveWindow ?: return false
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        if (!focused.isEditable) return false
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) }
        return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }
    fun goBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)
    fun scrollForward(): Boolean {
        val root = rootInActiveWindow ?: return false
        val node = findScrollable(root, 0) ?: return false
        return node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
    }
    private fun findScrollable(node: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
        if (depth > 18) return null
        if (node.isScrollable) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val match = findScrollable(child, depth + 1)
            if (match != null) return match
        }
        return null
    }
}
