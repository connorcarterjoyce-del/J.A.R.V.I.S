package com.example.automation

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.ai.ToolExecutionResult
import com.example.core.JarvisSettings
import com.example.data.JarvisRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Pure-Kotlin recursive descent mathematical expression evaluator so Jarvis never hallucinates arithmetic.
 */
object MathEvaluator {
    fun evaluate(expression: String): Result<Double> = runCatching {
        val cleaned = expression
            .replace("×", "*")
            .replace("÷", "/")
            .replace("−", "-")
            .replace(",", "")
            .trim()
        require(cleaned.isNotEmpty()) { "Empty expression" }
        val parser = Parser(cleaned)
        val value = parser.parseExpression()
        parser.skipSpaces()
        require(parser.pos == cleaned.length) { "Unexpected token near '${cleaned.substring(parser.pos)}'" }
        require(value.isFinite()) { "Result is not finite" }
        value
    }

    private class Parser(private val s: String) {
        var pos = 0

        fun skipSpaces() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }

        private fun eat(ch: Char): Boolean {
            skipSpaces()
            if (pos < s.length && s[pos] == ch) {
                pos++
                return true
            }
            return false
        }

        fun parseExpression(): Double {
            var x = parseTerm()
            while (true) {
                x = when {
                    eat('+') -> x + parseTerm()
                    eat('-') -> x - parseTerm()
                    else -> return x
                }
            }
        }

        private fun parseTerm(): Double {
            var x = parseFactor()
            while (true) {
                x = when {
                    eat('*') -> x * parseFactor()
                    eat('/') -> {
                        val d = parseFactor()
                        require(d != 0.0) { "Division by zero" }
                        x / d
                    }
                    eat('%') -> x % parseFactor()
                    else -> return x
                }
            }
        }

        private fun parseFactor(): Double {
            if (eat('+')) return parseFactor()
            if (eat('-')) return -parseFactor()
            var x: Double
            skipSpaces()
            val start = pos
            if (eat('(')) {
                x = parseExpression()
                require(eat(')')) { "Missing closing parenthesis" }
            } else if (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) {
                while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
                x = s.substring(start, pos).toDouble()
            } else if (pos < s.length && s[pos].isLetter()) {
                while (pos < s.length && s[pos].isLetter()) pos++
                val name = s.substring(start, pos).lowercase(Locale.ROOT)
                x = when (name) {
                    "pi" -> Math.PI
                    "e" -> Math.E
                    else -> {
                        val arg = if (eat('(')) {
                            val v = parseExpression()
                            require(eat(')')) { "Missing ')' after $name" }
                            v
                        } else parseFactor()
                        when (name) {
                            "sqrt" -> sqrt(arg)
                            "abs" -> abs(arg)
                            "sin" -> sin(Math.toRadians(arg))
                            "cos" -> cos(Math.toRadians(arg))
                            "tan" -> tan(Math.toRadians(arg))
                            "ln" -> ln(arg)
                            "log" -> kotlin.math.log10(arg)
                            else -> error("Unknown function: $name")
                        }
                    }
                }
            } else {
                error("Unexpected character at position $pos")
            }
            if (eat('^')) x = x.pow(parseFactor())
            return x
        }
    }
}

/**
 * Executes 17 additional genuine native Android & zero-key API smart tools.
 */
class SmartUtilitiesExecutor(
    private val context: Context,
    private val repository: JarvisRepository,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    fun handles(toolName: String): Boolean = toolName in HANDLED_TOOLS

    suspend fun execute(
        toolName: String,
        args: JSONObject,
        settings: JarvisSettings
    ): ToolExecutionResult = when (toolName) {
        "read_clipboard" -> execReadClipboard()
        "copy_to_clipboard" -> execCopyToClipboard(args)
        "share_content" -> execShareContent(args)
        "set_ringer_mode" -> execSetRingerMode(args)
        "toggle_dnd" -> execToggleDnd(args)
        "navigate_to" -> execNavigateTo(args)
        "find_nearby" -> execFindNearby(args)
        "open_url" -> execOpenUrl(args)
        "get_storage_and_memory" -> execStorageAndMemory()
        "get_weather_forecast" -> execWeatherForecast(args, settings)
        "currency_convert" -> execCurrencyConvert(args)
        "calculate_math" -> execCalculateMath(args)
        "lookup_definition" -> execLookupDefinition(args)
        "save_parking_spot" -> execSaveParkingSpot(args)
        "recall_parking_spot" -> execRecallParkingSpot(args)
        "fetch_webpage_text" -> execFetchWebpage(args)
        "send_self_notification" -> execSendSelfNotification(args)
        "triage_inbox_notifications" -> execTriageInbox(args)
        "play_media" -> execPlayMedia(args)
        "convert_units" -> execConvertUnits(args)
        "get_world_clock" -> execWorldClock(args)
        "manage_habit" -> execManageHabit(args)
        "log_expense" -> execLogExpense(args)
        "get_expense_summary" -> execExpenseSummary(args)
        "list_voice_memos" -> execListVoiceMemos(args)
        "add_place_trigger" -> execAddPlaceTrigger(args)
        "list_place_triggers" -> execListPlaceTriggers()
        else -> ToolExecutionResult(toolName, jsonErr("Unsupported utility tool"), "ERROR", "Unsupported tool")
    }

    private fun execReadClipboard(): ToolExecutionResult {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return ToolExecutionResult("read_clipboard", jsonErr("Clipboard unavailable"), "ERROR", "Clipboard error")
        val text = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        if (text.isBlank()) {
            return ToolExecutionResult("read_clipboard", jsonOk("Clipboard is empty."), "OK", "Clipboard empty")
        }
        val redacted = SensitiveAppGuard.redactTextIfSensitive(text, isPasswordField = false).take(2000)
        return ToolExecutionResult(
            "read_clipboard",
            JSONObject().put("ok", true).put("text", redacted).toString(),
            "OK",
            "Read clipboard (${redacted.length} chars)"
        )
    }

    private fun execCopyToClipboard(args: JSONObject): ToolExecutionResult {
        val text = args.optString("text")
        val label = args.optString("label", "Jarvis")
        if (text.isBlank()) return ToolExecutionResult("copy_to_clipboard", jsonErr("Empty text"), "ERROR", "Nothing to copy")
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return ToolExecutionResult("copy_to_clipboard", jsonErr("Clipboard unavailable"), "ERROR", "Clipboard error")
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        return ToolExecutionResult("copy_to_clipboard", jsonOk("Copied to clipboard"), "OK", "Copied ${text.length} chars")
    }

    private fun execShareContent(args: JSONObject): ToolExecutionResult {
        val text = args.optString("text")
        val title = args.optString("title", "Share from Jarvis")
        if (text.isBlank()) return ToolExecutionResult("share_content", jsonErr("Empty share content"), "ERROR", "Nothing to share")
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(chooser)
            ToolExecutionResult("share_content", jsonOk("Opened share sheet"), "OK", "Shared '$title'")
        }.getOrElse {
            ToolExecutionResult("share_content", jsonErr(it.message ?: "Share failed"), "ERROR", "Share failed")
        }
    }

    private fun execSetRingerMode(args: JSONObject): ToolExecutionResult {
        val mode = args.optString("mode", "NORMAL").uppercase(Locale.ROOT)
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return ToolExecutionResult("set_ringer_mode", jsonErr("AudioManager unavailable"), "ERROR", "Audio error")
        val target = when (mode) {
            "SILENT" -> AudioManager.RINGER_MODE_SILENT
            "VIBRATE" -> AudioManager.RINGER_MODE_VIBRATE
            else -> AudioManager.RINGER_MODE_NORMAL
        }
        return runCatching {
            am.ringerMode = target
            ToolExecutionResult("set_ringer_mode", jsonOk("Ringer mode set to $mode"), "OK", "Ringer -> $mode")
        }.getOrElse {
            ToolExecutionResult("set_ringer_mode", jsonErr("DND policy access required to set SILENT mode."), "BLOCKED", "Needs DND policy")
        }
    }

    private fun execToggleDnd(args: JSONObject): ToolExecutionResult {
        val enabled = args.optBoolean("enabled", true)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return ToolExecutionResult("toggle_dnd", jsonErr("NotificationManager unavailable"), "ERROR", "DND error")
        if (!nm.isNotificationPolicyAccessGranted) {
            return ToolExecutionResult("toggle_dnd", jsonErr("DND policy access not granted in Settings."), "BLOCKED", "Needs DND policy")
        }
        nm.setInterruptionFilter(
            if (enabled) NotificationManager.INTERRUPTION_FILTER_PRIORITY
            else NotificationManager.INTERRUPTION_FILTER_ALL
        )
        return ToolExecutionResult("toggle_dnd", jsonOk("Do Not Disturb ${if (enabled) "ON" else "OFF"}"), "OK", "DND -> ${if (enabled) "ON" else "OFF"}")
    }

    private fun execNavigateTo(args: JSONObject): ToolExecutionResult {
        val dest = args.optString("destination").trim()
        if (dest.isBlank()) return ToolExecutionResult("navigate_to", jsonErr("Destination missing"), "ERROR", "No destination")
        val encoded = URLEncoder.encode(dest, "UTF-8")
        val uri = Uri.parse("google.navigation:q=$encoded")
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            ToolExecutionResult("navigate_to", jsonOk("Starting navigation to $dest"), "OK", "Navigate -> $dest")
        }.getOrElse {
            val fallback = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(fallback) }
            ToolExecutionResult("navigate_to", jsonOk("Opened map search for $dest"), "OK", "Maps -> $dest")
        }
    }

    private fun execFindNearby(args: JSONObject): ToolExecutionResult {
        val query = args.optString("query").trim()
        if (query.isBlank()) return ToolExecutionResult("find_nearby", jsonErr("Query missing"), "ERROR", "No query")
        val uri = Uri.parse("geo:0,0?q=${URLEncoder.encode(query, "UTF-8")}")
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            ToolExecutionResult("find_nearby", jsonOk("Searching nearby for '$query'"), "OK", "Nearby: $query")
        }.getOrElse {
            ToolExecutionResult("find_nearby", jsonErr(it.message ?: "No maps app installed"), "ERROR", "Maps failed")
        }
    }

    private fun execOpenUrl(args: JSONObject): ToolExecutionResult {
        val raw = args.optString("url").trim()
        if (!isSafeHttpUrl(raw)) {
            return ToolExecutionResult("open_url", jsonErr("Only valid http/https URLs are allowed."), "BLOCKED", "Unsafe URL blocked")
        }
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(raw)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            ToolExecutionResult("open_url", jsonOk("Opened $raw"), "OK", "Opened URL")
        }.getOrElse {
            ToolExecutionResult("open_url", jsonErr(it.message ?: "Cannot open URL"), "ERROR", "URL error")
        }
    }

    private fun execStorageAndMemory(): ToolExecutionResult {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(mi)
        val totalRamGb = mi.totalMem / (1024.0 * 1024.0 * 1024.0)
        val availRamGb = mi.availMem / (1024.0 * 1024.0 * 1024.0)

        val stat = StatFs(Environment.getDataDirectory().path)
        val totalStorageGb = (stat.blockCountLong * stat.blockSizeLong) / (1024.0 * 1024.0 * 1024.0)
        val freeStorageGb = (stat.availableBlocksLong * stat.blockSizeLong) / (1024.0 * 1024.0 * 1024.0)

        val obj = JSONObject().apply {
            put("ramAvailableGb", "%.2f".format(availRamGb))
            put("ramTotalGb", "%.2f".format(totalRamGb))
            put("lowMemory", mi.lowMemory)
            put("storageFreeGb", "%.1f".format(freeStorageGb))
            put("storageTotalGb", "%.1f".format(totalStorageGb))
        }
        return ToolExecutionResult(
            "get_storage_and_memory",
            obj.toString(),
            "OK",
            "RAM ${"%.1f".format(availRamGb)}/${"%.1f".format(totalRamGb)}GB • Free ${"%.1f".format(freeStorageGb)}GB"
        )
    }

    private suspend fun execWeatherForecast(args: JSONObject, settings: JarvisSettings): ToolExecutionResult =
        withContext(Dispatchers.IO) {
            val city = args.optString("city").ifBlank { settings.fallbackWeatherCity.ifBlank { "London" } }
            val geoUrl = "https://geocoding-api.open-meteo.com/v1/search?name=${URLEncoder.encode(city, "UTF-8")}&count=1&format=json"
            val coords = runCatching {
                httpClient.newCall(Request.Builder().url(geoUrl).get().build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val first = JSONObject(resp.body?.string().orEmpty()).optJSONArray("results")?.optJSONObject(0)
                        ?: return@use null
                    Triple(first.optDouble("latitude"), first.optDouble("longitude"), first.optString("name", city))
                }
            }.getOrNull() ?: return@withContext ToolExecutionResult("get_weather_forecast", jsonErr("City '$city' not found"), "ERROR", "City not found")

            val (lat, lon, resolvedName) = coords
            val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max&timezone=auto&forecast_days=7"
            runCatching {
                httpClient.newCall(Request.Builder().url(url).get().build()).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val daily = JSONObject(resp.body?.string().orEmpty()).optJSONObject("daily")
                        ?: error("Missing forecast data")
                    val dates = daily.optJSONArray("time") ?: JSONArray()
                    val highs = daily.optJSONArray("temperature_2m_max") ?: JSONArray()
                    val lows = daily.optJSONArray("temperature_2m_min") ?: JSONArray()
                    val rain = daily.optJSONArray("precipitation_probability_max") ?: JSONArray()
                    val days = JSONArray()
                    for (i in 0 until dates.length()) {
                        days.put(JSONObject().apply {
                            put("date", dates.optString(i))
                            put("highC", highs.optDouble(i))
                            put("lowC", lows.optDouble(i))
                            put("rainPct", rain.optInt(i))
                        })
                    }
                    ToolExecutionResult(
                        "get_weather_forecast",
                        JSONObject().put("city", resolvedName).put("forecast", days).toString(),
                        "OK",
                        "7-day forecast for $resolvedName"
                    )
                }
            }.getOrElse {
                ToolExecutionResult("get_weather_forecast", jsonErr(it.message ?: "Forecast failed"), "ERROR", "Forecast error")
            }
        }

    private suspend fun execCurrencyConvert(args: JSONObject): ToolExecutionResult = withContext(Dispatchers.IO) {
        val amount = args.optDouble("amount", 1.0)
        val from = args.optString("from", "GBP").uppercase(Locale.ROOT)
        val to = args.optString("to", "USD").uppercase(Locale.ROOT)
        if (from == to) {
            return@withContext ToolExecutionResult("currency_convert", jsonOk("$amount $from = $amount $to"), "OK", "$amount $to")
        }
        val url = "https://api.frankfurter.app/latest?amount=$amount&from=$from&to=$to"
        runCatching {
            httpClient.newCall(Request.Builder().url(url).get().build()).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val root = JSONObject(resp.body?.string().orEmpty())
                val converted = root.optJSONObject("rates")?.optDouble(to, Double.NaN) ?: Double.NaN
                require(!converted.isNaN()) { "Unsupported currency pair $from/$to" }
                val summary = "$amount $from = ${"%.2f".format(converted)} $to (date ${root.optString("date")})"
                ToolExecutionResult("currency_convert", jsonOk(summary), "OK", summary)
            }
        }.getOrElse {
            ToolExecutionResult("currency_convert", jsonErr(it.message ?: "Conversion failed"), "ERROR", "FX error")
        }
    }

    private fun execCalculateMath(args: JSONObject): ToolExecutionResult {
        val expr = args.optString("expression")
        return MathEvaluator.evaluate(expr).fold(
            onSuccess = { v ->
                val formatted = if (v % 1.0 == 0.0 && abs(v) < 1e12) v.toLong().toString() else "%.6f".format(v).trimEnd('0').trimEnd('.')
                ToolExecutionResult(
                    "calculate_math",
                    JSONObject().put("ok", true).put("expression", expr).put("result", formatted).toString(),
                    "OK",
                    "$expr = $formatted"
                )
            },
            onFailure = {
                ToolExecutionResult("calculate_math", jsonErr(it.message ?: "Invalid expression"), "ERROR", "Math error")
            }
        )
    }

    private suspend fun execLookupDefinition(args: JSONObject): ToolExecutionResult = withContext(Dispatchers.IO) {
        val word = args.optString("word").trim().lowercase(Locale.ROOT)
        if (word.isBlank()) return@withContext ToolExecutionResult("lookup_definition", jsonErr("Word missing"), "ERROR", "No word")
        val url = "https://api.dictionaryapi.dev/api/v2/entries/en/${URLEncoder.encode(word, "UTF-8")}"
        runCatching {
            httpClient.newCall(Request.Builder().url(url).get().build()).execute().use { resp ->
                if (!resp.isSuccessful) error("No definition found for '$word'")
                val arr = JSONArray(resp.body?.string().orEmpty())
                val entry = arr.optJSONObject(0) ?: error("Empty dictionary entry")
                val phonetic = entry.optString("phonetic")
                val meanings = entry.optJSONArray("meanings") ?: JSONArray()
                val defs = JSONArray()
                for (i in 0 until minOf(meanings.length(), 3)) {
                    val m = meanings.optJSONObject(i) ?: continue
                    val pos = m.optString("partOfSpeech")
                    val firstDef = m.optJSONArray("definitions")?.optJSONObject(0) ?: continue
                    defs.put(JSONObject().apply {
                        put("partOfSpeech", pos)
                        put("definition", firstDef.optString("definition"))
                        if (firstDef.has("example")) put("example", firstDef.optString("example"))
                    })
                }
                ToolExecutionResult(
                    "lookup_definition",
                    JSONObject().put("word", word).put("phonetic", phonetic).put("definitions", defs).toString(),
                    "OK",
                    "Defined '$word'"
                )
            }
        }.getOrElse {
            ToolExecutionResult("lookup_definition", jsonErr(it.message ?: "Lookup failed"), "ERROR", "Dictionary error")
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun execSaveParkingSpot(args: JSONObject): ToolExecutionResult {
        val note = args.optString("note").trim()
        val hasLoc = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        var coordsStr = "location permission not granted"
        if (hasLoc) {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            val loc = runCatching {
                lm?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                    ?: lm?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                    ?: lm?.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
            }.getOrNull()
            if (loc != null) {
                coordsStr = String.format(Locale.US, "%.6f,%.6f", loc.latitude, loc.longitude)
            }
        }
        val content = "PARKING_SPOT|$coordsStr|${note.ifBlank { "Parked here" }}"
        repository.saveMemorySmart("Context", content, "parking,car", confirmed = true)
        return ToolExecutionResult("save_parking_spot", jsonOk("Saved parking spot: $coordsStr ($note)"), "OK", "Parked: $coordsStr")
    }

    private suspend fun execRecallParkingSpot(args: JSONObject): ToolExecutionResult {
        val openMaps = args.optBoolean("open_maps", false)
        val mem = repository.searchMemories("PARKING_SPOT parking car", 3)
            .firstOrNull { it.content.startsWith("PARKING_SPOT|") }
            ?: return ToolExecutionResult("recall_parking_spot", jsonErr("No saved parking spot found."), "ERROR", "No parking spot")
        val parts = mem.content.split("|")
        val coords = parts.getOrNull(1).orEmpty()
        val note = parts.getOrNull(2).orEmpty()
        if (openMaps && coords.contains(",")) {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$coords&mode=w")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }
        }
        return ToolExecutionResult(
            "recall_parking_spot",
            JSONObject().put("ok", true).put("coordinates", coords).put("note", note).toString(),
            "OK",
            "Car at $coords ($note)"
        )
    }

    private suspend fun execFetchWebpage(args: JSONObject): ToolExecutionResult = withContext(Dispatchers.IO) {
        val url = args.optString("url").trim()
        if (!isSafeHttpUrl(url)) {
            return@withContext ToolExecutionResult("fetch_webpage_text", jsonErr("Only valid http/https URLs allowed."), "BLOCKED", "Unsafe URL")
        }
        runCatching {
            val req = Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 JarvisAndroid").get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val raw = resp.body?.string().orEmpty().take(120_000)
                val stripped = stripHtmlToText(raw).take(3500)
                ToolExecutionResult(
                    "fetch_webpage_text",
                    JSONObject().put("ok", true).put("url", url).put("text", stripped).toString(),
                    "OK",
                    "Fetched ${stripped.length} chars from page"
                )
            }
        }.getOrElse {
            ToolExecutionResult("fetch_webpage_text", jsonErr(it.message ?: "Fetch failed"), "ERROR", "Fetch error")
        }
    }

    private fun execSendSelfNotification(args: JSONObject): ToolExecutionResult {
        val title = args.optString("title", "J.A.R.V.I.S.")
        val body = args.optString("body", "")
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return ToolExecutionResult("send_self_notification", jsonErr("NotificationManager unavailable"), "ERROR", "Notif error")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel("jarvis_self_alerts", "Jarvis Alerts", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val pi = PendingIntent.getActivity(
            context, 505, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(context, "jarvis_self_alerts")
            .setSmallIcon(R.drawable.ic_stat_jarvis)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        nm.notify((System.currentTimeMillis() and 0xFFFF).toInt(), n)
        return ToolExecutionResult("send_self_notification", jsonOk("Posted notification '$title'"), "OK", "Notified: $title")
    }

    private suspend fun execTriageInbox(args: JSONObject): ToolExecutionResult {
        val limit = args.optInt("limit", 25).coerceIn(1, 60)
        val notifs = repository.getRecentNotifications(limit)
        val triaged = InboxTriageEngine.triage(notifs, JarvisNotificationListenerService.listReplyableTargets())
        val arr = JSONArray()
        triaged.forEach { t ->
            arr.put(JSONObject().apply {
                put("priority", t.priority)
                put("app", t.appLabel)
                put("sender", t.sender)
                put("snippet", t.snippet)
                put("canInlineReply", t.canInlineReply)
            })
        }
        val urgent = triaged.count { it.priority == "URGENT" }
        val action = triaged.count { it.priority == "ACTION" }
        return ToolExecutionResult(
            "triage_inbox_notifications",
            JSONObject().put("items", arr).toString(),
            "OK",
            "Triaged ${triaged.size} alerts ($urgent urgent, $action action)"
        )
    }

    private fun execPlayMedia(args: JSONObject): ToolExecutionResult {
        val query = args.optString("query").trim()
        if (query.isBlank()) return ToolExecutionResult("play_media", jsonErr("Query missing"), "ERROR", "No media query")
        val mediaIntent = Intent(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            putExtra(android.app.SearchManager.QUERY, query)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val ok = runCatching { context.startActivity(mediaIntent); true }.getOrDefault(false)
        if (!ok) {
            val yt = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://music.youtube.com/search?q=${URLEncoder.encode(query, "UTF-8")}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(yt) }
        }
        return ToolExecutionResult("play_media", jsonOk("Launching playback for '$query'"), "OK", "Playing: $query")
    }

    private fun execConvertUnits(args: JSONObject): ToolExecutionResult {
        val amount = args.optDouble("amount", 0.0)
        val from = args.optString("from")
        val to = args.optString("to")
        return UnitConverter.convert(amount, from, to).fold(
            onSuccess = { v ->
                val out = "${UnitConverter.formatValue(amount)} $from = ${UnitConverter.formatValue(v)} $to"
                ToolExecutionResult("convert_units", jsonOk(out), "OK", out)
            },
            onFailure = {
                ToolExecutionResult("convert_units", jsonErr(it.message ?: "Unit conversion failed"), "ERROR", "Unit error")
            }
        )
    }

    private fun execWorldClock(args: JSONObject): ToolExecutionResult {
        val city = args.optString("city")
        val formatted = WorldClockEngine.formatCityTime(city)
            ?: return ToolExecutionResult("get_world_clock", jsonErr("Unknown city/timezone: $city"), "ERROR", "Unknown zone")
        return ToolExecutionResult("get_world_clock", jsonOk(formatted), "OK", formatted)
    }

    private suspend fun execManageHabit(args: JSONObject): ToolExecutionResult {
        val action = args.optString("action", "LIST").uppercase(Locale.ROOT)
        return when (action) {
            "CREATE" -> {
                val name = args.optString("name").trim()
                if (name.isBlank()) return ToolExecutionResult("manage_habit", jsonErr("Habit name required"), "ERROR", "Missing name")
                val id = repository.createHabit(name, args.optInt("target_per_day", 1))
                ToolExecutionResult("manage_habit", jsonOk("Created habit '$name' (#$id)"), "OK", "Created habit: $name")
            }
            "LOG" -> {
                val name = args.optString("name").trim()
                val all = repository.getAllHabits()
                val habit = all.firstOrNull { it.name.contains(name, true) }
                    ?: return ToolExecutionResult("manage_habit", jsonErr("Habit '$name' not found"), "ERROR", "Habit missing")
                val updated = repository.logHabitCheckIn(habit)
                val msg = "${updated.name}: ${updated.doneToday}/${updated.targetPerDay} today (streak ${updated.streak}d)"
                ToolExecutionResult("manage_habit", jsonOk(msg), "OK", msg)
            }
            "DELETE" -> {
                val id = args.optLong("id", -1)
                repository.deleteHabit(id)
                ToolExecutionResult("manage_habit", jsonOk("Deleted habit #$id"), "OK", "Deleted habit #$id")
            }
            else -> {
                val arr = JSONArray()
                repository.getAllHabits().forEach { h ->
                    arr.put(JSONObject().apply {
                        put("id", h.id)
                        put("name", h.name)
                        put("doneToday", h.doneToday)
                        put("targetPerDay", h.targetPerDay)
                        put("streak", h.streak)
                    })
                }
                ToolExecutionResult("manage_habit", JSONObject().put("habits", arr).toString(), "OK", "${arr.length()} habits")
            }
        }
    }

    private suspend fun execLogExpense(args: JSONObject): ToolExecutionResult {
        val title = args.optString("title").trim()
        val amount = args.optDouble("amount", Double.NaN)
        if (title.isBlank() || amount.isNaN() || amount <= 0.0) {
            return ToolExecutionResult("log_expense", jsonErr("Valid title and positive amount required"), "ERROR", "Invalid expense")
        }
        val currency = args.optString("currency", "GBP")
        val category = args.optString("category", "General")
        val id = repository.logExpense(title, amount, currency, category, args.optString("note"))
        val msg = "Logged $currency ${String.format(Locale.US, "%.2f", amount)} for $title ($category) [#$id]"
        return ToolExecutionResult("log_expense", jsonOk(msg), "OK", msg)
    }

    private suspend fun execExpenseSummary(args: JSONObject): ToolExecutionResult {
        val items = repository.getExpenses(args.optInt("limit", 100).coerceIn(1, 500))
        val byCurrency = items.groupBy { it.currency }.mapValues { (_, list) -> list.sumOf { it.amount } }
        val byCategory = items.groupBy { it.category }.mapValues { (_, list) -> list.sumOf { it.amount } }
        val obj = JSONObject().apply {
            put("count", items.size)
            put("totalsByCurrency", JSONObject(byCurrency.mapValues { String.format(Locale.US, "%.2f", it.value) }))
            put("totalsByCategory", JSONObject(byCategory.mapValues { String.format(Locale.US, "%.2f", it.value) }))
        }
        val headline = byCurrency.entries.joinToString(", ") { "${it.key} ${String.format(Locale.US, "%.2f", it.value)}" }.ifBlank { "No expenses yet" }
        return ToolExecutionResult("get_expense_summary", obj.toString(), "OK", "Expenses: $headline")
    }

    private suspend fun execListVoiceMemos(args: JSONObject): ToolExecutionResult {
        val memos = repository.getVoiceMemos(args.optInt("limit", 20).coerceIn(1, 50))
        val arr = JSONArray()
        memos.forEach { m ->
            arr.put(JSONObject().apply {
                put("id", m.id)
                put("title", m.title)
                put("durationSec", m.durationSec)
                put("summary", m.summary)
                put("actionItems", m.actionItems)
            })
        }
        return ToolExecutionResult("list_voice_memos", JSONObject().put("memos", arr).toString(), "OK", "${memos.size} voice memos")
    }

    @SuppressLint("MissingPermission")
    private suspend fun execAddPlaceTrigger(args: JSONObject): ToolExecutionResult {
        val name = args.optString("name").trim()
        val type = args.optString("trigger_type", "PLACE").uppercase(Locale.ROOT)
        if (name.isBlank()) return ToolExecutionResult("add_place_trigger", jsonErr("Trigger name required"), "ERROR", "No name")
        var lat = 0.0
        var lon = 0.0
        if (type == "PLACE") {
            val hasLoc = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (hasLoc) {
                val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                val loc = runCatching {
                    lm?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                        ?: lm?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                        ?: lm?.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
                }.getOrNull()
                if (loc != null) {
                    lat = loc.latitude
                    lon = loc.longitude
                }
            }
        }
        val id = repository.savePlaceTrigger(
            com.example.data.PlaceTriggerEntity(
                name = name,
                triggerType = if (type == "WIFI") "WIFI" else "PLACE",
                wifiSsid = args.optString("wifi_ssid"),
                latitude = lat,
                longitude = lon,
                radiusMeters = args.optInt("radius_meters", 150).coerceIn(30, 5000),
                actionMessage = args.optString("action_message"),
                protocolName = args.optString("protocol_name")
            )
        )
        return ToolExecutionResult("add_place_trigger", jsonOk("Saved $type trigger '$name' (#$id)"), "OK", "Trigger saved: $name")
    }

    private suspend fun execListPlaceTriggers(): ToolExecutionResult {
        val list = repository.getAllPlaceTriggers()
        val arr = JSONArray()
        list.forEach { t ->
            arr.put(JSONObject().apply {
                put("id", t.id)
                put("name", t.name)
                put("type", t.triggerType)
                put("wifiSsid", t.wifiSsid)
                put("enabled", t.enabled)
                put("actionMessage", t.actionMessage)
                put("protocolName", t.protocolName)
            })
        }
        return ToolExecutionResult("list_place_triggers", JSONObject().put("triggers", arr).toString(), "OK", "${list.size} triggers")
    }

    private fun jsonOk(message: String): String = JSONObject().put("ok", true).put("message", message).toString()
    private fun jsonErr(error: String): String = JSONObject().put("ok", false).put("error", error).toString()

    companion object {
        val HANDLED_TOOLS = setOf(
            "read_clipboard",
            "copy_to_clipboard",
            "share_content",
            "set_ringer_mode",
            "toggle_dnd",
            "navigate_to",
            "find_nearby",
            "open_url",
            "get_storage_and_memory",
            "get_weather_forecast",
            "currency_convert",
            "calculate_math",
            "lookup_definition",
            "save_parking_spot",
            "recall_parking_spot",
            "fetch_webpage_text",
            "send_self_notification",
            "triage_inbox_notifications",
            "play_media",
            "convert_units",
            "get_world_clock",
            "manage_habit",
            "log_expense",
            "get_expense_summary",
            "list_voice_memos",
            "add_place_trigger",
            "list_place_triggers"
        )

        fun isSafeHttpUrl(url: String): Boolean {
            val lower = url.trim().lowercase(Locale.ROOT)
            return lower.startsWith("https://") || lower.startsWith("http://")
        }

        fun stripHtmlToText(html: String): String {
            return html
                .replace(Regex("(?is)<script[^>]*>.*?</script>"), " ")
                .replace(Regex("(?is)<style[^>]*>.*?</style>"), " ")
                .replace(Regex("(?s)<[^>]+>"), " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace(Regex("\\s+"), " ")
                .trim()
        }
    }
}
