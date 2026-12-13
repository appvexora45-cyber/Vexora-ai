package com.vexora.assistant.core.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechRecognizerProviderTest {
    @Test
    fun onDeviceRecognitionRequiresAndroid12OrNewer() {
        assertFalse(SpeechRecognizerProvider.shouldUseOnDevice(30, true))
        assertTrue(SpeechRecognizerProvider.shouldUseOnDevice(31, true))
    }

    @Test
    fun systemProviderIsUsedWhenOnDeviceRecognitionIsUnavailable() {
        assertFalse(SpeechRecognizerProvider.shouldUseOnDevice(35, false))
    }
}
