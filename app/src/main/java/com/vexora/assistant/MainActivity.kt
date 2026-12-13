package com.vexora.assistant

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.content.ContentValues
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.provider.MediaStore
import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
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
import com.vexora.assistant.media.GeminiLiveVoiceSession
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONArray
import java.time.Instant
import com.vexora.assistant.core.continuity.DeviceContinuityRepository
import com.vexora.assistant.core.continuity.RemoteActionCoordinator
import com.vexora.assistant.core.continuity.ApprovedRemoteActionExecutor
import com.vexora.assistant.core.continuity.Step7BiometricApprovalAdapter
import com.vexora.assistant.core.continuity.SharedPreferencesRemoteActionReplayGuard

private enum class AppScreen { SPLASH, LOGIN, CHAT, SIDEBAR, VOICE, PLUGINS, MEMORY, SETTINGS, CONTINUITY }

class MainActivity : FragmentActivity() {
    private val securityPlugin by lazy { SecurityPlugin(applicationContext) }
    private var secureCommandApproved = false
    private var appUnlocked = false
    private var openingLiveMedia = false
    private var approvedFunctionReply: String? = null
    private lateinit var auth: SupabaseClient
    private val chats = mutableStateListOf<ChatSummary>()
    private val messages = mutableStateListOf<StoredMessage>()
    private var imageAttachments by mutableStateOf<Map<String, List<ChatAttachment>>>(emptyMap())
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
    private val chatRepository = ChatRepository()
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
    private var voiceLanguageTag by mutableStateOf("ur-PK")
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
    private val chatPicturePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) uploadChatMedia(uri, "image")
    }
    private val chatVideoPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) uploadChatMedia(uri, "video")
    }
    private val chatFilePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) uploadChatMedia(uri, null)
    }
    private val chatCameraLauncher = registerForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        if (bitmap != null) uploadChatCameraImage(bitmap)
    }
    private val liveVoicePermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startLiveVoiceSession() else liveVoiceStatus = "Microphone permission allow nahi hui."
    }
    private val backgroundPrefs by lazy { getSharedPreferences("vexora_background_controls", MODE_PRIVATE) }
    private var wakeWordEnabled by mutableStateOf(false)
    private var wakeWordCommandInProgress = false
    private var floatingOrbEnabled by mutableStateOf(false)
    private var recordingActive by mutableStateOf(false)
    private var liveVoiceActive by mutableStateOf(false)
    private var liveVoiceStatus by mutableStateOf("")
    private var liveVoiceTranscript by mutableStateOf("")
    private var liveVoiceJob: Job? = null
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
        wakeWordEnabled = backgroundPrefs.getBoolean("wake_word_enabled", false)
        floatingOrbEnabled = backgroundPrefs.getBoolean("floating_orb_enabled", false)
        recordingActive = getSharedPreferences("vexora_recorder_state", MODE_PRIVATE).getBoolean("recording_active", false)
        if (wakeWordEnabled && !backgroundPrefs.getBoolean("wake_word_paused", false) && !recordingActive &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startWakeWordService()
        }
        if (floatingOrbEnabled && Settings.canDrawOverlays(this)) startFloatingOrbService()
        session = auth.currentSession()
        setContent {
            VexoraTheme {
                val connectivityMode by (application as VexoraApplication).connectivityMonitor.mode.collectAsState()
                Surface(Modifier.fillMaxSize(), color = VexoraColors.Background) {
                    BackHandler(enabled = screen != AppScreen.CHAT && screen != AppScreen.SPLASH) {
                        screen = when (screen) {
                            AppScreen.SIDEBAR -> AppScreen.CHAT
                            AppScreen.VOICE, AppScreen.PLUGINS, AppScreen.MEMORY -> AppScreen.CHAT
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
                            onMenu = { screen = AppScreen.SIDEBAR; loadChats() },
                            onVoice = { if (wakeWordEnabled) stopService(Intent(this, WakeWordService::class.java)); screen = AppScreen.VOICE },
                            onPlugins = { screen = AppScreen.PLUGINS },
                            onMemory = ::openMemory,
                            onLiveMedia = { if (session == null) screen = AppScreen.LOGIN else requestLiveMediaAccess() },
                            onSend = ::sendMessage,
                            onStopAutomation = { chatError = if (commandRouter.cancelScreenAutomation()) "Screen automation stop kar di ja rahi hai." else "Koi screen automation active nahi hai." },
                            onNewChat = { selectedChatId = null; messages.clear(); chatError = null },
                            recordingActive = recordingActive,
                            connectivityMode = connectivityMode.name,
                            imageAttachments = imageAttachments,
                            onSaveImage = { saveOrShareChatImage(it, share = false) },
                            onShareImage = { saveOrShareChatImage(it, share = true) },
                            onPickPicture = { chatPicturePicker.launch(arrayOf("image/*")) },
                            onPickVideo = { chatVideoPicker.launch(arrayOf("video/*")) },
                            onOpenCamera = { chatCameraLauncher.launch(null) },
                            onPickFile = { chatFilePicker.launch(arrayOf("*/*")) },
                            onStartLiveVoice = ::requestStartLiveVoice,
                            onStopLiveVoice = ::stopLiveVoiceSession,
                            liveVoiceActive = liveVoiceActive,
                            liveVoiceStatus = liveVoiceStatus,
                            liveVoiceTranscript = liveVoiceTranscript,
                            dictationLanguageTag = voiceLanguageTag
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
                            voiceLanguageTag = voiceLanguageTag,
                            onVoiceLanguageChange = { tag -> voiceLanguageTag = tag; backgroundPrefs.edit().putString("voice_language_tag", tag).apply() },
                            onVoiceOutputEnabledChange = { voiceOutputEnabled = it; dualTts.setEnabled(it) },
                            onVoiceOutputMutedChange = { voiceOutputMuted = it; dualTts.setMuted(it) },
                            onVoiceOutputStop = { dualTts.stop() },
                            onContinuity = { screen = AppScreen.CONTINUITY; refreshContinuityData() }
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

    override fun onStop() {
        stopLiveVoiceSession()
        super.onStop()
        if (securityPlugin.isAppLockEnabled() && screen != AppScreen.LOGIN && !openingLiveMedia) {
            appUnlocked = false
            VisionFrameStore.setPaused(true)
            screen = AppScreen.SPLASH
        }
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
            runCatching { startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
                .onFailure { chatError = "Default apps settings nahi khul sakin." }
            return
        }
        if (manager.isRoleHeld(RoleManager.ROLE_ASSISTANT)) {
            isDefaultAssistant = true
            return
        }
        runCatching {
            assistantRoleLauncher.launch(manager.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT))
        }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
                .onFailure { chatError = "Default apps settings nahi khul sakin." }
        }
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
            startActivityForResult(permissionIntent, ORB_PERMISSION_REQUEST)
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
            imageAttachments = emptyMap()
            authError = null
            chatError = null
            screen = AppScreen.LOGIN
        }
    }


    private fun saveOrShareChatImage(attachment: ChatAttachment, share: Boolean) {
        lifecycleScope.launch {
            try {
                val savedUri = withContext(Dispatchers.IO) {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                        throw IllegalStateException("Gallery save ke liye Android 10 ya newer chahiye.")
                    }
                    val active = auth.validSession()
                    val bytes = continuityRepository.downloadPrivateMedia(active, attachment.objectPath)
                    val video = attachment.mediaKind == "video"
                    val image = attachment.mediaKind == "image"
                    val extension = when (attachment.mimeType) {
                        "image/png" -> "png"
                        "image/webp" -> "webp"
                        "video/webm" -> "webm"
                        "video/mp4" -> "mp4"
                        "application/pdf" -> "pdf"
                        "text/plain" -> "txt"
                        "application/msword" -> "doc"
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
                        "application/vnd.ms-excel" -> "xls"
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "xlsx"
                        "application/vnd.ms-powerpoint" -> "ppt"
                        "application/vnd.openxmlformats-officedocument.presentationml.presentation" -> "pptx"
                        else -> "jpg"
                    }
                    val collection = when {
                        video -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                        image -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                        else -> MediaStore.Downloads.EXTERNAL_CONTENT_URI
                    }
                    val relativePath = when {
                        video -> "Movies/VEXORA"
                        image -> "Pictures/VEXORA"
                        else -> "Download/VEXORA"
                    }
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, "vexora-" + attachment.id + "." + extension)
                        put(MediaStore.MediaColumns.MIME_TYPE, attachment.mimeType)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                    val uri = contentResolver.insert(collection, values)
                        ?: throw IllegalStateException("Media device par save nahi ho saki.")
                    try {
                        contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                            ?: throw IllegalStateException("Media file write nahi ho saki.")
                        val completed = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                        contentResolver.update(uri, completed, null, null)
                    } catch (error: Exception) {
                        contentResolver.delete(uri, null, null)
                        throw error
                    }
                    uri
                }
                if (share) {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = attachment.mimeType
                        putExtra(Intent.EXTRA_STREAM, savedUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(intent, when (attachment.mediaKind) { "video" -> "Share video"; "image" -> "Share image"; else -> "Share file" }))
                } else {
                    chatError = when (attachment.mediaKind) { "video" -> "Video Movies/VEXORA folder mein save ho gayi."; "image" -> "Image Pictures/VEXORA folder mein save ho gayi."; else -> "File Downloads/VEXORA folder mein save ho gayi." }
                }
            } catch (error: Exception) {
                chatError = error.message ?: "Media save/share nahi ho saki."
            }
        }
    }

    private fun requestStartLiveVoice() {
        if (session == null) {
            screen = AppScreen.LOGIN
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startLiveVoiceSession()
        } else {
            liveVoicePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun startLiveVoiceSession() {
        if (liveVoiceJob?.isActive == true) return
        liveVoiceStatus = "Gemini Live se secure connection ban raha hai…"
        liveVoiceTranscript = ""
        liveVoiceActive = true
        liveVoiceJob = lifecycleScope.launch {
            try {
                GeminiLiveVoiceSession(
                    applicationContext,
                    SupabaseClient(applicationContext),
                    onStatus = { status -> runOnUiThread { liveVoiceStatus = status } },
                    onTranscript = { transcript -> runOnUiThread { liveVoiceTranscript = transcript.take(1000) } }
                ).run()
            } catch (_: CancellationException) {
                // User pressed Stop or the activity left the foreground.
            } catch (error: Exception) {
                runOnUiThread { liveVoiceStatus = error.message ?: "Live voice connection fail ho gaya." }
            } finally {
                runOnUiThread {
                    liveVoiceActive = false
                    liveVoiceJob = null
                }
            }
        }
    }

    private fun stopLiveVoiceSession() {
        liveVoiceJob?.cancel()
        liveVoiceJob = null
        liveVoiceActive = false
        if (liveVoiceStatus.isBlank() || liveVoiceStatus.contains("connected", true)) {
            liveVoiceStatus = "Live voice band kar di."
        }
    }

    private fun uploadChatMedia(uri: Uri, expectedKind: String?) {
        lifecycleScope.launch {
            try {
                val mime = contentResolver.getType(uri)?.lowercase()
                    ?: throw IllegalArgumentException("File ka media type identify nahi hua.")
                val kind = when {
                    mime in setOf("image/jpeg", "image/png", "image/webp") -> "image"
                    mime in setOf("video/mp4", "video/webm") -> "video"
                    mime in setOf(
                        "application/pdf", "text/plain", "application/msword",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        "application/vnd.ms-excel",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                        "application/vnd.ms-powerpoint",
                        "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                    ) -> "file"
                    else -> throw IllegalArgumentException("Image, video, PDF, TXT, DOC/DOCX, XLS/XLSX aur PPT/PPTX files supported hain.")
                }
                if (expectedKind != null && expectedKind != kind) {
                    throw IllegalArgumentException(if (expectedKind == "image") "Picture select karein." else "Video select karein.")
                }
                val bytes = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use { input ->
                        val output = ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > 100 * 1024 * 1024) throw IllegalArgumentException("File 100 MB se chhoti honi chahiye.")
                            output.write(buffer, 0, count)
                        }
                        output.toByteArray()
                    } ?: throw IllegalStateException("Selected file open nahi ho saki.")
                }
                persistChatAttachment(bytes, mime, kind)
            } catch (error: Exception) {
                chatError = error.message ?: "Media attach nahi ho saki."
            }
        }
    }

    private fun uploadChatCameraImage(bitmap: Bitmap) {
        lifecycleScope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) {
                    ByteArrayOutputStream().use { output ->
                        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output)) {
                            throw IllegalStateException("Camera image compress nahi ho saki.")
                        }
                        output.toByteArray()
                    }
                }
                persistChatAttachment(bytes, "image/jpeg", "image")
            } catch (error: Exception) {
                chatError = error.message ?: "Camera photo attach nahi ho saki."
            } finally {
                bitmap.recycle()
            }
        }
    }

    private suspend fun persistChatAttachment(bytes: ByteArray, mime: String, kind: String) {
        chatBusy = true
        chatError = null
        try {
            val active = withContext(Dispatchers.IO) { auth.validSession() }
            val uploaded = withContext(Dispatchers.IO) { continuityRepository.uploadPrivateMedia(active, bytes, mime) }
            if (uploaded.optBoolean("queued")) {
                throw IllegalStateException("Offline upload queue available hai, lekin chat attachment ko online connection chahiye. Internet connect karke dobara try karein.")
            }
            val objectPath = uploaded.optString("object_path")
            if (objectPath.isBlank()) throw IllegalStateException("Private media upload ka object path nahi mila.")
            val chatId = selectedChatId ?: withContext(Dispatchers.IO) {
                chatRepository.createChat(active, if (kind == "image") "Picture" else if (kind == "video") "Video" else "File").id
            }
            selectedChatId = chatId
            val messageId = withContext(Dispatchers.IO) {
                chatRepository.addMessageReturningId(active, chatId, "user", when (kind) { "image" -> "Picture attached"; "video" -> "Video attached"; else -> "File attached" })
                // The returned message ID is required to bind the private file to this exact chat message.
            }
            val actualMessageId = messageId
            withContext(Dispatchers.IO) {
                chatRepository.addAttachment(active, continuityRepository, actualMessageId, kind, mime, objectPath, bytes.size.toLong())
            }
            val refreshed = withContext(Dispatchers.IO) { chatRepository.listMessages(auth.validSession(), chatId) }
            val attachments = withContext(Dispatchers.IO) { chatRepository.listMediaAttachments(auth.validSession(), chatId, continuityRepository) }
            replaceMessagesWithLocal(chatId, refreshed)
            imageAttachments = attachments
            syncContinuitySession(chatId, refreshed)
            loadChats()
        } finally {
            chatBusy = false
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
                val attachments = withContext(Dispatchers.IO) {
                    chatRepository.listMediaAttachments(auth.validSession(), id, continuityRepository)
                }
                replaceMessagesWithLocal(id, loaded)
                imageAttachments = attachments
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
            val saved = commandMemoryBrain.rememberLocally(content)
            val reply = if (saved) "Theek hai, yeh baat phone ki local memory mein save ho gayi."
                else "Yeh baat save nahi ki. Password, PIN, OTP aur bank details memory mein save nahi hotin."
            val now = java.time.Instant.now().toString()
            val localChat = selectedChatId ?: "offline-memory"
            messages.add(StoredMessage("offline-remember-user-$now", localChat, "user", text, now))
            messages.add(StoredMessage("offline-remember-assistant-$now", localChat, "assistant", reply, now))
            dualTts.speakOffline(reply)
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
        // Ordinary voice questions go through normally; sendMessage requests approval only for sensitive actions.
        sendMessage(command)
    }

    private fun isSensitiveCommand(text: String): Boolean {
        val value = text.lowercase(java.util.Locale.ROOT).trim()
        fun containsWholePhrase(phrase: String): Boolean =
            com.vexora.assistant.plugins.CommandTextMatchers.containsWholePhrase(value, phrase)

        // A spoken question about PINs/passwords is information-seeking, not an action.
        val isQuestion = Regex("^(?:what|who|why|how|when|where|is|are|explain|tell me|kya|kiya|kaise|kyun|کیا|کیوں|کیسے)\\b")
            .containsMatchIn(value)
        if (isQuestion) return commandRouter.requiresScreenAuthentication(text)

        val parsedCommands = com.vexora.assistant.plugins.CommandIntentParser.parseSequence(text).orEmpty()
        val phoneIntent = value.startsWith("call ") || value.startsWith("phone ") || value.startsWith("dial ") ||
            value.startsWith("place call ") || value.startsWith("number milao ") ||
            parsedCommands.any { it is com.vexora.assistant.plugins.ParsedDeviceCommand.Dial || it is com.vexora.assistant.plugins.ParsedDeviceCommand.CallContact }
        val sendIntent = value.startsWith("send sms ") || value.startsWith("send message ") || value.startsWith("send text ") ||
            parsedCommands.any { it is com.vexora.assistant.plugins.ParsedDeviceCommand.SendSms || it is com.vexora.assistant.plugins.ParsedDeviceCommand.ComposeSms }

        val deleteIntent = listOf("delete", "remove", "erase", "hatao", "mita do", "ختم", "حذف")
            .any(::containsWholePhrase) &&
            Regex("^(?:(?:please|can you|could you)\\s+)?(?:i want to\\s+|mujhe\\s+)?(?:delete|remove|erase|hatao|mita do|ختم|حذف)\\b")
                .containsMatchIn(value)

        val securityAction = Regex("^(?:(?:please|can you|could you)\\s+)?(?:change|reset|set|show|reveal|enter|use|unlock|open|pay|transfer|send)\\b")
            .containsMatchIn(value) &&
            listOf("password", "passcode", "pin", "payment", "pay", "transfer money", "paise bhejo", "پیسے", "پاس ورڈ")
                .any(::containsWholePhrase)
        val explicitScreenOrSettingsAction = listOf(
            "security setting", "security settings", "open settings", "settings kholo", "settings khol do",
            "open system settings", "open wifi settings", "screen read", "read screen", "screen tap",
            "tap screen", "screen type", "type screen", "screen back", "go back", "screen scroll",
            "scroll screen", "click this", "tap this", "tap it", "ab is par click karo",
            "is par click karo", "ab isay click karo", "camera kholo", "open live media",
            "screen sharing", "generate picture", "generate video"
        ).any(::containsWholePhrase)

        return deleteIntent || securityAction || explicitScreenOrSettingsAction ||
            phoneIntent || sendIntent || commandRouter.requiresScreenAuthentication(text)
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

    private fun sendMessage(text: String, skipPermissionCheck: Boolean = false) {
        if (text.isBlank()) { finishWakeWordCommand(); return }
        if (text.trim().lowercase(java.util.Locale.ROOT) in setOf("repeat last workflow", "run last workflow", "repeat last task")) {
            val routine = commandMemoryBrain.latestWorkflow()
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
        commandMemoryBrain.recordCommand(text)
        if (listOf("i prefer", "i like", "mujhe pasand", "meri preference", "مجھے پسند").any { text.contains(it, true) }) commandMemoryBrain.recordPreference(text)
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
                sendMessage(text, skipPermissionCheck)
                secureCommandApproved = false
            }
            return
        }
        if (commandRouter.isVisionCommand(text)) {
            executeVisionMessage(text)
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
                persona?.let { commandMemoryBrain.recordMood(it.currentMoodName()) }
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
                        withContext(Dispatchers.IO) { commandMemoryBrain.recallOffline(session, text, 5) }
                    } else emptyList()
                    val localPersona = (application as VexoraApplication).pluginRegistry.find("assistant.persona")
                        as? com.vexora.assistant.plugins.persona.PersonaPlugin
                    val reply = localCommand?.reply ?: when {
                        localMatches.isNotEmpty() && listOf("remember", "recall", "yaad", "memory", "pasand", "preference", "mood", "what did i say").any { text.contains(it, true) } ->
                            "Phone ki local memory se yeh mila:\n" + localMatches.joinToString("\n")
                        localPersona != null && listOf("sad", "upset", "pareshan", "udaas", "lonely", "calm", "relax", "sukoon", "tension", "joke", "funny", "music", "song", "اداس", "پریشان").any { text.contains(it, true) } ->
                            localPersona.offlineReply(text).also { commandMemoryBrain.recordMood(localPersona.currentMoodName()) }
                        else -> OfflineFeaturePolicy.unavailable("Cloud AI chat")
                    }
                    val now = java.time.Instant.now().toString()
                    val localChat = selectedChatId ?: "offline-local"
                    val offlinePair = listOf(
                        StoredMessage("offline-user-$now", localChat, "user", text, now),
                        StoredMessage("offline-assistant-$now", localChat, "assistant", reply, now)
                    )
                    localCommandMessages.getOrPut(localChat) { mutableListOf() }.addAll(offlinePair)
                    messages.addAll(offlinePair)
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
            chatBusy = true
            chatError = null
            lifecycleScope.launch {
                try {
                    val activeSession = withContext(Dispatchers.IO) {
                        auth.currentSession() ?: auth.validSession()
                    }
                    val chatId = selectedChatId ?: withContext(Dispatchers.IO) {
                        chatRepository.createChat(activeSession, text.take(48)).id
                    }
                    selectedChatId = chatId
                    val savedMessages = withContext(Dispatchers.IO) {
                        chatRepository.addMessage(activeSession, chatId, "user", text)
                        chatRepository.addMessage(activeSession, chatId, "assistant", localCommand.reply)
                        chatRepository.listMessages(activeSession, chatId)
                    }
                    localCommandMessages[chatId] = savedMessages.toMutableList()
                    replaceMessagesWithLocal(chatId, savedMessages)
                    loadChats()
                    dualTts.speak(localCommand.reply)
                    chatError = null
                } catch (error: Exception) {
                    chatError = "Command execute ho gaya, lekin chat history database mein save nahi hui: " +
                        (error.message ?: "Dobara sync karein.")
                } finally {
                    chatBusy = false
                    finishWakeWordCommand()
                }
            }
            return
        }
        chatBusy = true
        chatError = null
        val existingChatId = selectedChatId
        val knownChats = chats.toList()
        lifecycleScope.launch {
            try {
                val chatId = withContext(Dispatchers.IO) {
                    val activeSession = auth.currentSession() ?: auth.validSession()
                    memoryPlugin.captureConversation(activeSession, text)
                    val chat = existingChatId?.let { id -> knownChats.firstOrNull { it.id == id } }
                        ?: chatRepository.createChat(activeSession, text.take(48))
                    chatRepository.addMessage(activeSession, chat.id, "user", text)
                    chat.id
                }
                selectedChatId = chatId
                val history = withContext(Dispatchers.IO) {
                    chatRepository.listMessages(auth.validSession(), chatId)
                }
                val geminiReply = withContext(Dispatchers.IO) {
                    val active = auth.validSession()
                    val relevant = memoryPlugin.relevantContext(active, text) + commandMemoryBrain.recentContext(text, 5)
                    auth.askGemini(active, history.map { it.role to it.content }, relevant)
                }
                if (geminiReply.startsWith("__VEXORA_FUNCTION__")) {
                    val requestedFunction = runCatching {
                        JSONObject(geminiReply.removePrefix("__VEXORA_FUNCTION__"))
                    }.getOrNull()
                    val requestedName = requestedFunction?.optString("name").orEmpty()
                    if (requestedName == "generate_picture" || requestedName == "generate_video") {
                        val reply = if (requestedName == "generate_picture") {
                            "Image generation abhi zero-budget mode mein band hai. Gemini image generation API paid hai; koi paid request nahi bheji gayi aur aap se charge nahi hoga."
                        } else {
                            "Video generation zero-budget mode mein band hai. Gemini video generation paid hai; koi paid job start nahi ki gayi aur aap se charge nahi hoga."
                        }
                        withContext(Dispatchers.IO) {
                            val active = auth.validSession()
                            chatRepository.addMessage(active, chatId, "assistant", reply)
                        }
                        val refreshed = withContext(Dispatchers.IO) {
                            chatRepository.listMessages(auth.validSession(), chatId)
                        }
                        replaceMessagesWithLocal(chatId, refreshed)
                        syncContinuitySession(chatId, refreshed)
                        chatError = null
                        loadChats()
                        return@launch
                    }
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
                chatError = e.message ?: "Message send nahi hua. Dobara koshish karein."
                selectedChatId?.let { id ->
                    try {
                        val refreshed = withContext(Dispatchers.IO) {
                            chatRepository.listMessages(auth.validSession(), id)
                        }
                        replaceMessagesWithLocal(id, refreshed)
                    } catch (_: Exception) { /* Keep the original readable error. */ }
                }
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
                    commandMemoryBrain.recordWorkflow(text)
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
        stopLiveVoiceSession()
        dualTts.close()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_OPEN_LIVE_MEDIA = "vexora_open_live_media"
        private const val ORB_PERMISSION_REQUEST = 7082
    }
}
