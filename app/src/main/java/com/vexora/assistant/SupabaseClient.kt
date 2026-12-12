package com.vexora.assistant

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.TimeZone
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SupabaseHttpException(val statusCode: Int, val serverCode: String, message: String) : IllegalStateException(message) {
    val isRefreshTokenRejected: Boolean
        get() = statusCode in 400..401 && serverCode.lowercase() in setOf("invalid_grant", "refresh_token_not_found", "refresh_token_already_used")
}

class SupabaseNetworkException(message: String, cause: Throwable) : IllegalStateException(message, cause)

data class AiProviderOption(
    val id: String,
    val name: String,
    val active: Boolean,
    val departments: List<String>,
    val modelId: String,
    val freeTier: String,
    val costClass: String
)

data class AiProviderSettings(
    val department: String,
    val preferredProvider: String,
    val providers: List<AiProviderOption>,
    val storageAvailable: Boolean
)

data class AuthSession(
    val accessToken: String,
    val refreshToken: String,
    val email: String?,
    val userId: String,
    val expiresAt: Long
)

class SupabaseClient(private val context: Context) {
    private val prefs = context.getSharedPreferences("vexora_secure_session", Context.MODE_PRIVATE)
    private val secureStore = SecureTokenStore()
    private val base = SupabaseConfig.URL.trimEnd('/')

    fun currentSession(): AuthSession? = runCatching {
        val raw = secureStore.decrypt(prefs.getString("session_blob", null) ?: return null)
        val j = JSONObject(raw)
        AuthSession(j.getString("access"), j.getString("refresh"), j.optString("email").takeIf { it.isNotBlank() },
            j.getString("user_id"), j.getLong("expires_at"))
    }.getOrNull()

    fun signIn(email: String, password: String): AuthSession {
        val result = requestJson("/auth/v1/token?grant_type=password",
            JSONObject().put("email", email.trim()).put("password", password), method = "POST")
        return parseAndSave(result)
    }

    fun signUp(email: String, password: String): AuthSession {
        val result = requestJson("/auth/v1/signup",
            JSONObject().put("email", email.trim()).put("password", password), method = "POST")
        if (!result.has("access_token")) throw IllegalStateException("Email confirmation required ho sakti hai. Inbox check karein, phir login karein.")
        return parseAndSave(result)
    }

    fun startOAuth(provider: String) {
        val verifier = randomUrlToken(64)
        val challenge = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        prefs.edit().putString("oauth_verifier", secureStore.encrypt(verifier)).apply()
        val uri = Uri.parse("$base/auth/v1/authorize").buildUpon()
            .appendQueryParameter("provider", provider)
            .appendQueryParameter("redirect_to", SupabaseConfig.REDIRECT_URI)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "s256")
            .build()
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun handleOAuthCallback(uri: Uri): AuthSession {
        val code = uri.getQueryParameter("code") ?: throw IllegalStateException("Login callback code nahi mila. Dobara login karein.")
        val verifierBlob = prefs.getString("oauth_verifier", null) ?: throw IllegalStateException("Login verification expire ho gayi. Dobara login karein.")
        val verifier = secureStore.decrypt(verifierBlob)
        val result = requestJson("/auth/v1/token?grant_type=pkce",
            JSONObject().put("auth_code", code).put("code_verifier", verifier), method = "POST")
        prefs.edit().remove("oauth_verifier").apply()
        return parseAndSave(result)
    }

    @Synchronized
    fun validSession(): AuthSession {
        var session = currentSession() ?: throw IllegalStateException("Pehle VEXORA mein login karein.")
        if (session.expiresAt > System.currentTimeMillis() / 1000 + 90) return session
        val refreshed = requestJson("/auth/v1/token?grant_type=refresh_token",
            JSONObject().put("refresh_token", session.refreshToken), method = "POST")
        session = parseAndSave(refreshed)
        return session
    }

    fun signOut() {
        val session = currentSession()
        if (session != null) runCatching {
            requestJson("/auth/v1/logout", JSONObject(), method = "POST", bearer = session.accessToken)
        }
        prefs.edit().clear().apply()
    }

    fun askGemini(session: AuthSession, messages: List<Pair<String, String>>, relevantMemories: List<String> = emptyList(), department: String = "chat", preferredProvider: String = "auto"): String {
        val array = org.json.JSONArray()
        messages.takeLast(30).forEach { (role, content) ->
            array.put(JSONObject().put("role", role).put("content", content))
        }
        val response = requestAbsolute(
            URL(SupabaseConfig.CHAT_FUNCTION),
            JSONObject().put("messages", array).put("timezone", TimeZone.getDefault().id)
                .put("relevant_memories", org.json.JSONArray().apply { relevantMemories.take(6).forEach { put(it) } })
                .put("department", if (department == "coding") "coding" else "chat")
                .put("preferred_provider", preferredProvider).toString(),
            session.accessToken,
            "POST"
        )
        val functionCall = response.optJSONObject("function_call")
        if (functionCall != null) return "__VEXORA_FUNCTION__" + functionCall.toString()
        return response.optString("reply").takeIf { it.isNotBlank() }
            ?: throw IllegalStateException(response.optString("error").ifBlank { "VEXORA jawab nahi de saka. Dobara koshish karein." })
    }

    fun getAiProviderSettings(): AiProviderSettings {
        val active = validSession()
        val response = requestAbsolute(
            URL(SupabaseConfig.CHAT_FUNCTION),
            JSONObject().put("action", "get_settings").toString(),
            active.accessToken,
            "POST"
        )
        val settings = response.optJSONObject("settings") ?: JSONObject()
        val providersJson = response.optJSONArray("providers") ?: org.json.JSONArray()
        val providers = buildList {
            for (index in 0 until providersJson.length()) {
                val item = providersJson.optJSONObject(index) ?: continue
                val departmentsJson = item.optJSONArray("departments") ?: org.json.JSONArray()
                val departments = buildList {
                    for (departmentIndex in 0 until departmentsJson.length()) {
                        departmentsJson.optString(departmentIndex).takeIf(String::isNotBlank)?.let(::add)
                    }
                }
                val models = item.optJSONObject("model_ids") ?: JSONObject()
                val modelId = models.optString(settings.optString("department", "chat"))
                    .ifBlank { models.optString("chat").ifBlank { models.optString("image").ifBlank { models.optString("video").ifBlank { models.optString("voice") } } } }
                add(AiProviderOption(
                    id = item.optString("id"),
                    name = item.optString("name"),
                    active = item.optBoolean("active"),
                    departments = departments,
                    modelId = modelId,
                    freeTier = item.optString("free_tier"),
                    costClass = item.optString("cost_class")
                ))
            }
        }
        return AiProviderSettings(
            department = settings.optString("department", "chat").ifBlank { "chat" },
            preferredProvider = settings.optString("preferred_provider", "auto").ifBlank { "auto" },
            providers = providers,
            storageAvailable = response.optBoolean("settings_storage_available", false)
        )
    }

    fun saveAiProviderSettings(department: String, preferredProvider: String): JSONObject {
        require(department in setOf("chat", "coding")) { "AI department selection invalid hai." }
        val active = validSession()
        return requestAbsolute(
            URL(SupabaseConfig.CHAT_FUNCTION),
            JSONObject().put("action", "save_settings")
                .put("department", department)
                .put("preferred_provider", preferredProvider).toString(),
            active.accessToken,
            "POST"
        )
    }

    fun requestMedia(payload: JSONObject): JSONObject {
        val active = validSession()
        return requestAbsolute(URL(SupabaseConfig.MEDIA_FUNCTION), payload.toString(), active.accessToken, "POST")
    }

    private fun parseAndSave(result: JSONObject): AuthSession {
        val access = result.optString("access_token")
        val refresh = result.optString("refresh_token")
        val user = result.optJSONObject("user") ?: JSONObject()
        val id = user.optString("id")
        if (access.isBlank() || refresh.isBlank() || id.isBlank()) {
            throw IllegalStateException(result.optString("msg").ifBlank {
                result.optString("message").ifBlank { "Supabase session nahi mili. Email confirmation settings check karein." }
            })
        }
        val session = AuthSession(access, refresh, user.optString("email").takeIf { it.isNotBlank() }, id,
            System.currentTimeMillis() / 1000 + result.optLong("expires_in", 3600))
        val saved = JSONObject().put("access", session.accessToken).put("refresh", session.refreshToken)
            .put("email", session.email ?: "").put("user_id", session.userId).put("expires_at", session.expiresAt)
        prefs.edit().putString("session_blob", secureStore.encrypt(saved.toString())).apply()
        return session
    }

    private fun requestJson(path: String, body: JSONObject, method: String, bearer: String? = null): JSONObject =
        requestAbsolute(URL(base + path), body.toString(), bearer, method)

    private fun requestAbsolute(url: URL, body: String, bearer: String?, method: String): JSONObject {
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 12000
            readTimeout = 50000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("apikey", SupabaseConfig.PUBLISHABLE_KEY)
            if (bearer != null) setRequestProperty("Authorization", "Bearer $bearer")
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(text) }.getOrElse { JSONObject() }
            if (code !in 200..299) {
                val serverCode = json.optString("error_code").ifBlank {
                    json.optString("code").ifBlank { json.optString("error") }
                }
                throw SupabaseHttpException(code, serverCode, mapAuthError(code, json))
            }
            return json
        } catch (e: java.net.UnknownHostException) {
            throw SupabaseNetworkException("Internet band hai. Connection check karke dobara koshish karein.", e)
        } catch (e: java.net.SocketTimeoutException) {
            throw SupabaseNetworkException("Server ka jawab der se aa raha hai. Dobara koshish karein.", e)
        } finally {
            connection.disconnect()
        }
    }

    private fun mapAuthError(code: Int, json: JSONObject): String {
        val raw = json.optString("msg").ifBlank { json.optString("message").ifBlank { json.optString("error_description").ifBlank { json.optString("error") } } }
        return when {
            code == 400 && (raw.contains("credentials", true) || raw.contains("password", true)) -> "Email ya password ghalat hai."
            code == 429 -> raw.ifBlank { "Bohat zyada koshishen ho gayi hain. Kuch dair baad dobara try karein." }
            code == 401 -> "Login session expire ho gaya. Dobara sign in karein."
            // Keep safe Edge Function diagnostics visible (for example, a missing AI provider secret).
            raw.isNotBlank() -> raw
            code >= 500 -> "Supabase server filhaal jawab nahi de raha (HTTP $code). Thori dair baad dobara koshish karein."
            else -> "Request poori nahi hui (error $code). Dobara koshish karein."
        }
    }

    private fun randomUrlToken(size: Int): String {
        val bytes = ByteArray(size)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }
}

private class SecureTokenStore {
    private val alias = "VEXORA_AUTH_AES_KEY"
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }
    fun encrypt(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
    }
    fun decrypt(value: String): String {
        val all = Base64.decode(value, Base64.NO_WRAP)
        val iv = all.copyOfRange(0, 12)
        val encrypted = all.copyOfRange(12, all.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(encrypted), Charsets.UTF_8)
    }
}
