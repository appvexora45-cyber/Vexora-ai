package com.vexora.assistant.plugins.memory

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.vexora.assistant.SupabaseClient

class MemorySyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val session = SupabaseClient(applicationContext).validSession()
        MemoryPlugin(applicationContext).sync(session)
        Result.success()
    } catch (_: java.net.UnknownHostException) {
        Result.retry()
    } catch (e: Exception) {
        if (e is java.net.SocketTimeoutException || e.message?.contains("Internet", true) == true) Result.retry()
        else Result.failure()
    }
}
