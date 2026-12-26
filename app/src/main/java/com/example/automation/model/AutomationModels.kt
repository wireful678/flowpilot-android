package com.example.automation.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class AutomationTask(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "New automation",
    val description: String = "",
    val isActive: Boolean = false,
    val requiresRoot: Boolean = false,
    val trigger: AutomationTrigger = ScheduleTrigger(intervalMinutes = 60),
    val actions: List<AutomationAction> = emptyList(),
    val executionLogs: List<AutomationExecutionLog> = emptyList(),
)

@Serializable
sealed interface AutomationTrigger

@Serializable
@SerialName("schedule")
data class ScheduleTrigger(
    val intervalMinutes: Long = 60,
    val cronExpression: String? = null,
) : AutomationTrigger

@Serializable
@SerialName("device_event")
data class DeviceEventTrigger(
    val event: DeviceEvent,
    val threshold: Int? = null,
    val packageName: String? = null,
) : AutomationTrigger

@Serializable
@SerialName("webhook")
data class WebhookTrigger(val token: String, val serverUrl: String = "") : AutomationTrigger

@Serializable
enum class DeviceEvent { BATTERY_BELOW, WIFI_CONNECTED, BOOT_COMPLETED, NOTIFICATION_RECEIVED }

@Serializable
enum class ExecutionStatus { SUCCESS, FAILED }

@Serializable
data class AutomationExecutionLog(
    val timestamp: Long,
    val status: ExecutionStatus,
    val durationMillis: Long,
    val payload: String,
)

@Serializable
sealed interface AutomationAction

@Serializable
@SerialName("http_request")
data class HttpRequestAction(
    val url: String,
    val method: String = "GET",
    val headers: Map<String, String> = emptyMap(),
    val body: String = "",
    val outputVariable: String = "httpResponse",
) : AutomationAction

@Serializable
@SerialName("send_notification")
data class SendNotificationAction(val title: String, val message: String) : AutomationAction

@Serializable
@SerialName("telegram_message")
data class TelegramMessageAction(
    val botToken: String,
    val chatId: String,
    val message: String,
) : AutomationAction

@Serializable
@SerialName("launch_app")
data class LaunchAppAction(val packageName: String) : AutomationAction

@Serializable
@SerialName("ui_click")
data class UiClickAction(val text: String) : AutomationAction

@Serializable
@SerialName("delay")
data class DelayAction(val durationMillis: Long) : AutomationAction

@Serializable
@SerialName("if_else")
data class IfElseCondition(
    val variable: String,
    val equals: String,
    val whenTrue: List<AutomationAction>,
    val whenFalse: List<AutomationAction> = emptyList(),
) : AutomationAction

