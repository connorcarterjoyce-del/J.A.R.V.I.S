package com.example.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Optional OpenAI-compatible backup chat client (e.g., Groq, OpenRouter, OpenAI, Together).
 * Invoked ONLY when the user configures their own endpoint/model/key AND Gemini returns
 * transient 429/503 outages across all discovered Gemini models.
 */
class BackupAiClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()
) {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun chatCompletion(
        baseUrl: String,
        apiKey: String,
        modelId: String,
        systemInstruction: String,
        geminiContents: JSONArray
    ): GeminiTurnResult = withContext(Dispatchers.IO) {
        val cleanBase = baseUrl.trim().trimEnd('/')
        if (cleanBase.isBlank() || (!cleanBase.startsWith("https://") && !cleanBase.startsWith("http://"))) {
            return@withContext GeminiTurnResult("", emptyList(), null, 0, 0, "Backup AI URL must start with https:// or http://.")
        }
        if (apiKey.isBlank() || modelId.isBlank()) {
            return@withContext GeminiTurnResult("", emptyList(), null, 0, 0, "Backup AI API key or model ID is missing.")
        }

        val messages = JSONArray()
        if (systemInstruction.isNotBlank()) {
            messages.put(JSONObject().put("role", "system").put("content", systemInstruction))
        }
        for (i in 0 until geminiContents.length()) {
            val item = geminiContents.optJSONObject(i) ?: continue
            val role = when (item.optString("role")) {
                "model" -> "assistant"
                else -> "user"
            }
            val parts = item.optJSONArray("parts") ?: continue
            val text = buildString {
                for (j in 0 until parts.length()) {
                    val t = parts.optJSONObject(j)?.optString("text").orEmpty()
                    if (t.isNotBlank()) {
                        if (isNotEmpty()) append("\n")
                        append(t)
                    }
                }
            }
            if (text.isNotBlank()) {
                messages.put(JSONObject().put("role", role).put("content", text))
            }
        }

        val payload = JSONObject().apply {
            put("model", modelId.trim())
            put("messages", messages)
            put("temperature", 0.65)
        }
        val endpoint = if (cleanBase.endsWith("/chat/completions")) cleanBase else "$cleanBase/chat/completions"
        val start = System.currentTimeMillis()
        val req = Request.Builder()
            .url(endpoint)
            .header("Authorization", "Bearer ${apiKey.trim()}")
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()

        try {
            client.newCall(req).execute().use { resp ->
                val latency = System.currentTimeMillis() - start
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = runCatching {
                        JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
                    }.getOrDefault("").ifBlank { "HTTP ${resp.code}" }
                    return@withContext GeminiTurnResult("", emptyList(), null, resp.code, latency, msg, "backup:${modelId.trim()}")
                }
                val text = runCatching {
                    JSONObject(body)
                        .optJSONArray("choices")
                        ?.optJSONObject(0)
                        ?.optJSONObject("message")
                        ?.optString("content")
                        .orEmpty()
                        .trim()
                }.getOrDefault("")
                if (text.isBlank()) {
                    return@withContext GeminiTurnResult("", emptyList(), null, resp.code, latency, "Empty response from backup provider.", "backup:${modelId.trim()}")
                }
                val rawModel = JSONObject().apply {
                    put("role", "model")
                    put("parts", JSONArray().put(JSONObject().put("text", text)))
                }
                GeminiTurnResult(
                    text = text,
                    toolCalls = emptyList(),
                    rawModelContent = rawModel,
                    httpCode = resp.code,
                    latencyMs = latency,
                    usedModelId = "backup:${modelId.trim()}"
                )
            }
        } catch (t: Throwable) {
            GeminiTurnResult("", emptyList(), null, 0, System.currentTimeMillis() - start, t.message ?: "Backup AI request failed.", "backup:${modelId.trim()}")
        }
    }
}
