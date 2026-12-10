package com.vexora.assistant.plugins.security

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Device-only security controls.
 *
 * No fingerprint template, face image, voice sample, PIN, or biometric secret is read
 * or stored by VEXORA. Android's system biometric service performs authentication.
 */
class SecurityPlugin(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("vexora_security_encrypted", Context.MODE_PRIVATE)
    private var pendingCredentialResult: ((Boolean) -> Unit)? = null

    fun canUseBiometricOrCredential(): Boolean {
        val manager = BiometricManager.from(app)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            manager.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            ) == BiometricManager.BIOMETRIC_SUCCESS
        } else {
            manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
                BiometricManager.BIOMETRIC_SUCCESS ||
                (app.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isDeviceSecure
        }
    }

    fun authenticate(
        activity: FragmentActivity,
        title: String = "VEXORA security check",
        subtitle: String = "Fingerprint ya phone ka screen lock confirm karein.",
        onResult: (Boolean) -> Unit
    ) {
        val manager = BiometricManager.from(app)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
            if (manager.canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
                onResult(false)
                return
            }
            val prompt = BiometricPrompt(
                activity,
                ContextCompat.getMainExecutor(activity),
                callback(onResult)
            )
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setAllowedAuthenticators(authenticators)
                .build()
            prompt.authenticate(info)
            return
        }

        val biometricReady = manager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        ) == BiometricManager.BIOMETRIC_SUCCESS
        if (!biometricReady) {
            launchDeviceCredential(activity, onResult)
            return
        }
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onResult(true)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON) {
                        launchDeviceCredential(activity, onResult)
                    } else {
                        onResult(false)
                    }
                }

                override fun onAuthenticationFailed() = Unit
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText("Use phone PIN")
            .build()
        prompt.authenticate(info)
    }

    private fun callback(onResult: (Boolean) -> Unit) =
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onResult(true)
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                onResult(false)
            }
            override fun onAuthenticationFailed() = Unit
        }

    private fun launchDeviceCredential(
        activity: FragmentActivity,
        onResult: (Boolean) -> Unit
    ) {
        val keyguard = app.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (!keyguard.isDeviceSecure) {
            onResult(false)
            return
        }
        val intent: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            keyguard.createConfirmDeviceCredentialIntent(
                "VEXORA security check",
                "Phone PIN, pattern ya password enter karein."
            )
        } else null
        if (intent == null) {
            onResult(false)
            return
        }
        pendingCredentialResult = onResult
        activity.startActivityForResult(intent, REQUEST_DEVICE_CREDENTIAL)
    }

    fun onActivityResult(requestCode: Int, resultCode: Int): Boolean {
        if (requestCode != REQUEST_DEVICE_CREDENTIAL) return false
        val callback = pendingCredentialResult
        pendingCredentialResult = null
        callback?.invoke(resultCode == android.app.Activity.RESULT_OK)
        return true
    }

    fun isAppLockEnabled(): Boolean = decrypt("app_lock") == "true"

    fun setAppLockEnabled(enabled: Boolean): Boolean = encrypt("app_lock", enabled.toString())

    fun isDirectModeEnabled(): Boolean = decrypt("direct_mode") == "true"

    fun setDirectModeEnabled(enabled: Boolean): Boolean =
        encrypt("direct_mode", enabled.toString())

    private fun encrypt(name: String, value: String): Boolean = runCatching {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val payload = cipher.iv + encrypted
        prefs.edit().putString(name, Base64.encodeToString(payload, Base64.NO_WRAP)).commit()
    }.getOrDefault(false)

    private fun decrypt(name: String): String? = runCatching {
        val encoded = prefs.getString(name, null) ?: return null
        val payload = Base64.decode(encoded, Base64.NO_WRAP)
        val iv = payload.copyOfRange(0, 12)
        val encrypted = payload.copyOfRange(12, payload.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(encrypted), Charsets.UTF_8)
    }.getOrNull()

    private fun getOrCreateKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore"
        )
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    companion object {
        const val REQUEST_DEVICE_CREDENTIAL = 7316
        private const val KEY_ALIAS = "vexora_security_settings_key"
    }
}
