package com.vexora.assistant

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import com.vexora.assistant.core.network.OfflineConnectivityMonitor
import com.vexora.assistant.network.router.AutoNetworkRouter
import com.vexora.assistant.core.plugin.AndroidPluginPermissionGate
import com.vexora.assistant.core.plugin.AndroidRuntimeSignalsProvider
import com.vexora.assistant.core.plugin.DailyDataBudgetTracker
import com.vexora.assistant.core.plugin.MultiplexPluginHostBridge
import com.vexora.assistant.core.plugin.PluginAutoProvisioner
import com.vexora.assistant.core.plugin.PluginManager
import com.vexora.assistant.core.plugin.PluginRegistry
import com.vexora.assistant.core.plugin.SmallFirstSelector
import com.vexora.assistant.core.plugin.VexoraPluginBootstrap
import com.vexora.assistant.core.plugin.VexoraPluginSdk
import com.vexora.assistant.plugins.modular.device_control.DeviceControlPlugin
import com.vexora.assistant.plugins.modular.local_notes_vault.LocalNotesVaultPlugin
import com.vexora.assistant.plugins.modular.low_data_web_fetcher.LowDataWebFetcherPlugin

class VexoraApplication : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    lateinit var pluginRegistry: PluginRegistry
        private set
    lateinit var hybridPluginManager: PluginManager
        private set
    lateinit var connectivityMonitor: OfflineConnectivityMonitor
        private set
    lateinit var autoNetworkRouter: AutoNetworkRouter
        private set
    lateinit var smallFirstSelector: SmallFirstSelector
        private set
    lateinit var runtimeSignalsProvider: AndroidRuntimeSignalsProvider
        private set
    lateinit var dailyDataBudgetTracker: DailyDataBudgetTracker
        private set
    lateinit var pluginHostBridge: MultiplexPluginHostBridge
        private set
    lateinit var pluginAutoProvisioner: PluginAutoProvisioner
        private set
    lateinit var pluginSdk: VexoraPluginSdk
        private set

    override fun onCreate() {
        super.onCreate()
        pluginRegistry = VexoraPluginBootstrap.create(applicationContext)
        hybridPluginManager = PluginManager(applicationContext).apply {
            discover(listOf(DeviceControlPlugin(applicationContext), LocalNotesVaultPlugin(applicationContext), LowDataWebFetcherPlugin()))
        }
        smallFirstSelector = SmallFirstSelector()
        dailyDataBudgetTracker = DailyDataBudgetTracker(applicationContext)
        runtimeSignalsProvider = AndroidRuntimeSignalsProvider(applicationContext, dailyDataBudgetTracker)
        pluginHostBridge = MultiplexPluginHostBridge()
        pluginAutoProvisioner = PluginAutoProvisioner(
            applicationContext, hybridPluginManager, smallFirstSelector, pluginHostBridge,
            AndroidPluginPermissionGate(applicationContext)
        )
        pluginSdk = VexoraPluginSdk(hybridPluginManager, pluginAutoProvisioner, pluginHostBridge)
        autoNetworkRouter = AutoNetworkRouter(applicationContext).also { it.start() }
        connectivityMonitor = OfflineConnectivityMonitor(applicationContext).also { it.start() }
        applicationScope.launch {
            connectivityMonitor.mode.collect { mode ->
                if (mode == com.vexora.assistant.core.network.AssistantConnectivityMode.ONLINE) {
                    runCatching { pluginAutoProvisioner.flushPending(runtimeSignalsProvider.sample()) }
                }
            }
        }
    }

    override fun onTerminate() {
        if (::connectivityMonitor.isInitialized) connectivityMonitor.stop()
        if (::autoNetworkRouter.isInitialized) autoNetworkRouter.stop()
        applicationScope.cancel()
        super.onTerminate()
    }
}
