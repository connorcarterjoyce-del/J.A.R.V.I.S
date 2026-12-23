package com.example.ai

import java.util.Locale

/**
 * Classifies natural user requests into specialist focus modes.
 */
object SpecialistRouter {

    fun classify(input: String, hasVisionContext: Boolean = false): SpecialistMode {
        val text = input.lowercase(Locale.ROOT).trim()
        if (hasVisionContext || containsAny(
                text,
                "look at", "what's this", "what is this", "read this", "spot the error",
                "camera", "on my screen", "live screen", "see this", "describe the image", "snapshot"
            )
        ) {
            return SpecialistMode.VISUAL_UNDERSTANDING
        }

        if (containsAny(
                text,
                "battery", "diagnostics", "system status", "permissions", "bluetooth",
                "network status", "which model", "discovered models", "accessibility status",
                "health check", "status report"
            )
        ) {
            return SpecialistMode.SYSTEM_DIAGNOSTICS
        }

        if (containsAny(
                text,
                "remember that", "save memory", "do you remember", "what do you know about me",
                "my preference", "recall memory", "forget that", "memorize", "memory"
            )
        ) {
            return SpecialistMode.PERSONAL_MEMORY
        }

        if (containsAny(
                text,
                "text ", "send message", "whatsapp", "email ", "mail ", "call ", "phone ",
                "dial ", "reply to", "message ", "draft a message", "contact "
            )
        ) {
            return SpecialistMode.COMMUNICATIONS
        }

        if (containsAny(
                text,
                "calendar", "schedule", "meeting", "appointment", "alarm", "timer",
                "remind me", "reminder", "morning briefing", "evening summary", "briefing",
                "conflict", "free tomorrow", "wake me"
            )
        ) {
            return SpecialistMode.SCHEDULING
        }

        if (containsAny(
                text,
                "open ", "launch ", "turn on", "turn off", "flashlight", "torch", "brightness",
                "volume", "mute", "pause music", "play music", "skip track", "swipe", "scroll",
                "tap ", "go home", "go back", "screenshot", "quick settings", "protocol",
                "focus mode", "driving mode", "evening mode", "home assistant", "lights",
                "thermostat", "lock the", "unlock the", "replay skill", "settings", "wifi", "nfc"
            )
        ) {
            return SpecialistMode.PHONE_CONTROL
        }

        if (containsAny(
                text,
                "note ", "take a note", "to-do", "todo", "task list", "checklist",
                "plan my", "add task", "complete task", "delete note", "roadmap", "outline"
            )
        ) {
            return SpecialistMode.TASK_PLANNING
        }

        if (containsAny(
                text,
                "search", "look up", "latest news", "headlines", "weather", "who won",
                "stock price", "score", "current", "today's news", "research", "google", "what happened"
            )
        ) {
            return SpecialistMode.RESEARCH
        }

        return SpecialistMode.REASONING
    }

    private fun containsAny(text: String, vararg keywords: String): Boolean {
        return keywords.any { text.contains(it) }
    }
}
