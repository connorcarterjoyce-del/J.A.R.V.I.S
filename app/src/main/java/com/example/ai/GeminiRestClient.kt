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

data class GeminiTurnResult(
    val text: String,
    val toolCalls: List<ToolCallRequest>,
    val rawModelContent: JSONObject?,
    val httpCode: Int,
    val latencyMs: Long,
    val error: String? = null
)

class GeminiRestClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun generateTurn(
        apiKey: String,
        modelId: String,
        systemInstruction: String,
        contents: JSONArray,
        includeTools: Boolean = true
    ): GeminiTurnResult = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext GeminiTurnResult("", emptyList(), null, 0, 0, "Gemini API key not set.")
        }
        if (modelId.isBlank()) {
            return@withContext GeminiTurnResult("", emptyList(), null, 0, 0, "No text model selected. Run model discovery first.")
        }
        val payload = JSONObject().apply {
            if (systemInstruction.isNotBlank()) {
                put("system_instruction", JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
                })
            }
            put("contents", contents)
            if (includeTools) {
                put("tools", JSONArray().put(
                    JSONObject().put("function_declarations", JarvisToolDeclarations.buildFunctionDeclarations())
                ))
            }
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.65)
            })
        }
        executeGenerateContent(apiKey, modelId, payload)
    }

    /**
     * Dedicated Google Search grounded generateContent call kept separate from function declarations
     * to avoid Gemini API tool-mixing conflicts.
     */
    suspend fun webResearch(
        apiKey: String,
        modelId: String,
        query: String
    ): GeminiTurnResult = withContext(Dispatchers.IO) {
        if (apiKey.isBlank() || modelId.isBlank()) {
            return@withContext GeminiTurnResult("", emptyList(), null, 0, 0, "Missing API key or model for web research.")
        }
        val payload = JSONObject().apply {
            put("system_instruction", JSONObject().apply {
                put("parts", JSONArray().put(
                    JSONObject().put("text", "You are Jarvis. Provide a concise, accurate, up-to-date grounded summary of the search results with key facts and dates. Do not spell out your name.")
                ))
            })
            put("contents", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", query)))
            }))
            put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
        }
        executeGenerateContent(apiKey, modelId, payload)
    }

    suspend fun analyzeImageSnapshot(
        apiKey: String,
        modelId: String,
        systemInstruction: String,
        prompt: String,
        jpegBase64: String
    ): GeminiTurnResult = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            if (systemInstruction.isNotBlank()) {
                put("system_instruction", JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
                })
            }
            put("contents", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().apply {
                    put(JSONObject().put("text", prompt))
                    put(JSONObject().put("inline_data", JSONObject().apply {
                        put("mime_type", "image/jpeg")
                        put("data", jpegBase64)
                    }))
                })
            }))
        }
        executeGenerateContent(apiKey, modelId, payload)
    }

    suspend fun runDiagnostics(apiKey: String, modelId: String): DiagnosticsResult = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext DiagnosticsResult(modelId, 0, 0, false, "", "Gemini API key is not configured.")
        }
        if (modelId.isBlank()) {
            return@withContext DiagnosticsResult(modelId, 0, 0, false, "", "No model selected.")
        }
        val payload = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(
                    JSONObject().put("text", "Respond in one crisp British sentence confirming you are Jarvis and systems are nominal.")
                ))
            }))
        }
        val res = executeGenerateContent(apiKey, modelId, payload)
        DiagnosticsResult(
            modelId = modelId,
            httpCode = res.httpCode,
            latencyMs = res.latencyMs,
            success = res.error == null && res.httpCode in 200..299,
            sampleResponse = res.text.take(240),
            errorDetail = res.error.orEmpty()
        )
    }

    private fun executeGenerateContent(apiKey: String, modelId: String, payload: JSONObject): GeminiTurnResult {
        val start = System.currentTimeMillis()
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent"
        val request = Request.Builder()
            .url(url)
            .header("x-goog-api-key", apiKey.trim())
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                val latency = System.currentTimeMillis() - start
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errMsg = runCatching {
                        JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
                    }.getOrDefault("").ifBlank { "HTTP ${response.code}" }
                    return GeminiTurnResult("", emptyList(), null, response.code, latency, errMsg)
                }
                parseCandidate(body, response.code, latency)
            }
        } catch (t: Throwable) {
            GeminiTurnResult("", emptyList(), null, 0, System.currentTimeMillis() - start, t.message ?: "Request failed")
        }
    }

    private fun parseCandidate(body: String, httpCode: Int, latency: Long): GeminiTurnResult {
        val root = JSONObject(body)
        val candidates = root.optJSONArray("candidates")
        val first = candidates?.optJSONObject(0)
        val content = first?.optJSONObject("content")
        val parts = content?.optJSONArray("parts")
        val textSb = StringBuilder()
        val calls = mutableListOf<ToolCallRequest>()
        if (parts != null) {
            for (i in 0 until parts.length()) {
                val p = parts.optJSONObject(i) ?: continue
                if (p.has("text")) {
                    val t = p.optString("text", "")
                    if (t.isNotBlank()) {
                        if (textSb.isNotEmpty()) textSb.append("\n")
                        textSb.append(t)
                    }
                }
                val fc = p.optJSONObject("functionCall")
                if (fc != null) {
                    calls.add(
                        ToolCallRequest(
                            id = fc.optString("id", ""),
                            name = fc.optString("name", ""),
                            argsJson = fc.optJSONObject("args")?.toString() ?: "{}"
                        )
                    )
                }
            }
        }
        return GeminiTurnResult(
            text = textSb.toString().trim(),
            toolCalls = calls,
            rawModelContent = content,
            httpCode = httpCode,
            latencyMs = latency
        )
    }
}
