package com.vexora.assistant

import android.app.Application
import com.vexora.assistant.core.network.OfflineConnectivityMonitor
import com.vexora.assistant.core.plugin.PluginRegistry
import com.vexora.assistant.core.plugin.VexoraPluginBootstrap

class VexoraApplication : Application() {
    lateinit var pluginRegistry: PluginRegistry
        private set
    lateinit var connectivityMonitor: OfflineConnectivityMonitor
        private set

    override fun onCreate() {
        super.onCreate()
        pluginRegistry = VexoraPluginBootstrap.create(applicationContext)
        connectivityMonitor = OfflineConnectivityMonitor(applicationContext).also { it.start() }
    }

    override fun onTerminate() {
        if (::connectivityMonitor.isInitialized) connectivityMonitor.stop()
        super.onTerminate()
    }
}
