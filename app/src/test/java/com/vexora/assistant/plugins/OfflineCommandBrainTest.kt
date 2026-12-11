package com.vexora.assistant.plugins

import org.junit.Assert.*
import org.junit.Test

class OfflineCommandBrainTest {
    @Test fun plansOrderedLocalActionsWithoutCloud() {
        val plan = OfflineCommandBrain.plan("torch on then open WhatsApp then tell joke")
        assertEquals(listOf("torch_on", "open_app", "tell_joke"), plan?.map { it.actionId })
        assertEquals("WhatsApp", plan?.get(1)?.parameters?.get("app"))
    }

    @Test fun keepsHighRiskActionsAsExplicitActionRequests() {
        val plan = OfflineCommandBrain.plan("send sms to 03001234567 message Hello")
        assertEquals("send_sms", plan?.single()?.actionId)
    }


    @Test fun recorderPauseAndResumeAreAvailableOffline() {
        val plan = OfflineCommandBrain.plan("pause recording then resume recording")
        assertEquals(listOf("recording_pause", "recording_resume"), plan?.map { it.actionId })
    }

    @Test fun localMusicIntentUsesInstalledAndroidPlayer() {
        val request = OfflineCommandBrain.plan("play music")?.single()
        assertEquals("open_local_music", request?.actionId)
    }

    @Test fun unsupportedTextDoesNotBecomeAnInventedAction() {
        assertNull(OfflineCommandBrain.plan("please do something magical"))
    }

    @Test fun cloudOnlyFeatureHasClearOfflineMessage() {
        assertTrue(OfflineFeaturePolicy.unavailable("Cloud vision").contains("internet zaroori hai"))
    }
}
