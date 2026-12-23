package com.example.automation

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.provider.Settings
import com.example.core.JarvisSettings
import com.example.core.SecureKeyStore
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class JarvisProtocol(
    val id: String,
    val name: String,
    val description: String,
    val brightnessPercent: Int? = null,
    val mediaVolumePercent: Int? = null,
    val ringVolumePercent: Int? = null,
    val flashlightEnabled: Boolean? = null,
    val dndEnabled: Boolean? = null,
    val launchAppName: String = "",
    val haDomain: String = "",
    val haService: String = "",
    val haEntityId: String = "",
    val announcement: String = "",
    val triggerBriefing: String = "" // "", "MORNING", "EVENING"
)

data class ProtocolExecutionReport(
    val protocolName: String,
    val steps: List<String>,
    val skippedSensitiveHa: Boolean = false,
    val announcement: String = "",
    val triggerBriefing: String = ""
)

object ProtocolEngine {

    fun defaultProtocols(): List<JarvisProtocol> = listOf(
        JarvisProtocol(
            id = "focus",
            name = "Focus",
            description = "Dim distractions, lower ring & media, enable DND if permitted.",
            brightnessPercent = 35,
            mediaVolumePercent = 20,
            ringVolumePercent = 0,
            dndEnabled = true,
            announcement = "Focus protocol engaged. Distractions minimised so you may proceed uninterrupted."
        ),
        JarvisProtocol(
            id = "driving",
            name = "Driving",
            description = "High visibility brightness, raised media volume, ready for navigation.",
            brightnessPercent = 85,
            mediaVolumePercent = 75,
            ringVolumePercent = 85,
            dndEnabled = false,
            launchAppName = "Maps",
            announcement = "Driving protocol active. Eyes on the road; I shall handle the rest."
        ),
        JarvisProtocol(
            id = "evening",
            name = "Evening",
            description = "Low ambient brightness, calm volume, DND on, evening summary.",
            brightnessPercent = 18,
            mediaVolumePercent = 30,
            ringVolumePercent = 25,
            dndEnabled = true,
            announcement = "Evening protocol engaged. Preparing your summary.",
            triggerBriefing = "EVENING"
        ),
        JarvisProtocol(
            id = "morning",
            name = "Morning",
            description = "Balanced display, normal ring volume, DND off, morning briefing.",
            brightnessPercent = 65,
            mediaVolumePercent = 55,
            ringVolumePercent = 70,
            dndEnabled = false,
            announcement = "Good morning. Initiating your morning briefing now.",
            triggerBriefing = "MORNING"
        )
    )

    fun encode(protocols: List<JarvisProtocol>): String {
        val arr = JSONArray()
        protocols.forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("description", p.description)
                p.brightnessPercent?.let { put("brightnessPercent", it) }
                p.mediaVolumePercent?.let { put("mediaVolumePercent", it) }
                p.ringVolumePercent?.let { put("ringVolumePercent", it) }
                p.flashlightEnabled?.let { put("flashlightEnabled", it) }
                p.dndEnabled?.let { put("dndEnabled", it) }
                put("launchAppName", p.launchAppName)
                put("haDomain", p.haDomain)
                put("haService", p.haService)
                put("haEntityId", p.haEntityId)
                put("announcement", p.announcement)
                put("triggerBriefing", p.triggerBriefing)
            })
        }
        return arr.toString()
    }

    fun decode(json: String): List<JarvisProtocol> {
        if (json.isBlank()) return defaultProtocols()
        return runCatching {
            val arr = JSONArray(json)
            val list = mutableListOf<JarvisProtocol>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                list.add(
                    JarvisProtocol(
                        id = o.optString("id").ifBlank { "custom_$i" },
                        name = o.optString("name").ifBlank { "Protocol ${i + 1}" },
                        description = o.optString("description"),
                        brightnessPercent = if (o.has("brightnessPercent")) o.optInt("brightnessPercent") else null,
                        mediaVolumePercent = if (o.has("mediaVolumePercent")) o.optInt("mediaVolumePercent") else null,
                        ringVolumePercent = if (o.has("ringVolumePercent")) o.optInt("ringVolumePercent") else null,
                        flashlightEnabled = if (o.has("flashlightEnabled")) o.optBoolean("flashlightEnabled") else null,
                        dndEnabled = if (o.has("dndEnabled")) o.optBoolean("dndEnabled") else null,
                        launchAppName = o.optString("launchAppName"),
                        haDomain = o.optString("haDomain"),
                        haService = o.optString("haService"),
                        haEntityId = o.optString("haEntityId"),
                        announcement = o.optString("announcement"),
                        triggerBriefing = o.optString("triggerBriefing")
                    )
                )
            }
            if (list.isEmpty()) defaultProtocols() else list
        }.getOrDefault(defaultProtocols())
    }

    fun matchProtocol(protocols: List<JarvisProtocol>, query: String): JarvisProtocol? {
        val clean = query.trim().lowercase(Locale.ROOT)
            .removePrefix("protocol").removeSuffix("protocol")
            .removeSuffix("mode").trim()
        if (clean.isBlank()) return null
        return protocols.firstOrNull { it.id.equals(clean, true) || it.name.equals(clean, true) }
            ?: protocols.firstOrNull {
                it.name.lowercase(Locale.ROOT).contains(clean) ||
                    clean.contains(it.name.lowercase(Locale.ROOT))
            }
    }

    suspend fun execute(
        context: Context,
        protocol: JarvisProtocol,
        settings: JarvisSettings,
        keyStore: SecureKeyStore,
        homeAssistant: HomeAssistantClient
    ): ProtocolExecutionReport {
        val steps = mutableListOf<String>()
        var skippedSensitiveHa = false
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

        protocol.brightnessPercent?.let { pct ->
            if (Settings.System.canWrite(context)) {
                val value = (pct.coerceIn(0, 100) * 255) / 100
                runCatching {
                    Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                    Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, value)
                    steps.add("Brightness -> $pct%")
                }.onFailure { steps.add("Brightness failed: ${it.message}") }
            } else {
                steps.add("Brightness skipped (needs WRITE_SETTINGS)")
            }
        }

        protocol.mediaVolumePercent?.let { pct ->
            am?.let {
                val max = it.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                it.setStreamVolume(AudioManager.STREAM_MUSIC, (pct.coerceIn(0, 100) * max) / 100, 0)
                steps.add("Media volume -> $pct%")
            }
        }

        protocol.ringVolumePercent?.let { pct ->
            am?.let {
                val max = it.getStreamMaxVolume(AudioManager.STREAM_RING)
                runCatching {
                    it.setStreamVolume(AudioManager.STREAM_RING, (pct.coerceIn(0, 100) * max) / 100, 0)
                    steps.add("Ring volume -> $pct%")
                }.onFailure {
                    steps.add("Ring volume skipped (DND policy restricted)")
                }
            }
        }

        protocol.flashlightEnabled?.let { on ->
            runCatching {
                val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                val camId = cm?.cameraIdList?.firstOrNull()
                if (camId != null) {
                    cm.setTorchMode(camId, on)
                    steps.add("Flashlight -> ${if (on) "ON" else "OFF"}")
                }
            }.onFailure { steps.add("Flashlight unavailable") }
        }

        protocol.dndEnabled?.let { on ->
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            if (nm?.isNotificationPolicyAccessGranted == true) {
                nm.setInterruptionFilter(
                    if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY
                    else NotificationManager.INTERRUPTION_FILTER_ALL
                )
                steps.add("DND -> ${if (on) "ON" else "OFF"}")
            } else {
                steps.add("DND skipped (needs Policy access)")
            }
        }

        if (protocol.haDomain.isNotBlank() && protocol.haService.isNotBlank() && protocol.haEntityId.isNotBlank()) {
            if (HomeAssistantClient.isSensitiveDomain(protocol.haDomain) && settings.confirmSensitiveHomeAssistant) {
                skippedSensitiveHa = true
                steps.add("Home Assistant ${protocol.haDomain}.${protocol.haService} skipped (sensitive domain requires confirmation)")
            } else {
                val token = keyStore.getSecret(SecureKeyStore.SLOT_HOME_ASSISTANT_TOKEN)
                val (ok, msg) = homeAssistant.callService(
                    settings.homeAssistantUrl, token, protocol.haDomain, protocol.haService, protocol.haEntityId
                )
                steps.add(if (ok) "HA: $msg" else "HA failed: $msg")
            }
        }

        if (protocol.launchAppName.isNotBlank()) {
            val launched = launchAppByName(context, protocol.launchAppName)
            steps.add(if (launched) "Launched ${protocol.launchAppName}" else "App '${protocol.launchAppName}' not found")
        }

        return ProtocolExecutionReport(
            protocolName = protocol.name,
            steps = steps,
            skippedSensitiveHa = skippedSensitiveHa,
            announcement = protocol.announcement,
            triggerBriefing = protocol.triggerBriefing
        )
    }

    fun launchAppByName(context: Context, query: String): Boolean {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(mainIntent, 0)
        val target = apps.firstOrNull {
            val pkg = it.activityInfo.packageName
            val label = it.loadLabel(pm).toString()
            pkg.equals(query, true) || label.equals(query, true)
        } ?: apps.firstOrNull {
            val pkg = it.activityInfo.packageName
            val label = it.loadLabel(pm).toString()
            label.contains(query, true) || pkg.contains(query, true)
        } ?: return false

        val intent = pm.getLaunchIntentForPackage(target.activityInfo.packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
