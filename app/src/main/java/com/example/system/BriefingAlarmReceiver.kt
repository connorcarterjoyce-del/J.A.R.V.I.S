package com.example.system

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.JarvisDatabase
import com.example.data.JarvisRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Calendar

class BriefingAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra("title") ?: "Jarvis Reminder"
        val detail = intent.getStringExtra("detail").orEmpty().ifBlank { "Tap to open J.A.R.V.I.S." }
        val taskIdLong = intent.getLongExtra("task_id", System.currentTimeMillis())
        val taskId = taskIdLong.toInt()
        val deepLink = intent.getStringExtra("deep_link") ?: "jarvis://briefing"
        val isReminder = intent.getBooleanExtra("is_reminder", false)
        val repeatRule = intent.getStringExtra("repeat_rule") ?: "NONE"

        if (intent.getBooleanExtra("reschedule_daily", false)) {
            runCatching {
                val settings = kotlinx.coroutines.runBlocking {
                    com.example.core.JarvisSettingsStore(context.applicationContext).settingsFlow.let { flow ->
                        var first = com.example.core.JarvisSettings()
                        kotlinx.coroutines.withTimeoutOrNull(1500) {
                            flow.collect {
                                first = it
                                throw kotlinx.coroutines.CancellationException()
                            }
                        }
                        first
                    }
                }
                BriefingScheduler.applySchedule(context.applicationContext, settings)
            }
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.channel_briefing_name),
                NotificationManager.IMPORTANCE_HIGH
            )
            nm.createNotificationChannel(ch)
        }
        val openIntent = Intent(Intent.ACTION_VIEW, Uri.parse(deepLink), context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pi = PendingIntent.getActivity(
            context, taskId, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_jarvis)
            .setContentTitle(title)
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pi)

        if (isReminder) {
            val doneIntent = Intent(context, ReminderActionReceiver::class.java).apply {
                action = ReminderActionReceiver.ACTION_DONE
                putExtra("task_id", taskIdLong)
                putExtra("title", title)
                putExtra("detail", detail)
                putExtra("repeat_rule", repeatRule)
            }
            val donePi = PendingIntent.getBroadcast(
                context, taskId + 10_000, doneIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val snoozeIntent = Intent(context, ReminderActionReceiver::class.java).apply {
                action = ReminderActionReceiver.ACTION_SNOOZE
                putExtra("task_id", taskIdLong)
                putExtra("title", title)
                putExtra("detail", detail)
                putExtra("repeat_rule", repeatRule)
            }
            val snoozePi = PendingIntent.getBroadcast(
                context, taskId + 20_000, snoozeIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Done", donePi)
            builder.addAction(0, "Snooze 15m", snoozePi)
        }

        nm.notify(taskId, builder.build())
    }

    companion object {
        const val CHANNEL_ID = "jarvis_briefing_channel"

        fun scheduleReminderAlarm(
            context: Context,
            id: Long,
            title: String,
            detail: String,
            triggerAtMs: Long,
            repeatRule: String = "NONE"
        ) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(context, BriefingAlarmReceiver::class.java).apply {
                putExtra("title", title)
                putExtra("detail", detail)
                putExtra("task_id", id)
                putExtra("is_reminder", true)
                putExtra("repeat_rule", repeatRule)
            }
            val pi = PendingIntent.getBroadcast(
                context, id.toInt(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && am.canScheduleExactAlarms()) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
                } else {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
                }
            }
        }

        fun nextOccurrenceMillis(baseMillis: Long, repeatRule: String): Long? {
            val rule = repeatRule.uppercase()
            if (rule == "NONE" || rule.isBlank()) return null
            val cal = Calendar.getInstance().apply { timeInMillis = baseMillis }
            when (rule) {
                "DAILY" -> cal.add(Calendar.DAY_OF_YEAR, 1)
                "WEEKLY" -> cal.add(Calendar.WEEK_OF_YEAR, 1)
                "WEEKDAYS" -> {
                    do {
                        cal.add(Calendar.DAY_OF_YEAR, 1)
                    } while (cal.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY || cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY)
                }
                else -> return null
            }
            return cal.timeInMillis
        }
    }
}

class ReminderActionReceiver : BroadcastReceiver() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getLongExtra("task_id", -1L)
        if (taskId <= 0L) return
        val title = intent.getStringExtra("title") ?: "Jarvis Reminder"
        val detail = intent.getStringExtra("detail").orEmpty()
        val repeatRule = intent.getStringExtra("repeat_rule") ?: "NONE"

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel(taskId.toInt())

        val pending = goAsync()
        scope.launch {
            try {
                val repo = JarvisRepository(JarvisDatabase.getInstance(context.applicationContext).jarvisDao())
                when (intent.action) {
                    ACTION_SNOOZE -> {
                        val nextAt = System.currentTimeMillis() + 15L * 60_000L
                        repo.updateTaskTrigger(taskId, nextAt)
                        BriefingAlarmReceiver.scheduleReminderAlarm(
                            context.applicationContext, taskId, title, detail, nextAt, repeatRule
                        )
                    }
                    ACTION_DONE -> {
                        val existing = repo.getTaskById(taskId)
                        val rule = existing?.repeatRule ?: repeatRule
                        val base = existing?.triggerAtMillis ?: System.currentTimeMillis()
                        val nextAt = BriefingAlarmReceiver.nextOccurrenceMillis(maxOf(base, System.currentTimeMillis()), rule)
                        if (nextAt != null) {
                            repo.updateTaskTrigger(taskId, nextAt)
                            BriefingAlarmReceiver.scheduleReminderAlarm(
                                context.applicationContext, taskId, title, detail, nextAt, rule
                            )
                        } else {
                            repo.setTaskCompleted(taskId, true)
                        }
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_DONE = "com.example.jarvis.REMINDER_DONE"
        const val ACTION_SNOOZE = "com.example.jarvis.REMINDER_SNOOZE"
    }
}
