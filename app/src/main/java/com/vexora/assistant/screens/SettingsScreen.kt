package com.vexora.assistant.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import android.content.Intent
import android.os.Build
import android.provider.Settings
import com.vexora.assistant.plugins.security.SecurityPlugin
import com.vexora.assistant.AiProviderSettings
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexora.assistant.core.theme.*

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onLogout: () -> Unit,
    isDefaultAssistant: Boolean,
    onSetDefaultAssistant: () -> Unit,
    wakeWordEnabled: Boolean,
    floatingOrbEnabled: Boolean,
    onWakeWordChange: (Boolean) -> Unit,
    onFloatingOrbChange: (Boolean) -> Unit,
    voiceOutputEnabled: Boolean,
    voiceOutputMuted: Boolean,
    femaleVoicePreferred: Boolean,
    onFemaleVoicePreferenceChange: (Boolean) -> Unit,
    voiceLanguageTag: String,
    onVoiceLanguageChange: (String) -> Unit,
    onVoiceOutputEnabledChange: (Boolean) -> Unit,
    onVoiceOutputMutedChange: (Boolean) -> Unit,
    onVoiceOutputStop: () -> Unit,
    onContinuity: () -> Unit = {},
    aiProviderSettings: AiProviderSettings?,
    aiProviderBusy: Boolean,
    aiProviderStatus: String,
    onLoadAiProviderSettings: () -> Unit,
    onSaveAiProviderSettings: (String, String) -> Unit,
    networkModeOverride: String,
    onNetworkModeChange: (String) -> Unit,
    dailyDataBudgetMb: String,
    dailyDataBudgetStatus: String,
    dailyDataUsageSummary: String,
    onSaveDailyDataBudget: (String) -> Unit
) {
    val context = LocalContext.current
    var selectedAiDepartment by remember(aiProviderSettings?.department) {
        mutableStateOf(aiProviderSettings?.department ?: "chat")
    }
    var selectedAiProvider by remember(aiProviderSettings?.preferredProvider) {
        mutableStateOf(aiProviderSettings?.preferredProvider ?: "auto")
    }
    var budgetInput by remember(dailyDataBudgetMb) { mutableStateOf(dailyDataBudgetMb) }
    LaunchedEffect(Unit) { onLoadAiProviderSettings() }
    val security = remember { SecurityPlugin(context) }
    var securityStatus by remember { mutableStateOf("Biometric check abhi nahi hua.") }
    var appLockEnabled by remember { mutableStateOf(security.isAppLockEnabled()) }
    ScreenFrame {
        ScreenHeader("Settings", "VEXORA background controls", onBack)

        SectionCard(Modifier.padding(bottom = 10.dp)) {
            Column {
                Text("AI MODEL & DEPARTMENT ROUTING", color = VexoraColors.Cyan, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Chat ya Coding department select karein. Auto mode available free/eligible providers ko priority deta hai; provider API keys sirf Supabase server par rehti hain.",
                    color = VexoraColors.TextSecondary,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedAiDepartment == "chat",
                        onClick = { selectedAiDepartment = "chat"; selectedAiProvider = "auto" },
                        label = { Text("CHAT") }
                    )
                    FilterChip(
                        selected = selectedAiDepartment == "coding",
                        onClick = { selectedAiDepartment = "coding"; selectedAiProvider = "auto" },
                        label = { Text("CODING") }
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text("Provider", color = VexoraColors.TextPrimary, style = MaterialTheme.typography.titleSmall)
                FilterChip(
                    selected = selectedAiProvider == "auto",
                    onClick = { selectedAiProvider = "auto" },
                    enabled = !aiProviderBusy,
                    label = { Text("AUTO — recommended fallback routing") }
                )
                val availableProviders = aiProviderSettings?.providers
                    ?.filter { selectedAiDepartment in it.departments }
                    .orEmpty()
                availableProviders.forEach { provider ->
                    FilterChip(
                        selected = selectedAiProvider == provider.id,
                        onClick = { selectedAiProvider = provider.id },
                        enabled = provider.active && !aiProviderBusy,
                        label = {
                            Column {
                                Text(provider.name)
                                Text(
                                    (if (provider.active) "ACTIVE" else "NOT CONFIGURED") +
                                        (provider.modelId.takeIf { it.isNotBlank() }?.let { " • $it" } ?: ""),
                                    color = VexoraColors.TextSecondary,
                                    fontSize = 9.sp
                                )
                            }
                        }
                    )
                }
                Spacer(Modifier.height(6.dp))
                val selectedProviderInfo = availableProviders.firstOrNull { it.id == selectedAiProvider }
                if (selectedProviderInfo != null) {
                    Text(
                        selectedProviderInfo.freeTier,
                        color = VexoraColors.TextSecondary,
                        fontSize = 10.sp
                    )
                    Text(
                        "Cost class: " + selectedProviderInfo.costClass,
                        color = VexoraColors.TextSecondary,
                        fontSize = 10.sp
                    )
                }
                Text(
                    aiProviderStatus + if (aiProviderSettings?.storageAvailable == false) " Server-side preference table/migration configure karna hoga." else "",
                    color = VexoraColors.TextSecondary,
                    fontSize = 10.sp
                )
                Spacer(Modifier.height(8.dp))
                VexoraPrimaryButton(
                    text = if (aiProviderBusy) "SAVING / LOADING..." else "SAVE AI PROVIDER SETTINGS",
                    onClick = { onSaveAiProviderSettings(selectedAiDepartment, selectedAiProvider) },
                    enabled = !aiProviderBusy && aiProviderSettings?.storageAvailable == true
                )
            }
        }

        SectionCard(Modifier.padding(bottom = 10.dp)) {
            Column {
                Text("NETWORK MODE", color = VexoraColors.Cyan, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "AUTO network quality, signal aur latency dekh kar route karta hai. LOW DATA ONLINE internet available hone par compressed requests use karta hai. OFFLINE cloud requests rok kar local commands/memory use karta hai.",
                    color = VexoraColors.TextSecondary,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = networkModeOverride == "AUTO",
                        onClick = { onNetworkModeChange("AUTO") },
                        label = { Text("AUTO") }
                    )
                    FilterChip(
                        selected = networkModeOverride == "LOW_DATA_ONLINE",
                        onClick = { onNetworkModeChange("LOW_DATA_ONLINE") },
                        label = { Text("LOW DATA") }
                    )
                    FilterChip(
                        selected = networkModeOverride == "OFFLINE",
                        onClick = { onNetworkModeChange("OFFLINE") },
                        label = { Text("OFFLINE") }
                    )
                }
            }
        }

        SectionCard(Modifier.padding(bottom = 10.dp)) {
            Column {
                Text("LOW-DATA DAILY BUDGET", color = VexoraColors.Cyan, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "AI requests aur replies ka measured data usage yahan set karein. Blank ya 0 se limit off rahegi; low budget par SmallFirst selector SMALL mode use karega.",
                    color = VexoraColors.TextSecondary,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = budgetInput,
                    onValueChange = { budgetInput = it.filter(Char::isDigit).take(7) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Daily AI data limit (MB)") },
                    singleLine = true
                )
                Spacer(Modifier.height(6.dp))
                Text(dailyDataUsageSummary, color = VexoraColors.TextSecondary, fontSize = 10.sp)
                Text(dailyDataBudgetStatus, color = VexoraColors.TextSecondary, fontSize = 10.sp)
                Spacer(Modifier.height(8.dp))
                VexoraPrimaryButton(
                    text = "SAVE DAILY DATA BUDGET",
                    onClick = { onSaveDailyDataBudget(budgetInput) }
                )
            }
        }

        SectionCard(Modifier.padding(bottom = 10.dp)) {
            Column {
                Text("DEFAULT DIGITAL ASSISTANT", color = VexoraColors.Cyan, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Android system assistant shortcut ko VEXORA se link karein. Final selection Android ke system dialog mein aapke control mein rahegi.",
                    color = VexoraColors.TextSecondary,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    if (isDefaultAssistant) "VEXORA aapka default assistant hai." else "VEXORA abhi default assistant select nahi hai.",
                    color = if (isDefaultAssistant) VexoraColors.Cyan else VexoraColors.TextSecondary,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(4.dp))
                VexoraPrimaryButton(
                    text = if (isDefaultAssistant) "DEFAULT ASSISTANT ACTIVE" else "SET AS DEFAULT ASSISTANT",
                    onClick = onSetDefaultAssistant,
                    enabled = !isDefaultAssistant
                )
            }
        }

        SectionCard(Modifier.padding(bottom = 10.dp)) {
            Column {
                Text("DEVICES & CONTINUITY", color = VexoraColors.Cyan, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text("Apne trusted devices pair karein, active devices manage karein aur private media drops ko review karein.", color = VexoraColors.TextSecondary, fontSize = 11.sp)
                Spacer(Modifier.height(8.dp))
                VexoraPrimaryButton(text = "MANAGE CONNECTED DEVICES", onClick = onContinuity)
            }
        }

        SectionCard(Modifier.padding(bottom = 10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Hello VEXORA wake word", color = VexoraColors.TextPrimary, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Foreground microphone service. “Hello VEXORA” ke baad normal chat request background mein process hokar jawab bol sakti hai. Phone/secure actions ke liye VEXORA khol kar approval zaroori hai.",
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

        SectionCard(Modifier.padding(bottom = 10.dp)) {
            Column {
                Text("DUAL TEXT + VOICE RESPONSE", color = VexoraColors.Cyan, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text("Assistant ke chat replies screen par bhi rahenge aur Android TTS se bolay bhi jayenge.", color = VexoraColors.TextSecondary, fontSize = 11.sp)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Voice responses", Modifier.weight(1f), color = VexoraColors.TextPrimary)
                    Switch(checked = voiceOutputEnabled, onCheckedChange = onVoiceOutputEnabledChange)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Mute voice", Modifier.weight(1f), color = VexoraColors.TextPrimary)
                    Switch(checked = voiceOutputMuted, onCheckedChange = onVoiceOutputMutedChange, enabled = voiceOutputEnabled)
                }
                TextButton(onClick = onVoiceOutputStop) { Text("STOP SPEAKING", color = VexoraColors.Cyan) }
            }
        }

        SectionCard(Modifier.padding(bottom = 10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("FEMALE ASSISTANT VOICE", color = VexoraColors.Cyan, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "VEXORA ke spoken replies ke liye phone ki installed female TTS voice prefer karein. Agar Urdu/Roman Urdu female voice installed nahi, Android available voice use karega.",
                        color = VexoraColors.TextSecondary,
                        fontSize = 11.sp
                    )
                }
                Switch(checked = femaleVoicePreferred, onCheckedChange = onFemaleVoicePreferenceChange)
            }
        }

        SectionCard(Modifier.padding(bottom = 10.dp)) {
            Column {
                Text("VOICE LANGUAGE", color = VexoraColors.Cyan, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text("Speech recognition ki language select karein. Roman Urdu ke liye English (Pakistan) choose karein.", color = VexoraColors.TextSecondary, fontSize = 11.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Urdu" to "ur-PK", "Roman Urdu" to "en-PK", "English" to "en-US").forEach { (label, tag) ->
                        FilterChip(selected = voiceLanguageTag == tag, onClick = { onVoiceLanguageChange(tag) }, label = { Text(label) })
                    }
                }
            }
        }

        SectionCard(Modifier.padding(bottom = 10.dp)) {
            Column {
                Text("BACKGROUND & BATTERY", color = VexoraColors.Cyan, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Android devices from Samsung, Xiaomi, Pixel, OPPO, Vivo and other manufacturers may apply different background or battery policies. If a user-started service stops unexpectedly, review VEXORA's battery usage, background activity and (where offered) auto-start settings. Menu names and availability vary by Android version and device; these settings are optional and do not bypass Android permission or privacy controls.",
                    color = VexoraColors.TextSecondary,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                        .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) } }
                }) { Text("OPEN BATTERY SETTINGS", color = VexoraColors.Cyan) }
            }
        }

        SectionCard(Modifier.padding(bottom = 10.dp)) {
            Column {
                Text("ACCESSIBILITY AUTOMATION", color = VexoraColors.Cyan, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Optional fallback: VEXORA can read visible screen text, tap a named visible target, type into the focused field, go back, or scroll only after you manually enable its Android Accessibility service. Screen content is not passively stored.",
                    color = VexoraColors.TextSecondary,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                }) { Text("OPEN ACCESSIBILITY SETTINGS", color = VexoraColors.Cyan) }
            }
        }

        SectionCard(Modifier.padding(bottom = 10.dp)) {
            Column {
                Text("SECURITY", color = VexoraColors.Cyan, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Fingerprint / Android BiometricPrompt. Android 11+ par phone PIN, pattern ya password backup bhi system handle karta hai. Android 8–10 par PIN fallback alag system screen se khulta hai.",
                    color = VexoraColors.TextSecondary,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("App unlock protection", color = VexoraColors.TextPrimary, style = MaterialTheme.typography.titleSmall)
                        Text("App kholte waqt fingerprint ya phone PIN maangega.", color = VexoraColors.TextSecondary, fontSize = 11.sp)
                    }
                    Switch(checked = appLockEnabled, onCheckedChange = { enabled ->
                        val activity = context as? FragmentActivity
                        if (activity == null) securityStatus = "Biometric activity available nahi."
                        else security.authenticate(activity, "App lock setting", "Change save karne ke liye verify karein.") { ok ->
                            if (ok && security.setAppLockEnabled(enabled)) {
                                appLockEnabled = enabled
                                securityStatus = if (enabled) "App lock ON ho gaya." else "App lock OFF ho gaya."
                            } else securityStatus = "Verification ya setting save fail hui."
                        }
                    })
                }
                Spacer(Modifier.height(8.dp))
                Text(securityStatus, color = VexoraColors.TextSecondary, fontSize = 11.sp)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        val activity = context as? FragmentActivity
                        if (activity == null) securityStatus = "Biometric activity available nahi."
                        else security.authenticate(activity, onResult = { ok ->
                            securityStatus = if (ok) "Security check successful." else "Security check cancel ya fail hui."
                        })
                    }) { Text("TEST FINGERPRINT / PIN", color = VexoraColors.Cyan) }
                    TextButton(onClick = {
                        runCatching {
                            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                                Intent(Settings.ACTION_BIOMETRIC_ENROLL)
                            else Intent(Settings.ACTION_SECURITY_SETTINGS)
                            context.startActivity(intent)
                        }.onFailure { securityStatus = "Phone security settings nahi khul sakin." }
                    }) { Text("MANAGE", color = VexoraColors.TextPrimary) }
                }
                Divider(color = VexoraColors.Outline)
                Spacer(Modifier.height(6.dp))
                Text("Direct voice mode", color = VexoraColors.TextPrimary, style = MaterialTheme.typography.titleSmall)
                Text(
                    "OFF — speaker identity verification abhi install nahi. Sirf speech-to-text se awaaz ki pehchan sabit nahi hoti, is liye direct personal commands enable nahi kiye.",
                    color = VexoraColors.TextSecondary,
                    fontSize = 11.sp
                )
            }
        }

        Text("More settings", color = VexoraColors.Cyan, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(vertical = 10.dp))
        listOf(
            "Account" to "Supabase account and session",
            "Voice and language" to "Urdu • Roman Urdu • English",
            "Memory" to "Offline-first saved memories — open from Chat screen",
            "Plugins" to "Plugin Hub — registered phone plugins",
            "Fingerprint lock" to "Android biometric / phone PIN app protection",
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