package com.vexora.assistant.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexora.assistant.core.theme.*

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onLogout: () -> Unit,
    wakeWordEnabled: Boolean,
    floatingOrbEnabled: Boolean,
    onWakeWordChange: (Boolean) -> Unit,
    onFloatingOrbChange: (Boolean) -> Unit
) {
    ScreenFrame {
        ScreenHeader("Settings", "VEXORA background controls", onBack)

        SectionCard(Modifier.padding(bottom = 10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Hello VEXORA wake word", color = VexoraColors.TextPrimary, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Foreground microphone service. “Hello VEXORA” sunne par VEXORA notification dikhayega.",
                        color = VexoraColors.TextSecondary,
                        fontSize = 11.sp
                    )
                    Text(
                        if (wakeWordEnabled) "Service active" else "Service band hai",
                        color = if (wakeWordEnabled) VexoraColors.Cyan else VexoraColors.TextSecondary,
                        fontSize = 10.sp
                    )
                }
                Switch(checked = wakeWordEnabled, onCheckedChange = onWakeWordChange)
            }
        }

        SectionCard(Modifier.padding(bottom = 10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Floating VEXORA orb", color = VexoraColors.TextPrimary, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Doosri apps ke upar chhota draggable V icon. Iske liye Android overlay permission zaroori hai.",
                        color = VexoraColors.TextSecondary,
                        fontSize = 11.sp
                    )
                    Text(
                        if (floatingOrbEnabled) "Orb active" else "Orb band hai",
                        color = if (floatingOrbEnabled) VexoraColors.Cyan else VexoraColors.TextSecondary,
                        fontSize = 10.sp
                    )
                }
                Switch(checked = floatingOrbEnabled, onCheckedChange = onFloatingOrbChange)
            }
        }

        Text("More settings", color = VexoraColors.Cyan, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(vertical = 10.dp))
        listOf(
            "Account" to "Supabase account and session",
            "Voice and language" to "Urdu • Roman Urdu • English",
            "Memory" to "Offline-first saved memories — open from Chat screen",
            "Plugins" to "Plugin Hub — later step",
            "Fingerprint lock" to "Device security — later step",
            "Theme" to "Dark • VEXORA",
            "About" to "VEXORA Assistant"
        ).forEach { (label, description) ->
            SectionCard(Modifier.padding(bottom = 8.dp)) {
                Column {
                    Text(label, color = VexoraColors.TextPrimary, style = MaterialTheme.typography.titleMedium)
                    Text(description, color = VexoraColors.TextSecondary, fontSize = 11.sp)
                }
            }
        }
        SectionCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Sign out", Modifier.weight(1f), color = VexoraColors.TextPrimary, style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onLogout) { Text("LOG OUT", color = VexoraColors.Error) }
            }
        }
        Text(
            "Wake word aur floating orb aapki marzi se on/off honge. Microphone service active ho to Android notification nazar aayegi.",
            color = VexoraColors.TextSecondary,
            fontSize = 10.sp,
            modifier = Modifier.padding(vertical = 12.dp)
        )
    }
}