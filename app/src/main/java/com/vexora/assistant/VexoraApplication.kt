package com.vexora.assistant

import android.app.Application
import com.vexora.assistant.core.plugin.PluginRegistry
import com.vexora.assistant.core.plugin.VexoraPluginBootstrap

class VexoraApplication : Application() {
    lateinit var pluginRegistry: PluginRegistry
        private set

    override fun onCreate() {
        super.onCreate()
        pluginRegistry = VexoraPluginBootstrap.create(applicationContext)
    }
}
