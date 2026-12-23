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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.DoNotDisturbOff
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Transcribe
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import com.example.automation.WorldClockEngine
import com.example.data.ActionLogEntity
import com.example.data.ExpenseEntity
import com.example.data.HabitEntity
import com.example.data.NoteEntity
import com.example.data.NotificationEntity
import com.example.data.PlaceTriggerEntity
import com.example.data.ScheduledTaskEntity
import com.example.data.VoiceMemoEntity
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
    onCreateReminder: (String, Int, String) -> Unit,
    onToggleTaskComplete: (Long, Boolean) -> Unit,
    onClearNotifications: () -> Unit,
    onRunQuickTool: (String, String) -> Unit = { _, _ -> },
    habits: List<HabitEntity> = emptyList(),
    expenses: List<ExpenseEntity> = emptyList(),
    voiceMemos: List<VoiceMemoEntity> = emptyList(),
    placeTriggers: List<PlaceTriggerEntity> = emptyList(),
    isRecordingMemo: Boolean = false,
    onToggleRecordMemo: (String) -> Unit = {},
    onTranscribeMemo: (VoiceMemoEntity) -> Unit = {},
    onAddMemoTasks: (VoiceMemoEntity) -> Unit = {},
    onDeleteMemo: (Long) -> Unit = {},
    onCreateHabit: (String, Int) -> Unit = { _, _ -> },
    onCheckInHabit: (HabitEntity) -> Unit = {},
    onDeleteHabit: (Long) -> Unit = {},
    onLogExpense: (String, Double, String, String) -> Unit = { _, _, _, _ -> },
    onDeleteExpense: (Long) -> Unit = {},
    onCreatePlaceTrigger: (String, String, String, String, String) -> Unit = { _, _, _, _, _ -> },
    onTogglePlaceTrigger: (PlaceTriggerEntity) -> Unit = {},
    onDeletePlaceTrigger: (Long) -> Unit = {},
    onRunTriggersNow: () -> Unit = {}
) {
    var showProtocolDialog by remember { mutableStateOf(false) }
    var showNoteDialog by remember { mutableStateOf(false) }
    var showReminderDialog by remember { mutableStateOf(false) }
    var showHabitDialog by remember { mutableStateOf(false) }
    var showExpenseDialog by remember { mutableStateOf(false) }
    var showTriggerDialog by remember { mutableStateOf(false) }

    val timeFmt = remember { SimpleDateFormat("EEE HH:mm", Locale.getDefault()) }
    val worldClockLine = remember {
        listOf("London", "New York", "Tokyo").mapNotNull { city ->
            WorldClockEngine.formatCityTime(city)?.substringBefore(" (UTC")
        }.joinToString(" • ")
    }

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

        // Smart Toolkit (one-tap native tools)
        item(key = "smart_toolkit_card") {
            GlassHudCard(modifier = Modifier.widthIn(max = 760.dp), borderColor = BorderCyan) {
                Text("Smart Toolkit", style = MaterialTheme.typography.titleMedium, color = ElectricCyan)
                Text(
                    "Instant one-tap access to parking memory, RAM & storage, 7-day weather, clipboard, and DND.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    modifier = Modifier.padding(top = 2.dp, bottom = 10.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onRunQuickTool("save_parking_spot", "{}") },
                        border = BorderStroke(1.dp, BorderCyan),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("tool_save_park")
                    ) {
                        Icon(Icons.Default.MyLocation, contentDescription = "Save parking spot", tint = ElectricCyan, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Save Park", style = MaterialTheme.typography.labelSmall, color = TextPrimary, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { onRunQuickTool("recall_parking_spot", """{"open_maps":true}""") },
                        border = BorderStroke(1.dp, BorderCyan),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("tool_find_car")
                    ) {
                        Icon(Icons.Default.DirectionsCar, contentDescription = "Find parked car", tint = EmeraldVerified, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Find Car", style = MaterialTheme.typography.labelSmall, color = TextPrimary, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { onRunQuickTool("get_storage_and_memory", "{}") },
                        border = BorderStroke(1.dp, BorderCyan),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("tool_ram_storage")
                    ) {
                        Icon(Icons.Default.Memory, contentDescription = "Check RAM and storage", tint = IceCyan, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("RAM/Disk", style = MaterialTheme.typography.labelSmall, color = TextPrimary, maxLines = 1)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onRunQuickTool("get_weather_forecast", "{}") },
                        border = BorderStroke(1.dp, BorderCyan),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("tool_7day_weather")
                    ) {
                        Icon(Icons.Default.WbSunny, contentDescription = "7-day weather forecast", tint = AmberWarning, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("7-Day Weather", style = MaterialTheme.typography.labelSmall, color = TextPrimary, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { onRunQuickTool("read_clipboard", "{}") },
                        border = BorderStroke(1.dp, BorderCyan),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("tool_clipboard")
                    ) {
                        Icon(Icons.Default.ContentPaste, contentDescription = "Read clipboard", tint = IceCyan, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Read Clipboard", style = MaterialTheme.typography.labelSmall, color = TextPrimary, maxLines = 1)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onRunQuickTool("toggle_dnd", """{"enabled":true}""") },
                        border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.65f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("tool_dnd_on")
                    ) {
                        Icon(Icons.Default.DoNotDisturbOn, contentDescription = "Enable Do Not Disturb", tint = AmberWarning, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("DND On", style = MaterialTheme.typography.labelSmall, color = AmberWarning, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { onRunQuickTool("toggle_dnd", """{"enabled":false}""") },
                        border = BorderStroke(1.dp, EmeraldVerified.copy(alpha = 0.65f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("tool_dnd_off")
                    ) {
                        Icon(Icons.Default.DoNotDisturbOff, contentDescription = "Disable Do Not Disturb", tint = EmeraldVerified, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("DND Off", style = MaterialTheme.typography.labelSmall, color = EmeraldVerified, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { onRunQuickTool("triage_inbox_notifications", "{}") },
                        border = BorderStroke(1.dp, BorderCyan),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("tool_triage_inbox")
                    ) {
                        Icon(Icons.Default.Inbox, contentDescription = "Triage inbox notifications", tint = ElectricCyan, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Triage", style = MaterialTheme.typography.labelSmall, color = TextPrimary, maxLines = 1)
                    }
                }
                if (worldClockLine.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Public, contentDescription = "World clock", tint = IceCyan, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(worldClockLine, style = MaterialTheme.typography.labelSmall, color = IceCyan, maxLines = 2)
                    }
                }
            }
        }

        // Voice Memos & Action Items
        item(key = "voice_memos_card") {
            GlassHudCard(modifier = Modifier.widthIn(max = 760.dp), borderColor = BorderCyan) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Voice Memos (${voiceMemos.size})", style = MaterialTheme.typography.titleMedium, color = ElectricCyan)
                    Button(
                        onClick = { onToggleRecordMemo("Memo ${voiceMemos.size + 1}") },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isRecordingMemo) CrimsonAlert else ElectricCyan,
                            contentColor = if (isRecordingMemo) TextPrimary else OledBlack
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("memo_record_btn")
                    ) {
                        Icon(
                            if (isRecordingMemo) Icons.Default.Stop else Icons.Default.Mic,
                            contentDescription = if (isRecordingMemo) "Stop and transcribe memo" else "Record voice memo",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (isRecordingMemo) "STOP" else "RECORD", style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (voiceMemos.isEmpty()) {
                    Text(
                        "Record meetings or quick thoughts. Jarvis transcribes and pulls out action items.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                } else {
                    voiceMemos.take(5).forEach { memo ->
                        Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${memo.title} • ${memo.durationSec}s", style = MaterialTheme.typography.labelMedium, color = IceCyan)
                                    val preview = memo.summary.ifBlank { memo.transcript.ifBlank { "Tap transcribe to process audio." } }
                                    Text(preview, style = MaterialTheme.typography.bodySmall, color = TextPrimary, maxLines = 3)
                                }
                                IconButton(
                                    onClick = { onTranscribeMemo(memo) },
                                    modifier = Modifier.testTag("memo_transcribe_${memo.id}")
                                ) {
                                    Icon(Icons.Default.Transcribe, contentDescription = "Transcribe memo", tint = ElectricCyan)
                                }
                                IconButton(
                                    onClick = { onDeleteMemo(memo.id) },
                                    modifier = Modifier.testTag("memo_delete_${memo.id}")
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete memo", tint = CrimsonAlert.copy(alpha = 0.85f))
                                }
                            }
                            if (memo.actionItems.isNotBlank()) {
                                OutlinedButton(
                                    onClick = { onAddMemoTasks(memo) },
                                    border = BorderStroke(1.dp, EmeraldVerified.copy(alpha = 0.65f)),
                                    modifier = Modifier.padding(top = 4.dp).heightIn(min = 48.dp).testTag("memo_add_tasks_${memo.id}")
                                ) {
                                    Text("ADD ACTION ITEMS TO NOTES", style = MaterialTheme.typography.labelSmall, color = EmeraldVerified)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Habits & Streaks
        item(key = "habits_card") {
            GlassHudCard(modifier = Modifier.widthIn(max = 760.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Habits & Streaks (${habits.size})", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    IconButton(onClick = { showHabitDialog = true }, modifier = Modifier.testTag("add_habit_btn")) {
                        Icon(Icons.Default.Add, contentDescription = "Add habit", tint = ElectricCyan)
                    }
                }
                if (habits.isEmpty()) {
                    Text("Track daily routines and keep streaks alive.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                } else {
                    habits.take(8).forEach { h ->
                        val met = h.doneToday >= h.targetPerDay
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(h.name, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    StatusPill(
                                        label = "${h.doneToday}/${h.targetPerDay}",
                                        color = if (met) EmeraldVerified else IceCyan,
                                        showDot = false
                                    )
                                    StatusPill(
                                        label = "${h.streak}d streak",
                                        color = if (h.streak > 0) AmberWarning else TextMuted,
                                        showDot = false
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { onCheckInHabit(h) },
                                border = BorderStroke(1.dp, if (met) EmeraldVerified else ElectricCyan),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.heightIn(min = 48.dp).testTag("habit_checkin_${h.id}")
                            ) {
                                Text("+1", style = MaterialTheme.typography.labelMedium, color = if (met) EmeraldVerified else ElectricCyan)
                            }
                            IconButton(
                                onClick = { onDeleteHabit(h.id) },
                                modifier = Modifier.testTag("habit_delete_${h.id}")
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete habit", tint = CrimsonAlert.copy(alpha = 0.8f))
                            }
                        }
                    }
                }
            }
        }

        // Expenses Log
        item(key = "expenses_card") {
            val totalsByCurrency = remember(expenses) {
                expenses.groupBy { it.currency.ifBlank { "GBP" } }
                    .map { (cur, list) -> "$cur ${String.format(Locale.US, "%.2f", list.sumOf { it.amount })}" }
                    .joinToString(" • ")
            }
            GlassHudCard(modifier = Modifier.widthIn(max = 760.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AttachMoney, contentDescription = null, tint = EmeraldVerified, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Expenses (${expenses.size})", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    }
                    IconButton(onClick = { showExpenseDialog = true }, modifier = Modifier.testTag("add_expense_btn")) {
                        Icon(Icons.Default.Add, contentDescription = "Log expense", tint = ElectricCyan)
                    }
                }
                if (totalsByCurrency.isNotBlank()) {
                    Text("Total: $totalsByCurrency", style = MaterialTheme.typography.labelMedium, color = EmeraldVerified, modifier = Modifier.padding(bottom = 4.dp))
                }
                if (expenses.isEmpty()) {
                    Text("Log purchases by voice or tap + to track spending.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                } else {
                    expenses.take(6).forEach { e ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(e.title, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                Text(
                                    "${e.currency} ${String.format(Locale.US, "%.2f", e.amount)} • ${e.category}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted
                                )
                            }
                            IconButton(
                                onClick = { onDeleteExpense(e.id) },
                                modifier = Modifier.testTag("expense_delete_${e.id}")
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete expense", tint = CrimsonAlert.copy(alpha = 0.8f))
                            }
                        }
                    }
                }
            }
        }

        // Wi-Fi / Place Triggers
        item(key = "place_triggers_card") {
            GlassHudCard(modifier = Modifier.widthIn(max = 760.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Wifi, contentDescription = null, tint = IceCyan, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Wi-Fi / Place Triggers (${placeTriggers.size})", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    }
                    IconButton(onClick = { showTriggerDialog = true }, modifier = Modifier.testTag("add_trigger_btn")) {
                        Icon(Icons.Default.Add, contentDescription = "Add trigger", tint = ElectricCyan)
                    }
                }
                if (placeTriggers.isEmpty()) {
                    Text(
                        "Automate protocols or reminders when joining a Wi-Fi network or arriving at a saved place.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                } else {
                    placeTriggers.take(6).forEach { tr ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tr.name, style = MaterialTheme.typography.bodyMedium, color = IceCyan)
                                val cond = if (tr.triggerType == "WIFI") "Wi-Fi: ${tr.wifiSsid}" else "GPS (${tr.radiusMeters}m)"
                                val act = listOfNotNull(
                                    tr.protocolName.takeIf { it.isNotBlank() }?.let { "Run '$it'" },
                                    tr.actionMessage.takeIf { it.isNotBlank() }
                                ).joinToString(" • ").ifBlank { "Notify" }
                                Text("$cond → $act", style = MaterialTheme.typography.labelSmall, color = TextMuted, maxLines = 2)
                            }
                            Switch(
                                checked = tr.enabled,
                                onCheckedChange = { onTogglePlaceTrigger(tr) },
                                modifier = Modifier.testTag("trigger_toggle_${tr.id}")
                            )
                            IconButton(
                                onClick = { onDeletePlaceTrigger(tr.id) },
                                modifier = Modifier.testTag("trigger_delete_${tr.id}")
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete trigger", tint = CrimsonAlert.copy(alpha = 0.8f))
                            }
                        }
                    }
                }
                OutlinedButton(
                    onClick = onRunTriggersNow,
                    border = BorderStroke(1.dp, BorderCyan),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp).testTag("brief_check_triggers_btn")
                ) {
                    Text("CHECK TRIGGERS NOW", style = MaterialTheme.typography.labelSmall, color = IceCyan)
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
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(timeFmt.format(Date(t.triggerAtMillis)), style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                    if (t.repeatRule != "NONE" && t.repeatRule.isNotBlank()) {
                                        StatusPill(label = t.repeatRule, color = IceCyan, showDot = false)
                                    }
                                }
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
        var repeatRule by remember { mutableStateOf("NONE") }
        val repeatOptions = listOf("NONE", "DAILY", "WEEKLY", "WEEKDAYS")
        AlertDialog(
            onDismissRequest = { showReminderDialog = false },
            title = { Text("Schedule Reminder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Reminder Title") }, singleLine = true)
                    OutlinedTextField(value = mins, onValueChange = { mins = it }, label = { Text("Minutes from now") }, singleLine = true)
                    Text("Repeat", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeatOptions.take(2).forEach { opt ->
                            FilterChip(
                                selected = repeatRule == opt,
                                onClick = { repeatRule = opt },
                                label = { Text(opt, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.weight(1f).testTag("reminder_repeat_$opt")
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeatOptions.drop(2).forEach { opt ->
                            FilterChip(
                                selected = repeatRule == opt,
                                onClick = { repeatRule = opt },
                                label = { Text(opt, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.weight(1f).testTag("reminder_repeat_$opt")
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (title.isNotBlank()) {
                        onCreateReminder(title, mins.toIntOrNull()?.coerceAtLeast(1) ?: 15, repeatRule)
                        showReminderDialog = false
                    }
                }) { Text("SCHEDULE", color = ElectricCyan) }
            },
            dismissButton = { TextButton(onClick = { showReminderDialog = false }) { Text("CANCEL") } }
        )
    }

    if (showHabitDialog) {
        var name by remember { mutableStateOf("") }
        var target by remember { mutableStateOf("1") }
        AlertDialog(
            onDismissRequest = { showHabitDialog = false },
            title = { Text("New Habit") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Habit Name") }, singleLine = true)
                    OutlinedTextField(value = target, onValueChange = { target = it }, label = { Text("Daily Target") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isNotBlank()) {
                        onCreateHabit(name.trim(), target.toIntOrNull()?.coerceAtLeast(1) ?: 1)
                        showHabitDialog = false
                    }
                }) { Text("SAVE", color = ElectricCyan) }
            },
            dismissButton = { TextButton(onClick = { showHabitDialog = false }) { Text("CANCEL") } }
        )
    }

    if (showExpenseDialog) {
        var title by remember { mutableStateOf("") }
        var amount by remember { mutableStateOf("") }
        var currency by remember { mutableStateOf("GBP") }
        var category by remember { mutableStateOf("General") }
        AlertDialog(
            onDismissRequest = { showExpenseDialog = false },
            title = { Text("Log Expense") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Item / Merchant") }, singleLine = true)
                    OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Amount") }, singleLine = true)
                    OutlinedTextField(value = currency, onValueChange = { currency = it.uppercase(Locale.ROOT) }, label = { Text("Currency (e.g. GBP, USD)") }, singleLine = true)
                    OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val parsed = amount.toDoubleOrNull()
                    if (title.isNotBlank() && parsed != null && parsed > 0.0) {
                        onLogExpense(title.trim(), parsed, currency.trim().ifBlank { "GBP" }, category.trim().ifBlank { "General" })
                        showExpenseDialog = false
                    }
                }) { Text("LOG", color = ElectricCyan) }
            },
            dismissButton = { TextButton(onClick = { showExpenseDialog = false }) { Text("CANCEL") } }
        )
    }

    if (showTriggerDialog) {
        var name by remember { mutableStateOf("") }
        var triggerType by remember { mutableStateOf("WIFI") }
        var ssid by remember { mutableStateOf("") }
        var message by remember { mutableStateOf("") }
        var protocolName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showTriggerDialog = false },
            title = { Text("New Wi-Fi / Place Trigger") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Trigger Name") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = triggerType == "WIFI",
                            onClick = { triggerType = "WIFI" },
                            label = { Text("WI-FI") },
                            modifier = Modifier.weight(1f).testTag("trigger_type_wifi")
                        )
                        FilterChip(
                            selected = triggerType == "PLACE",
                            onClick = { triggerType = "PLACE" },
                            label = { Text("CURRENT GPS") },
                            modifier = Modifier.weight(1f).testTag("trigger_type_place")
                        )
                    }
                    if (triggerType == "WIFI") {
                        OutlinedTextField(value = ssid, onValueChange = { ssid = it }, label = { Text("Wi-Fi Network Name (SSID)") }, singleLine = true)
                    }
                    OutlinedTextField(value = protocolName, onValueChange = { protocolName = it }, label = { Text("Protocol to Run (optional)") }, singleLine = true)
                    OutlinedTextField(value = message, onValueChange = { message = it }, label = { Text("Notification Message (optional)") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isNotBlank() && (triggerType == "PLACE" || ssid.isNotBlank())) {
                        onCreatePlaceTrigger(name.trim(), triggerType, ssid.trim(), message.trim(), protocolName.trim())
                        showTriggerDialog = false
                    }
                }) { Text("SAVE", color = ElectricCyan) }
            },
            dismissButton = { TextButton(onClick = { showTriggerDialog = false }) { Text("CANCEL") } }
        )
    }
}
