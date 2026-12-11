package com.vexora.assistant.media

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager
import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Consent-gated MediaProjection session. Frames feed local Live Vision and active Gemini Live. */
class ScreenShareService : Service() {
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private val frameScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var lastForwardedFrameAt = 0L
    private val frameProcessingGate = FrameProcessingGate()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopCapture(); VisionFrameStore.clearSource("screen"); stopSelf(); return START_NOT_STICKY }
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java) else @Suppress("DEPRECATION") intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        if (resultCode != android.app.Activity.RESULT_OK || data == null) { stopSelf(); return START_NOT_STICKY }
        createNotificationChannel()
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_view).setContentTitle("VEXORA screen sharing")
            .setContentText("Sharing frames with VEXORA Live Vision; Gemini Live receives them when connected. Tap Stop to end.")
            .setOngoing(true).addAction(0, "Stop", android.app.PendingIntent.getService(this, 91, Intent(this, ScreenShareService::class.java).setAction(ACTION_STOP), android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE))
            .build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        else startForeground(NOTIFICATION_ID, notification)
        runCatching {
            val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = manager.getMediaProjection(resultCode, data)
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
            reader = ImageReader.newInstance(metrics.widthPixels.coerceAtLeast(1), metrics.heightPixels.coerceAtLeast(1), android.graphics.PixelFormat.RGBA_8888, 2).also { imageReader ->
                imageReader.setOnImageAvailableListener({ source ->
                    val frame = source.acquireLatestImage() ?: return@setOnImageAvailableListener
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (VisionFrameStore.isPaused() || now - lastForwardedFrameAt < 1000L || !frameProcessingGate.tryAcquire()) {
                        frame.close()
                    } else {
                        lastForwardedFrameAt = now
                        frameScope.launch { forwardFrameToGemini(frame) }.invokeOnCompletion {
                            runCatching { frame.close() }
                            frameProcessingGate.release()
                        }
                    }
                }, android.os.Handler(mainLooper))
            }
            projection?.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { stopCapture(); stopSelf() }
            }, android.os.Handler(mainLooper))
            display = projection?.createVirtualDisplay("VEXORA-screen-share", metrics.widthPixels, metrics.heightPixels, metrics.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader?.surface, null, null)
        }.onFailure { stopCapture(); stopSelf() }
        return START_NOT_STICKY
    }

    private suspend fun forwardFrameToGemini(image: android.media.Image) {
        runCatching {
            val width = image.width
            val height = image.height
            val plane = image.planes.first()
            val source = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val packed = ByteArray(width * height * 4)
            for (y in 0 until height) {
                val rowStart = y * rowStride
                for (x in 0 until width) {
                    val sourceOffset = rowStart + x * pixelStride
                    val targetOffset = (y * width + x) * 4
                    for (channel in 0 until 4) packed[targetOffset + channel] = source.get(sourceOffset + channel)
                }
            }
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(packed))
            val output = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 65, output)
            bitmap.recycle()
            GeminiLiveFrameBridge.sendJpegFrame(output.toByteArray(), source = "screen")
        }
    }

    private fun stopCapture() {
        display?.release(); display = null
        reader?.close(); reader = null
        val activeProjection = projection
        projection = null
        activeProjection?.stop()
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE) else @Suppress("DEPRECATION") stopForeground(true)
    }
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "VEXORA screen sharing", NotificationManager.IMPORTANCE_LOW))
    }
    override fun onDestroy() { stopCapture(); VisionFrameStore.clearSource("screen"); frameScope.cancel(); super.onDestroy() }
    override fun onBind(intent: Intent?): IBinder? = null
    companion object {
        const val ACTION_START = "com.vexora.assistant.media.START_SCREEN_SHARE"
        const val ACTION_STOP = "com.vexora.assistant.media.STOP_SCREEN_SHARE"
        const val EXTRA_RESULT_CODE = "projection_result_code"
        const val EXTRA_RESULT_DATA = "projection_result_data"
        private const val CHANNEL = "vexora_screen_share"
        private const val NOTIFICATION_ID = 4201
    }
}
