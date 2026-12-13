package com.vexora.assistant.screens

import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.viewinterop.AndroidView
import android.widget.VideoView
import android.widget.MediaController
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VideoCall
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.AccountCircle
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
import com.vexora.assistant.ChatSummary
import com.vexora.assistant.core.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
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
    aiDepartment: String = "chat",
    aiProvider: String = "auto",
    onAISelection: (String, String) -> Unit = { _, _ -> },
    onMedia: () -> Unit = {},
    onNetworkModeToggle: () -> Unit = {},
    generatedMediaPath: String? = null,
    generatedMediaName: String? = null,
    generatedMediaMime: String? = null,
    recentChats: List<ChatSummary> = emptyList(),
    onOpenChat: (String) -> Unit = {},
    onSettings: () -> Unit = {},
    onAttachmentSelected: (Uri, String, String, String) -> Unit = { _, _, _, _ -> },
    onLoadAttachment: suspend (String) -> ByteArray? = { null },
    attachmentStatus: String? = null
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var mediaStatus by remember { mutableStateOf<String?>(null) }
    var audioPlayer by remember(generatedMediaPath) { mutableStateOf<MediaPlayer?>(null) }
    var audioPlaying by remember(generatedMediaPath) { mutableStateOf(false) }
    val generatedBitmap = remember(generatedMediaPath) {
        generatedMediaPath?.let { BitmapFactory.decodeFile(it)?.asImageBitmap() }
    }
    DisposableEffect(generatedMediaPath) {
        onDispose { runCatching { audioPlayer?.release() }; audioPlayer = null; audioPlaying = false }
    }
    var input by remember { mutableStateOf("") }
    var providerMenuExpanded by remember { mutableStateOf(false) }
    var attachmentSheetOpen by remember { mutableStateOf(false) }
    var selectedAttachment by remember { mutableStateOf<Triple<Uri, String, String>?>(null) }
    var attachmentBitmap by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var attachmentSearch by remember { mutableStateOf("") }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            } ?: "Attachment"
            val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
            selectedAttachment = Triple(uri, name, mime)
        }
    }
    val galleryPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            } ?: "Photo"
            selectedAttachment = Triple(uri, name, context.contentResolver.getType(uri) ?: "image/*")
        }
    }
    var pendingCameraCapture by remember { mutableStateOf<Pair<Uri, File>?>(null) }
    val cameraPicker = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val capture = pendingCameraCapture
        if (success && capture != null) selectedAttachment = Triple(capture.first, capture.second.name, "image/jpeg")
        else capture?.second?.delete()
        pendingCameraCapture = null
    }
    fun launchCameraCapture() {
        val cameraDir = File(context.cacheDir, "chat-camera").apply { mkdirs() }
        val file = File(cameraDir, "vexora-chat-camera-${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        pendingCameraCapture = uri to file
        cameraPicker.launch(uri)
    }
    LaunchedEffect(selectedAttachment) {
        val attachment = selectedAttachment
        attachmentBitmap = if (attachment?.third?.startsWith("image/") == true) {
            withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(attachment.first)?.use { BitmapFactory.decodeStream(it)?.asImageBitmap() } }.getOrNull()
            }
        } else null
    }
    val providerOptions = if (aiDepartment == "coding") listOf("auto" to "Automatic", "google" to "Gemini", "openai" to "OpenAI", "deepseek" to "DeepSeek", "openrouter" to "OpenRouter") else listOf("auto" to "Automatic", "google" to "Gemini", "openai" to "OpenAI", "groq" to "Groq", "sambanova" to "SambaNova (credits)", "openrouter" to "OpenRouter", "cloudflare" to "Cloudflare (daily quota)", "cohere" to "Cohere", "deepseek" to "DeepSeek")
    val messageListState = rememberLazyListState()
    val offline = connectivityMode == "OFFLINE" || connectivityMode == "OFFLINE_FALLBACK"
    val online = !offline
    val composerBusy = busy || attachmentStatus != null
    val connectionLabel = if (offline) "OFFLINE" else "ONLINE"
    val suggestions = listOf("Aaj ka plan banao", "Mujhe kuch samjhao", "Message likh do", "Ideas explore karo")
    fun submitMessage() {
        val clean = input.trim()
        if (clean.isNotEmpty() && !composerBusy) {
            input = ""
            onSend(clean)
        }
    }
    LaunchedEffect(messages.size, messages.lastOrNull()?.content, busy, error) {
        val lastVisible = messageListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        val total = messageListState.layoutInfo.totalItemsCount
        val nearBottom = total == 0 || lastVisible >= total - 2
        if (messages.isNotEmpty() && nearBottom) messageListState.animateScrollToItem(messages.size - 1)
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = VexoraColors.Surface,
                modifier = Modifier.widthIn(min = 280.dp, max = 340.dp)
            ) {
                Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(painter = painterResource(R.drawable.vexora_icon_foreground), contentDescription = "VEXORA AI", modifier = Modifier.size(42.dp))
                        Column(Modifier.padding(start = 12.dp)) {
                            Text("VEXORA AI", color = VexoraColors.Cyan, fontWeight = FontWeight.Black, fontSize = 17.sp)
                            Text(email, color = VexoraColors.TextSecondary, fontSize = 10.sp, maxLines = 1)
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    NavigationDrawerItem(
                        label = { Text("+ New chat") }, selected = false,
                        onClick = { scope.launch { drawerState.close() }; selectedAttachment = null; input = ""; onNewChat() }
                    )
                    OutlinedTextField(
                        value = attachmentSearch,
                        onValueChange = { attachmentSearch = it },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        singleLine = true,
                        placeholder = { Text("Search chats") },
                        leadingIcon = { Icon(Icons.Default.Search, null) }
                    )
                    Text("RECENT CHATS", Modifier.padding(top = 8.dp, bottom = 6.dp), color = VexoraColors.TextSecondary, fontSize = 10.sp, letterSpacing = 1.4.sp)
                    Column(Modifier.weight(1f).fillMaxWidth()) {
                        recentChats.filter { it.title.contains(attachmentSearch, ignoreCase = true) }.take(30).forEach { chat ->
                            NavigationDrawerItem(
                                label = { Text(chat.title, maxLines = 1) },
                                selected = false,
                                onClick = { scope.launch { drawerState.close() }; onOpenChat(chat.id) },
                                icon = { Icon(Icons.Default.ChatBubbleOutline, null) }
                            )
                        }
                    }
                    HorizontalDivider(color = VexoraColors.Outline)
                    NavigationDrawerItem(label = { Text("AI Chat") }, selected = aiDepartment == "chat", onClick = { scope.launch { drawerState.close() }; onAISelection("chat", aiProvider) }, icon = { Icon(Icons.Default.Chat, null) })
                    NavigationDrawerItem(label = { Text("Coding") }, selected = aiDepartment == "coding", onClick = { scope.launch { drawerState.close() }; onAISelection("coding", aiProvider) }, icon = { Icon(Icons.Default.Code, null) })
                    NavigationDrawerItem(label = { Text("Media & Downloads") }, selected = false, onClick = { scope.launch { drawerState.close() }; onMedia() }, icon = { Icon(Icons.Default.Image, null) })
                    NavigationDrawerItem(label = { Text("Plugins Hub") }, selected = false, onClick = { scope.launch { drawerState.close() }; onPlugins() }, icon = { Icon(Icons.Default.Extension, null) })
                    NavigationDrawerItem(label = { Text("Memory") }, selected = false, onClick = { scope.launch { drawerState.close() }; onMemory() }, icon = { Icon(Icons.Default.Bookmark, null) })
                    Spacer(Modifier.height(8.dp))
                    NavigationDrawerItem(label = { Text("VEXORA Account · Settings") }, selected = false, onClick = { scope.launch { drawerState.close() }; onSettings() }, icon = { Icon(Icons.Default.AccountCircle, null) })
                }
            }
        }
    ) {
    BoxWithConstraints(Modifier.fillMaxSize().background(VexoraColors.Background)) {
        Column(
            Modifier.widthIn(max = minOf(maxWidth, 920.dp)).fillMaxSize()
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                .padding(horizontal = 16.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { onMenu(); scope.launch { drawerState.open() } }) {
                    Icon(Icons.Default.Menu, "Open menu", tint = VexoraColors.TextPrimary)
                }
                Image(painter = painterResource(R.drawable.vexora_icon_foreground), contentDescription = "VEXORA AI", modifier = Modifier.size(34.dp))
                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                    Text("VEXORA AI", color = VexoraColors.Cyan, fontWeight = FontWeight.Black, fontSize = 17.sp, letterSpacing = 1.5.sp)
                    Text(email, color = VexoraColors.TextSecondary, fontSize = 10.sp, maxLines = 1)
                }
                Surface(
                    modifier = Modifier.clickable(onClick = onNetworkModeToggle),
                    color = (if (online) VexoraColors.Cyan else VexoraColors.Blue).copy(alpha = .12f),
                    shape = CircleShape
                ) {
                    Text(
                        if (offline) "OFFLINE · TAP ONLINE" else "$connectionLabel · TAP OFFLINE",
                        Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        color = if (online) VexoraColors.Cyan else VexoraColors.Blue,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(onClick = onMemory) {
                    Icon(Icons.Default.Bookmark, "Open memory", tint = VexoraColors.Cyan)
                }
                IconButton(onClick = { input = ""; onNewChat() }) {
                    Icon(Icons.Default.Add, "New chat", tint = VexoraColors.Cyan)
                }
            }
            HorizontalDivider(color = VexoraColors.Outline)
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = aiDepartment == "chat", onClick = { onAISelection("chat", if (aiDepartment == "chat") aiProvider else "auto") }, label = { Text("AI Chat") })
                FilterChip(selected = aiDepartment == "coding", onClick = { onAISelection("coding", if (aiDepartment == "coding") aiProvider else "auto") }, label = { Text("Coding") })
                Box {
                    TextButton(onClick = { providerMenuExpanded = true }) { Text(providerOptions.firstOrNull { it.first == aiProvider }?.second ?: "Automatic", color = VexoraColors.Cyan) }
                    DropdownMenu(expanded = providerMenuExpanded, onDismissRequest = { providerMenuExpanded = false }) {
                        providerOptions.forEach { (id, label) -> DropdownMenuItem(text = { Text(label) }, onClick = { providerMenuExpanded = false; onAISelection(aiDepartment, id) }) }
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onMedia) { Text("Media & Downloads", color = VexoraColors.Cyan, fontSize = 10.sp) }
            }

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
                    if (recordingActive) {
                        Spacer(Modifier.height(10.dp))
                        Text("● RECORDING ACTIVE", color = VexoraColors.Error, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(24.dp))
                    suggestions.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            pair.forEach { suggestion ->
                                Card(
                                    Modifier.weight(1f).padding(vertical = 5.dp).clickable { input = suggestion },
                                    colors = CardDefaults.cardColors(containerColor = VexoraColors.Surface),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, VexoraColors.Outline),
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(suggestion, Modifier.weight(1f).clickable { input = suggestion }.padding(vertical = 8.dp), color = VexoraColors.TextPrimary, fontSize = 12.sp)
                                        TextButton(onClick = { clipboard.setText(AnnotatedString(suggestion)) }) {
                                            Text("Copy", color = VexoraColors.Cyan, fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip(onClick = onVoice, label = { Text("Live Voice") }, leadingIcon = { Icon(Icons.Default.Mic, null) })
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
                        val attachmentPath = remember(message.id) { message.content.substringAfter("private object: ", "").substringBefore(" | mime:").substringBefore("]").trim().takeIf { it.isNotBlank() } }
                        val attachmentMime = remember(message.id) { message.content.substringAfter("mime: ", "").substringBefore("]").trim().takeIf { it.isNotBlank() } }
                        val attachmentName = remember(message.id) { message.content.substringAfter("[Attachment: ", "").substringBefore("]").substringBefore("|").trim().takeIf { it.isNotBlank() } }
                        var savedAttachmentBytes by remember(message.id) { mutableStateOf<ByteArray?>(null) }
                        var savedAttachmentImage by remember(message.id) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
                        LaunchedEffect(attachmentPath) {
                            if (attachmentPath != null && attachmentMime?.startsWith("image/") == true) {
                                val bytes = runCatching { onLoadAttachment(attachmentPath) }.getOrNull()
                                savedAttachmentBytes = bytes
                                savedAttachmentImage = bytes?.let { imageBytes -> withContext(Dispatchers.IO) { BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)?.asImageBitmap() } }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = if (user) Arrangement.End else Arrangement.Start) {
                            Column(
                                Modifier.widthIn(max = 560.dp)
                                    .then(if (user) Modifier.background(VexoraColors.UserBubble.copy(alpha = .55f), RoundedCornerShape(18.dp)) else Modifier)
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(if (user) "YOU" else "VEXORA AI", color = VexoraColors.Cyan, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                                Spacer(Modifier.height(5.dp))
                                if (savedAttachmentImage != null) {
                                    Image(bitmap = savedAttachmentImage!!, contentDescription = attachmentName ?: "Chat image", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp))
                                    TextButton(onClick = {
                                        scope.launch {
                                            val bytes = savedAttachmentBytes ?: return@launch
                                            mediaStatus = runCatching {
                                                val file = File(context.cacheDir, "vexora-attachment-${message.id}.tmp")
                                                withContext(Dispatchers.IO) { file.writeBytes(bytes) }
                                                withContext(Dispatchers.IO) { saveGeneratedMediaToDownloads(context, file.absolutePath, attachmentName ?: "vexora-image", attachmentMime ?: "image/jpeg") }
                                                "Attachment saved to Downloads/VEXORA AI"
                                            }.getOrElse { "Save failed: ${it.message}" }
                                        }
                                    }, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)) { Text("Save image", color = VexoraColors.Cyan, fontSize = 10.sp) }
                                }
                                if (attachmentName != null && savedAttachmentImage == null) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.AttachFile, null, tint = VexoraColors.Cyan, modifier = Modifier.size(16.dp))
                                        Text(attachmentName, color = VexoraColors.TextSecondary, fontSize = 11.sp)
                                    }
                                }
                                SelectionContainer {
                                    Text(
                                        message.content.substringBefore("\n\n[Attachment:"),
                                        color = VexoraColors.TextPrimary,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontFamily = if (message.content.contains("```")) FontFamily.Monospace else FontFamily.Default,
                                        modifier = if (message.content.contains("```")) Modifier.background(VexoraColors.Surface, RoundedCornerShape(10.dp)).padding(10.dp) else Modifier
                                    )
                                }
                                if (!user) {
                                    TextButton(
                                        onClick = { clipboard.setText(AnnotatedString(message.content)) },
                                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)
                                    ) { Text("Copy response", color = VexoraColors.Cyan, fontSize = 10.sp) }
                                }
                            }
                        }
                    }
                                if (!generatedMediaPath.isNullOrBlank()) item {
                                    Card(
                                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp),
                                        colors = CardDefaults.cardColors(containerColor = VexoraColors.Surface)
                                    ) {
                                        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text("LATEST GENERATED MEDIA", color = VexoraColors.Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                            Text(generatedMediaName ?: "VEXORA media", color = VexoraColors.TextPrimary, fontSize = 12.sp)
                                            when {
                                                generatedMediaMime?.startsWith("video/") == true -> key(generatedMediaPath) {
                                                    AndroidView(
                                                        factory = { viewContext ->
                                                            val player = VideoView(viewContext)
                                                            val controller = MediaController(viewContext)
                                                            controller.setAnchorView(player)
                                                            player.setMediaController(controller)
                                                            player.setVideoPath(generatedMediaPath)
                                                            player.setOnPreparedListener { prepared ->
                                                                prepared.isLooping = false
                                                                player.start()
                                                            }
                                                            player
                                                        },
                                                        modifier = Modifier.fillMaxWidth().height(190.dp)
                                                    )
                                                }
                                                generatedMediaMime?.startsWith("image/") == true -> {
                                                    if (generatedBitmap != null) {
                                                        Image(
                                                            bitmap = generatedBitmap,
                                                            contentDescription = generatedMediaName ?: "Generated VEXORA image",
                                                            contentScale = ContentScale.Fit,
                                                            modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp)
                                                        )
                                                    } else Text("Image preview unavailable. File can still be downloaded.", color = VexoraColors.TextSecondary, fontSize = 11.sp)
                                                }
                                                generatedMediaMime?.startsWith("audio/") == true -> {
                                                    Button(
                                                        onClick = {
                                                            runCatching {
                                                                val current = audioPlayer
                                                                if (current != null) {
                                                                    if (audioPlaying) { current.pause(); audioPlaying = false }
                                                                    else { current.start(); audioPlaying = true }
                                                                } else {
                                                                    val player = MediaPlayer()
                                                                    audioPlayer = player
                                                                    player.setOnCompletionListener { completed ->
                                                                        audioPlaying = false
                                                                        runCatching { completed.seekTo(0) }
                                                                    }
                                                                    player.setOnErrorListener { failed, _, _ ->
                                                                        audioPlaying = false
                                                                        audioPlayer = null
                                                                        failed.release()
                                                                        true
                                                                    }
                                                                    player.setDataSource(generatedMediaPath)
                                                                    player.setOnPreparedListener { ready ->
                                                                        ready.start()
                                                                        audioPlaying = true
                                                                    }
                                                                    player.prepareAsync()
                                                                    mediaStatus = "Voice audio loading…"
                                                                }
                                                            }.onFailure { mediaStatus = "Audio playback failed: ${it.message}" }
                                                        },
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) { Text(if (audioPlaying) "Pause generated voice" else "Play generated voice") }
                                                }
                                                else -> Text("Media preview is not supported for this file type.", color = VexoraColors.TextSecondary, fontSize = 11.sp)
                                            }
                                            Button(
                                                onClick = {
                                                    scope.launch {
                                                        mediaStatus = "Saving to Downloads…"
                                                        mediaStatus = runCatching {
                                                            val uri = withContext(Dispatchers.IO) {
                                                                saveGeneratedMediaToDownloads(
                                                                    context, generatedMediaPath,
                                                                    generatedMediaName ?: "vexora-media",
                                                                    generatedMediaMime ?: "application/octet-stream"
                                                                )
                                                            }
                                                            "Saved to Downloads/VEXORA AI"
                                                        }.getOrElse { "Download failed: ${it.message ?: "storage unavailable"}" }
                                                    }
                                                },
                                                modifier = Modifier.fillMaxWidth()
                                            ) { Text("Download to phone") }

                                        }
                                    }
                                }
                    if (error != null) item {
                        Text(error, Modifier.padding(8.dp), color = VexoraColors.Error, fontSize = 12.sp)
                    }
                }
            }

            if (messages.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = onLiveMedia) { Icon(Icons.Default.Visibility, null, tint = VexoraColors.Cyan); Spacer(Modifier.width(4.dp)); Text("Vision", color = VexoraColors.Cyan) }
                    TextButton(onClick = onPlugins) { Icon(Icons.Default.Add, null, tint = VexoraColors.Cyan); Spacer(Modifier.width(4.dp)); Text("Tools", color = VexoraColors.Cyan) }
                    Spacer(Modifier.weight(1f))
                    if (recordingActive) Text("● REC", Modifier.align(Alignment.CenterVertically), color = VexoraColors.Error, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                }
            }
            if (selectedAttachment != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    color = VexoraColors.Surface,
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (attachmentBitmap != null) {
                            Image(bitmap = attachmentBitmap!!, contentDescription = "Attachment preview", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp))
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (selectedAttachment!!.third.startsWith("image/")) Icons.Default.Image else Icons.Default.AttachFile, null, tint = VexoraColors.Cyan)
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(selectedAttachment!!.second, color = VexoraColors.TextPrimary, maxLines = 1)
                            Text(selectedAttachment!!.third, color = VexoraColors.TextSecondary, fontSize = 10.sp)
                        }
                        IconButton(onClick = { selectedAttachment = null }) { Icon(Icons.Default.Close, "Remove attachment") }
                        }
                    }
                }
            }
            mediaStatus?.let { Text(it, Modifier.fillMaxWidth().padding(top = 4.dp), color = VexoraColors.TextSecondary, fontSize = 10.sp) }
            attachmentStatus?.let { Text(it, Modifier.fillMaxWidth().padding(top = 3.dp), color = VexoraColors.Cyan, fontSize = 10.sp) }
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(top = 8.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(color = VexoraColors.Surface, shape = CircleShape) {
                    IconButton(onClick = { attachmentSheetOpen = true }) { Icon(Icons.Default.Add, "Attach", tint = VexoraColors.Cyan) }
                }
                Spacer(Modifier.width(6.dp))
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    Modifier.weight(1f),
                    placeholder = { Text("Message VEXORA…") },
                    shape = RoundedCornerShape(24.dp),
                    maxLines = 4,
                    enabled = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = {
                        val attachment = selectedAttachment
                        if (attachment != null) {
                            onAttachmentSelected(attachment.first, attachment.second, attachment.third, input.trim())
                            input = ""
                            selectedAttachment = null
                        } else submitMessage()
                    })
                )
                IconButton(onClick = onVoice) { Icon(Icons.Default.Mic, "Voice mode", tint = VexoraColors.Cyan) }
                IconButton(onClick = onLiveMedia) { Icon(Icons.Default.VideoCall, "Live Call / Video", tint = VexoraColors.Cyan) }
                if (busy) IconButton(onClick = onStopAutomation) { Icon(Icons.Default.Stop, "Stop generation", tint = VexoraColors.Error) }
                IconButton(enabled = (input.isNotBlank() || selectedAttachment != null) && !composerBusy, onClick = {
                    val attachment = selectedAttachment
                    if (attachment != null) {
                        onAttachmentSelected(attachment.first, attachment.second, attachment.third, input.trim())
                        input = ""
                        selectedAttachment = null
                    } else submitMessage()
                }) { Icon(Icons.Default.Send, "Send", tint = VexoraColors.Cyan) }
            }
            if (attachmentSheetOpen) {
                ModalBottomSheet(
                    onDismissRequest = { attachmentSheetOpen = false },
                    containerColor = VexoraColors.Surface
                ) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 28.dp)) {
                        Text("Add to chat", color = VexoraColors.TextPrimary, style = MaterialTheme.typography.titleMedium)
                        NavigationDrawerItem(
                            label = { Text("Camera") }, selected = false,
                            onClick = { attachmentSheetOpen = false; launchCameraCapture() },
                            icon = { Icon(Icons.Default.CameraAlt, null) }
                        )
                        NavigationDrawerItem(
                            label = { Text("Photos / Gallery") }, selected = false,
                            onClick = { attachmentSheetOpen = false; galleryPicker.launch("image/*") },
                            icon = { Icon(Icons.Default.Image, null) }
                        )
                        NavigationDrawerItem(
                            label = { Text("Files") }, selected = false,
                            onClick = { attachmentSheetOpen = false; filePicker.launch(arrayOf("*/*")) },
                            icon = { Icon(Icons.Default.AttachFile, null) }
                        )
                    }
                }
            }
        }
    }
}
}
