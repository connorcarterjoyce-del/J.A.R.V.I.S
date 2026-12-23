package com.example.automation

import com.example.ai.ToolCallRequest
import java.util.Locale

data class OfflinePlan(
    val toolCall: ToolCallRequest? = null,
    val directReply: String? = null,
    val protocolQuery: String? = null
)

/**
 * Zero-latency deterministic local command matcher so core phone, timer, unit, clock,
 * DND, math, parking, habit, and expense commands execute instantaneously even offline.
 */
object OfflineCommandEngine {

    fun tryMatch(rawInput: String): OfflinePlan? {
        val text = rawInput.trim()
        if (text.isEmpty()) return null
        val lower = text.lowercase(Locale.ROOT)

        // Flashlight
        if (lower in setOf("flashlight on", "turn on flashlight", "torch on", "turn on torch", "turn on the torch", "turn on the flashlight")) {
            return OfflinePlan(ToolCallRequest(name = "set_flashlight", argsJson = """{"enabled":true}"""))
        }
        if (lower in setOf("flashlight off", "turn off flashlight", "torch off", "turn off torch", "turn off the torch", "turn off the flashlight")) {
            return OfflinePlan(ToolCallRequest(name = "set_flashlight", argsJson = """{"enabled":false}"""))
        }

        // DND / Ringer
        if (lower in setOf("dnd on", "enable dnd", "turn on dnd", "do not disturb on", "enable do not disturb")) {
            return OfflinePlan(ToolCallRequest(name = "toggle_dnd", argsJson = """{"enabled":true}"""))
        }
        if (lower in setOf("dnd off", "disable dnd", "turn off dnd", "do not disturb off", "disable do not disturb")) {
            return OfflinePlan(ToolCallRequest(name = "toggle_dnd", argsJson = """{"enabled":false}"""))
        }
        if (lower in setOf("silent mode", "set ringer silent", "mute ringer")) {
            return OfflinePlan(ToolCallRequest(name = "set_ringer_mode", argsJson = """{"mode":"SILENT"}"""))
        }
        if (lower in setOf("vibrate mode", "set ringer vibrate")) {
            return OfflinePlan(ToolCallRequest(name = "set_ringer_mode", argsJson = """{"mode":"VIBRATE"}"""))
        }
        if (lower in setOf("normal mode", "unmute ringer", "ringer normal")) {
            return OfflinePlan(ToolCallRequest(name = "set_ringer_mode", argsJson = """{"mode":"NORMAL"}"""))
        }

        // Parking spot
        if (lower.startsWith("save parking") || lower == "remember where i parked" || lower == "save my parking spot") {
            val note = text.substringAfter("spot", "").substringAfter("parking", "").trim()
            val safeNote = note.replace("\"", "'")
            return OfflinePlan(ToolCallRequest(name = "save_parking_spot", argsJson = """{"note":"$safeNote"}"""))
        }
        if (lower.contains("where did i park") || lower == "find my car" || lower == "recall parking spot") {
            return OfflinePlan(ToolCallRequest(name = "recall_parking_spot", argsJson = """{"open_maps":true}"""))
        }

        // Storage & RAM
        if (lower in setOf("check ram", "check storage", "ram and storage", "check free ram and storage")) {
            return OfflinePlan(ToolCallRequest(name = "get_storage_and_memory", argsJson = "{}"))
        }

        // Quick Timer: "set timer for 5 minutes" / "timer 30 seconds"
        Regex("""^(?:set (?:a )?)?timer (?:for )?(\d+)\s*(sec|second|seconds|min|minute|minutes|hr|hour|hours)$""")
            .find(lower)?.let { m ->
                val n = m.groupValues[1].toIntOrNull() ?: return@let
                val unit = m.groupValues[2]
                val secs = when {
                    unit.startsWith("h") -> n * 3600
                    unit.startsWith("m") -> n * 60
                    else -> n
                }
                return OfflinePlan(
                    ToolCallRequest(
                        name = "set_alarm_or_timer",
                        argsJson = """{"type":"TIMER","label":"Jarvis Timer","duration_seconds":$secs}"""
                    )
                )
            }

        // Exact Math: "calculate sqrt(144) + 15 * 2" / "calc 25 * 4"
        Regex("""^(?:calculate|calc|compute|math)\s+(.+)$""").find(lower)?.let { m ->
            val expr = m.groupValues[1].trim()
            val res = MathEvaluator.evaluate(expr)
            if (res.isSuccess) {
                val formatted = UnitConverter.formatValue(res.getOrThrow())
                return OfflinePlan(directReply = "$expr = $formatted")
            }
        }

        // Unit conversion: "convert 50 kg to lb"
        Regex("""^convert\s+(-?\d+(?:\.\d+)?)\s*([a-z/]+)\s+to\s+([a-z/]+)$""").find(lower)?.let { m ->
            val v = m.groupValues[1].toDoubleOrNull() ?: return@let
            val from = m.groupValues[2]
            val to = m.groupValues[3]
            val converted = UnitConverter.convert(v, from, to)
            if (converted.isSuccess) {
                return OfflinePlan(
                    directReply = "${UnitConverter.formatValue(v)} $from = ${UnitConverter.formatValue(converted.getOrThrow())} $to"
                )
            }
        }

        // World Clock: "what time is it in Tokyo" / "time in New York"
        Regex("""^(?:what time is it in|time in)\s+([a-z\s]+)\??$""").find(lower)?.let { m ->
            val city = m.groupValues[1].trim()
            val formatted = WorldClockEngine.formatCityTime(city)
            if (formatted != null) return OfflinePlan(directReply = formatted)
        }

        // Named Protocol shortcut: "activate focus mode" / "run driving protocol"
        Regex("""^(?:activate|run|start)\s+([a-z\s]+?)\s*(?:protocol|mode)$""").find(lower)?.let { m ->
            return OfflinePlan(protocolQuery = m.groupValues[1].trim())
        }

        // Play music/podcast: "play lo-fi beats"
        Regex("""^play\s+(.{3,})$""").find(lower)?.let { m ->
            val q = m.groupValues[1].trim()
            if (q !in setOf("music", "pause", "audio", "next", "previous")) {
                return OfflinePlan(
                    ToolCallRequest(
                        name = "play_media",
                        argsJson = org.json.JSONObject().put("query", q).toString()
                    )
                )
            }
        }

        // Log expense: "log expense 12.50 coffee" or "spent 8 gbp lunch"
        Regex("""^(?:log expense|spent)\s+[£$€]?(\d+(?:\.\d{1,2})?)\s*(gbp|usd|eur)?\s*(?:on|for)?\s*(.+)$""").find(lower)?.let { m ->
            val amt = m.groupValues[1].toDoubleOrNull() ?: return@let
            val cur = m.groupValues[2].uppercase(Locale.ROOT).ifBlank { "GBP" }
            val title = m.groupValues[3].trim().replaceFirstChar { it.uppercase() }
            return OfflinePlan(
                ToolCallRequest(
                    name = "log_expense",
                    argsJson = org.json.JSONObject()
                        .put("title", title)
                        .put("amount", amt)
                        .put("currency", cur)
                        .put("category", "General")
                        .toString()
                )
            )
        }

        return null
    }
}
