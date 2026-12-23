package com.example.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Dynamically discovers available Gemini models from v1beta/models without hardcoding model IDs.
 */
class ModelDiscoveryService(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()
) {

    data class DiscoveryResponse(
        val models: List<DiscoveredModel>,
        val httpCode: Int,
        val latencyMs: Long,
        val error: String? = null
    )

    suspend fun discoverModels(apiKey: String): DiscoveryResponse = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext DiscoveryResponse(emptyList(), 0, 0, "Gemini API key is missing.")
        }
        val start = System.currentTimeMillis()
        val request = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models?pageSize=200")
            .header("x-goog-api-key", apiKey.trim())
            .get()
            .build()
        try {
            client.newCall(request).execute().use { response ->
                val latency = System.currentTimeMillis() - start
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext DiscoveryResponse(
                        emptyList(),
                        response.code,
                        latency,
                        parseErrorMessage(body, response.code)
                    )
                }
                val parsed = parseModelsJson(body)
                DiscoveryResponse(parsed, response.code, latency)
            }
        } catch (t: Throwable) {
            DiscoveryResponse(
                emptyList(),
                0,
                System.currentTimeMillis() - start,
                t.message ?: "Network error while discovering models."
            )
        }
    }

    companion object {
        fun parseModelsJson(jsonBody: String): List<DiscoveredModel> {
            val root = JSONObject(jsonBody)
            val arr = root.optJSONArray("models") ?: return emptyList()
            val results = mutableListOf<DiscoveredModel>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val fullName = obj.optString("name", "")
                val id = fullName.removePrefix("models/")
                if (id.isBlank()) continue
                val methodsArr = obj.optJSONArray("supportedGenerationMethods")
                val methods = mutableSetOf<String>()
                if (methodsArr != null) {
                    for (j in 0 until methodsArr.length()) {
                        methods.add(methodsArr.optString(j))
                    }
                }
                val supportsGen = "generateContent" in methods
                val supportsLive = "bidiGenerateContent" in methods
                if (!supportsGen && !supportsLive) continue
                val caps = detectCapabilities(id, supportsLive)
                results.add(
                    DiscoveredModel(
                        id = id,
                        displayName = obj.optString("displayName", id),
                        description = obj.optString("description", ""),
                        supportsGenerateContent = supportsGen,
                        supportsLive = supportsLive,
                        capabilities = caps,
                        inputTokenLimit = obj.optInt("inputTokenLimit", 0)
                    )
                )
            }
            return results.sortedWith(
                compareByDescending<DiscoveredModel> { it.supportsLive }
                    .thenByDescending { ModelCapability.FLASH in it.capabilities }
                    .thenByDescending { it.id }
            )
        }

        fun detectCapabilities(modelId: String, supportsLive: Boolean): Set<ModelCapability> {
            val lower = modelId.lowercase(Locale.ROOT)
            val caps = mutableSetOf<ModelCapability>()
            if (supportsLive || "live" in lower || "native-audio" in lower) caps.add(ModelCapability.LIVE)
            if ("pro" in lower) caps.add(ModelCapability.PRO)
            if ("flash" in lower) caps.add(ModelCapability.FLASH)
            if ("lite" in lower) caps.add(ModelCapability.LITE)
            if ("vision" in lower || "flash" in lower || "pro" in lower || supportsLive) {
                caps.add(ModelCapability.VISION)
            }
            return caps
        }

        fun pickRecommendedTextModel(models: List<DiscoveredModel>): DiscoveredModel? {
            return models.filter { it.supportsGenerateContent && !it.id.contains("embedding", true) && !it.id.contains("tts", true) && !it.id.contains("imagen", true) }
                .sortedWith(
                    compareByDescending<DiscoveredModel> { ModelCapability.FLASH in it.capabilities && ModelCapability.LITE !in it.capabilities }
                        .thenByDescending { it.id.contains("2.5") || it.id.contains("3.") }
                        .thenByDescending { ModelCapability.PRO in it.capabilities }
                        .thenByDescending { it.id }
                )
                .firstOrNull()
        }

        fun pickRecommendedLiveModel(models: List<DiscoveredModel>): DiscoveredModel? {
            return models.filter { it.supportsLive }
                .sortedWith(
                    compareByDescending<DiscoveredModel> { it.id.contains("native-audio", true) }
                        .thenByDescending { it.id.contains("flash", true) }
                        .thenByDescending { it.id }
                )
                .firstOrNull()
        }

        /**
         * Returns distinct chat-capable fallback model IDs from the user's discovered list
         * (excluding embeddings, TTS, image/video generators, and live-only models).
         * Prioritizes Flash-Lite and alternate Flash/Pro tiers so capacity spikes on one
         * model fail over smoothly to a less congested model.
         */
        fun buildTextFallbackOrder(
            models: List<DiscoveredModel>,
            primaryId: String,
            maxCandidates: Int = 5
        ): List<String> {
            val excludedTokens = listOf(
                "embedding", "tts", "imagen", "veo", "aqa", "lyria",
                "robotics", "computer-use", "deep-research", "native-audio", "live", "audio"
            )
            val eligible = models.filter { m ->
                m.supportsGenerateContent &&
                    m.id != primaryId &&
                    excludedTokens.none { token -> m.id.contains(token, ignoreCase = true) }
            }.sortedWith(
                compareByDescending<DiscoveredModel> { ModelCapability.LITE in it.capabilities }
                    .thenByDescending { ModelCapability.FLASH in it.capabilities && !it.id.contains("preview", true) }
                    .thenByDescending { ModelCapability.FLASH in it.capabilities }
                    .thenByDescending { ModelCapability.PRO in it.capabilities }
                    .thenByDescending { it.id }
            ).map { it.id }

            val ordered = buildList {
                if (primaryId.isNotBlank()) add(primaryId)
                addAll(eligible)
            }.distinct()
            return ordered.take(maxCandidates.coerceAtLeast(1))
        }

        private fun parseErrorMessage(body: String, code: Int): String {
            return runCatching {
                JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
            }.getOrDefault("").ifBlank { "HTTP $code error" }
        }
    }
}
