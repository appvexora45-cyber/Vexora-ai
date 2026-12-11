package com.vexora.assistant.media

import android.Manifest
import android.app.Activity
import android.graphics.ImageFormat
import android.graphics.Color
import android.graphics.Typeface
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.media.ImageReader
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Size
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ScrollView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.io.File
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import com.vexora.assistant.SupabaseClient
import com.vexora.assistant.plugins.security.SecurityPlugin

/** User-visible, consent-gated camera and screen-share controls. */
class LiveMediaActivity : FragmentActivity() {
    private val securityPlugin by lazy { SecurityPlugin(applicationContext) }
    private var pausedByLifecycle = false
    private var lifecycleAuthInProgress = false
    private lateinit var previewView: PreviewView
    private lateinit var status: TextView
    private var imageCapture: ImageCapture? = null
    private var imageAnalysis: ImageAnalysis? = null
    private val cameraExecutor = Executors.newSingleThreadExecutor()
    private val cameraFrameThrottle = VisionFrameThrottle(1000L)
    private var frontCamera = false
    private var cameraProvider: ProcessCameraProvider? = null
    private var liveVoiceJob: Job? = null
    private var liveVoiceButton: Button? = null

    private val cameraPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) bindCamera() else status.text = "Camera permission denied."
        }

    private val microphonePermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startLiveVoiceSession()
            else status.text = "Microphone permission denied. Live Voice start nahi hui."
        }

    private val projectionConsent =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK && result.data != null) {
                val serviceIntent = Intent(this, ScreenShareService::class.java).apply {
                    action = ScreenShareService.ACTION_START
                    putExtra(ScreenShareService.EXTRA_RESULT_CODE, result.resultCode)
                    putExtra(ScreenShareService.EXTRA_RESULT_DATA, result.data)
                }
                ContextCompat.startForegroundService(this, serviceIntent)
                status.text = if (GeminiLiveFrameBridge.isConnected()) "Screen sharing active and forwarding frames to Gemini Live. Stop it from this screen or notification." else "Screen capture active. Start Gemini Live voice to forward frames; otherwise capture remains local."
            } else {
                status.text = "Screen sharing consent cancelled."
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(Color.rgb(5, 11, 20))
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(22), dp(20), dp(24))
        }

        val title = TextView(this).apply {
            text = "VEXORA LIVE MEDIA"
            setTextColor(Color.rgb(0, 229, 255))
            textSize = 20f
            letterSpacing = 0.08f
            typeface = Typeface.DEFAULT_BOLD
        }
        root.addView(title, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        val subtitle = TextView(this).apply {
            text = "Camera, voice aur screen sharing — har action aapke control mein."
            setTextColor(Color.rgb(155, 176, 197))
            textSize = 12f
        }
        root.addView(subtitle, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6); bottomMargin = dp(16) })

        status = TextView(this).apply {
            text = "Live media ready. Camera aur screen sharing sirf aapki permission se start hoti hai."
            setTextColor(Color.rgb(226, 239, 250))
            textSize = 13f
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = GradientDrawable().apply {
                setColor(Color.rgb(16, 34, 56))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.rgb(32, 54, 77))
            }
        }
        root.addView(status, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(14) })

        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            setBackgroundColor(Color.rgb(11, 22, 36))
        }
        root.addView(previewView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(250)
        ).apply { bottomMargin = dp(16) })

        fun actionButton(label: String, primary: Boolean = false, action: () -> Unit): Button =
            Button(this).apply {
                text = label
                isAllCaps = false
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (primary) Color.rgb(5, 11, 20) else Color.rgb(242, 248, 255))
                backgroundTintList = ColorStateList.valueOf(
                    if (primary) Color.rgb(0, 229, 255) else Color.rgb(16, 34, 56)
                )
                minHeight = dp(50)
                setOnClickListener { action() }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
            }

        val voiceButton = actionButton("Start Gemini Live AI Voice", primary = true) {
            if (liveVoiceJob?.isActive == true) {
                liveVoiceJob?.cancel()
                liveVoiceJob = null
                GeminiLiveFrameBridge.detach()
                status.text = "Gemini Live stopped."
                liveVoiceButton?.text = "Start Gemini Live AI Voice"
            } else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
            } else {
                startLiveVoiceSession()
            }
        }
        liveVoiceButton = voiceButton
        root.addView(voiceButton)

        root.addView(actionButton("Start / switch camera") {
            frontCamera = !frontCamera
            if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                bindCamera()
            } else {
                cameraPermission.launch(Manifest.permission.CAMERA)
            }
        })
        root.addView(actionButton("Capture frame and send to Gemini Live") { captureFrame() })
        root.addView(actionButton("Start screen sharing") { requestScreenShare() })
        root.addView(actionButton("Stop screen sharing") {
            startService(Intent(this, ScreenShareService::class.java).setAction(ScreenShareService.ACTION_STOP))
            status.text = "Screen sharing stopped."
        })

        val pauseVisionButton = actionButton(
            if (VisionFrameStore.isPaused()) "Resume Vision Analysis" else "Pause Vision Analysis"
        ) {
            val paused = !VisionFrameStore.isPaused()
            VisionFrameStore.setPaused(paused)
            pauseVisionButtonLabel@ run {
                // Keep the control label synchronized with the current privacy state.
                root.findViewWithTag<Button>("vexora-pause-vision")?.text =
                    if (paused) "Resume Vision Analysis" else "Pause Vision Analysis"
            }
            status.text = if (paused) "Vision paused. New frames are masked and cleared." else "Vision resumed. Capture a new frame or continue screen sharing."
        }
        pauseVisionButton.tag = "vexora-pause-vision"
        root.addView(pauseVisionButton)
        root.addView(actionButton("Close live media") { finish() })

        scroll.addView(root)
        setContentView(scroll)

        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            bindCamera()
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun startLiveVoiceSession() {
        if (liveVoiceJob?.isActive == true) return
        liveVoiceButton?.text = "Stop Gemini Live AI Voice"
        status.text = "Connecting secure Gemini Live session..."
        liveVoiceJob = lifecycleScope.launch {
            runCatching {
                GeminiLiveVoiceSession(
                    applicationContext,
                    SupabaseClient(applicationContext),
                    onStatus = { message -> runOnUiThread { status.text = message } },
                    onTranscript = { message -> runOnUiThread { status.text = message } }
                ).run()
            }.onFailure { error ->
                runOnUiThread {
                    status.text = "Gemini Live stopped: ${error.message ?: "Unknown error"}"
                    liveVoiceButton?.text = "Start Gemini Live AI Voice"
                }
            }
        }
    }

    private fun bindCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            runCatching {
                val provider = future.get()
                cameraProvider = provider
                val preview = Preview.Builder().build()
                preview.setSurfaceProvider(previewView.surfaceProvider)
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setJpegQuality(70)
                    .build()
                imageCapture = capture
                val analysis = ImageAnalysis.Builder()
                    .setTargetResolution(Size(640, 480))
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(cameraExecutor) { proxy ->
                    if (VisionFrameStore.isPaused() || !cameraFrameThrottle.shouldAccept(SystemClock.elapsedRealtime())) {
                        proxy.close()
                    } else {
                        val jpeg = runCatching { imageProxyToJpeg(proxy) }.getOrNull()
                        proxy.close()
                        if (jpeg != null) {
                            lifecycleScope.launch {
                                runCatching { GeminiLiveFrameBridge.sendJpegFrame(jpeg, source = "camera") }
                            }
                        }
                    }
                }
                imageAnalysis = analysis
                val selector = if (frontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }
                provider.unbindAll()
                provider.bindToLifecycle(this, selector, preview, capture, analysis)
                status.text = if (frontCamera) "Front camera active. Live Vision samples frames at about 1 FPS." else "Back camera active. Live Vision samples frames at about 1 FPS."
            }.onFailure {
                status.text = "Camera unavailable: ${it.message}"
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun imageProxyToJpeg(proxy: ImageProxy): ByteArray? {
        if (proxy.format != ImageFormat.YUV_420_888 || proxy.planes.size < 3) return null
        val width = proxy.width
        val height = proxy.height
        val yPlane = proxy.planes[0]
        val uPlane = proxy.planes[1]
        val vPlane = proxy.planes[2]
        val yBuffer = yPlane.buffer.duplicate()
        val uBuffer = uPlane.buffer.duplicate()
        val vBuffer = vPlane.buffer.duplicate()
        val nv21 = ByteArray(width * height + width * height / 2)
        var outputIndex = 0
        for (row in 0 until height) {
            for (column in 0 until width) {
                nv21[outputIndex++] = yBuffer.get(row * yPlane.rowStride + column * yPlane.pixelStride)
            }
        }
        for (row in 0 until height / 2) {
            for (column in 0 until width / 2) {
                nv21[outputIndex++] = vBuffer.get(row * vPlane.rowStride + column * vPlane.pixelStride)
                nv21[outputIndex++] = uBuffer.get(row * uPlane.rowStride + column * uPlane.pixelStride)
            }
        }
        val jpeg = ByteArrayOutputStream()
        val converted = YuvImage(nv21, ImageFormat.NV21, width, height, null)
        if (!converted.compressToJpeg(Rect(0, 0, width, height), 65, jpeg)) return null
        val raw = jpeg.toByteArray()
        val rotation = proxy.imageInfo.rotationDegrees
        if (rotation % 360 == 0) return raw
        val bitmap = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return raw
        val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        val rotatedJpeg = ByteArrayOutputStream()
        rotated.compress(Bitmap.CompressFormat.JPEG, 65, rotatedJpeg)
        rotated.recycle()
        return rotatedJpeg.toByteArray()
    }

    private fun captureFrame() {
        if (VisionFrameStore.isPaused()) {
            status.text = "Vision is paused. Resume Vision Analysis before capturing a frame."
            return
        }
        val capture = imageCapture
        if (capture == null) {
            status.text = "Start camera first."
            return
        }
        val outputFile = File(cacheDir, "vexora-frame-${System.currentTimeMillis()}.jpg")
        val output = ImageCapture.OutputFileOptions.Builder(outputFile).build()
        capture.takePicture(output, ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                    val frameBytes = outputFile.readBytes()
                    outputFile.delete()
                    lifecycleScope.launch {
                        val sent = runCatching { GeminiLiveFrameBridge.sendJpegFrame(frameBytes) }.getOrDefault(false)
                        status.text = if (sent) "Camera frame sent to Gemini Live and cached for Live Vision." else "Frame cached for Live Vision. Start Gemini Live Voice to stream it live."
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    status.text = "Capture failed: ${exception.message}"
                }
            })
    }

    private fun requestScreenShare() {
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projectionConsent.launch(manager.createScreenCaptureIntent())
    }

    override fun onStop() {
        super.onStop()
        if (!isFinishing && !lifecycleAuthInProgress && securityPlugin.isAppLockEnabled()) {
            VisionFrameStore.setPaused(true)
            pausedByLifecycle = true
        } else if (!securityPlugin.isAppLockEnabled()) {
            VisionFrameStore.clearSource("camera")
        }
    }

    override fun onResume() {
        super.onResume()
        if (pausedByLifecycle && securityPlugin.isAppLockEnabled()) {
            pausedByLifecycle = false
            lifecycleAuthInProgress = true
            securityPlugin.authenticate(
                this,
                title = "VEXORA Live Vision unlock",
                subtitle = "Camera aur screen vision resume karne se pehle fingerprint ya phone PIN confirm karein."
            ) { authenticated ->
                lifecycleAuthInProgress = false
                if (authenticated) VisionFrameStore.setPaused(false) else finish()
            }
        }
    }

    override fun onDestroy() {
        liveVoiceJob?.cancel()
        liveVoiceJob = null
        liveVoiceButton = null
        GeminiLiveFrameBridge.detach()
        cameraProvider?.unbindAll()
        cameraProvider = null
        imageCapture = null
        imageAnalysis = null
        VisionFrameStore.clearSource("camera")
        cameraExecutor.shutdownNow()
        super.onDestroy()
    }
}
