package com.example.automation

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class HaEntity(
    val entityId: String,
    val domain: String,
    val state: String,
    val friendlyName: String
)

class HomeAssistantClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun testConnection(baseUrl: String, token: String): Pair<Boolean, String> =
        withContext(Dispatchers.IO) {
            val clean = baseUrl.trim().trimEnd('/')
            if (clean.isBlank() || token.isBlank()) {
                return@withContext false to "Home Assistant URL or token is missing."
            }
            val req = Request.Builder()
                .url("$clean/api/")
                .header("Authorization", "Bearer ${token.trim()}")
                .get()
                .build()
            try {
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (resp.isSuccessful) {
                        val msg = runCatching { JSONObject(body).optString("message") }.getOrDefault("")
                        true to "HTTP ${resp.code}: ${msg.ifBlank { "API running" }}"
                    } else {
                        false to "HTTP ${resp.code}: Check URL and long-lived access token."
                    }
                }
            } catch (t: Throwable) {
                false to (t.message ?: "Connection failed.")
            }
        }

    suspend fun listEntities(
        baseUrl: String,
        token: String,
        domainFilter: String? = null
    ): Result<List<HaEntity>> = withContext(Dispatchers.IO) {
        val clean = baseUrl.trim().trimEnd('/')
        if (clean.isBlank() || token.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Home Assistant not configured."))
        }
        val req = Request.Builder()
            .url("$clean/api/states")
            .header("Authorization", "Bearer ${token.trim()}")
            .get()
            .build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code} from Home Assistant")
                val arr = JSONArray(resp.body?.string().orEmpty())
                val list = mutableListOf<HaEntity>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("entity_id")
                    val domain = id.substringBefore(".")
                    if (!domainFilter.isNullOrBlank() && !domain.equals(domainFilter.trim(), ignoreCase = true)) {
                        continue
                    }
                    val attrs = o.optJSONObject("attributes")
                    list.add(
                        HaEntity(
                            entityId = id,
                            domain = domain,
                            state = o.optString("state"),
                            friendlyName = attrs?.optString("friendly_name", id) ?: id
                        )
                    )
                }
                list
            }
        }
    }

    suspend fun callService(
        baseUrl: String,
        token: String,
        domain: String,
        service: String,
        entityId: String
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val clean = baseUrl.trim().trimEnd('/')
        if (clean.isBlank() || token.isBlank()) {
            return@withContext false to "Home Assistant not configured."
        }
        val payload = JSONObject().put("entity_id", entityId)
        val req = Request.Builder()
            .url("$clean/api/services/$domain/$service")
            .header("Authorization", "Bearer ${token.trim()}")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()
        try {
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    true to "Called $domain.$service on $entityId (HTTP ${resp.code})"
                } else {
                    false to "Failed $domain.$service (HTTP ${resp.code})"
                }
            }
        } catch (t: Throwable) {
            false to (t.message ?: "Home Assistant service call failed.")
        }
    }

    companion object {
        val SENSITIVE_DOMAINS = setOf("lock", "alarm_control_panel", "cover")

        fun isSensitiveDomain(domain: String): Boolean {
            return domain.trim().lowercase() in SENSITIVE_DOMAINS
        }
    }
}
