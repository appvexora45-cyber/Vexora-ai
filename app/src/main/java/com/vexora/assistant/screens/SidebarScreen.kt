package com.vexora.assistant.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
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
    ScreenFrame {
        Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("‹", Modifier.clickable { onBack() }.padding(end = 12.dp), color = VexoraColors.Cyan, fontSize = 34.sp)
            Image(painterResource(R.drawable.vexora_icon_foreground), contentDescription = "VEXORA AI", modifier = Modifier.size(42.dp))
            Column(Modifier.padding(start = 10.dp)) {
                Text("VEXORA AI", color = VexoraColors.TextPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                Text("Your personal workspace", color = VexoraColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
            }
        }
        OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),placeholder={Text("Search chats")},leadingIcon={Icon(Icons.Default.Search,null)},singleLine=true)
        Spacer(Modifier.height(8.dp))
        TextButton(onClick=onNewChat){Text("＋  New chat",color=VexoraColors.Cyan)}
        Text("RECENT CHATS",Modifier.padding(top=12.dp,bottom=8.dp),color=VexoraColors.TextSecondary,fontSize=10.sp,letterSpacing=1.5.sp)
        chats.filter{it.title.contains(query,true)}.forEach { chat ->
            Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable{onOpenChat(chat.id)},verticalAlignment=Alignment.CenterVertically) {
                Icon(Icons.Default.ChatBubbleOutline,null,tint=VexoraColors.TextSecondary)
                Text(chat.title,Modifier.weight(1f).padding(start=10.dp),color=VexoraColors.TextPrimary,maxLines=1)
                Box {
                    IconButton(onClick={menuChat=chat}){Icon(Icons.Default.MoreVert,"Chat options",tint=VexoraColors.TextSecondary)}
                    DropdownMenu(expanded=menuChat?.id==chat.id,onDismissRequest={menuChat=null}) {
                        DropdownMenuItem(text={Text("Rename")},onClick={renameChat=chat;renameText=chat.title;menuChat=null})
                        DropdownMenuItem(text={Text("Delete")},onClick={onDeleteChat(chat.id);menuChat=null})
                    }
                }
            }
        }
        HorizontalDivider(Modifier.padding(vertical=12.dp),color=VexoraColors.Outline)
        TextButton(onClick=onPlugins){Text("◇  Plugins Hub",color=VexoraColors.TextPrimary)}
        TextButton(onClick=onMemory){Text("◷  Memory",color=VexoraColors.TextPrimary)}
        Spacer(Modifier.height(24.dp))
        SectionCard {
            Row(verticalAlignment=Alignment.CenterVertically){Icon(Icons.Default.AccountCircle,null,tint=VexoraColors.Cyan,modifier=Modifier.size(34.dp));Column(Modifier.weight(1f).padding(start=10.dp)){Text("VEXORA Account",color=VexoraColors.TextPrimary);Text("Supabase signed-in user",color=VexoraColors.TextSecondary,fontSize=11.sp)};IconButton(onClick=onSettings){Icon(Icons.Default.Settings,null,tint=VexoraColors.TextSecondary)}}
        }
        Spacer(Modifier.height(14.dp))
    }
    if(renameChat!=null) AlertDialog(
        onDismissRequest={renameChat=null},
        title={Text("Rename chat")},
        text={OutlinedTextField(renameText,{renameText=it},label={Text("Chat name")},singleLine=true)},
        confirmButton={TextButton(onClick={renameChat?.let{onRenameChat(it.id,renameText)};renameChat=null}){Text("Save")}},
        dismissButton={TextButton(onClick={renameChat=null}){Text("Cancel")}}
    )
}
