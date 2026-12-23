package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AgentStep
import com.example.ai.ChatMessageUi
import com.example.ai.ConfirmationRequest
import com.example.ai.DiagnosticsResult
import com.example.ai.DiscoveredModel
import com.example.ai.GeminiLiveClient
import com.example.ai.GeminiRestClient
import com.example.ai.JarvisPromptBuilder
import com.example.ai.LiveConnectionState
import com.example.ai.ModelDiscoveryService
import com.example.ai.SpecialistMode
import com.example.ai.SpecialistRouter
import com.example.automation.DeviceActionExecutor
import com.example.automation.DeviceContextProvider
import com.example.automation.DeviceContextSnapshot
import com.example.automation.HomeAssistantClient
import com.example.automation.JarvisAccessibilityService
import com.example.automation.JarvisProtocol
import com.example.automation.ProtocolEngine
import com.example.core.JarvisSettings
import com.example.core.JarvisSettingsStore
import com.example.core.PronunciationSanitizer
import com.example.core.SecureKeyStore
import com.example.data.ActionLogEntity
import com.example.data.ConversationEntity
import com.example.data.JarvisDatabase
import com.example.data.JarvisRepository
import com.example.data.MemoryEntity
import com.example.data.NoteEntity
import com.example.data.NotificationEntity
import com.example.data.ScheduledTaskEntity
import com.example.data.SkillEntity
import com.example.system.FloatingOrbService
import com.example.system.JarvisAppStateBus
import com.example.system.JarvisExternalEvent
import com.example.system.JarvisRuntimeMode
import com.example.system.JarvisWidgetProvider
import com.example.system.ScreenCaptureService
import com.example.voice.AudioDuckingController
import com.example.voice.JarvisSoundEffects
import com.example.voice.JarvisVoiceEngine
import com.example.voice.JarvisVoiceService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.UUID

sealed interface UiEffect {
    data object RequestRuntimePermissions : UiEffect
    data object RequestScreenCaptureConsent : UiEffect
    data object LaunchSpeechDictation : UiEffect
    data class ShareText(val title: String, val text: String) : UiEffect
    data class Toast(val message: String) : UiEffect
}

class JarvisViewModel(application: Application) : AndroidViewModel(application) {

    private val ctx = application.applicationContext
    val keyStore = SecureKeyStore(ctx)
    private val settingsStore = JarvisSettingsStore(ctx)
    private val dao = JarvisDatabase.getInstance(ctx).jarvisDao()
    private val repository = JarvisRepository(dao)
    private val contextProvider = DeviceContextProvider(ctx)
    private val discoveryService = ModelDiscoveryService()
    private val geminiRest = GeminiRestClient()
    private val homeAssistant = HomeAssistantClient()
    private val ducking = AudioDuckingController(ctx)
    private val sfx = JarvisSoundEffects(ctx)
    val voiceEngine = JarvisVoiceEngine(ctx, keyStore, ducking)

    val settings: StateFlow<JarvisSettings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, JarvisSettings())

    val memories: StateFlow<List<MemoryEntity>> = repository.memories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val conversations: StateFlow<List<ConversationEntity>> = repository.conversations
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val notifications: StateFlow<List<NotificationEntity>> = repository.notifications
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val tasks: StateFlow<List<ScheduledTaskEntity>> = repository.tasks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val notes: StateFlow<List<NoteEntity>> = repository.notes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val actionLogs: StateFlow<List<ActionLogEntity>> = repository.actionLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val skills: StateFlow<List<SkillEntity>> = repository.skills
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val teachingActive: StateFlow<Boolean> = JarvisAccessibilityService.isRecording
    val recordedStepCount: StateFlow<Int> = JarvisAccessibilityService.recordedStepCount
    val screenShareActive: StateFlow<Boolean> = JarvisAppStateBus.screenCaptureActive
    val activeVoiceLabel: StateFlow<String> = voiceEngine.activeVoiceLabel

    private val _selectedTab = MutableStateFlow(0)
    val selectedTab: StateFlow<Int> = _selectedTab.asStateFlow()

    private val _showCameraSheet = MutableStateFlow(false)
    val showCameraSheet: StateFlow<Boolean> = _showCameraSheet.asStateFlow()

    private val _discoveredModels = MutableStateFlow<List<DiscoveredModel>>(emptyList())
    val discoveredModels: StateFlow<List<DiscoveredModel>> = _discoveredModels.asStateFlow()

    private val _discoveryStatus = MutableStateFlow("")
    val discoveryStatus: StateFlow<String> = _discoveryStatus.asStateFlow()

    private val _diagnostics = MutableStateFlow<DiagnosticsResult?>(null)
    val diagnostics: StateFlow<DiagnosticsResult?> = _diagnostics.asStateFlow()

    private val _haStatus = MutableStateFlow("")
    val haStatus: StateFlow<String> = _haStatus.asStateFlow()

    private val _contextSnapshot = MutableStateFlow<DeviceContextSnapshot?>(null)
    val contextSnapshot: StateFlow<DeviceContextSnapshot?> = _contextSnapshot.asStateFlow()

    private val _activeSpecialist = MutableStateFlow(SpecialistMode.REASONING)
    val activeSpecialist: StateFlow<SpecialistMode> = _activeSpecialist.asStateFlow()

    private val _messages = MutableStateFlow<List<ChatMessageUi>>(emptyList())
    val messages: StateFlow<List<ChatMessageUi>> = _messages.asStateFlow()

    private val _agentSteps = MutableStateFlow<List<AgentStep>>(emptyList())
    val agentSteps: StateFlow<List<AgentStep>> = _agentSteps.asStateFlow()

    private val _loopPaused = MutableStateFlow(false)
    val loopPaused: StateFlow<Boolean> = _loopPaused.asStateFlow()

    private val _latestVisionReply = MutableStateFlow("")
    val latestVisionReply: StateFlow<String> = _latestVisionReply.asStateFlow()

    private val _keyMaskTick = MutableStateFlow(0)
    val keyMaskTick: StateFlow<Int> = _keyMaskTick.asStateFlow()

    private val _effects = MutableSharedFlow<UiEffect>(extraBufferCapacity = 16)
    val effects: SharedFlow<UiEffect> = _effects.asSharedFlow()

    val runtimeMode: StateFlow<JarvisRuntimeMode> = JarvisAppStateBus.mode
    val statusLine: StateFlow<String> = JarvisAppStateBus.statusLine
    val pendingConfirmation: StateFlow<ConfirmationRequest?> = JarvisAppStateBus.pendingConfirmation

    private var activeConversationId: Long? = null
    private var conversationHistoryJson = JSONArray()
    private var activeLoopJob: Job? = null
    private val pendingConfirmations = mutableMapOf<String, CompletableDeferred<Boolean>>()

    private val actionExecutor = DeviceActionExecutor(
        context = ctx,
        repository = repository,
        contextProvider = contextProvider,
        homeAssistant = homeAssistant,
        geminiRest = geminiRest,
        keyStore = keyStore,
        awaitConfirmation = { req -> awaitUserConfirmation(req) },
        onProtocolBriefing = { kind -> runInteractiveBriefing(kind) }
    )

    val liveClient = GeminiLiveClient(
        onTranscript = { role, text ->
            viewModelScope.launch {
                val clean = PronunciationSanitizer.sanitizeForSpeech(text)
                if (clean.isNotBlank()) {
                    appendTranscript(role, clean, SpecialistMode.VISUAL_UNDERSTANDING)
                    if (role == "assistant") _latestVisionReply.value = clean
                }
            }
        },
        onToolCall = { req ->
            val mode = SpecialistRouter.classify(req.name)
            actionExecutor.execute(req, settings.value, mode.name)
        },
        onError = { err ->
            viewModelScope.launch {
                sfx.playAlertTone()
                JarvisAppStateBus.setMode(JarvisRuntimeMode.ERROR, "LIVE ERR")
                appendTranscript("system", "Live link error: $err", SpecialistMode.SYSTEM_DIAGNOSTICS)
            }
        }
    )

    val liveState: StateFlow<LiveConnectionState> = liveClient.state
    val amplitude: StateFlow<Float> = liveClient.amplitude

    init {
        JarvisAppStateBus.onVideoFrameCallback = { b64 ->
            liveClient.sendVideoFrame(b64)
        }
        viewModelScope.launch {
            settings.collect { s ->
                sfx.enabled = s.soundEffectsEnabled
                JarvisAccessibilityService.extraExclusions = s.extraExcludedPackages
            }
        }
        viewModelScope.launch {
            JarvisAppStateBus.mode.collect {
                JarvisWidgetProvider.updateAll(ctx, JarvisAppStateBus.statusLine.value)
            }
        }
        viewModelScope.launch {
            JarvisAppStateBus.events.collect { handleExternalEvent(it) }
        }
        viewModelScope.launch {
            refreshContext()
            if (keyStore.hasSecret(SecureKeyStore.SLOT_GEMINI_API_KEY)) {
                discoverModels()
            }
            maybeRunProactiveGreeting()
        }
    }

    fun setTab(index: Int) {
        _selectedTab.value = index
    }

    fun openCameraSheet() {
        _showCameraSheet.value = true
        JarvisAppStateBus.setMode(JarvisRuntimeMode.LIVE_CAMERA, "MARK VII VISION")
        sfx.playWakeChime()
    }

    fun closeCameraSheet() {
        _showCameraSheet.value = false
        if (!screenShareActive.value && liveState.value == LiveConnectionState.CONNECTED) {
            liveClient.disconnect()
        }
        JarvisAppStateBus.setMode(JarvisRuntimeMode.STANDBY, "STANDBY • READY")
    }

    fun updateSettings(transform: (JarvisSettings) -> JarvisSettings) {
        viewModelScope.launch { settingsStore.update(transform) }
    }

    fun saveGeminiKey(key: String, autoDiscover: Boolean = true) {
        keyStore.putSecret(SecureKeyStore.SLOT_GEMINI_API_KEY, key)
        _keyMaskTick.value++
        if (autoDiscover) discoverModels()
    }

    fun saveHaConfig(url: String, token: String) {
        if (token.isNotBlank()) keyStore.putSecret(SecureKeyStore.SLOT_HOME_ASSISTANT_TOKEN, token)
        _keyMaskTick.value++
        updateSettings { it.copy(homeAssistantUrl = url.trim().trimEnd('/')) }
        _haStatus.value = "Home Assistant credentials saved."
    }

    fun testHaConnection() {
        viewModelScope.launch {
            val token = keyStore.getSecret(SecureKeyStore.SLOT_HOME_ASSISTANT_TOKEN)
            val (_, msg) = homeAssistant.testConnection(settings.value.homeAssistantUrl, token)
            _haStatus.value = msg
        }
    }

    fun saveElevenLabs(apiKey: String, voiceId: String) {
        if (apiKey.isNotBlank()) keyStore.putSecret(SecureKeyStore.SLOT_ELEVENLABS_API_KEY, apiKey)
        _keyMaskTick.value++
        updateSettings { it.copy(elevenLabsVoiceId = voiceId.trim()) }
    }

    fun discoverModels() {
        viewModelScope.launch {
            val key = keyStore.getSecret(SecureKeyStore.SLOT_GEMINI_API_KEY)
            _discoveryStatus.value = "Querying v1beta/models..."
            val resp = discoveryService.discoverModels(key)
            if (resp.error != null) {
                _discoveryStatus.value = "HTTP ${resp.httpCode}: ${resp.error}"
                return@launch
            }
            _discoveredModels.value = resp.models
            val textRec = ModelDiscoveryService.pickRecommendedTextModel(resp.models)
            val liveRec = ModelDiscoveryService.pickRecommendedLiveModel(resp.models)
            val current = settingsStore.settingsFlow.first()
            settingsStore.update { s ->
                s.copy(
                    preferredTextModelId = s.preferredTextModelId.takeIf { id -> resp.models.any { it.id == id && it.supportsGenerateContent } }
                        ?: textRec?.id.orEmpty(),
                    preferredLiveModelId = s.preferredLiveModelId.takeIf { id -> resp.models.any { it.id == id && it.supportsLive } }
                        ?: liveRec?.id.orEmpty()
                )
            }
            val liveCount = resp.models.count { it.supportsLive }
            _discoveryStatus.value = "Discovered ${resp.models.size} models ($liveCount LIVE) in ${resp.latencyMs}ms (HTTP ${resp.httpCode})."
            if (current.preferredTextModelId.isBlank() && textRec != null) sfx.playVerifiedChime()
        }
    }

    fun runDiagnostics() {
        viewModelScope.launch {
            val key = keyStore.getSecret(SecureKeyStore.SLOT_GEMINI_API_KEY)
            val model = settings.value.preferredTextModelId
            _diagnostics.value = geminiRest.runDiagnostics(key, model)
        }
    }

    fun testVoice() {
        sfx.playWakeChime()
        voiceEngine.speak(
            "Good day, Sir. This is Jarvis. All local speech systems are calibrated and awaiting your command.",
            settings.value
        )
    }

    fun refreshContext() {
        viewModelScope.launch {
            _contextSnapshot.value = contextProvider.captureFullSnapshot(settings.value.fallbackWeatherCity)
        }
    }

    fun completeOnboarding() {
        updateSettings { it.copy(onboardingComplete = true) }
        sfx.playVerifiedChime()
    }

    fun toggleLiveVoiceSession() {
        if (liveState.value == LiveConnectionState.CONNECTED || liveState.value == LiveConnectionState.CONNECTING) {
            liveClient.disconnect()
            JarvisAppStateBus.setMode(JarvisRuntimeMode.STANDBY, "STANDBY • READY")
            sfx.playStopTone()
        } else {
            startLiveSession(JarvisRuntimeMode.LIVE_VOICE, "LIVE VOICE")
        }
    }

    fun startLiveSession(targetMode: JarvisRuntimeMode = JarvisRuntimeMode.LIVE_CAMERA, status: String = "LIVE LINK") {
        val key = keyStore.getSecret(SecureKeyStore.SLOT_GEMINI_API_KEY)
        val liveModel = settings.value.preferredLiveModelId
        if (key.isBlank() || liveModel.isBlank()) {
            _effects.tryEmit(UiEffect.Toast("Configure Gemini key & discover a LIVE model in System tab first."))
            return
        }
        viewModelScope.launch {
            sfx.playWakeChime()
            val ctxText = _contextSnapshot.value?.let { contextProvider.formatCompactSummary(it) }.orEmpty()
            val prompt = JarvisPromptBuilder.buildSystemPrompt(
                settings = settings.value,
                mode = SpecialistMode.VISUAL_UNDERSTANDING,
                contextSummary = ctxText
            )
            JarvisAppStateBus.setMode(targetMode, status)
            liveClient.connect(key, liveModel, prompt)
        }
    }

    fun toggleScreenShare() {
        if (screenShareActive.value) {
            ctx.startService(Intent(ctx, ScreenCaptureService::class.java).setAction(ScreenCaptureService.ACTION_STOP))
            JarvisAppStateBus.setMode(JarvisRuntimeMode.STANDBY, "STANDBY • READY")
            sfx.playStopTone()
        } else {
            _effects.tryEmit(UiEffect.RequestScreenCaptureConsent)
        }
    }

    fun onMediaProjectionGranted(resultCode: Int, data: Intent) {
        if (liveState.value != LiveConnectionState.CONNECTED) {
            startLiveSession(JarvisRuntimeMode.LIVE_SCREEN, "LIVE SCREEN")
        } else {
            JarvisAppStateBus.setMode(JarvisRuntimeMode.LIVE_SCREEN, "LIVE SCREEN")
        }
        val svcIntent = Intent(ctx, ScreenCaptureService::class.java).apply {
            putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
            putExtra(ScreenCaptureService.EXTRA_DATA_INTENT, data)
        }
        ContextCompat.startForegroundService(ctx, svcIntent)
    }

    fun analyzeSnapshot(prompt: String, jpegBase64: String) {
        viewModelScope.launch {
            val key = keyStore.getSecret(SecureKeyStore.SLOT_GEMINI_API_KEY)
            val model = settings.value.preferredTextModelId
            _latestVisionReply.value = "Analysing snapshot..."
            val sysPrompt = JarvisPromptBuilder.buildSystemPrompt(settings.value, SpecialistMode.VISUAL_UNDERSTANDING)
            val res = geminiRest.analyzeImageSnapshot(key, model, sysPrompt, prompt, jpegBase64)
            val text = if (res.error == null) PronunciationSanitizer.sanitizeForSpeech(res.text) else "Vision error: ${res.error}"
            _latestVisionReply.value = text
            appendTranscript("user", "[Snapshot] $prompt", SpecialistMode.VISUAL_UNDERSTANDING)
            appendTranscript("assistant", text, SpecialistMode.VISUAL_UNDERSTANDING)
            if (res.error == null) voiceEngine.speak(text, settings.value)
        }
    }

    /**
     * Autonomous Observation Loop: plan -> observe -> execute -> verify -> adapt/recover.
     */
    fun sendCommand(userText: String, speakReply: Boolean = true, autoListenAfter: Boolean = false) {
        val trimmed = userText.trim()
        if (trimmed.isEmpty()) return
        val key = keyStore.getSecret(SecureKeyStore.SLOT_GEMINI_API_KEY)
        val modelId = settings.value.preferredTextModelId
        val mode = SpecialistRouter.classify(trimmed, _showCameraSheet.value)
        _activeSpecialist.value = mode

        // Quick local protocol check if API key is missing
        if (key.isBlank() || modelId.isBlank()) {
            val protocols = ProtocolEngine.decode(settings.value.protocolsJson)
            val matched = ProtocolEngine.matchProtocol(protocols, trimmed)
            if (matched != null) {
                runProtocol(matched)
                return
            }
            viewModelScope.launch {
                appendTranscript("system", "Please enter your Gemini API key and run Model Discovery in the System tab.", mode)
            }
            return
        }

        if (liveState.value == LiveConnectionState.CONNECTED) {
            viewModelScope.launch { appendTranscript("user", trimmed, mode) }
            liveClient.sendTextPrompt(trimmed)
            return
        }

        activeLoopJob?.cancel()
        _loopPaused.value = false
        _agentSteps.value = emptyList()

        activeLoopJob = viewModelScope.launch {
            sfx.playActionTick()
            appendTranscript("user", trimmed, mode)
            JarvisAppStateBus.setMode(JarvisRuntimeMode.THINKING, "THINKING • ${mode.label.uppercase()}")
            pushStep(1, "PLAN", "Routing to ${mode.label} specialist", "RUNNING")

            val ctxSnap = contextProvider.captureFullSnapshot(settings.value.fallbackWeatherCity)
            _contextSnapshot.value = ctxSnap
            val mems = repository.searchMemories(trimmed, 6).joinToString("\n") {
                "- [${it.category}/${if (it.confirmed) "confirmed" else "inferred"}] ${it.content}"
            }
            val skillList = repository.getAllSkills().take(8).joinToString("\n") {
                "- ${it.name}: ${it.description}"
            }
            val systemPrompt = JarvisPromptBuilder.buildSystemPrompt(
                settings = settings.value,
                mode = mode,
                contextSummary = contextProvider.formatCompactSummary(ctxSnap),
                memoriesSummary = mems,
                skillsSummary = skillList
            )

            conversationHistoryJson.put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", trimmed)))
            })

            val maxSteps = settings.value.maxAutonomousSteps.coerceIn(1, 20)
            var finalReply = ""

            for (stepIdx in 1..maxSteps) {
                while (_loopPaused.value) {
                    JarvisAppStateBus.setMode(JarvisRuntimeMode.PAUSED, "PAUSED")
                    delay(200)
                }
                JarvisAppStateBus.setMode(JarvisRuntimeMode.EXECUTING, "STEP $stepIdx/$maxSteps")
                val turn = geminiRest.generateTurn(key, modelId, systemPrompt, conversationHistoryJson, includeTools = true)
                if (turn.error != null) {
                    pushStep(stepIdx, "ADAPT", "Error: ${turn.error}", "ERROR")
                    sfx.playAlertTone()
                    finalReply = "I encountered an error reaching the Gemini core: ${turn.error}"
                    JarvisAppStateBus.setMode(JarvisRuntimeMode.ERROR, "ERROR")
                    break
                }

                turn.rawModelContent?.let { conversationHistoryJson.put(it) }

                if (turn.toolCalls.isEmpty()) {
                    finalReply = turn.text.ifBlank { "Done, Sir." }
                    pushStep(stepIdx, "VERIFY", "Completed response", "OK")
                    break
                }

                val responseParts = JSONArray()
                for (call in turn.toolCalls) {
                    while (_loopPaused.value) {
                        JarvisAppStateBus.setMode(JarvisRuntimeMode.PAUSED, "PAUSED")
                        delay(200)
                    }
                    pushStep(stepIdx, "EXECUTE", "${call.name}(${call.argsJson.take(60)})", "RUNNING")
                    val execRes = actionExecutor.execute(call, settings.value, mode.name)
                    pushStep(
                        stepIdx,
                        "OBSERVE",
                        execRes.humanSummary.ifBlank { execRes.status },
                        if (execRes.status == "OK" || execRes.status == "CONFIRMED") "OK" else "WARN"
                    )
                    val parsedResp = runCatching { JSONObject(execRes.outputJson) }.getOrElse {
                        JSONObject().put("result", execRes.outputJson)
                    }
                    responseParts.put(JSONObject().apply {
                        put("functionResponse", JSONObject().apply {
                            put("name", call.name)
                            put("response", parsedResp)
                        })
                    })
                }
                conversationHistoryJson.put(JSONObject().apply {
                    put("role", "user")
                    put("parts", responseParts)
                })
                if (turn.text.isNotBlank()) finalReply = turn.text
            }

            if (finalReply.isBlank()) {
                finalReply = "I reached the autonomous step limit ($maxSteps steps). Please let me know how you'd like to proceed."
            }
            val cleanReply = PronunciationSanitizer.sanitizeForSpeech(finalReply)
            appendTranscript("assistant", cleanReply, mode)
            sfx.playVerifiedChime()

            if (speakReply) {
                JarvisAppStateBus.setMode(JarvisRuntimeMode.SPEAKING, "SPEAKING")
                voiceEngine.speak(cleanReply, settings.value) {
                    JarvisAppStateBus.setMode(JarvisRuntimeMode.STANDBY, "STANDBY • READY")
                    if (autoListenAfter) {
                        _effects.tryEmit(UiEffect.LaunchSpeechDictation)
                    }
                }
            } else {
                JarvisAppStateBus.setMode(JarvisRuntimeMode.STANDBY, "STANDBY • READY")
            }
        }
    }

    fun runInteractiveBriefing(kind: String) {
        _selectedTab.value = 0
        val prompt = if (kind.equals("EVENING", true)) {
            "Call get_evening_summary_data and deliver a crisp, composed British evening summary. End with one short conversational follow-up question."
        } else {
            "Call get_morning_briefing_data and deliver a crisp, composed British morning briefing including weather, calendar, alerts, and headlines. End with one short conversational follow-up question."
        }
        sendCommand(prompt, speakReply = true, autoListenAfter = true)
    }

    fun runProtocol(protocol: JarvisProtocol) {
        viewModelScope.launch {
            sfx.playActionTick()
            val report = ProtocolEngine.execute(ctx, protocol, settings.value, keyStore, homeAssistant)
            val summary = "Protocol '${report.protocolName}': " + report.steps.joinToString("; ")
            repository.logAction("activate_protocol", summary, "OK", SpecialistMode.PHONE_CONTROL.name)
            appendTranscript("system", summary, SpecialistMode.PHONE_CONTROL)
            if (report.announcement.isNotBlank()) {
                voiceEngine.speak(report.announcement, settings.value) {
                    if (report.triggerBriefing.isNotBlank()) runInteractiveBriefing(report.triggerBriefing)
                }
            } else if (report.triggerBriefing.isNotBlank()) {
                runInteractiveBriefing(report.triggerBriefing)
            }
        }
    }

    fun saveCustomProtocol(protocol: JarvisProtocol) {
        val current = ProtocolEngine.decode(settings.value.protocolsJson).toMutableList()
        current.removeAll { it.id == protocol.id }
        current.add(protocol)
        updateSettings { it.copy(protocolsJson = ProtocolEngine.encode(current)) }
    }

    fun deleteProtocol(id: String) {
        val current = ProtocolEngine.decode(settings.value.protocolsJson).filterNot { it.id == id }
        updateSettings { it.copy(protocolsJson = ProtocolEngine.encode(current)) }
    }

    fun toggleTeachMode() {
        if (teachingActive.value) {
            saveRecordedSkill("Recorded Skill ${skills.value.size + 1}", "Captured via Teach Jarvis")
        } else {
            startTeachMode()
        }
    }

    fun startTeachMode() {
        if (!JarvisAccessibilityService.isConnected.value) {
            _effects.tryEmit(UiEffect.Toast("Enable Jarvis Accessibility Service in System tab to record flows."))
            return
        }
        JarvisAccessibilityService.startRecording()
        sfx.playActionTick()
    }

    fun saveRecordedSkill(name: String, description: String) {
        val (pkg, json) = JarvisAccessibilityService.stopRecordingAndSerialize()
        viewModelScope.launch {
            repository.saveSkill(name, description, pkg, json)
            sfx.playVerifiedChime()
            _effects.tryEmit(UiEffect.Toast("Saved skill '$name'."))
        }
    }

    fun replaySkill(skill: SkillEntity) {
        sendCommand("Replay skill '${skill.name}'", speakReply = true)
    }

    fun toggleLoopPause() {
        _loopPaused.value = !_loopPaused.value
        JarvisAppStateBus.setMode(
            if (_loopPaused.value) JarvisRuntimeMode.PAUSED else JarvisRuntimeMode.EXECUTING,
            if (_loopPaused.value) "PAUSED" else "RESUMED"
        )
    }

    fun emergencyStop() {
        activeLoopJob?.cancel()
        activeLoopJob = null
        _loopPaused.value = false
        liveClient.disconnect()
        voiceEngine.stop()
        if (screenShareActive.value) {
            ctx.startService(Intent(ctx, ScreenCaptureService::class.java).setAction(ScreenCaptureService.ACTION_STOP))
        }
        pendingConfirmations.values.forEach { it.complete(false) }
        pendingConfirmations.clear()
        JarvisAppStateBus.setPendingConfirmation(null)
        JarvisAppStateBus.setMode(JarvisRuntimeMode.STANDBY, "STANDBY • READY")
        sfx.playStopTone()
    }

    fun resolveConfirmation(id: String, approved: Boolean) {
        pendingConfirmations.remove(id)?.complete(approved)
        JarvisAppStateBus.setPendingConfirmation(null)
        if (approved) sfx.playVerifiedChime() else sfx.playStopTone()
    }

    private suspend fun awaitUserConfirmation(req: ConfirmationRequest): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        pendingConfirmations[req.id] = deferred
        JarvisAppStateBus.setPendingConfirmation(req)
        JarvisAppStateBus.setMode(JarvisRuntimeMode.AWAITING_APPROVAL, "AWAITING OK")
        sfx.playAlertTone()
        return deferred.await()
    }

    fun toggleOrbService(enabled: Boolean) {
        if (enabled && !Settings.canDrawOverlays(ctx)) {
            openSettingsPanel("OVERLAY")
            return
        }
        updateSettings { it.copy(floatingOrbEnabled = enabled) }
        val intent = Intent(ctx, FloatingOrbService::class.java)
        if (enabled) ContextCompat.startForegroundService(ctx, intent)
        else ctx.stopService(intent)
    }

    fun toggleWakeWordService(enabled: Boolean) {
        updateSettings { it.copy(wakeWordEnabled = enabled) }
        val intent = Intent(ctx, JarvisVoiceService::class.java)
        if (enabled) ContextCompat.startForegroundService(ctx, intent)
        else ctx.stopService(intent)
    }

    fun openSettingsPanel(panel: String) {
        viewModelScope.launch {
            val action = when (panel.uppercase()) {
                "ACCESSIBILITY" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
                "NOTIFICATIONS" -> Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
                "OVERLAY" -> Settings.ACTION_MANAGE_OVERLAY_PERMISSION
                "WRITE_SETTINGS" -> Settings.ACTION_MANAGE_WRITE_SETTINGS
                "ASSISTANT" -> Settings.ACTION_VOICE_INPUT_SETTINGS
                else -> Settings.ACTION_SETTINGS
            }
            val intent = Intent(action).apply {
                if (action == Settings.ACTION_MANAGE_OVERLAY_PERMISSION || action == Settings.ACTION_MANAGE_WRITE_SETTINGS) {
                    data = Uri.parse("package:${ctx.packageName}")
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { ctx.startActivity(intent) }
        }
    }

    fun requestRuntimePermissions() {
        _effects.tryEmit(UiEffect.RequestRuntimePermissions)
    }

    fun triggerVoiceDictation() {
        sfx.playWakeChime()
        _effects.tryEmit(UiEffect.LaunchSpeechDictation)
    }

    // Memory / Note / Task CRUD
    fun addMemory(category: String, content: String, tags: String, confirmed: Boolean) {
        viewModelScope.launch { repository.saveMemorySmart(category, content, tags, confirmed) }
    }

    fun toggleMemoryConfirmed(mem: MemoryEntity) {
        viewModelScope.launch { repository.updateMemory(mem.copy(confirmed = !mem.confirmed)) }
    }

    fun deleteMemory(id: Long) {
        viewModelScope.launch { repository.deleteMemory(id) }
    }

    fun deleteSkill(id: Long) {
        viewModelScope.launch { repository.deleteSkill(id) }
    }

    fun deleteConversation(id: Long) {
        viewModelScope.launch { repository.deleteConversation(id) }
    }

    fun exportArchive() {
        viewModelScope.launch {
            val json = repository.exportArchiveJson()
            _effects.tryEmit(UiEffect.ShareText("J.A.R.V.I.S. Archive Export", json))
        }
    }

    fun createNote(title: String, body: String, isTask: Boolean) {
        viewModelScope.launch { repository.createNote(title, body, isTask) }
    }

    fun toggleNoteComplete(note: NoteEntity) {
        viewModelScope.launch { repository.updateNote(note.copy(completed = !note.completed)) }
    }

    fun deleteNote(id: Long) {
        viewModelScope.launch { repository.deleteNote(id) }
    }

    fun createReminder(title: String, minutes: Int) {
        viewModelScope.launch {
            actionExecutor.execute(
                com.example.ai.ToolCallRequest(
                    name = "schedule_reminder",
                    argsJson = JSONObject().put("title", title).put("minutes_from_now", minutes).toString()
                ),
                settings.value,
                SpecialistMode.SCHEDULING.name
            )
        }
    }

    fun toggleTaskComplete(id: Long, completed: Boolean) {
        viewModelScope.launch { repository.setTaskCompleted(id, completed) }
    }

    fun clearNotifications() {
        viewModelScope.launch { repository.clearNotifications() }
    }

    fun handleDeepLink(intent: Intent?) {
        intent ?: return
        val action = intent.action.orEmpty()
        if (action == Intent.ACTION_ASSIST || action == Intent.ACTION_VOICE_COMMAND) {
            triggerVoiceDictation()
            return
        }
        val uri = intent.data ?: return
        if (!uri.scheme.equals("jarvis", ignoreCase = true)) return
        when (uri.host?.lowercase()) {
            "voice" -> triggerVoiceDictation()
            "vision" -> openCameraSheet()
            "briefing" -> runInteractiveBriefing("MORNING")
            "protocol" -> {
                val name = uri.getQueryParameter("name").orEmpty()
                val match = ProtocolEngine.matchProtocol(ProtocolEngine.decode(settings.value.protocolsJson), name)
                if (match != null) runProtocol(match)
            }
            "command" -> {
                val q = uri.getQueryParameter("q").orEmpty()
                if (q.isNotBlank()) sendCommand(q, speakReply = true)
            }
        }
    }

    private fun handleExternalEvent(event: JarvisExternalEvent) {
        when (event) {
            JarvisExternalEvent.TriggerVoice -> triggerVoiceDictation()
            JarvisExternalEvent.TriggerVision -> openCameraSheet()
            JarvisExternalEvent.TriggerBriefing -> runInteractiveBriefing("MORNING")
            is JarvisExternalEvent.RunProtocol -> {
                val match = ProtocolEngine.matchProtocol(ProtocolEngine.decode(settings.value.protocolsJson), event.name)
                if (match != null) runProtocol(match)
            }
            is JarvisExternalEvent.RunCommand -> sendCommand(event.query)
            JarvisExternalEvent.TogglePause -> toggleLoopPause()
            JarvisExternalEvent.EmergencyStop -> emergencyStop()
            is JarvisExternalEvent.ResolveConfirmation -> resolveConfirmation(event.id, event.approved)
            JarvisExternalEvent.StopScreenCapture -> toggleScreenShare()
            is JarvisExternalEvent.WakeWordDetected -> {
                sfx.playWakeChime()
                val afterWake = event.phrase.substringAfter("jarvis", "").trim()
                if (afterWake.length > 3) sendCommand(afterWake) else triggerVoiceDictation()
            }
        }
    }

    private suspend fun maybeRunProactiveGreeting() {
        val s = settings.value
        if (!s.onboardingComplete || s.proactivityLevel == com.example.core.ProactivityLevel.MINIMAL) return
        val snap = _contextSnapshot.value ?: return
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when {
            snap.batteryPercent in 1..14 && !snap.isCharging -> {
                appendTranscript("assistant", "A modest observation, Sir: battery reserves are down to ${snap.batteryPercent}%. A charger may be prudent.", SpecialistMode.SYSTEM_DIAGNOSTICS)
            }
            hour in 0..4 && snap.isCharging -> {
                appendTranscript("assistant", "Burning the midnight oil, Sir? Your device is charging steadily should you wish to rest.", SpecialistMode.REASONING)
            }
            snap.bluetoothDevices.isNotEmpty() -> {
                appendTranscript("assistant", "Audio linked via ${snap.bluetoothDevices.first()}. Standing by.", SpecialistMode.SYSTEM_DIAGNOSTICS)
            }
        }
    }

    private suspend fun appendTranscript(role: String, content: String, mode: SpecialistMode) {
        val msg = ChatMessageUi(
            id = System.nanoTime(),
            role = role,
            content = content,
            specialistMode = mode
        )
        _messages.value = (_messages.value + msg).takeLast(120)
        val convId = activeConversationId ?: repository.startConversation(
            content.take(48).ifBlank { "Jarvis Session" },
            mode.name
        ).also { activeConversationId = it }
        repository.addMessage(convId, role, content, mode.name)
    }

    private fun pushStep(index: Int, phase: String, detail: String, status: String) {
        _agentSteps.value = (_agentSteps.value + AgentStep(index, phase, detail, status)).takeLast(16)
    }

    override fun onCleared() {
        liveClient.disconnect()
        voiceEngine.shutdown()
        super.onCleared()
    }
}
