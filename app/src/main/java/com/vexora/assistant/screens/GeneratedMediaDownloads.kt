package com.vexora.assistant.screens

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream

@android.annotation.TargetApi(Build.VERSION_CODES.Q)
fun saveGeneratedMediaToDownloads(context: Context, path: String, name: String, mime: String): Uri {
    require(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        "Direct Downloads saving ke liye Android 10 ya newer chahiye."
    }
    val file = File(path)
    require(file.isFile && file.length() > 0L) { "Generated media file ab available nahi hai." }
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, name)
        put(MediaStore.Downloads.MIME_TYPE, mime)
        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/VEXORA AI")
        put(MediaStore.Downloads.IS_PENDING, 1)
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        ?: throw IllegalStateException("Downloads folder mein file create nahi ho saki.")
    try {
        resolver.openOutputStream(uri)?.use { output ->
            FileInputStream(file).use { input -> input.copyTo(output) }
        } ?: throw IllegalStateException("Download output stream unavailable.")
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return uri
    } catch (error: Exception) {
        resolver.delete(uri, null, null)
        throw error
    }
}
