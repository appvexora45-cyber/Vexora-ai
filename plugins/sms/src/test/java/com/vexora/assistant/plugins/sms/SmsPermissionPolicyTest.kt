package com.vexora.assistant.plugins.sms

import org.junit.Assert.*
import org.junit.Test

class SmsPermissionPolicyTest {
    @Test fun deniedPermissionFallsBackToComposer() {
        assertEquals(SmsMode.COMPOSER_FALLBACK, SmsPermissionPolicy.mode(false))
        assertEquals(SmsMode.DIRECT_SEND, SmsPermissionPolicy.mode(true))
    }
}
