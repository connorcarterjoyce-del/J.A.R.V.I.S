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
        "activate_protocol",
        "highlight_target",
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
        "reply_to_notification",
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

    /**
     * Returns only the tools relevant to the active specialist mode so Gemini requests stay
     * lean (~2-5 KB instead of ~19 KB for all 60 tools), reducing latency and throttling spikes.
     */
    fun toolNamesForMode(mode: SpecialistMode): Set<String> = when (mode) {
        SpecialistMode.REASONING -> setOf(
            "web_research", "save_memory", "search_memory", "calculate_math",
            "convert_units", "get_world_clock", "lookup_definition", "get_system_status"
        )
        SpecialistMode.RESEARCH -> setOf(
            "web_research", "fetch_webpage_text", "get_weather_forecast", "currency_convert",
            "convert_units", "calculate_math", "lookup_definition", "get_world_clock",
            "find_nearby", "open_url"
        )
        SpecialistMode.SCHEDULING -> setOf(
            "get_morning_briefing_data", "get_evening_summary_data", "get_calendar_events",
            "create_calendar_event", "set_alarm_or_timer", "schedule_reminder",
            "get_world_clock", "get_weather_forecast", "get_notifications", "manage_note"
        )
        SpecialistMode.COMMUNICATIONS -> setOf(
            "search_contacts", "initiate_call", "draft_message", "get_notifications",
            "reply_to_notification", "triage_inbox_notifications", "send_self_notification",
            "share_content", "copy_to_clipboard"
        )
        SpecialistMode.TASK_PLANNING -> setOf(
            "manage_note", "schedule_reminder", "manage_habit", "log_expense",
            "get_expense_summary", "list_voice_memos", "save_memory", "search_memory",
            "calculate_math", "copy_to_clipboard"
        )
        SpecialistMode.PERSONAL_MEMORY -> setOf(
            "save_memory", "search_memory", "recall_screen_history", "list_voice_memos",
            "manage_note", "save_parking_spot", "recall_parking_spot"
        )
        SpecialistMode.SYSTEM_DIAGNOSTICS -> setOf(
            "get_system_status", "get_storage_and_memory", "open_settings",
            "read_clipboard", "get_notifications", "send_self_notification", "list_place_triggers"
        )
        SpecialistMode.VISUAL_UNDERSTANDING -> setOf(
            "highlight_target", "read_screen", "tap_element", "recall_screen_history",
            "copy_to_clipboard", "manage_note", "log_expense", "web_research"
        )
        SpecialistMode.PHONE_CONTROL -> setOf(
            "launch_app", "read_screen", "tap_element", "input_text", "scroll_or_swipe",
            "global_action", "open_settings", "adjust_brightness", "adjust_volume",
            "set_flashlight", "media_control", "play_media", "set_ringer_mode", "toggle_dnd",
            "read_clipboard", "copy_to_clipboard", "share_content", "navigate_to", "find_nearby",
            "open_url", "save_parking_spot", "recall_parking_spot", "home_assistant_list_entities",
            "home_assistant_control", "activate_protocol", "replay_skill", "add_place_trigger",
            "list_place_triggers"
        )
    }

    fun buildFunctionDeclarationsForMode(mode: SpecialistMode): JSONArray {
        val allowed = toolNamesForMode(mode)
        val all = buildFunctionDeclarations()
        val filtered = JSONArray()
        for (i in 0 until all.length()) {
            val obj = all.optJSONObject(i) ?: continue
            if (obj.optString("name") in allowed) filtered.put(obj)
        }
        return filtered
    }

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

            put(fn("schedule_reminder", "Schedule a persistent Room reminder with Done/Snooze notification actions and optional recurrence.", obj(
                "title" to str("Reminder title"),
                "detail" to str("Optional detail"),
                "minutes_from_now" to intProp("Trigger delay in minutes"),
                "trigger_epoch_ms" to num("Optional exact trigger epoch milliseconds"),
                "repeat_rule" to str("NONE, DAILY, WEEKLY, or WEEKDAYS")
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

            put(fn("highlight_target", "Draw a glowing holographic targeting callout ring over the live camera or screen HUD at normalized coordinates (0.0 to 1.0).", obj(
                "x_norm" to num("Horizontal normalized position 0.0 (left) to 1.0 (right)"),
                "y_norm" to num("Vertical normalized position 0.0 (top) to 1.0 (bottom)"),
                "label" to str("Short uppercase label for the highlighted object or button")
            ), listOf("x_norm", "y_norm", "label")))

            put(fn("read_clipboard", "Read current device clipboard text (sensitive cards/OTPs redacted).", obj()))

            put(fn("copy_to_clipboard", "Copy text to the Android clipboard.", obj(
                "text" to str("Text to copy"),
                "label" to str("Optional clipboard label")
            ), listOf("text")))

            put(fn("share_content", "Open the Android share sheet for text or URLs.", obj(
                "title" to str("Share title"),
                "text" to str("Text or link to share")
            ), listOf("text")))

            put(fn("set_ringer_mode", "Change phone ringer mode.", obj(
                "mode" to str("NORMAL, VIBRATE, or SILENT")
            ), listOf("mode")))

            put(fn("toggle_dnd", "Enable or disable Do Not Disturb mode (requires policy access).", obj(
                "enabled" to bool("True to enable DND, false to disable")
            ), listOf("enabled")))

            put(fn("navigate_to", "Start turn-by-turn Maps navigation to a destination.", obj(
                "destination" to str("Address or place name")
            ), listOf("destination")))

            put(fn("find_nearby", "Search nearby places on maps (e.g. coffee, fuel, pharmacy, parking).", obj(
                "query" to str("Place category or name")
            ), listOf("query")))

            put(fn("open_url", "Open a validated http/https URL in the default browser.", obj(
                "url" to str("Full http:// or https:// URL")
            ), listOf("url")))

            put(fn("get_storage_and_memory", "Report real device RAM and internal storage availability.", obj()))

            put(fn("get_weather_forecast", "Fetch a 7-day weather forecast via Open-Meteo for any city.", obj(
                "city" to str("City name (blank uses fallback city)")
            )))

            put(fn("currency_convert", "Convert currency using live exchange rates.", obj(
                "amount" to num("Amount to convert"),
                "from" to str("3-letter source currency code e.g. GBP"),
                "to" to str("3-letter target currency code e.g. USD")
            ), listOf("amount", "from", "to")))

            put(fn("calculate_math", "Evaluate a mathematical expression accurately (supports +, -, *, /, ^, %, sqrt, sin, cos, tan, log, ln, abs, pi, e).", obj(
                "expression" to str("Math expression e.g. sqrt(144) + 15 * 2")
            ), listOf("expression")))

            put(fn("lookup_definition", "Look up an English word definition, phonetic spelling, and usage example.", obj(
                "word" to str("Word to define")
            ), listOf("word")))

            put(fn("save_parking_spot", "Save the user's current GPS parking coordinates and note to persistent memory.", obj(
                "note" to str("Optional parking note e.g. Level 2 Bay 14")
            )))

            put(fn("recall_parking_spot", "Recall the saved parking spot and optionally launch walking navigation back to it.", obj(
                "open_maps" to bool("True to open walking directions in Maps")
            )))

            put(fn("fetch_webpage_text", "Fetch readable stripped text from a public http/https webpage for summarization.", obj(
                "url" to str("Public http/https URL")
            ), listOf("url")))

            put(fn("send_self_notification", "Post a high-priority Jarvis notification to the Android shade.", obj(
                "title" to str("Notification title"),
                "body" to str("Notification text")
            ), listOf("title", "body")))

            put(fn("reply_to_notification", "Send an inline quick-reply to a recent WhatsApp/SMS/Email notification via RemoteInput (requires user confirmation).", obj(
                "target_query" to str("Sender name or app name to reply to"),
                "message" to str("Reply message body")
            ), listOf("target_query", "message")))

            put(fn("triage_inbox_notifications", "Triage captured email and messaging notifications into URGENT, ACTION, INFO, and LOW buckets.", obj(
                "limit" to intProp("Max notifications to analyze")
            )))

            put(fn("play_media", "Search and launch music, a playlist, or a podcast in Spotify, YouTube Music, or default media app.", obj(
                "query" to str("Song, artist, playlist, or podcast name")
            ), listOf("query")))

            put(fn("convert_units", "Convert values accurately across length, mass, temperature, volume, speed, and data size.", obj(
                "amount" to num("Numeric value to convert"),
                "from" to str("Source unit e.g. kg, mi, c, l, mph, gb"),
                "to" to str("Target unit e.g. lb, km, f, ml, kmh, mb")
            ), listOf("amount", "from", "to")))

            put(fn("get_world_clock", "Get the current local time and UTC offset for any major city or timezone.", obj(
                "city" to str("City name or IANA timezone e.g. Tokyo, New York, Sydney, UTC")
            ), listOf("city")))

            put(fn("manage_habit", "Create, check in, list, or delete a daily habit with streak tracking.", obj(
                "action" to str("CREATE, LOG, LIST, or DELETE"),
                "name" to str("Habit name"),
                "target_per_day" to intProp("Daily target count (default 1)"),
                "id" to intProp("Habit ID for DELETE")
            ), listOf("action")))

            put(fn("log_expense", "Log a purchase or receipt expense into persistent local storage.", obj(
                "title" to str("Merchant or item name"),
                "amount" to num("Expense amount"),
                "currency" to str("Currency code e.g. GBP, USD, EUR"),
                "category" to str("Category e.g. Food, Travel, Work, Shopping"),
                "note" to str("Optional receipt note")
            ), listOf("title", "amount")))

            put(fn("get_expense_summary", "Summarize logged expenses by currency and category.", obj(
                "limit" to intProp("Number of recent entries to include")
            )))

            put(fn("list_voice_memos", "List saved voice memos with transcripts, summaries, and extracted action items.", obj(
                "limit" to intProp("Max memos to return")
            )))

            put(fn("add_place_trigger", "Create a Wi-Fi SSID or current GPS place trigger that notifies or runs a protocol.", obj(
                "name" to str("Trigger label e.g. Arrive Home or Tesco"),
                "trigger_type" to str("WIFI or PLACE"),
                "wifi_ssid" to str("Wi-Fi SSID name for WIFI triggers"),
                "radius_meters" to intProp("Proximity radius in meters for PLACE triggers"),
                "action_message" to str("Reminder notification text when triggered"),
                "protocol_name" to str("Optional named protocol to execute")
            ), listOf("name", "trigger_type")))

            put(fn("list_place_triggers", "List all saved Wi-Fi and place triggers.", obj()))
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
