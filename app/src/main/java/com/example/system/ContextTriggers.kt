package com.example.system

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.core.JarvisSettings
import com.example.core.JarvisSettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Calendar

object BriefingScheduler {

    const val REQ_MORNING = 9101
    const val REQ_EVENING = 9102

    fun nextTriggerMillis(hour: Int, minute: Int, nowMs: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= nowMs) add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }

    fun applySchedule(context: Context, settings: JarvisSettings) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        scheduleOrCancel(
            context = context,
            am = am,
            requestCode = REQ_MORNING,
            enabled = settings.morningBriefEnabled,
            hour = settings.morningBriefHour,
            minute = settings.morningBriefMinute,
            title = "Morning Briefing Ready",
            detail = "Tap to hear your weather, calendar, alerts, and headlines.",
            deepLink = "jarvis://briefing?kind=morning"
        )
        scheduleOrCancel(
            context = context,
            am = am,
            requestCode = REQ_EVENING,
            enabled = settings.eveningBriefEnabled,
            hour = settings.eveningBriefHour,
            minute = settings.eveningBriefMinute,
            title = "Evening Summary Ready",
            detail = "Tap to review today's completed tasks and tomorrow's schedule.",
            deepLink = "jarvis://briefing?kind=evening"
        )
    }

    private fun scheduleOrCancel(
        context: Context,
        am: AlarmManager,
        requestCode: Int,
        enabled: Boolean,
        hour: Int,
        minute: Int,
        title: String,
        detail: String,
        deepLink: String
    ) {
        val intent = Intent(context, BriefingAlarmReceiver::class.java).apply {
            putExtra("title", title)
            putExtra("detail", detail)
            putExtra("task_id", requestCode.toLong())
            putExtra("deep_link", deepLink)
            putExtra("reschedule_daily", true)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (!enabled) {
            am.cancel(pi)
            return
        }
        val triggerAt = nextTriggerMillis(hour, minute)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        }
    }
}

/**
 * Listens for Bluetooth device connects, charger plugged in, and BOOT_COMPLETED
 * to re-arm scheduled briefings and auto-trigger configured protocols (e.g., Driving / Desk HUD).
 */
class ContextTriggerReceiver : BroadcastReceiver() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val pending = goAsync()
        scope.launch {
            try {
                val appCtx = context.applicationContext
                val settings = JarvisSettingsStore(appCtx).settingsFlow.first()
                when (action) {
                    Intent.ACTION_BOOT_COMPLETED -> {
                        BriefingScheduler.applySchedule(appCtx, settings)
                        SmartTriggerRunner.checkPlaceAndCalendarTriggers(appCtx, settings)
                    }
                    Intent.ACTION_POWER_CONNECTED -> {
                        if (settings.autoDeskHudOnCharge) {
                            JarvisAppStateBus.emit(JarvisExternalEvent.OpenDeskHud)
                        }
                        SmartTriggerRunner.checkPlaceAndCalendarTriggers(appCtx, settings)
                    }
                    "android.bluetooth.device.action.ACL_CONNECTED" -> {
                        val deviceName = runCatching {
                            @Suppress("DEPRECATION")
                            val device = intent.getParcelableExtra<android.bluetooth.BluetoothDevice>(
                                android.bluetooth.BluetoothDevice.EXTRA_DEVICE
                            )
                            device?.name.orEmpty()
                        }.getOrDefault("")
                        val matchPattern = settings.autoDriveBluetoothName.trim()
                        if (matchPattern.isNotEmpty() && deviceName.contains(matchPattern, ignoreCase = true)) {
                            JarvisAppStateBus.emit(JarvisExternalEvent.RunProtocol(settings.autoDriveProtocolName.ifBlank { "Driving" }))
                        }
                        SmartTriggerRunner.checkPlaceAndCalendarTriggers(appCtx, settings)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}

object SmartTriggerRunner {
    @android.annotation.SuppressLint("MissingPermission")
    suspend fun checkPlaceAndCalendarTriggers(context: Context, settings: JarvisSettings) {
        val now = System.currentTimeMillis()
        // 1. Evaluate Calendar Auto-DND when enabled and policy access is granted
        if (settings.calendarAutoDndEnabled) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager
            if (nm != null && nm.isNotificationPolicyAccessGranted) {
                val events = com.example.automation.DeviceContextProvider(context).getCalendarEvents(1)
                val inMeeting = events.any { now in it.startMs..it.endMs }
                if (inMeeting) {
                    nm.setInterruptionFilter(android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                }
            }
        }

        // 2. Evaluate saved Wi-Fi / Place triggers
        val repo = com.example.data.JarvisRepository(
            com.example.data.JarvisDatabase.getInstance(context).jarvisDao()
        )
        val triggers = repo.getAllPlaceTriggers().filter { it.enabled }
        if (triggers.isEmpty()) return

        val ssid = readCurrentWifiSsid(context)
        val hasLoc = androidx.core.content.ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.ACCESS_COARSE_LOCATION
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val loc = if (hasLoc) {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? android.location.LocationManager
            runCatching {
                lm?.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER)
                    ?: lm?.getLastKnownLocation(android.location.LocationManager.PASSIVE_PROVIDER)
            }.getOrNull()
        } else null

        for (t in triggers) {
            val matched = (ssid.isNotBlank() && com.example.automation.PlaceTriggerEvaluator.matchesWifi(t, ssid, now)) ||
                (loc != null && com.example.automation.PlaceTriggerEvaluator.matchesPlace(t, loc.latitude, loc.longitude, now))
            if (matched) {
                repo.updatePlaceTrigger(t.copy(lastTriggeredAt = now))
                if (t.protocolName.isNotBlank()) {
                    JarvisAppStateBus.emit(JarvisExternalEvent.RunProtocol(t.protocolName))
                }
                if (t.actionMessage.isNotBlank()) {
                    postTriggerNotification(context, t.name, t.actionMessage, t.id.toInt() + 8000)
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun readCurrentWifiSsid(context: Context): String = runCatching {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
        wm?.connectionInfo?.ssid?.removeSurrounding("\"").orEmpty().takeUnless { it == "<unknown ssid>" }.orEmpty()
    }.getOrDefault("")

    private fun postTriggerNotification(context: Context, title: String, body: String, notifId: Int) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                android.app.NotificationChannel(
                    BriefingAlarmReceiver.CHANNEL_ID,
                    "Jarvis Alerts & Briefings",
                    android.app.NotificationManager.IMPORTANCE_HIGH
                )
            )
        }
        val n = androidx.core.app.NotificationCompat.Builder(context, BriefingAlarmReceiver.CHANNEL_ID)
            .setSmallIcon(com.example.R.drawable.ic_stat_jarvis)
            .setContentTitle("Trigger: $title")
            .setContentText(body)
            .setAutoCancel(true)
            .build()
        nm.notify(notifId, n)
    }
}
