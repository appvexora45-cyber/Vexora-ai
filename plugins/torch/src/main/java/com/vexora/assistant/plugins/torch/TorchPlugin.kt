package com.vexora.assistant.plugins.torch

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.vexora.assistant.core.plugin.PluginCategory
import com.vexora.assistant.core.plugin.PluginExecutionContext
import com.vexora.assistant.core.plugin.PluginPermission
import com.vexora.assistant.core.plugin.PluginResult
import com.vexora.assistant.core.plugin.PluginRiskLevel
import com.vexora.assistant.core.plugin.PluginTool
import com.vexora.assistant.core.plugin.VexoraPlugin

/** Android flashlight plugin. Runtime permission prompts are handled by the host app. */
class TorchPlugin(context: Context) : VexoraPlugin {
    private val appContext = context.applicationContext
    private val cameraManager =
        appContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager

    @Volatile
    private var currentState: String = "unknown"

    @Volatile
    private var activeCameraId: String? = null

    @Volatile
    private var callbackRegistered = false

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == activeCameraId) {
                currentState = if (enabled) "on" else "off"
            }
        }

        override fun onTorchModeUnavailable(cameraId: String) {
            if (cameraId == activeCameraId) currentState = "unavailable"
        }
    }

    override val id = "phone.torch"
    override val name = "Torch"
    override val icon = "flashlight"
    override val category = PluginCategory.PHONE
    override val description =
        "Phone ki flashlight ko voice ya chat command se control karein."

    override val permissions = listOf(
        PluginPermission(
            name = "Camera / Flashlight access",
            androidPermission = Manifest.permission.CAMERA,
            required = true,
            rationale = "Android flashlight control ke liye camera permission zaroori hai."
        )
    )

    override val tools = listOf(
        PluginTool("torch_on", "Phone ki flashlight ON karein.", riskLevel = PluginRiskLevel.LOW),
        PluginTool("torch_off", "Phone ki flashlight OFF karein.", riskLevel = PluginRiskLevel.LOW),
        PluginTool("torch_toggle", "Flashlight ki current state ulat dein.", riskLevel = PluginRiskLevel.LOW),
        PluginTool("torch_status", "Flashlight ki current state batayein.", riskLevel = PluginRiskLevel.LOW)
    )

    override suspend fun onEnable() {
        if (!hasCameraPermission()) return
        runCatching {
            findFlashCameraId()
            registerTorchCallbackIfAllowed()
        }
    }

    override suspend fun onDisable() {
        if (callbackRegistered) {
            runCatching { cameraManager.unregisterTorchCallback(torchCallback) }
            callbackRegistered = false
        }
    }

    override suspend fun execute(
        toolName: String,
        arguments: Map<String, String>,
        context: PluginExecutionContext
    ): PluginResult {
        if (toolName !in setOf("torch_on", "torch_off", "torch_toggle", "torch_status")) {
            return PluginResult.Failure(
                code = "UNKNOWN_TOOL",
                message = "Torch plugin mein yeh tool mojood nahi: $toolName"
            )
        }

        if (!hasCameraPermission()) {
            return PluginResult.PermissionRequired(
                permissions = permissions,
                message = "Flashlight chalane ke liye Camera permission allow karein."
            )
        }

        return try {
            val cameraId = findFlashCameraId()
                ?: return PluginResult.Failure(
                    code = "FLASH_NOT_AVAILABLE",
                    message = "Is phone mein camera flash available nahi hai."
                )

            registerTorchCallbackIfAllowed()

            if (toolName == "torch_status") {
                return PluginResult.Success(
                    message = "Flashlight state: $currentState",
                    data = mapOf("state" to currentState)
                )
            }

            val shouldEnable = when (toolName) {
                "torch_on" -> true
                "torch_off" -> false
                else -> currentState != "on"
            }

            cameraManager.setTorchMode(cameraId, shouldEnable)
            currentState = if (shouldEnable) "on" else "off"

            PluginResult.Success(
                message = if (shouldEnable) "Flashlight ON ho gayi." else "Flashlight OFF ho gayi.",
                data = mapOf("state" to currentState)
            )
        } catch (error: SecurityException) {
            PluginResult.PermissionRequired(
                permissions = permissions,
                message = "Android ne Camera permission deny kar di."
            )
        } catch (error: CameraAccessException) {
            PluginResult.Failure(
                code = "CAMERA_BUSY",
                message = "Camera/flash abhi busy hai. Dobara koshish karein."
            )
        } catch (error: Exception) {
            PluginResult.Failure(
                code = "TORCH_ERROR",
                message = error.message ?: "Flashlight control nahi ho saka."
            )
        }
    }

    /**
     * Compatibility bridge for the existing local CommandRouter.
     * New plugin calls should use execute() through PluginRegistry.
     */
    fun setEnabled(enabled: Boolean): String {
        if (!hasCameraPermission()) {
            return "Flashlight chalane ke liye Camera permission allow karein."
        }

        return try {
            val cameraId = findFlashCameraId()
                ?: return "Is phone mein camera flash available nahi hai."
            registerTorchCallbackIfAllowed()
            cameraManager.setTorchMode(cameraId, enabled)
            currentState = if (enabled) "on" else "off"
            if (enabled) "Flashlight ON ho gayi." else "Flashlight OFF ho gayi."
        } catch (_: SecurityException) {
            "Torch ke liye Camera permission chahiye. Permission allow karein."
        } catch (_: CameraAccessException) {
            "Camera/flash abhi busy hai. Dobara koshish karein."
        } catch (_: Exception) {
            "Torch control nahi ho saka."
        }
    }

    private fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

    private fun registerTorchCallbackIfAllowed() {
        if (!hasCameraPermission() || callbackRegistered || activeCameraId == null) return
        cameraManager.registerTorchCallback(
            torchCallback,
            Handler(Looper.getMainLooper())
        )
        callbackRegistered = true
    }

    private fun findFlashCameraId(): String? {
        activeCameraId?.let { return it }
        return cameraManager.cameraIdList.firstOrNull { id ->
            cameraManager.getCameraCharacteristics(id)
                .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }?.also { activeCameraId = it }
    }
}
