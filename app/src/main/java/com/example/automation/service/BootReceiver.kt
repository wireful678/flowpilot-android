package com.example.automation.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.WorkManager
import com.example.automation.data.AutomationDatabase
import com.example.automation.data.toTask
import com.example.automation.model.DeviceEventTrigger
import com.example.automation.runtime.AutomationScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import android.util.Log

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = AutomationDatabase.get(context).automationDao()
                val activeTasks = dao.activeTasks().map { it.toTask() }
                activeTasks.forEach { AutomationScheduler(context).schedule(it) }
                if (activeTasks.any { it.trigger is DeviceEventTrigger }) {
                    val serviceIntent = Intent(context, EventMonitorService::class.java)
                        .setAction(EventMonitorService.ACTION_BOOT)
                    if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(serviceIntent)
                    else context.startService(serviceIntent)
                }
            } catch (error: Exception) {
                Log.e("FlowPilotBoot", "Failed to restore automation schedules after boot", error)
            } finally {
                pending.finish()
            }
        }
    }
}
