package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.automation.DeviceContextSnapshot
import com.example.automation.JarvisProtocol
import com.example.data.ActionLogEntity
import com.example.data.NoteEntity
import com.example.data.NotificationEntity
import com.example.data.ScheduledTaskEntity
import com.example.ui.components.GlassHudCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BorderCyan
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldVerified
import com.example.ui.theme.IceCyan
import com.example.ui.theme.OledBlack
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BriefScreen(
    contextSnapshot: DeviceContextSnapshot?,
    protocols: List<JarvisProtocol>,
    notifications: List<NotificationEntity>,
    tasks: List<ScheduledTaskEntity>,
    notes: List<NoteEntity>,
    actionLogs: List<ActionLogEntity>,
    onRefreshContext: () -> Unit,
    onRunInteractiveBriefing: (String) -> Unit,
    onRunProtocol: (JarvisProtocol) -> Unit,
    onCreateProtocol: (JarvisProtocol) -> Unit,
    onDeleteProtocol: (String) -> Unit,
    onCreateNote: (String, String, Boolean) -> Unit,
    onToggleNoteComplete: (NoteEntity) -> Unit,
    onDeleteNote: (Long) -> Unit,
    onCreateReminder: (String, Int) -> Unit,
    onToggleTaskComplete: (Long, Boolean) -> Unit,
    onClearNotifications: () -> Unit
) {
    var showProtocolDialog by remember { mutableStateOf(false) }
    var showNoteDialog by remember { mutableStateOf(false) }
    var showReminderDialog by remember { mutableStateOf(false) }

    val timeFmt = remember { SimpleDateFormat("EEE HH:mm", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBlack),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Live Context Card
        item(key = "live_context") {
            GlassHudCard(modifier = Modifier.widthIn(max = 760.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Live Context", style = MaterialTheme.typography.titleMedium, color = ElectricCyan)
                    IconButton(onClick = onRefreshContext, modifier = Modifier.testTag("brief_refresh_btn")) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh context", tint = IceCyan)
                    }
                }
                if (contextSnapshot == null) {
                    Text("Telemetry not yet sampled. Tap refresh.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusPill(
                            label = if (contextSnapshot.batteryPercent >= 0) {
                                "${contextSnapshot.batteryPercent}%${if (contextSnapshot.isCharging) " CHG" else ""}"
                            } else "BAT --",
                            color = if (contextSnapshot.batteryPercent in 0..15) CrimsonAlert else EmeraldVerified
                        )
                        StatusPill(label = contextSnapshot.networkSummary.take(14), color = IceCyan, showDot = false)
                    }
                    contextSnapshot.weather?.let { w ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 8.dp)
                        ) {
                            Icon(Icons.Default.WbSunny, contentDescription = null, tint = AmberWarning, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "${w.locationName}: ${"%.1f".format(w.temperatureC)}°C • ${w.condition} • Wind ${"%.0f".format(w.windKmh)} km/h",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary
                            )
                        }
                    }
                    if (contextSnapshot.bluetoothDevices.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                            Icon(Icons.Default.Bluetooth, contentDescription = null, tint = IceCyan, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(contextSnapshot.bluetoothDevices.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = TextMuted)
                        }
                    }
                    val conflicts = contextSnapshot.upcomingEvents.count { it.hasConflict }
                    if (contextSnapshot.upcomingEvents.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Upcoming Calendar", style = MaterialTheme.typography.labelMedium, color = IceCyan)
                            if (conflicts > 0) {
                                Spacer(Modifier.width(8.dp))
                                StatusPill("$conflicts CONFLICT", AmberWarning, showDot = false)
                            }
                        }
                        contextSnapshot.upcomingEvents.take(4).forEach { ev ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(top = 3.dp)
                            ) {
                                if (ev.hasConflict) {
                                    Icon(Icons.Default.Warning, contentDescription = "Conflict", tint = AmberWarning, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                }
                                Text(
                                    "${timeFmt.format(Date(ev.startMs))} • ${ev.title}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (ev.hasConflict) AmberWarning else TextPrimary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Interactive Briefings
        item(key = "interactive_briefings") {
            GlassHudCard(modifier = Modifier.widthIn(max = 760.dp), borderColor = EmeraldVerified.copy(alpha = 0.55f)) {
                Text("Interactive Spoken Briefings", style = MaterialTheme.typography.titleMedium, color = EmeraldVerified)
                Text(
                    "Reads weather, calendar, notifications, reminders, and live headlines aloud, then opens the mic automatically for follow-up.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onRunInteractiveBriefing("MORNING") },
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = OledBlack),
                        modifier = Modifier.weight(1f).testTag("btn_morning_brief")
                    ) { Text("MORNING BRIEF", style = MaterialTheme.typography.labelSmall) }
                    OutlinedButton(
                        onClick = { onRunInteractiveBriefing("EVENING") },
                        border = BorderStroke(1.dp, EmeraldVerified),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = EmeraldVerified),
                        modifier = Modifier.weight(1f).testTag("btn_evening_brief")
                    ) { Text("EVENING SUMMARY", style = MaterialTheme.typography.labelSmall) }
                }
            }
        }

        // Named Protocols
        item(key = "protocols_card") {
            GlassHudCard(modifier = Modifier.widthIn(max = 760.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Named Protocols", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    IconButton(onClick = { showProtocolDialog = true }, modifier = Modifier.testTag("add_protocol_btn")) {
                        Icon(Icons.Default.Add, contentDescription = "Create protocol", tint = ElectricCyan)
                    }
                }
                protocols.forEach { p ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleSmall, color = IceCyan)
                            Text(p.description.ifBlank { "Custom macro" }, style = MaterialTheme.typography.bodySmall, color = TextMuted, maxLines = 2)
                        }
                        IconButton(onClick = { onRunProtocol(p) }) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Run ${p.name}", tint = EmeraldVerified)
                        }
                        if (p.id !in setOf("focus", "driving", "evening", "morning")) {
                            IconButton(onClick = { onDeleteProtocol(p.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete ${p.name}", tint = CrimsonAlert)
                            }
                        }
                    }
                }
            }
        }

        // Scheduled Reminders
        item(key = "reminders_card") {
            GlassHudCard(modifier = Modifier.widthIn(max = 760.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Reminders (${tasks.size})", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    IconButton(onClick = { showReminderDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = "Add reminder", tint = ElectricCyan)
                    }
                }
                if (tasks.isEmpty()) {
                    Text("No scheduled reminders.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                } else {
                    tasks.take(6).forEach { t ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { onToggleTaskComplete(t.id, !t.completed) }) {
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = "Toggle reminder",
                                    tint = if (t.completed) EmeraldVerified else TextMuted
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(t.title, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                Text(timeFmt.format(Date(t.triggerAtMillis)), style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            }
                        }
                    }
                }
            }
        }

        // Notes & Tasks
        item(key = "notes_card") {
            GlassHudCard(modifier = Modifier.widthIn(max = 760.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Notes & Tasks (${notes.size})", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    IconButton(onClick = { showNoteDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = "Add note", tint = ElectricCyan)
                    }
                }
                if (notes.isEmpty()) {
                    Text("No notes yet. Ask Jarvis to take a note or tap +.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                } else {
                    notes.take(8).forEach { n ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { onToggleNoteComplete(n) }) {
                                Icon(Icons.Default.CheckCircle, contentDescription = "Complete note", tint = if (n.completed) EmeraldVerified else TextMuted)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(n.title, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                if (n.body.isNotBlank()) Text(n.body, style = MaterialTheme.typography.bodySmall, color = TextMuted, maxLines = 2)
                            }
                            IconButton(onClick = { onDeleteNote(n.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete note", tint = CrimsonAlert.copy(alpha = 0.8f))
                            }
                        }
                    }
                }
            }
        }

        // Recent Notifications
        item(key = "notifications_card") {
            GlassHudCard(modifier = Modifier.widthIn(max = 760.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Notifications (${notifications.size})", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    if (notifications.isNotEmpty()) {
                        TextButton(onClick = onClearNotifications) { Text("CLEAR", color = AmberWarning) }
                    }
                }
                if (notifications.isEmpty()) {
                    Text("Enable Notification Listener in System tab to capture incoming alerts safely.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                } else {
                    notifications.take(6).forEach { n ->
                        Column(modifier = Modifier.padding(vertical = 3.dp)) {
                            Text("${n.appLabel} • ${n.title}", style = MaterialTheme.typography.labelSmall, color = IceCyan)
                            Text(n.text, style = MaterialTheme.typography.bodySmall, color = TextMuted, maxLines = 2)
                        }
                    }
                }
            }
        }

        // Execution Audit Log
        item(key = "audit_log_header") {
            Text(
                "Execution Audit Log",
                style = MaterialTheme.typography.titleMedium,
                color = ElectricCyan,
                modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(top = 4.dp)
            )
        }
        items(actionLogs.take(20), key = { it.id }) { log ->
            val tone = when (log.status) {
                "OK", "CONFIRMED" -> EmeraldVerified
                "BLOCKED", "DENIED" -> AmberWarning
                else -> CrimsonAlert
            }
            GlassHudCard(modifier = Modifier.widthIn(max = 760.dp), borderColor = tone.copy(alpha = 0.35f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(log.toolName, style = MaterialTheme.typography.labelMedium, color = tone)
                    Text("${log.status} • ${log.durationMs}ms", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }
                Text(log.summary, style = MaterialTheme.typography.bodySmall, color = TextPrimary, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }

    if (showProtocolDialog) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var bright by remember { mutableStateOf("50") }
        var media by remember { mutableStateOf("40") }
        var app by remember { mutableStateOf("") }
        var announce by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showProtocolDialog = false },
            title = { Text("Create Named Protocol") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Protocol Name") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") }, singleLine = true)
                    OutlinedTextField(value = bright, onValueChange = { bright = it }, label = { Text("Brightness % (optional)") }, singleLine = true)
                    OutlinedTextField(value = media, onValueChange = { media = it }, label = { Text("Media Volume % (optional)") }, singleLine = true)
                    OutlinedTextField(value = app, onValueChange = { app = it }, label = { Text("Launch App (optional)") }, singleLine = true)
                    OutlinedTextField(value = announce, onValueChange = { announce = it }, label = { Text("Spoken Announcement") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isNotBlank()) {
                        onCreateProtocol(
                            JarvisProtocol(
                                id = name.trim().lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_"),
                                name = name.trim(),
                                description = desc.trim(),
                                brightnessPercent = bright.toIntOrNull()?.coerceIn(0, 100),
                                mediaVolumePercent = media.toIntOrNull()?.coerceIn(0, 100),
                                launchAppName = app.trim(),
                                announcement = announce.trim()
                            )
                        )
                        showProtocolDialog = false
                    }
                }) { Text("SAVE", color = ElectricCyan) }
            },
            dismissButton = { TextButton(onClick = { showProtocolDialog = false }) { Text("CANCEL") } }
        )
    }

    if (showNoteDialog) {
        var title by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNoteDialog = false },
            title = { Text("New Note") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true)
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Details") })
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (title.isNotBlank()) {
                        onCreateNote(title, body, false)
                        showNoteDialog = false
                    }
                }) { Text("SAVE", color = ElectricCyan) }
            },
            dismissButton = { TextButton(onClick = { showNoteDialog = false }) { Text("CANCEL") } }
        )
    }

    if (showReminderDialog) {
        var title by remember { mutableStateOf("") }
        var mins by remember { mutableStateOf("15") }
        AlertDialog(
            onDismissRequest = { showReminderDialog = false },
            title = { Text("Schedule Reminder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Reminder Title") }, singleLine = true)
                    OutlinedTextField(value = mins, onValueChange = { mins = it }, label = { Text("Minutes from now") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (title.isNotBlank()) {
                        onCreateReminder(title, mins.toIntOrNull()?.coerceAtLeast(1) ?: 15)
                        showReminderDialog = false
                    }
                }) { Text("SCHEDULE", color = ElectricCyan) }
            },
            dismissButton = { TextButton(onClick = { showReminderDialog = false }) { Text("CANCEL") } }
        )
    }
}
