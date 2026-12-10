package com.vexora.assistant

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

data class ChatSummary(val id:String,val title:String,val updatedAt:String)
data class StoredMessage(val id:String,val chatId:String,val role:String,val content:String,val createdAt:String)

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
    fun addMessage(session:AuthSession,chatId:String,role:String,content:String) {
        request("/rest/v1/messages",JSONObject().put("chat_id",chatId).put("user_id",session.userId).put("role",role).put("content",content),session,"POST")
    }
    private fun request(path:String,body:JSONObject?,session:AuthSession,method:String):JSONArray {
        val c=(URL(base+path).openConnection() as HttpURLConnection).apply {
            requestMethod=method;connectTimeout=12000;readTimeout=25000
            setRequestProperty("apikey",SupabaseConfig.PUBLISHABLE_KEY)
            setRequestProperty("Authorization","Bearer "+session.accessToken)
            setRequestProperty("Accept","application/json")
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
