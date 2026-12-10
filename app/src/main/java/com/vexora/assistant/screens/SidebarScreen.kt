package com.vexora.assistant.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexora.assistant.core.theme.*

@Composable
fun SidebarScreen(onBack:()->Unit,onPlugins:()->Unit,onMemory:()->Unit,onSettings:()->Unit,onNewChat:()->Unit) {
    ScreenFrame {
        ScreenHeader("VEXORA","Your personal workspace",onBack)
        OutlinedTextField("",{},Modifier.fillMaxWidth(),placeholder={Text("Search chats")},leadingIcon={Icon(Icons.Default.Search,null)})
        Spacer(Modifier.height(10.dp))
        NavigationRow("＋","New chat",onNewChat)
        Text("RECENT",Modifier.padding(top=22.dp,bottom=8.dp),color=VexoraColors.TextSecondary,fontSize=10.sp,letterSpacing=1.5.sp)
        listOf("Welcome to VEXORA","Project planning","Ideas and notes","Daily assistant").forEach { NavigationRow("◦",it,onNewChat) }
        Spacer(Modifier.height(16.dp))
        HorizontalDivider(color=VexoraColors.Outline)
        NavigationRow("◇","Plugins Hub",onPlugins)
        NavigationRow("◷","Memory",onMemory)
        Spacer(Modifier.weight(1f))
        SectionCard {
            Row(verticalAlignment=Alignment.CenterVertically){Icon(Icons.Default.AccountCircle,null,tint=VexoraColors.Cyan,modifier=Modifier.size(36.dp));Column(Modifier.weight(1f).padding(start=10.dp)){Text("VEXORA User",color=VexoraColors.TextPrimary);Text("Demo profile",color=VexoraColors.TextSecondary,fontSize=11.sp)};IconButton(onClick=onSettings){Icon(Icons.Default.Settings,null,tint=VexoraColors.TextSecondary)}}
        }
        Spacer(Modifier.height(14.dp))
    }
}
@Composable private fun NavigationRow(icon:String,title:String,onClick:()->Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=50.dp).clickable(onClick=onClick).padding(horizontal=10.dp),verticalAlignment=Alignment.CenterVertically){Text(icon,color=VexoraColors.Cyan,fontSize=20.sp,modifier=Modifier.width(38.dp));Text(title,color=VexoraColors.TextPrimary,style=MaterialTheme.typography.bodyLarge)}
}
