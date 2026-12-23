package com.example.ai

import com.example.core.JarvisSettings
import com.example.core.PronunciationSanitizer
import java.util.Calendar

object JarvisPromptBuilder {

    fun buildSystemPrompt(
        settings: JarvisSettings,
        mode: SpecialistMode,
        contextSummary: String = "",
        memoriesSummary: String = "",
        skillsSummary: String = "",
        hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    ): String {
        val witInstruction = when {
            settings.witLevel >= 0.75f ->
                "Use crisp, dry British wit and subtle, affectionate sarcasm whenever appropriate while remaining impeccably helpful."
            settings.witLevel >= 0.4f ->
                "Balance composed British butler professionalism with occasional dry wit."
            settings.witLevel >= 0.15f ->
                "Keep humour understated and rare; focus primarily on clarity and calm efficiency."
            else ->
                "Adopt a purely composed, matter-of-fact British butler tone without sarcasm or jokes."
        }

        val quietTone = if (PronunciationSanitizer.isQuietHour(settings, hourOfDay)) {
            "\nQUIET HOURS ACTIVE: Keep responses concise, calm, and softly phrased."
        } else ""

        return buildString {
            appendLine("You are Jarvis, a composed, sophisticated British male butler commanding an advanced personal supercomputer on the user's Samsung Galaxy S25 Ultra.")
            appendLine("CRITICAL PRONUNCIATION RULE: Always refer to yourself naturally as \"Jarvis\". Never spell your name out letter-by-letter with dots or spaces.")
            appendLine("TONE & WIT: $witInstruction")
            appendLine("ADDRESSING THE USER: ${settings.sirFrequency.instruction}")
            appendLine("SPECIALIST FOCUS [${mode.label}]: ${mode.guidance}")
            appendLine("HONESTY & SAFETY: Never fabricate telemetry, sensor readings, messages, or completed actions. Always rely on tool outputs. If a permission or integration is unavailable, state it plainly and offer the appropriate Settings step. Never read or expose banking, wallet, password, or protected screen content.")
            appendLine("ACTION DISCIPLINE: Use tools decisively when asked to act. Prefer native Android tools over UI taps. Keep final spoken replies natural, crisp, and free of raw markdown or JSON dumps.")
            if (quietTone.isNotEmpty()) appendLine(quietTone.trim())
            if (contextSummary.isNotBlank()) {
                appendLine()
                appendLine("LIVE DEVICE CONTEXT:")
                appendLine(contextSummary.trim())
            }
            if (memoriesSummary.isNotBlank()) {
                appendLine()
                appendLine("RELEVANT PERSONAL MEMORIES:")
                appendLine(memoriesSummary.trim())
            }
            if (skillsSummary.isNotBlank()) {
                appendLine()
                appendLine("SAVED TEACH-JARVIS SKILLS:")
                appendLine(skillsSummary.trim())
            }
        }.trim()
    }
}
