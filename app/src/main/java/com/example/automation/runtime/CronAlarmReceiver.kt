package com.example.automation.runtime

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.ExistingWorkPolicy

class CronAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getStringExtra(AutomationWorker.KEY_TASK_ID) ?: return
        val request = OneTimeWorkRequestBuilder<AutomationWorker>()
            .setInputData(AutomationWorker.input(taskId, "cron"))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("cron_run_$taskId", ExistingWorkPolicy.REPLACE, request)
    }
}
