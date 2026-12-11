package com.vexora.assistant.core.continuity

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.vexora.assistant.AuthSession
import com.vexora.assistant.SupabaseConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.crypto.KeyGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object ContinuityPayloadPolicy {
    private val kinds = setOf("note", "command", "link", "image", "voice", "video", "media")
    private val sensitive = Regex("""(?:password|passcode|secret(?: key)?|api key|otp|cvv|cvc)\s*[:=]\s*\S+|\b\d{12,19}\b""", RegexOption.IGNORE_CASE)

    fun payload(kind: String, value: String): Map<String, String> {
        require(kind in kinds) { "Unsupported handoff type." }
        val clean = value.trim()
        require(clean.isNotEmpty() && clean.length <= 4000) { "Drop content is empty or too large." }
        require(!sensitive.containsMatchIn(clean)) { "Sensitive credentials cannot be sent through Drop." }
        return if (kind in setOf("link", "image", "voice", "video", "media")) {
            val uri = java.net.URI(clean)
            require(uri.scheme.equals("https", true) && !uri.host.isNullOrBlank()) { "Handoff media must use an HTTPS URL." }
            mapOf("url" to uri.toASCIIString())
        } else {
            require(clean.length <= if (kind == "command") 2000 else 4000) { "Drop content is too large." }
            mapOf("text" to clean)
        }
    }
}

class DeviceContinuityRepository(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("vexora_continuity", Context.MODE_PRIVATE)
    private val base = SupabaseConfig.URL.trimEnd('/')
    private val deviceId: String = prefs.getString("device_id", null) ?: UUID.randomUUID().toString().also {
        prefs.edit().putString("device_id", it).apply()
    }
    private val queueCipher = ContinuityQueueCipher()
    private val privateMediaStorage = PrivateMediaStorage()

    fun register(session: AuthSession): String {
        val body = JSONArray().put(JSONObject()
            .put("user_id", session.userId)
            .put("device_id", deviceId)
            .put("label", android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL.take(60))
            .put("platform", "android")
            .put("last_seen_at", Instant.now().toString()))
        val rows = JSONArray(request(session, "/rest/v1/continuity_devices?on_conflict=user_id,device_id", "POST", body.toString(),
            "resolution=merge-duplicates,return=representation"))
        val registered = rows.optJSONObject(0) ?: throw IOException("Device registration returned no row.")
        if (!registered.isNull("revoked_at")) throw IllegalStateException("This device was revoked. Pair it again from an active device.")
        return deviceId
    }

    fun uploadPrivateMedia(session: AuthSession, bytes: ByteArray, mimeType: String): JSONObject {
        register(session)
        return try {
            privateMediaStorage.upload(session, deviceId, bytes, mimeType)
        } catch (error: IOException) {
            val kind = when {
                mimeType.startsWith("image/") -> "image"
                mimeType.startsWith("audio/") -> "voice"
                mimeType.startsWith("video/") -> "video"
                else -> throw IllegalArgumentException("Unsupported private media type.")
            }
            val queue = readPrivateMediaQueue()
            val queuedBytes = (0 until queue.length()).sumOf { index ->
                File(appContext.filesDir, queue.optJSONObject(index)?.optString("file_name").orEmpty()).length()
            }
            if (queue.length() >= 20 || queuedBytes + bytes.size > 200L * 1024L * 1024L) {
                throw IOException("Encrypted offline media queue is full (20 files / 200 MB maximum).")
            }
            val id = UUID.randomUUID().toString()
            val file = File(appContext.filesDir, "vexora-private-media-$id.enc")
            file.writeBytes(queueCipher.encryptBytes(bytes))
            queue.put(JSONObject().put("id", id).put("user_id", session.userId)
                .put("device_id", deviceId).put("kind", kind).put("mime_type", mimeType)
                .put("file_name", file.name).put("queued_at", Instant.now().toString()))
            writePrivateMediaQueue(queue)
            JSONObject().put("queued", true).put("kind", kind).put("mime_type", mimeType)
        }
    }

    fun flushOfflinePrivateMedia(session: AuthSession): Int {
        register(session)
        val pending = readPrivateMediaQueue()
        val remaining = JSONArray()
        var uploaded = 0
        for (index in 0 until pending.length()) {
            val item = pending.optJSONObject(index) ?: continue
            if (item.optString("user_id") != session.userId || item.optString("device_id") != deviceId) {
                remaining.put(item)
                continue
            }
            val file = File(appContext.filesDir, item.optString("file_name"))
            if (!file.isFile) continue
            try {
                val bytes = queueCipher.decryptBytes(file.readBytes())
                val mime = item.getString("mime_type")
                val kind = item.getString("kind")
                val objectPath = item.optString("object_path").ifBlank {
                    privateMediaStorage.upload(session, deviceId, bytes, mime).getString("object_path")
                        .also { item.put("object_path", it) }
                }
                sendPrivateMediaDrop(session, kind, objectPath, mime)
                file.delete()
                uploaded++
            } catch (error: IOException) {
                remaining.put(item)
            }
        }
        writePrivateMediaQueue(remaining)
        return uploaded
    }

    private fun readPrivateMediaQueue(): JSONArray = runCatching {
        JSONArray(prefs.getString("offline_media_queue", "[]"))
    }.getOrElse { JSONArray() }

    private fun writePrivateMediaQueue(queue: JSONArray) {
        check(prefs.edit().putString("offline_media_queue", queue.toString()).commit()) {
            "Could not persist offline media queue metadata."
        }
    }

    fun sendPrivateMediaDrop(session: AuthSession, kind: String, objectPath: String, mimeType: String): Boolean {
        require(kind in setOf("image", "voice", "video")) { "Unsupported private media Drop type." }
        val pathParts = PrivateMediaPathPolicy.validate(session.userId, objectPath)
        require(pathParts[1] == deviceId) { "Private media must be shared by the device that uploaded it." }
        val row = JSONObject().put("id", UUID.randomUUID().toString())
            .put("user_id", session.userId).put("source_device_id", deviceId)
            .put("kind", kind)
            .put("payload", JSONObject().put("object_path", objectPath).put("mime_type", mimeType))
        return try {
            register(session)
            request(session, "/rest/v1/continuity_drop_items?on_conflict=id", "POST",
                JSONArray().put(row).toString(), "resolution=ignore-duplicates,return=minimal")
            true
        } catch (error: IOException) {
            enqueue(row)
            true
        }
    }

    fun createPrivateMediaUrl(session: AuthSession, objectPath: String, expiresInSeconds: Int = 300): JSONObject {
        register(session)
        return privateMediaStorage.createSignedUrl(session, objectPath, deviceId, expiresInSeconds)
    }

    fun downloadPrivateMedia(session: AuthSession, objectPath: String): ByteArray {
        register(session)
        return privateMediaStorage.download(session, objectPath, deviceId)
    }

    fun createPairingCode(session: AuthSession): Pair<String, Long> {
        register(session)
        val code = randomCode()
        val expires = System.currentTimeMillis() + 5 * 60_000L
        val row = JSONArray().put(JSONObject()
            .put("user_id", session.userId)
            .put("source_device_id", deviceId)
            .put("code_hash", sha256(code))
            .put("expires_at", Instant.ofEpochMilli(expires).toString()))
        request(session, "/rest/v1/continuity_pairing_sessions", "POST", row.toString(), "return=minimal")
        return code to expires
    }

    fun pairWithCode(session: AuthSession, rawCode: String): Boolean {
        register(session)
        val code = rawCode.trim().uppercase().replace(" ", "")
        require(code.matches(Regex("[A-Z0-9]{10}"))) { "Enter the 10-character pairing code." }
        val rows = JSONArray(request(session,
            "/rest/v1/continuity_pairing_sessions?select=id,user_id,source_device_id,expires_at,consumed_at&code_hash=eq.${sha256(code)}&limit=1",
            "GET"))
        if (rows.length() != 1) return false
        val invite = rows.getJSONObject(0)
        if (invite.optString("user_id") != session.userId || invite.has("consumed_at") && !invite.isNull("consumed_at")) return false
        if (Instant.parse(invite.getString("expires_at")).toEpochMilli() <= System.currentTimeMillis()) return false
        val update = JSONObject().put("consumed_at", Instant.now().toString()).put("paired_device_id", deviceId)
        val result = JSONArray(request(session,
            "/rest/v1/continuity_pairing_sessions?id=eq.${invite.getString("id")}&consumed_at=is.null&select=id",
            "PATCH", update.toString(), "return=representation"))
        return result.length() == 1
    }

    /** Returns true when sent or safely queued for replay after connectivity returns. */
    fun sendDrop(session: AuthSession, kind: String, value: String, targetDeviceId: String? = null): Boolean {
        val payload = JSONObject().apply { ContinuityPayloadPolicy.payload(kind, value).forEach { (key, content) -> put(key, content) } }
        val row = JSONObject().put("id", UUID.randomUUID().toString())
            .put("user_id", session.userId).put("source_device_id", deviceId)
            .put("kind", kind).put("payload", payload)
        if (targetDeviceId != null) row.put("target_device_id", targetDeviceId)
        return try {
            register(session)
            request(session, "/rest/v1/continuity_drop_items?on_conflict=id", "POST", JSONArray().put(row).toString(), "resolution=ignore-duplicates,return=minimal")
            true
        } catch (error: IOException) {
            enqueue(row)
            true
        }
    }

    fun flushOfflineDrops(session: AuthSession): Int {
        register(session)
        val pending = readQueue()
        val remaining = JSONArray()
        var sent = 0
        for (index in 0 until pending.length()) {
            val row = pending.optJSONObject(index) ?: continue
            if (row.optString("user_id") != session.userId || row.optString("source_device_id") != deviceId) continue
            try {
                request(session, "/rest/v1/continuity_drop_items?on_conflict=id", "POST", JSONArray().put(row).toString(), "resolution=ignore-duplicates,return=minimal")
                sent++
            } catch (error: IOException) {
                remaining.put(row)
            }
        }
        writeQueue(remaining)
        return sent
    }

    fun inbox(session: AuthSession): JSONArray {
        register(session)
        val id = URLEncoder.encode(deviceId, Charsets.UTF_8.name())
        val query = "?select=id,source_device_id,kind,payload,created_at,expires_at&deleted_at=is.null&delivered_at=is.null&expires_at=gt.${URLEncoder.encode(Instant.now().toString(), Charsets.UTF_8.name())}&or=(target_device_id.is.null,target_device_id.eq.$id)&source_device_id=neq.$id&order=created_at.desc&limit=50"
        return JSONArray(request(session, "/rest/v1/continuity_drop_items$query", "GET"))
    }

    fun markDelivered(session: AuthSession, itemId: String) {
        request(session, "/rest/v1/continuity_drop_items?id=eq.${URLEncoder.encode(itemId, Charsets.UTF_8.name())}",
            "PATCH", JSONObject().put("delivered_at", Instant.now().toString()).toString(), "return=minimal")
    }

    fun devices(session: AuthSession): JSONArray {
        register(session)
        return JSONArray(request(session,
            "/rest/v1/continuity_devices?select=device_id,label,platform,last_seen_at,revoked_at&revoked_at=is.null&device_id=neq.${URLEncoder.encode(deviceId, Charsets.UTF_8.name())}&order=last_seen_at.desc&limit=20",
            "GET"))
    }

    fun revokeDevice(session: AuthSession, targetDeviceId: String) {
        require(targetDeviceId.isNotBlank() && targetDeviceId != deviceId) { "Cannot revoke this device." }
        request(session, "/rest/v1/rpc/revoke_continuity_device", "POST",
            JSONObject().put("p_target_device_id", targetDeviceId).toString())
    }

    fun requestRemoteAction(session: AuthSession, targetDeviceId: String, actionName: String, arguments: JSONObject = JSONObject()): String {
        require(targetDeviceId.isNotBlank() && targetDeviceId != deviceId) { "Choose another paired device." }
        val activeDevices = devices(session)
        require((0 until activeDevices.length()).any { activeDevices.optJSONObject(it)?.optString("device_id") == targetDeviceId }) {
            "Target device is not active or has been revoked."
        }
        require(actionName in setOf("open_app", "read_screen", "tap_text", "type_text", "navigate_back", "scroll_forward")) { "Unsupported remote action." }
        val rows = JSONArray(request(session, "/rest/v1/continuity_remote_actions", "POST",
            JSONArray().put(JSONObject().put("user_id", session.userId).put("source_device_id", deviceId)
                .put("target_device_id", targetDeviceId).put("action_name", actionName).put("arguments", arguments)).toString(),
            "return=representation"))
        return rows.optJSONObject(0)?.optString("id").orEmpty()
    }

    fun latestSessionState(session: AuthSession): JSONObject? {
        register(session)
        return JSONArray(request(session,
            "/rest/v1/continuity_session_snapshots?select=active_chat_id,mood,messages,media_history,updated_at,version&user_id=eq.${session.userId}&limit=1",
            "GET")).optJSONObject(0)
    }

    fun syncSessionState(session: AuthSession, activeChatId: String?, messages: JSONArray, mood: String? = null) {
        register(session)
        val existing = JSONArray(request(session,
            "/rest/v1/continuity_session_snapshots?select=mood&user_id=eq.${session.userId}&limit=1", "GET"))
        val storedMood = existing.optJSONObject(0)?.optString("mood")?.takeIf { it.isNotBlank() } ?: "jarvis"
        val body = JSONObject()
            .put("p_device_id", deviceId)
            .put("p_active_chat_id", activeChatId ?: JSONObject.NULL)
            .put("p_mood", mood?.takeIf { it.isNotBlank() } ?: storedMood)
            .put("p_messages", messages)
            .put("p_media_history", JSONArray())
        request(session, "/rest/v1/rpc/sync_continuity_session_state", "POST", body.toString())
    }

    fun pendingRemoteActions(session: AuthSession): JSONArray {
        register(session)
        val id = URLEncoder.encode(deviceId, Charsets.UTF_8.name())
        val now = URLEncoder.encode(Instant.now().toString(), Charsets.UTF_8.name())
        return JSONArray(request(session,
            "/rest/v1/continuity_remote_actions?select=id,source_device_id,action_name,arguments,created_at,expires_at&target_device_id=eq.$id&status=eq.pending&expires_at=gt.$now&order=created_at.asc&limit=20",
            "GET"))
    }

    /** Call only after RemoteActionCoordinator has completed local Step 7 approval and execution. */
    fun completeRemoteAction(session: AuthSession, actionId: String, result: RemoteActionResult) {
        val status = when (result) {
            is RemoteActionResult.Executed -> "executed"
            is RemoteActionResult.Rejected -> "rejected"
            is RemoteActionResult.Expired -> "expired"
            is RemoteActionResult.WrongDevice, is RemoteActionResult.Unsupported, is RemoteActionResult.Replay -> "rejected"
            is RemoteActionResult.Failed -> "failed"
        }
        val summary = when (result) {
            is RemoteActionResult.Executed -> result.summary
            is RemoteActionResult.Failed -> result.reason
            else -> status
        }.take(300)
        request(session, "/rest/v1/continuity_remote_actions?id=eq.${URLEncoder.encode(actionId, Charsets.UTF_8.name())}",
            "PATCH", JSONObject().put("status", status).put("completed_at", Instant.now().toString())
                .put("result_summary", summary).toString(), "return=minimal")
    }

    suspend fun dispatchPendingRemoteActions(
        session: AuthSession,
        coordinator: RemoteActionCoordinator,
        approval: LocalStep7Approval,
        replayGuard: RemoteActionReplayGuard,
        executor: ApprovedRemoteActionExecutor
    ): Int {
        val pending = withContext(Dispatchers.IO) { pendingRemoteActions(session) }
        var handled = 0
        for (index in 0 until pending.length()) {
            val row = pending.optJSONObject(index) ?: continue
            val envelope = RemoteActionEnvelope(
                id = row.getString("id"),
                targetDeviceId = deviceId,
                actionName = row.getString("action_name"),
                argumentsJson = row.optJSONObject("arguments")?.toString() ?: "{}",
                expiresAtEpochMillis = Instant.parse(row.getString("expires_at")).toEpochMilli()
            )
            val result = coordinator.dispatch(envelope, deviceId, approval, replayGuard, executor)
            withContext(Dispatchers.IO) { completeRemoteAction(session, envelope.id, result) }
            handled++
        }
        return handled
    }

    private fun enqueue(row: JSONObject) {
        val queue = readQueue()
        if (queue.length() >= 50) throw IOException("Offline Drop queue is full.")
        queue.put(row)
        writeQueue(queue)
    }

    private fun readQueue(): JSONArray = runCatching {
        val blob = prefs.getString("offline_queue_blob", null) ?: return JSONArray()
        JSONArray(queueCipher.decrypt(blob))
    }.getOrElse { JSONArray() }

    private fun writeQueue(queue: JSONArray) {
        check(prefs.edit().putString("offline_queue_blob", queueCipher.encrypt(queue.toString())).commit()) {
            "Could not persist the encrypted offline Drop queue."
        }
    }

    private fun request(session: AuthSession, path: String, method: String, body: String? = null, prefer: String? = null): String {
        val connection = (URL(base + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 12_000
            readTimeout = 20_000
            setRequestProperty("apikey", SupabaseConfig.PUBLISHABLE_KEY)
            setRequestProperty("Authorization", "Bearer ${session.accessToken}")
            setRequestProperty("x-vexora-device-id", deviceId)
            setRequestProperty("Content-Type", "application/json")
            if (prefer != null) setRequestProperty("Prefer", prefer)
            if (body != null) doOutput = true
        }
        try {
            if (body != null) connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) throw IllegalStateException("Continuity request failed ($status).")
            return response
        } finally {
            connection.disconnect()
        }
    }

    private fun randomCode(): String {
        val alphabet = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        val random = SecureRandom()
        val code = StringBuilder(10)
        while (code.length < 10) {
            val bytes = ByteArray(16)
            random.nextBytes(bytes)
            for (byte in bytes) {
                val value = byte.toInt() and 0xff
                if (value < 252) code.append(alphabet[value % alphabet.length])
                if (code.length == 10) break
            }
        }
        return code.toString()
    }

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    private class ContinuityQueueCipher {
        private val alias = "VEXORA_CONTINUITY_QUEUE_AES"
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
            return Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        }
        fun encryptBytes(value: ByteArray): ByteArray {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            return cipher.iv + cipher.doFinal(value)
        }
        fun decryptBytes(value: ByteArray): ByteArray {
            require(value.size > 12) { "Encrypted offline media is invalid." }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, value.copyOfRange(0, 12)))
            return cipher.doFinal(value.copyOfRange(12, value.size))
        }
        fun decrypt(value: String): String {
            val bytes = Base64.decode(value, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            return String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8)
        }
    }
}
