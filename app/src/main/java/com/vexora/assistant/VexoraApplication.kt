package com.vexora.assistant

import android.app.Application
import com.vexora.assistant.core.network.OfflineConnectivityMonitor
import com.vexora.assistant.core.plugin.PluginManager
import com.vexora.assistant.core.plugin.PluginRegistry
import com.vexora.assistant.core.plugin.VexoraPluginBootstrap
import com.vexora.assistant.plugins.modular.device_control.DeviceControlPlugin
import com.vexora.assistant.plugins.modular.local_notes_vault.LocalNotesVaultPlugin
import com.vexora.assistant.plugins.modular.low_data_web_fetcher.LowDataWebFetcherPlugin

class VexoraApplication : Application() {
    lateinit var pluginRegistry: PluginRegistry
        private set
    lateinit var hybridPluginManager: PluginManager
        private set
    lateinit var connectivityMonitor: OfflineConnectivityMonitor
        private set

    override fun onCreate() {
        super.onCreate()
        pluginRegistry = VexoraPluginBootstrap.create(applicationContext)
        hybridPluginManager = PluginManager(applicationContext).apply {
            register(DeviceControlPlugin(applicationContext))
            register(LocalNotesVaultPlugin(applicationContext))
            register(LowDataWebFetcherPlugin())
        }
        connectivityMonitor = OfflineConnectivityMonitor(applicationContext).also { it.start() }
    }

    override fun onTerminate() {
        if (::connectivityMonitor.isInitialized) connectivityMonitor.stop()
        super.onTerminate()
    }
}
