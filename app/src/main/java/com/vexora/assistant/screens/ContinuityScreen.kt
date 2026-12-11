package com.vexora.assistant.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexora.assistant.core.theme.VexoraColors

data class ContinuityDropItem(
    val id: String,
    val kind: String,
    val content: String,
    val createdAt: String,
    val objectPath: String? = null,
    val mimeType: String? = null
)

data class ContinuityDeviceItem(
    val id: String,
    val label: String,
    val platform: String,
    val lastSeen: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContinuityScreen(
    pairingCode: String?,
    pairingExpiry: String?,
    drops: List<ContinuityDropItem>,
    devices: List<ContinuityDeviceItem>,
    status: String,
    busy: Boolean,
    onBack: () -> Unit,
    onCreatePairingCode: () -> Unit,
    onPair: (String) -> Unit,
    onSendDrop: (String, String) -> Unit,
    onPickMedia: () -> Unit,
    onOpenMedia: (String, String) -> Unit,
    onRefresh: () -> Unit,
    onMarkDelivered: (String) -> Unit,
    onRevoke: (String) -> Unit,
    onCheckRemoteActions: () -> Unit,
    onRequestRemoteAction: (String, String, String) -> Unit
) {
    var pairCode by remember { mutableStateOf("") }
    var dropKind by remember { mutableStateOf("note") }
    var dropValue by remember { mutableStateOf("") }
    val kinds = listOf("note", "command", "link", "image", "voice", "video", "media")
    var remoteAction by remember { mutableStateOf("read_screen") }
    var remoteArgument by remember { mutableStateOf("") }

    ScreenFrame {
        ScreenHeader("Device Drop & Sync", "Phone • iPhone • Laptop", onBack)
        Text("Sign in with the same VEXORA account on both devices. Pairing codes expire in five minutes and can be used once.", color = VexoraColors.TextSecondary, fontSize = 11.sp)
        SectionCard(Modifier.padding(vertical = 8.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("PAIR A DEVICE", color = VexoraColors.Cyan, style = MaterialTheme.typography.titleMedium)
                Button(onClick = onCreatePairingCode, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Create pairing code") }
                if (pairingCode != null) {
                    Text(pairingCode, color = VexoraColors.TextPrimary, style = MaterialTheme.typography.headlineSmall)
                    Text("Expires: ${pairingExpiry.orEmpty()}", color = VexoraColors.TextSecondary, fontSize = 11.sp)
                }
                OutlinedTextField(pairCode, { pairCode = it.uppercase().filter(Char::isLetterOrDigit).take(10) }, Modifier.fillMaxWidth(), label = { Text("Enter pairing code") }, singleLine = true)
                OutlinedButton(onClick = { onPair(pairCode); pairCode = "" }, enabled = !busy && pairCode.length == 10, modifier = Modifier.fillMaxWidth()) { Text("Pair this device") }
            }
        }
        SectionCard(Modifier.padding(bottom = 8.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("SEND A DROP", color = VexoraColors.Cyan, style = MaterialTheme.typography.titleMedium)
                var expanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                    OutlinedTextField(dropKind, {}, Modifier.menuAnchor().fillMaxWidth(), readOnly = true, label = { Text("Drop type") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) })
                    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        kinds.forEach { kind -> DropdownMenuItem(text = { Text(kind) }, onClick = { dropKind = kind; expanded = false }) }
                    }
                }
                OutlinedTextField(dropValue, { dropValue = it }, Modifier.fillMaxWidth(), label = { Text("Note, command, or HTTPS media link") }, minLines = 2, maxLines = 4)
                Button(onClick = { onSendDrop(dropKind, dropValue); dropValue = "" }, enabled = !busy && dropValue.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Send to my devices") }
                OutlinedButton(onClick = onPickMedia, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Upload private image / voice / video") }
                Text("Media uploads use a private bucket; only active devices belonging to your account can retrieve them.", color = VexoraColors.TextSecondary, fontSize = 10.sp)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onRefresh, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Refresh inbox") }
            OutlinedButton(onClick = onCheckRemoteActions, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Check remote actions") }
        }
        Text(status, color = VexoraColors.TextSecondary, fontSize = 11.sp, modifier = Modifier.padding(vertical = 8.dp))
        var remoteExpanded by remember { mutableStateOf(false) }
        SectionCard(Modifier.padding(vertical = 8.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("REMOTE ACTION REQUEST", color = VexoraColors.Cyan, style = MaterialTheme.typography.titleMedium)
                ExposedDropdownMenuBox(expanded = remoteExpanded, onExpandedChange = { remoteExpanded = it }) {
                    OutlinedTextField(remoteAction, {}, Modifier.menuAnchor().fillMaxWidth(), readOnly = true, label = { Text("Action to request") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(remoteExpanded) })
                    ExposedDropdownMenu(expanded = remoteExpanded, onDismissRequest = { remoteExpanded = false }) {
                        listOf("read_screen", "open_app", "tap_text", "type_text", "navigate_back", "scroll_forward").forEach { action ->
                            DropdownMenuItem(text = { Text(action) }, onClick = { remoteAction = action; remoteExpanded = false })
                        }
                    }
                }
                if (remoteAction in setOf("open_app", "tap_text", "type_text")) {
                    OutlinedTextField(remoteArgument, { remoteArgument = it }, Modifier.fillMaxWidth(), label = { Text(if (remoteAction == "open_app") "App name" else "Text") }, singleLine = true)
                }
                Text("Choose a paired device below to send this request. Its owner must approve it locally.", color = VexoraColors.TextSecondary, fontSize = 10.sp)
            }
        }
        Text("PAIRED DEVICES", color = VexoraColors.Cyan, style = MaterialTheme.typography.titleMedium)
        if (devices.isEmpty()) Text("No other device registered yet.", color = VexoraColors.TextSecondary, fontSize = 12.sp)
        devices.forEach { device ->
            SectionCard(Modifier.padding(vertical = 4.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(device.label, color = VexoraColors.TextPrimary)
                        Text("${device.platform} • ${device.lastSeen}", color = VexoraColors.TextSecondary, fontSize = 10.sp)
                    }
                    Column {
                        TextButton(onClick = { onRequestRemoteAction(device.id, remoteAction, remoteArgument) }) { Text("Request", color = VexoraColors.Cyan) }
                        TextButton(onClick = { onRevoke(device.id) }) { Text("Revoke", color = VexoraColors.Error) }
                    }
                }
            }
        }
        Text("INCOMING DROPS", color = VexoraColors.Cyan, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 10.dp))
        if (drops.isEmpty()) Text("No incoming drops.", color = VexoraColors.TextSecondary, fontSize = 12.sp)
        drops.forEach { item ->
            SectionCard(Modifier.padding(vertical = 4.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(item.kind.uppercase() + " • " + item.createdAt, color = VexoraColors.Cyan, fontSize = 10.sp)
                    if (item.objectPath != null && item.mimeType != null) {
                        Text("Private media attachment • ${item.mimeType}", color = VexoraColors.TextPrimary)
                        OutlinedButton(onClick = { onOpenMedia(item.objectPath, item.mimeType) }, modifier = Modifier.fillMaxWidth()) { Text("Download / open media") }
                    } else {
                        Text(item.content, color = VexoraColors.TextPrimary)
                    }
                    TextButton(onClick = { onMarkDelivered(item.id) }) { Text("Mark received") }
                }
            }
        }
        Text("Remote actions always require local fingerprint or phone PIN approval on this Android device. Browser requests alone never execute phone actions.", color = VexoraColors.TextSecondary, fontSize = 10.sp, modifier = Modifier.padding(vertical = 12.dp))
    }
}
