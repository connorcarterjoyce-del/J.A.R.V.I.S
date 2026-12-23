package com.example

import com.example.ai.JarvisPromptBuilder
import com.example.ai.JarvisToolDeclarations
import com.example.ai.ModelCapability
import com.example.ai.ModelDiscoveryService
import com.example.ai.SpecialistMode
import com.example.ai.SpecialistRouter
import com.example.automation.CalendarEventInfo
import com.example.automation.DeviceContextProvider
import com.example.automation.HomeAssistantClient
import com.example.automation.ProtocolEngine
import com.example.automation.SensitiveAppGuard
import com.example.core.JarvisSettings
import com.example.core.PronunciationSanitizer
import com.example.core.SirFrequency
import com.example.data.JarvisRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class JarvisCoreRobolectricTest {

    @Test
    fun `specialist router classifies all 9 focus modes`() {
        assertEquals(SpecialistMode.VISUAL_UNDERSTANDING, SpecialistRouter.classify("What's this on my screen?"))
        assertEquals(SpecialistMode.SYSTEM_DIAGNOSTICS, SpecialistRouter.classify("Run system diagnostics and battery check"))
        assertEquals(SpecialistMode.PERSONAL_MEMORY, SpecialistRouter.classify("Remember that I prefer Earl Grey"))
        assertEquals(SpecialistMode.COMMUNICATIONS, SpecialistRouter.classify("Draft a message via WhatsApp to Alex"))
        assertEquals(SpecialistMode.SCHEDULING, SpecialistRouter.classify("Check my calendar for tomorrow meeting conflicts"))
        assertEquals(SpecialistMode.PHONE_CONTROL, SpecialistRouter.classify("Activate Focus protocol and turn on flashlight"))
        assertEquals(SpecialistMode.TASK_PLANNING, SpecialistRouter.classify("Take a note for my sprint checklist"))
        assertEquals(SpecialistMode.RESEARCH, SpecialistRouter.classify("Search latest news headlines today"))
        assertEquals(SpecialistMode.REASONING, SpecialistRouter.classify("Compare functional and object-oriented paradigms"))
    }

    @Test
    fun `all declared gemini tool names are present in function declarations`() {
        val declarations = JarvisToolDeclarations.buildFunctionDeclarations()
        val declaredNames = mutableSetOf<String>()
        for (i in 0 until declarations.length()) {
            declaredNames.add(declarations.getJSONObject(i).getString("name"))
        }
        assertTrue(declaredNames.contains("web_research"))
        assertTrue(declaredNames.contains("home_assistant_list_entities"))
        assertTrue(declaredNames.contains("home_assistant_control"))
        assertTrue(declaredNames.contains("activate_protocol"))
        assertEquals(JarvisToolDeclarations.ALL_TOOL_NAMES.toSet(), declaredNames)
    }

    @Test
    fun `sensitive app guard redacts banking, wallet, passwords, and custom exclusions`() {
        assertTrue(SensitiveAppGuard.isPackageSensitive("com.google.android.apps.walletnfcrel"))
        assertTrue(SensitiveAppGuard.isPackageSensitive("com.barclays.android.banking"))
        assertTrue(SensitiveAppGuard.isPackageSensitive("com.example.secretvault", "secretvault, internal.corp"))
        assertFalse(SensitiveAppGuard.isPackageSensitive("com.android.chrome"))
        assertEquals("[REDACTED: password field]", SensitiveAppGuard.redactTextIfSensitive("hunter2", isPasswordField = true))
        assertEquals(
            "[REDACTED: FLAG_SECURE protected window]",
            SensitiveAppGuard.redactTextIfSensitive("balance 9999", isPasswordField = false, isSecureWindow = true)
        )
        assertTrue(SensitiveAppGuard.redactTextIfSensitive("OTP: 482910", false).contains("[REDACTED]"))
        assertTrue(HomeAssistantClient.isSensitiveDomain("lock"))
        assertTrue(HomeAssistantClient.isSensitiveDomain("alarm_control_panel"))
        assertTrue(HomeAssistantClient.isSensitiveDomain("cover"))
        assertFalse(HomeAssistantClient.isSensitiveDomain("light"))
    }

    @Test
    fun `model discovery detects capabilities without hardcoded model IDs`() {
        val json = """
            {
              "models": [
                {
                  "name": "models/gemini-dynamic-flash-live",
                  "displayName": "Dynamic Flash Live",
                  "supportedGenerationMethods": ["bidiGenerateContent", "generateContent"]
                },
                {
                  "name": "models/gemini-dynamic-pro-preview",
                  "displayName": "Dynamic Pro",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/text-embed-only",
                  "displayName": "Embed",
                  "supportedGenerationMethods": ["embedContent"]
                }
              ]
            }
        """.trimIndent()

        val models = ModelDiscoveryService.parseModelsJson(json)
        assertEquals(2, models.size)

        val liveModel = ModelDiscoveryService.pickRecommendedLiveModel(models)
        assertNotNull(liveModel)
        assertTrue(ModelCapability.LIVE in liveModel!!.capabilities)
        assertTrue(ModelCapability.FLASH in liveModel.capabilities)

        val pro = models.first { it.id == "gemini-dynamic-pro-preview" }
        assertTrue(ModelCapability.PRO in pro.capabilities)
        assertFalse(pro.supportsLive)
    }

    @Test
    fun `prompt builder and pronunciation sanitizer enforce Jarvis identity`() {
        val settings = JarvisSettings(witLevel = 0.85f, sirFrequency = SirFrequency.FREQUENT)
        val prompt = JarvisPromptBuilder.buildSystemPrompt(settings, SpecialistMode.REASONING)
        assertTrue(prompt.contains("You are Jarvis"))
        assertTrue(prompt.contains("British"))
        assertTrue(prompt.contains("dry British wit"))
        assertTrue(prompt.contains("Sir"))

        assertEquals("Jarvis online", PronunciationSanitizer.sanitizeForSpeech("J.A.R.V.I.S. online"))
        assertEquals("Hello Jarvis", PronunciationSanitizer.sanitizeForSpeech("Hello J A R V I S"))
    }

    @Test
    fun `protocol engine encodes decodes and matches presets and custom macros`() {
        val presets = ProtocolEngine.defaultProtocols()
        assertEquals(4, presets.size)
        val encoded = ProtocolEngine.encode(presets)
        val decoded = ProtocolEngine.decode(encoded)
        assertEquals(presets.size, decoded.size)
        assertEquals("Focus", ProtocolEngine.matchProtocol(decoded, "focus mode")?.name)
        assertEquals("Driving", ProtocolEngine.matchProtocol(decoded, "Driving protocol")?.name)
        assertEquals("Evening", ProtocolEngine.matchProtocol(decoded, "evening")?.name)
        assertEquals("Morning", ProtocolEngine.matchProtocol(decoded, "morning")?.name)
    }

    @Test
    fun `calendar conflict detection and jaccard memory dedup work accurately`() {
        val events = listOf(
            CalendarEventInfo(1, "Standup", 1000L, 4000L, ""),
            CalendarEventInfo(2, "Design Review", 3000L, 6000L, ""),
            CalendarEventInfo(3, "Lunch", 7000L, 9000L, "")
        )
        val checked = DeviceContextProvider.detectConflicts(events)
        assertTrue(checked.first { it.id == 1L }.hasConflict)
        assertTrue(checked.first { it.id == 2L }.hasConflict)
        assertFalse(checked.first { it.id == 3L }.hasConflict)

        val sim = JarvisRepository.jaccardSimilarity(
            "User prefers dark OLED mode and strong coffee",
            "User prefers strong coffee and dark OLED mode"
        )
        assertTrue(sim > 0.99)
    }
}
