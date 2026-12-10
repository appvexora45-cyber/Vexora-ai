package com.vexora.assistant.media

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.io.File

/** Explicit, user-visible camera and screen-share consent surface. */
class LiveMediaActivity : FragmentActivity() {
    private lateinit var previewView: PreviewView
    private var imageCapture: ImageCapture? = null
    private var frontCamera = false
    private var cameraProvider: ProcessCameraProvider? = null
    private val cameraPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) bindCamera() else status.text = "Camera permission denied."
    }
    private lateinit var status: TextView
    private val projectionConsent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val service = Intent(this, ScreenShareService::class.java).apply {
                action = ScreenShareService.ACTION_START
                putExtra(ScreenShareService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenShareService.EXTRA_RESULT_DATA, result.data)
            }
            ContextCompat.startForegroundService(this, service)
            status.text = "Screen sharing active. Stop it from notification."
        } else status.text = "Screen sharing consent cancelled."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(20, 20, 20, 20) }
        status = TextView(this).apply { text = "Live media — camera and screen sharing are user controlled." }
        previewView = PreviewView(this).apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f) }
        root.addView(status)
        root.addView(previewView)
        root.addView(Button(this).apply { text = "Start Gemini Live AI Voice"; setOnClickListener { startActivity(Intent(this@LiveMediaActivity, LiveVoiceActivity::class.java)) } })\n        root.addView(Button(this).apply { text = "Start / switch camera"; setOnClickListener {
            frontCamera = !frontCamera
            if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) bindCamera()
            else cameraPermission.launch(Manifest.permission.CAMERA)
        } })
        root.addView(Button(this).apply { text = "Capture frame"; setOnClickListener { captureFrame() } })
        root.addView(Button(this).apply { text = "Start screen sharing"; setOnClickListener { requestScreenShare() } })
        root.addView(Button(this).apply { text = "Stop screen sharing"; setOnClickListener {
            startService(Intent(this@LiveMediaActivity, ScreenShareService::class.java).setAction(ScreenShareService.ACTION_STOP))
            status.text = "Screen sharing stopped."
        } })
        root.addView(Button(this).apply { text = "Close"; setOnClickListener { finish() } })
        setContentView(root)
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) bindCamera()
    }

    private fun bindCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            runCatching {
                cameraProvider = future.get()
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                val capture = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
                imageCapture = capture
                val selector = if (frontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                cameraProvider?.unbindAll()
                cameraProvider?.bindToLifecycle(this, selector, preview, capture)
                status.text = if (frontCamera) "Front camera active." else "Back camera active."
            }.onFailure { status.text = "Camera unavailable: ${it.message}" }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun captureFrame() {
        val capture = imageCapture ?: run { status.text = "Start camera first."; return }
        val output = ImageCapture.OutputFileOptions.Builder(File(cacheDir, "vexora-frame-${System.currentTimeMillis()}.jpg")).build()
        capture.takePicture(output, ContextCompat.getMainExecutor(this), object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(result: ImageCapture.OutputFileResults) { status.text = "Frame captured in app cache." }
            override fun onError(exception: ImageCaptureException) { status.text = "Capture failed: ${exception.message}" }
        })
    }

    private fun requestScreenShare() {
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projectionConsent.launch(manager.createScreenCaptureIntent())
    }

    override fun onDestroy() {
        cameraProvider?.unbindAll()
        cameraProvider = null
        super.onDestroy()
    }
}
