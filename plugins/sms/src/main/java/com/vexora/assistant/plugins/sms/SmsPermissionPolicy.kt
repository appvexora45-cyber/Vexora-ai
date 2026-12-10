package com.vexora.assistant.plugins.sms

enum class SmsMode { DIRECT_SEND, COMPOSER_FALLBACK }
object SmsPermissionPolicy {
    fun mode(sendSmsGranted: Boolean): SmsMode =
        if (sendSmsGranted) SmsMode.DIRECT_SEND else SmsMode.COMPOSER_FALLBACK
}
