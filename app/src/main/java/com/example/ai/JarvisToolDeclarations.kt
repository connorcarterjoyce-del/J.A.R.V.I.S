package com.example.ai

import org.json.JSONArray
import org.json.JSONObject

/**
 * Declares every native Android, Memory, Briefing, Research, Smart Home, and Protocol tool for Gemini.
 * Note: web_research executes via a separate grounded generateContent request to avoid Gemini tool conflicts.
 */
object JarvisToolDeclarations {

    val ALL_TOOL_NAMES: List<String> = listOf(
        "launch_app",
        "read_screen",
        "tap_element",
        "input_text",
        "scroll_or_swipe",
        "global_action",
        "open_settings",
        "adjust_brightness",
        "adjust_volume",
        "set_flashlight",
        "media_control",
        "search_contacts",
        "initiate_call",
        "draft_message",
        "get_notifications",
        "get_calendar_events",
        "create_calendar_event",
        "set_alarm_or_timer",
        "save_memory",
        "search_memory",
        "manage_note",
        "schedule_reminder",
        "recall_screen_history",
        "get_morning_briefing_data",
        "get_evening_summary_data",
        "get_system_status",
        "replay_skill",
        "web_research",
        "home_assistant_list_entities",
        "home_assistant_control",
        "activate_protocol"
    )

    fun buildFunctionDeclarations(): JSONArray {
        return JSONArray().apply {
            put(fn("launch_app", "Launch an installed Android app by name or package name.", obj(
                "app_name" to str("App display name or package name")
            ), listOf("app_name")))

            put(fn("read_screen", "Read the current visible screen hierarchy via Accessibility (sensitive apps automatically redacted).", obj()))

            put(fn("tap_element", "Tap an element on screen by text, viewId, or x/y coordinates.", obj(
                "text" to str("Visible text or content description"),
                "view_id" to str("Accessibility view resource ID"),
                "x" to num("X screen pixel coordinate"),
                "y" to num("Y screen pixel coordinate"),
                "long_press" to bool("Perform a long press instead of tap")
            )))

            put(fn("input_text", "Input or append text into a focused or specified field.", obj(
                "text" to str("Text to enter"),
                "target_hint" to str("Optional label/hint of input field"),
                "append" to bool("Append to existing text instead of replacing")
            ), listOf("text")))

            put(fn("scroll_or_swipe", "Scroll or swipe the screen in a direction.", obj(
                "direction" to str("UP, DOWN, LEFT, or RIGHT")
            ), listOf("direction")))

            put(fn("global_action", "Perform a global Android navigation/system action.", obj(
                "action" to str("BACK, HOME, RECENTS, NOTIFICATIONS, QUICK_SETTINGS, or SCREENSHOT")
            ), listOf("action")))

            put(fn("open_settings", "Open an Android Settings screen or Settings Panel.", obj(
                "panel" to str("WIFI, VOLUME, NFC, BLUETOOTH, DISPLAY, ACCESSIBILITY, NOTIFICATIONS, ASSISTANT, OVERLAY, WRITE_SETTINGS, or GENERAL")
            ), listOf("panel")))

            put(fn("adjust_brightness", "Adjust screen brightness level (0-100).", obj(
                "percent" to intProp("Brightness percentage from 0 to 100")
            ), listOf("percent")))

            put(fn("adjust_volume", "Adjust Android audio stream volume.", obj(
                "stream" to str("MEDIA, RING, ALARM, or NOTIFICATION"),
                "percent" to intProp("Volume percentage 0-100")
            ), listOf("stream", "percent")))

            put(fn("set_flashlight", "Turn the rear flashlight torch on or off.", obj(
                "enabled" to bool("True to turn on, false to turn off")
            ), listOf("enabled")))

            put(fn("media_control", "Control media playback via media key dispatch.", obj(
                "command" to str("PLAY_PAUSE, PLAY, PAUSE, NEXT, PREVIOUS, or STOP")
            ), listOf("command")))

            put(fn("search_contacts", "Search device contacts by name or number.", obj(
                "query" to str("Name or phone fragment")
            ), listOf("query")))

            put(fn("initiate_call", "Open dialer or place an approved direct call.", obj(
                "number" to str("Phone number"),
                "contact_name" to str("Optional contact display name"),
                "direct_call" to bool("True to place call directly after confirmation gate")
            ), listOf("number")))

            put(fn("draft_message", "Prepare an SMS, WhatsApp, or Email draft (confirmation required before sending).", obj(
                "channel" to str("SMS, WHATSAPP, or EMAIL"),
                "recipient" to str("Phone number, handle, or email address"),
                "subject" to str("Optional subject for email"),
                "body" to str("Message body")
            ), listOf("channel", "recipient", "body")))

            put(fn("get_notifications", "Read recent non-sensitive notifications captured by NotificationListenerService.", obj(
                "limit" to intProp("Maximum number of notifications to return")
            )))

            put(fn("get_calendar_events", "Fetch calendar events and detect overlapping conflicts.", obj(
                "days_ahead" to intProp("Number of days ahead to query (default 2)")
            )))

            put(fn("create_calendar_event", "Create a calendar event.", obj(
                "title" to str("Event title"),
                "start_epoch_ms" to num("Start time in epoch milliseconds"),
                "duration_minutes" to intProp("Duration in minutes"),
                "location" to str("Optional location"),
                "notes" to str("Optional description")
            ), listOf("title", "start_epoch_ms")))

            put(fn("set_alarm_or_timer", "Set a device alarm or countdown timer.", obj(
                "type" to str("ALARM or TIMER"),
                "label" to str("Label"),
                "hour" to intProp("Hour 0-23 for ALARM"),
                "minute" to intProp("Minute 0-59 for ALARM"),
                "duration_seconds" to intProp("Seconds for TIMER")
            ), listOf("type")))

            put(fn("save_memory", "Save a personal fact, preference, routine, contact note, or context to persistent memory.", obj(
                "category" to str("Fact, Preference, Routine, Contact, or Context"),
                "content" to str("Memory content"),
                "tags" to str("Comma-separated tags"),
                "confirmed" to bool("True if explicitly stated by user, false if inferred")
            ), listOf("category", "content")))

            put(fn("search_memory", "Search persistent Memory Centre.", obj(
                "query" to str("Search query")
            ), listOf("query")))

            put(fn("manage_note", "Create, list, search, complete, or delete a note/task.", obj(
                "action" to str("CREATE, LIST, SEARCH, COMPLETE, or DELETE"),
                "id" to intProp("Note ID for COMPLETE or DELETE"),
                "title" to str("Note title"),
                "body" to str("Note body or search query"),
                "is_task" to bool("Whether note is a checklist task")
            ), listOf("action")))

            put(fn("schedule_reminder", "Schedule a persistent Room reminder with AlarmManager notification.", obj(
                "title" to str("Reminder title"),
                "detail" to str("Optional detail"),
                "minutes_from_now" to intProp("Trigger delay in minutes"),
                "trigger_epoch_ms" to num("Optional exact trigger epoch milliseconds")
            ), listOf("title")))

            put(fn("recall_screen_history", "Recall recent redacted-safe screen observations.", obj(
                "limit" to intProp("Maximum entries to return")
            )))

            put(fn("get_morning_briefing_data", "Gather live context, weather, calendar, notifications, tasks, and optional headlines for the Morning Briefing.", obj()))

            put(fn("get_evening_summary_data", "Gather live context, completed notes, upcoming events, and summary data for the Evening Briefing.", obj()))

            put(fn("get_system_status", "Report real-time status of models, permissions, battery, network, Bluetooth, memories, and skills.", obj()))

            put(fn("replay_skill", "Replay a recorded Teach Jarvis automation skill by name.", obj(
                "skill_name" to str("Saved skill name")
            ), listOf("skill_name")))

            put(fn("web_research", "Execute live Google Search grounded web research via Gemini.", obj(
                "query" to str("Focused search query")
            ), listOf("query")))

            put(fn("home_assistant_list_entities", "List Home Assistant entities optionally filtered by domain.", obj(
                "domain" to str("Optional domain filter e.g. light, switch, climate, lock")
            )))

            put(fn("home_assistant_control", "Call a Home Assistant service on an entity (confirmation required for lock, alarm_control_panel, cover).", obj(
                "domain" to str("HA domain e.g. light, switch, lock, climate"),
                "service" to str("Service e.g. turn_on, turn_off, toggle, lock"),
                "entity_id" to str("Entity ID e.g. light.living_room")
            ), listOf("domain", "service", "entity_id")))

            put(fn("activate_protocol", "Activate a named Jarvis Protocol macro (e.g. Focus, Driving, Evening, Morning, or custom).", obj(
                "name" to str("Protocol name")
            ), listOf("name")))
        }
    }

    private fun fn(
        name: String,
        description: String,
        properties: JSONObject,
        required: List<String> = emptyList()
    ): JSONObject = JSONObject().apply {
        put("name", name)
        put("description", description)
        put("parameters", JSONObject().apply {
            put("type", "OBJECT")
            put("properties", properties)
            if (required.isNotEmpty()) put("required", JSONArray(required))
        })
    }

    private fun obj(vararg entries: Pair<String, JSONObject>): JSONObject =
        JSONObject().apply { entries.forEach { put(it.first, it.second) } }

    private fun str(desc: String): JSONObject = JSONObject().apply {
        put("type", "STRING")
        put("description", desc)
    }

    private fun intProp(desc: String): JSONObject = JSONObject().apply {
        put("type", "INTEGER")
        put("description", desc)
    }

    private fun num(desc: String): JSONObject = JSONObject().apply {
        put("type", "NUMBER")
        put("description", desc)
    }

    private fun bool(desc: String): JSONObject = JSONObject().apply {
        put("type", "BOOLEAN")
        put("description", desc)
    }
}
