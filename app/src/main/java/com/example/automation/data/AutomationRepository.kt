package com.example.automation.data

import android.content.Context
import com.example.automation.model.AutomationTask
import com.example.automation.model.AutomationExecutionLog
import com.example.automation.model.ExecutionStatus
import com.example.automation.model.ScheduleTrigger
import com.example.automation.runtime.CronSchedule
import com.example.automation.runtime.AutomationScheduler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.CancellationException
import androidx.room.withTransaction

class AutomationRepository(context: Context) {
    private val appContext = context.applicationContext
    private val database = AutomationDatabase.get(appContext)
    private val dao = database.automationDao()
    private val converters = DatabaseConverters()

    val tasks: Flow<List<AutomationTask>> = dao.observeTasks().map { rows -> rows.map { it.toTask() } }
    val logs = dao.observeLogs()

    suspend fun save(task: AutomationTask) {
        val cron = (task.trigger as? ScheduleTrigger)?.cronExpression
        if (cron != null) CronSchedule.next(cron)
        dao.saveTask(
            AutomationTaskEntity(
                id = task.id,
                name = task.name,
                isActive = task.isActive,
                taskJson = converters.encodeTask(task),
                updatedAt = System.currentTimeMillis(),
            ),
        )
        AutomationScheduler(appContext).schedule(task)
    }

    suspend fun delete(task: AutomationTask) {
        dao.deleteTask(task.id)
        AutomationScheduler(appContext).cancel(task.id)
    }

    suspend fun setActive(task: AutomationTask, active: Boolean) = save(task.copy(isActive = active))

    suspend fun execute(taskId: String, cause: String): ExecutionStatus {
        val entity = dao.findTask(taskId) ?: error("Automation '$taskId' no longer exists")
        val task = entity.toTask()
        val started = System.currentTimeMillis()
        val outcome = try {
            ExecutionStatus.SUCCESS to AutomationRunner(appContext).run(task, cause)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            ExecutionStatus.FAILED to (error.message ?: error::class.java.simpleName)
        }
        val duration = System.currentTimeMillis() - started
        val output = outcome.second.take(2000)
        database.withTransaction {
            dao.addLog(
                ExecutionLogEntity(
                taskId = task.id,
                taskName = task.name,
                timestamp = started,
                status = outcome.first,
                durationMillis = duration,
                output = output,
                ),
            )
            dao.findTask(task.id)?.let { latest ->
                val latestTask = latest.toTask()
                val executionLog = AutomationExecutionLog(started, outcome.first, duration, output)
                val updatedTask = latestTask.copy(
                    executionLogs = (latestTask.executionLogs + executionLog).takeLast(20),
                )
                dao.saveTask(latest.copy(taskJson = converters.encodeTask(updatedTask)))
            }
        }
        return outcome.first
    }

    fun logsFor(taskId: String): Flow<List<ExecutionLogEntity>> = dao.observeLogsForTask(taskId)
}
