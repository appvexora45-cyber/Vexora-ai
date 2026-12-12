package com.vexora.assistant

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.os.Build
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.vexora.assistant.core.theme.VexoraColors
import com.vexora.assistant.core.theme.VexoraTheme
import com.vexora.assistant.core.voice.WakeWordService
import com.vexora.assistant.core.voice.DualTtsEngine
import com.vexora.assistant.media.LiveMediaActivity
import com.vexora.assistant.media.VisionFrameStore
import com.vexora.assistant.core.overlay.FloatingOrbService
import com.vexora.assistant.plugins.CommandRouter
import com.vexora.assistant.plugins.OfflineFeaturePolicy
import com.vexora.assistant.plugins.memory.MemoryPlugin
import com.vexora.assistant.plugins.memory.CommandMemoryBrain
import com.vexora.assistant.plugins.memory.MemoryItem
import com.vexora.assistant.plugins.memory.MemorySyncWorker
import com.vexora.assistant.plugins.security.SecurityPlugin
import androidx.work.*
import java.util.concurrent.TimeUnit
import com.vexora.assistant.screens.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONObject
import org.json.JSONArray
import java.time.Instant
import com.vexora.assistant.core.continuity.DeviceContinuityRepository
import com.vexora.assistant.core.continuity.RemoteActionCoordinator
import com.vexora.assistant.core.continuity.ApprovedRemoteActionExecutor
import com.vexora.assistant.core.continuity.Step7BiometricApprovalAdapter
import com.vexora.assistant.core.continuity.SharedPreferencesRemoteActionReplayGuard

private enum class AppScreen { SPLASH, LOGIN, CHAT, SIDEBAR, VOICE, PLUGINS, MEMORY, SETTINGS, CONTINUITY, MEDIA }

class MainActivity : FragmentActivity() {
    private val securityPlugin by lazy { SecurityPlugin(applicationContext) }
    private var secureCommandApproved = false
    private var appUnlocked = false
    private var openingLiveMedia = false
    private var approvedFunctionReply: String? = null
    private lateinit var auth: SupabaseClient
    private val chats = mutableStateListOf<ChatSummary>()
    private val messages = mutableStateListOf<StoredMessage>()
    private val localCommandMessages = mutableMapOf<String, MutableList<StoredMessage>>()
    private var session by mutableStateOf<AuthSession?>(null)
    private var screen by mutableStateOf(AppScreen.SPLASH)
    private var pendingWidgetVoice = false
    private var pendingWakeCommand: String? = null
    private var selectedChatId by mutableStateOf<String?>(null)
    private var authError by mutableStateOf<String?>(null)
    private var chatError by mutableStateOf<String?>(null)
    private var authBusy by mutableStateOf(false)
    private var chatBusy by mutableStateOf(false)
    private var chatGenerationJob: kotlinx.coroutines.Job? = null
    private var attachmentUploadStatus by mutableStateOf<String?>(null)
    private val chatRepository = ChatRepository()
    private val lowDataAiClient by lazy {
        val app = application as VexoraApplication
        com.vexora.assistant.ai.online_engine.LowDataAiClient(
            endpoint = SupabaseConfig.CHAT_FUNCTION,
            model = "gemini-2.5-flash",
            router = app.autoNetworkRouter,
            cache = com.vexora.assistant.ai.online_engine.SharedPreferencesResponseCache(applicationContext),
            apiKey = SupabaseConfig.PUBLISHABLE_KEY,
            tokenProvider = com.vexora.assistant.ai.online_engine.AiTokenProvider {
                auth.currentSession()?.accessToken
            },
            onTrafficMeasured = app.dailyDataBudgetTracker::recordUsage
        )
    }
    private val continuityRepository by lazy { DeviceContinuityRepository(applicationContext) }
    private val continuityDrops = mutableStateListOf<ContinuityDropItem>()
    private val continuityDevices = mutableStateListOf<ContinuityDeviceItem>()
    private var continuityStatus by mutableStateOf("Sign in to use cross-device continuity.")
    private var continuityPairingCode by mutableStateOf<String?>(null)
    private var continuityPairingExpiry by mutableStateOf<String?>(null)
    private var continuityBusy by mutableStateOf(false)
    private val dualTts by lazy { DualTtsEngine(applicationContext) }
    private var voiceOutputEnabled by mutableStateOf(true)
    private var voiceOutputMuted by mutableStateOf(false)
    private var femaleVoicePreferred by mutableStateOf(true)
    private var voiceLanguageTag by mutableStateOf("ur-PK")
    private val aiPrefs by lazy { getSharedPreferences("vexora_ai_settings", MODE_PRIVATE) }
    private var aiDepartment by mutableStateOf("chat")
    private var aiProvider by mutableStateOf("auto")
    private var aiProviderSettings by mutableStateOf<AiProviderSettings?>(null)
    private var aiProviderBusy by mutableStateOf(false)
    private var aiProviderStatus by mutableStateOf("AI provider settings load nahi hui.")
    private var dailyDataBudgetMb by mutableStateOf("")
    private var networkModeOverride by mutableStateOf(com.vexora.assistant.network.router.NetworkModeOverride.AUTO)
    private var dailyDataBudgetStatus by mutableStateOf("Daily data limit optional hai; blank rakhne se limit off rahegi.")
    private var isDefaultAssistant by mutableStateOf(false)
    private val memoryPlugin by lazy { MemoryPlugin(applicationContext) }
    private val commandMemoryBrain by lazy { CommandMemoryBrain(applicationContext, memoryPlugin) }
    private val memoryEntries = mutableStateListOf<MemoryItem>()
    private var memoryQuery by mutableStateOf("")
    private val commandRouter by lazy { CommandRouter(applicationContext, (application as VexoraApplication).pluginRegistry) }
    private var pendingDeviceCommand: String? = null
    private var pendingFunctionReply: String? = null
    private var pendingContactApproval: com.vexora.assistant.plugins.phonecall.ContactMatch? = null
    private val devicePermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val functionReply = pendingFunctionReply
        if (functionReply != null) {
            pendingFunctionReply = null
            if (granted) executeFunctionReply(functionReply)
            else if (functionReply.contains("send_sms") || functionReply.contains("place_call") || functionReply.contains("call_contact")) {
                chatError = "Permission nahi mili; safe Dialer ya SMS composer fallback use kar raha hoon."
                executeFunctionReply(functionReply, skipPermissionCheck = true)
            } else {
                chatError = "Device action ke liye permission allow nahi hui."
                chatBusy = false
            }
            return@registerForActivityResult
        }
        val command = pendingDeviceCommand
        pendingDeviceCommand = null
        if (granted && command != null) sendMessage(command)
        else if (!granted && command != null && isPhoneOrSmsCommand(command)) {
            chatError = "Permission nahi mili; safe Dialer ya SMS composer fallback use kar raha hoon."
            sendMessage(command, skipPermissionCheck = true)
        } else if (!granted) chatError = "Is command ke liye permission zaroori hai. Settings se permission allow karein."
    }
    private val continuityMediaPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) uploadContinuityMedia(uri)
    }
    private val backgroundPrefs by lazy { getSharedPreferences("vexora_background_controls", MODE_PRIVATE) }
    private var wakeWordEnabled by mutableStateOf(false)
    private var wakeWordCommandInProgress = false
    private var floatingOrbEnabled by mutableStateOf(false)
    private var recordingActive by mutableStateOf(false)
    private var latestGeneratedMediaPath by mutableStateOf<String?>(null)
    private var latestGeneratedMediaName by mutableStateOf<String?>(null)
    private var latestGeneratedMediaMime by mutableStateOf<String?>(null)
    private var backgroundReplyReceiverRegistered = false
    private val backgroundReplyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val command = intent?.getStringExtra(WakeWordService.EXTRA_BACKGROUND_COMMAND).orEmpty()
            val reply = intent?.getStringExtra(WakeWordService.EXTRA_BACKGROUND_REPLY).orEmpty()
            appendBackgroundVoiceReply(command, reply)
        }
    }
    private var pendingOrbPermission = false

    private val assistantRoleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { refreshAssistantRoleState() }

    private val wakePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants[Manifest.permission.RECORD_AUDIO] == true) startWakeWordService()
        else wakeWordEnabled = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        refreshAssistantRoleState()
        pendingWidgetVoice = intent?.getBooleanExtra("vexora_widget_voice", false) == true
        pendingWakeCommand = consumeWakeWordCommand(intent)
        auth = SupabaseClient(applicationContext)
        scheduleMemorySync()
        voiceLanguageTag = backgroundPrefs.getString("voice_language_tag", "ur-PK") ?: "ur-PK"
        voiceOutputEnabled = backgroundPrefs.getBoolean("voice_output_enabled", true)
        voiceOutputMuted = backgroundPrefs.getBoolean("voice_output_muted", false)
        dualTts.setEnabled(voiceOutputEnabled)
        dualTts.setMuted(voiceOutputMuted)
        dualTts.setLanguageTag(voiceLanguageTag)
        femaleVoicePreferred = backgroundPrefs.getBoolean("female_voice_preferred", true)
        dualTts.setFemaleVoicePreferred(femaleVoicePreferred)
        aiDepartment = aiPrefs.getString("department", "chat") ?: "chat"
        aiProvider = aiPrefs.getString("provider", "auto") ?: "auto"
        networkModeOverride = runCatching {
            com.vexora.assistant.network.router.NetworkModeOverride.valueOf(backgroundPrefs.getString("network_mode_override", "AUTO") ?: "AUTO")
        }.getOrDefault(com.vexora.assistant.network.router.NetworkModeOverride.AUTO)
        (application as VexoraApplication).autoNetworkRouter.setOverride(networkModeOverride)
        wakeWordEnabled = backgroundPrefs.getBoolean("wake_word_enabled", false)
        floatingOrbEnabled = backgroundPrefs.getBoolean("floating_orb_enabled", false)
        recordingActive = getSharedPreferences("vexora_recorder_state", MODE_PRIVATE).getBoolean("recording_active", false)
        latestGeneratedMediaPath = backgroundPrefs.getString("latest_generated_media_path", null)
        latestGeneratedMediaName = backgroundPrefs.getString("latest_generated_media_name", null)
        latestGeneratedMediaMime = backgroundPrefs.getString("latest_generated_media_mime", null)
        if (wakeWordEnabled && !backgroundPrefs.getBoolean("wake_word_paused", false) && !recordingActive &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startWakeWordService()
        }
        if (floatingOrbEnabled && Settings.canDrawOverlays(this)) startFloatingOrbService()
        session = auth.currentSession()
        dailyDataBudgetMb = (application as VexoraApplication).dailyDataBudgetTracker.dailyLimitBytes()
            .takeIf { it > 0L }?.let { (it / (1024L * 1024L)).toString() }.orEmpty()
        setContent {
            VexoraTheme {
                val connectivityMode by (application as VexoraApplication).connectivityMonitor.mode.collectAsState()
                val networkDecision by (application as VexoraApplication).networkDecision.collectAsState()
                Surface(Modifier.fillMaxSize(), color = VexoraColors.Background) {
                    BackHandler(enabled = screen != AppScreen.CHAT && screen != AppScreen.SPLASH) {
                        screen = when (screen) {
                            AppScreen.SIDEBAR -> AppScreen.CHAT
                            AppScreen.VOICE, AppScreen.PLUGINS, AppScreen.MEMORY, AppScreen.MEDIA -> AppScreen.CHAT
                            AppScreen.CONTINUITY -> AppScreen.SETTINGS
                            AppScreen.SETTINGS -> AppScreen.SIDEBAR
                            AppScreen.LOGIN -> AppScreen.SPLASH
                            else -> AppScreen.CHAT
                        }
                    }
                    when (screen) {
                        AppScreen.SPLASH -> SplashScreen {
                            val continueIntoApp = {
                                appUnlocked = true
                                VisionFrameStore.setPaused(false)
                                if (session == null) screen = AppScreen.LOGIN
                                else restoreSession()
                            }
                            if (securityPlugin.isAppLockEnabled() && !appUnlocked) {
                                authenticateSensitiveAction { continueIntoApp() }
                            } else continueIntoApp()
                        }
                        AppScreen.LOGIN -> LoginScreen(
                            error = authError,
                            loading = authBusy,
                            onLogin = ::login,
                            onOAuth = ::startOAuth
                        )
                        AppScreen.CHAT -> ChatScreen(
                            email = session?.email ?: "VEXORA user",
                            messages = messages,
                            busy = chatBusy,
                            error = chatError,
                            onMenu = { loadChats() },
                            onVoice = { if (wakeWordEnabled) stopService(Intent(this, WakeWordService::class.java)); screen = AppScreen.VOICE },
                            onPlugins = { screen = AppScreen.PLUGINS },
                            onMemory = ::openMemory,
                            onLiveMedia = { if (session == null) screen = AppScreen.LOGIN else requestLiveMediaAccess() },
                            onSend = ::sendMessage,
                            onStopAutomation = {
                                val generation = chatGenerationJob
                                if (generation?.isActive == true) {
                                    generation.cancel()
                                    chatBusy = false
                                    chatError = null
                                } else {
                                    chatError = if (commandRouter.cancelScreenAutomation()) "Screen automation stop kar di ja rahi hai." else "Koi active generation ya screen automation nahi hai."
                                }
                            },
                            onNewChat = { chatGenerationJob?.cancel(); chatBusy = false; selectedChatId = null; messages.clear(); chatError = null },
                            recordingActive = recordingActive,
                            connectivityMode = networkDecision?.mode?.name ?: connectivityMode.name,
                            aiDepartment = aiDepartment,
                            aiProvider = aiProvider,
                            onAISelection = ::updateAiSelection,
                            onMedia = { screen = AppScreen.MEDIA },
                            generatedMediaPath = latestGeneratedMediaPath,
                            generatedMediaName = latestGeneratedMediaName,
                            generatedMediaMime = latestGeneratedMediaMime,
                            recentChats = chats,
                            onOpenChat = { chatGenerationJob?.cancel(); chatBusy = false; openChat(it) },
                            onSettings = { screen = AppScreen.SETTINGS },
                            onAttachmentSelected = { uri, name, mime, prompt -> sendChatAttachment(uri, name, mime, prompt) },
                            onLoadAttachment = { objectPath -> withContext(Dispatchers.IO) { continuityRepository.downloadPrivateMedia(auth.validSession(), objectPath) } },
                            attachmentStatus = attachmentUploadStatus,
                            onNetworkModeToggle = {
                                val next = if (networkModeOverride == com.vexora.assistant.network.router.NetworkModeOverride.OFFLINE)
                                    com.vexora.assistant.network.router.NetworkModeOverride.LOW_DATA_ONLINE
                                else com.vexora.assistant.network.router.NetworkModeOverride.OFFLINE
                                updateNetworkModeOverride(next.name)
                            }
                        )
                        AppScreen.MEDIA -> MediaStudioScreen(
                            onBack = { screen = AppScreen.CHAT },
                            onGeneratedMedia = { path, name, mime ->
                                latestGeneratedMediaPath = path
                                latestGeneratedMediaName = name
                                latestGeneratedMediaMime = mime
                                val mediaTime = java.time.Instant.now().toString()
                                messages.add(StoredMessage("generated-media-$mediaTime", selectedChatId ?: "media-local", "assistant", "Generated media: $name", mediaTime))
                                backgroundPrefs.edit()
                                    .putString("latest_generated_media_path", path)
                                    .putString("latest_generated_media_name", name)
                                    .putString("latest_generated_media_mime", mime)
                                    .apply()
                                screen = AppScreen.CHAT
                            }
                        )
                        AppScreen.SIDEBAR -> SidebarScreen(
                            chats = chats,
                            onBack = { screen = AppScreen.CHAT },
                            onPlugins = { screen = AppScreen.PLUGINS },
                            onMemory = ::openMemory,
                            onSettings = { screen = AppScreen.SETTINGS },
                            onNewChat = { selectedChatId = null; messages.clear(); screen = AppScreen.CHAT },
                            onOpenChat = ::openChat,
                            onRenameChat = ::renameChat,
                            onDeleteChat = ::deleteChat
                        )
                        AppScreen.VOICE -> VoiceScreen(
                            languageTag = voiceLanguageTag,
                            onClose = {
                                screen = AppScreen.CHAT
                                if ((application as VexoraApplication).pluginRegistry.isEnabled("phone.assistant_presence")) resumeWakeWordServiceIfAllowed()
                            },
                            onCommand = { command ->
                                screen = AppScreen.CHAT
                                handleVoiceCommand(command)
                            },
                            onPresenceState = { mode ->
                                if (floatingOrbEnabled && Settings.canDrawOverlays(this) && (application as VexoraApplication).pluginRegistry.isEnabled("phone.assistant_presence")) {
                                    startService(
                                        Intent(this, FloatingOrbService::class.java)
                                            .setAction(FloatingOrbService.ACTION_SET_STATE)
                                            .putExtra(FloatingOrbService.EXTRA_STATE, mode)
                                    )
                                }
                            }
                        )
                        AppScreen.PLUGINS -> PluginsHubScreen(
                            registry = (application as VexoraApplication).pluginRegistry,
                            hybridManager = (application as VexoraApplication).hybridPluginManager,
                            appContext = applicationContext,
                            onBack = { screen = AppScreen.CHAT }
                        )
                        AppScreen.MEMORY -> MemoryScreen(
                            entries = memoryEntries,
                            onBack = { screen = AppScreen.CHAT },
                            onSearch = { memoryQuery = it; loadMemory(it) },
                            onEdit = ::editMemory,
                            onDelete = ::deleteMemory,
                            onDeleteAll = ::deleteAllMemories,
                            onSync = ::syncMemories
                        )
                        AppScreen.SETTINGS -> SettingsScreen(
                            onBack = { screen = AppScreen.SIDEBAR },
                            onLogout = ::logout,
                            isDefaultAssistant = isDefaultAssistant,
                            onSetDefaultAssistant = ::requestDefaultAssistantRole,
                            wakeWordEnabled = wakeWordEnabled,
                            floatingOrbEnabled = floatingOrbEnabled,
                            onWakeWordChange = ::updateWakeWordEnabled,
                            onFloatingOrbChange = ::updateFloatingOrbEnabled,
                            voiceOutputEnabled = voiceOutputEnabled,
                            voiceOutputMuted = voiceOutputMuted,
                            femaleVoicePreferred = femaleVoicePreferred,
                            onFemaleVoicePreferenceChange = { preferred ->
                                femaleVoicePreferred = preferred
                                backgroundPrefs.edit().putBoolean("female_voice_preferred", preferred).apply()
                                dualTts.setFemaleVoicePreferred(preferred)
                            },
                            voiceLanguageTag = voiceLanguageTag,
                            onVoiceLanguageChange = { tag ->
                                voiceLanguageTag = tag
                                backgroundPrefs.edit().putString("voice_language_tag", tag).apply()
                                dualTts.setLanguageTag(tag)
                            },
                            onVoiceOutputEnabledChange = { enabled ->
                                voiceOutputEnabled = enabled
                                backgroundPrefs.edit().putBoolean("voice_output_enabled", enabled).apply()
                                dualTts.setEnabled(enabled)
                            },
                            onVoiceOutputMutedChange = { muted ->
                                voiceOutputMuted = muted
                                backgroundPrefs.edit().putBoolean("voice_output_muted", muted).apply()
                                dualTts.setMuted(muted)
                            },
                            onVoiceOutputStop = { dualTts.stop() },
                            onContinuity = { screen = AppScreen.CONTINUITY; refreshContinuityData() },
                            aiProviderSettings = aiProviderSettings,
                            aiProviderBusy = aiProviderBusy,
                            aiProviderStatus = aiProviderStatus,
                            onLoadAiProviderSettings = ::loadAiProviderSettings,
                            onSaveAiProviderSettings = ::saveAiProviderSettings,
                            networkModeOverride = networkModeOverride.name,
                            onNetworkModeChange = ::updateNetworkModeOverride,
                            dailyDataBudgetMb = dailyDataBudgetMb,
                            dailyDataBudgetStatus = dailyDataBudgetStatus,
                            dailyDataUsageSummary = dailyDataUsageSummary(),
                            onSaveDailyDataBudget = ::saveDailyDataBudget
                        )
                        AppScreen.CONTINUITY -> ContinuityScreen(
                            pairingCode = continuityPairingCode, pairingExpiry = continuityPairingExpiry,
                            drops = continuityDrops, devices = continuityDevices, status = continuityStatus, busy = continuityBusy,
                            onBack = { screen = AppScreen.SETTINGS },
                            onCreatePairingCode = ::createContinuityPairingCode,
                            onPair = ::pairContinuityDevice, onSendDrop = ::sendContinuityDrop,
                            onRefresh = ::refreshContinuityData, onMarkDelivered = ::markContinuityDropDelivered,
                            onRevoke = ::revokeContinuityDevice, onCheckRemoteActions = ::dispatchContinuityRemoteActions,
                            onRequestRemoteAction = ::requestContinuityRemoteAction,
                            onPickMedia = { continuityMediaPicker.launch(arrayOf("image/*", "audio/*", "video/*")) },
                            onOpenMedia = ::downloadContinuityMedia
                        )
                    }
                }
            }
        }
        handleCallback(intent)
        if (intent?.getBooleanExtra(EXTRA_OPEN_LIVE_MEDIA, false) == true) {
            if (session == null) screen = AppScreen.LOGIN else requestLiveMediaAccess()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshAssistantRoleState()
        if (openingLiveMedia) {
            openingLiveMedia = false
            if (securityPlugin.isAppLockEnabled()) {
                appUnlocked = false
                VisionFrameStore.setPaused(true)
                screen = AppScreen.SPLASH
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (!backgroundReplyReceiverRegistered) {
            val filter = IntentFilter(WakeWordService.ACTION_BACKGROUND_REPLY)
            androidx.core.content.ContextCompat.registerReceiver(
                this,
                backgroundReplyReceiver,
                filter,
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
            )
            backgroundReplyReceiverRegistered = true
        }
        consumePendingBackgroundVoiceReply()
    }

    override fun onStop() {
        if (backgroundReplyReceiverRegistered) {
            runCatching { unregisterReceiver(backgroundReplyReceiver) }
            backgroundReplyReceiverRegistered = false
        }
        super.onStop()
        if (securityPlugin.isAppLockEnabled() && screen != AppScreen.LOGIN && !openingLiveMedia) {
            appUnlocked = false
            VisionFrameStore.setPaused(true)
            screen = AppScreen.SPLASH
        }
    }

    private fun consumePendingBackgroundVoiceReply() {
        val command = backgroundPrefs.getString("background_voice_command", null)
        val reply = backgroundPrefs.getString("background_voice_reply", null)
        if (!command.isNullOrBlank() && !reply.isNullOrBlank()) {
            appendBackgroundVoiceReply(command, reply)
            backgroundPrefs.edit()
                .remove("background_voice_command")
                .remove("background_voice_reply")
                .apply()
        }
    }

    private fun appendBackgroundVoiceReply(command: String, reply: String) {
        if (command.isBlank() || reply.isBlank()) return
        val now = Instant.now().toString()
        val chatId = backgroundPrefs.getString("background_voice_chat_id", null)
            ?: selectedChatId ?: "background-voice"
        selectedChatId = chatId
        if (messages.none { it.content == command && it.role == "user" && it.chatId == chatId }) {
            messages.clear()
            messages.add(StoredMessage("background-user-$now", chatId, "user", command, now))
            messages.add(StoredMessage("background-assistant-$now", chatId, "assistant", reply, now))
        }
        loadChats()
        backgroundPrefs.edit()
            .remove("background_voice_command")
            .remove("background_voice_reply")
            .apply()
    }

    private fun consumeWakeWordCommand(intent: Intent?): String? {
        val command = intent?.getStringExtra(WakeWordService.EXTRA_WAKE_COMMAND)?.takeIf { it.isNotBlank() } ?: return null
        val supplied = intent.getStringExtra(WakeWordService.EXTRA_WAKE_COMMAND_TOKEN)
        val expected = backgroundPrefs.getString("wake_command_token", null)
        if (supplied.isNullOrBlank() || expected.isNullOrBlank() || supplied != expected) return null
        backgroundPrefs.edit().remove("wake_command_token").apply()
        return command
    }

    private fun refreshAssistantRoleState() {
        isDefaultAssistant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val manager = getSystemService(RoleManager::class.java)
            manager?.isRoleAvailable(RoleManager.ROLE_ASSISTANT) == true &&
                manager.isRoleHeld(RoleManager.ROLE_ASSISTANT)
        } else false
    }

    private fun requestDefaultAssistantRole() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            runCatching { startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
                .onFailure { chatError = "Default apps settings nahi khul sakin." }
            return
        }
        val manager = getSystemService(RoleManager::class.java)
        if (manager == null || !manager.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
            chatError = "Is Android version/device par default assistant role available nahi."
            return
        }
        if (manager.isRoleHeld(RoleManager.ROLE_ASSISTANT)) {
            isDefaultAssistant = true
            return
        }
        assistantRoleLauncher.launch(manager.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val wakeCommand = consumeWakeWordCommand(intent)
        if (wakeCommand != null) {
            pendingWakeCommand = wakeCommand
            if (screen == AppScreen.CHAT && session != null && (!securityPlugin.isAppLockEnabled() || appUnlocked)) {
                dispatchPendingWakeCommand()
            } else if (securityPlugin.isAppLockEnabled() && !appUnlocked) {
                screen = AppScreen.SPLASH
            } else if (session == null) {
                screen = AppScreen.LOGIN
            } else {
                restoreSession()
            }
        } else if (intent.getBooleanExtra(EXTRA_OPEN_LIVE_MEDIA, false)) {
            if (session == null) screen = AppScreen.LOGIN else requestLiveMediaAccess()
        } else if (intent.getBooleanExtra("vexora_widget_voice", false) || intent.getBooleanExtra(WakeWordService.EXTRA_OPEN_VOICE, false)) {
            pendingWidgetVoice = true
            when {
                session == null -> screen = AppScreen.LOGIN
                securityPlugin.isAppLockEnabled() && !appUnlocked -> screen = AppScreen.SPLASH
                else -> { pendingWidgetVoice = false; screen = AppScreen.VOICE }
            }
        }
        handleCallback(intent)
    }

    private fun handleCallback(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme == "vexora" && uri.host == "auth") {
            authBusy = true
            lifecycleScope.launch {
                try {
                    val signedIn = withContext(Dispatchers.IO) { auth.handleOAuthCallback(uri) }
                    session = signedIn
                    authError = null
                    screen = if (pendingWidgetVoice) { pendingWidgetVoice = false; AppScreen.VOICE } else AppScreen.CHAT
                    loadChats()
                    restoreContinuitySession()
                    loadAiProviderSettings()
                } catch (e: Exception) {
                    authError = e.message ?: "Google/GitHub login mukammal nahi hua."
                    screen = AppScreen.LOGIN
                } finally { authBusy = false }
            }
        }
    }

    private fun restoreSession() {
        authBusy = true
        lifecycleScope.launch {
            try {
                session = withContext(Dispatchers.IO) { auth.validSession() }
                screen = if (pendingWidgetVoice) { pendingWidgetVoice = false; AppScreen.VOICE } else AppScreen.CHAT
                loadChats()
                restoreContinuitySession()
                loadAiProviderSettings()
                dispatchPendingWakeCommand()
            } catch (error: Exception) {
                val rejectedRefresh = (error as? SupabaseHttpException)?.isRefreshTokenRejected == true
                if (rejectedRefresh) {
                    commandMemoryBrain.shortTerm.clear()
                    withContext(Dispatchers.IO) { auth.signOut() }
                    session = null
                    localCommandMessages.clear()
                    screen = AppScreen.LOGIN
                } else {
                    val cachedSession = auth.currentSession()
                    if (cachedSession != null) {
                        session = cachedSession
                        screen = if (pendingWidgetVoice) { pendingWidgetVoice = false; AppScreen.VOICE } else AppScreen.CHAT
                        chatError = "Internet ya Supabase server available nahi. Aap offline mode mein kaam jari rakh sakte hain."
                        dispatchPendingWakeCommand()
                    } else {
                        session = null
                        screen = AppScreen.LOGIN
                    }
                }
            } finally { authBusy = false }
        }
    }

    private fun login(email: String, password: String) {
        if (authBusy) return
        authBusy = true
        authError = null
        lifecycleScope.launch {
            try {
                val signedIn = withContext(Dispatchers.IO) { auth.signIn(email, password) }
                session = signedIn
                screen = if (pendingWidgetVoice) { pendingWidgetVoice = false; AppScreen.VOICE } else AppScreen.CHAT
                loadChats()
                restoreContinuitySession()
                loadAiProviderSettings()
                dispatchPendingWakeCommand()
            } catch (e: Exception) {
                authError = e.message ?: "Login nahi ho saka. Dobara koshish karein."
            } finally { authBusy = false }
        }
    }

    private fun startOAuth(provider: String) {
        runCatching { auth.startOAuth(provider) }
            .onFailure { authError = it.message ?: "Browser login shuru nahi ho saka." }
    }

    private fun updateWakeWordEnabled(enabled: Boolean) {
        if (enabled && !(application as VexoraApplication).pluginRegistry.isEnabled("phone.assistant_presence")) {
            wakeWordEnabled = false
            chatError = "Assistant Presence plugin disabled hai. Plugins Hub mein enable karein."
            return
        }
        if (!enabled) {
            stopService(Intent(this, WakeWordService::class.java))
            wakeWordEnabled = false
            backgroundPrefs.edit().putBoolean("wake_word_enabled", false).apply()
            return
        }
        val permissions = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = permissions.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) wakePermissionLauncher.launch(missing.toTypedArray())
        else startWakeWordService()
    }

    private fun startWakeWordService() {
        val service = Intent(this, WakeWordService::class.java).setAction(WakeWordService.ACTION_RESUME)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(service) else startService(service)
        wakeWordEnabled = true
        backgroundPrefs.edit().putBoolean("wake_word_enabled", true).apply()
    }

    private fun resumeWakeWordServiceIfAllowed() {
        if (!wakeWordEnabled || recordingActive) return
        val service = Intent(this, WakeWordService::class.java).setAction(WakeWordService.ACTION_RESUME_AFTER_COMMAND)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(service) else startService(service)
    }

    private fun finishWakeWordCommand() {
        if (!wakeWordCommandInProgress) return
        wakeWordCommandInProgress = false
        resumeWakeWordServiceIfAllowed()
    }

    private fun updateFloatingOrbEnabled(enabled: Boolean) {
        if (enabled && !(application as VexoraApplication).pluginRegistry.isEnabled("phone.assistant_presence")) {
            floatingOrbEnabled = false
            chatError = "Assistant Presence plugin disabled hai. Plugins Hub mein enable karein."
            return
        }
        if (!enabled) {
            stopService(Intent(this, FloatingOrbService::class.java))
            floatingOrbEnabled = false
            backgroundPrefs.edit().putBoolean("floating_orb_enabled", false).apply()
            return
        }
        if (Settings.canDrawOverlays(this)) startFloatingOrbService()
        else {
            pendingOrbPermission = true
            val permissionIntent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            runCatching { startActivityForResult(permissionIntent, ORB_PERMISSION_REQUEST) }
                .onFailure {
                    pendingOrbPermission = false
                    floatingOrbEnabled = false
                    chatError = "Is Android version par overlay permission screen available nahi. Floating orb band rahega; chat aur voice features normal kaam karenge."
                }
        }
    }

    private fun startFloatingOrbService() {
        startService(Intent(this, FloatingOrbService::class.java))
        floatingOrbEnabled = true
        pendingOrbPermission = false
        backgroundPrefs.edit().putBoolean("floating_orb_enabled", true).apply()
    }

    @Deprecated("Deprecated by Android; retained for the system overlay permission result.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (securityPlugin.onActivityResult(requestCode, resultCode)) return
        if (requestCode == ORB_PERMISSION_REQUEST && pendingOrbPermission) {
            if (Settings.canDrawOverlays(this)) startFloatingOrbService()
            else {
                pendingOrbPermission = false
                floatingOrbEnabled = false
                chatError = "Overlay access allow nahi hui. Floating orb disabled rahega; baqi VEXORA features available hain."
            }
        }
    }

    private fun restoreContinuitySession() {
        if (session == null) return
        lifecycleScope.launch {
            try {
                val active = withContext(Dispatchers.IO) { auth.validSession() }
                val snapshot = withContext(Dispatchers.IO) { continuityRepository.latestSessionState(active) } ?: return@launch
                val remoteMood = snapshot.optString("mood").takeIf { it.isNotBlank() && it != "null" }
                val persona = (application as VexoraApplication).pluginRegistry.find("assistant.persona") as? com.vexora.assistant.plugins.persona.PersonaPlugin
                remoteMood?.let { persona?.executeLocal("set_mood", mapOf("mood" to it)) }
                val remoteChatId = snapshot.optString("active_chat_id").takeIf { it.isNotBlank() && it != "null" }
                if (remoteChatId != null) {
                    val existing = withContext(Dispatchers.IO) { chatRepository.listChats(active) }
                    if (existing.any { it.id == remoteChatId }) {
                        openChat(remoteChatId)
                        return@launch
                    }
                }
                val version = snapshot.optLong("version", 0L)
                val prefs = getSharedPreferences("vexora_continuity", MODE_PRIVATE)
                val importedVersionKey = "last_imported_session_version_" + active.userId
                if (version <= prefs.getLong(importedVersionKey, 0L)) return@launch
                val remoteMessages = snapshot.optJSONArray("messages") ?: JSONArray()
                if (remoteMessages.length() == 0) return@launch
                val importedChat = withContext(Dispatchers.IO) {
                    val chat = chatRepository.createChat(active, "Continued from another device")
                    for (index in 0 until remoteMessages.length()) {
                        val item = remoteMessages.optJSONObject(index) ?: continue
                        val role = item.optString("role")
                        val content = item.optString("content")
                        if (role in setOf("user", "assistant") && content.isNotBlank() && content.length <= 12_000) {
                            chatRepository.addMessage(active, chat.id, role, content)
                        }
                    }
                    chat to chatRepository.listMessages(active, chat.id)
                }
                selectedChatId = importedChat.first.id
                messages.clear()
                messages.addAll(importedChat.second)
                prefs.edit().putLong(importedVersionKey, version).apply()
                continuityStatus = "Continued a session from another VEXORA device."
            } catch (error: Exception) {
                continuityStatus = "Shared session restore pending: " + (error.message ?: "network unavailable")
            }
        }
    }

    private fun syncContinuitySession(chatId: String, chatMessages: List<StoredMessage>) {
        val snapshot = JSONArray()
        chatMessages.takeLast(50).forEach { message ->
            if (message.role !in setOf("user", "assistant")) return@forEach
            if (message.content.length > 2000 ||
                runCatching { com.vexora.assistant.core.continuity.ContinuityPayloadPolicy.payload("command", message.content) }.isFailure
            ) return@forEach
            snapshot.put(JSONObject()
                .put("id", message.id)
                .put("role", message.role)
                .put("content", message.content)
                .put("created_at", message.createdAt))
        }
        lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val persona = (application as VexoraApplication).pluginRegistry.find("assistant.persona") as? com.vexora.assistant.plugins.persona.PersonaPlugin
                    continuityRepository.syncSessionState(auth.validSession(), chatId, snapshot, persona?.currentMoodName())
                }
            }.onFailure { continuityStatus = "Session sync pending: " + (it.message ?: "network unavailable") }
        }
    }

    private fun dailyDataUsageSummary(): String {
        val tracker = (application as VexoraApplication).dailyDataBudgetTracker
        val used = tracker.usageBytesToday()
        val limit = tracker.dailyLimitBytes()
        val remaining = tracker.remainingPercent()
        fun format(bytes: Long): String = when {
            bytes >= 1024L * 1024L * 1024L -> String.format(java.util.Locale.ROOT, "%.1f GiB", bytes / (1024.0 * 1024.0 * 1024.0))
            bytes >= 1024L * 1024L -> String.format(java.util.Locale.ROOT, "%.1f MiB", bytes / (1024.0 * 1024.0))
            bytes >= 1024L -> String.format(java.util.Locale.ROOT, "%.1f KiB", bytes / 1024.0)
            else -> "$bytes B"
        }
        return if (limit > 0L) {
            "AI traffic today ${format(used)} / ${format(limit)} • ${remaining ?: 0}% remaining"
        } else {
            "AI traffic today ${format(used)} • no daily limit configured"
        }
    }

    private fun saveDailyDataBudget(value: String) {
        val tracker = (application as VexoraApplication).dailyDataBudgetTracker
        val megabytes = value.trim().toLongOrNull()
        if (value.isBlank() || megabytes == 0L) {
            tracker.setDailyLimitBytes(0L)
            dailyDataBudgetMb = ""
            dailyDataBudgetStatus = "Daily data limit off kar di gayi."
            return
        }
        if (megabytes == null || megabytes !in 1L..1_000_000L) {
            dailyDataBudgetStatus = "Limit 1 se 1,000,000 MB ke darmiyan dein, ya blank chhor dein."
            return
        }
        tracker.setDailyLimitBytes(megabytes * 1024L * 1024L)
        dailyDataBudgetMb = megabytes.toString()
        dailyDataBudgetStatus = "Daily AI data budget ${megabytes} MB save ho gaya."
    }
    private fun loadAiProviderSettings() {
        if (aiProviderBusy) return
        aiProviderBusy = true
        lifecycleScope.launch {
            try {
                val settings = withContext(Dispatchers.IO) { auth.getAiProviderSettings() }
                aiProviderSettings = settings
                if (settings.storageAvailable) {
                    aiDepartment = if (settings.department == "coding") "coding" else "chat"
                    aiProvider = settings.preferredProvider
                    aiPrefs.edit().putString("department", aiDepartment).putString("provider", aiProvider).apply()
                }
                aiProviderStatus = if (settings.storageAvailable) {
                    "AI department aur provider preferences Supabase par securely save hongi."
                } else {
                    "Provider list load hui, lekin Supabase preference storage abhi configure nahi."
                }
            } catch (error: Exception) {
                aiProviderStatus = error.message ?: "AI provider settings load nahi ho sakin."
            } finally {
                aiProviderBusy = false
            }
        }
    }

    private fun saveAiProviderSettings(department: String, provider: String) {
        if (aiProviderBusy) return
        aiProviderBusy = true
        lifecycleScope.launch {
            try {
                val saved = withContext(Dispatchers.IO) {
                    auth.saveAiProviderSettings(department, provider)
                }
                if (!saved.optBoolean("saved")) {
                    throw IllegalStateException(saved.optString("error").ifBlank { "AI provider settings save nahi hui." })
                }
                val refreshed = withContext(Dispatchers.IO) { auth.getAiProviderSettings() }
                aiProviderSettings = refreshed
                aiProviderStatus = "AI department aur provider selection save ho gayi."
            } catch (error: Exception) {
                aiProviderStatus = error.message ?: "AI provider settings save nahi ho sakin."
            } finally {
                aiProviderBusy = false
            }
        }
    }

    private fun createContinuityPairingCode() {
        if (continuityBusy) return
        continuityBusy = true
        lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { continuityRepository.createPairingCode(auth.validSession()) }
                continuityPairingCode = result.first
                continuityPairingExpiry = Instant.ofEpochMilli(result.second).toString()
                continuityStatus = "Pairing code ready. Use it on the other signed-in device within five minutes."
            } catch (error: Exception) {
                continuityStatus = error.message ?: "Pairing code could not be created."
            } finally { continuityBusy = false; if (screen == AppScreen.CONTINUITY) refreshContinuityData() }
        }
    }

    private fun pairContinuityDevice(code: String) {
        if (continuityBusy) return
        continuityBusy = true
        lifecycleScope.launch {
            try {
                val paired = withContext(Dispatchers.IO) { continuityRepository.pairWithCode(auth.validSession(), code) }
                continuityStatus = if (paired) "Device successfully paired." else "Pairing code invalid, expired, or already used."
            } catch (error: Exception) {
                continuityStatus = error.message ?: "Device pairing failed."
            } finally { continuityBusy = false; if (screen == AppScreen.CONTINUITY) refreshContinuityData() }
        }
    }

    private fun sendContinuityDrop(kind: String, value: String) {
        if (continuityBusy) return
        continuityBusy = true
        lifecycleScope.launch {
            try {
                val queued = withContext(Dispatchers.IO) { continuityRepository.sendDrop(auth.validSession(), kind, value) }
                continuityStatus = if (queued) "Drop sent or safely queued for offline replay." else "Drop could not be sent."
            } catch (error: Exception) {
                continuityStatus = error.message ?: "Drop send failed."
            } finally { continuityBusy = false; if (screen == AppScreen.CONTINUITY) refreshContinuityData() }
        }
    }

    private fun uploadContinuityMedia(uri: Uri) {
        if (continuityBusy) return
        continuityBusy = true
        lifecycleScope.launch {
            try {
                val mime = contentResolver.getType(uri) ?: throw IllegalArgumentException("Selected file type could not be identified.")
                val kind = when {
                    mime.startsWith("image/") -> "image"
                    mime.startsWith("audio/") -> "voice"
                    mime.startsWith("video/") -> "video"
                    else -> throw IllegalArgumentException("Choose an image, audio recording, or video.")
                }
                val bytes = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use { input ->
                        val output = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > 100 * 1024 * 1024) throw IllegalArgumentException("Media must be 100 MB or smaller.")
                            output.write(buffer, 0, count)
                        }
                        output.toByteArray()
                    } ?: throw IllegalStateException("Selected media could not be opened.")
                }
                val active = withContext(Dispatchers.IO) { auth.validSession() }
                val uploaded = withContext(Dispatchers.IO) { continuityRepository.uploadPrivateMedia(active, bytes, mime) }
                if (uploaded.optBoolean("queued")) {
                    continuityStatus = "Private media encrypted and queued on this device. It will upload after reconnect."
                    return@launch
                }
                val objectPath = uploaded.getString("object_path")
                withContext(Dispatchers.IO) { continuityRepository.sendPrivateMediaDrop(active, kind, objectPath, mime) }
                continuityStatus = "Private $kind media uploaded and shared with your active devices."
            } catch (error: Exception) {
                continuityStatus = error.message ?: "Private media upload failed."
            } finally {
                continuityBusy = false
                if (screen == AppScreen.CONTINUITY) refreshContinuityData()
            }
        }
    }

    private fun downloadContinuityMedia(objectPath: String, mimeType: String) {
        if (continuityBusy) return
        continuityBusy = true
        attachmentUploadStatus = "Preparing private media download…"
        lifecycleScope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) {
                    continuityRepository.downloadPrivateMedia(auth.validSession(), objectPath)
                }
                val extension = when (mimeType) {
                    "image/jpeg" -> "jpg"
                    "image/png" -> "png"
                    "image/webp" -> "webp"
                    "audio/webm" -> "webm"
                    "audio/mp4" -> "m4a"
                    "audio/mpeg" -> "mp3"
                    "video/webm" -> "webm"
                    else -> "mp4"
                }
                val mediaDir = java.io.File(cacheDir, "continuity-media").apply { mkdirs() }
                val file = java.io.File(mediaDir, "vexora-private-media-${System.currentTimeMillis()}.$extension")
                withContext(Dispatchers.IO) { file.writeBytes(bytes) }
                val contentUri = androidx.core.content.FileProvider.getUriForFile(
                    this@MainActivity, packageName + ".fileprovider", file
                )
                val view = Intent(Intent.ACTION_VIEW).setDataAndType(contentUri, mimeType)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (view.resolveActivity(packageManager) != null) startActivity(view)
                else continuityStatus = "Media downloaded to the app cache; no compatible viewer is installed."
            } catch (error: Exception) {
                continuityStatus = error.message ?: "Private media download failed."
            } finally { continuityBusy = false }
        }
    }

    private fun refreshContinuityData() {
        if (session == null || continuityBusy) return
        continuityBusy = true
        lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val active = auth.validSession()
                    continuityRepository.flushOfflinePrivateMedia(active)
                    continuityRepository.flushOfflineDrops(active)
                    val inbox = continuityRepository.inbox(active)
                    val devices = continuityRepository.devices(active)
                    inbox to devices
                }
                continuityDrops.clear()
                for (i in 0 until result.first.length()) {
                    val item = result.first.optJSONObject(i) ?: continue
                    val payload = item.optJSONObject("payload") ?: JSONObject()
                    val content = payload.optString("text").ifBlank { payload.optString("url") }
                    continuityDrops.add(ContinuityDropItem(
                        item.optString("id"), item.optString("kind"), content,
                        item.optString("created_at").replace("T", " ").take(16),
                        payload.optString("object_path").takeIf { it.isNotBlank() },
                        payload.optString("mime_type").takeIf { it.isNotBlank() }
                    ))
                }
                continuityDevices.clear()
                for (i in 0 until result.second.length()) {
                    val item = result.second.optJSONObject(i) ?: continue
                    continuityDevices.add(ContinuityDeviceItem(
                        item.optString("device_id"), item.optString("label"),
                        item.optString("platform"), item.optString("last_seen_at").replace("T", " ").take(16)
                    ))
                }
                continuityStatus = "Synced " + continuityDrops.size + " incoming Drop(s) and " + continuityDevices.size + " other device(s)."
            } catch (error: Exception) {
                continuityStatus = error.message ?: "Continuity sync failed."
            } finally { continuityBusy = false }
        }
    }

    private fun markContinuityDropDelivered(itemId: String) {
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { continuityRepository.markDelivered(auth.validSession(), itemId) }
                refreshContinuityData()
            } catch (error: Exception) { continuityStatus = error.message ?: "Drop update failed." }
        }
    }

    private fun revokeContinuityDevice(deviceId: String) {
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { continuityRepository.revokeDevice(auth.validSession(), deviceId) }
                continuityStatus = "Device access revoked."
                refreshContinuityData()
            } catch (error: Exception) { continuityStatus = error.message ?: "Device revoke failed." }
        }
    }

    private fun requestContinuityRemoteAction(deviceId: String, actionName: String, argument: String) {
        lifecycleScope.launch {
            try {
                val args = JSONObject()
                when (actionName) {
                    "open_app" -> args.put("app", argument.trim())
                    "tap_text" -> args.put("text", argument.trim())
                    "type_text" -> args.put("text", argument)
                }
                if (actionName in setOf("open_app", "tap_text", "type_text") && argument.isBlank()) {
                    throw IllegalArgumentException("Enter the app name or text for this remote action.")
                }
                val id = withContext(Dispatchers.IO) {
                    continuityRepository.requestRemoteAction(auth.validSession(), deviceId, actionName, args)
                }
                continuityStatus = if (id.isNotBlank()) "Remote action request sent. The other device must approve it locally." else "Remote request could not be created."
            } catch (error: Exception) {
                continuityStatus = error.message ?: "Remote action request failed."
            }
        }
    }

    private fun dispatchContinuityRemoteActions() {
        if (continuityBusy) return
        continuityBusy = true
        lifecycleScope.launch {
            try {
                val activeSession = withContext(Dispatchers.IO) { auth.validSession() }
                val handled = continuityRepository.dispatchPendingRemoteActions(
                    activeSession,
                    RemoteActionCoordinator(),
                    Step7BiometricApprovalAdapter(this@MainActivity, securityPlugin),
                    SharedPreferencesRemoteActionReplayGuard(applicationContext),
                    ApprovedRemoteActionExecutor { actionName, argumentsJson ->
                        val args = JSONObject(argumentsJson)
                        val command = when (actionName) {
                            "open_app" -> "open " + args.optString("app")
                            "read_screen" -> "read screen"
                            "tap_text" -> "screen tap " + args.optString("text")
                            "type_text" -> "screen type " + args.optString("text")
                            "navigate_back" -> "go back"
                            "scroll_forward" -> "screen scroll"
                            else -> throw IllegalArgumentException("Remote action is not supported.")
                        }
                        withContext(Dispatchers.IO) { commandRouter.executeVision(command, authenticated = true) }
                    }
                )
                continuityStatus = if (handled == 0) "No pending remote actions." else "Processed " + handled + " remote action request(s)."
            } catch (error: Exception) {
                continuityStatus = error.message ?: "Remote action check failed."
            } finally { continuityBusy = false; if (screen == AppScreen.CONTINUITY) refreshContinuityData() }
        }
    }

    private fun logout() {
        commandMemoryBrain.shortTerm.clear()
        appUnlocked = false
        stopService(Intent(this, WakeWordService::class.java))
        stopService(Intent(this, FloatingOrbService::class.java))
        wakeWordEnabled = false
        floatingOrbEnabled = false
        backgroundPrefs.edit().clear().apply()
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { auth.signOut() }
            session = null
            chats.clear()
            memoryEntries.clear()
            messages.clear()
            localCommandMessages.clear()
            selectedChatId = null
            authError = null
            chatError = null
            screen = AppScreen.LOGIN
        }
    }

    private fun loadChats() {
        lifecycleScope.launch {
            try {
                val list = withContext(Dispatchers.IO) { chatRepository.listChats(auth.validSession()) }
                chats.clear(); chats.addAll(list)
            } catch (e: Exception) { chatError = e.message }
        }
    }

    private fun replaceMessagesWithLocal(chatId: String, remoteMessages: List<StoredMessage>) {
        val localMessages = localCommandMessages[chatId].orEmpty()
        messages.clear()
        messages.addAll((remoteMessages + localMessages).distinctBy { it.id }.sortedBy { it.createdAt })
    }

    private fun openChat(id: String) {
        selectedChatId = id
        chatError = null
        lifecycleScope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) {
                    chatRepository.listMessages(auth.validSession(), id)
                }
                replaceMessagesWithLocal(id, loaded)
                screen = AppScreen.CHAT
            } catch (e: Exception) { chatError = e.message; screen = AppScreen.CHAT }
        }
    }

    private fun renameChat(id: String, title: String) {
        if (title.isBlank()) return
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { chatRepository.renameChat(auth.validSession(), id, title) }
                loadChats()
            } catch (e: Exception) { chatError = e.message }
        }
    }

    private fun deleteChat(id: String) {
        if (!secureCommandApproved) {
            authenticateSensitiveAction { secureCommandApproved = true; deleteChat(id); secureCommandApproved = false }
            return
        }
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { chatRepository.deleteChat(auth.validSession(), id) }
                localCommandMessages.remove(id)
                if (selectedChatId == id) { selectedChatId = null; messages.clear() }
                loadChats()
            } catch (e: Exception) { chatError = e.message }
        }
    }


    private fun functionApprovalDescription(raw: String): String {
        val call = runCatching { org.json.JSONObject(raw.removePrefix("__VEXORA_FUNCTION__")) }.getOrNull()
        val name = call?.optString("name").orEmpty()
        val args = call?.optJSONObject("args") ?: org.json.JSONObject()
        return when (name) {
            "place_call" -> "Call ${args.optString("number").take(32)}? Fingerprint/PIN se approve karein."
            "call_contact" -> pendingContactApproval?.let {
                "Contact ${it.displayName} (${it.number}) ko call karna hai?"
            } ?: "Contact ${args.optString("name").take(32)} ko call karna hai?"
            "send_sms" -> "SMS to ${args.optString("number").take(24)}: ${args.optString("message").take(48)}"
            "read_screen" -> "Current app screen ka visible text read karna hai?"
            "tap_text" -> "Screen par '${args.optString("text").take(40)}' tap karna hai?"
            "type_text" -> "Focused field mein '${args.optString("text").take(40)}' enter karna hai?"
            else -> "Sensitive action approve karne ke liye fingerprint ya phone PIN use karein."
        }
    }

    private fun isSensitiveFunctionReply(raw: String): Boolean {
        return raw.contains("delete_reminder") ||
            (raw.contains("recording_action") && raw.contains("delete")) ||
            raw.contains("place_call") || raw.contains("dial_phone") || raw.contains("send_sms") || raw.contains("compose_sms") || raw.contains("call_contact") || raw.contains("read_screen") || raw.contains("tap_text") || raw.contains("type_text") || raw.contains("navigate_back") || raw.contains("scroll_forward") || raw.contains("open_system_settings") || raw.contains("open_wifi_settings")
    }

    private fun prepareContactApproval(name: String): Boolean {
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            pendingContactApproval = null
            chatError = "Contacts permission allow nahi hui. Number provide karein ya Android Settings mein Contacts permission allow karein."
            return false
        }
        val plugin = (application as VexoraApplication).pluginRegistry.find("phone.calls")
            as? com.vexora.assistant.plugins.phonecall.PhoneCallPlugin
        if (plugin == null) {
            chatError = "Phone Calls plugin available nahi."
            return false
        }
        val matches = plugin.resolveContactCandidates(name)
        return when (val result = com.vexora.assistant.plugins.phonecall.ContactMatchPolicy.resolve(name, matches)) {
            com.vexora.assistant.plugins.phonecall.ContactMatchResolution.NotFound -> {
                pendingContactApproval = null
                chatError = "Contact nahi mila: $name. Contacts permission aur saved contact name check karein."
                false
            }
            is com.vexora.assistant.plugins.phonecall.ContactMatchResolution.Ambiguous -> {
                pendingContactApproval = null
                chatError = "Multiple contacts mile: " + result.matches.joinToString("; ") {
                    "${it.displayName} (••••${it.number.takeLast(4)})"
                } + ". Meherbani karke poora naam likhein."
                false
            }
            is com.vexora.assistant.plugins.phonecall.ContactMatchResolution.Resolved -> {
                pendingContactApproval = result.contact
                true
            }
        }
    }

    private fun executeFunctionReply(raw: String, skipPermissionCheck: Boolean = false) {
        val permission = if (skipPermissionCheck) null else commandRouter.requiredPermissionForFunction(raw)
        if (permission != null && checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            pendingFunctionReply = raw
            chatError = "Device action ke liye permission maangi ja rahi hai."
            devicePermissionLauncher.launch(permission)
            return
        }
        val functionCall = runCatching { org.json.JSONObject(raw.removePrefix("__VEXORA_FUNCTION__")) }.getOrNull()
        if (functionCall?.optString("name") == "call_contact" && approvedFunctionReply != raw) {
            if (!prepareContactApproval(functionCall.optJSONObject("args")?.optString("name").orEmpty())) return
        }
        if (isSensitiveFunctionReply(raw) && approvedFunctionReply != raw) {
            securityPlugin.authenticate(
                this,
                title = "VEXORA: Approve sensitive action",
                subtitle = functionApprovalDescription(raw)
            ) { authenticated ->
                if (authenticated) {
                    approvedFunctionReply = raw
                    executeFunctionReply(raw)
                } else {
                    pendingContactApproval = null
                    chatError = "Security verification nahi hui. Action cancel kar diya."
                    chatBusy = false
                    finishWakeWordCommand()
                }
            }
            return
        }
        if (raw.contains("start_recording") && wakeWordEnabled) stopService(Intent(this, WakeWordService::class.java))
        val result = commandRouter.executeFunctionReply(raw)
        if (approvedFunctionReply == raw) approvedFunctionReply = null
        pendingContactApproval = null
        if (raw.contains("start_recording")) recordingActive = true
        if (raw.contains("stop_recording")) { recordingActive = false; if (wakeWordEnabled) startWakeWordService() }
        val chatId = selectedChatId
        if (result == null || chatId == null) {
            chatError = "Gemini device action execute nahi ho saka."
            chatBusy = false
            finishWakeWordCommand()
            return
        }
        chatBusy = true
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    chatRepository.addMessage(auth.validSession(), chatId, "assistant", result.reply)
                }
                val refreshed = withContext(Dispatchers.IO) {
                    chatRepository.listMessages(auth.validSession(), chatId)
                }
                replaceMessagesWithLocal(chatId, refreshed)
                syncContinuitySession(chatId, refreshed)
                dualTts.speak(result.reply)
                loadChats()
            } catch (e: Exception) {
                chatError = e.message ?: "Device action ka result save nahi ho saka."
            } finally { chatBusy = false; finishWakeWordCommand() }
        }
    }

    private fun openMemory() {
        memoryQuery = ""
        screen = AppScreen.MEMORY
        loadMemory()
        syncMemories()
    }

    private suspend fun sessionForMemoryOperation(): AuthSession? = withContext(Dispatchers.IO) {
        val offline = (application as VexoraApplication).connectivityMonitor.mode.value ==
            com.vexora.assistant.core.network.AssistantConnectivityMode.OFFLINE_FALLBACK
        if (offline) auth.currentSession() else auth.validSession()
    }

    private fun loadMemory(query: String = memoryQuery) {
        lifecycleScope.launch {
            try {
                val active = sessionForMemoryOperation() ?: return@launch
                val result = withContext(Dispatchers.IO) {
                    if (query.isBlank()) memoryPlugin.list(active) else memoryPlugin.search(active, query)
                }
                memoryEntries.clear()
                memoryEntries.addAll(result)
            } catch (e: Exception) { chatError = e.message }
        }
    }

    private fun syncMemories() {
        if ((application as VexoraApplication).connectivityMonitor.mode.value ==
            com.vexora.assistant.core.network.AssistantConnectivityMode.OFFLINE_FALLBACK) {
            loadMemory()
            chatError = "Offline mode: memories phone par available hain; cloud sync internet wapas aane par hoga."
            return
        }
        lifecycleScope.launch {
            try {
                val active = withContext(Dispatchers.IO) { auth.validSession() }
                withContext(Dispatchers.IO) { memoryPlugin.sync(active) }
                loadMemory()
                chatError = null
            } catch (e: Exception) { chatError = e.message ?: "Memory sync nahi ho saka." }
        }
    }

    private fun editMemory(id: String, content: String) {
        lifecycleScope.launch {
            try {
                val offline = (application as VexoraApplication).connectivityMonitor.mode.value ==
                    com.vexora.assistant.core.network.AssistantConnectivityMode.OFFLINE_FALLBACK
                val active = sessionForMemoryOperation() ?: return@launch
                val saved = withContext(Dispatchers.IO) { memoryPlugin.edit(active, id, content, syncRemote = !offline) }
                if (!saved) chatError = "Yeh memory save nahi hui. Password/PIN/bank details save nahi ki ja sakti."
                loadMemory()
            } catch (e: Exception) { chatError = e.message }
        }
    }

    private fun deleteMemory(id: String) {
        if (!secureCommandApproved) {
            authenticateSensitiveAction { secureCommandApproved = true; deleteMemory(id); secureCommandApproved = false }
            return
        }
        lifecycleScope.launch {
            try {
                val offline = (application as VexoraApplication).connectivityMonitor.mode.value ==
                    com.vexora.assistant.core.network.AssistantConnectivityMode.OFFLINE_FALLBACK
                val active = sessionForMemoryOperation() ?: return@launch
                withContext(Dispatchers.IO) { memoryPlugin.delete(active, id, syncRemote = !offline) }
                loadMemory()
            } catch (e: Exception) { chatError = e.message }
        }
    }

    private fun deleteAllMemories() {
        if (!secureCommandApproved) {
            authenticateSensitiveAction { secureCommandApproved = true; deleteAllMemories(); secureCommandApproved = false }
            return
        }
        lifecycleScope.launch {
            try {
                val offline = (application as VexoraApplication).connectivityMonitor.mode.value ==
                    com.vexora.assistant.core.network.AssistantConnectivityMode.OFFLINE_FALLBACK
                val active = sessionForMemoryOperation() ?: return@launch
                withContext(Dispatchers.IO) { memoryPlugin.deleteAll(active, syncRemote = !offline) }
                loadMemory()
            } catch (e: Exception) { chatError = e.message }
        }
    }

    private fun scheduleMemorySync() {
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val request = PeriodicWorkRequestBuilder<MemorySyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints).build()
        WorkManager.getInstance(applicationContext).enqueueUniquePeriodicWork(
            "vexora-memory-cloud-sync", ExistingPeriodicWorkPolicy.KEEP, request
        )
    }

    private fun handleExplicitRemember(text: String): Boolean {
        val match = Regex("""(?i)^\s*(?:yaad\s+rakho(?:\s+ke)?|yaad\s+rakhna(?:\s+ke)?|یاد\s*رکھو(?:\s*کہ)?|یاد\s*رکھنا(?:\s*کہ)?|remember(?:\s+that)?)\s+(.+)$""")
            .find(text) ?: return false
        val content = match.groupValues[1].trim()
        if (content.isBlank()) return false
        if ((application as VexoraApplication).connectivityMonitor.mode.value == com.vexora.assistant.core.network.AssistantConnectivityMode.OFFLINE_FALLBACK) {
            chatBusy = true
            lifecycleScope.launch {
                try {
                    val activeSession = session
                    val saved = withContext(Dispatchers.IO) {
                        if (activeSession != null) memoryPlugin.remember(activeSession, content, "explicit", syncRemote = false)
                        else commandMemoryBrain.rememberLocally(content, userId = null)
                    }
                    val reply = if (saved) "Theek hai, yeh baat phone ki local memory mein save ho gayi."
                        else "Yeh baat save nahi ki. Password, PIN, OTP aur bank details memory mein save nahi hotin."
                    val now = java.time.Instant.now().toString()
                    val localChat = selectedChatId ?: "offline-memory"
                    messages.add(StoredMessage("offline-remember-user-$now", localChat, "user", text, now))
                    messages.add(StoredMessage("offline-remember-assistant-$now", localChat, "assistant", reply, now))
                    loadMemory()
                    dualTts.speakOffline(reply)
                } catch (error: Exception) {
                    chatError = error.message ?: "Memory phone par save nahi ho saki."
                } finally {
                    chatBusy = false
                    finishWakeWordCommand()
                }
            }
            return true
        }
        chatBusy = true
        lifecycleScope.launch {
            try {
                val active = auth.currentSession() ?: throw IllegalStateException("Pehle login karein.")
                val saved = withContext(Dispatchers.IO) { memoryPlugin.remember(active, content, "explicit") }
                val reply = if (saved) "Theek hai, maine yeh baat date aur time ke saath memory mein save kar li hai."
                    else "Yeh baat save nahi ki. Password, PIN, OTP aur bank details memory mein save nahi hotin."
                val now = java.time.Instant.now().toString()
                messages.add(StoredMessage("remember-user-$now", selectedChatId ?: "local-memory", "user", text, now))
                messages.add(StoredMessage("remember-assistant-$now", selectedChatId ?: "local-memory", "assistant", reply, now))
                loadMemory()
            } catch (e: Exception) { chatError = e.message }
            finally { chatBusy = false; finishWakeWordCommand() }
        }
        return true
    }

    private fun dispatchPendingWakeCommand() {
        val command = pendingWakeCommand ?: return
        pendingWakeCommand = null
        handleVoiceCommand(command)
    }

    private fun handleVoiceCommand(command: String) {
        wakeWordCommandInProgress = true
        if (commandRouter.isCancelScreenAutomationCommand(command)) {
            chatError = if (commandRouter.cancelScreenAutomation()) "Screen automation stop kar di ja rahi hai." else "Koi screen automation active nahi hai."
            finishWakeWordCommand()
            return
        }
        // Speech-to-text is not identity verification; sensitive voice actions still require owner approval.
        authenticateSensitiveAction(
            onCancel = ::finishWakeWordCommand,
            subtitle = "Voice command: ${command.take(140)}. Isay chalane ke liye fingerprint ya phone PIN se approve karein."
        ) {
            secureCommandApproved = true
            sendMessage(command, inputChannel = com.vexora.assistant.core.plugin.InputChannel.VOICE)
            secureCommandApproved = false
        }
    }

    private fun isSensitiveCommand(text: String): Boolean {
        val value = text.lowercase(java.util.Locale.ROOT)
        val deleteIntent = listOf("delete", "remove", "erase", "hatao", "mita do", "ختم", "حذف").any { value.contains(it) }
        val securityIntent = listOf("password", "passcode", "pin", "security setting", "security settings", "open settings", "settings kholo", "settings khol do", "open system settings", "open wifi settings", "payment", "pay ", "transfer money", "paise bhejo", "پیسے", "پاس ورڈ", "screen read", "read screen", "screen tap", "tap screen", "screen type", "type screen", "screen back", "go back", "screen scroll", "scroll screen", "click this", "tap this", "tap it", "ab is par click karo", "is par click karo", "ab isay click karo", "camera kholo", "open live media", "screen sharing", "generate picture", "generate video").any { value.contains(it) }
        val parsedCommands = com.vexora.assistant.plugins.CommandIntentParser.parseSequence(text).orEmpty()
        val phoneIntent = value.startsWith("call ") || value.startsWith("phone ") || value.startsWith("dial ") || value.startsWith("place call ") || value.startsWith("number milao ") ||
            parsedCommands.any { it is com.vexora.assistant.plugins.ParsedDeviceCommand.Dial || it is com.vexora.assistant.plugins.ParsedDeviceCommand.CallContact }
        val sendIntent = value.startsWith("send sms ") || value.startsWith("send message ") || value.startsWith("send text ") ||
            parsedCommands.any { it is com.vexora.assistant.plugins.ParsedDeviceCommand.SendSms }
        val whatsappSendIntent = com.vexora.assistant.plugins.WhatsAppMessageCommandParser.parse(text) != null
        return deleteIntent || securityIntent || phoneIntent || sendIntent || whatsappSendIntent || commandRouter.requiresScreenAuthentication(text)
    }

    private fun requestLiveMediaAccess() {
        securityPlugin.authenticate(this, title = "VEXORA live media access", subtitle = "Camera aur screen capture kholne se pehle fingerprint ya phone PIN confirm karein.") { authenticated ->
            if (authenticated) {
                openingLiveMedia = true
                startActivity(Intent(this, LiveMediaActivity::class.java))
            }
            else chatError = "Live media access cancel kar diya gaya."
        }
    }

    private fun authenticateSensitiveAction(
        onCancel: () -> Unit = {},
        subtitle: String = "Sensitive action se pehle apni identity confirm karein.",
        action: () -> Unit
    ) {
        securityPlugin.authenticate(
            this,
            title = "VEXORA: Fingerprint / Phone PIN",
            subtitle = subtitle
        ) { authenticated ->
            if (authenticated) action()
            else {
                chatError = "Security verification nahi hui. Action cancel kar diya."
                onCancel()
            }
        }
    }

    private fun isPhoneOrSmsCommand(text: String): Boolean =
        com.vexora.assistant.plugins.CommandIntentParser.parseSequence(text)?.any {
            it is com.vexora.assistant.plugins.ParsedDeviceCommand.Dial ||
                it is com.vexora.assistant.plugins.ParsedDeviceCommand.CallContact ||
                it is com.vexora.assistant.plugins.ParsedDeviceCommand.SendSms ||
                it is com.vexora.assistant.plugins.ParsedDeviceCommand.ComposeSms
        } == true

    private fun updateNetworkModeOverride(value: String) {
        val selected = runCatching {
            com.vexora.assistant.network.router.NetworkModeOverride.valueOf(value)
        }.getOrDefault(com.vexora.assistant.network.router.NetworkModeOverride.AUTO)
        networkModeOverride = selected
        backgroundPrefs.edit().putString("network_mode_override", selected.name).apply()
        (application as VexoraApplication).autoNetworkRouter.setOverride(selected)
    }

    private fun updateAiSelection(department: String, provider: String) {
        val allowed = if (department == "coding") setOf("auto", "google", "openai", "deepseek", "openrouter")
            else setOf("auto", "google", "openai", "groq", "sambanova", "openrouter", "cloudflare", "cohere", "deepseek")
        val safeDepartment = if (department == "coding") "coding" else "chat"
        val safeProvider = provider.takeIf { it in allowed } ?: "auto"
        aiDepartment = safeDepartment
        aiProvider = safeProvider
        aiPrefs.edit().putString("department", safeDepartment).putString("provider", safeProvider).apply()
        val active = session ?: return
        lifecycleScope.launch {
            runCatching { withContext(Dispatchers.IO) { auth.saveAiProviderSettings(safeDepartment, safeProvider) } }
                .onFailure { chatError = "AI settings device par save hain; account sync baad mein retry hogi." }
        }
    }

    private suspend fun extractPdfText(uri: Uri): String = withContext(Dispatchers.IO) {
        val descriptor = contentResolver.openFileDescriptor(uri, "r")
            ?: throw IllegalStateException("PDF file open nahi ho saki.")
        val renderer = PdfRenderer(descriptor)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            if (renderer.pageCount == 0) throw IllegalArgumentException("PDF mein koi page nahi hai.")
            val output = StringBuilder()
            val pageCount = minOf(renderer.pageCount, 8)
            for (index in 0 until pageCount) {
                val page = renderer.openPage(index)
                try {
                    val scale = minOf(2.0, 1800.0 / maxOf(page.width, page.height))
                    val bitmap = Bitmap.createBitmap(
                        (page.width * scale).toInt().coerceAtLeast(1),
                        (page.height * scale).toInt().coerceAtLeast(1),
                        Bitmap.Config.ARGB_8888
                    )
                    try {
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val result = Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0)))
                        if (result.text.isNotBlank()) output.append(result.text).append("\n")
                    } finally {
                        bitmap.recycle()
                    }
                } finally {
                    page.close()
                }
                if (output.length >= 12000) break
            }
            output.toString().take(12000).ifBlank { throw IllegalArgumentException("PDF se readable text extract nahi hua.") }
        } finally {
            recognizer.close()
            renderer.close()
            descriptor.close()
        }
    }

    private fun sendChatAttachment(uri: Uri, name: String, mimeType: String, userPrompt: String = "") {
        if (chatBusy || attachmentUploadStatus != null) {
            chatError = "Pehle current response stop ya complete hone dein."
            return
        }
        lifecycleScope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use { input ->
                        val output = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > 8 * 1024 * 1024) throw IllegalArgumentException("Attachment 8 MB se chhoti honi chahiye.")
                            output.write(buffer, 0, count)
                        }
                        output.toByteArray()
                    } ?: throw IllegalStateException("Selected attachment read nahi ho saki.")
                }
                when {
                    mimeType.startsWith("image/") -> {
                        attachmentUploadStatus = "Sending image to VEXORA…"
                        if (aiProvider !in setOf("auto", "google")) {
                            throw IllegalArgumentException("Image understanding ke liye AI Provider ko Automatic ya Gemini par set karein.")
                        }
                        var safeMime = mimeType.lowercase()
                        var imageBytes = bytes
                        if (safeMime !in setOf("image/jpeg", "image/png", "image/webp")) {
                            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                ?: throw IllegalArgumentException("Is image format ko phone decode nahi kar saka.")
                            val output = java.io.ByteArrayOutputStream()
                            decoded.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, output)
                            decoded.recycle()
                            imageBytes = output.toByteArray()
                            safeMime = "image/jpeg"
                        }
                        val objectPath = runCatching {
                            val active = withContext(Dispatchers.IO) { auth.validSession() }
                            val uploaded = withContext(Dispatchers.IO) {
                                continuityRepository.uploadPrivateMedia(active, imageBytes, safeMime)
                            }
                            uploaded.optString("object_path").takeIf { it.isNotBlank() }
                        }.getOrNull()
                        attachmentUploadStatus = "Image ready — starting AI response…"
                        sendMessage(
                            userPrompt.ifBlank { "Please inspect this attached image and answer based on what is visible: $name" },
                            attachmentBytes = imageBytes,
                            attachmentMimeType = safeMime,
                            attachmentLabel = name,
                            attachmentObjectPath = objectPath
                        )
                    }
                    mimeType == "application/pdf" -> {
                        attachmentUploadStatus = "Reading PDF pages…"
                        val extracted = extractPdfText(uri)
                        attachmentUploadStatus = "PDF ready — starting AI response…"
                        sendMessage((userPrompt.ifBlank { "Please read and help with the attached PDF $name" }) + ":\n\n$extracted", attachmentLabel = name)
                    }
                    mimeType == "text/plain" || mimeType == "text/markdown" || mimeType == "application/json" || mimeType == "text/csv" -> {
                        val text = bytes.toString(Charsets.UTF_8).take(12000)
                        attachmentUploadStatus = "File ready — starting AI response…"
                        sendMessage((userPrompt.ifBlank { "Please read and help with the attached file $name" }) + ":\n\n$text", attachmentLabel = name)
                    }
                    else -> throw IllegalArgumentException("Choose an image, PDF, or text/Markdown/JSON/CSV file. Word documents are not supported yet.")
                }
            } catch (error: Exception) {
                chatError = error.message ?: "Attachment send nahi ho saki."
            } finally {
                attachmentUploadStatus = null
            }
        }
    }

    private fun sendMessage(text: String, skipPermissionCheck: Boolean = false, inputChannel: com.vexora.assistant.core.plugin.InputChannel = com.vexora.assistant.core.plugin.InputChannel.TEXT, attachmentBytes: ByteArray? = null, attachmentMimeType: String? = null, attachmentLabel: String? = null, attachmentObjectPath: String? = null) {
        if (text.isBlank()) { finishWakeWordCommand(); return }
        if (text.trim().lowercase(java.util.Locale.ROOT) in setOf("repeat last workflow", "run last workflow", "repeat last task")) {
            val routine = commandMemoryBrain.latestWorkflow(session?.userId)
            if (routine == null) { chatError = "Koi safe saved screen workflow nahi mila."; finishWakeWordCommand() }
            else sendMessage(routine)
            return
        }
        if (commandRouter.isCancelScreenAutomationCommand(text)) {
            chatError = if (commandRouter.cancelScreenAutomation()) "Screen automation stop kar di ja rahi hai." else "Koi screen automation active nahi hai."
            finishWakeWordCommand()
            return
        }
        if (chatBusy) { finishWakeWordCommand(); return }
        val vexoraApp = application as VexoraApplication
        val pluginCommand = com.vexora.assistant.core.plugin.PluginCommandParser().parse(text, vexoraApp.hybridPluginManager.all(), inputChannel)
        if (pluginCommand != null) {
            chatBusy = true
            chatError = null
            lifecycleScope.launch {
                try {
                    val sampledSignals = vexoraApp.runtimeSignalsProvider.sample()
                    val routedSignals = if (vexoraApp.autoNetworkRouter.evaluateForRequest().mode ==
                        com.vexora.assistant.network.router.NetworkMode.OFFLINE) {
                        sampledSignals.copy(network = com.vexora.assistant.core.plugin.NetworkQuality.OFFLINE)
                    } else sampledSignals
                    val report = vexoraApp.pluginAutoProvisioner.handle(text, routedSignals, inputChannel)
                    if (report != null) {
                        if (report.event.status == "PERMISSION_REQUIRED") {
                            val missingPermission = report.event.requiredPermissions.firstOrNull {
                                checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
                            }
                            if (missingPermission != null) {
                                pendingDeviceCommand = text
                                devicePermissionLauncher.launch(missingPermission)
                                chatError = "Plugin permission maang raha hai. Allow karne ke baad command dobara chalegi."
                                return@launch
                            }
                        }
                        val reply = report.event.status + ": " + report.event.message
                        val now = java.time.Instant.now().toString()
                        val localChat = selectedChatId ?: "plugin-local"
                        messages.add(StoredMessage("plugin-user-$now", localChat, "user", text, now))
                        messages.add(StoredMessage("plugin-assistant-$now", localChat, "assistant", reply, now))
                        dualTts.speakOffline(reply)
                    }
                } catch (error: Exception) {
                    chatError = error.message ?: "Plugin command execute nahi ho saka."
                } finally {
                    chatBusy = false
                    finishWakeWordCommand()
                }
            }
            return
        }
        commandMemoryBrain.recordCommand(text, session?.userId)
        if (listOf("i prefer", "i like", "mujhe pasand", "meri preference", "مجھے پسند").any { text.contains(it, true) }) commandMemoryBrain.recordPreference(text, session?.userId)
        val requiredPermission = if (skipPermissionCheck) null else commandRouter.requiredPermission(text)
        if (requiredPermission != null && checkSelfPermission(requiredPermission) != PackageManager.PERMISSION_GRANTED) {
            pendingDeviceCommand = text
            devicePermissionLauncher.launch(requiredPermission)
            chatError = "Command chalane ke liye permission maangi ja rahi hai."
            return
        }
        val contactCommand = com.vexora.assistant.plugins.CommandIntentParser.parseSequence(text)
            ?.filterIsInstance<com.vexora.assistant.plugins.ParsedDeviceCommand.CallContact>()?.firstOrNull()
        if (contactCommand != null && !prepareContactApproval(contactCommand.name)) { finishWakeWordCommand(); return }
        if (!secureCommandApproved && isSensitiveCommand(text)) {
            val subtitle = pendingContactApproval?.let {
                "Resolved contact: ${it.displayName} (${it.number}). Call karne ke liye fingerprint ya phone PIN se approve karein."
            } ?: "Sensitive action: ${text.take(140)}. Fingerprint ya phone PIN se approve karein."
            authenticateSensitiveAction(
                onCancel = { pendingContactApproval = null; finishWakeWordCommand() },
                subtitle = subtitle
            ) {
                secureCommandApproved = true
                sendMessage(text, skipPermissionCheck, inputChannel)
                secureCommandApproved = false
            }
            return
        }
        if (attachmentBytes == null && commandRouter.isVisionCommand(text)) {
            executeVisionMessage(text)
            return
        }
        val whatsappRequest = com.vexora.assistant.plugins.WhatsAppMessageCommandParser.parse(text)
        if (whatsappRequest != null) {
            executeWhatsAppMessage(text, whatsappRequest, secureCommandApproved)
            return
        }
        if (handleExplicitRemember(text)) return
        val startsRecording = text.contains("recording shuru", true) || text.contains("start recording", true) || text.contains("record karo", true) || text.contains("ریکارڈنگ شروع")
        val stopsRecording = text.contains("recording band", true) || text.contains("stop recording", true) || text.contains("ریکارڈنگ بند")
        if (startsRecording && wakeWordEnabled) stopService(Intent(this, WakeWordService::class.java))
        val localCommand = commandRouter.execute(text)
        val offline = (application as VexoraApplication).connectivityMonitor.mode.value ==
            com.vexora.assistant.core.network.AssistantConnectivityMode.OFFLINE_FALLBACK

        if (localCommand != null) {
            pendingContactApproval = null
            if (text.contains("mood", true) || text.contains("mujhe mood", true)) {
                val persona = (application as VexoraApplication).pluginRegistry.find("assistant.persona")
                    as? com.vexora.assistant.plugins.persona.PersonaPlugin
                persona?.let { commandMemoryBrain.recordMood(it.currentMoodName(), session?.userId) }
            }
            if (startsRecording) recordingActive = true
            if (stopsRecording) {
                recordingActive = false
                if (wakeWordEnabled) startWakeWordService()
            }
        }

        if (offline) {
            chatBusy = true
            chatError = null
            lifecycleScope.launch {
                try {
                    val localMatches = if (localCommand == null) {
                        withContext(Dispatchers.IO) {
                            session?.let { memoryPlugin.captureConversation(it, text, syncRemote = false) }
                            commandMemoryBrain.recallOffline(session, text, 5)
                        }
                    } else emptyList()
                    val localPersona = (application as VexoraApplication).pluginRegistry.find("assistant.persona")
                        as? com.vexora.assistant.plugins.persona.PersonaPlugin
                    val hybridPluginResult = if (localCommand == null) withContext(Dispatchers.IO) {
                        (application as VexoraApplication).hybridPluginManager.routeOffline(
                            text,
                            com.vexora.assistant.core.plugin.PluginContext(applicationContext, false, session?.userId)
                        )
                    } else null
                    val hybridPluginReply = when (hybridPluginResult) {
                        is com.vexora.assistant.core.plugin.PluginResult.Success -> hybridPluginResult.message
                        is com.vexora.assistant.core.plugin.PluginResult.Failure -> hybridPluginResult.message
                        is com.vexora.assistant.core.plugin.PluginResult.PermissionRequired -> hybridPluginResult.message
                        null -> null
                    }
                    val reply = localCommand?.reply ?: hybridPluginReply ?: when {
                        localMatches.isNotEmpty() && listOf("remember", "recall", "yaad", "memory", "pasand", "preference", "mood", "what did i say").any { text.contains(it, true) } ->
                            "Phone ki local memory se yeh mila:\n" + localMatches.joinToString("\n")
                        localPersona != null && listOf("sad", "upset", "pareshan", "udaas", "lonely", "calm", "relax", "sukoon", "tension", "joke", "funny", "music", "song", "اداس", "پریشان").any { text.contains(it, true) } ->
                            localPersona.offlineReply(text).also { commandMemoryBrain.recordMood(localPersona.currentMoodName(), session?.userId) }
                        else -> OfflineFeaturePolicy.unavailable("Cloud AI chat")
                    }
                    val now = java.time.Instant.now().toString()
                    val localChat = selectedChatId ?: "offline-local"
                    messages.add(StoredMessage("offline-user-$now", localChat, "user", text, now))
                    messages.add(StoredMessage("offline-assistant-$now", localChat, "assistant", reply, now))
                    chatError = "Offline Fallback: cloud chat aur sync internet wapas aane par resume honge."
                    dualTts.speakOffline(reply)
                } catch (error: Exception) {
                    chatError = error.message ?: "Local memory recall available nahi."
                } finally {
                    chatBusy = false
                    finishWakeWordCommand()
                }
            }
            return
        }

        if (localCommand != null) {
            val localNow = java.time.Instant.now().toString()
            val localChat = selectedChatId ?: "local-device"
            messages.add(StoredMessage("local-user-$localNow", localChat, "user", text, localNow))
            messages.add(StoredMessage("local-assistant-$localNow", localChat, "assistant", localCommand.reply, localNow))
        }
        chatBusy = true
        chatError = null
        val existingChatId = selectedChatId
        val knownChats = chats.toList()
        val requestId = java.util.UUID.randomUUID().toString()
        val optimisticChatId = existingChatId ?: "pending-$requestId"
        val optimisticUserId = "optimistic-user-$requestId"
        val streamingAssistantId = "streaming-assistant-$requestId"
        val optimisticTime = java.time.Instant.now().toString()
        messages.add(StoredMessage(optimisticUserId, optimisticChatId, "user", text, optimisticTime))
        messages.add(StoredMessage(streamingAssistantId, optimisticChatId, "assistant", "Thinking…", optimisticTime))
        fun updateOptimisticMessage(id: String, chatId: String, content: String) {
            runOnUiThread {
                val index = messages.indexOfFirst { it.id == id }
                if (index >= 0) {
                    val current = messages[index]
                    messages[index] = current.copy(chatId = chatId, content = content)
                } else {
                    messages.add(StoredMessage(id, chatId, "assistant", content, java.time.Instant.now().toString()))
                }
            }
        }
        chatGenerationJob = lifecycleScope.launch {
            try {
                val chatId = withContext(Dispatchers.IO) {
                    val activeSession = auth.currentSession() ?: auth.validSession()
                    memoryPlugin.captureConversation(activeSession, text)
                    val chat = existingChatId?.let { id -> knownChats.firstOrNull { it.id == id } }
                        ?: chatRepository.createChat(activeSession, text.take(48))
                    val persistedText = if (attachmentLabel != null) text + "\n\n[Attachment: " + attachmentLabel + attachmentObjectPath?.let { " | private object: $it" }.orEmpty() + attachmentMimeType?.let { " | mime: $it" }.orEmpty() + "]" else text
                    chatRepository.addMessage(activeSession, chat.id, "user", persistedText)
                    chat.id
                }
                selectedChatId = chatId
                updateOptimisticMessage(optimisticUserId, chatId, text)
                updateOptimisticMessage(streamingAssistantId, chatId, "Thinking…")
                val history = withContext(Dispatchers.IO) {
                    chatRepository.listMessages(auth.validSession(), chatId)
                }
                val app = application as VexoraApplication
                val detailNeed = when {
                    listOf("detailed", "full detail", "full mode", "full answer", "complete detail", "in detail", "tafseel", "tafseel se", "poori tafseel", "detail mein")
                        .any { text.contains(it, ignoreCase = true) } ->
                        com.vexora.assistant.core.plugin.DetailNeed.DETAILED
                    listOf("explain", "samjhao", "wazahat", "normal detail", "thora detail", "thoda detail")
                        .any { text.contains(it, ignoreCase = true) } ->
                        com.vexora.assistant.core.plugin.DetailNeed.NORMAL
                    else -> com.vexora.assistant.core.plugin.DetailNeed.BRIEF
                }
                val selection = app.smallFirstSelector.select(app.runtimeSignalsProvider.sample(), detailNeed)
                val routerOnline = app.autoNetworkRouter.evaluateForRequest().mode ==
                    com.vexora.assistant.network.router.NetworkMode.LOW_DATA_ONLINE
                val hybridOnlineResult = if (attachmentBytes == null) withContext(Dispatchers.IO) {
                    val active = auth.validSession()
                    val pluginContext = com.vexora.assistant.core.plugin.PluginContext(
                        applicationContext, routerOnline, active.userId
                    )
                    if (routerOnline) {
                        app.hybridPluginManager.routeOnline(
                            text, pluginContext,
                            lightweightOnly = selection.tier == com.vexora.assistant.core.plugin.SizeTier.SMALL
                        )
                    } else {
                        app.hybridPluginManager.routeOffline(
                            text, pluginContext,
                            lightweightOnly = selection.tier == com.vexora.assistant.core.plugin.SizeTier.SMALL
                        )
                    }
                } else null
                val hybridOnlineReply = when (hybridOnlineResult) {
                    is com.vexora.assistant.core.plugin.PluginResult.Success -> hybridOnlineResult.message
                    is com.vexora.assistant.core.plugin.PluginResult.Failure -> hybridOnlineResult.message
                    is com.vexora.assistant.core.plugin.PluginResult.PermissionRequired -> hybridOnlineResult.message
                    null -> null
                }
                val streamedReply = StringBuilder()
                val geminiReply = hybridOnlineReply ?: withContext(Dispatchers.IO) {
                    val active = auth.validSession()
                    val relevant = memoryPlugin.relevantContext(active, text) + commandMemoryBrain.recentContext(text, 5, active.userId)
                    val requestedTier = when (selection.tier) {
                        com.vexora.assistant.core.plugin.SizeTier.SMALL ->
                            com.vexora.assistant.ai.online_engine.AiSizeTier.SMALL
                        com.vexora.assistant.core.plugin.SizeTier.MEDIUM ->
                            com.vexora.assistant.ai.online_engine.AiSizeTier.MEDIUM
                        com.vexora.assistant.core.plugin.SizeTier.FULL ->
                            com.vexora.assistant.ai.online_engine.AiSizeTier.FULL
                    }
                    when (val result = lowDataAiClient.ask(
                        prompt = text,
                        requestedTier = requestedTier,
                        history = history.map { it.role to it.content },
                        relevantMemories = relevant,
                        timezone = java.util.TimeZone.getDefault().id,
                        department = aiDepartment,
                        preferredProvider = aiProvider,
                        onChunk = { chunk ->
                            val current = streamedReply.append(chunk).toString()
                            updateOptimisticMessage(streamingAssistantId, chatId, current)
                        },
                        imageBytes = attachmentBytes,
                        imageMimeType = attachmentMimeType
                    )) {
                        is com.vexora.assistant.ai.online_engine.LowDataAiResult.Success -> {
                            val call = result.toolCalls.firstOrNull()
                            if (call != null) {
                                val args = runCatching { JSONObject(call.argumentsJson) }.getOrElse { JSONObject() }
                                "__VEXORA_FUNCTION__" + JSONObject()
                                    .put("name", call.name)
                                    .put("args", args)
                                    .toString()
                            } else result.reply
                        }
                        is com.vexora.assistant.ai.online_engine.LowDataAiResult.Offline -> {
                            val local = app.hybridPluginManager.routeOffline(
                                text,
                                com.vexora.assistant.core.plugin.PluginContext(applicationContext, false, active.userId),
                                lightweightOnly = selection.tier == com.vexora.assistant.core.plugin.SizeTier.SMALL
                            )
                            when (local) {
                                is com.vexora.assistant.core.plugin.PluginResult.Success -> local.message
                                is com.vexora.assistant.core.plugin.PluginResult.Failure -> local.message
                                is com.vexora.assistant.core.plugin.PluginResult.PermissionRequired -> local.message
                                null -> OfflineFeaturePolicy.unavailable("Cloud AI chat")
                            }
                        }
                        is com.vexora.assistant.ai.online_engine.LowDataAiResult.Failure ->
                            throw IllegalStateException(result.reason)
                    }
                }
                if (geminiReply.startsWith("__VEXORA_FUNCTION__")) {
                    updateOptimisticMessage(streamingAssistantId, chatId, "Running the requested action…")
                    if (!commandRouter.isVisionFunctionReply(geminiReply)) {
                        executeFunctionReply(geminiReply)
                        return@launch
                    }
                    val permission = commandRouter.requiredPermissionForFunction(geminiReply)
                    if (permission != null && checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                        pendingFunctionReply = geminiReply
                        chatError = "Device action ke liye permission maangi ja rahi hai."
                        devicePermissionLauncher.launch(permission)
                        chatBusy = false
                        return@launch
                    }
                    if (commandRouter.isVisionFunctionReply(geminiReply)) {
                        val visionActionName = runCatching {
                            JSONObject(geminiReply.removePrefix("__VEXORA_FUNCTION__")).optString("name", "vision action")
                        }.getOrDefault("vision action").take(48)
                        val approved = withContext(Dispatchers.Main.immediate) {
                            suspendCancellableCoroutine<Boolean> { continuation ->
                                securityPlugin.authenticate(
                                    this@MainActivity,
                                    title = "VEXORA: Approve vision action",
                                    subtitle = "AI requested $visionActionName. Fingerprint ya phone PIN se approve karein."
                                ) { authenticated ->
                                    if (continuation.isActive) continuation.resume(authenticated)
                                }
                            }
                        }
                        if (!approved) {
                            chatError = "Security verification nahi hui. Vision action cancel kar diya."
                            chatBusy = false
                            finishWakeWordCommand()
                            return@launch
                        }
                    }
                    if (geminiReply.contains("start_recording") && wakeWordEnabled) stopService(Intent(this@MainActivity, WakeWordService::class.java))
                    val result = if (commandRouter.isVisionFunctionReply(geminiReply)) {
                        commandRouter.executeVisionFunctionReply(geminiReply)
                    } else commandRouter.executeFunctionReply(geminiReply)
                    if (geminiReply.contains("start_recording")) recordingActive = true
                    if (geminiReply.contains("stop_recording")) { recordingActive = false; if (wakeWordEnabled) startWakeWordService() }
                    val reply = result?.reply ?: "Device command samajh nahi aaya. Dobara batayein."
                    withContext(Dispatchers.IO) {
                        val active = auth.validSession()
                        memoryPlugin.captureConversation(active, reply, isUserMessage = false)
                        chatRepository.addMessage(active, chatId, "assistant", reply)
                    }
                } else {
                    withContext(Dispatchers.IO) {
                        val active = auth.validSession()
                        memoryPlugin.captureConversation(active, geminiReply, isUserMessage = false)
                        chatRepository.addMessage(active, chatId, "assistant", geminiReply)
                    }
                }
                val refreshed = withContext(Dispatchers.IO) {
                    chatRepository.listMessages(auth.validSession(), chatId)
                }
                replaceMessagesWithLocal(chatId, refreshed)
                syncContinuitySession(chatId, refreshed)
                refreshed.lastOrNull { it.role == "assistant" }?.content?.let(dualTts::speak)
                chatError = null
                loadChats()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) {
                    updateOptimisticMessage(streamingAssistantId, selectedChatId ?: optimisticChatId, "Generation stopped.")
                    throw e
                }
                val message = e.message ?: "Message send nahi hua. Dobara koshish karein."
                chatError = message
                updateOptimisticMessage(streamingAssistantId, selectedChatId ?: optimisticChatId, "Could not generate a response: $message")
                selectedChatId?.let { id ->
                    try {
                        val refreshed = withContext(Dispatchers.IO) {
                            chatRepository.listMessages(auth.validSession(), id)
                        }
                        replaceMessagesWithLocal(id, refreshed)
                        updateOptimisticMessage(streamingAssistantId, id, "Could not generate a response: $message")
                    } catch (_: Exception) { /* Keep the original readable error. */ }
                }
            } finally {
                chatBusy = false
                chatGenerationJob = null
                finishWakeWordCommand()
            }
        }
    }
    private fun executeWhatsAppMessage(
        originalCommand: String,
        request: com.vexora.assistant.plugins.WhatsAppMessageRequest,
        authenticated: Boolean
    ) {
        chatBusy = true
        chatError = null
        lifecycleScope.launch {
            try {
                val reply = withContext(Dispatchers.IO) {
                    commandRouter.executeWhatsAppMessage(request, authenticated)
                }
                val active = withContext(Dispatchers.IO) { auth.currentSession() ?: auth.validSession() }
                val chatId = selectedChatId ?: withContext(Dispatchers.IO) {
                    chatRepository.createChat(active, "WhatsApp: " + request.recipient.take(32)).id
                }
                selectedChatId = chatId
                withContext(Dispatchers.IO) {
                    chatRepository.addMessage(active, chatId, "user", originalCommand)
                    chatRepository.addMessage(active, chatId, "assistant", reply)
                }
                val refreshed = withContext(Dispatchers.IO) { chatRepository.listMessages(auth.validSession(), chatId) }
                replaceMessagesWithLocal(chatId, refreshed)
                dualTts.speak(reply)
                loadChats()
                chatError = if (reply.startsWith("Automation complete.")) null else reply
            } catch (error: Exception) {
                chatError = error.message ?: "WhatsApp message workflow complete nahi ho saka."
            } finally {
                chatBusy = false
                finishWakeWordCommand()
            }
        }
    }

    private fun executeVisionMessage(text: String) {
        val authenticatedForWorkflow = secureCommandApproved
        chatBusy = true
        chatError = null
        val existingChatId = selectedChatId
        val knownChats = chats.toList()
        lifecycleScope.launch {
            try {
                val reply = withContext(Dispatchers.IO) { commandRouter.executeVision(text, authenticatedForWorkflow) }
                if (commandRouter.isScreenWorkflowCommand(text) && reply.startsWith("Automation complete.")) {
                    commandMemoryBrain.recordWorkflow(text, session?.userId)
                }
                if ((application as VexoraApplication).connectivityMonitor.mode.value == com.vexora.assistant.core.network.AssistantConnectivityMode.OFFLINE_FALLBACK) {
                    val now = java.time.Instant.now().toString()
                    val localChat = selectedChatId ?: "offline-vision"
                    messages.add(StoredMessage("offline-vision-user-$now", localChat, "user", text, now))
                    messages.add(StoredMessage("offline-vision-assistant-$now", localChat, "assistant", reply, now))
                    dualTts.speakOffline(reply)
                    chatError = "Offline Vision: local OCR/accessibility only; cloud visual generation unavailable."
                    return@launch
                }
                val chatId = withContext(Dispatchers.IO) {
                    val active = auth.currentSession() ?: auth.validSession()
                    val chat = existingChatId?.let { id -> knownChats.firstOrNull { it.id == id } }
                        ?: chatRepository.createChat(active, text.take(48))
                    chatRepository.addMessage(active, chat.id, "user", text)
                    chatRepository.addMessage(active, chat.id, "assistant", reply)
                    chat.id
                }
                selectedChatId = chatId
                val refreshed = withContext(Dispatchers.IO) {
                    chatRepository.listMessages(auth.validSession(), chatId)
                }
                replaceMessagesWithLocal(chatId, refreshed)
                syncContinuitySession(chatId, refreshed)
                dualTts.speak(reply)
                loadChats()
            } catch (error: Exception) {
                chatError = error.message ?: "Live Vision request complete nahi hui."
            } finally {
                chatBusy = false
                finishWakeWordCommand()
            }
        }
    }

    override fun onDestroy() {
        dualTts.close()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_OPEN_LIVE_MEDIA = "vexora_open_live_media"
        private const val ORB_PERMISSION_REQUEST = 7082
    }
}
