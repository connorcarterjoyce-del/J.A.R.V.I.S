package com.example.automation

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.provider.CalendarContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

data class WeatherSnapshot(
    val locationName: String,
    val temperatureC: Double,
    val windKmh: Double,
    val condition: String,
    val fetchedAtMs: Long = System.currentTimeMillis()
)

data class CalendarEventInfo(
    val id: Long,
    val title: String,
    val startMs: Long,
    val endMs: Long,
    val location: String,
    val hasConflict: Boolean = false
)

data class PermissionsSnapshot(
    val microphone: Boolean,
    val camera: Boolean,
    val notifications: Boolean,
    val contacts: Boolean,
    val callPhone: Boolean,
    val calendarRead: Boolean,
    val locationCoarse: Boolean,
    val bluetoothConnect: Boolean,
    val overlay: Boolean,
    val writeSettings: Boolean,
    val dndPolicy: Boolean,
    val accessibility: Boolean,
    val notificationListener: Boolean
)

data class DeviceContextSnapshot(
    val batteryPercent: Int,
    val isCharging: Boolean,
    val networkSummary: String,
    val bluetoothDevices: List<String>,
    val weather: WeatherSnapshot?,
    val upcomingEvents: List<CalendarEventInfo>,
    val permissions: PermissionsSnapshot
)

class DeviceContextProvider(
    private val context: Context,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()
) {

    fun getBatteryInfo(): Pair<Int, Boolean> {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return pct to charging
    }

    fun getNetworkSummary(): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return "Unavailable"
        val network = cm.activeNetwork ?: return "Offline"
        val caps = cm.getNetworkCapabilities(network) ?: return "Offline"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi Connected"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Online"
        }
    }

    @SuppressLint("MissingPermission")
    fun getConnectedBluetoothDevices(): List<String> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return emptyList()
        }
        return runCatching {
            val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                ?: return emptyList()
            val names = mutableSetOf<String>()
            listOf(BluetoothProfile.A2DP, BluetoothProfile.HEADSET).forEach { profile ->
                runCatching {
                    bm.getConnectedDevices(profile).forEach { d ->
                        d.name?.takeIf { it.isNotBlank() }?.let(names::add)
                    }
                }
            }
            names.toList()
        }.getOrDefault(emptyList())
    }

    fun getPermissionsSnapshot(): PermissionsSnapshot {
        val notifListenerEnabled = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        )?.contains(context.packageName) == true
        val accEnabled = JarvisAccessibilityService.isConnected.value || isAccessibilityEnabledInSettings()
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        return PermissionsSnapshot(
            microphone = hasPermission(Manifest.permission.RECORD_AUDIO),
            camera = hasPermission(Manifest.permission.CAMERA),
            notifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                hasPermission(Manifest.permission.POST_NOTIFICATIONS)
            } else true,
            contacts = hasPermission(Manifest.permission.READ_CONTACTS),
            callPhone = hasPermission(Manifest.permission.CALL_PHONE),
            calendarRead = hasPermission(Manifest.permission.READ_CALENDAR),
            locationCoarse = hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION),
            bluetoothConnect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                hasPermission(Manifest.permission.BLUETOOTH_CONNECT)
            } else true,
            overlay = Settings.canDrawOverlays(context),
            writeSettings = Settings.System.canWrite(context),
            dndPolicy = nm?.isNotificationPolicyAccessGranted == true,
            accessibility = accEnabled,
            notificationListener = notifListenerEnabled
        )
    }

    private fun isAccessibilityEnabledInSettings(): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        return enabled.contains(context.packageName)
    }

    fun getCalendarEvents(daysAhead: Int = 2): List<CalendarEventInfo> {
        if (!hasPermission(Manifest.permission.READ_CALENDAR)) return emptyList()
        val now = System.currentTimeMillis()
        val end = now + daysAhead.coerceIn(1, 14) * 24L * 60L * 60L * 1000L
        val projection = arrayOf(
            CalendarContract.Events._ID,
            CalendarContract.Events.TITLE,
            CalendarContract.Events.DTSTART,
            CalendarContract.Events.DTEND,
            CalendarContract.Events.EVENT_LOCATION
        )
        val selection = "${CalendarContract.Events.DTSTART} >= ? AND ${CalendarContract.Events.DTSTART} <= ? AND ${CalendarContract.Events.DELETED} = 0"
        val args = arrayOf(now.toString(), end.toString())
        val raw = mutableListOf<CalendarEventInfo>()
        runCatching {
            context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                projection,
                selection,
                args,
                "${CalendarContract.Events.DTSTART} ASC"
            )?.use { c ->
                while (c.moveToNext() && raw.size < 25) {
                    val s = c.getLong(2)
                    val e = c.getLong(3).let { if (it <= s) s + 3600_000L else it }
                    raw.add(
                        CalendarEventInfo(
                            id = c.getLong(0),
                            title = c.getString(1).orEmpty().ifBlank { "Untitled event" },
                            startMs = s,
                            endMs = e,
                            location = c.getString(4).orEmpty()
                        )
                    )
                }
            }
        }
        return detectConflicts(raw)
    }

    fun createCalendarEvent(
        title: String,
        startMs: Long,
        durationMinutes: Int,
        location: String,
        notes: String
    ): Pair<Boolean, String> {
        if (!hasPermission(Manifest.permission.WRITE_CALENDAR)) {
            return false to "Calendar write permission is not granted."
        }
        val calId = findPrimaryCalendarId() ?: return false to "No writable calendar account found."
        val endMs = startMs + durationMinutes.coerceAtLeast(5) * 60_000L
        val values = ContentValues().apply {
            put(CalendarContract.Events.DTSTART, startMs)
            put(CalendarContract.Events.DTEND, endMs)
            put(CalendarContract.Events.TITLE, title)
            put(CalendarContract.Events.EVENT_LOCATION, location)
            put(CalendarContract.Events.DESCRIPTION, notes)
            put(CalendarContract.Events.CALENDAR_ID, calId)
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
        }
        return runCatching {
            val uri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
            if (uri != null) true to "Created event '$title'." else false to "Failed to insert event."
        }.getOrElse { false to (it.message ?: "Calendar insert failed.") }
    }

    private fun findPrimaryCalendarId(): Long? {
        return runCatching {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                arrayOf(CalendarContract.Calendars._ID),
                "${CalendarContract.Calendars.VISIBLE} = 1",
                null,
                null
            )?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
        }.getOrNull()
    }

    @SuppressLint("MissingPermission")
    suspend fun fetchWeather(fallbackCity: String): WeatherSnapshot? = withContext(Dispatchers.IO) {
        var lat: Double? = null
        var lon: Double? = null
        var label = fallbackCity.ifBlank { "London" }

        if (hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            runCatching {
                val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                val loc = lm?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                    ?: lm?.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
                    ?: lm?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                if (loc != null) {
                    lat = loc.latitude
                    lon = loc.longitude
                    label = "Local Area"
                }
            }
        }

        if (lat == null || lon == null) {
            val geoUrl = "https://geocoding-api.open-meteo.com/v1/search?name=${URLEncoder.encode(label, "UTF-8")}&count=1&format=json"
            val geoReq = Request.Builder().url(geoUrl).get().build()
            runCatching {
                httpClient.newCall(geoReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val first = JSONObject(resp.body?.string().orEmpty())
                            .optJSONArray("results")?.optJSONObject(0)
                        if (first != null) {
                            lat = first.optDouble("latitude")
                            lon = first.optDouble("longitude")
                            label = first.optString("name", label)
                        }
                    }
                }
            }
        }

        if (lat == null || lon == null) return@withContext null
        val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code,wind_speed_10m"
        val req = Request.Builder().url(url).get().build()
        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val current = JSONObject(resp.body?.string().orEmpty()).optJSONObject("current")
                    ?: return@withContext null
                WeatherSnapshot(
                    locationName = label,
                    temperatureC = current.optDouble("temperature_2m", 0.0),
                    windKmh = current.optDouble("wind_speed_10m", 0.0),
                    condition = wmoCodeToText(current.optInt("weather_code", 0))
                )
            }
        }.getOrNull()
    }

    suspend fun captureFullSnapshot(fallbackCity: String): DeviceContextSnapshot {
        val (bat, charging) = getBatteryInfo()
        return DeviceContextSnapshot(
            batteryPercent = bat,
            isCharging = charging,
            networkSummary = getNetworkSummary(),
            bluetoothDevices = getConnectedBluetoothDevices(),
            weather = fetchWeather(fallbackCity),
            upcomingEvents = getCalendarEvents(2),
            permissions = getPermissionsSnapshot()
        )
    }

    fun formatCompactSummary(snapshot: DeviceContextSnapshot): String {
        val fmt = SimpleDateFormat("EEE HH:mm", Locale.getDefault())
        return buildString {
            append("Time: ${SimpleDateFormat("EEE d MMM HH:mm", Locale.getDefault()).format(Date())}")
            append(" | Battery: ${if (snapshot.batteryPercent >= 0) "${snapshot.batteryPercent}%" else "Unknown"}")
            if (snapshot.isCharging) append(" (Charging)")
            append(" | Net: ${snapshot.networkSummary}")
            if (snapshot.bluetoothDevices.isNotEmpty()) {
                append(" | BT: ${snapshot.bluetoothDevices.joinToString(", ")}")
            }
            snapshot.weather?.let {
                append(" | Weather (${it.locationName}): ${"%.1f".format(it.temperatureC)}°C, ${it.condition}, wind ${"%.0f".format(it.windKmh)} km/h")
            }
            if (snapshot.upcomingEvents.isNotEmpty()) {
                append("\nUpcoming Calendar:")
                snapshot.upcomingEvents.take(5).forEach { ev ->
                    val conflict = if (ev.hasConflict) " [CONFLICT]" else ""
                    append("\n- ${fmt.format(Date(ev.startMs))}: ${ev.title}$conflict")
                }
            }
        }
    }

    private fun hasPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    companion object {
        fun detectConflicts(events: List<CalendarEventInfo>): List<CalendarEventInfo> {
            val sorted = events.sortedBy { it.startMs }
            val conflictingIds = mutableSetOf<Long>()
            for (i in sorted.indices) {
                for (j in i + 1 until sorted.size) {
                    if (sorted[j].startMs < sorted[i].endMs) {
                        conflictingIds.add(sorted[i].id)
                        conflictingIds.add(sorted[j].id)
                    } else break
                }
            }
            return sorted.map { it.copy(hasConflict = it.id in conflictingIds) }
        }

        private fun wmoCodeToText(code: Int): String = when (code) {
            0 -> "Clear"
            1, 2 -> "Partly cloudy"
            3 -> "Overcast"
            45, 48 -> "Fog"
            51, 53, 55 -> "Drizzle"
            61, 63, 65 -> "Rain"
            71, 73, 75 -> "Snow"
            80, 81, 82 -> "Showers"
            95, 96, 99 -> "Thunderstorm"
            else -> "Variable"
        }
    }
}
