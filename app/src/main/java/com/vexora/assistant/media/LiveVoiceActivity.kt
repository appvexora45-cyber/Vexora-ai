package com.vexora.assistant.media

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.vexora.assistant.SupabaseClient
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** User-visible, tap-to-start full-duplex AI voice session. */
class LiveVoiceActivity : FragmentActivity() {
    private lateinit var status: TextView
    private var sessionJob: Job? = null
    private val microphonePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startLiveSession() else status.text = "Microphone permission allow nahi hui."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 32, 24, 24)
        }
        status = TextView(this).apply { text = "VEXORA Live AI Voice\nStart dabayein aur natural conversation karein." }
        root.addView(status, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(Button(this).apply {
            text = "Start Live AI Voice"
            setOnClickListener {
                if (ContextCompat.checkSelfPermission(this@LiveVoiceActivity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startLiveSession()
                else microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
            }
        })
        root.addView(Button(this).apply { text = "Stop"; setOnClickListener { stopLiveSession() } })
        root.addView(Button(this).apply { text = "Close"; setOnClickListener { stopLiveSession(); finish() } })
        setContentView(root)
    }

    private fun startLiveSession() {
        if (sessionJob?.isActive == true) return
        status.text = "Secure Gemini Live token le rahe hain..."
        sessionJob = lifecycleScope.launch {
            runCatching {
                GeminiLiveVoiceSession(
                    applicationContext,
                    SupabaseClient(applicationContext),
                    onStatus = { message -> runOnUiThread { status.text = message } },
                    onTranscript = { message -> runOnUiThread { status.text = message } }
                ).run()
            }.onFailure { error ->
                runOnUiThread { status.text = "Live voice ruk gayi: ${error.message ?: "Unknown error"}" }
            }
        }
    }

    private fun stopLiveSession() {
        sessionJob?.cancel()
        sessionJob = null
        status.text = "Live voice stopped."
    }

    override fun onDestroy() {
        stopLiveSession()
        super.onDestroy()
    }
}
