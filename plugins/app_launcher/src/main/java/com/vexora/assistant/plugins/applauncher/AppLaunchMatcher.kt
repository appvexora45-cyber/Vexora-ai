package com.vexora.assistant.plugins.applauncher

data class LaunchableApp(val packageName: String, val label: String)

object AppLaunchMatcher {
    fun find(apps: List<LaunchableApp>, query: String): LaunchableApp? {
        val target = query.trim()
        if (target.isBlank()) return null
        return apps.firstOrNull { it.packageName.equals(target, ignoreCase = true) }
            ?: apps.firstOrNull { it.label.equals(target, ignoreCase = true) }
            ?: apps.firstOrNull { it.label.contains(target, ignoreCase = true) }
    }
}
