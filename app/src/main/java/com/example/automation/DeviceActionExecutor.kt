package com.example.automation

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.example.ai.ConfirmationRequest
import com.example.ai.GeminiRestClient
import com.example.ai.ToolCallRequest
import com.example.ai.ToolExecutionResult
import com.example.core.JarvisSettings
import com.example.core.SecureKeyStore
import com.example.data.JarvisRepository
import com.example.system.BriefingAlarmReceiver
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Executes all 60 declared Jarvis tools natively first, falling back to AccessibilityService,
 * enforcing confirmation gates and logging every action to Room.
 */
class DeviceActionExecutor(
    private val context: Context,
    private val repository: JarvisRepository,
    private val contextProvider: DeviceContextProvider,
    private val homeAssistant: HomeAssistantClient,
    private val geminiRest: GeminiRestClient,
    private val keyStore: SecureKeyStore,
    private val awaitConfirmation: suspend (ConfirmationRequest) -> Boolean,
    private val onProtocolBriefing: (String) -> Unit = {}
) {
    private val smartUtilities = SmartUtilitiesExecutor(context, repository)

    suspend fun execute(
        call: ToolCallRequest,
        settings: JarvisSettings,
        specialistMode: String
    ): ToolExecutionResult {
        val start = System.currentTimeMillis()
        val args = runCatching { JSONObject(call.argsJson) }.getOrDefault(JSONObject())
        val result = if (smartUtilities.handles(call.name)) {
            smartUtilities.execute(call.name, args, settings)
        } else when (call.name) {
            "launch_app" -> execLaunchApp(args)
            "read_screen" -> execReadScreen(settings)
            "tap_element" -> execTapElement(args)
            "input_text" -> execInputText(args)
            "scroll_or_swipe" -> execScroll(args)
            "global_action" -> execGlobalAction(args)
            "open_settings" -> execOpenSettings(args)
            "adjust_brightness" -> execAdjustBrightness(args, settings)
            "adjust_volume" -> execAdjustVolume(args, settings)
            "set_flashlight" -> execFlashlight(args)
            "media_control" -> execMediaControl(args)
            "search_contacts" -> execSearchContacts(args)
            "initiate_call" -> execInitiateCall(args)
            "draft_message" -> execDraftMessage(args)
            "get_notifications" -> execGetNotifications(args)
            "get_calendar_events" -> execGetCalendar(args)
            "create_calendar_event" -> execCreateCalendar(args)
            "set_alarm_or_timer" -> execAlarmOrTimer(args)
            "save_memory" -> execSaveMemory(args)
            "search_memory" -> execSearchMemory(args)
            "manage_note" -> execManageNote(args)
            "schedule_reminder" -> execScheduleReminder(args)
            "recall_screen_history" -> execRecallScreenHistory(args)
            "get_morning_briefing_data" -> execBriefingData(settings, "MORNING")
            "get_evening_summary_data" -> execBriefingData(settings, "EVENING")
            "get_system_status" -> execSystemStatus(settings)
            "replay_skill" -> execReplaySkill(args)
            "web_research" -> execWebResearch(args, settings)
            "home_assistant_list_entities" -> execHaList(args, settings)
            "home_assistant_control" -> execHaControl(args, settings)
            "activate_protocol" -> execActivateProtocol(args, settings)
            "highlight_target" -> execHighlightTarget(args)
            "reply_to_notification" -> execReplyToNotification(args)
            else -> ToolExecutionResult(
                call.name,
                jsonErr("Unknown tool: ${call.name}"),
                "ERROR",
                "Unknown tool"
            )
        }
        val duration = System.currentTimeMillis() - start
        repository.logAction(
            toolName = call.name,
            summary = result.humanSummary.ifBlank { result.outputJson.take(160) },
            status = result.status,
            mode = specialistMode,
            durationMs = duration
        )
        return result
    }

    private fun execLaunchApp(args: JSONObject): ToolExecutionResult {
        val name = args.optString("app_name")
        val ok = ProtocolEngine.launchAppByName(context, name)
        return if (ok) {
            ToolExecutionResult("launch_app", jsonOk("Launched $name"), "OK", "Launched $name")
        } else {
            ToolExecutionResult("launch_app", jsonErr("App '$name' not found"), "ERROR", "App not found: $name")
        }
    }

    private suspend fun execReadScreen(settings: JarvisSettings): ToolExecutionResult {
        val svc = JarvisAccessibilityService.instance
            ?: return ToolExecutionResult(
                "read_screen",
                jsonErr("Accessibility Service is not enabled."),
                "BLOCKED",
                "Accessibility service offline"
            )
        val data = svc.readScreenStructured(settings.extraExcludedPackages)
        val redacted = data.optBoolean("redacted", false)
        val pkg = data.optString("packageName")
        val summary = if (redacted) {
            "Protected screen redacted ($pkg)"
        } else {
            "Read ${data.optInt("elementCount")} elements from $pkg"
        }
        repository.recordScreenHistory(pkg, summary, redacted)
        return ToolExecutionResult("read_screen", data.toString(), if (redacted) "BLOCKED" else "OK", summary)
    }

    private fun execTapElement(args: JSONObject): ToolExecutionResult {
        val svc = JarvisAccessibilityService.instance
            ?: return ToolExecutionResult("tap_element", jsonErr("Accessibility Service offline"), "BLOCKED", "Accessibility offline")
        val text = args.optString("text").takeIf { it.isNotBlank() }
        val viewId = args.optString("view_id").takeIf { it.isNotBlank() }
        val x = if (args.has("x")) args.optDouble("x").toFloat() else null
        val y = if (args.has("y")) args.optDouble("y").toFloat() else null
        val longPress = args.optBoolean("long_press", false)
        val ok = svc.tapElement(text, viewId, x, y, longPress)
        return if (ok) {
            ToolExecutionResult("tap_element", jsonOk("Tapped target"), "OK", "Tapped ${text ?: viewId ?: "($x,$y)"}")
        } else {
            ToolExecutionResult("tap_element", jsonErr("Target not found on screen"), "ERROR", "Tap target not found")
        }
    }

    private fun execInputText(args: JSONObject): ToolExecutionResult {
        val svc = JarvisAccessibilityService.instance
            ?: return ToolExecutionResult("input_text", jsonErr("Accessibility Service offline"), "BLOCKED", "Accessibility offline")
        val text = args.optString("text")
        val hint = args.optString("target_hint").takeIf { it.isNotBlank() }
        val append = args.optBoolean("append", false)
        val ok = svc.inputText(text, hint, append)
        return if (ok) {
            ToolExecutionResult("input_text", jsonOk("Entered text"), "OK", "Entered text into field")
        } else {
            ToolExecutionResult("input_text", jsonErr("Unable to enter text (missing focus or sensitive field)."), "ERROR", "Text input failed")
        }
    }

    private fun execScroll(args: JSONObject): ToolExecutionResult {
        val svc = JarvisAccessibilityService.instance
            ?: return ToolExecutionResult("scroll_or_swipe", jsonErr("Accessibility Service offline"), "BLOCKED", "Accessibility offline")
        val dir = args.optString("direction", "DOWN")
        val ok = svc.scrollOrSwipe(dir)
        return if (ok) {
            ToolExecutionResult("scroll_or_swipe", jsonOk("Swiped $dir"), "OK", "Swiped $dir")
        } else {
            ToolExecutionResult("scroll_or_swipe", jsonErr("Invalid direction: $dir"), "ERROR", "Swipe failed")
        }
    }

    private fun execGlobalAction(args: JSONObject): ToolExecutionResult {
        val svc = JarvisAccessibilityService.instance
            ?: return ToolExecutionResult("global_action", jsonErr("Accessibility Service offline"), "BLOCKED", "Accessibility offline")
        val action = args.optString("action", "HOME")
        val ok = svc.performNamedGlobalAction(action)
        return if (ok) {
            ToolExecutionResult("global_action", jsonOk("Executed $action"), "OK", "Global action $action")
        } else {
            ToolExecutionResult("global_action", jsonErr("Failed global action: $action"), "ERROR", "Failed $action")
        }
    }

    private fun execOpenSettings(args: JSONObject): ToolExecutionResult {
        val panel = args.optString("panel", "GENERAL").uppercase(Locale.ROOT)
        val action = when {
            panel == "WIFI" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> Settings.Panel.ACTION_WIFI
            panel == "VOLUME" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> Settings.Panel.ACTION_VOLUME
            panel == "NFC" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> Settings.Panel.ACTION_NFC
            panel == "WIFI" -> Settings.ACTION_WIFI_SETTINGS
            panel == "BLUETOOTH" -> Settings.ACTION_BLUETOOTH_SETTINGS
            panel == "DISPLAY" -> Settings.ACTION_DISPLAY_SETTINGS
            panel == "ACCESSIBILITY" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            panel == "NOTIFICATIONS" -> Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
            panel == "ASSISTANT" -> Settings.ACTION_VOICE_INPUT_SETTINGS
            panel == "OVERLAY" -> Settings.ACTION_MANAGE_OVERLAY_PERMISSION
            panel == "WRITE_SETTINGS" -> Settings.ACTION_MANAGE_WRITE_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        val intent = Intent(action).apply {
            if (action == Settings.ACTION_MANAGE_OVERLAY_PERMISSION || action == Settings.ACTION_MANAGE_WRITE_SETTINGS) {
                data = Uri.parse("package:${context.packageName}")
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            ToolExecutionResult("open_settings", jsonOk("Opened $panel settings"), "OK", "Opened $panel settings")
        }.getOrElse {
            ToolExecutionResult("open_settings", jsonErr(it.message ?: "Cannot open settings"), "ERROR", "Settings error")
        }
    }

    private suspend fun execAdjustBrightness(args: JSONObject, settings: JarvisSettings): ToolExecutionResult {
        val pct = args.optInt("percent", 50).coerceIn(0, 100)
        if (!Settings.System.canWrite(context)) {
            return ToolExecutionResult("adjust_brightness", jsonErr("WRITE_SETTINGS permission not granted."), "BLOCKED", "Needs WRITE_SETTINGS")
        }
        if (settings.confirmSettingsChanges) {
            val ok = awaitConfirmation(
                ConfirmationRequest(
                    id = UUID.randomUUID().toString(),
                    toolName = "adjust_brightness",
                    title = "Adjust Brightness",
                    detail = "Set screen brightness to $pct%?",
                    argsJson = args.toString()
                )
            )
            if (!ok) return ToolExecutionResult("adjust_brightness", jsonErr("User denied brightness change."), "DENIED", "Denied brightness")
        }
        val value = (pct * 255) / 100
        return runCatching {
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, value)
            ToolExecutionResult("adjust_brightness", jsonOk("Brightness set to $pct%"), "OK", "Brightness -> $pct%")
        }.getOrElse {
            ToolExecutionResult("adjust_brightness", jsonErr(it.message ?: "Failed"), "ERROR", "Brightness error")
        }
    }

    private suspend fun execAdjustVolume(args: JSONObject, settings: JarvisSettings): ToolExecutionResult {
        val streamName = args.optString("stream", "MEDIA").uppercase(Locale.ROOT)
        val pct = args.optInt("percent", 50).coerceIn(0, 100)
        if (settings.confirmSettingsChanges) {
            val ok = awaitConfirmation(
                ConfirmationRequest(
                    id = UUID.randomUUID().toString(),
                    toolName = "adjust_volume",
                    title = "Adjust $streamName Volume",
                    detail = "Set $streamName volume to $pct%?",
                    argsJson = args.toString()
                )
            )
            if (!ok) return ToolExecutionResult("adjust_volume", jsonErr("User denied volume change."), "DENIED", "Denied volume")
        }
        val stream = when (streamName) {
            "RING" -> AudioManager.STREAM_RING
            "ALARM" -> AudioManager.STREAM_ALARM
            "NOTIFICATION" -> AudioManager.STREAM_NOTIFICATION
            else -> AudioManager.STREAM_MUSIC
        }
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return ToolExecutionResult("adjust_volume", jsonErr("AudioManager unavailable"), "ERROR", "No AudioManager")
        val max = am.getStreamMaxVolume(stream)
        return runCatching {
            am.setStreamVolume(stream, (pct * max) / 100, 0)
            ToolExecutionResult("adjust_volume", jsonOk("$streamName volume set to $pct%"), "OK", "$streamName -> $pct%")
        }.getOrElse {
            ToolExecutionResult("adjust_volume", jsonErr(it.message ?: "Volume blocked by DND"), "BLOCKED", "Volume restricted")
        }
    }

    private fun execFlashlight(args: JSONObject): ToolExecutionResult {
        val enabled = args.optBoolean("enabled", false)
        return runCatching {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            val id = cm?.cameraIdList?.firstOrNull() ?: error("No camera flash found")
            cm.setTorchMode(id, enabled)
            ToolExecutionResult("set_flashlight", jsonOk("Flashlight ${if (enabled) "ON" else "OFF"}"), "OK", "Torch ${if (enabled) "ON" else "OFF"}")
        }.getOrElse {
            ToolExecutionResult("set_flashlight", jsonErr(it.message ?: "Flashlight error"), "ERROR", "Torch failed")
        }
    }

    private fun execMediaControl(args: JSONObject): ToolExecutionResult {
        val cmd = args.optString("command", "PLAY_PAUSE").uppercase(Locale.ROOT)
        val keyCode = when (cmd) {
            "PLAY" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "PAUSE" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "NEXT" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "PREVIOUS" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "STOP" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return ToolExecutionResult("media_control", jsonErr("AudioManager unavailable"), "ERROR", "Media failed")
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        return ToolExecutionResult("media_control", jsonOk("Dispatched media $cmd"), "OK", "Media $cmd")
    }

    private fun execSearchContacts(args: JSONObject): ToolExecutionResult {
        val query = args.optString("query")
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return ToolExecutionResult("search_contacts", jsonErr("READ_CONTACTS permission not granted."), "BLOCKED", "Needs Contacts permission")
        }
        val results = JSONArray()
        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ? OR ${ContactsContract.CommonDataKinds.Phone.NUMBER} LIKE ?",
                arrayOf("%$query%", "%$query%"),
                null
            )?.use { c ->
                while (c.moveToNext() && results.length() < 12) {
                    results.put(JSONObject().apply {
                        put("name", c.getString(0))
                        put("number", c.getString(1))
                    })
                }
            }
        }
        return ToolExecutionResult("search_contacts", JSONObject().put("contacts", results).toString(), "OK", "Found ${results.length()} contacts")
    }

    @SuppressLint("MissingPermission")
    private suspend fun execInitiateCall(args: JSONObject): ToolExecutionResult {
        val number = args.optString("number")
        val name = args.optString("contact_name", number)
        val direct = args.optBoolean("direct_call", false)
        if (direct) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
                return ToolExecutionResult("initiate_call", jsonErr("CALL_PHONE permission missing. Opening dialer instead."), "BLOCKED", "Missing CALL_PHONE")
            }
            val approved = awaitConfirmation(
                ConfirmationRequest(
                    id = UUID.randomUUID().toString(),
                    toolName = "initiate_call",
                    title = "Confirm Direct Call",
                    detail = "Place a direct phone call to $name ($number)?",
                    argsJson = args.toString()
                )
            )
            if (!approved) {
                return ToolExecutionResult("initiate_call", jsonErr("Call cancelled by user."), "DENIED", "Call denied")
            }
            val intent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$number")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            return ToolExecutionResult("initiate_call", jsonOk("Calling $name"), "CONFIRMED", "Calling $name")
        }
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return ToolExecutionResult("initiate_call", jsonOk("Opened dialer for $name"), "OK", "Dialer -> $name")
    }

    private suspend fun execDraftMessage(args: JSONObject): ToolExecutionResult {
        val channel = args.optString("channel", "SMS").uppercase(Locale.ROOT)
        val recipient = args.optString("recipient")
        val subject = args.optString("subject")
        val body = args.optString("body")
        val approved = awaitConfirmation(
            ConfirmationRequest(
                id = UUID.randomUUID().toString(),
                toolName = "draft_message",
                title = "Confirm $channel Draft",
                detail = "To: $recipient\n\"${body.take(180)}\"",
                argsJson = args.toString()
            )
        )
        if (!approved) {
            return ToolExecutionResult("draft_message", jsonErr("Message draft cancelled by user."), "DENIED", "Draft denied")
        }
        return runCatching {
            val intent = when (channel) {
                "EMAIL" -> Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$recipient")).apply {
                    putExtra(Intent.EXTRA_SUBJECT, subject)
                    putExtra(Intent.EXTRA_TEXT, body)
                }
                "WHATSAPP" -> Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://wa.me/${recipient.filter { it.isDigit() }}?text=${URLEncoder.encode(body, "UTF-8")}")
                )
                else -> Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$recipient")).apply {
                    putExtra("sms_body", body)
                }
            }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            ToolExecutionResult("draft_message", jsonOk("Opened $channel draft to $recipient"), "CONFIRMED", "$channel draft ready")
        }.getOrElse {
            ToolExecutionResult("draft_message", jsonErr(it.message ?: "Unable to open messaging app"), "ERROR", "Draft error")
        }
    }

    private suspend fun execGetNotifications(args: JSONObject): ToolExecutionResult {
        val limit = args.optInt("limit", 12).coerceIn(1, 50)
        val list = repository.getRecentNotifications(limit)
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().apply {
                put("app", it.appLabel)
                put("title", it.title)
                put("text", it.text)
                put("time", SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(it.postedAt)))
            })
        }
        return ToolExecutionResult("get_notifications", JSONObject().put("notifications", arr).toString(), "OK", "${list.size} notifications")
    }

    private fun execGetCalendar(args: JSONObject): ToolExecutionResult {
        val days = args.optInt("days_ahead", 2)
        val events = contextProvider.getCalendarEvents(days)
        val fmt = SimpleDateFormat("EEE d MMM HH:mm", Locale.getDefault())
        val arr = JSONArray()
        events.forEach {
            arr.put(JSONObject().apply {
                put("title", it.title)
                put("start", fmt.format(Date(it.startMs)))
                put("end", fmt.format(Date(it.endMs)))
                put("location", it.location)
                put("conflict", it.hasConflict)
            })
        }
        val conflicts = events.count { it.hasConflict }
        return ToolExecutionResult(
            "get_calendar_events",
            JSONObject().put("events", arr).put("conflicts", conflicts).toString(),
            "OK",
            "${events.size} events ($conflicts conflicts)"
        )
    }

    private fun execCreateCalendar(args: JSONObject): ToolExecutionResult {
        val title = args.optString("title")
        val startMs = args.optLong("start_epoch_ms", System.currentTimeMillis() + 3600_000L)
        val duration = args.optInt("duration_minutes", 60)
        val (ok, msg) = contextProvider.createCalendarEvent(
            title, startMs, duration, args.optString("location"), args.optString("notes")
        )
        return ToolExecutionResult("create_calendar_event", if (ok) jsonOk(msg) else jsonErr(msg), if (ok) "OK" else "BLOCKED", msg)
    }

    private fun execAlarmOrTimer(args: JSONObject): ToolExecutionResult {
        val type = args.optString("type", "TIMER").uppercase(Locale.ROOT)
        val label = args.optString("label", "Jarvis")
        val intent = if (type == "ALARM") {
            Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, args.optInt("hour", 7))
                putExtra(AlarmClock.EXTRA_MINUTES, args.optInt("minute", 0))
                putExtra(AlarmClock.EXTRA_MESSAGE, label)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            }
        } else {
            Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, args.optInt("duration_seconds", 60).coerceAtLeast(1))
                putExtra(AlarmClock.EXTRA_MESSAGE, label)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            }
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            ToolExecutionResult("set_alarm_or_timer", jsonOk("Set $type '$label'"), "OK", "Set $type")
        }.getOrElse {
            ToolExecutionResult("set_alarm_or_timer", jsonErr(it.message ?: "Clock intent failed"), "ERROR", "Clock failed")
        }
    }

    private suspend fun execSaveMemory(args: JSONObject): ToolExecutionResult {
        val category = args.optString("category", "Fact")
        val content = args.optString("content")
        val tags = args.optString("tags")
        val confirmed = args.optBoolean("confirmed", true)
        val (id, merged) = repository.saveMemorySmart(category, content, tags, confirmed)
        val msg = if (merged) "Merged into existing memory #$id" else "Saved memory #$id"
        return ToolExecutionResult("save_memory", jsonOk(msg), "OK", msg)
    }

    private suspend fun execSearchMemory(args: JSONObject): ToolExecutionResult {
        val query = args.optString("query")
        val found = repository.searchMemories(query)
        val arr = JSONArray()
        found.forEach {
            arr.put(JSONObject().apply {
                put("category", it.category)
                put("content", it.content)
                put("confirmed", it.confirmed)
                put("confidence", it.confidence)
            })
        }
        return ToolExecutionResult("search_memory", JSONObject().put("memories", arr).toString(), "OK", "${found.size} memories matched")
    }

    private suspend fun execManageNote(args: JSONObject): ToolExecutionResult {
        val action = args.optString("action", "LIST").uppercase(Locale.ROOT)
        return when (action) {
            "CREATE" -> {
                val id = repository.createNote(args.optString("title", "Note"), args.optString("body"), args.optBoolean("is_task", false))
                ToolExecutionResult("manage_note", jsonOk("Created note #$id"), "OK", "Created note #$id")
            }
            "DELETE" -> {
                val id = args.optLong("id", -1)
                val approved = awaitConfirmation(
                    ConfirmationRequest(
                        id = UUID.randomUUID().toString(),
                        toolName = "manage_note",
                        title = "Delete Note #$id",
                        detail = "Permanently delete this note from local storage?",
                        argsJson = args.toString()
                    )
                )
                if (!approved) return ToolExecutionResult("manage_note", jsonErr("Deletion cancelled."), "DENIED", "Delete denied")
                repository.deleteNote(id)
                ToolExecutionResult("manage_note", jsonOk("Deleted note #$id"), "CONFIRMED", "Deleted note #$id")
            }
            "COMPLETE" -> {
                val id = args.optLong("id", -1)
                val target = repository.getAllNotes().firstOrNull { it.id == id }
                    ?: return ToolExecutionResult("manage_note", jsonErr("Note not found"), "ERROR", "Note missing")
                repository.updateNote(target.copy(completed = true))
                ToolExecutionResult("manage_note", jsonOk("Marked note #$id complete"), "OK", "Completed note #$id")
            }
            else -> {
                val q = args.optString("body")
                val notes = repository.getAllNotes().filter {
                    q.isBlank() || it.title.contains(q, true) || it.body.contains(q, true)
                }
                val arr = JSONArray()
                notes.take(20).forEach {
                    arr.put(JSONObject().apply {
                        put("id", it.id)
                        put("title", it.title)
                        put("body", it.body)
                        put("completed", it.completed)
                    })
                }
                ToolExecutionResult("manage_note", JSONObject().put("notes", arr).toString(), "OK", "${notes.size} notes")
            }
        }
    }

    private suspend fun execScheduleReminder(args: JSONObject): ToolExecutionResult {
        val title = args.optString("title", "Jarvis Reminder")
        val detail = args.optString("detail")
        val repeatRule = JarvisRepository.normalizeRepeatRule(args.optString("repeat_rule", "NONE"))
        val triggerAt = if (args.has("trigger_epoch_ms") && args.optLong("trigger_epoch_ms") > System.currentTimeMillis()) {
            args.optLong("trigger_epoch_ms")
        } else {
            System.currentTimeMillis() + args.optInt("minutes_from_now", 15).coerceAtLeast(1) * 60_000L
        }
        val id = repository.scheduleTask(title, detail, triggerAt, "REMINDER", repeatRule)
        BriefingAlarmReceiver.scheduleReminderAlarm(context, id, title, detail, triggerAt, repeatRule)
        val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(triggerAt))
        val suffix = if (repeatRule != "NONE") " ($repeatRule)" else ""
        return ToolExecutionResult("schedule_reminder", jsonOk("Scheduled reminder #$id for $timeStr$suffix"), "OK", "Reminder at $timeStr$suffix")
    }

    private suspend fun execReplyToNotification(args: JSONObject): ToolExecutionResult {
        val query = args.optString("target_query").trim()
        val message = args.optString("message").trim()
        if (message.isBlank()) {
            return ToolExecutionResult("reply_to_notification", jsonErr("Reply message is empty."), "ERROR", "Empty reply")
        }
        val target = JarvisNotificationListenerService.findReplyTarget(query)
            ?: return ToolExecutionResult(
                "reply_to_notification",
                jsonErr("No replyable notification found matching '$query'. Ensure Notification Listener is enabled."),
                "ERROR",
                "No reply target"
            )
        val approved = awaitConfirmation(
            ConfirmationRequest(
                id = UUID.randomUUID().toString(),
                toolName = "reply_to_notification",
                title = "Reply to ${target.title} (${target.appLabel})",
                detail = message,
                argsJson = args.toString()
            )
        )
        if (!approved) {
            return ToolExecutionResult("reply_to_notification", jsonErr("Reply cancelled by user."), "DENIED", "Reply cancelled")
        }
        return JarvisNotificationListenerService.sendInlineReply(context, target, message).fold(
            onSuccess = {
                ToolExecutionResult(
                    "reply_to_notification",
                    jsonOk("Sent inline reply to ${target.title} via ${target.appLabel}"),
                    "CONFIRMED",
                    "Replied to ${target.title}"
                )
            },
            onFailure = {
                ToolExecutionResult("reply_to_notification", jsonErr(it.message ?: "Inline reply failed"), "ERROR", "Reply failed")
            }
        )
    }

    private suspend fun execRecallScreenHistory(args: JSONObject): ToolExecutionResult {
        val entries = repository.getRecentScreenHistory(args.optInt("limit", 10))
        val arr = JSONArray()
        entries.forEach {
            arr.put(JSONObject().apply {
                put("package", it.packageName)
                put("summary", it.summary)
                put("redacted", it.redacted)
            })
        }
        return ToolExecutionResult("recall_screen_history", JSONObject().put("history", arr).toString(), "OK", "${entries.size} screen snapshots")
    }

    private suspend fun execBriefingData(settings: JarvisSettings, kind: String): ToolExecutionResult {
        val snap = contextProvider.captureFullSnapshot(settings.fallbackWeatherCity)
        val notes = repository.getAllNotes().take(8)
        val tasks = repository.getPendingTasks().take(8)
        val notifs = repository.getRecentNotifications(8)
        val headlines = if (settings.webSearchGroundingEnabled) {
            val res = geminiRest.webResearch(
                keyStore.getSecret(SecureKeyStore.SLOT_GEMINI_API_KEY),
                settings.preferredTextModelId,
                "Give 3 concise top world and tech headlines for today in plain bullet text."
            )
            res.text
        } else ""
        val obj = JSONObject().apply {
            put("kind", kind)
            put("context", contextProvider.formatCompactSummary(snap))
            put("pendingTasks", JSONArray(tasks.map { it.title }))
            put("openNotes", JSONArray(notes.filter { !it.completed }.map { it.title }))
            put("recentNotifications", JSONArray(notifs.map { "${it.appLabel}: ${it.title}" }))
            if (headlines.isNotBlank()) put("headlines", headlines)
        }
        return ToolExecutionResult(
            if (kind == "MORNING") "get_morning_briefing_data" else "get_evening_summary_data",
            obj.toString(),
            "OK",
            "$kind briefing data gathered"
        )
    }

    private suspend fun execSystemStatus(settings: JarvisSettings): ToolExecutionResult {
        val snap = contextProvider.captureFullSnapshot(settings.fallbackWeatherCity)
        val p = snap.permissions
        val memories = repository.getAllMemories().size
        val skills = repository.getAllSkills().size
        val obj = JSONObject().apply {
            put("textModel", settings.preferredTextModelId.ifBlank { "None selected" })
            put("liveModel", settings.preferredLiveModelId.ifBlank { "None selected" })
            put("batteryPercent", snap.batteryPercent)
            put("charging", snap.isCharging)
            put("network", snap.networkSummary)
            put("bluetooth", JSONArray(snap.bluetoothDevices))
            put("memoriesCount", memories)
            put("skillsCount", skills)
            put("permissions", JSONObject().apply {
                put("microphone", p.microphone)
                put("camera", p.camera)
                put("accessibility", p.accessibility)
                put("notificationListener", p.notificationListener)
                put("overlay", p.overlay)
                put("writeSettings", p.writeSettings)
                put("dndPolicy", p.dndPolicy)
                put("calendar", p.calendarRead)
                put("contacts", p.contacts)
            })
        }
        return ToolExecutionResult("get_system_status", obj.toString(), "OK", "System diagnostics ready")
    }

    private suspend fun execReplaySkill(args: JSONObject): ToolExecutionResult {
        val name = args.optString("skill_name")
        val skill = repository.findSkill(name)
            ?: return ToolExecutionResult("replay_skill", jsonErr("Skill '$name' not found"), "ERROR", "Skill missing")
        val svc = JarvisAccessibilityService.instance
            ?: return ToolExecutionResult("replay_skill", jsonErr("Accessibility Service required to replay skills"), "BLOCKED", "Accessibility offline")
        if (skill.targetPackage.isNotBlank()) {
            ProtocolEngine.launchAppByName(context, skill.targetPackage)
            delay(800)
        }
        val arr = runCatching { JSONArray(skill.stepsJson) }.getOrDefault(JSONArray())
        var executed = 0
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            val ok = when (s.optString("action")) {
                "CLICK" -> svc.tapElement(s.optString("targetText"), s.optString("viewId"), null, null)
                "TEXT" -> svc.inputText(s.optString("targetText"), null, false)
                "SCROLL" -> svc.scrollOrSwipe("DOWN")
                else -> false
            }
            if (ok) executed++
            delay(450)
        }
        repository.incrementSkillUse(skill.id)
        return ToolExecutionResult("replay_skill", jsonOk("Replayed '${skill.name}' ($executed/${arr.length()} steps)"), "OK", "Replayed ${skill.name}")
    }

    private suspend fun execWebResearch(args: JSONObject, settings: JarvisSettings): ToolExecutionResult {
        if (!settings.webSearchGroundingEnabled) {
            return ToolExecutionResult("web_research", jsonErr("Web search grounding is disabled in System settings."), "BLOCKED", "Web search disabled")
        }
        val query = args.optString("query")
        val res = geminiRest.webResearch(
            keyStore.getSecret(SecureKeyStore.SLOT_GEMINI_API_KEY),
            settings.preferredTextModelId,
            query
        )
        return if (res.error == null) {
            ToolExecutionResult("web_research", JSONObject().put("summary", res.text).put("latencyMs", res.latencyMs).toString(), "OK", "Researched: $query")
        } else {
            ToolExecutionResult("web_research", jsonErr(res.error), "ERROR", "Web research failed")
        }
    }

    private suspend fun execHaList(args: JSONObject, settings: JarvisSettings): ToolExecutionResult {
        val domain = args.optString("domain").takeIf { it.isNotBlank() }
        val token = keyStore.getSecret(SecureKeyStore.SLOT_HOME_ASSISTANT_TOKEN)
        val res = homeAssistant.listEntities(settings.homeAssistantUrl, token, domain)
        return res.fold(
            onSuccess = { list ->
                val arr = JSONArray()
                list.take(40).forEach {
                    arr.put(JSONObject().apply {
                        put("entity_id", it.entityId)
                        put("name", it.friendlyName)
                        put("state", it.state)
                    })
                }
                ToolExecutionResult("home_assistant_list_entities", JSONObject().put("entities", arr).toString(), "OK", "${list.size} HA entities")
            },
            onFailure = {
                ToolExecutionResult("home_assistant_list_entities", jsonErr(it.message ?: "HA error"), "ERROR", "HA list failed")
            }
        )
    }

    private suspend fun execHaControl(args: JSONObject, settings: JarvisSettings): ToolExecutionResult {
        val domain = args.optString("domain")
        val service = args.optString("service")
        val entityId = args.optString("entity_id")
        if (HomeAssistantClient.isSensitiveDomain(domain) && settings.confirmSensitiveHomeAssistant) {
            val approved = awaitConfirmation(
                ConfirmationRequest(
                    id = UUID.randomUUID().toString(),
                    toolName = "home_assistant_control",
                    title = "Confirm Smart Home Action",
                    detail = "Execute $domain.$service on $entityId?",
                    argsJson = args.toString()
                )
            )
            if (!approved) {
                return ToolExecutionResult("home_assistant_control", jsonErr("Sensitive smart-home command denied."), "DENIED", "Denied $entityId")
            }
        }
        val token = keyStore.getSecret(SecureKeyStore.SLOT_HOME_ASSISTANT_TOKEN)
        val (ok, msg) = homeAssistant.callService(settings.homeAssistantUrl, token, domain, service, entityId)
        return ToolExecutionResult("home_assistant_control", if (ok) jsonOk(msg) else jsonErr(msg), if (ok) "OK" else "ERROR", msg)
    }

    private suspend fun execActivateProtocol(args: JSONObject, settings: JarvisSettings): ToolExecutionResult {
        val name = args.optString("name")
        val protocols = ProtocolEngine.decode(settings.protocolsJson)
        val matched = ProtocolEngine.matchProtocol(protocols, name)
            ?: return ToolExecutionResult("activate_protocol", jsonErr("Protocol '$name' not found."), "ERROR", "Protocol not found")
        val report = ProtocolEngine.execute(context, matched, settings, keyStore, homeAssistant)
        if (report.triggerBriefing.isNotBlank()) onProtocolBriefing(report.triggerBriefing)
        val obj = JSONObject().apply {
            put("protocol", report.protocolName)
            put("steps", JSONArray(report.steps))
            put("announcement", report.announcement)
        }
        return ToolExecutionResult("activate_protocol", obj.toString(), "OK", "Protocol ${report.protocolName} activated")
    }

    private fun execHighlightTarget(args: JSONObject): ToolExecutionResult {
        val x = args.optDouble("x_norm", 0.5)
        val y = args.optDouble("y_norm", 0.5)
        val label = args.optString("label", "TARGET")
        val callout = com.example.ai.VisionCallout.fromCoordinates(x, y, label)
        com.example.system.JarvisAppStateBus.addVisionCallout(callout)
        return ToolExecutionResult(
            "highlight_target",
            jsonOk("Highlighted '${callout.label}' at (${"%.2f".format(callout.xNorm)}, ${"%.2f".format(callout.yNorm)})"),
            "OK",
            "Target: ${callout.label}"
        )
    }

    private fun jsonOk(message: String): String = JSONObject().put("ok", true).put("message", message).toString()
    private fun jsonErr(error: String): String = JSONObject().put("ok", false).put("error", error).toString()
}
