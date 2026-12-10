package com.vexora.assistant.plugins.torch
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import com.vexora.assistant.core.plugin.VexoraPlugin
class TorchPlugin(context: Context) : VexoraPlugin {
 override val id="torch"; override val displayName="Torch"
 private val camera=context.applicationContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager
 fun hasFlash():Boolean = runCatching { camera.cameraIdList.any { camera.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE)==true } }.getOrDefault(false)
 fun setEnabled(enabled:Boolean):String {
  val id=camera.cameraIdList.firstOrNull { camera.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE)==true }
   ?: return "Is phone mein camera flash/torch available nahi hai."
  return try { camera.setTorchMode(id,enabled); if(enabled) "Torch on kar di hai." else "Torch band kar di hai." }
   catch(_:SecurityException) { "Torch ke liye Camera permission chahiye. Permission allow karein." }
   catch(_:Exception) { "Torch control nahi ho saka. Camera busy ho sakta hai." }
 }
}