package com.vexora.assistant.core.plugin

import android.content.Context
import com.vexora.assistant.plugins.torch.TorchPlugin

/** App composition root: phone and future online plugins share this registry. */
object VexoraPluginBootstrap {
    fun create(context: Context): PluginRegistry =
        PluginRegistry().apply {
            register(TorchPlugin(context.applicationContext))
        }
}
