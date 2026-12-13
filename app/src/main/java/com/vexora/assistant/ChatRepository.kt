package com.vexora.assistant

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

data class ChatSummary(val id:String,val title:String,val updatedAt:String)
data class StoredMessage(val id:String,val chatId:String,val role:String,val content:String,val createdAt:String)
data class ChatAttachment(
    val id: String, val messageId: String, val mediaKind: String, val mimeType: String,
    val objectPath: String, val sizeBytes: Long, val widthPx: Int?, val heightPx: Int?,
    val signedUrl: String
)

class ChatRepository {
    private val base=SupabaseConfig.URL.trimEnd('/')
    fun listChats(session:AuthSession):List<ChatSummary> {
        val a=request("/rest/v1/chats?select=id,title,updated_at&order=updated_at.desc",null,session,"GET")
        return (0 until a.length()).map { val o=a.getJSONObject(it);ChatSummary(o.getString("id"),o.getString("title"),o.optString("updated_at")) }
    }
    fun createChat(session:AuthSession,title:String="New chat"):ChatSummary {
        val a=request("/rest/v1/chats?select=id,title,updated_at",JSONObject().put("user_id",session.userId).put("title",title),session,"POST")
        val o=a.optJSONObject(0)?:throw IllegalStateException("Nayi chat save nahi ho saki.")
        return ChatSummary(o.getString("id"),o.getString("title"),o.optString("updated_at"))
    }
    fun renameChat(session:AuthSession,id:String,title:String) {
        request("/rest/v1/chats?id=eq.$id",JSONObject().put("title",title.trim()).put("updated_at",Instant.now().toString()),session,"PATCH")
    }
    fun deleteChat(session:AuthSession,id:String) {
        request("/rest/v1/chats?id=eq.$id",null,session,"DELETE")
    }
    fun listMessages(session:AuthSession,chatId:String):List<StoredMessage> {
        val a=request("/rest/v1/messages?select=id,chat_id,role,content,created_at&chat_id=eq.$chatId&order=created_at.asc",null,session,"GET")
        return (0 until a.length()).map { val o=a.getJSONObject(it);StoredMessage(o.getString("id"),o.getString("chat_id"),o.getString("role"),o.getString("content"),o.optString("created_at")) }
    }
    fun listMediaAttachments(session: AuthSession, chatId: String, continuity: com.vexora.assistant.core.continuity.DeviceContinuityRepository): Map<String, List<ChatAttachment>> {
        val deviceId = continuity.register(session)
        val encodedChat = java.net.URLEncoder.encode(chatId, Charsets.UTF_8.name())
        val rows = request(
            "/rest/v1/message_attachments?select=id,message_id,media_kind,mime_type,object_path,size_bytes,width_px,height_px,messages!inner(chat_id)&messages.chat_id=eq.$encodedChat&order=created_at.asc",
            null, session, "GET", deviceId
        )
        val result = linkedMapOf<String, MutableList<ChatAttachment>>()
        for (index in 0 until rows.length()) {
            val row = rows.optJSONObject(index) ?: continue
            val path = row.optString("object_path")
            val signedUrl = continuity.createPrivateMediaUrl(session, path, 300).optString("signed_url")
            if (signedUrl.isBlank()) continue
            val messageId = row.getString("message_id")
            result.getOrPut(messageId) { mutableListOf() }.add(
                ChatAttachment(
                    id = row.getString("id"), messageId = messageId,
                    mediaKind = row.optString("media_kind"), mimeType = row.optString("mime_type"),
                    objectPath = path, sizeBytes = row.optLong("size_bytes"),
                    widthPx = if (row.isNull("width_px")) null else row.optInt("width_px"),
                    heightPx = if (row.isNull("height_px")) null else row.optInt("height_px"),
                    signedUrl = signedUrl
                )
            )
        }
        return result
    }
    fun addMessageReturningId(session: AuthSession, chatId: String, role: String, content: String): String {
        val rows = request(
            "/rest/v1/messages?select=id",
            JSONObject().put("chat_id", chatId).put("user_id", session.userId).put("role", role).put("content", content),
            session, "POST"
        )
        return rows.optJSONObject(0)?.optString("id")?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Message ID save nahi hui.")
    }

    fun addAttachment(
        session: AuthSession,
        continuity: com.vexora.assistant.core.continuity.DeviceContinuityRepository,
        messageId: String,
        mediaKind: String,
        mimeType: String,
        objectPath: String,
        sizeBytes: Long
    ) {
        require(mediaKind in setOf("image", "video", "file")) { "Unsupported chat attachment type." }
        require(sizeBytes in 1..104857600) { "Attachment 100 MB se chhoti honi chahiye." }
        val deviceId = continuity.register(session)
        request(
            "/rest/v1/message_attachments",
            JSONObject().put("message_id", messageId).put("user_id", session.userId)
                .put("media_kind", mediaKind).put("mime_type", mimeType)
                .put("object_path", objectPath).put("size_bytes", sizeBytes),
            session, "POST", deviceId
        )
    }

    fun addMessage(session:AuthSession,chatId:String,role:String,content:String) {
        request("/rest/v1/messages",JSONObject().put("chat_id",chatId).put("user_id",session.userId).put("role",role).put("content",content),session,"POST")
    }
    private fun request(path:String,body:JSONObject?,session:AuthSession,method:String,deviceId:String?=null):JSONArray {
        val c=(URL(base+path).openConnection() as HttpURLConnection).apply {
            requestMethod=method;connectTimeout=12000;readTimeout=25000
            setRequestProperty("apikey",SupabaseConfig.PUBLISHABLE_KEY)
            setRequestProperty("Authorization","Bearer "+session.accessToken)
            setRequestProperty("Accept","application/json")
            if (!deviceId.isNullOrBlank()) setRequestProperty("x-vexora-device-id", deviceId)
            if(body!=null){doOutput=true;setRequestProperty("Content-Type","application/json");setRequestProperty("Prefer","return=representation")}
        }
        try {
            if(body!=null)c.outputStream.use{it.write(body.toString().toByteArray(Charsets.UTF_8))}
            val code=c.responseCode
            val stream=if(code in 200..299)c.inputStream else c.errorStream
            val text=stream?.bufferedReader()?.use{it.readText()}.orEmpty()
            if(code !in 200..299) {
                if(code==401)throw IllegalStateException("Session expire ho gaya. Dobara login karein.")
                if(code==403)throw IllegalStateException("Aapko is chat ka access nahi hai.")
                if(code>=500)throw IllegalStateException("Database server mein masla hai. Dobara koshish karein.")
                throw IllegalStateException("Chat save/load nahi hui. ($code)")
            }
            return if(text.isBlank())JSONArray() else JSONArray(text)
        } catch(e:java.net.UnknownHostException){throw IllegalStateException("Internet band hai. Connection check karein.")}
        catch(e:java.net.SocketTimeoutException){throw IllegalStateException("Database ka jawab der se aa raha hai. Dobara try karein.")}
        finally{c.disconnect()}
    }
}
