package com.vexora.assistant.core.overlay

import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import android.widget.PopupMenu
import android.widget.Toast
import com.vexora.assistant.plugins.accessibility.ScreenWorkflowControl
import com.vexora.assistant.media.LiveMediaActivity
import com.vexora.assistant.MainActivity
import com.vexora.assistant.core.voice.WakeWordService

/** Draggable, tap-to-talk overlay. User approval is required by Android. */
class FloatingOrbService : Service() {
    private var windowManager: WindowManager? = null
    private var orb: TextView? = null
    private var params: WindowManager.LayoutParams? = null
    private var mode = MODE_IDLE

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                removeOrb()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_SET_STATE -> {
                mode = intent.getStringExtra(EXTRA_STATE)?.takeIf { it in STATES } ?: MODE_IDLE
                if (orb == null && Settings.canDrawOverlays(this)) showOrb() else updateAppearance()
                return START_STICKY
            }
        }
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (orb == null) showOrb()
        return START_STICKY
    }

    private fun showOrb() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val bubble = TextView(this).apply {
            textSize = 20f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            elevation = 12f
            contentDescription = "VEXORA floating voice assistant"
        }
        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val layout = WindowManager.LayoutParams(
            dp(58), dp(58), windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(18)
            y = dp(180)
        }
        bubble.setOnClickListener { openVoiceAssistant() }
        bubble.setOnTouchListener { view, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    view.tag = floatArrayOf(event.rawX, event.rawY, layout.x.toFloat(), layout.y.toFloat(), event.eventTime.toFloat())
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val start = view.tag as? FloatArray ?: return@setOnTouchListener false
                    layout.x = (start[2] + event.rawX - start[0]).toInt()
                    layout.y = (start[3] + event.rawY - start[1]).toInt()
                    runCatching { windowManager?.updateViewLayout(view, layout) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val start = view.tag as? FloatArray
                    val moved = start != null &&
                        (kotlin.math.abs(event.rawX - start[0]) > dp(8) || kotlin.math.abs(event.rawY - start[1]) > dp(8))
                    if (moved && event.rawY > resources.displayMetrics.heightPixels - dp(92)) {
                        getSharedPreferences("vexora_background_controls", MODE_PRIVATE)
                            .edit().putBoolean("floating_orb_enabled", false).apply()
                        removeOrb()
                        stopSelf()
                    } else if (!moved && start != null && event.eventTime - start[4].toLong() >= 600L) showOrbMenu(bubble)
                    else if (!moved) view.performClick()
                    true
                }
                else -> true
            }
        }
        runCatching { windowManager?.addView(bubble, layout) }
            .onSuccess { orb = bubble; params = layout; updateAppearance() }
            .onFailure { stopSelf() }
    }

    private fun updateAppearance() {
        val view = orb ?: return
        val color = when (mode) {
            MODE_LISTENING -> 0xFF16A6D5.toInt()
            MODE_THINKING -> 0xFF8B6CE8.toInt()
            MODE_SPEAKING -> 0xFF21B883.toInt()
            else -> 0xFF08BFD0.toInt()
        }
        view.text = when (mode) {
            MODE_LISTENING -> "●"
            MODE_THINKING -> "…"
            MODE_SPEAKING -> "♫"
            else -> "V"
        }
        view.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
            setStroke(3, 0xFFB8F8FF.toInt())
        }
        view.contentDescription = "VEXORA $mode. Tap to talk; drag to move; drag to bottom to dismiss."
    }

    private fun showOrbMenu(anchor: TextView) {
        val menu = PopupMenu(this, anchor)
        menu.menu.add("Open voice assistant")
        val paused = getSharedPreferences("vexora_background_controls", MODE_PRIVATE).getBoolean("wake_word_paused", false)
        menu.menu.add(if (paused) "Resume wake word" else "Pause wake word")
        menu.menu.add("Camera / screen controls")
        menu.menu.add("Stop screen automation")
        menu.menu.add("Stop background listening")
        menu.menu.add("Dismiss floating orb")
        menu.setOnMenuItemClickListener { item ->
            when (item.title.toString()) {
                "Open voice assistant" -> openVoiceAssistant()
                "Resume wake word" -> startService(Intent(this, WakeWordService::class.java).setAction(WakeWordService.ACTION_RESUME))
                "Pause wake word" -> startService(Intent(this, WakeWordService::class.java).setAction(WakeWordService.ACTION_PAUSE))
                "Camera / screen controls" -> startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MainActivity.EXTRA_OPEN_LIVE_MEDIA, true))
                "Stop screen automation" -> {
                    val stopped = ScreenWorkflowControl.cancelCurrent()
                    Toast.makeText(this, if (stopped) "Screen automation stopping" else "No screen automation is running", Toast.LENGTH_SHORT).show()
                }
                "Stop background listening" -> startService(Intent(this, WakeWordService::class.java).setAction(WakeWordService.ACTION_STOP))
                "Dismiss floating orb" -> { removeOrb(); stopSelf() }
            }
            true
        }
        menu.show()
    }

    private fun openVoiceAssistant() {
        val launch = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(WakeWordService.EXTRA_OPEN_VOICE, true)
        }
        startActivity(launch)
    }

    private fun removeOrb() {
        orb?.let { view -> runCatching { windowManager?.removeView(view) } }
        orb = null
        params = null
        windowManager = null
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        removeOrb()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.vexora.assistant.action.STOP_FLOATING_ORB"
        const val ACTION_SET_STATE = "com.vexora.assistant.action.SET_ORB_STATE"
        const val EXTRA_STATE = "orb_state"
        const val MODE_IDLE = "idle"
        const val MODE_LISTENING = "listening"
        const val MODE_THINKING = "thinking"
        const val MODE_SPEAKING = "speaking"
        private val STATES = setOf(MODE_IDLE, MODE_LISTENING, MODE_THINKING, MODE_SPEAKING)
    }
}
