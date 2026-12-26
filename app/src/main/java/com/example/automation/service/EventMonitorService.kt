package com.example.automation.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.net.wifi.WifiManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.core.app.NotificationCompat
import com.example.automation.R
import com.example.automation.data.AutomationRepository
import com.example.automation.model.DeviceEvent
import com.example.automation.model.DeviceEventTrigger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first

class EventMonitorService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastBatteryPercent: Int? = null
    private var lastWifiConnected: Boolean? = null
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_BATTERY_CHANGED -> {
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                    val percent = level * 100 / scale
                    val previous = lastBatteryPercent
                    if (level >= 0 && percent != previous) {
                        lastBatteryPercent = percent
                        runMatching(DeviceEvent.BATTERY_BELOW, "battery:$percent", percent, previous)
                    }
                }
                WifiManager.NETWORK_STATE_CHANGED_ACTION,
                WifiManager.WIFI_STATE_CHANGED_ACTION -> {
                    val connectivity = getSystemService(ConnectivityManager::class.java)
                    val network = connectivity.activeNetwork
                    val connected = network != null &&
                        connectivity.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
                    if (connected != lastWifiConnected) {
                        lastWifiConnected = connected
                        if (connected) runMatching(DeviceEvent.WIFI_CONNECTED, "wifi:connected")
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onCreate() {
        super.onCreate()
        createChannel()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(receiver, filter)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, buildNotification())
        getSharedPreferences("runtime", MODE_PRIVATE).edit().putBoolean("monitorRunning", true).apply()
        if (intent?.action == ACTION_BOOT) runMatching(DeviceEvent.BOOT_COMPLETED, "boot")
        return START_STICKY
    }

    private fun runMatching(event: DeviceEvent, cause: String, value: Int? = null, previousValue: Int? = null) {
        serviceScope.launch {
            val repo = AutomationRepository(applicationContext)
            repo.tasks.first().filter { it.isActive }
                .filter { (it.trigger as? DeviceEventTrigger)?.let { trigger ->
                        trigger.event == event && (event != DeviceEvent.BATTERY_BELOW ||
                            value != null && value <= (trigger.threshold ?: 15) &&
                            (previousValue == null || previousValue > (trigger.threshold ?: 15)))
                } == true }
                .forEach { task -> repo.execute(task.id, cause) }
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(getString(R.string.service_channel_name), getString(R.string.service_channel_name), NotificationManager.IMPORTANCE_LOW),
            )
        }
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, getString(R.string.service_channel_name))
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(getString(R.string.service_notification_title))
            .setContentText(getString(R.string.service_notification_text))
            .setOngoing(true)
            .build()

    override fun onDestroy() {
        getSharedPreferences("runtime", MODE_PRIVATE).edit().putBoolean("monitorRunning", false).apply()
        serviceScope.cancel()
        unregisterReceiver(receiver)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_BOOT = "com.example.automation.BOOT"
        private const val NOTIFICATION_ID = 501
    }
}
