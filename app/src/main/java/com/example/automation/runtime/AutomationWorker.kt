package com.example.automation.runtime

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import android.util.Log
import kotlinx.coroutines.CancellationException
import com.example.automation.data.AutomationDatabase
import com.example.automation.data.AutomationRepository
import com.example.automation.data.toTask
import com.example.automation.model.ScheduleTrigger

class AutomationWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val taskId = inputData.getString(KEY_TASK_ID) ?: return Result.failure()
        return try {
            val dao = AutomationDatabase.get(applicationContext).automationDao()
            val task = dao.findTask(taskId)?.toTask() ?: return Result.success()
            if (task.isActive) {
                AutomationRepository(applicationContext).execute(taskId, inputData.getString(KEY_CAUSE) ?: "worker")
                val cron = (task.trigger as? ScheduleTrigger)?.cronExpression
                if (cron != null) AutomationScheduler(applicationContext).scheduleNextCron(taskId, cron)
            }
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.e("FlowPilotWorker", "Scheduled automation failed: $taskId", error)
            Result.retry()
        }
    }

    companion object {
        const val KEY_TASK_ID = "taskId"
        private const val KEY_CAUSE = "cause"
        fun input(taskId: String, cause: String): Data =
            Data.Builder().putString(KEY_TASK_ID, taskId).putString(KEY_CAUSE, cause).build()
    }
}
