package com.vexora.assistant.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexora.assistant.R
import com.vexora.assistant.StoredMessage
import com.vexora.assistant.core.theme.*
import com.vexora.assistant.core.voice.SpeechRecognizerProvider
import java.util.Locale

@Composable
fun ChatScreen(
    email: String,
    messages: List<StoredMessage>,
    busy: Boolean,
    error: String?,
    onMenu: () -> Unit,
    onVoice: () -> Unit,
    onPlugins: () -> Unit,
    onMemory: () -> Unit,
    onSend: (String) -> Unit,
    onNewChat: () -> Unit,
    onStopAutomation: () -> Unit = {},
    onLiveMedia: () -> Unit = {},
    recordingActive: Boolean = false,
    connectivityMode: String = "ONLINE",
    imageAttachments: Map<String, List<com.vexora.assistant.ChatAttachment>> = emptyMap(),
    onSaveImage: (com.vexora.assistant.ChatAttachment) -> Unit = {},
    onShareImage: (com.vexora.assistant.ChatAttachment) -> Unit = {},
    onPickPicture: () -> Unit = {},
    onPickVideo: () -> Unit = {},
    onOpenCamera: () -> Unit = {},
    onPickFile: () -> Unit = {},
    onStartLiveVoice: () -> Unit = {},
    onStopLiveVoice: () -> Unit = {},
    liveVoiceActive: Boolean = false,
    liveVoiceStatus: String = "",
    liveVoiceTranscript: String = "",
    dictationLanguageTag: String = Locale.getDefault().toLanguageTag()
) {
    val context = LocalContext.current
    var input by remember { mutableStateOf("") }
    var expandedImage by remember { mutableStateOf<com.vexora.assistant.ChatAttachment?>(null) }
    var attachmentMenu by remember { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    var speechStatus by remember { mutableStateOf("") }
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    val messageListState = rememberLazyListState()
    val online = connectivityMode == "ONLINE"
    val suggestions = listOf("Aaj ka plan banao", "Mujhe kuch samjhao", "Message likh do", "Ideas explore karo")

    fun submitMessage() {
        val clean = input.trim()
        if (clean.isNotEmpty() && !busy) {
            input = ""
            onSend(clean)
        }
    }

    fun beginDictation() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            speechStatus = "Is phone par speech recognition available nahi."
            return
        }
        runCatching {
            recognizer?.destroy()
            val speech = SpeechRecognizerProvider.create(context)
            recognizer = speech
            speech.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { listening = true; speechStatus = "Sun raha hoon…" }
                override fun onBeginningOfSpeech() { listening = true; speechStatus = "Bolte rahein…" }
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() { speechStatus = "Text tayyar ho raha hai…" }
                override fun onError(error: Int) {
                    listening = false
                    speechStatus = "Awaaz samajh nahi aayi. Dobara mic dabayein."
                }
                override fun onResults(results: Bundle?) {
                    listening = false
                    val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    if (phrase.isNotBlank()) {
                        input = listOf(input.trim(), phrase.trim()).filter { it.isNotBlank() }.joinToString(" ")
                        speechStatus = "Text message box mein aa gaya."
                    } else speechStatus = "Koi awaaz detect nahi hui."
                }
                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, dictationLanguageTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            speech.startListening(intent)
            listening = true
            speechStatus = "Microphone shuru ho raha hai…"
        }.onFailure {
            listening = false
            speechStatus = it.message ?: "Microphone shuru nahi ho saka."
        }
    }

    val microphonePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) beginDictation() else speechStatus = "Microphone permission allow nahi hui."
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { recognizer?.cancel(); recognizer?.destroy() }
            recognizer = null
        }
    }

    LaunchedEffect(messages.size, busy, error) {
        val count = messages.size + (if (busy) 1 else 0) + (if (error != null) 1 else 0)
        if (messages.isNotEmpty() && count > 0) messageListState.animateScrollToItem(count - 1)
    }

    expandedImage?.let { attachment ->
        Dialog(onDismissRequest = { expandedImage = null }, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize(), color = VexoraColors.Background) {
                Column(Modifier.fillMaxSize().padding(12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Image", Modifier.weight(1f), color = VexoraColors.TextPrimary, fontWeight = FontWeight.Bold)
                        IconButton(onClick = { expandedImage = null }) {
                            Icon(Icons.Default.Close, "Close image", tint = VexoraColors.TextPrimary)
                        }
                    }
                    AsyncImage(model = attachment.signedUrl, contentDescription = "Full screen chat image",
                        modifier = Modifier.weight(1f).fillMaxWidth(), contentScale = ContentScale.Fit)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(onClick = { onSaveImage(attachment) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Download, null); Spacer(Modifier.width(6.dp)); Text("Save")
                        }
                        Button(onClick = { onShareImage(attachment) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Share, null); Spacer(Modifier.width(6.dp)); Text("Share")
                        }
                    }
                }
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(VexoraColors.Background)) {
        Column(
            Modifier.widthIn(max = minOf(maxWidth, 920.dp)).fillMaxSize()
                .align(Alignment.TopCenter).padding(horizontal = 16.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onMenu) { Icon(Icons.Default.Menu, "Open menu", tint = VexoraColors.TextPrimary) }
                Image(painter = painterResource(R.drawable.vexora_icon_foreground), contentDescription = "VEXORA AI", modifier = Modifier.size(34.dp))
                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                    Text("VEXORA AI", color = VexoraColors.Cyan, fontWeight = FontWeight.Black, fontSize = 17.sp, letterSpacing = 1.5.sp)
                    Text(email, color = VexoraColors.TextSecondary, fontSize = 10.sp, maxLines = 1)
                }
                Surface(color = (if (online) VexoraColors.Cyan else VexoraColors.Blue).copy(alpha = .12f), shape = CircleShape) {
                    Text(if (online) "ONLINE" else "OFFLINE", Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        color = if (online) VexoraColors.Cyan else VexoraColors.Blue, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
                IconButton(onClick = onMemory) { Icon(Icons.Default.Bookmark, "Open memory", tint = VexoraColors.Cyan) }
                IconButton(onClick = { input = ""; onNewChat() }) { Icon(Icons.Default.Add, "New chat", tint = VexoraColors.Cyan) }
            }
            HorizontalDivider(color = VexoraColors.Outline)

            if (messages.isEmpty()) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    GlowOrb(size = 124.dp)
                    Spacer(Modifier.height(24.dp))
                    Text("Kya hukm hai?", color = VexoraColors.TextPrimary, style = MaterialTheme.typography.headlineMedium)
                    Text("Aapka AI assistant tayyar hai.", color = VexoraColors.TextSecondary, style = MaterialTheme.typography.bodyMedium)
                    if (busy) Text("VEXORA soch raha hai…", Modifier.padding(top = 12.dp), color = VexoraColors.Cyan, fontSize = 12.sp)
                    if (error != null) Text(error, Modifier.padding(top = 12.dp), color = VexoraColors.Error, style = MaterialTheme.typography.bodySmall)
                    if (recordingActive) Text("● RECORDING ACTIVE", Modifier.padding(top = 10.dp), color = VexoraColors.Error, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(24.dp))
                    suggestions.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            pair.forEach { suggestion ->
                                Card(
                                    Modifier.weight(1f).padding(vertical = 5.dp).clickable { input = suggestion },
                                    colors = CardDefaults.cardColors(containerColor = VexoraColors.Surface),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, VexoraColors.Outline),
                                    shape = RoundedCornerShape(16.dp)
                                ) { Text(suggestion, Modifier.fillMaxWidth().padding(14.dp), color = VexoraColors.TextPrimary, fontSize = 12.sp) }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip(onClick = onStartLiveVoice, label = { Text("Live Voice") }, leadingIcon = { Icon(Icons.Default.Mic, null) })
                        AssistChip(onClick = onLiveMedia, label = { Text("Vision") }, leadingIcon = { Icon(Icons.Default.Visibility, null) })
                        AssistChip(onClick = onPlugins, label = { Text("Plugins") }, leadingIcon = { Icon(Icons.Default.Add, null) })
                    }
                }
            } else {
                LazyColumn(
                    state = messageListState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(messages, key = { it.id }) { message ->
                        val user = message.role == "user"
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = if (user) Arrangement.End else Arrangement.Start) {
                            Column(
                                Modifier.widthIn(max = 560.dp)
                                    .background(if (user) VexoraColors.UserBubble else VexoraColors.Surface,
                                        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp,
                                            bottomStart = if (user) 18.dp else 5.dp, bottomEnd = if (user) 5.dp else 18.dp))
                                    .padding(horizontal = 15.dp, vertical = 12.dp)
                            ) {
                                Text(if (user) "YOU" else "VEXORA AI", color = VexoraColors.Cyan, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                                Spacer(Modifier.height(5.dp))
                                Text(message.content.replace("\\n", "\n"), color = VexoraColors.TextPrimary, style = MaterialTheme.typography.bodyMedium)
                                imageAttachments[message.id].orEmpty().forEach { attachment ->
                                    Spacer(Modifier.height(9.dp))
                                    if (attachment.mediaKind == "video") {
                                        var videoStatus by remember(attachment.id) { mutableStateOf("Loading video…") }
                                        Column(Modifier.fillMaxWidth().background(VexoraColors.Background, RoundedCornerShape(14.dp)).padding(8.dp)) {
                                            Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                                                AndroidView(
                                                    factory = { ctx ->
                                                        android.widget.VideoView(ctx).apply {
                                                            tag = attachment.signedUrl
                                                            setMediaController(android.widget.MediaController(ctx).also { it.setAnchorView(this) })
                                                            setOnPreparedListener { videoStatus = "" }
                                                            setOnErrorListener { _, _, _ -> videoStatus = "Video load nahi ho saki."; true }
                                                            setVideoURI(Uri.parse(attachment.signedUrl))
                                                        }
                                                    },
                                                    update = { view ->
                                                        if (view.tag != attachment.signedUrl) {
                                                            view.tag = attachment.signedUrl
                                                            videoStatus = "Loading video…"
                                                            view.setVideoURI(Uri.parse(attachment.signedUrl))
                                                        }
                                                    },
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                                if (videoStatus.isNotBlank()) Text(videoStatus, color = VexoraColors.TextSecondary, fontSize = 12.sp)
                                            }
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                                IconButton(onClick = { onSaveImage(attachment) }) { Icon(Icons.Default.Download, "Save video", tint = VexoraColors.Cyan) }
                                                IconButton(onClick = { onShareImage(attachment) }) { Icon(Icons.Default.Share, "Share video", tint = VexoraColors.Cyan) }
                                            }
                                        }
                                    } else if (attachment.mediaKind == "file") {
                                        Card(
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = CardDefaults.cardColors(containerColor = VexoraColors.Background),
                                            shape = RoundedCornerShape(14.dp)
                                        ) {
                                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Default.AttachFile, null, tint = VexoraColors.Cyan, modifier = Modifier.size(26.dp))
                                                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                                    Text(attachment.mimeType.substringAfterLast('/').uppercase() + " file",
                                                        color = VexoraColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                                    Text((attachment.sizeBytes / 1024).coerceAtLeast(1).toString() + " KB",
                                                        color = VexoraColors.TextSecondary, fontSize = 10.sp)
                                                }
                                                IconButton(onClick = { onSaveImage(attachment) }) { Icon(Icons.Default.Download, "Save file", tint = VexoraColors.Cyan) }
                                                IconButton(onClick = { onShareImage(attachment) }) { Icon(Icons.Default.Share, "Share file", tint = VexoraColors.Cyan) }
                                            }
                                        }
                                    } else {
                                        Card(
                                            modifier = Modifier.fillMaxWidth().clickable { expandedImage = attachment },
                                            colors = CardDefaults.cardColors(containerColor = VexoraColors.Background),
                                            shape = RoundedCornerShape(14.dp)
                                        ) {
                                            AsyncImage(model = attachment.signedUrl, contentDescription = "Chat image",
                                                modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp), contentScale = ContentScale.Crop)
                                            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Text((attachment.sizeBytes / 1024).coerceAtLeast(1).toString() + " KB",
                                                    Modifier.weight(1f), color = VexoraColors.TextSecondary, fontSize = 10.sp)
                                                IconButton(onClick = { onSaveImage(attachment) }) { Icon(Icons.Default.Download, "Save image", tint = VexoraColors.Cyan) }
                                                IconButton(onClick = { onShareImage(attachment) }) { Icon(Icons.Default.Share, "Share image", tint = VexoraColors.Cyan) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (busy) item { Text("VEXORA soch raha hai…", Modifier.padding(8.dp), color = VexoraColors.Cyan, fontSize = 12.sp) }
                    if (error != null) item { Text(error, Modifier.padding(8.dp), color = VexoraColors.Error, fontSize = 12.sp) }
                }
            }

            if (liveVoiceActive || liveVoiceStatus.isNotBlank() || liveVoiceTranscript.isNotBlank()) {
                Card(Modifier.fillMaxWidth().padding(top = 6.dp), colors = CardDefaults.cardColors(containerColor = VexoraColors.Surface)) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Text(if (liveVoiceActive) "LIVE VOICE CONNECTED" else "LIVE VOICE", color = VexoraColors.Cyan, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        if (liveVoiceStatus.isNotBlank()) Text(liveVoiceStatus, color = VexoraColors.TextSecondary, fontSize = 12.sp)
                        if (liveVoiceTranscript.isNotBlank()) Text(liveVoiceTranscript, color = VexoraColors.TextPrimary, fontSize = 13.sp)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            if (liveVoiceActive) OutlinedButton(onClick = onStopLiveVoice) { Icon(Icons.Default.Stop, null); Text(" Stop") }
                            else Button(onClick = onStartLiveVoice) { Icon(Icons.Default.Mic, null); Text(" Start live voice") }
                        }
                    }
                }
            }

            if (speechStatus.isNotBlank()) Text(speechStatus, Modifier.fillMaxWidth().padding(top = 4.dp), color = VexoraColors.TextSecondary, fontSize = 10.sp)

            if (messages.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = onLiveMedia) { Icon(Icons.Default.Visibility, null, tint = VexoraColors.Cyan); Spacer(Modifier.width(4.dp)); Text("Vision", color = VexoraColors.Cyan) }
                    TextButton(onClick = onPlugins) { Icon(Icons.Default.Add, null, tint = VexoraColors.Cyan); Spacer(Modifier.width(4.dp)); Text("Tools", color = VexoraColors.Cyan) }
                    Spacer(Modifier.weight(1f))
                    if (recordingActive) Text("● REC", Modifier.align(Alignment.CenterVertically), color = VexoraColors.Error, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                }
            }
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(top = 8.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    IconButton(onClick = { attachmentMenu = true }) { Icon(Icons.Default.Add, "Attach media", tint = VexoraColors.Cyan) }
                    DropdownMenu(expanded = attachmentMenu, onDismissRequest = { attachmentMenu = false }) {
                        DropdownMenuItem(text = { Text("Picture") }, onClick = { attachmentMenu = false; onPickPicture() })
                        DropdownMenuItem(text = { Text("Video") }, onClick = { attachmentMenu = false; onPickVideo() })
                        DropdownMenuItem(text = { Text("Camera") }, onClick = { attachmentMenu = false; onOpenCamera() })
                        DropdownMenuItem(text = { Text("Files") }, onClick = { attachmentMenu = false; onPickFile() })
                    }
                }
                OutlinedTextField(
                    value = input, onValueChange = { input = it }, Modifier.weight(1f),
                    placeholder = { Text("VEXORA ko message bhejein…") },
                    shape = RoundedCornerShape(24.dp), maxLines = 4, enabled = !busy,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submitMessage() })
                )
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = {
                    if (listening) {
                        runCatching { recognizer?.cancel() }
                        listening = false
                        speechStatus = "Dictation rok di."
                    } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        beginDictation()
                    } else microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
                }) {
                    Icon(if (listening) Icons.Default.MicOff else Icons.Default.Mic, if (listening) "Stop dictation" else "Speak to text", tint = if (listening) VexoraColors.Error else VexoraColors.Cyan)
                }
                if (busy) IconButton(onClick = onStopAutomation) { Icon(Icons.Default.Stop, "Stop automation", tint = VexoraColors.Error) }
                IconButton(enabled = input.isNotBlank() && !busy, onClick = ::submitMessage) { Icon(Icons.Default.Send, "Send", tint = VexoraColors.Cyan) }
            }
        }
    }
}
