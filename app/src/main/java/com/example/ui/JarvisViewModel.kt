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
    data object PickPhoto : UiEffect
    data object PickDocument : UiEffect
    data class RequestExportBackup(val passphrase: String) : UiEffect
    data class RequestImportBackup(val passphrase: String) : UiEffect
    data class RequestBiometricConfirm(val requestId: String, val title: String, val subtitle: String) : UiEffect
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
    private val backupAi = com.example.ai.BackupAiClient()
    private val homeAssistant = HomeAssistantClient()
    private val ducking = AudioDuckingController(ctx)
    private val sfx = JarvisSoundEffects(ctx)
    private val memoRecorder = com.example.media.VoiceMemoRecorder(ctx)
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
    val habits: StateFlow<List<com.example.data.HabitEntity>> = repository.habits
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val expenses: StateFlow<List<com.example.data.ExpenseEntity>> = repository.expenses
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val voiceMemos: StateFlow<List<com.example.data.VoiceMemoEntity>> = repository.voiceMemos
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val placeTriggers: StateFlow<List<com.example.data.PlaceTriggerEntity>> = repository.placeTriggers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _pendingAttachment = MutableStateFlow<com.example.media.PreparedAttachment?>(null)
    val pendingAttachment: StateFlow<com.example.media.PreparedAttachment?> = _pendingAttachment.asStateFlow()

    private val _isRecordingMemo = MutableStateFlow(false)
    val isRecordingMemo: StateFlow<Boolean> = _isRecordingMemo.asStateFlow()

    private val _backupStatus = MutableStateFlow("")
    val backupStatus: StateFlow<String> = _backupStatus.asStateFlow()

    val teachingActive: StateFlow<Boolean> = JarvisAccessibilityService.isRecording
    val recordedStepCount: StateFlow<Int> = JarvisAccessibilityService.recordedStepCount
    val screenShareActive: StateFlow<Boolean> = JarvisAppStateBus.screenCaptureActive
    val activeVoiceLabel: StateFlow<String> = voiceEngine.activeVoiceLabel

    private val _selectedTab = MutableStateFlow(0)
    val selectedTab: StateFlow<Int> = _selectedTab.asStateFlow()

    private val _showCameraSheet = MutableStateFlow(false)
    val showCameraSheet: StateFlow<Boolean> = _showCameraSheet.asStateFlow()

    private val _showDeskHud = MutableStateFlow(false)
    val showDeskHud: StateFlow<Boolean> = _showDeskHud.asStateFlow()

    private val _showDrivingHud = MutableStateFlow(false)
    val showDrivingHud: StateFlow<Boolean> = _showDrivingHud.asStateFlow()

    val visionCallouts: StateFlow<List<com.example.ai.VisionCallout>> = JarvisAppStateBus.visionCallouts

    private val _discoveredModels = MutableStateFlow<List<DiscoveredModel>>(emptyList())
    val discoveredModels: StateFlow<List<DiscoveredModel>> = _discoveredModels.asStateFlow()

    private val _discoveryStatus = MutableStateFlow("")
    val discoveryStatus: StateFlow<String> = _discoveryStatus.asStateFlow()

    private val _diagnostics = MutableStateFlow<DiagnosticsResult?>(null)
    val diagnostics: StateFlow<DiagnosticsResult?> = _diagnostics.asStateFlow()

    private val _probeResults = MutableStateFlow<List<DiagnosticsResult>>(emptyList())
    val probeResults: StateFlow<List<DiagnosticsResult>> = _probeResults.asStateFlow()

    private val _isProbingModels = MutableStateFlow(false)
    val isProbingModels: StateFlow<Boolean> = _isProbingModels.asStateFlow()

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
    private var lastFailedCommand: String? = null
    private val pendingConfirmations = mutableMapOf<String, CompletableDeferred<Boolean>>()

    private fun currentTextFallbacks(primaryId: String): List<String> {
        val discovered = ModelDiscoveryService.buildTextFallbackOrder(
            models = _discoveredModels.value,
            primaryId = primaryId,
            maxCandidates = 8
        )
        val cached = settings.value.cachedTextModelsCsv
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return (discovered + cached)
            .distinct()
            .filter { it != primaryId }
            .take(7)
    }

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
                com.example.system.BriefingScheduler.applySchedule(ctx, s)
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
        JarvisAppStateBus.clearVisionCallouts()
        if (!screenShareActive.value && liveState.value == LiveConnectionState.CONNECTED) {
            liveClient.disconnect()
        }
        JarvisAppStateBus.setMode(JarvisRuntimeMode.STANDBY, "STANDBY • READY")
    }

    fun openDeskHud() {
        _showDeskHud.value = true
        _showDrivingHud.value = false
        refreshContext()
    }

    fun closeDeskHud() {
        _showDeskHud.value = false
    }

    fun openDrivingHud() {
        _showDrivingHud.value = true
        _showDeskHud.value = false
        refreshContext()
    }

    fun closeDrivingHud() {
        _showDrivingHud.value = false
    }

    fun clearVisionCallouts() {
        JarvisAppStateBus.clearVisionCallouts()
    }

    fun readRecentAlertsAloud() {
        viewModelScope.launch {
            val recent = repository.getRecentNotifications(5)
            val text = if (recent.isEmpty()) {
                "No recent notifications at the moment, Sir."
            } else {
                "Here are your latest alerts. " + recent.joinToString(". ") { "${it.appLabel}: ${it.title}. ${it.text.take(80)}" }
            }
            voiceEngine.speak(text, settings.value)
        }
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

    fun saveBackupAiConfig(baseUrl: String, modelId: String, apiKey: String) {
        if (apiKey.isNotBlank()) keyStore.putSecret(SecureKeyStore.SLOT_BACKUP_AI_KEY, apiKey)
        _keyMaskTick.value++
        updateSettings {
            it.copy(
                backupAiBaseUrl = baseUrl.trim().trimEnd('/').ifBlank { JarvisSettings.DEFAULT_BACKUP_AI_BASE_URL },
                backupAiModelId = modelId.trim()
            )
        }
        _effects.tryEmit(UiEffect.Toast("Backup AI failover settings saved."))
    }

    fun clearBackupAiKey() {
        keyStore.putSecret(SecureKeyStore.SLOT_BACKUP_AI_KEY, "")
        _keyMaskTick.value++
        _effects.tryEmit(UiEffect.Toast("Backup AI key cleared."))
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
            val cachedOrder = ModelDiscoveryService.buildTextFallbackOrder(
                resp.models,
                textRec?.id.orEmpty(),
                maxCandidates = 12
            ).joinToString(",")
            val current = settingsStore.settingsFlow.first()
            settingsStore.update { s ->
                s.copy(
                    preferredTextModelId = s.preferredTextModelId.takeIf { id -> resp.models.any { it.id == id && it.supportsGenerateContent } }
                        ?: textRec?.id.orEmpty(),
                    preferredLiveModelId = s.preferredLiveModelId.takeIf { id -> resp.models.any { it.id == id && it.supportsLive } }
                        ?: liveRec?.id.orEmpty(),
                    cachedTextModelsCsv = cachedOrder
                )
            }
            val liveCount = resp.models.count { it.supportsLive }
            _discoveryStatus.value = "Discovered ${resp.models.size} models ($liveCount LIVE) in ${resp.latencyMs}ms (HTTP ${resp.httpCode})."
            if (current.preferredTextModelId.isBlank() && textRec != null) sfx.playVerifiedChime()
        }
    }

    fun findWorkingGeminiModel() {
        viewModelScope.launch {
            val key = keyStore.getSecret(SecureKeyStore.SLOT_GEMINI_API_KEY)
            if (key.isBlank()) {
                _discoveryStatus.value = "Save a Gemini API key first."
                return@launch
            }
            val primary = settings.value.preferredTextModelId
            val candidates = (listOf(primary) + currentTextFallbacks(primary))
                .filter { it.isNotBlank() }
                .distinct()
                .take(8)
            if (candidates.isEmpty()) {
                _discoveryStatus.value = "Run DISCOVER MODELS first."
                return@launch
            }
            _isProbingModels.value = true
            _probeResults.value = emptyList()
            _discoveryStatus.value = "Probing ${candidates.size} models..."
            val results = mutableListOf<DiagnosticsResult>()
            var winner: DiagnosticsResult? = null
            for (model in candidates) {
                val res = geminiRest.pingModel(key, model)
                results.add(res)
                _probeResults.value = results.toList()
                if (res.success && winner == null) {
                    winner = res
                    updateSettings { it.copy(preferredTextModelId = model) }
                    _diagnostics.value = res
                    _discoveryStatus.value = "Selected healthy model: $model (HTTP ${res.httpCode}, ${res.latencyMs}ms)."
                    sfx.playVerifiedChime()
                    break
                }
            }
            if (winner == null) {
                _discoveryStatus.value = "All ${results.size} probed Gemini models are currently unavailable/throttled (check statuses below)."
                sfx.playAlertTone()
            }
            _isProbingModels.value = false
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
            val res = geminiRest.analyzeImageSnapshot(
                apiKey = key,
                modelId = model,
                systemInstruction = sysPrompt,
                prompt = prompt,
                jpegBase64 = jpegBase64,
                fallbackModelIds = currentTextFallbacks(model)
            )
            val text = if (res.error == null) PronunciationSanitizer.sanitizeForSpeech(res.text) else "Vision error: ${res.error}"
            _latestVisionReply.value = text
            appendTranscript("user", "[Snapshot] $prompt", SpecialistMode.VISUAL_UNDERSTANDING)
            appendTranscript("assistant", text, SpecialistMode.VISUAL_UNDERSTANDING)
            if (res.error == null) voiceEngine.speak(text, settings.value)
        }
    }

    fun requestPickPhoto() {
        _effects.tryEmit(UiEffect.PickPhoto)
    }

    fun requestPickDocument() {
        _effects.tryEmit(UiEffect.PickDocument)
    }

    fun attachUri(uri: Uri) {
        viewModelScope.launch {
            com.example.media.AttachmentProcessor.prepare(ctx, uri).fold(
                onSuccess = {
                    _pendingAttachment.value = it
                    _effects.tryEmit(UiEffect.Toast("Attached '${it.displayName}'"))
                },
                onFailure = {
                    _effects.tryEmit(UiEffect.Toast("Attachment error: ${it.message}"))
                }
            )
        }
    }

    fun clearAttachment() {
        _pendingAttachment.value = null
    }

    /**
     * Autonomous Observation Loop:
     * 1. Handles multimodal photo/PDF/document attachments directly
     * 2. Runs zero-latency offline commands locally (works without network or API key)
     * 3. Streams Gemini replies word-by-word when streaming is enabled
     */
    fun sendCommand(userText: String, speakReply: Boolean = true, autoListenAfter: Boolean = false) {
        val rawTrimmed = userText.trim()
        val attachment = _pendingAttachment.value
        if (rawTrimmed.isEmpty() && attachment == null) return
        val retryRequested = attachment == null &&
            rawTrimmed.lowercase(java.util.Locale.ROOT) in setOf("try again", "retry", "again") &&
            !lastFailedCommand.isNullOrBlank()
        val trimmed = if (retryRequested) lastFailedCommand!!.also { lastFailedCommand = null } else rawTrimmed
        val effectiveText = trimmed.ifBlank { "Summarize and extract key facts/action items from this attachment." }
        val key = keyStore.getSecret(SecureKeyStore.SLOT_GEMINI_API_KEY)
        val modelId = settings.value.preferredTextModelId
        val mode = SpecialistRouter.classify(effectiveText, _showCameraSheet.value)
        _activeSpecialist.value = mode

        // 1. Multimodal attachment analysis (zero-permission photo/PDF/doc)
        if (attachment != null) {
            _pendingAttachment.value = null
            if (key.isBlank() || modelId.isBlank()) {
                viewModelScope.launch {
                    appendTranscript("system", "Configure Gemini key & discover a model in System tab to analyze attachments.", mode)
                }
                return
            }
            activeLoopJob?.cancel()
            activeLoopJob = viewModelScope.launch {
                sfx.playActionTick()
                appendTranscript("user", "[${attachment.displayName}] $effectiveText", SpecialistMode.VISUAL_UNDERSTANDING)
                JarvisAppStateBus.setMode(JarvisRuntimeMode.THINKING, "ANALYSING DOC")
                val sysPrompt = JarvisPromptBuilder.buildSystemPrompt(settings.value, SpecialistMode.VISUAL_UNDERSTANDING)
                val res = geminiRest.analyzeMultimodalParts(
                    apiKey = key,
                    modelId = modelId,
                    systemInstruction = sysPrompt,
                    prompt = effectiveText,
                    inlineParts = attachment.inlineParts,
                    extraTextContext = attachment.textContent,
                    fallbackModelIds = currentTextFallbacks(modelId)
                )
                val reply = if (res.error == null) {
                    PronunciationSanitizer.sanitizeForSpeech(res.text.ifBlank { "Done, Sir." })
                } else {
                    "Attachment error: ${res.error}"
                }
                appendTranscript("assistant", reply, SpecialistMode.VISUAL_UNDERSTANDING)
                if (res.error == null) {
                    sfx.playVerifiedChime()
                    if (speakReply) voiceEngine.speak(reply.take(360), settings.value)
                } else sfx.playAlertTone()
                JarvisAppStateBus.setMode(JarvisRuntimeMode.STANDBY, "STANDBY • READY")
            }
            return
        }

        // 2. Zero-latency Offline Command Engine
        val offlinePlan = com.example.automation.OfflineCommandEngine.tryMatch(effectiveText)
        if (offlinePlan != null) {
            if (offlinePlan.directReply != null) {
                viewModelScope.launch {
                    appendTranscript("user", effectiveText, mode)
                    val clean = PronunciationSanitizer.sanitizeForSpeech(offlinePlan.directReply)
                    appendTranscript("assistant", clean, mode)
                    sfx.playVerifiedChime()
                    if (speakReply) voiceEngine.speak(clean, settings.value)
                }
                return
            }
            if (offlinePlan.protocolQuery != null) {
                val protocols = ProtocolEngine.decode(settings.value.protocolsJson)
                val matched = ProtocolEngine.matchProtocol(protocols, offlinePlan.protocolQuery)
                if (matched != null) {
                    runProtocol(matched)
                    return
                }
            }
            if (offlinePlan.toolCall != null) {
                viewModelScope.launch {
                    appendTranscript("user", effectiveText, mode)
                    val execRes = actionExecutor.execute(offlinePlan.toolCall, settings.value, mode.name)
                    val msg = PronunciationSanitizer.sanitizeForSpeech(execRes.humanSummary.ifBlank { execRes.outputJson })
                    appendTranscript("assistant", msg, mode)
                    if (execRes.status == "OK" || execRes.status == "CONFIRMED") {
                        sfx.playVerifiedChime()
                        if (speakReply) voiceEngine.speak(msg, settings.value)
                    } else sfx.playAlertTone()
                }
                return
            }
        }

        // Fallback if API key is missing
        if (key.isBlank() || modelId.isBlank()) {
            val protocols = ProtocolEngine.decode(settings.value.protocolsJson)
            val matched = ProtocolEngine.matchProtocol(protocols, effectiveText)
            if (matched != null) {
                runProtocol(matched)
                return
            }
            viewModelScope.launch {
                appendTranscript("system", "Offline mode active. Basic commands work now; add a Gemini API key in System for full AI.", mode)
            }
            return
        }

        if (liveState.value == LiveConnectionState.CONNECTED) {
            viewModelScope.launch { appendTranscript("user", effectiveText, mode) }
            liveClient.sendTextPrompt(effectiveText)
            return
        }

        activeLoopJob?.cancel()
        _loopPaused.value = false
        _agentSteps.value = emptyList()

        activeLoopJob = viewModelScope.launch {
            sfx.playActionTick()
            appendTranscript("user", effectiveText, mode)
            JarvisAppStateBus.setMode(JarvisRuntimeMode.THINKING, "THINKING • ${mode.label.uppercase()}")
            pushStep(1, "PLAN", "Routing to ${mode.label} specialist", "RUNNING")

            val ctxSnap = contextProvider.captureFullSnapshot(settings.value.fallbackWeatherCity)
            _contextSnapshot.value = ctxSnap
            val mems = repository.searchMemories(effectiveText, 6).joinToString("\n") {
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
                put("parts", JSONArray().put(JSONObject().put("text", effectiveText)))
            })

            val maxSteps = settings.value.maxAutonomousSteps.coerceIn(1, 20)
            var finalReply = ""
            var streamingBubbleId: Long? = null

            for (stepIdx in 1..maxSteps) {
                while (_loopPaused.value) {
                    JarvisAppStateBus.setMode(JarvisRuntimeMode.PAUSED, "PAUSED")
                    delay(200)
                }
                JarvisAppStateBus.setMode(JarvisRuntimeMode.EXECUTING, "STEP $stepIdx/$maxSteps")

                val fallbacks = currentTextFallbacks(modelId)
                var turn = if (settings.value.streamingEnabled) {
                    geminiRest.streamGenerateTurn(
                        apiKey = key,
                        modelId = modelId,
                        systemInstruction = systemPrompt,
                        contents = conversationHistoryJson,
                        includeTools = true,
                        fallbackModelIds = fallbacks,
                        toolMode = mode,
                        onModelFallback = { candidate, reason ->
                            pushStep(stepIdx, "ADAPT", "$candidate: $reason", "WARN")
                        }
                    ) { partial ->
                        val cleaned = PronunciationSanitizer.sanitizeForSpeech(partial)
                        if (cleaned.isNotBlank()) {
                            val id = streamingBubbleId ?: System.nanoTime().also { streamingBubbleId = it }
                            val updatedMsg = ChatMessageUi(id = id, role = "assistant", content = cleaned, specialistMode = mode)
                            val cur = _messages.value
                            val idx = cur.indexOfFirst { it.id == id }
                            _messages.value = if (idx >= 0) cur.toMutableList().apply { set(idx, updatedMsg) } else (cur + updatedMsg).takeLast(120)
                        }
                    }
                } else {
                    geminiRest.generateTurn(
                        apiKey = key,
                        modelId = modelId,
                        systemInstruction = systemPrompt,
                        contents = conversationHistoryJson,
                        includeTools = true,
                        fallbackModelIds = fallbacks,
                        toolMode = mode
                    )
                }

                // Optional OpenAI-compatible Backup AI failover when all Gemini models return transient 429/503 outages
                if (turn.error != null && GeminiRestClient.isTransientError(turn.httpCode, turn.error)) {
                    val backupKey = keyStore.getSecret(SecureKeyStore.SLOT_BACKUP_AI_KEY)
                    val backupModel = settings.value.backupAiModelId
                    val backupUrl = settings.value.backupAiBaseUrl
                    if (backupKey.isNotBlank() && backupModel.isNotBlank()) {
                        pushStep(stepIdx, "ADAPT", "Gemini overloaded — failing over to backup ($backupModel)", "WARN")
                        val backupTurn = backupAi.chatCompletion(
                            baseUrl = backupUrl,
                            apiKey = backupKey,
                            modelId = backupModel,
                            systemInstruction = systemPrompt,
                            geminiContents = conversationHistoryJson
                        )
                        if (backupTurn.error == null) {
                            turn = backupTurn
                        } else {
                            pushStep(stepIdx, "ADAPT", "Backup failed: ${backupTurn.error}", "ERROR")
                        }
                    }
                }

                if (turn.error != null) {
                    lastFailedCommand = effectiveText
                    pushStep(stepIdx, "ADAPT", "Error: ${turn.error}", "ERROR")
                    sfx.playAlertTone()
                    val isBriefingReq = effectiveText.contains("get_morning_briefing_data") || effectiveText.contains("get_evening_summary_data")
                    finalReply = if (isBriefingReq && GeminiRestClient.isTransientError(turn.httpCode, turn.error)) {
                        buildLocalBriefingFallback(
                            kind = if (effectiveText.contains("get_evening_summary_data")) "EVENING" else "MORNING",
                            ctxSnap = ctxSnap
                        )
                    } else {
                        "I encountered an error reaching the Gemini core: ${turn.error}"
                    }
                    JarvisAppStateBus.setMode(
                        if (isBriefingReq && GeminiRestClient.isTransientError(turn.httpCode, turn.error)) JarvisRuntimeMode.STANDBY else JarvisRuntimeMode.ERROR,
                        if (isBriefingReq && GeminiRestClient.isTransientError(turn.httpCode, turn.error)) "LOCAL BRIEF" else "ERROR"
                    )
                    break
                }
                lastFailedCommand = null
                if (turn.usedModelId.isNotBlank() && turn.usedModelId != modelId) {
                    pushStep(stepIdx, "ADAPT", "Answered by backup model ${turn.usedModelId}", "OK")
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
            // Replace ephemeral streaming bubble with persisted message cleanly
            val bubbleId = streamingBubbleId
            if (bubbleId != null) {
                _messages.value = _messages.value.filterNot { it.id == bubbleId }
            }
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

    private suspend fun buildLocalBriefingFallback(kind: String, ctxSnap: DeviceContextSnapshot): String {
        val label = if (kind.equals("EVENING", true)) "evening summary" else "morning briefing"
        val sb = StringBuilder()
        sb.append("Gemini servers are temporarily overloaded right now, Sir, so here is your live local $label.\n")
        if (ctxSnap.batteryPercent >= 0) {
            sb.append("• Battery: ${ctxSnap.batteryPercent}%${if (ctxSnap.isCharging) " (charging)" else ""} • ${ctxSnap.networkSummary}.\n")
        }
        ctxSnap.weather?.let { w ->
            sb.append("• Weather (${w.locationName}): ${"%.1f".format(java.util.Locale.US, w.temperatureC)}°C, ${w.condition}, wind ${"%.0f".format(java.util.Locale.US, w.windKmh)} km/h.\n")
        }
        val evs = ctxSnap.upcomingEvents.take(4)
        if (evs.isNotEmpty()) {
            val fmt = java.text.SimpleDateFormat("EEE HH:mm", java.util.Locale.getDefault())
            sb.append("• Calendar: ${evs.joinToString("; ") { "${fmt.format(java.util.Date(it.startMs))} ${it.title}" }}.\n")
        } else {
            sb.append("• Calendar: No upcoming events found.\n")
        }
        val openTasks = repository.tasks.first().filter { !it.completed }.take(4)
        if (openTasks.isNotEmpty()) {
            sb.append("• Reminders: ${openTasks.joinToString("; ") { it.title }}.\n")
        }
        val alerts = repository.getRecentNotifications(3)
        if (alerts.isNotEmpty()) {
            sb.append("• Alerts: ${alerts.joinToString("; ") { "${it.appLabel} (${it.title})" }}.")
        } else {
            sb.append("• Alerts: Inbox clear.")
        }
        return sb.toString().trim()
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

    fun runQuickTool(toolName: String, argsJson: String = "{}") {
        viewModelScope.launch {
            sfx.playActionTick()
            val mode = SpecialistRouter.classify(toolName.replace("_", " "))
            val res = actionExecutor.execute(
                com.example.ai.ToolCallRequest(name = toolName, argsJson = argsJson),
                settings.value,
                mode.name
            )
            val displayText = when {
                res.status == "OK" && toolName == "get_weather_forecast" -> formatForecastOutput(res.outputJson, res.humanSummary)
                res.status == "OK" && toolName == "read_clipboard" -> {
                    val obj = runCatching { JSONObject(res.outputJson) }.getOrNull()
                    obj?.optString("text")?.takeIf { it.isNotBlank() }?.let { "Clipboard: $it" } ?: res.humanSummary
                }
                res.status == "OK" -> res.humanSummary.ifBlank { res.outputJson }
                else -> runCatching { JSONObject(res.outputJson).optString("error") }.getOrNull()
                    ?.takeIf { it.isNotBlank() } ?: res.humanSummary
            }
            val clean = PronunciationSanitizer.sanitizeForSpeech(displayText)
            appendTranscript("system", clean, mode)
            _effects.tryEmit(UiEffect.Toast(res.humanSummary.ifBlank { clean.take(80) }))
            if (res.status == "OK") {
                sfx.playVerifiedChime()
                voiceEngine.speak(clean.take(260), settings.value)
            } else {
                sfx.playAlertTone()
            }
            refreshContext()
        }
    }

    private fun formatForecastOutput(outputJson: String, fallback: String): String {
        val obj = runCatching { JSONObject(outputJson) }.getOrNull() ?: return fallback
        val city = obj.optString("city", "Weather")
        val arr = obj.optJSONArray("forecast") ?: return fallback
        val lines = buildList {
            for (i in 0 until minOf(arr.length(), 4)) {
                val d = arr.optJSONObject(i) ?: continue
                add("${d.optString("date")}: ${d.optDouble("lowC").toInt()}°–${d.optDouble("highC").toInt()}°C (${d.optInt("rainPct")}% rain)")
            }
        }
        return if (lines.isEmpty()) fallback else "$city forecast — " + lines.joinToString(" • ")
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
        val req = JarvisAppStateBus.pendingConfirmation.value
        val needsBiometric = approved &&
            settings.value.requireBiometricForSensitive &&
            req != null &&
            req.id == id &&
            req.toolName in setOf("initiate_call", "home_assistant_control", "manage_note", "reply_to_notification")
        if (needsBiometric) {
            _effects.tryEmit(UiEffect.RequestBiometricConfirm(id, req.title, "Verify identity to proceed"))
            return
        }
        completeConfirmation(id, approved)
    }

    fun completeConfirmation(id: String, approved: Boolean) {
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

    fun openConversation(conv: ConversationEntity) {
        viewModelScope.launch {
            val msgs = repository.getMessages(conv.id)
            activeConversationId = conv.id
            val newJson = JSONArray()
            val uiMsgs = msgs.map { m ->
                if (m.role == "user" || m.role == "assistant") {
                    newJson.put(JSONObject().apply {
                        put("role", if (m.role == "assistant") "model" else "user")
                        put("parts", JSONArray().put(JSONObject().put("text", m.content)))
                    })
                }
                ChatMessageUi(
                    id = m.id,
                    role = m.role,
                    content = m.content,
                    specialistMode = runCatching { SpecialistMode.valueOf(m.specialistMode) }
                        .getOrDefault(SpecialistMode.REASONING),
                    timestamp = m.timestamp
                )
            }
            conversationHistoryJson = newJson
            _messages.value = uiMsgs
            _selectedTab.value = 0
            _effects.tryEmit(UiEffect.Toast("Resumed '${conv.title}'."))
        }
    }

    fun consolidateConversationMemories(conv: ConversationEntity) {
        viewModelScope.launch {
            val key = keyStore.getSecret(SecureKeyStore.SLOT_GEMINI_API_KEY)
            val model = settings.value.preferredTextModelId
            if (key.isBlank() || model.isBlank()) {
                _effects.tryEmit(UiEffect.Toast("Configure Gemini key & model in System tab first."))
                return@launch
            }
            val msgs = repository.getMessages(conv.id)
            if (msgs.isEmpty()) {
                _effects.tryEmit(UiEffect.Toast("Conversation has no messages to distill."))
                return@launch
            }
            val transcript = msgs.joinToString("\n") { "${it.role.uppercase()}: ${it.content}" }
            val prompt = com.example.ai.MemoryConsolidator.buildConsolidationPrompt(transcript)
            val payload = JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", prompt)))
            })
            val res = geminiRest.generateTurn(key, model, "You extract concise personal memories as JSON.", payload, includeTools = false)
            if (res.error != null) {
                _effects.tryEmit(UiEffect.Toast("Consolidation failed: ${res.error}"))
                return@launch
            }
            val extracted = com.example.ai.MemoryConsolidator.parseExtractedMemories(res.text)
            var saved = 0
            extracted.forEach { em ->
                repository.saveMemorySmart(em.category, em.content, em.tags, confirmed = false, confidence = 0.72f)
                saved++
            }
            sfx.playVerifiedChime()
            _effects.tryEmit(UiEffect.Toast("Distilled $saved inferred memories from '${conv.title}'."))
        }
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

    fun createReminder(title: String, minutes: Int, repeatRule: String = "NONE") {
        viewModelScope.launch {
            actionExecutor.execute(
                com.example.ai.ToolCallRequest(
                    name = "schedule_reminder",
                    argsJson = JSONObject()
                        .put("title", title)
                        .put("minutes_from_now", minutes)
                        .put("repeat_rule", repeatRule)
                        .toString()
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

    // Voice Memos
    fun toggleVoiceMemoRecording(title: String = "Voice Memo") {
        if (_isRecordingMemo.value) {
            val recorded = memoRecorder.stop()
            _isRecordingMemo.value = false
            if (recorded != null) {
                viewModelScope.launch {
                    val memoId = repository.createVoiceMemo(title, recorded.file.absolutePath, recorded.durationSec)
                    sfx.playVerifiedChime()
                    _effects.tryEmit(UiEffect.Toast("Saved ${recorded.durationSec}s memo. Transcribing..."))
                    val saved = repository.getVoiceMemos(10).firstOrNull { it.id == memoId }
                    if (saved != null) transcribeVoiceMemo(saved)
                }
            }
        } else {
            val hasMic = ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.RECORD_AUDIO) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!hasMic) {
                requestRuntimePermissions()
                return
            }
            memoRecorder.start().fold(
                onSuccess = {
                    _isRecordingMemo.value = true
                    sfx.playWakeChime()
                    _effects.tryEmit(UiEffect.Toast("Recording voice memo..."))
                },
                onFailure = {
                    _effects.tryEmit(UiEffect.Toast("Recorder error: ${it.message}"))
                }
            )
        }
    }

    fun transcribeVoiceMemo(memo: com.example.data.VoiceMemoEntity) {
        viewModelScope.launch {
            val key = keyStore.getSecret(SecureKeyStore.SLOT_GEMINI_API_KEY)
            val model = settings.value.preferredTextModelId
            if (key.isBlank() || model.isBlank()) {
                _effects.tryEmit(UiEffect.Toast("Configure Gemini key to transcribe memos."))
                return@launch
            }
            val b64 = com.example.media.VoiceMemoRecorder.readFileBase64(memo.filePath)
            if (b64 == null) {
                _effects.tryEmit(UiEffect.Toast("Audio file unavailable or too large."))
                return@launch
            }
            val res = geminiRest.transcribeAudioMemo(key, model, b64)
            if (res.error != null) {
                _effects.tryEmit(UiEffect.Toast("Transcription error: ${res.error}"))
                return@launch
            }
            val cleaned = res.text.replace(Regex("```json|```"), "").trim()
            val obj = runCatching { JSONObject(cleaned) }.getOrNull()
            val transcript = obj?.optString("transcript").orEmpty().ifBlank { cleaned }
            val summary = obj?.optString("summary").orEmpty()
            val actions = obj?.optJSONArray("actionItems")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }.joinToString("\n")
            }.orEmpty()
            repository.updateVoiceMemo(memo.copy(transcript = transcript, summary = summary, actionItems = actions))
            sfx.playVerifiedChime()
            _effects.tryEmit(UiEffect.Toast("Memo transcribed."))
        }
    }

    fun addMemoTasksToNotes(memo: com.example.data.VoiceMemoEntity) {
        viewModelScope.launch {
            val lines = memo.actionItems.lines().map { it.trim() }.filter { it.isNotEmpty() }
            lines.forEach { repository.createNote(it, "From voice memo: ${memo.title}", isTask = true) }
            _effects.tryEmit(UiEffect.Toast("Added ${lines.size} task(s) to Notes."))
        }
    }

    fun deleteVoiceMemo(id: Long) {
        viewModelScope.launch {
            repository.getVoiceMemos(100).firstOrNull { it.id == id }?.let {
                runCatching { java.io.File(it.filePath).delete() }
            }
            repository.deleteVoiceMemo(id)
        }
    }

    // Habits
    fun createHabit(name: String, targetPerDay: Int) {
        viewModelScope.launch { repository.createHabit(name, targetPerDay) }
    }

    fun checkInHabit(habit: com.example.data.HabitEntity) {
        viewModelScope.launch {
            val updated = repository.logHabitCheckIn(habit)
            sfx.playVerifiedChime()
            _effects.tryEmit(UiEffect.Toast("${updated.name}: ${updated.doneToday}/${updated.targetPerDay} (${updated.streak}d streak)"))
        }
    }

    fun deleteHabit(id: Long) {
        viewModelScope.launch { repository.deleteHabit(id) }
    }

    // Expenses
    fun logExpenseQuick(title: String, amount: Double, currency: String, category: String) {
        viewModelScope.launch {
            repository.logExpense(title, amount, currency, category)
            sfx.playActionTick()
        }
    }

    fun deleteExpense(id: Long) {
        viewModelScope.launch { repository.deleteExpense(id) }
    }

    // Place / Wi-Fi Triggers
    fun createPlaceTrigger(name: String, type: String, wifiSsid: String, actionMessage: String, protocolName: String) {
        viewModelScope.launch {
            actionExecutor.execute(
                com.example.ai.ToolCallRequest(
                    name = "add_place_trigger",
                    argsJson = JSONObject()
                        .put("name", name)
                        .put("trigger_type", type)
                        .put("wifi_ssid", wifiSsid)
                        .put("action_message", actionMessage)
                        .put("protocol_name", protocolName)
                        .toString()
                ),
                settings.value,
                SpecialistMode.PHONE_CONTROL.name
            )
        }
    }

    fun togglePlaceTrigger(trigger: com.example.data.PlaceTriggerEntity) {
        viewModelScope.launch { repository.updatePlaceTrigger(trigger.copy(enabled = !trigger.enabled)) }
    }

    fun deletePlaceTrigger(id: Long) {
        viewModelScope.launch { repository.deletePlaceTrigger(id) }
    }

    fun runSmartTriggersNow() {
        viewModelScope.launch {
            com.example.system.SmartTriggerRunner.checkPlaceAndCalendarTriggers(ctx, settings.value)
            _effects.tryEmit(UiEffect.Toast("Checked Wi-Fi, place & calendar DND triggers."))
        }
    }

    // Encrypted Backup & Restore
    fun requestExportEncryptedBackup(passphrase: String) {
        if (passphrase.length < 6) {
            _backupStatus.value = "Passphrase must be at least 6 characters."
            return
        }
        _effects.tryEmit(UiEffect.RequestExportBackup(passphrase))
    }

    fun requestImportEncryptedBackup(passphrase: String) {
        if (passphrase.isEmpty()) {
            _backupStatus.value = "Enter your backup passphrase first."
            return
        }
        _effects.tryEmit(UiEffect.RequestImportBackup(passphrase))
    }

    fun exportEncryptedBackupToUri(uri: Uri, passphrase: String) {
        viewModelScope.launch {
            runCatching {
                val archive = repository.exportArchiveJson()
                val wrapped = JSONObject(archive).put("protocolsJson", settings.value.protocolsJson).toString()
                val encrypted = com.example.core.EncryptedBackupManager.encrypt(wrapped, passphrase)
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(encrypted.toByteArray(Charsets.UTF_8)) }
                    ?: error("Unable to open destination file.")
            }.fold(
                onSuccess = {
                    _backupStatus.value = "Encrypted AES-256-GCM backup exported."
                    sfx.playVerifiedChime()
                },
                onFailure = {
                    _backupStatus.value = "Export failed: ${it.message}"
                    sfx.playAlertTone()
                }
            )
        }
    }

    fun importEncryptedBackupFromUri(uri: Uri, passphrase: String) {
        viewModelScope.launch {
            runCatching {
                val raw = ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Unable to read backup file.")
                val plain = com.example.core.EncryptedBackupManager.decrypt(raw, passphrase).getOrThrow()
                val count = repository.importArchiveJson(plain)
                val protoJson = JSONObject(plain).optString("protocolsJson")
                if (protoJson.isNotBlank()) updateSettings { it.copy(protocolsJson = protoJson) }
                count
            }.fold(
                onSuccess = { count ->
                    _backupStatus.value = "Restored $count records from encrypted backup."
                    sfx.playVerifiedChime()
                },
                onFailure = {
                    _backupStatus.value = "Restore failed (wrong passphrase or corrupt file)."
                    sfx.playAlertTone()
                }
            )
        }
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
            "desk" -> openDeskHud()
            "drive" -> openDrivingHud()
            "briefing" -> runInteractiveBriefing(uri.getQueryParameter("kind")?.uppercase() ?: "MORNING")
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
            JarvisExternalEvent.OpenDeskHud -> openDeskHud()
            JarvisExternalEvent.OpenDrivingHud -> openDrivingHud()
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
        memoRecorder.stopAndDiscard()
        liveClient.disconnect()
        voiceEngine.shutdown()
        super.onCleared()
    }
}
