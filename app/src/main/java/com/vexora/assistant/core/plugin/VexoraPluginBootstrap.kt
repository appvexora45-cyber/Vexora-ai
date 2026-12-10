package com.vexora.assistant.core.plugin

import android.content.Context
import com.vexora.assistant.plugins.torch.TorchPlugin
import com.vexora.assistant.plugins.security.SecurityPlugin
import com.vexora.assistant.plugins.deviceactions.DeviceActionsPlugin
import com.vexora.assistant.plugins.phonecall.PhoneCallPlugin
import com.vexora.assistant.plugins.sms.SmsPlugin
import com.vexora.assistant.plugins.applauncher.AppLauncherPlugin

object VexoraPluginBootstrap {
    fun create(context: Context): PluginRegistry = PluginRegistry().apply {
        val app = context.applicationContext
        register(TorchPlugin(app))
        register(SecurityPlugin(app))
        register(DeviceActionsPlugin(app))
        register(PhoneCallPlugin(app))
        register(SmsPlugin(app))
        register(AppLauncherPlugin(app))
    }
}
