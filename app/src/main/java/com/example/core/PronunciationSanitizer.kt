package com.example.core

/**
 * Ensures Jarvis is always pronounced naturally as "Jarvis", never spelled out letter-by-letter.
 */
object PronunciationSanitizer {
    private val ACRONYM_REGEX = Regex(
        """\bJ\.?\s*A\.?\s*R\.?\s*V\.?\s*I\.?\s*S\.?(?=\s|$|[,!?;:])""",
        RegexOption.IGNORE_CASE
    )

    fun sanitizeForSpeech(text: String): String {
        return text.replace(ACRONYM_REGEX, "Jarvis")
            .replace(Regex("""\*\*([^*]+)\*\*"""), "$1")
            .replace(Regex("""`([^`]+)`"""), "$1")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    fun isQuietHour(settings: JarvisSettings, hourOfDay: Int): Boolean {
        if (!settings.quietHoursEnabled) return false
        val start = settings.quietHoursStartHour
        val end = settings.quietHoursEndHour
        return if (start <= end) {
            hourOfDay in start until end
        } else {
            hourOfDay >= start || hourOfDay < end
        }
    }
}
