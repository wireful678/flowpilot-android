package com.example.automation

import android.Manifest
import android.content.Intent
import android.content.ComponentName
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.automation.data.AutomationRepository
import com.example.automation.data.ExecutionLogEntity
import com.example.automation.model.AutomationAction
import com.example.automation.model.AutomationTask
import com.example.automation.model.AutomationTrigger
import com.example.automation.model.DelayAction
import com.example.automation.model.DeviceEvent
import com.example.automation.model.DeviceEventTrigger
import com.example.automation.model.HttpRequestAction
import com.example.automation.model.IfElseCondition
import com.example.automation.model.LaunchAppAction
import com.example.automation.model.ScheduleTrigger
import com.example.automation.model.SendNotificationAction
import com.example.automation.model.TelegramMessageAction
import com.example.automation.model.UiClickAction
import com.example.automation.model.WebhookTrigger
import com.example.automation.service.EventMonitorService
import com.example.automation.service.AutomationAccessibilityService
import com.example.automation.service.AutomationNotificationListener
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import java.text.DateFormat
import java.util.Date

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            val repository = AutomationRepository(applicationContext)
            if (repository.tasks.first().isEmpty()) {
                repository.save(
                    AutomationTask(
                        name = "Welcome notification",
                        description = "A sample automation you can edit or disable.",
                        trigger = ScheduleTrigger(intervalMinutes = 60),
                        actions = listOf(SendNotificationAction("FlowPilot is ready", "Edit this automation to get started.")),
                    ),
                )
            }
        }
        setContent { FlowPilotApp() }
    }
}

private enum class Screen { DASHBOARD, EDITOR, LOGS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FlowPilotApp() {
    val context = LocalContext.current
    val repository = remember { AutomationRepository(context) }
    val tasks by repository.tasks.collectAsState(initial = emptyList())
    val logs by repository.logs.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var screen by remember { mutableStateOf(Screen.DASHBOARD) }
    var editing by remember { mutableStateOf<AutomationTask?>(null) }
    var toast by remember { mutableStateOf<String?>(null) }

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        toast = if (granted) "Notifications enabled" else "Notifications are disabled; automation alerts may be hidden"
    }
    val activeCount = tasks.count { it.isActive }
    val serviceRunning = remember { mutableStateOf(false) }
    val permissionsReady = remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                serviceRunning.value = context.getSharedPreferences("runtime", 0).getBoolean("monitorRunning", false)
                permissionsReady.value = hasEnabledService(context, AutomationAccessibilityService::class.java) &&
                    hasEnabledService(context, AutomationNotificationListener::class.java)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) {
        serviceRunning.value = context.getSharedPreferences("runtime", 0).getBoolean("monitorRunning", false)
        permissionsReady.value = hasEnabledService(context, AutomationAccessibilityService::class.java) &&
            hasEnabledService(context, AutomationNotificationListener::class.java)
    }

    val darkTheme = isSystemInDarkTheme()
    MaterialTheme(colorScheme = if (darkTheme) darkColorScheme() else lightColorScheme()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(if (screen == Screen.EDITOR) "Flow builder" else if (screen == Screen.LOGS) "Execution history" else "FlowPilot") },
                    navigationIcon = {
                        if (screen != Screen.DASHBOARD) IconButton(onClick = { screen = Screen.DASHBOARD }) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        if (screen == Screen.DASHBOARD) {
                            IconButton(onClick = { screen = Screen.LOGS }) {
                                Icon(Icons.Default.History, contentDescription = "Execution logs")
                            }
                        }
                    },
                )
            },
        ) { padding ->
            when (screen) {
                Screen.DASHBOARD -> Dashboard(
                    tasks = tasks,
                    activeCount = activeCount,
                    serviceRunning = serviceRunning.value,
                    permissionsReady = permissionsReady.value,
                    onCreate = { editing = AutomationTask(); screen = Screen.EDITOR },
                    onEdit = { editing = it; screen = Screen.EDITOR },
                    onToggle = { task, active ->
                        scope.launch {
                            repository.setActive(task, active)
                            val needsMonitor = repository.tasks.first().any {
                                it.isActive && it.trigger is DeviceEventTrigger
                            }
                            if (needsMonitor) {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                                ) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                val intent = Intent(context, EventMonitorService::class.java)
                                if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
                                serviceRunning.value = true
                            } else {
                                context.stopService(Intent(context, EventMonitorService::class.java))
                                serviceRunning.value = false
                            }
                        }
                    },
                    onDelete = { scope.launch { repository.delete(it) } },
                    onEnableService = {
                        val intent = Intent(context, EventMonitorService::class.java)
                        if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
                        serviceRunning.value = true
                    },
                    onPermissions = { permission -> openPermissionSettings(context, permission) },
                    modifier = Modifier.padding(padding),
                )
                Screen.EDITOR -> editing?.let { task ->
                    FlowEditor(
                        task = task,
                        logs = logs.filter { it.taskId == task.id },
                        onSave = { updated ->
                            scope.launch {
                                try {
                                    repository.save(updated)
                                    editing = updated
                                    toast = "Automation saved"
                                } catch (error: Exception) {
                                    toast = error.message ?: "Could not save this automation"
                                }
                            }
                        },
                        onTest = { updated ->
                            scope.launch {
                                try {
                                    repository.save(updated)
                                    val status = repository.execute(updated.id, "manual test")
                                    editing = updated
                                    toast = "Test $status; see recent runs below"
                                } catch (error: Exception) {
                                    toast = error.message ?: "Could not test this automation"
                                }
                            }
                        },
                        onBack = { screen = Screen.DASHBOARD },
                        modifier = Modifier.padding(padding),
                    )
                }
                Screen.LOGS -> LogList(logs = logs, modifier = Modifier.padding(padding))
            }
        }
    }
    toast?.let { message ->
        AlertDialog(onDismissRequest = { toast = null }, title = { Text("FlowPilot") }, text = { Text(message) },
            confirmButton = { Button(onClick = { toast = null }) { Text("OK") } })
    }
}

@Composable
private fun Dashboard(
    tasks: List<AutomationTask>,
    activeCount: Int,
    serviceRunning: Boolean,
    permissionsReady: Boolean,
    onCreate: () -> Unit,
    onEdit: (AutomationTask) -> Unit,
    onToggle: (AutomationTask, Boolean) -> Unit,
    onDelete: (AutomationTask) -> Unit,
    onEnableService: () -> Unit,
    onPermissions: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheduleCount = tasks.count { it.trigger is ScheduleTrigger }
    LazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                MetricCard("Active tasks", activeCount.toString(), Modifier.weight(1f))
                MetricCard("Schedules", scheduleCount.toString(), Modifier.weight(1f))
                MetricCard("System", if (serviceRunning && permissionsReady) "Ready" else "Review", Modifier.weight(1f))
            }
        }
        item {
            Button(onClick = onCreate, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp)) {
                Icon(Icons.Default.Add, contentDescription = null)
                Text("  New automation")
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Settings, contentDescription = null)
                        Text(" System readiness", fontWeight = FontWeight.SemiBold)
                    }
                    Text(
                        "Service: ${if (serviceRunning) "running" else "stopped"} • " +
                            "Accessibility and notification access: ${if (permissionsReady) "ready" else "review"}",
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onEnableService) { Text("Start monitor") }
                        OutlinedButton(onClick = { onPermissions("accessibility") }) { Text("Permissions") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onPermissions("notifications") }) { Text("Notification access") }
                        OutlinedButton(onClick = { onPermissions("battery") }) { Text("Battery settings") }
                    }
                    OutlinedButton(onClick = { onPermissions("exact_alarm") }) { Text("Exact alarm access") }
                }
            }
        }
        item { Text("Active tasks", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
        if (tasks.none { it.isActive }) item { Text("No active tasks.") }
        items(tasks.filter { it.isActive }, key = { "active:${it.id}" }) { task ->
            TaskCard(task, onEdit, { onToggle(task, it) }, { onDelete(task) })
        }
        item { Text("Schedules", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
        if (tasks.none { it.trigger is ScheduleTrigger }) item { Text("No scheduled automations.") }
        items(tasks.filter { it.trigger is ScheduleTrigger }, key = { "schedule:${it.id}" }) { task ->
            TaskCard(task, onEdit, { onToggle(task, it) }, { onDelete(task) })
        }
        val inactiveEvents = tasks.filter { !it.isActive && it.trigger !is ScheduleTrigger }
        if (inactiveEvents.isNotEmpty()) {
            item { Text("Inactive automations", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
            items(inactiveEvents, key = { "inactive:${it.id}" }) { task ->
                TaskCard(task, onEdit, { onToggle(task, it) }, { onDelete(task) })
            }
        }
    }
}

@Composable
private fun MetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun TaskCard(task: AutomationTask, onEdit: (AutomationTask) -> Unit, onToggle: (Boolean) -> Unit, onDelete: () -> Unit) {
    Card(onClick = { onEdit(task) }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(task.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                    Text(task.trigger.label(), style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = task.isActive, onCheckedChange = onToggle)
                IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, contentDescription = "Delete ${task.name}") }
            }
            if (task.description.isNotBlank()) Text(task.description, style = MaterialTheme.typography.bodyMedium)
            task.nextSchedule()?.let { Text("Next run (estimate): $it", style = MaterialTheme.typography.labelMedium) }
        }
    }
}

@Composable
private fun FlowEditor(
    task: AutomationTask,
    logs: List<ExecutionLogEntity>,
    onSave: (AutomationTask) -> Unit,
    onTest: (AutomationTask) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var name by remember(task.id) { mutableStateOf(task.name) }
    var description by remember(task.id) { mutableStateOf(task.description) }
    var trigger by remember(task.id) { mutableStateOf(task.trigger) }
    var interval by remember(task.id) { mutableStateOf((task.trigger as? ScheduleTrigger)?.intervalMinutes?.toString() ?: "60") }
    var cron by remember(task.id) { mutableStateOf((task.trigger as? ScheduleTrigger)?.cronExpression ?: "0 * * * *") }
    var batteryThreshold by remember(task.id) { mutableStateOf((task.trigger as? DeviceEventTrigger)?.threshold?.toString() ?: "15") }
    var notificationPackage by remember(task.id) { mutableStateOf((task.trigger as? DeviceEventTrigger)?.packageName.orEmpty()) }
    var webhookToken by remember(task.id) { mutableStateOf((task.trigger as? WebhookTrigger)?.token.orEmpty()) }
    var webhookServer by remember(task.id) { mutableStateOf((task.trigger as? WebhookTrigger)?.serverUrl.orEmpty()) }
    val actions = remember(task.id) { mutableStateListOf<AutomationAction>().also { it.addAll(task.actions) } }
    var addAction by remember { mutableStateOf(false) }

    LazyColumn(modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { OutlinedTextField(name, { name = it }, label = { Text("Automation name") }, modifier = Modifier.fillMaxWidth(), singleLine = true) }
        item { OutlinedTextField(description, { description = it }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth()) }
        item {
            Text("1. Trigger", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            TriggerPicker(trigger, { trigger = it })
            when (val selected = trigger) {
                is ScheduleTrigger -> if (selected.cronExpression == null) {
                    OutlinedTextField(
                        value = interval,
                        onValueChange = { interval = it.filter(Char::isDigit).take(6) },
                        label = { Text("Repeat interval (minutes; minimum 15)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                } else {
                    OutlinedTextField(
                        value = cron,
                        onValueChange = { cron = it },
                        label = { Text("Cron (minute hour day month weekday)") },
                        supportingText = { Text("Example: 0 9 * * 1-5 runs at 09:00 on weekdays") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                }
                is DeviceEventTrigger -> {
                    if (selected.event == DeviceEvent.BATTERY_BELOW) OutlinedTextField(
                        value = batteryThreshold,
                        onValueChange = { batteryThreshold = it.filter(Char::isDigit).take(3) },
                        label = { Text("Battery threshold (%)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    if (selected.event == DeviceEvent.NOTIFICATION_RECEIVED) OutlinedTextField(
                        value = notificationPackage,
                        onValueChange = { notificationPackage = it },
                        label = { Text("App package filter (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                }
                is WebhookTrigger -> {
                    OutlinedTextField(webhookServer, { webhookServer = it }, label = { Text("Webhook API base URL (HTTPS)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(webhookToken, { webhookToken = it }, label = { Text("Webhook token") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                }
            }
        }
        item { HorizontalDivider() }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("2. Actions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                FilledTonalButton(onClick = { addAction = true }) { Icon(Icons.Default.Add, null); Text(" Add step") }
            }
        }
        if (actions.isEmpty()) item { Text("Add action steps; they run sequentially.") }
        items(actions.size) { index ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${index + 1}. ${actions[index].label()}", modifier = Modifier.weight(1f))
                    IconButton(onClick = { actions.removeAt(index) }) { Icon(Icons.Default.Delete, contentDescription = "Remove action") }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        val updated = task.copy(
                            name = name.trim().ifBlank { "Untitled automation" },
                            description = description.trim(),
                            trigger = configuredTrigger(trigger, interval, cron, batteryThreshold, notificationPackage, webhookToken, webhookServer),
                            actions = actions.toList(),
                        )
                        onSave(updated)
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("Save") }
                OutlinedButton(
                    onClick = {
                        val updated = task.copy(
                            name = name.trim().ifBlank { "Untitled automation" },
                            description = description.trim(),
                            trigger = configuredTrigger(trigger, interval, cron, batteryThreshold, notificationPackage, webhookToken, webhookServer),
                            actions = actions.toList(),
                        )
                        onTest(updated)
                    },
                    modifier = Modifier.weight(1f),
                ) { Icon(Icons.Default.PlayArrow, null); Text(" Test flow") }
            }
        }
        item { Text("Recent runs", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
        items(logs.take(5), key = { it.id }) { LogCard(it) }
        item { Spacer(Modifier.height(16.dp)) }
    }
    if (addAction) ActionDialog(
        onDismiss = { addAction = false },
        onAdd = { actions.add(it); addAction = false },
    )
}

@Composable
private fun TriggerPicker(trigger: AutomationTrigger, onChange: (AutomationTrigger) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text(trigger.label())
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text("Interval schedule") }, onClick = { onChange(ScheduleTrigger()); expanded = false })
            DropdownMenuItem(text = { Text("Cron schedule") }, onClick = { onChange(ScheduleTrigger(cronExpression = "0 * * * *")); expanded = false })
            DeviceEvent.values().forEach { event ->
                DropdownMenuItem(text = { Text(event.name.replace('_', ' ').lowercase().replaceFirstChar(Char::uppercase)) },
                    onClick = { onChange(DeviceEventTrigger(event, if (event == DeviceEvent.BATTERY_BELOW) 15 else null)); expanded = false })
            }
            DropdownMenuItem(text = { Text("Webhook") }, onClick = { onChange(WebhookTrigger("")); expanded = false })
        }
    }
}

private enum class ActionKind(val title: String, val fields: List<String>) {
    NOTIFICATION("Send notification", listOf("Title", "Message")),
    HTTP("HTTP request", listOf("HTTPS URL", "Method (GET, POST, PUT, DELETE)", "Body (optional)", "Output variable")),
    TELEGRAM("Telegram message", listOf("Bot token", "Chat ID", "Message")),
    LAUNCH("Launch app", listOf("Package name")),
    CLICK("Accessibility text click", listOf("Visible text to click")),
    DELAY("Delay", listOf("Duration in milliseconds (max 600000)")),
    CONDITION("If / else", listOf("Variable name", "Equals value", "Message when true")),
}

@Composable
private fun ActionDialog(onDismiss: () -> Unit, onAdd: (AutomationAction) -> Unit) {
    var kind by remember { mutableStateOf(ActionKind.NOTIFICATION) }
    val values = remember(kind) { mutableStateListOf<String>().also { list -> repeat(kind.fields.size) { list.add("") } } }
    var expanded by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add action step") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text(kind.title) }
                DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                    ActionKind.values().forEach { option ->
                        DropdownMenuItem(text = { Text(option.title) }, onClick = { kind = option; expanded = false })
                    }
                }
                kind.fields.forEachIndexed { index, label ->
                    OutlinedTextField(
                        value = values.getOrElse(index) { "" },
                        onValueChange = { values[index] = it },
                        label = { Text(label) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = kind != ActionKind.HTTP || index < 2,
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val a = values.getOrElse(0) { "" }
                val b = values.getOrElse(1) { "" }
                val action: AutomationAction = when (kind) {
                    ActionKind.NOTIFICATION -> SendNotificationAction(a.ifBlank { "Automation" }, b)
                    ActionKind.HTTP -> HttpRequestAction(a, b.ifBlank { "GET" }, body = values.getOrElse(2) { "" }, outputVariable = values.getOrElse(3) { "httpResponse" }.ifBlank { "httpResponse" })
                    ActionKind.TELEGRAM -> TelegramMessageAction(a, b, values.getOrElse(2) { "" })
                    ActionKind.LAUNCH -> LaunchAppAction(a)
                    ActionKind.CLICK -> UiClickAction(a)
                    ActionKind.DELAY -> DelayAction(a.toLongOrNull() ?: 1000)
                    ActionKind.CONDITION -> IfElseCondition(a, b, listOf(SendNotificationAction("Condition matched", values.getOrElse(2) { "" })))
                }
                onAdd(action)
            }) { Text("Add") }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun LogList(logs: List<ExecutionLogEntity>, modifier: Modifier = Modifier) {
    LazyColumn(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (logs.isEmpty()) item { Text("No automation runs recorded yet.") }
        items(logs, key = { it.id }) { LogCard(it) }
    }
}

@Composable
private fun LogCard(log: ExecutionLogEntity) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${log.taskName} • ${log.status}", fontWeight = FontWeight.SemiBold)
            Text("${DateFormat.getDateTimeInstance().format(Date(log.timestamp))} • ${log.durationMillis} ms")
            Text(log.output, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun AutomationTrigger.label(): String = when (this) {
    is ScheduleTrigger -> if (cronExpression == null) "Every $intervalMinutes minutes" else "Cron: $cronExpression"
    is DeviceEventTrigger -> event.name.replace('_', ' ').lowercase().replaceFirstChar(Char::uppercase)
    is WebhookTrigger -> "Webhook trigger"
}

private fun AutomationTask.nextSchedule(): String? {
    val schedule = trigger as? ScheduleTrigger ?: return null
    val next = if (schedule.cronExpression != null) {
        runCatching { com.example.automation.runtime.CronSchedule.next(schedule.cronExpression).toInstant().toEpochMilli() }
            .getOrNull() ?: return "Invalid cron expression"
    } else {
        System.currentTimeMillis() + schedule.intervalMinutes.coerceAtLeast(15) * 60_000
    }
    return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(next))
}

private fun configuredTrigger(
    trigger: AutomationTrigger,
    interval: String,
    cron: String,
    batteryThreshold: String,
    notificationPackage: String,
    webhookToken: String,
    webhookServer: String,
): AutomationTrigger = when (trigger) {
    is ScheduleTrigger -> if (trigger.cronExpression == null) {
        ScheduleTrigger(intervalMinutes = (interval.toLongOrNull() ?: 60).coerceAtLeast(15))
    } else {
        ScheduleTrigger(intervalMinutes = 60, cronExpression = cron.trim())
    }
    is DeviceEventTrigger -> trigger.copy(
        threshold = if (trigger.event == DeviceEvent.BATTERY_BELOW) (batteryThreshold.toIntOrNull() ?: 15).coerceIn(1, 100) else trigger.threshold,
        packageName = if (trigger.event == DeviceEvent.NOTIFICATION_RECEIVED) notificationPackage.trim().ifBlank { null } else trigger.packageName,
    )
    is WebhookTrigger -> WebhookTrigger(webhookToken.trim(), webhookServer.trim())
}

private fun AutomationAction.label(): String = when (this) {
    is HttpRequestAction -> "$method $url"
    is SendNotificationAction -> "Notification: $title"
    is TelegramMessageAction -> "Telegram message"
    is LaunchAppAction -> "Launch $packageName"
    is UiClickAction -> "Click text “$text”"
    is DelayAction -> "Wait ${durationMillis}ms"
    is IfElseCondition -> "If ${variable} equals \"$equals\""
}

private fun openPermissionSettings(context: android.content.Context, permission: String) {
    val intent = when (permission) {
        "accessibility" -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        "notifications" -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        "exact_alarm" -> if (Build.VERSION.SDK_INT >= 31) Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
            data = Uri.parse("package:${context.packageName}")
        } else Intent(Settings.ACTION_SETTINGS)
        "battery" -> if (Build.VERSION.SDK_INT >= 23) Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
        } else Intent(Settings.ACTION_SETTINGS)
        else -> Intent(Settings.ACTION_SETTINGS)
    }

    private fun hasEnabledService(context: android.content.Context, service: Class<*>): Boolean {
        val expected = ComponentName(context, service).flattenToString()
        val key = if (service == AutomationAccessibilityService::class.java) {
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        } else {
            Settings.Secure.ENABLED_NOTIFICATION_LISTENERS
        }
        return Settings.Secure.getString(context.contentResolver, key)
            ?.split(':')
            ?.any { it.equals(expected, ignoreCase = true) } == true
    }
    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
