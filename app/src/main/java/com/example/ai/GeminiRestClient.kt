package com.example.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

data class GeminiTurnResult(
    val text: String,
    val toolCalls: List<ToolCallRequest>,
    val rawModelContent: JSONObject?,
    val httpCode: Int,
    val latencyMs: Long,
    val error: String? = null,
    val usedModelId: String = ""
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
        includeTools: Boolean = true,
        fallbackModelIds: List<String> = emptyList(),
        toolMode: SpecialistMode? = null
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
                val decls = if (toolMode != null) {
                    JarvisToolDeclarations.buildFunctionDeclarationsForMode(toolMode)
                } else {
                    JarvisToolDeclarations.buildFunctionDeclarations()
                }
                put("tools", JSONArray().put(JSONObject().put("function_declarations", decls)))
            }
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.65)
            })
        }
        executeWithRetryAndFallback(apiKey, modelId, fallbackModelIds, payload)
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
        jpegBase64: String,
        fallbackModelIds: List<String> = emptyList()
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
        executeWithRetryAndFallback(apiKey, modelId, fallbackModelIds, payload)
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
     * Quickly pings a model with a minimal no-tool prompt to check real-time availability.
     */
    suspend fun pingModel(apiKey: String, modelId: String): DiagnosticsResult = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", "OK")))
            }))
            put("generationConfig", JSONObject().put("maxOutputTokens", 4))
        }
        val res = executeGenerateContent(apiKey, modelId, payload)
        DiagnosticsResult(
            modelId = modelId,
            httpCode = res.httpCode,
            latencyMs = res.latencyMs,
            success = res.error == null && res.httpCode in 200..299,
            sampleResponse = res.text.take(60),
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
        fallbackModelIds: List<String> = emptyList(),
        toolMode: SpecialistMode? = null,
        onModelFallback: (String, String) -> Unit = { _, _ -> },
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
                val decls = if (toolMode != null) {
                    JarvisToolDeclarations.buildFunctionDeclarationsForMode(toolMode)
                } else {
                    JarvisToolDeclarations.buildFunctionDeclarations()
                }
                put("tools", JSONArray().put(JSONObject().put("function_declarations", decls)))
            }
            put("generationConfig", JSONObject().apply { put("temperature", 0.65) })
        }

        val streamRes = executeStreamOnce(apiKey, modelId, payload, onTextDelta)
        if (streamRes.error == null) return@withContext streamRes
        // Only retry/fallback when transient and nothing was already streamed to the user
        if (!isTransientError(streamRes.httpCode, streamRes.error)) {
            return@withContext streamRes
        }

        // Fall back to non-streaming REST with short backoff across discovered model candidates
        delay(650)
        onModelFallback(modelId, "retrying via REST")
        val candidates = (listOf(modelId) + fallbackModelIds.filter { it.isNotBlank() && it != modelId }).distinct()
        val triedErrors = mutableListOf<String>("$modelId (stream HTTP ${streamRes.httpCode})")
        var lastResult = streamRes

        for ((idx, candidate) in candidates.withIndex()) {
            if (idx > 0) {
                onModelFallback(candidate, "falling back after HTTP ${lastResult.httpCode}")
                delay(450)
            }
            val restRes = executeGenerateContent(apiKey, candidate, payload)
            if (restRes.error == null) {
                if (restRes.text.isNotBlank()) onTextDelta(restRes.text)
                return@withContext restRes
            }
            lastResult = restRes
            triedErrors.add("$candidate (HTTP ${restRes.httpCode})")
            if (!isTransientError(restRes.httpCode, restRes.error)) {
                return@withContext restRes
            }
        }
        lastResult.copy(
            error = buildExhaustedErrorMessage(lastResult.httpCode, lastResult.error, triedErrors)
        )
    }

    private fun executeStreamOnce(
        apiKey: String,
        modelId: String,
        payload: JSONObject,
        onTextDelta: (String) -> Unit
    ): GeminiTurnResult {
        val start = System.currentTimeMillis()
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:streamGenerateContent?alt=sse"
        val request = Request.Builder()
            .url(url)
            .header("x-goog-api-key", apiKey.trim())
            .header("Accept", "text/event-stream")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                val latency = System.currentTimeMillis() - start
                if (!response.isSuccessful) {
                    val body = response.body?.string().orEmpty()
                    val errMsg = runCatching {
                        JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
                    }.getOrDefault("").ifBlank { "HTTP ${response.code}" }
                    return GeminiTurnResult("", emptyList(), null, response.code, latency, errMsg, modelId)
                }

                val source = response.body?.source()
                    ?: return GeminiTurnResult("", emptyList(), null, response.code, latency, "Empty stream body", modelId)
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
                    latencyMs = System.currentTimeMillis() - start,
                    usedModelId = modelId
                )
            }
        } catch (t: Throwable) {
            GeminiTurnResult("", emptyList(), null, 0, System.currentTimeMillis() - start, t.message ?: "Stream failed", modelId)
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
        extraTextContext: String = "",
        fallbackModelIds: List<String> = emptyList()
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
        executeWithRetryAndFallback(apiKey, modelId, fallbackModelIds, payload)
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

    private suspend fun executeWithRetryAndFallback(
        apiKey: String,
        primaryModelId: String,
        fallbackModelIds: List<String>,
        payload: JSONObject
    ): GeminiTurnResult {
        val candidates = (listOf(primaryModelId) + fallbackModelIds.filter { it.isNotBlank() && it != primaryModelId }).distinct()
        val tried = mutableListOf<String>()
        var lastResult = GeminiTurnResult("", emptyList(), null, 0, 0, "No model candidates available.")

        for ((idx, candidate) in candidates.withIndex()) {
            val res = executeGenerateContent(apiKey, candidate, payload)
            if (res.error == null) return res
            lastResult = res
            tried.add("$candidate (HTTP ${res.httpCode})")
            if (!isTransientError(res.httpCode, res.error)) return res

            // Give the primary model one quick retry before moving down the fallback chain
            if (idx == 0) {
                delay(750)
                val retry = executeGenerateContent(apiKey, candidate, payload)
                if (retry.error == null) return retry
                lastResult = retry
                tried.add("$candidate retry (HTTP ${retry.httpCode})")
                if (!isTransientError(retry.httpCode, retry.error)) return retry
            }
            if (idx < candidates.lastIndex) delay(450)
        }
        return lastResult.copy(
            error = buildExhaustedErrorMessage(lastResult.httpCode, lastResult.error, tried)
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
                    return GeminiTurnResult("", emptyList(), null, response.code, latency, errMsg, modelId)
                }
                parseCandidate(body, response.code, latency).copy(usedModelId = modelId)
            }
        } catch (t: Throwable) {
            GeminiTurnResult("", emptyList(), null, 0, System.currentTimeMillis() - start, t.message ?: "Request failed", modelId)
        }
    }

    companion object {
        fun isTransientError(httpCode: Int, error: String?): Boolean {
            if (httpCode in setOf(429, 500, 502, 503, 504)) return true
            val msg = error.orEmpty().lowercase(Locale.ROOT)
            return listOf(
                "high demand", "overloaded", "unavailable", "resource exhausted",
                "rate limit", "quota", "try again later", "deadline", "temporarily"
            ).any { msg.contains(it) }
        }

        private fun buildExhaustedErrorMessage(httpCode: Int, rawError: String?, tried: List<String>): String {
            val base = rawError.orEmpty().ifBlank { "HTTP $httpCode" }
            val uniqueModels = tried.joinToString(", ")
            return "$base [Tried: $uniqueModels]. Google's servers are temporarily overloaded — please wait a minute and tap retry, or pick a Flash-Lite model in System."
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
