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
import com.vexora.assistant.MainActivity
import android.app.PendingIntent

/** Small draggable VEXORA launcher bubble. Requires the user's overlay approval. */
class FloatingOrbService : Service() {
    private var windowManager: WindowManager? = null
    private var orb: TextView? = null
    private var params: WindowManager.LayoutParams? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            removeOrb()
            stopSelf()
            return START_NOT_STICKY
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
            text = "V"
            textSize = 22f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xFF08BFD0.toInt())
                setStroke(3, 0xFFB8F8FF.toInt())
            }
            elevation = 12f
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
        bubble.setOnClickListener {
            val launch = packageManager.getLaunchIntentForPackage(packageName)
                ?: Intent(this, MainActivity::class.java)
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            startActivity(launch)
        }
        bubble.setOnTouchListener { view, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    view.tag = floatArrayOf(event.rawX, event.rawY, layout.x.toFloat(), layout.y.toFloat())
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
                    if (!moved) view.performClick()
                    true
                }
                else -> true
            }
        }
        runCatching { windowManager?.addView(bubble, layout) }
            .onSuccess { orb = bubble; params = layout }
            .onFailure { stopSelf() }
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
    }
}