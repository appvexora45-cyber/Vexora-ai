package com.vexora.assistant.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexora.assistant.core.theme.*

@Composable
fun SettingsScreen(onBack:()->Unit,onLogout:()->Unit) {
    val labels=listOf("Account","Voice and language","Wake word","Memory","Plugins","Permissions","Fingerprint lock","Theme","Delete data","About","Logout")
    val toggles= remember { mutableStateListOf<Boolean>().apply { repeat(5){add(false)} } }
    ScreenFrame {
        ScreenHeader("Settings","Personalize your assistant",onBack)
        labels.forEachIndexed { index,label ->
            SectionCard(Modifier.padding(bottom=9.dp)) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(label,color=VexoraColors.TextPrimary,style=MaterialTheme.typography.titleMedium)
                        Text(when(index){0->"Demo profile";1->"English • Urdu";2->"Wake word preview";3->"Local demo memory";4->"Manage extensions";5->"Permission controls";6->"Device security preview";7->"Dark • VEXORA";8->"Clear sample data";9->"VEXORA Assistant • UI preview";else->"End demo session"},color=VexoraColors.TextSecondary,fontSize=11.sp)
                    }
                    when(index) {
                        2,3,4,6 -> Switch(checked=toggles[when(index){2->0;3->1;4->2;else->3}],onCheckedChange={toggles[when(index){2->0;3->1;4->2;else->3}]=it})
                        10 -> TextButton(onClick=onLogout){Text("LOG OUT",color=VexoraColors.Error)}
                        8 -> TextButton(onClick={}){Text("CLEAR",color=VexoraColors.Cyan)}
                        else -> Text("›",color=VexoraColors.TextSecondary,fontSize=24.sp)
                    }
                }
            }
        }
        Text("Settings are demo-only. No permissions or device settings are changed.",color=VexoraColors.TextSecondary,fontSize=11.sp,modifier=Modifier.padding(vertical=10.dp))
    }
}
