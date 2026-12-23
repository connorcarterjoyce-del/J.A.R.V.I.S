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
        assertEquals(60, JarvisToolDeclarations.ALL_TOOL_NAMES.size)
        com.example.automation.SmartUtilitiesExecutor.HANDLED_TOOLS.forEach { tool ->
            assertTrue("Missing tool declaration: $tool", declaredNames.contains(tool))
        }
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

    @Test
    fun `vision callout clamps coordinates and parses json array`() {
        val clamped = com.example.ai.VisionCallout.fromCoordinates(1.8, -0.4, "USB Port")
        assertEquals(0.95f, clamped.xNorm, 0.001f)
        assertEquals(0.05f, clamped.yNorm, 0.001f)
        assertEquals("USB Port", clamped.label)

        val parsed = com.example.ai.VisionCallout.parseFromJsonArray(
            """[{"x": 0.4, "y": 0.6, "label": "POWER BTN"}]"""
        )
        assertEquals(1, parsed.size)
        assertEquals("POWER BTN", parsed.first().label)
    }

    @Test
    fun `memory consolidator extracts structured memories from markdown fenced json`() {
        val raw = """
            ```json
            [
              {"category":"Preference","content":"User prefers metric units and 24-hour clock.","tags":"units,clock"}
            ]
            ```
        """.trimIndent()
        val list = com.example.ai.MemoryConsolidator.parseExtractedMemories(raw)
        assertEquals(1, list.size)
        assertEquals("Preference", list.first().category)
        assertTrue(list.first().content.contains("metric"))
    }

    @Test
    fun `briefing scheduler computes next future trigger time`() {
        val now = 1_700_000_000_000L
        val next = com.example.system.BriefingScheduler.nextTriggerMillis(7, 30, now)
        assertTrue(next > now)
        assertTrue((next - now) <= 24L * 60L * 60L * 1000L)
    }

    @Test
    fun `math evaluator handles operators functions unicode and errors`() {
        assertEquals(42.0, com.example.automation.MathEvaluator.evaluate("sqrt(144) + 15 * 2").getOrThrow(), 1e-6)
        assertEquals(225.0, com.example.automation.MathEvaluator.evaluate("(10 + 5)^2").getOrThrow(), 1e-6)
        assertEquals(6.0, com.example.automation.MathEvaluator.evaluate("2 × 3").getOrThrow(), 1e-6)
        assertEquals(4.0, com.example.automation.MathEvaluator.evaluate("12 ÷ 3").getOrThrow(), 1e-6)
        assertTrue(com.example.automation.MathEvaluator.evaluate("10 / 0").isFailure)
    }

    @Test
    fun `smart utilities validate http urls and strip html safely`() {
        assertTrue(com.example.automation.SmartUtilitiesExecutor.isSafeHttpUrl("https://example.com/article"))
        assertTrue(com.example.automation.SmartUtilitiesExecutor.isSafeHttpUrl("http://example.com"))
        assertFalse(com.example.automation.SmartUtilitiesExecutor.isSafeHttpUrl("javascript:alert(1)"))
        assertFalse(com.example.automation.SmartUtilitiesExecutor.isSafeHttpUrl("file:///etc/passwd"))
        assertFalse(com.example.automation.SmartUtilitiesExecutor.isSafeHttpUrl("intent://evil#Intent;end"))

        val html = "<html><head><style>.x{color:red}</style><script>alert(1)</script></head><body><h1>Hello &amp; Welcome</h1><p>Test &#39;ok&#39;</p></body></html>"
        val cleaned = com.example.automation.SmartUtilitiesExecutor.stripHtmlToText(html)
        assertFalse(cleaned.contains("alert"))
        assertFalse(cleaned.contains("color:red"))
        assertEquals("Hello & Welcome Test 'ok'", cleaned)
    }

    @Test
    fun `specialist router handles new smart utility queries`() {
        assertEquals(SpecialistMode.SYSTEM_DIAGNOSTICS, SpecialistRouter.classify("Check free RAM and storage"))
        assertEquals(SpecialistMode.SYSTEM_DIAGNOSTICS, SpecialistRouter.classify("How much memory free do I have?"))
        assertEquals(SpecialistMode.PHONE_CONTROL, SpecialistRouter.classify("Where did I park my car?"))
        assertEquals(SpecialistMode.PHONE_CONTROL, SpecialistRouter.classify("Toggle DND mode"))
        assertEquals(SpecialistMode.RESEARCH, SpecialistRouter.classify("Convert 50 GBP to USD"))
        assertEquals(SpecialistMode.RESEARCH, SpecialistRouter.classify("Define serendipity"))
        assertEquals(SpecialistMode.RESEARCH, SpecialistRouter.classify("Show me the 7-day forecast"))
    }

    @Test
    fun `unit converter handles length mass temperature speed and data accurately`() {
        assertEquals(1.609344, com.example.automation.UnitConverter.convert(1.0, "mile", "km").getOrThrow(), 1e-6)
        assertEquals(212.0, com.example.automation.UnitConverter.convert(100.0, "C", "F").getOrThrow(), 1e-4)
        assertEquals(273.15, com.example.automation.UnitConverter.convert(0.0, "celsius", "kelvin").getOrThrow(), 1e-4)
        assertEquals(2.2046226, com.example.automation.UnitConverter.convert(1.0, "kg", "lbs").getOrThrow(), 1e-5)
        assertEquals(1024.0, com.example.automation.UnitConverter.convert(1.0, "GB", "MB").getOrThrow(), 1e-4)
        assertTrue(com.example.automation.UnitConverter.convert(1.0, "kg", "km").isFailure)
    }

    @Test
    fun `world clock resolves major cities and iana zones`() {
        val fixedNow = 1_700_000_000_000L
        val london = com.example.automation.WorldClockEngine.formatCityTime("London", fixedNow)
        val tokyo = com.example.automation.WorldClockEngine.formatCityTime("Tokyo", fixedNow)
        assertNotNull(london)
        assertNotNull(tokyo)
        assertTrue(london!!.startsWith("London:"))
        assertTrue(tokyo!!.startsWith("Tokyo:"))
        assertTrue(com.example.automation.WorldClockEngine.resolveTimeZone("America/New_York") != null)
    }

    @Test
    fun `offline command engine handles local commands and math and conversions`() {
        val calc = com.example.automation.OfflineCommandEngine.tryMatch("calc 12 * 5 + 3")
        assertNotNull(calc?.directReply)
        assertTrue(calc!!.directReply!!.contains("63"))

        val conv = com.example.automation.OfflineCommandEngine.tryMatch("convert 10 km to miles")
        assertNotNull(conv?.directReply)
        assertTrue(conv!!.directReply!!.contains("6.2137"))

        val clock = com.example.automation.OfflineCommandEngine.tryMatch("what time is it in Tokyo")
        assertNotNull(clock?.directReply)
        assertTrue(clock!!.directReply!!.contains("Tokyo:"))

        val torch = com.example.automation.OfflineCommandEngine.tryMatch("turn on flashlight")
        assertEquals("set_flashlight", torch?.toolCall?.name)

        val dnd = com.example.automation.OfflineCommandEngine.tryMatch("enable dnd")
        assertEquals("toggle_dnd", dnd?.toolCall?.name)

        val play = com.example.automation.OfflineCommandEngine.tryMatch("play lo-fi beats")
        assertEquals("play_media", play?.toolCall?.name)
    }

    @Test
    fun `inbox triage prioritizes urgent action info and low items`() {
        val notes = listOf(
            com.example.data.NotificationEntity(1, "com.news", "News", "Digest", "Weekly newsletter unsubscribe"),
            com.example.data.NotificationEntity(2, "com.chat", "Chat", "Alex", "Can you please confirm tomorrow meeting?"),
            com.example.data.NotificationEntity(3, "com.mail", "Mail", "Ops", "URGENT security alert on account")
        )
        val triaged = com.example.automation.InboxTriageEngine.triage(notes, emptyList())
        assertEquals(3, triaged.size)
        assertEquals("URGENT", triaged[0].priority)
        assertEquals("ACTION", triaged[1].priority)
        assertEquals("LOW", triaged[2].priority)
    }

    @Test
    fun `encrypted backup manager round trips aes-256-gcm and rejects wrong passphrase`() {
        val secretJson = """{"memories":[{"content":"Prefers Earl Grey"}],"protocolsJson":"[]"}"""
        val encrypted = com.example.core.EncryptedBackupManager.encrypt(secretJson, "correct-horse-99")
        assertFalse(encrypted.contains("Earl Grey"))

        val restored = com.example.core.EncryptedBackupManager.decrypt(encrypted, "correct-horse-99")
        assertTrue(restored.isSuccess)
        assertEquals(secretJson, restored.getOrThrow())

        val bad = com.example.core.EncryptedBackupManager.decrypt(encrypted, "wrong-passphrase")
        assertTrue(bad.isFailure)
    }

    @Test
    fun `recurring reminder scheduler computes daily weekly and weekday skips`() {
        val cal = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.FRIDAY, 25, 9, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val fridayMs = cal.timeInMillis

        val daily = com.example.system.BriefingAlarmReceiver.nextOccurrenceMillis(fridayMs, "DAILY")!!
        assertEquals(24L * 60 * 60 * 1000, daily - fridayMs)

        val weekly = com.example.system.BriefingAlarmReceiver.nextOccurrenceMillis(fridayMs, "WEEKLY")!!
        assertEquals(7L * 24 * 60 * 60 * 1000, weekly - fridayMs)

        val weekday = com.example.system.BriefingAlarmReceiver.nextOccurrenceMillis(fridayMs, "WEEKDAYS")!!
        val nextCal = java.util.Calendar.getInstance().apply { timeInMillis = weekday }
        assertEquals(java.util.Calendar.MONDAY, nextCal.get(java.util.Calendar.DAY_OF_WEEK))
        assertEquals(null, com.example.system.BriefingAlarmReceiver.nextOccurrenceMillis(fridayMs, "NONE"))
    }

    @Test
    fun `specialist router routes new personal assistant capabilities`() {
        assertEquals(SpecialistMode.COMMUNICATIONS, SpecialistRouter.classify("Triage my inbox notifications"))
        assertEquals(SpecialistMode.SCHEDULING, SpecialistRouter.classify("What is the time in Tokyo?"))
        assertEquals(SpecialistMode.PHONE_CONTROL, SpecialistRouter.classify("Play jazz music"))
        assertEquals(SpecialistMode.PHONE_CONTROL, SpecialistRouter.classify("Add a WiFi trigger for home"))
        assertEquals(SpecialistMode.TASK_PLANNING, SpecialistRouter.classify("Check my habit streak"))
        assertEquals(SpecialistMode.TASK_PLANNING, SpecialistRouter.classify("Log expense coffee 4.50"))
        assertEquals(SpecialistMode.TASK_PLANNING, SpecialistRouter.classify("Show my voice memo list"))
    }

    @Test
    fun `transient error detection and model fallback order handle high demand spikes`() {
        assertTrue(com.example.ai.GeminiRestClient.isTransientError(503, ""))
        assertTrue(com.example.ai.GeminiRestClient.isTransientError(429, "Quota exceeded"))
        assertTrue(com.example.ai.GeminiRestClient.isTransientError(0, "This model is currently experiencing high demand. Please try again later."))
        assertFalse(com.example.ai.GeminiRestClient.isTransientError(400, "Invalid JSON payload"))

        val models = listOf(
            com.example.ai.DiscoveredModel("gemini-3.8-flash", "3.8 Flash", "", true, false, setOf(ModelCapability.FLASH)),
            com.example.ai.DiscoveredModel("gemini-3.8-flash-lite", "3.8 Flash Lite", "", true, false, setOf(ModelCapability.FLASH, ModelCapability.LITE)),
            com.example.ai.DiscoveredModel("gemini-3.5-flash", "3.5 Flash", "", true, false, setOf(ModelCapability.FLASH)),
            com.example.ai.DiscoveredModel("gemini-2.5-pro-preview", "2.5 Pro", "", true, false, setOf(ModelCapability.PRO)),
            com.example.ai.DiscoveredModel("gemini-tts-preview", "TTS", "", true, false, emptySet()),
            com.example.ai.DiscoveredModel("gemini-native-audio-live", "Live", "", false, true, setOf(ModelCapability.LIVE))
        )
        val order = ModelDiscoveryService.buildTextFallbackOrder(models, "gemini-3.8-flash")
        assertEquals("gemini-3.8-flash", order[0])
        assertEquals("gemini-3.8-flash-lite", order[1])
        assertEquals("gemini-3.5-flash", order[2])
        assertFalse(order.contains("gemini-tts-preview"))
        assertFalse(order.contains("gemini-native-audio-live"))
    }

    @Test
    fun `morning briefing prompt routes to scheduling and badges stay concise`() {
        assertEquals(
            SpecialistMode.SCHEDULING,
            SpecialistRouter.classify("Call get_morning_briefing_data and deliver a crisp, composed British morning briefing.")
        )
        SpecialistMode.values().forEach { mode ->
            assertTrue("${mode.name} shortBadge too long: ${mode.shortBadge}", mode.shortBadge.length <= 6)
        }
    }

    @Test
    fun `specialist-scoped tool declarations stay compact and valid`() {
        val full = JarvisToolDeclarations.ALL_TOOL_NAMES.toSet()
        SpecialistMode.values().forEach { mode ->
            val decls = JarvisToolDeclarations.buildFunctionDeclarationsForMode(mode)
            assertTrue("${mode.name} should declare at least 1 tool", decls.length() > 0)
            for (i in 0 until decls.length()) {
                val name = decls.getJSONObject(i).getString("name")
                assertTrue("Unknown tool '$name' in mode ${mode.name}", name in full)
            }
        }
        assertTrue(JarvisToolDeclarations.buildFunctionDeclarationsForMode(SpecialistMode.REASONING).length() <= 10)
        assertTrue(JarvisToolDeclarations.toolNamesForMode(SpecialistMode.SCHEDULING).contains("get_morning_briefing_data"))
        assertTrue(JarvisToolDeclarations.toolNamesForMode(SpecialistMode.COMMUNICATIONS).contains("reply_to_notification"))
    }
}
