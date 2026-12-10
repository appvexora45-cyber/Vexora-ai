package com.vexora.assistant

import android.content.Context
import android.content.Intent
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class AuthSession(val accessToken: String, val refreshToken: String, val email: String?)

class SupabaseClient(private val context: Context) {
    private val prefs = context.getSharedPreferences("vexora_session", Context.MODE_PRIVATE)
    fun currentSession(): AuthSession? {
        val access = prefs.getString("access_token", null) ?: return null
        return AuthSession(access, prefs.getString("refresh_token", "") ?: "", prefs.getString("email", null))
    }
    fun saveOAuthCallback(uri: Uri): Boolean {
        val values = (uri.fragment ?: return false).split("&").mapNotNull {
            val p = it.split("=", limit = 2); if (p.size == 2) p[0] to Uri.decode(p[1]) else null
        }.toMap()
        val access = values["access_token"] ?: return false
        saveSession(AuthSession(access, values["refresh_token"] ?: "", values["email"]))
        return true
    }
    fun signIn(email: String, password: String) = authRequest("/auth/v1/token?grant_type=password", JSONObject().put("email", email).put("password", password))
    fun signUp(email: String, password: String) = authRequest("/auth/v1/signup", JSONObject().put("email", email).put("password", password))
    private fun authRequest(path: String, body: JSONObject): AuthSession {
        val result = request(URL(SupabaseConfig.URL + path), body.toString())
        val access = result.optString("access_token")
        if (access.isBlank()) throw IllegalStateException(result.optString("msg").ifBlank { result.optString("message").ifBlank { "No session returned. Check email confirmation settings." } })
        return AuthSession(access, result.optString("refresh_token"), result.optJSONObject("user")?.optString("email")).also(::saveSession)
    }
    fun startOAuth(provider: String) {
        val uri = Uri.parse(SupabaseConfig.URL + "/auth/v1/authorize").buildUpon()
            .appendQueryParameter("provider", provider).appendQueryParameter("redirect_to", SupabaseConfig.REDIRECT_URI).build()
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    fun sendChat(session: AuthSession, messages: List<Pair<String, String>>): String {
        val array = JSONArray()
        messages.forEach { (role, content) -> array.put(JSONObject().put("role", role).put("content", content)) }
        val body = JSONObject().put("agent_id", "main_assistant").put("response_language", "Urdu").put("messages", array)
        val result = request(URL(SupabaseConfig.CHAT_FUNCTION), body.toString(), session.accessToken)
        return result.optString("reply").takeIf { it.isNotBlank() } ?: throw IllegalStateException(result.optString("error", "AI response unavailable"))
    }
    fun signOut() { prefs.edit().clear().apply() }
    private fun saveSession(s: AuthSession) {
        prefs.edit().putString("access_token", s.accessToken).putString("refresh_token", s.refreshToken).putString("email", s.email).apply()
    }
    private fun request(url: URL, body: String, bearer: String? = null): JSONObject {
        val c = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; connectTimeout = 15000; readTimeout = 50000; doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("apikey", SupabaseConfig.PUBLISHABLE_KEY)
            if (bearer != null) setRequestProperty("Authorization", "Bearer $bearer")
        }
        return try {
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = if (text.isBlank()) JSONObject() else JSONObject(text)
            if (code !in 200..299) throw IllegalStateException(json.optString("msg").ifBlank { json.optString("message").ifBlank { json.optString("error_description").ifBlank { "Request failed ($code)" } } })
            json
        } finally { c.disconnect() }
    }
}
