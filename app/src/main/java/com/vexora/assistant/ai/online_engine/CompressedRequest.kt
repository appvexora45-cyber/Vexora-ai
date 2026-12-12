package com.vexora.assistant.ai.online_engine

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

/** Compact UTF-8 JSON compressed with gzip. The Edge Function must accept Content-Encoding: gzip. */
data class CompressedRequest(
    val body: ByteArray,
    val contentType: String = "application/json; charset=utf-8",
    val contentEncoding: String = "gzip"
) {
    val compressedBytes: Int get() = body.size
    companion object {
        fun from(json: JSONObject): CompressedRequest {
            val output = ByteArrayOutputStream()
            GZIPOutputStream(output).use { it.write(json.toString().toByteArray(Charsets.UTF_8)) }
            return CompressedRequest(output.toByteArray())
        }
        fun compactObject(block: JSONObject.() -> Unit): JSONObject = JSONObject().apply(block)
        fun compactArray(values: Iterable<String>): JSONArray = JSONArray().apply { values.forEach(::put) }
    }
}
