package com.vexora.assistant.plugins.applauncher

import org.junit.Assert.*
import org.junit.Test

class AppLaunchMatcherTest {
    private val apps = listOf(
        LaunchableApp("com.whatsapp", "WhatsApp"),
        LaunchableApp("com.google.android.youtube", "YouTube")
    )

    @Test fun matchesPackageNameCaseInsensitively() {
        assertEquals("com.whatsapp", AppLaunchMatcher.find(apps, "COM.WHATSAPP")?.packageName)
    }

    @Test fun matchesExactAndPartialVisibleAppNames() {
        assertEquals("WhatsApp", AppLaunchMatcher.find(apps, "whatsapp")?.label)
        assertEquals("YouTube", AppLaunchMatcher.find(apps, "tube")?.label)
    }

    @Test fun rejectsBlankOrUnknownApps() {
        assertNull(AppLaunchMatcher.find(apps, ""))
        assertNull(AppLaunchMatcher.find(apps, "not-installed"))
    }
}
