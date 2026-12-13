package com.vexora.assistant.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexora.assistant.R
import com.vexora.assistant.ChatSummary
import com.vexora.assistant.core.theme.*

@Composable
fun SidebarScreen(
    chats: List<ChatSummary>,
    onBack: () -> Unit,
    onPlugins: () -> Unit,
    onMemory: () -> Unit,
    onSettings: () -> Unit,
    onNewChat: () -> Unit,
    onOpenChat: (String) -> Unit,
    onRenameChat: (String, String) -> Unit,
    onDeleteChat: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var menuChat by remember { mutableStateOf<ChatSummary?>(null) }
    var renameChat by remember { mutableStateOf<ChatSummary?>(null) }
    var renameText by remember { mutableStateOf("") }
    ScreenFrame {
        Row(
            Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Back to chat", tint = VexoraColors.Cyan) }
            Image(painterResource(R.drawable.vexora_icon_foreground), contentDescription = "VEXORA AI", modifier = Modifier.size(44.dp))
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text("VEXORA AI", color = VexoraColors.Cyan, fontWeight = FontWeight.Black, fontSize = 18.sp, letterSpacing = 1.2.sp)
                Text("Your personal workspace", color = VexoraColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
            }
        }

        Button(
            onClick = onNewChat,
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = VexoraColors.Cyan, contentColor = VexoraColors.Background)
        ) {
            Icon(Icons.Default.Add, null)
            Spacer(Modifier.width(8.dp))
            Text("New chat", fontWeight = FontWeight.Bold)
        }

        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Search chats") },
            leadingIcon = { Icon(Icons.Default.Search, null, tint = VexoraColors.TextSecondary) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp)
        )

        Text("RECENT CHATS", Modifier.padding(top = 20.dp, bottom = 8.dp), color = VexoraColors.TextSecondary, fontSize = 10.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Bold)
        if (chats.none { it.title.contains(query, true) }) {
            Text(if (query.isBlank()) "Abhi koi chat nahi hai." else "Koi matching chat nahi mili.",
                Modifier.padding(vertical = 14.dp), color = VexoraColors.TextSecondary, fontSize = 12.sp)
        }
        chats.filter { it.title.contains(query, true) }.forEach { chat ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { onOpenChat(chat.id) }.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.ChatBubbleOutline, null, tint = VexoraColors.Cyan, modifier = Modifier.size(20.dp))
                Text(chat.title, Modifier.weight(1f).padding(start = 12.dp), color = VexoraColors.TextPrimary, maxLines = 1, fontSize = 13.sp)
                Box {
                    IconButton(onClick = { menuChat = chat }) { Icon(Icons.Default.MoreVert, "Chat options", tint = VexoraColors.TextSecondary) }
                    DropdownMenu(expanded = menuChat?.id == chat.id, onDismissRequest = { menuChat = null }) {
                        DropdownMenuItem(text = { Text("Rename") }, onClick = { renameChat = chat; renameText = chat.title; menuChat = null })
                        DropdownMenuItem(text = { Text("Delete") }, onClick = { onDeleteChat(chat.id); menuChat = null })
                    }
                }
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 16.dp), color = VexoraColors.Outline)
        Text("WORKSPACE", Modifier.padding(bottom = 8.dp), color = VexoraColors.TextSecondary, fontSize = 10.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Bold)
        SectionCard {
            Row(Modifier.fillMaxWidth().clickable(onClick = onPlugins).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Extension, null, tint = VexoraColors.Cyan)
                Text("Plugins & tools", Modifier.weight(1f).padding(start = 12.dp), color = VexoraColors.TextPrimary)
                Icon(Icons.Default.ChevronRight, null, tint = VexoraColors.TextSecondary)
            }
            HorizontalDivider(color = VexoraColors.Outline)
            Row(Modifier.fillMaxWidth().clickable(onClick = onMemory).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.BookmarkBorder, null, tint = VexoraColors.Cyan)
                Text("Memory", Modifier.weight(1f).padding(start = 12.dp), color = VexoraColors.TextPrimary)
                Icon(Icons.Default.ChevronRight, null, tint = VexoraColors.TextSecondary)
            }
        }

        Spacer(Modifier.height(18.dp))
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AccountCircle, null, tint = VexoraColors.Cyan, modifier = Modifier.size(34.dp))
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text("VEXORA Account", color = VexoraColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                    Text("Signed-in workspace", color = VexoraColors.TextSecondary, fontSize = 11.sp)
                }
                IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Settings", tint = VexoraColors.TextSecondary) }
            }
        }
        Spacer(Modifier.height(18.dp))
    }
    if (renameChat != null) AlertDialog(
        onDismissRequest = { renameChat = null },
        title = { Text("Rename chat") },
        text = { OutlinedTextField(renameText, { renameText = it }, label = { Text("Chat name") }, singleLine = true) },
        confirmButton = { TextButton(onClick = { renameChat?.let { onRenameChat(it.id, renameText) }; renameChat = null }) { Text("Save") } },
        dismissButton = { TextButton(onClick = { renameChat = null }) { Text("Cancel") } }
    )
}
