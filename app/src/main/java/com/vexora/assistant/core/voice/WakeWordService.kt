package com.vexora.assistant.core.voice

import android.Manifest
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import com.vexora.assistant.MainActivity
import com.vexora.assistant.SupabaseClient
import com.vexora.assistant.core.voice.SpeechRecognizerProvider
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.vexora.assistant.plugins.presence.WakeWordCommandMatcher
import java.util.Locale

/**
 * User-started foreground wake-word listener. Uses the device speech provider;
 * continuous recognition availability and offline language support are OEM-dependent.
 */
class WakeWordService : Service(), RecognitionListener {
    private var recognizer: SpeechRecognizer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var listening = false
    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var audioFocusHeld = false
    private var paused = false
    private var manuallyPaused = false
    private var lastWakeAt = 0L
    private var awaitingCommand = false
    private var restartRunnable: Runnable? = null
    private var notificationWakeCommand: String? = null
    private var notificationOpenVoice = false
    private var responseTts: TextToSpeech? = null
    @Volatile private var processingCommand = false
    private val presencePrefs by lazy { getSharedPreferences("vexora_background_controls", MODE_PRIVATE) }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        manuallyPaused = presencePrefs.getBoolean("wake_word_manually_paused", false)
        paused = manuallyPaused || presencePrefs.getBoolean("wake_word_paused", false)
        startForeground(NOTIFICATION_ID, serviceNotification("Starting microphone…"))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                manuallyPaused = false
                presencePrefs.edit().putBoolean("wake_word_enabled", false).putBoolean("wake_word_paused", false).putBoolean("wake_word_manually_paused", false).remove("wake_command_token").apply()
                stopListening()
                responseTts?.shutdown(); responseTts = null
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                manuallyPaused = true
                paused = true
                presencePrefs.edit().putBoolean("wake_word_paused", true).putBoolean("wake_word_manually_paused", true).remove("wake_command_token").apply()
                stopListening()
                updateNotification("Paused — tap Resume to listen again")
                return START_STICKY
            }
            ACTION_RESUME -> {
                manuallyPaused = false
                paused = false
                presencePrefs.edit().putBoolean("wake_word_enabled", true).putBoolean("wake_word_paused", false).putBoolean("wake_word_manually_paused", false).apply()
                startListening()
            }
            ACTION_RESUME_AFTER_COMMAND -> {
                if (!manuallyPaused && presencePrefs.getBoolean("wake_word_enabled", false)) {
                    paused = false
                    presencePrefs.edit().putBoolean("wake_word_paused", false).apply()
                    startListening()
                }
            }
            null -> if (!paused && !manuallyPaused) startListening()
        }
        return START_STICKY
    }

    private fun startListening() {
        if (listening || paused) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            updateNotification("Microphone permission missing — open VEXORA to allow it")
            stopSelf()
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            updateNotification("Speech recognition is unavailable on this phone")
            stopSelf()
            return
        }
        if (!requestAudioFocus()) {
            updateNotification("Audio focus busy — close another voice recording app and retry")
            return
        }
        runCatching {
            recognizer?.destroy()
            recognizer = SpeechRecognizerProvider.create(this).also { it.setRecognitionListener(this) }
            listening = true
            updateNotification("Listening for “Hey VEXORA”, “Hello Exora” or “Vaxora”")
            listenAgain()
        }.onFailure {
            listening = false
            updateNotification("Wake word could not start: ${it.message ?: "speech service error"}")
            stopSelf()
        }
    }

    private fun listenAgain() {
        if (!listening || paused) return
        val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        runCatching { recognizer?.startListening(request) }
            .onFailure { scheduleRestart(1400L) }
    }

    override fun onResults(results: Bundle?) {
        val phrases = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
        if (awaitingCommand) {
            val command = phrases.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
            if (command.isNotBlank()) {
                deliverCommand(command)
                return
            }
            scheduleRestart(2500L)
            return
        }

        val match = phrases.firstNotNullOfOrNull(WakeWordCommandMatcher::extractCommand)
        if (match != null && System.currentTimeMillis() - lastWakeAt > 5000L) {
            lastWakeAt = System.currentTimeMillis()
            if (match.isBlank()) {
                // Wake phrase and command can be spoken as two separate utterances.
                awaitingCommand = true
                updateNotification("VEXORA activated — listening for your command")
                handler.postDelayed({
                    if (awaitingCommand) {
                        awaitingCommand = false
                        updateNotification("No command heard. Still listening for VEXORA.")
                    }
                }, COMMAND_CAPTURE_TIMEOUT_MS)
                scheduleRestart(1200L)
            } else {
                deliverCommand(match)
            }
            return
        }
        scheduleRestart(2500L)
    }

    private fun deliverCommand(command: String) {
        if (processingCommand) return
        awaitingCommand = false
        paused = true
        processingCommand = true
        presencePrefs.edit().putBoolean("wake_word_paused", true).apply()
        stopListening()
        notificationWakeCommand = null
        notificationOpenVoice = false
        updateNotification("VEXORA is processing your voice command…")

        // Plain chat requests are handled inside the already-running foreground
        // service. Android does not allow a background service to silently open
        // an Activity; device actions are therefore returned to the app for approval.
        Thread({
            val reply = runCatching {
                val client = SupabaseClient(applicationContext)
                val offline = presencePrefs.getString("network_mode_override", "AUTO") == "OFFLINE"
                val activeSession = if (offline) client.currentSession() else client.validSession()
                val answer = if (offline) {
                    val normalized = command.lowercase(Locale.ROOT)
                    when {
                        normalized in setOf("hello", "hi", "hey", "salam", "assalamualaikum", "how are you", "kya haal hai") ->
                            "Hello! VEXORA yahan hai. Offline mode active hai aur main local commands ke liye ready hoon."
                        normalized.contains("time") || normalized.contains("waqt") ->
                            "Abhi waqt ${java.text.SimpleDateFormat("hh:mm a", Locale.getDefault()).format(java.util.Date())} hai."
                        normalized.contains("date") || normalized.contains("tareekh") ->
                            "Aaj ${java.text.SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(java.util.Date())} hai."
                        else ->
                            "VEXORA Offline mode mein active hai. Is sawal ke liye cloud AI chahiye; Online mode on karein. Local device commands app ke andar available hain."
                    }
                } else {
                    client.askGemini(activeSession ?: throw IllegalStateException("Please sign in to VEXORA first."), listOf("user" to command))
                }
                if (!answer.startsWith("__VEXORA_FUNCTION__") && activeSession != null) {
                    runCatching {
                        val repository = com.vexora.assistant.ChatRepository()
                        val savedChatId = presencePrefs.getString("background_voice_chat_id", null)
                        val chatId = if (savedChatId.isNullOrBlank()) {
                            repository.createChat(activeSession, "VEXORA Background Voice").id.also {
                                presencePrefs.edit().putString("background_voice_chat_id", it).apply()
                            }
                        } else savedChatId
                        repository.addMessage(activeSession, chatId, "user", command)
                        repository.addMessage(activeSession, chatId, "assistant", answer)
                    }
                }
                answer
            }.getOrElse { error ->
                "VEXORA response available nahi: ${error.message ?: "request failed"}. App khol kar dobara try karein."
            }

            handler.post {
                if (reply.startsWith("__VEXORA_FUNCTION__")) {
                    processingCommand = false
                    notificationWakeCommand = command
                    val commandToken = java.util.UUID.randomUUID().toString()
                    presencePrefs.edit()
                        .putString("wake_command_token", commandToken)
                        .putBoolean("wake_word_paused", true)
                        .apply()
                    updateNotification("Device action ready — VEXORA khol kar fingerprint/PIN se approve karein")
                } else {
                    presencePrefs.edit()
                        .putString("background_voice_command", command)
                        .putString("background_voice_reply", reply)
                        .apply()
                    sendBroadcast(
                        Intent(ACTION_BACKGROUND_REPLY).setPackage(packageName)
                            .putExtra(EXTRA_BACKGROUND_COMMAND, command)
                            .putExtra(EXTRA_BACKGROUND_REPLY, reply)
                    )
                    speakBackgroundReply(reply)
                }
            }
        }, "VEXORA-background-voice").also { commandThread ->
            commandThread.isDaemon = true
            commandThread.start()
        }
    }

    private fun speakBackgroundReply(reply: String) {
        if (!presencePrefs.getBoolean("voice_output_enabled", true) ||
            presencePrefs.getBoolean("voice_output_muted", false)) {
            finishBackgroundResponse()
            return
        }
        responseTts?.shutdown()
        responseTts = TextToSpeech(applicationContext) { status ->
            if (status != TextToSpeech.SUCCESS) {
                finishBackgroundResponse()
                return@TextToSpeech
            }
            val languageTag = presencePrefs.getString("voice_language_tag", "ur-PK") ?: "ur-PK"
            val selectedLocale = Locale.forLanguageTag(languageTag)
            val engine = responseTts ?: return@TextToSpeech
            val languageResult = engine.setLanguage(selectedLocale)
            if (languageResult == TextToSpeech.LANG_MISSING_DATA ||
                languageResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.language = Locale.getDefault()
            }
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit
                override fun onDone(utteranceId: String?) {
                    handler.post { finishBackgroundResponse() }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    handler.post { finishBackgroundResponse() }
                }
            })
            val speakResult = engine.speak(reply, TextToSpeech.QUEUE_FLUSH, null, "vexora-background-reply")
            if (speakResult == TextToSpeech.ERROR) {
                finishBackgroundResponse()
            } else {
                updateNotification("VEXORA is speaking: " + reply.take(90))
            }
        }
    }

    private fun finishBackgroundResponse() {
        responseTts?.stop()
        responseTts?.shutdown()
        responseTts = null
        processingCommand = false
        paused = false
        presencePrefs.edit().putBoolean("wake_word_paused", false).apply()
        updateNotification("Listening for Hey VEXORA")
        startListening()
    }

    override fun onError(error: Int) {
        if (!paused) scheduleRestart(if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 1600L else 900L)
    }

    private fun scheduleRestart(delay: Long) {
        // Android SpeechRecognizer is a one-shot API. Recreating a recognition
        // request immediately after every result makes the microphone privacy
        // indicator flicker and can starve other audio clients. Keep exactly one
        // pending restart and enforce a cooldown between recognition sessions.
        restartRunnable?.let(handler::removeCallbacks)
        if (listening && !paused) {
            val safeDelay = maxOf(delay, MIN_RECOGNITION_RESTART_MS)
            restartRunnable = Runnable {
                restartRunnable = null
                if (listening && !paused) listenAgain()
            }
            handler.postDelayed(restartRunnable!!, safeDelay)
        }
    }

    private fun requestAudioFocus(): Boolean {
        if (audioFocusHeld) return true
        audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setOnAudioFocusChangeListener { change ->
                    if ((change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT || change == AudioManager.AUDIOFOCUS_LOSS) && listening) {
                        listening = false
                        handler.removeCallbacksAndMessages(null)
                        runCatching { recognizer?.cancel() }
                        runCatching { recognizer?.destroy() }
                        recognizer = null
                        if (change == AudioManager.AUDIOFOCUS_LOSS) {
                            // Permanent loss has no guaranteed gain callback; Resume must reacquire focus.
                            audioFocusHeld = false
                            audioFocusRequest = null
                        }
                        updateNotification("Doosri app audio use kar rahi hai; audio focus wapas aane par resume hoga.")
                    } else if (change == AudioManager.AUDIOFOCUS_GAIN && !manuallyPaused &&
                        presencePrefs.getBoolean("wake_word_enabled", false)) {
                        paused = false
                        audioFocusHeld = true
                        startListening()
                    }
                }
                .setWillPauseWhenDucked(true)
                .build()
            val granted = audioManager?.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            if (granted) {
                audioFocusRequest = request
                audioFocusHeld = true
            } else {
                audioManager?.abandonAudioFocusRequest(request)
                audioFocusRequest = null
                audioFocusHeld = false
            }
            granted
        } else {
            @Suppress("DEPRECATION")
            (audioManager?.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED).also { audioFocusHeld = it }
        }
    }

    private fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) audioFocusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
        else {
            @Suppress("DEPRECATION")
            audioManager?.abandonAudioFocus(null)
        }
        audioFocusRequest = null
        audioFocusHeld = false
    }

    private fun stopListening() {
        listening = false
        awaitingCommand = false
        abandonAudioFocus()
        handler.removeCallbacksAndMessages(null)
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "VEXORA Wake Word", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun serviceAction(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, WakeWordService::class.java).setAction(action)
        return PendingIntent.getService(
            this, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun serviceNotification(message: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            notificationWakeCommand?.let {
                putExtra(EXTRA_WAKE_COMMAND, it)
                putExtra(EXTRA_WAKE_COMMAND_TOKEN, presencePrefs.getString("wake_command_token", null))
            }
            if (notificationOpenVoice) putExtra(EXTRA_OPEN_VOICE, true)
        }
        val open = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("VEXORA background assistant")
            .setContentText(message)
            .setContentIntent(open)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, if (paused) "Resume" else "Pause", serviceAction(if (paused) ACTION_RESUME else ACTION_PAUSE, 1))
            .addAction(0, "Stop", serviceAction(ACTION_STOP, 2))
            .build()
    }

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, serviceNotification(message))
    }

    override fun onBeginningOfSpeech() = Unit
    override fun onBufferReceived(buffer: ByteArray?) = Unit
    override fun onEndOfSpeech() = Unit
    override fun onEvent(eventType: Int, params: Bundle?) = Unit
    override fun onPartialResults(partialResults: Bundle?) = Unit
    override fun onReadyForSpeech(params: Bundle?) = Unit
    override fun onRmsChanged(rmsdB: Float) = Unit

    override fun onDestroy() {
        stopListening()
        responseTts?.shutdown()
        responseTts = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.vexora.assistant.action.STOP_WAKE_WORD"
        const val ACTION_PAUSE = "com.vexora.assistant.action.PAUSE_WAKE_WORD"
        const val ACTION_RESUME = "com.vexora.assistant.action.RESUME_WAKE_WORD"
        const val ACTION_RESUME_AFTER_COMMAND = "com.vexora.assistant.action.RESUME_WAKE_WORD_AFTER_COMMAND"
        const val EXTRA_OPEN_VOICE = "vexora_widget_voice"
        const val EXTRA_WAKE_COMMAND = "vexora_wake_command"
        const val EXTRA_WAKE_COMMAND_TOKEN = "vexora_wake_command_token"
        const val ACTION_BACKGROUND_REPLY = "com.vexora.assistant.action.BACKGROUND_VOICE_REPLY"
        const val EXTRA_BACKGROUND_COMMAND = "vexora_background_command"
        const val EXTRA_BACKGROUND_REPLY = "vexora_background_reply"
        private const val CHANNEL_ID = "vexora_wake_word"
        private const val NOTIFICATION_ID = 4101
        private const val COMMAND_CAPTURE_TIMEOUT_MS = 10_000L
        private const val MIN_RECOGNITION_RESTART_MS = 2500L
    }
}
