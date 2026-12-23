package com.example.ai

import org.json.JSONArray
import org.json.JSONObject

/**
 * Normalized screen/camera targeting callout (0f..1f) rendered as a glowing reticle ring.
 */
data class VisionCallout(
    val id: String,
    val xNorm: Float,
    val yNorm: Float,
    val label: String,
    val createdAtMs: Long = System.currentTimeMillis(),
    val ttlMs: Long = 10_000L
) {
    fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean = (nowMs - createdAtMs) > ttlMs

    companion object {
        fun fromCoordinates(xNorm: Double, yNorm: Double, label: String, id: String = "c_${System.nanoTime()}"): VisionCallout {
            return VisionCallout(
                id = id,
                xNorm = xNorm.toFloat().coerceIn(0.05f, 0.95f),
                yNorm = yNorm.toFloat().coerceIn(0.05f, 0.95f),
                label = label.trim().take(36).ifBlank { "TARGET" }
            )
        }

        /**
         * Extracts optional JSON array of callouts from a vision response text if present.
         */
        fun parseFromJsonArray(json: String): List<VisionCallout> {
            return runCatching {
                val arr = JSONArray(json)
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val x = o.optDouble("x", Double.NaN)
                        val y = o.optDouble("y", Double.NaN)
                        if (x.isNaN() || y.isNaN()) continue
                        add(fromCoordinates(x, y, o.optString("label", "TARGET"), "c_$i"))
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}

/**
 * Parses consolidated memory JSON array returned by Gemini after summarizing a conversation.
 */
object MemoryConsolidator {
    data class ExtractedMemory(
        val category: String,
        val content: String,
        val tags: String
    )

    fun buildConsolidationPrompt(transcript: String): String {
        return """
            Review this conversation and extract up to 5 durable personal facts, preferences, routines, contacts, or ongoing project contexts worth remembering long-term.
            Respond with ONLY a valid JSON array (no markdown fences, no commentary). Each object must have:
            "category" (one of: Fact, Preference, Routine, Contact, Context), "content" (concise standalone sentence), "tags" (short comma-separated keywords).
            If nothing durable was shared, return [].

            CONVERSATION:
            ${transcript.take(6000)}
        """.trimIndent()
    }

    fun parseExtractedMemories(rawText: String): List<ExtractedMemory> {
        val cleaned = rawText
            .replace(Regex("```(?:json)?", RegexOption.IGNORE_CASE), "")
            .replace("```", "")
            .trim()
        val start = cleaned.indexOf('[')
        val end = cleaned.lastIndexOf(']')
        if (start == -1 || end <= start) return emptyList()
        val slice = cleaned.substring(start, end + 1)
        return runCatching {
            val arr = JSONArray(slice)
            buildList {
                for (i in 0 until arr.length()) {
                    val o: JSONObject = arr.optJSONObject(i) ?: continue
                    val content = o.optString("content").trim()
                    if (content.length < 4) continue
                    add(
                        ExtractedMemory(
                            category = o.optString("category", "Fact").ifBlank { "Fact" },
                            content = content.take(260),
                            tags = o.optString("tags", "consolidated").take(80)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
