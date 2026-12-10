package com.vexora.assistant.plugins.phonecall

import org.junit.Assert.*
import org.junit.Test

class PhoneCallPermissionPolicyTest {
    @Test fun usesDirectCallOnlyWhenPermissionGranted() {
        assertEquals(PhoneCallMode.DIRECT_CALL, PhoneCallPermissionPolicy.mode(true))
        assertEquals(PhoneCallMode.DIALER_FALLBACK, PhoneCallPermissionPolicy.mode(false))
    }
}
