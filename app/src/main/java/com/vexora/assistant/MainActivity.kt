package com.vexora.assistant

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Night = Color(0xFF070B13)
private val Panel = Color(0xFF101A29)
private val Cyan = Color(0xFF4DEBFF)
private val Muted = Color(0xFF91A6B9)

class MainActivity : ComponentActivity() {
    private lateinit var backend: SupabaseClient
    private var sessionState by mutableStateOf<AuthSession?>(null)
    private var notice by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        backend = SupabaseClient(this)
        sessionState = backend.currentSession()
        handleCallback(intent)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Cyan, background = Night, surface = Panel, onPrimary = Night, onBackground = Color.White, onSurface = Color.White)) {
                Surface(Modifier.fillMaxSize(), color = Night) {
                    val session = sessionState
                    if (session == null) {
                        LoginScreen(notice, { email, password, create ->
                            lifecycleScope.launch {
                                try {
                                    val result = withContext(Dispatchers.IO) {
                                        if (create) backend.signUp(email, password) else backend.signIn(email, password)
                                    }
                                    sessionState = result
                                    notice = null
                                } catch (e: Exception) { notice = e.message ?: "Sign-in failed." }
                            }
                        }, { provider ->
                            runCatching { backend.startOAuth(provider) }.onFailure { notice = it.message }
                        })
                    } else {
                        ChatScreen(
                            email = session.email ?: "VEXORA user",
                            onSignOut = { backend.signOut(); sessionState = null },
                            onSend = { text, history, success, failure ->
                                lifecycleScope.launch {
                                    try {
                                        val reply = withContext(Dispatchers.IO) {
                                            backend.sendChat(sessionState ?: error("Please sign in again"), history + ("user" to text))
                                        }
                                        success(reply)
                                    } catch (e: Exception) { failure(e.message ?: "VEXORA could not reply.") }
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleCallback(intent)
    }

    private fun handleCallback(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme == "vexora" && uri.host == "auth") {
            if (backend.saveOAuthCallback(uri)) { sessionState = backend.currentSession(); notice = null }
            else notice = "Sign-in callback incomplete. Please try again."
        }
    }
}

@Composable
private fun LoginScreen(message: String?, onLogin: (String, String, Boolean) -> Unit, onOAuth: (String) -> Unit) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var create by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF102238), Night, Night)))) {
        Column(Modifier.fillMaxWidth().align(Alignment.Center).padding(horizontal = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Orb(112)
            Spacer(Modifier.height(22.dp))
            Text("V E X O R A", color = Cyan, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text("YOUR PERSONAL AI SYSTEM", color = Muted, fontSize = 10.sp, letterSpacing = 3.sp)
            Spacer(Modifier.height(34.dp))
            Text(if (create) "Create your account" else "Welcome back", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(20.dp))
            OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text("Email address") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), shape = RoundedCornerShape(14.dp))
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Password") }, singleLine = true, visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(), trailingIcon = { IconButton(onClick = { visible = !visible }) { Icon(if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility, null) } }, shape = RoundedCornerShape(14.dp))
            if (message != null) { Spacer(Modifier.height(10.dp)); Text(message, color = Color(0xFFFF9C9C), fontSize = 12.sp) }
            Spacer(Modifier.height(18.dp))
            Button(onClick = { onLogin(email.trim(), password, create) }, Modifier.fillMaxWidth().height(52.dp), enabled = email.contains("@") && password.length >= 6, shape = RoundedCornerShape(14.dp)) { Text(if (create) "CREATE ACCOUNT" else "SIGN IN", fontWeight = FontWeight.Bold) }
            TextButton(onClick = { create = !create }) { Text(if (create) "Already registered? Sign in" else "New to VEXORA? Create account", color = Cyan) }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                HorizontalDivider(Modifier.weight(1f), color = Color(0xFF26384C))
                Text("  OR CONTINUE WITH  ", color = Muted, fontSize = 9.sp)
                HorizontalDivider(Modifier.weight(1f), color = Color(0xFF26384C))
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { onOAuth("google") }, Modifier.weight(1f).height(48.dp)) { Text("Google") }
                OutlinedButton(onClick = { onOAuth("github") }, Modifier.weight(1f).height(48.dp)) { Text("GitHub") }
            }
            Spacer(Modifier.height(20.dp))
            Text("SECURE CONNECTION • SUPABASE AUTH", color = Muted, fontSize = 9.sp, letterSpacing = 1.sp)
        }
    }
}

private data class ChatMessage(val role: String, val text: String)

@Composable
private fun ChatScreen(
    email: String,
    onSignOut: () -> Unit,
    onSend: (String, List<Pair<String, String>>, (String) -> Unit, (String) -> Unit) -> Unit
) {
    val messages = remember { mutableStateListOf(ChatMessage("assistant", "System online. Main VEXORA aapki kya madad kar sakta hoon?")) }
    var input by remember { mutableStateOf("") }
    var waiting by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Night)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Orb(44); Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("VEXORA", color = Cyan, fontWeight = FontWeight.Bold, fontSize = 20.sp, letterSpacing = 2.sp)
                Text("ONLINE  •  $email", color = Muted, fontSize = 9.sp)
            }
            IconButton(onClick = onSignOut) { Icon(Icons.Default.Logout, "Sign out", tint = Muted) }
        }
        HorizontalDivider(color = Color(0xFF203248))
        Text("✧  PERSONAL AI CONSOLE", Modifier.padding(horizontal = 18.dp, vertical = 13.dp), color = Muted, fontSize = 10.sp, letterSpacing = 1.5.sp)
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
            items(messages) { msg ->
                val user = msg.role == "user"
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (user) Arrangement.End else Arrangement.Start) {
                    Column(Modifier.widthIn(max = 310.dp).background(if (user) Color(0xFF123545) else Panel, RoundedCornerShape(18.dp)).border(1.dp, if (user) Color(0xFF23677A) else Color(0xFF1D3046), RoundedCornerShape(18.dp)).padding(14.dp)) {
                        Text(if (user) "YOU" else "VEXORA", color = if (user) Cyan else Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(5.dp))
                        Text(msg.text, color = Color(0xFFE7F0F8), fontSize = 14.sp, lineHeight = 21.sp)
                    }
                }
            }
            if (waiting) item { Text("VEXORA is thinking...", color = Cyan, fontSize = 12.sp) }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp).background(Panel, RoundedCornerShape(18.dp)).border(1.dp, Color(0xFF294158), RoundedCornerShape(18.dp)).padding(7.dp), verticalAlignment = Alignment.CenterVertically) {
            TextField(input, { input = it }, Modifier.weight(1f), placeholder = { Text("Message VEXORA...", color = Muted) }, colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, focusedTextColor = Color.White, unfocusedTextColor = Color.White), maxLines = 4)
            IconButton(enabled = input.isNotBlank() && !waiting, onClick = {
                val text = input.trim(); input = ""; messages.add(ChatMessage("user", text))
                if (text.equals("hello", true) || text.equals("ہیلو", true)) {
                    messages.add(ChatMessage("assistant", "Kya hukm hai mere aaka"))
                } else {
                    waiting = true
                    val history = messages.dropLast(1).map { it.role to it.text }
                    onSend(text, history, { answer -> messages.add(ChatMessage("assistant", answer)); waiting = false }, { error -> messages.add(ChatMessage("assistant", error)); waiting = false })
                }
            }) { Icon(Icons.Default.ArrowUpward, "Send", tint = if (input.isNotBlank()) Cyan else Muted) }
        }
        Text("GEMINI • SECURED BY SUPABASE EDGE FUNCTION", Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp), color = Muted, fontSize = 8.sp, letterSpacing = 1.sp)
    }
}

@Composable
private fun Orb(size: Int) {
    Box(Modifier.size(size.dp).background(Brush.radialGradient(listOf(Color(0xFF8BFAFF), Color(0xFF1689B8), Color(0xFF10253D))), CircleShape).border(1.dp, Cyan.copy(alpha = 0.8f), CircleShape), contentAlignment = Alignment.Center) {
        Box(Modifier.size((size * 0.48f).dp).background(Color(0xFF06131F), CircleShape).border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape))
    }
}
