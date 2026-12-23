package com.example.automation

import android.location.Location
import com.example.data.NotificationEntity
import com.example.data.PlaceTriggerEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/**
 * Pure-Kotlin exact unit conversion across length, mass, temperature, volume, speed, data, and time.
 */
object UnitConverter {

    private val lengthToMeters = mapOf(
        "m" to 1.0, "meter" to 1.0, "meters" to 1.0, "metre" to 1.0, "metres" to 1.0,
        "km" to 1000.0, "kilometer" to 1000.0, "kilometers" to 1000.0, "kilometre" to 1000.0,
        "cm" to 0.01, "mm" to 0.001,
        "mi" to 1609.344, "mile" to 1609.344, "miles" to 1609.344,
        "ft" to 0.3048, "foot" to 0.3048, "feet" to 0.3048,
        "in" to 0.0254, "inch" to 0.0254, "inches" to 0.0254,
        "yd" to 0.9144, "yard" to 0.9144, "yards" to 0.9144
    )

    private val massToKg = mapOf(
        "kg" to 1.0, "kilogram" to 1.0, "kilograms" to 1.0,
        "g" to 0.001, "gram" to 0.001, "grams" to 0.001,
        "mg" to 1e-6,
        "lb" to 0.45359237, "lbs" to 0.45359237, "pound" to 0.45359237, "pounds" to 0.45359237,
        "oz" to 0.028349523125, "ounce" to 0.028349523125, "ounces" to 0.028349523125,
        "st" to 6.35029318, "stone" to 6.35029318
    )

    private val volumeToLiters = mapOf(
        "l" to 1.0, "liter" to 1.0, "liters" to 1.0, "litre" to 1.0, "litres" to 1.0,
        "ml" to 0.001,
        "gal" to 3.785411784, "gallon" to 3.785411784, "gallons" to 3.785411784,
        "pt" to 0.56826125, "pint" to 0.56826125, "pints" to 0.56826125,
        "cup" to 0.2365882365, "cups" to 0.2365882365,
        "floz" to 0.0295735295625
    )

    private val speedToMps = mapOf(
        "mps" to 1.0, "m/s" to 1.0,
        "kmh" to 1.0 / 3.6, "km/h" to 1.0 / 3.6, "kph" to 1.0 / 3.6,
        "mph" to 0.44704,
        "kt" to 0.514444, "knot" to 0.514444, "knots" to 0.514444
    )

    private val dataToBytes = mapOf(
        "b" to 1.0, "byte" to 1.0, "bytes" to 1.0,
        "kb" to 1024.0, "mb" to 1024.0 * 1024.0,
        "gb" to 1024.0 * 1024.0 * 1024.0,
        "tb" to 1024.0 * 1024.0 * 1024.0 * 1024.0
    )

    fun convert(value: Double, fromUnit: String, toUnit: String): Result<Double> = runCatching {
        val f = fromUnit.trim().lowercase(Locale.ROOT)
        val t = toUnit.trim().lowercase(Locale.ROOT)
        if (f == t) return@runCatching value

        if (isTemp(f) && isTemp(t)) return@runCatching convertTemp(value, f, t)

        val tables = listOf(lengthToMeters, massToKg, volumeToLiters, speedToMps, dataToBytes)
        for (table in tables) {
            val fk = table[f]
            val tk = table[t]
            if (fk != null && tk != null) {
                return@runCatching (value * fk) / tk
            }
        }
        error("Unsupported unit conversion: '$fromUnit' to '$toUnit'")
    }

    private fun isTemp(u: String) = u in setOf("c", "celsius", "f", "fahrenheit", "k", "kelvin")

    private fun convertTemp(v: Double, f: String, t: String): Double {
        val celsius = when (f) {
            "f", "fahrenheit" -> (v - 32.0) * 5.0 / 9.0
            "k", "kelvin" -> v - 273.15
            else -> v
        }
        return when (t) {
            "f", "fahrenheit" -> celsius * 9.0 / 5.0 + 32.0
            "k", "kelvin" -> celsius + 273.15
            else -> celsius
        }
    }

    fun formatValue(v: Double): String =
        if (v % 1.0 == 0.0 && abs(v) < 1e12) v.toLong().toString()
        else String.format(Locale.US, "%.4f", v).trimEnd('0').trimEnd('.')
}

/**
 * Pure-Kotlin world clock resolver covering major global hubs plus IANA zone IDs.
 */
object WorldClockEngine {
    private val cityZones = mapOf(
        "london" to "Europe/London",
        "uk" to "Europe/London",
        "manchester" to "Europe/London",
        "edinburgh" to "Europe/London",
        "new york" to "America/New_York",
        "nyc" to "America/New_York",
        "est" to "America/New_York",
        "los angeles" to "America/Los_Angeles",
        "la" to "America/Los_Angeles",
        "san francisco" to "America/Los_Angeles",
        "sf" to "America/Los_Angeles",
        "pst" to "America/Los_Angeles",
        "chicago" to "America/Chicago",
        "toronto" to "America/Toronto",
        "tokyo" to "Asia/Tokyo",
        "sydney" to "Australia/Sydney",
        "melbourne" to "Australia/Melbourne",
        "dubai" to "Asia/Dubai",
        "singapore" to "Asia/Singapore",
        "hong kong" to "Asia/Hong_Kong",
        "paris" to "Europe/Paris",
        "berlin" to "Europe/Berlin",
        "amsterdam" to "Europe/Amsterdam",
        "zurich" to "Europe/Zurich",
        "mumbai" to "Asia/Kolkata",
        "delhi" to "Asia/Kolkata",
        "india" to "Asia/Kolkata",
        "seoul" to "Asia/Seoul",
        "beijing" to "Asia/Shanghai",
        "auckland" to "Pacific/Auckland",
        "utc" to "UTC",
        "gmt" to "GMT"
    )

    fun resolveTimeZone(query: String): TimeZone? {
        val q = query.trim().lowercase(Locale.ROOT)
        val mapped = cityZones[q]
        if (mapped != null) return TimeZone.getTimeZone(mapped)
        val matchedId = TimeZone.getAvailableIDs().firstOrNull {
            it.equals(q, ignoreCase = true) || it.substringAfterLast("/").replace("_", " ").equals(q, ignoreCase = true)
        }
        return matchedId?.let { TimeZone.getTimeZone(it) }
    }

    fun formatCityTime(query: String, nowMs: Long = System.currentTimeMillis()): String? {
        val tz = resolveTimeZone(query) ?: return null
        val fmt = SimpleDateFormat("EEE HH:mm", Locale.UK).apply { timeZone = tz }
        val offsetHours = tz.getOffset(nowMs) / 3_600_000.0
        val sign = if (offsetHours >= 0) "+" else ""
        val offStr = if (offsetHours % 1.0 == 0.0) "${offsetHours.toInt()}" else String.format(Locale.US, "%.1f", offsetHours)
        return "${query.replaceFirstChar { it.uppercase() }}: ${fmt.format(Date(nowMs))} (UTC$sign$offStr)"
    }
}

/**
 * Classifies captured email & messaging notifications into actionable inbox priority buckets.
 */
object InboxTriageEngine {
    data class TriagedItem(
        val priority: String, // URGENT, ACTION, INFO, LOW
        val appLabel: String,
        val sender: String,
        val snippet: String,
        val canInlineReply: Boolean
    )

    fun triage(
        notifications: List<NotificationEntity>,
        replyTargets: List<CachedReplyTarget>
    ): List<TriagedItem> {
        return notifications.map { n ->
            val combined = "${n.title} ${n.text}".lowercase(Locale.ROOT)
            val priority = when {
                containsAny(combined, "urgent", "asap", "emergency", "missed call", "deadline", "security alert", "flight delay", "cancelled") -> "URGENT"
                containsAny(combined, "?", "please", "reply", "confirm", "invoice", "payment", "meeting", "tomorrow", "call me", "review") -> "ACTION"
                containsAny(combined, "sale", "offer", "promo", "newsletter", "digest", "unsubscribe", "likes", "followed you") -> "LOW"
                else -> "INFO"
            }
            val canReply = replyTargets.any {
                it.packageName == n.packageName && it.title.equals(n.title, ignoreCase = true)
            }
            TriagedItem(
                priority = priority,
                appLabel = n.appLabel,
                sender = n.title,
                snippet = n.text.take(140),
                canInlineReply = canReply
            )
        }.sortedBy {
            when (it.priority) {
                "URGENT" -> 0
                "ACTION" -> 1
                "INFO" -> 2
                else -> 3
            }
        }
    }

    private fun containsAny(text: String, vararg terms: String): Boolean = terms.any { text.contains(it) }
}

/**
 * Evaluates saved Wi-Fi SSID & GPS proximity triggers with a cooldown so they don't spam.
 */
object PlaceTriggerEvaluator {
    private const val COOLDOWN_MS = 30L * 60_000L // 30 min

    fun matchesWifi(trigger: PlaceTriggerEntity, currentSsid: String, nowMs: Long): Boolean {
        if (!trigger.enabled || trigger.triggerType != "WIFI") return false
        if (nowMs - trigger.lastTriggeredAt < COOLDOWN_MS) return false
        val target = trigger.wifiSsid.trim().removeSurrounding("\"")
        val actual = currentSsid.trim().removeSurrounding("\"")
        return target.isNotEmpty() && actual.equals(target, ignoreCase = true)
    }

    fun matchesPlace(trigger: PlaceTriggerEntity, lat: Double, lon: Double, nowMs: Long): Boolean {
        if (!trigger.enabled || trigger.triggerType != "PLACE") return false
        if (nowMs - trigger.lastTriggeredAt < COOLDOWN_MS) return false
        if (trigger.latitude == 0.0 && trigger.longitude == 0.0) return false
        val results = FloatArray(1)
        Location.distanceBetween(lat, lon, trigger.latitude, trigger.longitude, results)
        return results[0] <= trigger.radiusMeters.coerceAtLeast(30)
    }
}
