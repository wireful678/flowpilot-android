package com.example.automation.runtime

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.automation.R
import com.example.automation.model.AutomationAction
import com.example.automation.model.AutomationTask
import com.example.automation.model.DelayAction
import com.example.automation.model.HttpRequestAction
import com.example.automation.model.IfElseCondition
import com.example.automation.model.LaunchAppAction
import com.example.automation.model.SendNotificationAction
import com.example.automation.model.TelegramMessageAction
import com.example.automation.model.UiClickAction
import com.example.automation.service.AutomationAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

class AutomationRunner(private val context: Context) {
    suspend fun run(task: AutomationTask, cause: String): String {
        val variables = mutableMapOf("trigger" to cause, "taskId" to task.id)
        executeActions(task.actions, variables)
        return variables.entries.joinToString("\n") { (key, value) -> "$key=$value" }.take(2000)
    }

    private suspend fun executeActions(actions: List<AutomationAction>, variables: MutableMap<String, String>) {
        for (action in actions) {
            when (action) {
                is HttpRequestAction -> {
                    val response = request(action, variables)
                    variables[action.outputVariable] = response
                }
                is SendNotificationAction -> notify(
                    substitute(action.title, variables),
                    substitute(action.message, variables),
                )
                is TelegramMessageAction -> {
                    val body = substitute(action.message, variables)
                    val encoded = Uri.encode(body)
                    val endpoint = "https://api.telegram.org/bot${action.botToken}/sendMessage?chat_id=${Uri.encode(action.chatId)}&text=$encoded"
                    request(HttpRequestAction(endpoint), variables)
                }
                is LaunchAppAction -> {
                    val launch = context.packageManager.getLaunchIntentForPackage(action.packageName)
                        ?: error("No launchable app for package ${action.packageName}")
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(launch)
                }
                is UiClickAction -> {
                    check(AutomationAccessibilityService.clickText(substitute(action.text, variables))) {
                        "Enable FlowPilot Accessibility Service before using UI click actions"
                    }
                }
                is DelayAction -> delay(action.durationMillis.coerceIn(0, 600_000))
                is IfElseCondition -> {
                    val branch = if (variables[action.variable] == action.equals) action.whenTrue else action.whenFalse
                    executeActions(branch, variables)
                }
            }
        }
    }

    private suspend fun request(action: HttpRequestAction, variables: Map<String, String>): String =
        withContext(Dispatchers.IO) {
            val url = substitute(action.url, variables)
            require(url.startsWith("https://")) { "HTTP action URL must use HTTPS" }
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = action.method.uppercase()
                connectTimeout = 15_000
                readTimeout = 15_000
                action.headers.forEach { (key, value) -> setRequestProperty(key, substitute(value, variables)) }
            }
            try {
                if (action.body.isNotBlank() && action.method.uppercase() in setOf("POST", "PUT", "PATCH")) {
                    connection.doOutput = true
                    connection.outputStream.use { it.write(substitute(action.body, variables).toByteArray(Charsets.UTF_8)) }
                }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val content = stream?.bufferedReader()?.use { it.readText() }.orEmpty().take(5000)
                if (code !in 200..299) error("HTTP $code: $content")
                content
            } finally {
                connection.disconnect()
            }
        }

    private fun substitute(value: String, variables: Map<String, String>): String =
        Regex("\\{\\{([A-Za-z0-9_]+)}}").replace(value) { match ->
            variables[match.groupValues[1]] ?: ""
        }

    private fun notify(title: String, message: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel("automation_results", "Automation results", NotificationManager.IMPORTANCE_DEFAULT),
            )
        }
        manager.notify(
            (System.currentTimeMillis() % Int.MAX_VALUE).toInt(),
            NotificationCompat.Builder(context, "automation_results")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(message)
                .setAutoCancel(true)
                .build(),
        )
    }
}
