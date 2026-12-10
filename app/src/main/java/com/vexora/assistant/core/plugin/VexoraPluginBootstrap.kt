package com.vexora.assistant.core.plugin

import android.content.Context
import com.vexora.assistant.plugins.torch.TorchPlugin
import com.vexora.assistant.plugins.security.SecurityPlugin
import com.vexora.assistant.plugins.deviceactions.DeviceActionsPlugin

/** App composition root: phone and future online plugins share this registry. */
object VexoraPluginBootstrap {
    fun create(context: Context): PluginRegistry =
        PluginRegistry().apply {
            register(TorchPlugin(context.applicationContext))
            register(SecurityPlugin(context.applicationContext))
            register(DeviceActionsPlugin(context.applicationContext))
        }
}
