package com.vexora.assistant.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexora.assistant.core.plugin.*
import com.vexora.assistant.core.theme.*
import com.vexora.assistant.plugins.hub.PluginHubController
import kotlinx.coroutines.launch

@Composable
fun PluginsHubScreen(
    registry: PluginRegistry,
    hybridManager: PluginManager,
    appContext: Context,
    onBack: () -> Unit
) {
    val controller = remember(registry) { PluginHubController(registry) }
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var busyPlugin by remember { mutableStateOf<String?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }
    val plugins = remember(registry, refresh) { registry.all() }
    val hybridPlugins = remember(hybridManager, refresh) { hybridManager.all() }
    var pendingPresenceStart by remember { mutableStateOf(false) }

    val executePresenceTool: (String, Map<String, String>) -> Unit = { toolName, args ->
        busyPlugin = "phone.assistant_presence"
        scope.launch {
            val result = controller.executeTool(
                "phone.assistant_presence",
                toolName,
                args,
                PluginExecutionContext(appContext.applicationContext)
            )
            feedback = when (result) {
                is PluginResult.Success -> result.message
                is PluginResult.PermissionRequired -> result.message
                is PluginResult.Failure -> result.message
            }
            busyPlugin = null
        }
    }
    val presencePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val notificationsOk = Build.VERSION.SDK_INT < 33 || grants[Manifest.permission.POST_NOTIFICATIONS] == true
        if (pendingPresenceStart && grants[Manifest.permission.RECORD_AUDIO] == true && notificationsOk) {
            pendingPresenceStart = false
            executePresenceTool("start_background_listening", emptyMap())
        } else {
            pendingPresenceStart = false
            feedback = "Background listening ke liye microphone aur notification permissions allow karein."
        }
    }
    val runPresenceStart = {
        val required = mutableListOf<String>()
        if (appContext.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            required += Manifest.permission.RECORD_AUDIO
        }
        if (Build.VERSION.SDK_INT >= 33 && appContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            required += Manifest.permission.POST_NOTIFICATIONS
        }
        if (required.isEmpty()) executePresenceTool("start_background_listening", emptyMap())
        else {
            pendingPresenceStart = true
            presencePermissionLauncher.launch(required.toTypedArray())
        }
    }

    ScreenFrame(scrollable = false) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            ScreenHeader("Plugins Hub", "Registered VEXORA plugins", onBack)
            Text(
                "Yahan legacy device plugins aur hybrid offline/online plugins dono ka live status milta hai.",
                color = VexoraColors.TextSecondary,
                style = MaterialTheme.typography.bodyMedium
            )
            SectionCard(Modifier.padding(top = 12.dp, bottom = 12.dp)) {
                Text("HYBRID PLUGINS", color = VexoraColors.Cyan, style = MaterialTheme.typography.titleMedium)
                Text(
                    "${hybridPlugins.count { hybridManager.isEnabled(it.id) }} / ${hybridPlugins.size} enabled · ${hybridManager.pendingCount()} pending action(s)",
                    color = VexoraColors.TextSecondary,
                    fontSize = 11.sp
                )
                if (hybridPlugins.isEmpty()) {
                    Text("No hybrid plugins discovered.", color = VexoraColors.TextSecondary, fontSize = 12.sp)
                } else hybridPlugins.forEach { plugin ->
                    Row(
                        Modifier.fillMaxWidth().padding(top = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(plugin.name, color = VexoraColors.TextPrimary, style = MaterialTheme.typography.titleSmall)
                            Text("${plugin.id} · ${plugin.mode} · ${plugin.inputSchema.size} tool(s)", color = VexoraColors.TextSecondary, fontSize = 10.sp)
                            Text(plugin.description, color = VexoraColors.TextSecondary, fontSize = 11.sp)
                        }
                        Switch(
                            checked = hybridManager.isEnabled(plugin.id),
                            onCheckedChange = { checked ->
                                hybridManager.setEnabled(plugin.id, checked)
                                feedback = "${plugin.name}: ${if (checked) "enabled" else "disabled"}"
                                refresh++
                            }
                        )
                    }
                    plugin.inputSchema.forEach { (toolName, schema) ->
                        Text(
                            "• $toolName" + if (schema.required.isEmpty()) " · no required input" else " · requires ${schema.required.joinToString()}",
                            color = VexoraColors.TextSecondary,
                            fontSize = 10.sp
                        )
                    }
                }
            }
            if (feedback != null) {
                Spacer(Modifier.height(8.dp))
                Text(feedback.orEmpty(), color = VexoraColors.Cyan, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(14.dp))
            if (plugins.isEmpty()) {
                SectionCard {
                    Text("Abhi koi plugin register nahi hai.", color = VexoraColors.TextPrimary)
                }
            }
            plugins.forEach { plugin ->
                val enabled = controller.isEnabled(plugin.id)
                SectionCard(Modifier.padding(bottom = 12.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(plugin.name, color = VexoraColors.Cyan, style = MaterialTheme.typography.titleMedium)
                            Text("${plugin.icon}  •  ${plugin.category.name}", color = VexoraColors.TextSecondary, fontSize = 11.sp)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(if (enabled) "Enabled" else "Disabled", color = if (enabled) VexoraColors.Cyan else VexoraColors.TextSecondary, fontSize = 11.sp)
                            Switch(
                                checked = enabled,
                                enabled = busyPlugin != plugin.id,
                                onCheckedChange = { checked ->
                                    busyPlugin = plugin.id
                                    scope.launch {
                                        val changed = controller.setEnabled(plugin.id, checked)
                                        feedback = if (changed) "${plugin.name}: ${if (checked) "enabled" else "disabled"}" else "${plugin.name}: state change failed"
                                        busyPlugin = null
                                        refresh++
                                    }
                                }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("ID: ${plugin.id}", color = VexoraColors.TextSecondary, fontSize = 11.sp)
                    Text(plugin.description, color = VexoraColors.TextPrimary, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(10.dp))
                    Text("PERMISSIONS", color = VexoraColors.Cyan, fontSize = 11.sp, letterSpacing = 1.sp)
                    if (plugin.permissions.isEmpty()) {
                        Text("No declared permissions", color = VexoraColors.TextSecondary, fontSize = 12.sp)
                    } else plugin.permissions.forEach { permission ->
                        Text(
                            "• ${permission.name}${if (permission.required) " (required)" else " (optional)"} — ${permission.rationale}",
                            color = VexoraColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("TOOLS", color = VexoraColors.Cyan, fontSize = 11.sp, letterSpacing = 1.sp)
                    if (plugin.tools.isEmpty()) {
                        Text("No tools registered", color = VexoraColors.TextSecondary, fontSize = 12.sp)
                    } else plugin.tools.forEach { tool ->
                        Column(Modifier.fillMaxWidth().padding(top = 7.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(tool.name, color = VexoraColors.TextPrimary, style = MaterialTheme.typography.titleSmall)
                                    Text(tool.description, color = VexoraColors.TextSecondary, fontSize = 12.sp)
                                    Text("Risk: ${tool.riskLevel.name}", color = VexoraColors.TextSecondary, fontSize = 10.sp)
                                }
                                SmallAction(
                                    text = if (busyPlugin == plugin.id) "Running…" else "Run safe test",
                                    onClick = {
                                        if (tool.riskLevel != PluginRiskLevel.LOW) {
                                            feedback = "${tool.name}: high-risk action ko chat/security approval flow se chalayein."
                                        } else if (tool.inputs.any { it.required }) {
                                            feedback = "${tool.name}: required inputs ke saath Chat ke Tools command se use karein."
                                        } else {
                                            busyPlugin = plugin.id
                                            scope.launch {
                                                val result = controller.executeTool(
                                                    plugin.id,
                                                    tool.name,
                                                    emptyMap(),
                                                    PluginExecutionContext(appContext.applicationContext)
                                                )
                                                feedback = when (result) {
                                                    is PluginResult.Success -> result.message
                                                    is PluginResult.PermissionRequired -> result.message
                                                    is PluginResult.Failure -> result.message
                                                }
                                                busyPlugin = null
                                            }
                                        }
                                    }
                                )
                            }
                            if (tool.inputs.isNotEmpty()) {
                                Text(
                                    "Inputs: " + tool.inputs.joinToString { "${it.name}${if (it.required) "*" else ""} (${it.type})" },
                                    color = VexoraColors.TextSecondary,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                    if (plugin.id == "phone.assistant_presence") {
                        Spacer(Modifier.height(12.dp))
                        Text("PRESENCE CONTROLS", color = VexoraColors.Cyan, fontSize = 11.sp, letterSpacing = 1.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SmallAction(text = "Start listening", onClick = runPresenceStart)
                            SmallAction(text = "Pause", onClick = { executePresenceTool("pause_background_listening", emptyMap()) })
                            SmallAction(text = "Stop", onClick = { executePresenceTool("stop_background_listening", emptyMap()) })
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SmallAction(text = "Show orb", onClick = { executePresenceTool("toggle_floating_orb", mapOf("enabled" to "true")) })
                            SmallAction(text = "Hide orb", onClick = { executePresenceTool("toggle_floating_orb", mapOf("enabled" to "false")) })
                            SmallAction(text = "Status", onClick = { executePresenceTool("presence_status", emptyMap()) })
                        }
                    }
                }
            }
        }
    }
}
