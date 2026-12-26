package com.example.automation.service

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.automation.data.AutomationRepository
import com.example.automation.model.DeviceEvent
import com.example.automation.model.DeviceEventTrigger
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first

class AutomationNotificationListener : NotificationListenerService() {
    private val listenerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val packageName = sbn.packageName
        listenerScope.launch {
            val repository = AutomationRepository(applicationContext)
            repository.tasks.first().filter { task ->
                task.isActive && (task.trigger as? DeviceEventTrigger)?.let { trigger ->
                    trigger.event == DeviceEvent.NOTIFICATION_RECEIVED &&
                        (trigger.packageName.isNullOrBlank() || trigger.packageName == packageName)
                } == true
            }.forEach { repository.execute(it.id, "notification:$packageName") }
        }
    }

    override fun onDestroy() {
        listenerScope.cancel()
        super.onDestroy()
    }
}
