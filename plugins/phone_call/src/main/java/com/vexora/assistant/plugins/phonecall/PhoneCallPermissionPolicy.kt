package com.vexora.assistant.plugins.phonecall

enum class PhoneCallMode { DIRECT_CALL, DIALER_FALLBACK }
object PhoneCallPermissionPolicy {
    fun mode(callPhoneGranted: Boolean): PhoneCallMode =
        if (callPhoneGranted) PhoneCallMode.DIRECT_CALL else PhoneCallMode.DIALER_FALLBACK
}
