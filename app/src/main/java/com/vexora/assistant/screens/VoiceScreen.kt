package com.vexora.assistant.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.vexora.assistant.core.theme.*
import com.vexora.assistant.core.voice.SpeechRecognizerProvider
import java.util.Locale

@Composable
fun VoiceScreen(onClose:()->Unit,onCommand:(String)->Unit,onPresenceState:(String)->Unit = {}, languageTag: String = Locale.getDefault().toLanguageTag()) {
    val context=LocalContext.current
    var listening by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Ready") }
    var transcript by remember { mutableStateOf("") }
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    val latestCommand by rememberUpdatedState(onCommand)

    fun beginListening() {
        if (listening) return
        if(!SpeechRecognizer.isRecognitionAvailable(context)) { status="Speech recognition is not available on this phone."; return }
        runCatching {
            recognizer?.destroy()
            recognizer=SpeechRecognizerProvider.create(context).also { speech ->
                speech.setRecognitionListener(object:RecognitionListener {
                    override fun onReadyForSpeech(params:Bundle?){status="Listening…";listening=true;onPresenceState("listening")}
                    override fun onBeginningOfSpeech(){status="I’m listening…";onPresenceState("listening")}
                    override fun onRmsChanged(rmsdB:Float){}
                    override fun onBufferReceived(buffer:ByteArray?){}
                    override fun onEndOfSpeech(){status="Processing…";onPresenceState("thinking")}
                    override fun onError(error:Int){listening=false;status="Could not hear clearly. Tap microphone and try again.";onPresenceState("idle");runCatching { speech.cancel() }}
                    override fun onResults(results:Bundle?) {
                        listening=false
                        onPresenceState("idle")
                        val phrase=results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                        if(phrase.isBlank()) { status="No speech detected. Try again."; onPresenceState("idle") }
                        else { transcript=phrase; status="Command received"; onPresenceState("thinking"); latestCommand(phrase) }
                    }
                    override fun onPartialResults(partialResults:Bundle?){}
                    override fun onEvent(eventType:Int,params:Bundle?){}
                })
            }
            val request=Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE,languageTag)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,3)
            }
            recognizer?.startListening(request)
            listening=true
            status="Starting microphone…"
        }.onFailure { listening=false;status="Microphone start nahi ho saka. Permission aur speech service check karein." }
    }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if(granted) beginListening() else status="Microphone permission allow nahi ki gayi."
    }
    DisposableEffect(Unit) { onDispose { runCatching { recognizer?.cancel();recognizer?.destroy() };recognizer=null;onPresenceState("idle") } }

    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).padding(24.dp)) {
        IconButton(onClick=onClose,modifier=Modifier.align(Alignment.TopEnd)){Icon(Icons.Default.Close,"Close voice",tint=VexoraColors.TextPrimary)}
        Column(Modifier.align(Alignment.Center),horizontalAlignment=Alignment.CenterHorizontally) {
            Text("VEXORA VOICE",color=VexoraColors.Cyan,letterSpacing=2.sp)
            Text("Language: $languageTag", color=VexoraColors.TextSecondary, fontSize=11.sp)
            Spacer(Modifier.height(44.dp));GlowOrb(size=180.dp)
            Spacer(Modifier.height(30.dp))
            Text(status,color=VexoraColors.TextPrimary,style=MaterialTheme.typography.headlineSmall)
            if(transcript.isNotBlank()) Text("“$transcript”",color=VexoraColors.TextSecondary,style=MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
            Text("Commands voice se sun kar chat command system ko bheje jayenge.",color=VexoraColors.TextSecondary,fontSize=12.sp)
            Spacer(Modifier.height(26.dp))
            FilledTonalIconButton(
                onClick={
                    if(listening){listening=false;runCatching{recognizer?.cancel()};status="Stopped";onPresenceState("idle")}
                    else if(ContextCompat.checkSelfPermission(context,Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) beginListening()
                    else permission.launch(Manifest.permission.RECORD_AUDIO)
                },
                modifier=Modifier.size(68.dp),shape=CircleShape
            ){Icon(if(listening)Icons.Default.MicOff else Icons.Default.Mic,if(listening)"Stop listening" else "Start listening",tint=VexoraColors.Cyan)}
            Spacer(Modifier.height(8.dp))
            Text(if(listening)"Tap to stop" else "Tap to speak",color=VexoraColors.TextSecondary,fontSize=12.sp)
        }
    }
}