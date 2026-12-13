package com.vexora.assistant.core.continuity

import com.vexora.assistant.AuthSession
import com.vexora.assistant.SupabaseConfig
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.util.UUID

internal object PrivateMediaPathPolicy {
    fun validate(userId: String, objectPath: String): List<String> {
        val parts = objectPath.split("/")
        require(parts.size == 3 && parts[0] == userId) { "Media object does not belong to the signed-in user." }
        require(parts[1].matches(Regex("[A-Za-z0-9_-]{1,128}")) &&
            parts[2].matches(Regex("[A-Za-z0-9_.-]{1,128}")) &&
            parts[2] != "." && parts[2] != "..") { "Private media object path is invalid." }
        return parts
    }
}

/** Authenticated binary Storage access. The Storage RLS policy is the final owner/device gate. */
class PrivateMediaStorage(
    private val baseUrl: String = SupabaseConfig.URL.trimEnd('/'),
    private val publishableKey: String = SupabaseConfig.PUBLISHABLE_KEY,
    private val bucket: String = "vexora-private-media"
) {
    private val maxBytes = 100 * 1024 * 1024
    private val extensions = mapOf(
        "image/jpeg" to "jpg", "image/png" to "png", "image/webp" to "webp",
        "audio/webm" to "webm", "audio/mp4" to "m4a", "audio/mpeg" to "mp3",
        "video/mp4" to "mp4", "video/webm" to "webm",
        "application/pdf" to "pdf", "text/plain" to "txt",
        "application/msword" to "doc",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx",
        "application/vnd.ms-excel" to "xls",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "xlsx",
        "application/vnd.ms-powerpoint" to "ppt",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation" to "pptx"
    )

    fun upload(session: AuthSession, deviceId: String, bytes: ByteArray, mimeType: String): JSONObject {
        require(bytes.isNotEmpty() && bytes.size <= maxBytes) { "Media must be between 1 byte and 100 MB." }
        val extension = extensions[mimeType] ?: throw IllegalArgumentException("Unsupported private media type.")
        require(deviceId.matches(Regex("[A-Za-z0-9_-]{1,128}"))) { "Device id is invalid." }
        val objectPath = "${session.userId}/$deviceId/${UUID.randomUUID()}.$extension"
        requestBinary(session, deviceId, "/storage/v1/object/$bucket/$objectPath", "POST", mimeType, bytes)
        val signed = runCatching { createSignedUrl(session, objectPath, deviceId, 300) }.getOrNull()
        return JSONObject()
            .put("bucket", bucket)
            .put("object_path", objectPath)
            .put("mime_type", mimeType)
            .put("size", bytes.size)
            .put("signed_url", signed?.optString("signed_url").orEmpty())
            .put("expires_at", signed?.optString("expires_at").orEmpty())
    }

    fun createSignedUrl(session: AuthSession, objectPath: String, deviceId: String, expiresInSeconds: Int = 300): JSONObject {
        PrivateMediaPathPolicy.validate(session.userId, objectPath)
        val ttl = expiresInSeconds.coerceIn(60, 900)
        val body = JSONObject().put("expiresIn", ttl).toString()
        val response = requestJson(session, deviceId, "/storage/v1/object/sign/$bucket/$objectPath", "POST", body)
        val raw = response.optString("signedURL").ifBlank { response.optString("signedUrl") }
        require(raw.isNotBlank()) { "Supabase Storage did not return a signed URL." }
        val signedUrl = URL(URL(baseUrl), raw)
        require(signedUrl.protocol == "https" && signedUrl.host == URL(baseUrl).host) {
            "Supabase Storage returned an unexpected signed URL origin."
        }
        return JSONObject()
            .put("signed_url", signedUrl.toString())
            .put("expires_at", Instant.now().plusSeconds(ttl.toLong()).toString())
    }

    fun download(session: AuthSession, objectPath: String, deviceId: String): ByteArray {
        PrivateMediaPathPolicy.validate(session.userId, objectPath)
        return requestBinary(session, deviceId, "/storage/v1/object/authenticated/$bucket/$objectPath", "GET", null, null)
    }

    private fun requestJson(session: AuthSession, deviceId: String, path: String, method: String, body: String): JSONObject {
        val connection = openConnection(session, deviceId, path, method, "application/json")
        try {
            connection.doOutput = true
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val text = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) throw IllegalStateException("Private media Storage request failed ($status).")
            return JSONObject(text)
        } finally { connection.disconnect() }
    }

    private fun requestBinary(session: AuthSession, deviceId: String, path: String, method: String, mimeType: String?, bytes: ByteArray?): ByteArray {
        val connection = openConnection(session, deviceId, path, method, mimeType ?: "application/octet-stream")
        try {
            if (bytes != null) {
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.setRequestProperty("x-upsert", "false")
                connection.outputStream.use { it.write(bytes) }
            }
            val status = connection.responseCode
            if (status !in 200..299) throw IllegalStateException("Private media Storage request failed ($status).")
            if (method == "POST") return ByteArray(0)
            val output = ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > maxBytes) throw IOException("Downloaded media exceeds the 100 MB limit.")
                    output.write(buffer, 0, count)
                }
            }
            return output.toByteArray()
        } finally { connection.disconnect() }
    }

    private fun openConnection(session: AuthSession, deviceId: String, path: String, method: String, contentType: String) =
        (URL(baseUrl + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 60_000
            setRequestProperty("apikey", publishableKey)
            setRequestProperty("Authorization", "Bearer ${session.accessToken}")
            setRequestProperty("x-vexora-device-id", deviceId)
            setRequestProperty("Content-Type", contentType)
        }
}
