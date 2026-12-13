package com.vexora.assistant.screens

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
import coil.compose.AsyncImage
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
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
    onShareImage: (com.vexora.assistant.ChatAttachment) -> Unit = {}
) {
    var input by remember { mutableStateOf("") }
    var expandedImage by remember { mutableStateOf<com.vexora.assistant.ChatAttachment?>(null) }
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
                IconButton(onClick = onMenu) {
                    Icon(Icons.Default.Menu, "Open menu", tint = VexoraColors.TextPrimary)
                }
                Image(painter = painterResource(R.drawable.vexora_icon_foreground), contentDescription = "VEXORA AI", modifier = Modifier.size(34.dp))
                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                    Text("VEXORA AI", color = VexoraColors.Cyan, fontWeight = FontWeight.Black, fontSize = 17.sp, letterSpacing = 1.5.sp)
                    Text(email, color = VexoraColors.TextSecondary, fontSize = 10.sp, maxLines = 1)
                }
                Surface(
                    color = (if (online) VexoraColors.Cyan else VexoraColors.Blue).copy(alpha = .12f),
                    shape = CircleShape
                ) {
                    Text(
                        if (online) "ONLINE" else "OFFLINE",
                        Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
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
                                    Text(suggestion, Modifier.fillMaxWidth().padding(14.dp), color = VexoraColors.TextPrimary, fontSize = 12.sp)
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
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = if (user) Arrangement.End else Arrangement.Start) {
                            Column(
                                Modifier.widthIn(max = 560.dp)
                                    .background(
                                        if (user) VexoraColors.UserBubble else VexoraColors.Surface,
                                        RoundedCornerShape(
                                            topStart = 18.dp, topEnd = 18.dp,
                                            bottomStart = if (user) 18.dp else 5.dp,
                                            bottomEnd = if (user) 5.dp else 18.dp
                                        )
                                    )
                                    .padding(horizontal = 15.dp, vertical = 12.dp)
                            ) {
                                Text(if (user) "YOU" else "VEXORA AI", color = VexoraColors.Cyan, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                                Spacer(Modifier.height(5.dp))
                                Text(message.content, color = VexoraColors.TextPrimary, style = MaterialTheme.typography.bodyMedium)

                                imageAttachments[message.id].orEmpty().forEach { attachment ->
                                    Spacer(Modifier.height(9.dp))
                                    Card(
                                        modifier = Modifier.fillMaxWidth().clickable { expandedImage = attachment },
                                        colors = CardDefaults.cardColors(containerColor = VexoraColors.Background),
                                        shape = RoundedCornerShape(14.dp)
                                    ) {
                                        AsyncImage(
                                            model = attachment.signedUrl,
                                            contentDescription = "Chat image",
                                            modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp),
                                            contentScale = ContentScale.Crop
                                        )
                                        Row(
                                            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text((attachment.sizeBytes / 1024).coerceAtLeast(1).toString() + " KB",
                                                Modifier.weight(1f), color = VexoraColors.TextSecondary, fontSize = 10.sp)
                                            IconButton(onClick = { onSaveImage(attachment) }) {
                                                Icon(Icons.Default.Download, "Save image", tint = VexoraColors.Cyan)
                                            }
                                            IconButton(onClick = { onShareImage(attachment) }) {
                                                Icon(Icons.Default.Share, "Share image", tint = VexoraColors.Cyan)
                                            }
                                        }
                                    }
                                }

                            }
                        }
                    }
                    if (busy) item {
                        Text("VEXORA soch raha hai…", Modifier.padding(8.dp), color = VexoraColors.Cyan, fontSize = 12.sp)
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
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(top = 8.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    Modifier.weight(1f),
                    placeholder = { Text("VEXORA ko message bhejein…") },
                    shape = RoundedCornerShape(24.dp),
                    maxLines = 4,
                    enabled = !busy,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submitMessage() })
                )
                Spacer(Modifier.width(6.dp))
                IconButton(onClick = onVoice) { Icon(Icons.Default.Mic, "Voice mode", tint = VexoraColors.Cyan) }
                if (busy) IconButton(onClick = onStopAutomation) { Icon(Icons.Default.Stop, "Stop automation", tint = VexoraColors.Error) }
                IconButton(enabled = input.isNotBlank() && !busy, onClick = ::submitMessage) {
                    Icon(Icons.Default.Send, "Send", tint = VexoraColors.Cyan)
                }
            }
        }
    }
}
