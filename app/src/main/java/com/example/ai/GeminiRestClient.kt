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

    /**
     * Streams a generateContent turn via SSE (:streamGenerateContent?alt=sse), emitting text deltas
     * progressively while still collecting any function calls returned in the stream.
     */
    suspend fun streamGenerateTurn(
        apiKey: String,
        modelId: String,
        systemInstruction: String,
        contents: JSONArray,
        includeTools: Boolean = true,
        onTextDelta: (String) -> Unit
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
            put("generationConfig", JSONObject().apply { put("temperature", 0.65) })
        }

        val start = System.currentTimeMillis()
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:streamGenerateContent?alt=sse"
        val request = Request.Builder()
            .url(url)
            .header("x-goog-api-key", apiKey.trim())
            .header("Accept", "text/event-stream")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val latency = System.currentTimeMillis() - start
                if (!response.isSuccessful) {
                    val body = response.body?.string().orEmpty()
                    val errMsg = runCatching {
                        JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
                    }.getOrDefault("").ifBlank { "HTTP ${response.code}" }
                    return@withContext GeminiTurnResult("", emptyList(), null, response.code, latency, errMsg)
                }

                val source = response.body?.source()
                    ?: return@withContext GeminiTurnResult("", emptyList(), null, response.code, latency, "Empty stream body")
                val textSb = StringBuilder()
                val rawParts = JSONArray()
                val calls = mutableListOf<ToolCallRequest>()

                while (!source.exhausted()) {
                    val line = source.readUtf8Line() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data.isEmpty() || data == "[DONE]") continue
                    val chunk = runCatching { JSONObject(data) }.getOrNull() ?: continue
                    val parts = chunk.optJSONArray("candidates")
                        ?.optJSONObject(0)
                        ?.optJSONObject("content")
                        ?.optJSONArray("parts") ?: continue
                    for (i in 0 until parts.length()) {
                        val p = parts.optJSONObject(i) ?: continue
                        rawParts.put(p)
                        if (p.has("text")) {
                            val t = p.optString("text", "")
                            if (t.isNotEmpty()) {
                                textSb.append(t)
                                onTextDelta(textSb.toString())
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
                val combinedContent = JSONObject().apply {
                    put("role", "model")
                    put("parts", rawParts)
                }
                GeminiTurnResult(
                    text = textSb.toString().trim(),
                    toolCalls = calls,
                    rawModelContent = if (rawParts.length() > 0) combinedContent else null,
                    httpCode = response.code,
                    latencyMs = System.currentTimeMillis() - start
                )
            }
        } catch (t: Throwable) {
            GeminiTurnResult("", emptyList(), null, 0, System.currentTimeMillis() - start, t.message ?: "Stream failed")
        }
    }

    /**
     * Analyzes one or more multimodal attachments (photos, rendered PDF pages, extracted text, audio).
     */
    suspend fun analyzeMultimodalParts(
        apiKey: String,
        modelId: String,
        systemInstruction: String,
        prompt: String,
        inlineParts: List<Pair<String, String>>, // mimeType to base64
        extraTextContext: String = ""
    ): GeminiTurnResult = withContext(Dispatchers.IO) {
        if (apiKey.isBlank() || modelId.isBlank()) {
            return@withContext GeminiTurnResult("", emptyList(), null, 0, 0, "Configure Gemini key & model first.")
        }
        val parts = JSONArray().apply {
            val combined = if (extraTextContext.isNotBlank()) "$prompt\n\nAttached text:\n$extraTextContext" else prompt
            put(JSONObject().put("text", combined))
            inlineParts.forEach { (mime, b64) ->
                put(JSONObject().put("inline_data", JSONObject().apply {
                    put("mime_type", mime)
                    put("data", b64)
                }))
            }
        }
        val payload = JSONObject().apply {
            if (systemInstruction.isNotBlank()) {
                put("system_instruction", JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
                })
            }
            put("contents", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("parts", parts)
            }))
        }
        executeGenerateContent(apiKey, modelId, payload)
    }

    suspend fun transcribeAudioMemo(
        apiKey: String,
        modelId: String,
        audioBase64: String,
        mimeType: String = "audio/mp4"
    ): GeminiTurnResult = analyzeMultimodalParts(
        apiKey = apiKey,
        modelId = modelId,
        systemInstruction = "You transcribe voice memos accurately and extract concise summaries and actionable tasks. Respond strictly as JSON: {\"transcript\":\"...\",\"summary\":\"...\",\"actionItems\":[\"...\"]}.",
        prompt = "Transcribe this audio memo, summarize the key points in 2 sentences, and list clear action items.",
        inlineParts = listOf(mimeType to audioBase64)
    )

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
