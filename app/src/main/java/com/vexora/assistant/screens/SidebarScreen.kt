package com.vexora.assistant.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexora.assistant.ChatSummary
import com.vexora.assistant.core.theme.*

@Composable
fun SidebarScreen(
    chats:List<ChatSummary>,
    onBack:()->Unit,
    onPlugins:()->Unit,
    onMemory:()->Unit,
    onSettings:()->Unit,
    onNewChat:()->Unit,
    onOpenChat:(String)->Unit,
    onRenameChat:(String,String)->Unit,
    onDeleteChat:(String)->Unit
) {
    var query by remember { mutableStateOf("") }
    var menuChat by remember { mutableStateOf<ChatSummary?>(null) }
    var renameChat by remember { mutableStateOf<ChatSummary?>(null) }
    var renameText by remember { mutableStateOf("") }
    BoxWithConstraints(Modifier.fillMaxSize().background(VexoraColors.Background)) {
        LazyColumn(
            Modifier.widthIn(max = minOf(maxWidth, 760.dp)).fillMaxSize().align(Alignment.TopCenter)
                .padding(horizontal = VexoraSpacing.ScreenHorizontal),
            contentPadding = PaddingValues(bottom = 14.dp)
        ) {
            item { ScreenHeader("VEXORA", "Your personal workspace", onBack) }
            item {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Search chats") },
                    leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true
                )
            }
            item { Spacer(Modifier.height(8.dp)) }
            item { TextButton(onClick = onNewChat) { Text("＋  New chat", color = VexoraColors.Cyan) } }
            item {
                Text(
                    "RECENT CHATS",
                    Modifier.padding(top = 12.dp, bottom = 8.dp),
                    color = VexoraColors.TextSecondary,
                    fontSize = 10.sp,
                    letterSpacing = 1.5.sp
                )
            }
            items(chats.filter { it.title.contains(query, true) }, key = { it.id }) { chat ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onOpenChat(chat.id) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.ChatBubbleOutline, null, tint = VexoraColors.TextSecondary)
                    Text(chat.title, Modifier.weight(1f).padding(start = 10.dp), color = VexoraColors.TextPrimary, maxLines = 1)
                    Box {
                        IconButton(onClick = { menuChat = chat }) {
                            Icon(Icons.Default.MoreVert, "Chat options", tint = VexoraColors.TextSecondary)
                        }
                        DropdownMenu(expanded = menuChat?.id == chat.id, onDismissRequest = { menuChat = null }) {
                            DropdownMenuItem(text = { Text("Rename") }, onClick = { renameChat = chat; renameText = chat.title; menuChat = null })
                            DropdownMenuItem(text = { Text("Delete") }, onClick = { onDeleteChat(chat.id); menuChat = null })
                        }
                    }
                }
            }
            item { HorizontalDivider(Modifier.padding(vertical = 12.dp), color = VexoraColors.Outline) }
            item { TextButton(onClick = onPlugins) { Text("◇  Plugins Hub", color = VexoraColors.TextPrimary) } }
            item { TextButton(onClick = onMemory) { Text("◷  Memory", color = VexoraColors.TextPrimary) } }
            item {
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AccountCircle, null, tint = VexoraColors.Cyan, modifier = Modifier.size(34.dp))
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text("VEXORA Account", color = VexoraColors.TextPrimary)
                            Text("Supabase signed-in user", color = VexoraColors.TextSecondary, fontSize = 11.sp)
                        }
                        IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, null, tint = VexoraColors.TextSecondary) }
                    }
                }
            }
        }
    }
    if(renameChat!=null) AlertDialog(
        onDismissRequest={renameChat=null},
        title={Text("Rename chat")},
        text={OutlinedTextField(renameText,{renameText=it},label={Text("Chat name")},singleLine=true)},
        confirmButton={TextButton(onClick={renameChat?.let{onRenameChat(it.id,renameText)};renameChat=null}){Text("Save")}},
        dismissButton={TextButton(onClick={renameChat=null}){Text("Cancel")}}
    )
}
