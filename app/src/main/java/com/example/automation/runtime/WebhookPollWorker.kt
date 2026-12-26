package com.example.automation.runtime

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import com.example.automation.data.AutomationDatabase
import com.example.automation.data.AutomationRepository
import com.example.automation.data.toTask
import com.example.automation.model.WebhookTrigger
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import java.net.HttpURLConnection
import java.net.URL

class WebhookPollWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val taskId = inputData.getString(KEY_TASK_ID) ?: return Result.failure()
        val dao = AutomationDatabase.get(applicationContext).automationDao()
        val task = dao.findTask(taskId)?.toTask() ?: return Result.success()
        if (!task.isActive) return Result.success()
        val trigger = task.trigger as? WebhookTrigger ?: return Result.success()
        val base = trigger.serverUrl.trimEnd('/')
        if (base.isBlank() || trigger.token.isBlank()) return Result.success()

        val pending = withContext(Dispatchers.IO) {
            http("$base/v1/hooks/pending", "GET", trigger.token)
        }
        Json.parseToJsonElement(pending).jsonArray.forEach { item ->
            val id = item.jsonObject["id"]?.jsonPrimitive?.content ?: error("Webhook item has no id")
            val payload = item.jsonObject["payload"]?.toString().orEmpty()
            val status = AutomationRepository(applicationContext).execute(task.id, "webhook:$payload")
            if (status.name == "SUCCESS") {
                withContext(Dispatchers.IO) {
                    http("$base/v1/hooks/$id/ack", "POST", trigger.token)
                }
            }
        }
        Result.success()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Log.e("FlowPilotWebhook", "Webhook poll failed", error)
        Result.retry()
    }

    private fun http(url: String, method: String, token: String): String {
        require(url.startsWith("https://")) { "Webhook server URL must use HTTPS" }
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.setRequestProperty("Authorization", "Bearer $token")
        connection.connectTimeout = 15_000
        connection.readTimeout = 15_000
        if (method == "POST") connection.doOutput = true
        return try {
            val code = connection.responseCode
            val content = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) error("Webhook server returned HTTP $code")
            content
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val KEY_TASK_ID = "taskId"
        fun input(taskId: String): Data = Data.Builder().putString(KEY_TASK_ID, taskId).build()
    }
}
