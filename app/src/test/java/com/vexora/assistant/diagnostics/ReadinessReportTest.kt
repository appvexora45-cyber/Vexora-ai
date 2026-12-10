package com.vexora.assistant.diagnostics

import org.junit.Assert.assertTrue
import org.junit.Test

class ReadinessReportTest {
    @Test fun reportsRequiredSetupSeparatelyFromOptionalImprovements() {
        val report = ReadinessReport.format(listOf(
            ReadinessItem("mic", "Microphone", ReadinessState.ACTION_REQUIRED, "Grant permission."),
            ReadinessItem("orb", "Floating orb", ReadinessState.OPTIONAL, "Optional setting."),
            ReadinessItem("camera", "Camera", ReadinessState.READY, "Granted.")
        ))
        assertTrue(report.contains("1 action(s) required"))
        assertTrue(report.contains("1 ready • 1 action required • 1 optional"))
        assertTrue(report.contains("OPTIONAL — Floating orb"))
    }

    @Test fun reportsAllClearWhenEveryCheckIsReady() {
        val report = ReadinessReport.format(listOf(
            ReadinessItem("mic", "Microphone", ReadinessState.READY, "Granted.")
        ))
        assertTrue(report.contains("VEXORA device checks passed."))
        assertTrue(report.contains("1 ready • 0 action required • 0 optional"))
    }

    @Test fun handlesEmptyReport() {
        assertTrue(ReadinessReport.format(emptyList()).contains("no checks were available"))
    }
}
