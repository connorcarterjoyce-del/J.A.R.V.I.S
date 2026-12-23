package com.example.ai

enum class ModelCapability(val badge: String) {
    LIVE("LIVE"),
    PRO("PRO"),
    FLASH("FLASH"),
    LITE("LITE"),
    VISION("VISION")
}

data class DiscoveredModel(
    val id: String,
    val displayName: String,
    val description: String,
    val supportsGenerateContent: Boolean,
    val supportsLive: Boolean,
    val capabilities: Set<ModelCapability>,
    val inputTokenLimit: Int = 0
)

data class DiagnosticsResult(
    val modelId: String,
    val httpCode: Int,
    val latencyMs: Long,
    val success: Boolean,
    val sampleResponse: String,
    val errorDetail: String = ""
)

enum class SpecialistMode(val label: String, val shortBadge: String, val guidance: String) {
    REASONING(
        "Reasoning",
        "LOGIC",
        "Analyse carefully, break down trade-offs, and respond with crisp logic and calm precision."
    ),
    RESEARCH(
        "Research",
        "SEARCH",
        "Prefer web_research for current facts, news, weather, prices, and external verification. Cite sources succinctly."
    ),
    PHONE_CONTROL(
        "Phone Control",
        "PHONE",
        "Use native Android tools first, then Accessibility actions (read_screen, tap_element, input_text, scroll_or_swipe) verifying each step."
    ),
    PERSONAL_MEMORY(
        "Personal Memory",
        "MEMORY",
        "Check search_memory or save_memory for preferences, routines, facts, and contacts. Mention whether a memory is confirmed or inferred."
    ),
    COMMUNICATIONS(
        "Communications",
        "COMMS",
        "Draft or prepare messages/calls carefully. Respect confirmation gates before sending messages or placing direct calls."
    ),
    TASK_PLANNING(
        "Task Planning",
        "TASKS",
        "Structure work into actionable notes/tasks with manage_note or schedule_reminder. Keep plans pragmatic."
    ),
    SCHEDULING(
        "Scheduling",
        "SCHED",
        "Check calendar events for overlaps/conflicts before creating events or scheduling reminders."
    ),
    SYSTEM_DIAGNOSTICS(
        "System Diagnostics",
        "SYSTEM",
        "Inspect get_system_status to report exact battery, network, Bluetooth, permission, model, and memory status honestly."
    ),
    VISUAL_UNDERSTANDING(
        "Visual Understanding",
        "VISION",
        "Describe live camera or screen observations concisely, highlighting key details, text, errors, or UI affordances."
    )
}

data class ToolCallRequest(
    val id: String = "",
    val name: String,
    val argsJson: String
)

data class ToolExecutionResult(
    val name: String,
    val outputJson: String,
    val status: String = "OK",
    val humanSummary: String = ""
)

data class AgentStep(
    val index: Int,
    val phase: String, // PLAN, OBSERVE, EXECUTE, VERIFY, ADAPT
    val detail: String,
    val status: String = "RUNNING", // RUNNING, OK, WARN, ERROR
    val timestamp: Long = System.currentTimeMillis()
)

data class ConfirmationRequest(
    val id: String,
    val toolName: String,
    val title: String,
    val detail: String,
    val argsJson: String
)

data class ChatMessageUi(
    val id: Long = System.currentTimeMillis(),
    val role: String, // user, assistant, system, tool
    val content: String,
    val specialistMode: SpecialistMode = SpecialistMode.REASONING,
    val timestamp: Long = System.currentTimeMillis(),
    val isStreaming: Boolean = false
)
