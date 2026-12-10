package com.vexora.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import android.os.Bundle
import androidx.activity.ComponentActivity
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
import com.vexora.assistant.core.overlay.FloatingOrbService
import com.vexora.assistant.plugins.CommandRouter
import com.vexora.assistant.screens.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class AppScreen { SPLASH, LOGIN, CHAT, SIDEBAR, VOICE, PLUGINS, MEMORY, SETTINGS }

class MainActivity : ComponentActivity() {
    private lateinit var auth: SupabaseClient
    private val chats = mutableStateListOf<ChatSummary>()
    private val messages = mutableStateListOf<StoredMessage>()
    private var session by mutableStateOf<AuthSession?>(null)
    private var screen by mutableStateOf(AppScreen.SPLASH)
    private var selectedChatId by mutableStateOf<String?>(null)
    private var authError by mutableStateOf<String?>(null)
    private var chatError by mutableStateOf<String?>(null)
    private var authBusy by mutableStateOf(false)
    private var chatBusy by mutableStateOf(false)
    private val chatRepository = ChatRepository()
    private val commandRouter by lazy { CommandRouter(applicationContext) }
    private var pendingDeviceCommand: String? = null
    private var pendingFunctionReply: String? = null
    private val devicePermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val functionReply = pendingFunctionReply
        if (functionReply != null) {
            pendingFunctionReply = null
            if (granted) executeFunctionReply(functionReply)
            else chatError = "Device action ke liye permission allow nahi hui."
            return@registerForActivityResult
        }
        val command = pendingDeviceCommand
        pendingDeviceCommand = null
        if (granted && command != null) sendMessage(command)
        else if (!granted) chatError = "Is command ke liye permission zaroori hai. Settings se permission allow karein."
    }
    private val backgroundPrefs by lazy { getSharedPreferences("vexora_background_controls", MODE_PRIVATE) }
    private var wakeWordEnabled by mutableStateOf(false)
    private var floatingOrbEnabled by mutableStateOf(false)
    private var recordingActive by mutableStateOf(false)
    private var pendingOrbPermission = false

    private val wakePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants[Manifest.permission.RECORD_AUDIO] == true) startWakeWordService()
        else wakeWordEnabled = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        auth = SupabaseClient(applicationContext)
        wakeWordEnabled = backgroundPrefs.getBoolean("wake_word_enabled", false)
        floatingOrbEnabled = backgroundPrefs.getBoolean("floating_orb_enabled", false)
        recordingActive = getSharedPreferences("vexora_recorder_state", MODE_PRIVATE).getBoolean("recording_active", false)
        if (wakeWordEnabled && !recordingActive && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startWakeWordService()
        }
        if (floatingOrbEnabled && Settings.canDrawOverlays(this)) startFloatingOrbService()
        session = auth.currentSession()
        setContent {
            VexoraTheme {
                Surface(Modifier.fillMaxSize(), color = VexoraColors.Background) {
                    BackHandler(enabled = screen != AppScreen.CHAT && screen != AppScreen.SPLASH) {
                        screen = when (screen) {
                            AppScreen.SIDEBAR -> AppScreen.CHAT
                            AppScreen.VOICE, AppScreen.PLUGINS, AppScreen.MEMORY -> AppScreen.CHAT
                            AppScreen.SETTINGS -> AppScreen.SIDEBAR
                            AppScreen.LOGIN -> AppScreen.SPLASH
                            else -> AppScreen.CHAT
                        }
                    }
                    when (screen) {
                        AppScreen.SPLASH -> SplashScreen {
                            if (session == null) screen = AppScreen.LOGIN
                            else restoreSession()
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
                            onMemory = { screen = AppScreen.MEMORY },
                            onSend = ::sendMessage,
                            onNewChat = { selectedChatId = null; messages.clear(); chatError = null },
                            recordingActive = recordingActive
                        )
                        AppScreen.SIDEBAR -> SidebarScreen(
                            chats = chats,
                            onBack = { screen = AppScreen.CHAT },
                            onPlugins = { screen = AppScreen.PLUGINS },
                            onMemory = { screen = AppScreen.MEMORY },
                            onSettings = { screen = AppScreen.SETTINGS },
                            onNewChat = { selectedChatId = null; messages.clear(); screen = AppScreen.CHAT },
                            onOpenChat = ::openChat,
                            onRenameChat = ::renameChat,
                            onDeleteChat = ::deleteChat
                        )
                        AppScreen.VOICE -> VoiceScreen(onClose = { screen = AppScreen.CHAT; if (wakeWordEnabled && !recordingActive) startWakeWordService() }, onCommand = { command -> screen = AppScreen.CHAT; if (wakeWordEnabled && !recordingActive) startWakeWordService(); sendMessage(command) })
                        AppScreen.PLUGINS -> PluginsHubScreen { screen = AppScreen.CHAT }
                        AppScreen.MEMORY -> MemoryScreen { screen = AppScreen.CHAT }
                        AppScreen.SETTINGS -> SettingsScreen(
                            onBack = { screen = AppScreen.SIDEBAR },
                            onLogout = ::logout,
                            wakeWordEnabled = wakeWordEnabled,
                            floatingOrbEnabled = floatingOrbEnabled,
                            onWakeWordChange = ::setWakeWordEnabled,
                            onFloatingOrbChange = ::setFloatingOrbEnabled
                        )
                    }
                }
            }
        }
        handleCallback(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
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
                    screen = AppScreen.CHAT
                    loadChats()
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
                screen = AppScreen.CHAT
                loadChats()
            } catch (_: Exception) {
                withContext(Dispatchers.IO) { auth.signOut() }
                session = null
                screen = AppScreen.LOGIN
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
                screen = AppScreen.CHAT
                loadChats()
            } catch (e: Exception) {
                authError = e.message ?: "Login nahi ho saka. Dobara koshish karein."
            } finally { authBusy = false }
        }
    }

    private fun startOAuth(provider: String) {
        runCatching { auth.startOAuth(provider) }
            .onFailure { authError = it.message ?: "Browser login shuru nahi ho saka." }
    }

    private fun setWakeWordEnabled(enabled: Boolean) {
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
        val service = Intent(this, WakeWordService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(service) else startService(service)
        wakeWordEnabled = true
        backgroundPrefs.edit().putBoolean("wake_word_enabled", true).apply()
    }

    private fun setFloatingOrbEnabled(enabled: Boolean) {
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
        if (requestCode == ORB_PERMISSION_REQUEST && pendingOrbPermission) {
            if (Settings.canDrawOverlays(this)) startFloatingOrbService()
            else {
                pendingOrbPermission = false
                floatingOrbEnabled = false
            }
        }
    }

    private fun logout() {
        stopService(Intent(this, WakeWordService::class.java))
        stopService(Intent(this, FloatingOrbService::class.java))
        wakeWordEnabled = false
        floatingOrbEnabled = false
        backgroundPrefs.edit().clear().apply()
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { auth.signOut() }
            session = null
            chats.clear()
            messages.clear()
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

    private fun openChat(id: String) {
        selectedChatId = id
        chatError = null
        lifecycleScope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) {
                    chatRepository.listMessages(auth.validSession(), id)
                }
                messages.clear(); messages.addAll(loaded)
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
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { chatRepository.deleteChat(auth.validSession(), id) }
                if (selectedChatId == id) { selectedChatId = null; messages.clear() }
                loadChats()
            } catch (e: Exception) { chatError = e.message }
        }
    }


    private fun executeFunctionReply(raw: String) {
        val permission = commandRouter.requiredPermissionForFunction(raw)
        if (permission != null && checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            pendingFunctionReply = raw
            chatError = "Device action ke liye permission maangi ja rahi hai."
            devicePermissionLauncher.launch(permission)
            return
        }
        if (raw.contains("start_recording") && wakeWordEnabled) stopService(Intent(this, WakeWordService::class.java))
        val result = commandRouter.executeFunctionReply(raw)
        if (raw.contains("start_recording")) recordingActive = true
        if (raw.contains("stop_recording")) { recordingActive = false; if (wakeWordEnabled) startWakeWordService() }
        val chatId = selectedChatId
        if (result == null || chatId == null) {
            chatError = "Gemini device action execute nahi ho saka."
            chatBusy = false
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
                messages.clear(); messages.addAll(refreshed)
                loadChats()
            } catch (e: Exception) {
                chatError = e.message ?: "Device action ka result save nahi ho saka."
            } finally { chatBusy = false }
        }
    }

    private fun sendMessage(text: String) {
        if (chatBusy || text.isBlank()) return
        val requiredPermission = commandRouter.requiredPermission(text)
        if (requiredPermission != null && checkSelfPermission(requiredPermission) != PackageManager.PERMISSION_GRANTED) {
            pendingDeviceCommand = text
            devicePermissionLauncher.launch(requiredPermission)
            chatError = "Command chalane ke liye permission maangi ja rahi hai."
            return
        }
        val startsRecording = text.contains("recording shuru", true) || text.contains("start recording", true) || text.contains("record karo", true) || text.contains("ریکارڈنگ شروع")
        val stopsRecording = text.contains("recording band", true) || text.contains("stop recording", true) || text.contains("ریکارڈنگ بند")
        if (startsRecording && wakeWordEnabled) stopService(Intent(this, WakeWordService::class.java))
        val localCommand = commandRouter.execute(text)
        if (localCommand != null) {
            val localNow = java.time.Instant.now().toString()
            val localChat = selectedChatId ?: "local-device"
            messages.add(StoredMessage("local-user-$localNow", localChat, "user", text, localNow))
            messages.add(StoredMessage("local-assistant-$localNow", localChat, "assistant", localCommand.reply, localNow))
            if (startsRecording) recordingActive = true
            if (stopsRecording) { recordingActive = false; if (wakeWordEnabled) startWakeWordService() }
            chatBusy = true
            chatError = null
            lifecycleScope.launch {
                try {
                    val id = withContext(Dispatchers.IO) {
                        val active = auth.validSession()
                        val chat = selectedChatId?.let { existing -> chats.firstOrNull { it.id == existing } }
                            ?: chatRepository.createChat(active, text.take(48))
                        chatRepository.addMessage(active, chat.id, "user", text)
                        chatRepository.addMessage(active, chat.id, "assistant", localCommand.reply)
                        chat.id
                    }
                    selectedChatId = id
                    val refreshed = withContext(Dispatchers.IO) { chatRepository.listMessages(auth.validSession(), id) }
                    messages.clear(); messages.addAll(refreshed)
                    loadChats()
                } catch (e: Exception) {
                    chatError = "Device command chal gaya, lekin internet na hone ki wajah se chat history sync nahi hui."
                } finally { chatBusy = false }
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
                    val activeSession = auth.validSession()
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
                    auth.askGemini(auth.validSession(), history.map { it.role to it.content })
                }
                if (geminiReply.startsWith("__VEXORA_FUNCTION__")) {
                    val permission = commandRouter.requiredPermissionForFunction(geminiReply)
                    if (permission != null && checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                        pendingFunctionReply = geminiReply
                        chatError = "Device action ke liye permission maangi ja rahi hai."
                        devicePermissionLauncher.launch(permission)
                        chatBusy = false
                        return@launch
                    }
                    if (geminiReply.contains("start_recording") && wakeWordEnabled) stopService(Intent(this@MainActivity, WakeWordService::class.java))
                    val result = commandRouter.executeFunctionReply(geminiReply)
                    if (geminiReply.contains("start_recording")) recordingActive = true
                    if (geminiReply.contains("stop_recording")) { recordingActive = false; if (wakeWordEnabled) startWakeWordService() }
                    val reply = result?.reply ?: "Device command samajh nahi aaya. Dobara batayein."
                    withContext(Dispatchers.IO) {
                        chatRepository.addMessage(auth.validSession(), chatId, "assistant", reply)
                    }
                } else {
                    withContext(Dispatchers.IO) {
                        chatRepository.addMessage(auth.validSession(), chatId, "assistant", geminiReply)
                    }
                }
                val refreshed = withContext(Dispatchers.IO) {
                    chatRepository.listMessages(auth.validSession(), chatId)
                }
                messages.clear()
                messages.addAll(refreshed)
                chatError = null
                loadChats()
            } catch (e: Exception) {
                chatError = e.message ?: "Message send nahi hua. Dobara koshish karein."
                selectedChatId?.let { id ->
                    try {
                        val refreshed = withContext(Dispatchers.IO) {
                            chatRepository.listMessages(auth.validSession(), id)
                        }
                        messages.clear()
                        messages.addAll(refreshed)
                    } catch (_: Exception) { /* Keep the original readable error. */ }
                }
            } finally {
                chatBusy = false
            }
        }
    }
    companion object { private const val ORB_PERMISSION_REQUEST = 7082 }
}
