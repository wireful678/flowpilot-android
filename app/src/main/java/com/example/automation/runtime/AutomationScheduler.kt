package com.example.automation.runtime

import android.content.Context
import android.content.Intent
import android.app.AlarmManager
import android.app.PendingIntent
import android.os.Build
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.automation.model.AutomationTask
import com.example.automation.model.ScheduleTrigger
import com.example.automation.model.WebhookTrigger
import java.util.concurrent.TimeUnit

class AutomationScheduler(context: Context) {
    private val workManager = WorkManager.getInstance(context)

    fun schedule(task: AutomationTask) {
        cancel(task.id)
        if (!task.isActive) return
        when (val trigger = task.trigger) {
            is ScheduleTrigger -> {
                if (trigger.cronExpression != null) {
                    CronSchedule.next(trigger.cronExpression)
                    if (!scheduleExactCron(task.id, trigger.cronExpression)) {
                        enqueueCron(task.id, trigger.cronExpression, ExistingWorkPolicy.REPLACE)
                    }
                } else {
                    val minutes = trigger.intervalMinutes.coerceAtLeast(15)
                    val request = PeriodicWorkRequestBuilder<AutomationWorker>(minutes, TimeUnit.MINUTES)
                        .setInputData(AutomationWorker.input(task.id, "scheduled"))
                        .build()
                    workManager.enqueueUniquePeriodicWork(task.id, ExistingPeriodicWorkPolicy.UPDATE, request)
                }
            }
            is WebhookTrigger -> if (trigger.serverUrl.isNotBlank() && trigger.token.isNotBlank()) {
                val request = PeriodicWorkRequestBuilder<WebhookPollWorker>(15, TimeUnit.MINUTES)
                    .setInputData(WebhookPollWorker.input(task.id))
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build()
                workManager.enqueueUniquePeriodicWork("webhook_${task.id}", ExistingPeriodicWorkPolicy.UPDATE, request)
            }
            else -> Unit
        }
    }

    fun cancel(taskId: String) {
        workManager.cancelUniqueWork(taskId)
        workManager.cancelUniqueWork("cron_$taskId")
        workManager.cancelUniqueWork("webhook_$taskId")
        val alarmManager = appContext.getSystemService(AlarmManager::class.java)
        alarmManager.cancel(cronPendingIntent(taskId))
    }

    fun scheduleNextCron(taskId: String, cron: String) {
        if (!scheduleExactCron(taskId, cron)) enqueueCron(taskId, cron, ExistingWorkPolicy.APPEND_OR_REPLACE)
    }

    private val appContext = context.applicationContext

    private fun scheduleExactCron(taskId: String, cron: String): Boolean {
        val alarmManager = appContext.getSystemService(AlarmManager::class.java)
        if (Build.VERSION.SDK_INT >= 31 && !alarmManager.canScheduleExactAlarms()) return false
        val next = CronSchedule.next(cron)
        alarmManager.setExactAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            next.toInstant().toEpochMilli(),
            cronPendingIntent(taskId),
        )
        return true
    }

    private fun cronPendingIntent(taskId: String): PendingIntent =
        PendingIntent.getBroadcast(
            appContext,
            taskId.hashCode(),
            Intent(appContext, CronAlarmReceiver::class.java).putExtra(AutomationWorker.KEY_TASK_ID, taskId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun enqueueCron(taskId: String, cron: String, policy: ExistingWorkPolicy) {
        val next = CronSchedule.next(cron)
        val delayMillis = java.time.Duration.between(java.time.ZonedDateTime.now(), next).toMillis().coerceAtLeast(0)
        val request = OneTimeWorkRequestBuilder<AutomationWorker>()
            .setInputData(AutomationWorker.input(taskId, "cron"))
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .build()
        workManager.enqueueUniqueWork("cron_$taskId", policy, request)
    }
}
