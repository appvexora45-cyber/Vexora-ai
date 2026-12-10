package com.vexora.assistant

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.vexora.assistant.core.theme.VexoraColors
import com.vexora.assistant.core.theme.VexoraTheme
import com.vexora.assistant.screens.*

private enum class VexoraScreen { SPLASH, LOGIN, CHAT, SIDEBAR, VOICE, PLUGINS, MEMORY, SETTINGS }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            VexoraTheme {
                Surface(modifier=Modifier.fillMaxSize(),color=VexoraColors.Background) {
                    VexoraApp()
                }
            }
        }
    }
}

@Composable
private fun VexoraApp() {
    var screen by remember { mutableStateOf(VexoraScreen.SPLASH) }
    BackHandler(enabled=screen!=VexoraScreen.CHAT && screen!=VexoraScreen.SPLASH) {
        screen=when(screen) {
            VexoraScreen.SIDEBAR -> VexoraScreen.CHAT
            VexoraScreen.VOICE -> VexoraScreen.CHAT
            VexoraScreen.PLUGINS -> VexoraScreen.CHAT
            VexoraScreen.MEMORY -> VexoraScreen.CHAT
            VexoraScreen.SETTINGS -> VexoraScreen.SIDEBAR
            VexoraScreen.LOGIN -> VexoraScreen.SPLASH
            else -> VexoraScreen.CHAT
        }
    }
    when(screen) {
        VexoraScreen.SPLASH -> SplashScreen { screen=VexoraScreen.LOGIN }
        VexoraScreen.LOGIN -> LoginScreen { screen=VexoraScreen.CHAT }
        VexoraScreen.CHAT -> ChatScreen(
            onMenu={screen=VexoraScreen.SIDEBAR},
            onVoice={screen=VexoraScreen.VOICE},
            onPlugins={screen=VexoraScreen.PLUGINS},
            onMemory={screen=VexoraScreen.MEMORY}
        )
        VexoraScreen.SIDEBAR -> SidebarScreen(
            onBack={screen=VexoraScreen.CHAT},
            onPlugins={screen=VexoraScreen.PLUGINS},
            onMemory={screen=VexoraScreen.MEMORY},
            onSettings={screen=VexoraScreen.SETTINGS},
            onNewChat={screen=VexoraScreen.CHAT}
        )
        VexoraScreen.VOICE -> VoiceScreen { screen=VexoraScreen.CHAT }
        VexoraScreen.PLUGINS -> PluginsHubScreen { screen=VexoraScreen.CHAT }
        VexoraScreen.MEMORY -> MemoryScreen { screen=VexoraScreen.CHAT }
        VexoraScreen.SETTINGS -> SettingsScreen(
            onBack={screen=VexoraScreen.SIDEBAR},
            onLogout={screen=VexoraScreen.LOGIN}
        )
    }
}
