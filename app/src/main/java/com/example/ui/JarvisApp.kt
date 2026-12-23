package com.example.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.LiveConnectionState
import com.example.automation.DeviceContextProvider
import com.example.automation.ProtocolEngine
import com.example.core.SecureKeyStore
import com.example.system.JarvisRuntimeMode
import com.example.ui.screens.BriefScreen
import com.example.ui.screens.CameraVisionSheet
import com.example.ui.screens.CoreScreen
import com.example.ui.screens.MemoryScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.SystemScreen
import com.example.ui.theme.AbyssNavy
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.IceCyan
import com.example.ui.theme.OledBlack
import com.example.ui.theme.TextMuted

private data class NavDest(val label: String, val icon: ImageVector)

private val Destinations = listOf(
    NavDest("Core", Icons.Default.TrackChanges),
    NavDest("Brief", Icons.Default.Dashboard),
    NavDest("Memory", Icons.Default.Memory),
    NavDest("System", Icons.Default.Settings)
)

@Composable
fun JarvisApp(viewModel: JarvisViewModel) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val showCamera by viewModel.showCameraSheet.collectAsStateWithLifecycle()
    val showDeskHud by viewModel.showDeskHud.collectAsStateWithLifecycle()
    val showDrivingHud by viewModel.showDrivingHud.collectAsStateWithLifecycle()
    val visionCallouts by viewModel.visionCallouts.collectAsStateWithLifecycle()
    val runtimeMode by viewModel.runtimeMode.collectAsStateWithLifecycle()
    val statusLine by viewModel.statusLine.collectAsStateWithLifecycle()
    val specialist by viewModel.activeSpecialist.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val agentSteps by viewModel.agentSteps.collectAsStateWithLifecycle()
    val loopPaused by viewModel.loopPaused.collectAsStateWithLifecycle()
    val pendingConf by viewModel.pendingConfirmation.collectAsStateWithLifecycle()
    val liveState by viewModel.liveState.collectAsStateWithLifecycle()
    val amplitude by viewModel.amplitude.collectAsStateWithLifecycle()
    val screenShareActive by viewModel.screenShareActive.collectAsStateWithLifecycle()
    val teachingActive by viewModel.teachingActive.collectAsStateWithLifecycle()
    val recordedStepCount by viewModel.recordedStepCount.collectAsStateWithLifecycle()
    val discoveredModels by viewModel.discoveredModels.collectAsStateWithLifecycle()
    val discoveryStatus by viewModel.discoveryStatus.collectAsStateWithLifecycle()
    val diagnostics by viewModel.diagnostics.collectAsStateWithLifecycle()
    val haStatus by viewModel.haStatus.collectAsStateWithLifecycle()
    val contextSnapshot by viewModel.contextSnapshot.collectAsStateWithLifecycle()
    val memories by viewModel.memories.collectAsStateWithLifecycle()
    val skills by viewModel.skills.collectAsStateWithLifecycle()
    val conversations by viewModel.conversations.collectAsStateWithLifecycle()
    val notifications by viewModel.notifications.collectAsStateWithLifecycle()
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    val actionLogs by viewModel.actionLogs.collectAsStateWithLifecycle()
    val habits by viewModel.habits.collectAsStateWithLifecycle()
    val expenses by viewModel.expenses.collectAsStateWithLifecycle()
    val voiceMemos by viewModel.voiceMemos.collectAsStateWithLifecycle()
    val placeTriggers by viewModel.placeTriggers.collectAsStateWithLifecycle()
    val pendingAttachment by viewModel.pendingAttachment.collectAsStateWithLifecycle()
    val isRecordingMemo by viewModel.isRecordingMemo.collectAsStateWithLifecycle()
    val backupStatus by viewModel.backupStatus.collectAsStateWithLifecycle()
    val activeVoiceLabel by viewModel.activeVoiceLabel.collectAsStateWithLifecycle()
    val latestVisionReply by viewModel.latestVisionReply.collectAsStateWithLifecycle()
    val keyTick by viewModel.keyMaskTick.collectAsStateWithLifecycle()
    val probeResults by viewModel.probeResults.collectAsStateWithLifecycle()
    val isProbingModels by viewModel.isProbingModels.collectAsStateWithLifecycle()

    val permissions = remember(contextSnapshot, runtimeMode, selectedTab) {
        DeviceContextProvider(context).getPermissionsSnapshot()
    }
    val protocols = remember(settings.protocolsJson) {
        ProtocolEngine.decode(settings.protocolsJson)
    }
    val geminiMasked = remember(keyTick) { viewModel.keyStore.maskSecret(SecureKeyStore.SLOT_GEMINI_API_KEY) }
    val haMasked = remember(keyTick) { viewModel.keyStore.maskSecret(SecureKeyStore.SLOT_HOME_ASSISTANT_TOKEN) }
    val elevenMasked = remember(keyTick) { viewModel.keyStore.maskSecret(SecureKeyStore.SLOT_ELEVENLABS_API_KEY) }
    val backupAiMasked = remember(keyTick) { viewModel.keyStore.maskSecret(SecureKeyStore.SLOT_BACKUP_AI_KEY) }

    if (!settings.onboardingComplete) {
        OnboardingScreen(
            discoveredModels = discoveredModels,
            discoveryStatus = discoveryStatus,
            activeVoiceLabel = activeVoiceLabel,
            permissions = permissions,
            onSaveKeyAndDiscover = { viewModel.saveGeminiKey(it, autoDiscover = true) },
            onTestVoice = { viewModel.testVoice() },
            onRequestCorePermissions = { viewModel.requestRuntimePermissions() },
            onOpenSettingsPanel = { viewModel.openSettingsPanel(it) },
            onComplete = { viewModel.completeOnboarding() }
        )
        return
    }

    if (showCamera) {
        CameraVisionSheet(
            liveConnected = liveState == LiveConnectionState.CONNECTED,
            latestReply = latestVisionReply,
            callouts = visionCallouts,
            onStartLiveVision = { viewModel.startLiveSession(JarvisRuntimeMode.LIVE_CAMERA, "MARK VII LIVE") },
            onSendLiveFrame = { b64 -> viewModel.liveClient.sendVideoFrame(b64) },
            onAnalyzeSnapshot = { prompt, b64 -> viewModel.analyzeSnapshot(prompt, b64) },
            onClearCallouts = { viewModel.clearVisionCallouts() },
            onInterrupt = { viewModel.liveClient.interrupt() },
            onStopAndClose = { viewModel.closeCameraSheet() }
        )
        return
    }

    if (showDeskHud) {
        com.example.ui.screens.DeskHudSheet(
            runtimeMode = runtimeMode,
            amplitude = amplitude,
            contextSnapshot = contextSnapshot,
            latestNotification = notifications.firstOrNull(),
            onVoice = { viewModel.triggerVoiceDictation() },
            onBriefing = { viewModel.closeDeskHud(); viewModel.runInteractiveBriefing("MORNING") },
            onClose = { viewModel.closeDeskHud() }
        )
        return
    }

    if (showDrivingHud) {
        com.example.ui.screens.DrivingHudSheet(
            runtimeMode = runtimeMode,
            amplitude = amplitude,
            contextSnapshot = contextSnapshot,
            loopPaused = loopPaused,
            onVoice = { viewModel.triggerVoiceDictation() },
            onReadAlerts = { viewModel.readRecentAlertsAloud() },
            onTogglePause = { viewModel.toggleLoopPause() },
            onEmergencyStop = { viewModel.emergencyStop() },
            onClose = { viewModel.closeDrivingHud() }
        )
        return
    }

    val showGlow = settings.bezelGlowEnabled && runtimeMode != JarvisRuntimeMode.STANDBY
    val glowColor = if (runtimeMode == JarvisRuntimeMode.PAUSED || runtimeMode == JarvisRuntimeMode.AWAITING_APPROVAL || pendingConf != null) {
        AmberWarning
    } else ElectricCyan

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (showGlow) Modifier.border(3.dp, glowColor.copy(alpha = 0.72f)) else Modifier
            )
    ) {
        val useRail = maxWidth >= 640.dp

        val tabContent: @Composable () -> Unit = {
            when (selectedTab) {
                0 -> CoreScreen(
                    runtimeMode = runtimeMode,
                    statusLine = statusLine,
                    activeSpecialist = specialist,
                    selectedTextModel = settings.preferredTextModelId,
                    selectedLiveModel = settings.preferredLiveModelId,
                    amplitude = amplitude,
                    liveVoiceActive = liveState == LiveConnectionState.CONNECTED || liveState == LiveConnectionState.CONNECTING,
                    screenShareActive = screenShareActive,
                    teachingActive = teachingActive,
                    recordedStepCount = recordedStepCount,
                    messages = messages,
                    agentSteps = agentSteps,
                    loopPaused = loopPaused,
                    pendingConfirmation = pendingConf,
                    onSendCommand = { viewModel.sendCommand(it) },
                    onToggleLiveVoice = { viewModel.toggleLiveVoiceSession() },
                    onOpenCamera = { viewModel.openCameraSheet() },
                    onToggleScreenShare = { viewModel.toggleScreenShare() },
                    onRunBriefing = { viewModel.runInteractiveBriefing("MORNING") },
                    onToggleTeach = { viewModel.toggleTeachMode() },
                    onToggleLoopPause = { viewModel.toggleLoopPause() },
                    onEmergencyStop = { viewModel.emergencyStop() },
                    onResolveConfirmation = { id, ok -> viewModel.resolveConfirmation(id, ok) },
                    onQuickVoiceDictate = { viewModel.triggerVoiceDictation() },
                    onOpenDeskHud = { viewModel.openDeskHud() },
                    onOpenDrivingHud = { viewModel.openDrivingHud() },
                    pendingAttachmentName = pendingAttachment?.displayName,
                    onPickPhoto = { viewModel.requestPickPhoto() },
                    onPickDocument = { viewModel.requestPickDocument() },
                    onClearAttachment = { viewModel.clearAttachment() }
                )

                1 -> BriefScreen(
                    contextSnapshot = contextSnapshot,
                    protocols = protocols,
                    notifications = notifications,
                    tasks = tasks,
                    notes = notes,
                    actionLogs = actionLogs,
                    onRefreshContext = { viewModel.refreshContext() },
                    onRunInteractiveBriefing = { viewModel.runInteractiveBriefing(it) },
                    onRunProtocol = { viewModel.runProtocol(it) },
                    onCreateProtocol = { viewModel.saveCustomProtocol(it) },
                    onDeleteProtocol = { viewModel.deleteProtocol(it) },
                    onCreateNote = { t, b, task -> viewModel.createNote(t, b, task) },
                    onToggleNoteComplete = { viewModel.toggleNoteComplete(it) },
                    onDeleteNote = { viewModel.deleteNote(it) },
                    onCreateReminder = { t, m, r -> viewModel.createReminder(t, m, r) },
                    onToggleTaskComplete = { id, c -> viewModel.toggleTaskComplete(id, c) },
                    onClearNotifications = { viewModel.clearNotifications() },
                    onRunQuickTool = { name, args -> viewModel.runQuickTool(name, args) },
                    habits = habits,
                    expenses = expenses,
                    voiceMemos = voiceMemos,
                    placeTriggers = placeTriggers,
                    isRecordingMemo = isRecordingMemo,
                    onToggleRecordMemo = { title -> viewModel.toggleVoiceMemoRecording(title) },
                    onTranscribeMemo = { memo -> viewModel.transcribeVoiceMemo(memo) },
                    onAddMemoTasks = { memo -> viewModel.addMemoTasksToNotes(memo) },
                    onDeleteMemo = { id -> viewModel.deleteVoiceMemo(id) },
                    onCreateHabit = { name, target -> viewModel.createHabit(name, target) },
                    onCheckInHabit = { habit -> viewModel.checkInHabit(habit) },
                    onDeleteHabit = { id -> viewModel.deleteHabit(id) },
                    onLogExpense = { title, amt, cur, cat -> viewModel.logExpenseQuick(title, amt, cur, cat) },
                    onDeleteExpense = { id -> viewModel.deleteExpense(id) },
                    onCreatePlaceTrigger = { n, t, s, m, p -> viewModel.createPlaceTrigger(n, t, s, m, p) },
                    onTogglePlaceTrigger = { tr -> viewModel.togglePlaceTrigger(tr) },
                    onDeletePlaceTrigger = { id -> viewModel.deletePlaceTrigger(id) },
                    onRunTriggersNow = { viewModel.runSmartTriggersNow() }
                )

                2 -> MemoryScreen(
                    memories = memories,
                    skills = skills,
                    conversations = conversations,
                    teachingActive = teachingActive,
                    recordedStepCount = recordedStepCount,
                    onAddMemory = { c, body, tags, conf -> viewModel.addMemory(c, body, tags, conf) },
                    onToggleMemoryConfirmed = { viewModel.toggleMemoryConfirmed(it) },
                    onDeleteMemory = { viewModel.deleteMemory(it) },
                    onExportArchive = { viewModel.exportArchive() },
                    onStartTeach = { viewModel.startTeachMode() },
                    onSaveTeach = { n, d -> viewModel.saveRecordedSkill(n, d) },
                    onReplaySkill = { viewModel.replaySkill(it) },
                    onDeleteSkill = { viewModel.deleteSkill(it) },
                    onOpenConversation = { viewModel.openConversation(it) },
                    onConsolidateConversation = { viewModel.consolidateConversationMemories(it) },
                    onDeleteConversation = { viewModel.deleteConversation(it) }
                )

                else -> SystemScreen(
                    settings = settings,
                    geminiKeyMasked = geminiMasked,
                    haTokenMasked = haMasked,
                    elevenKeyMasked = elevenMasked,
                    discoveredModels = discoveredModels,
                    discoveryStatus = discoveryStatus,
                    diagnostics = diagnostics,
                    haStatus = haStatus,
                    activeVoiceLabel = activeVoiceLabel,
                    permissions = permissions,
                    onSaveGeminiKey = { viewModel.saveGeminiKey(it) },
                    onSaveHaConfig = { url, tok -> viewModel.saveHaConfig(url, tok) },
                    onTestHa = { viewModel.testHaConnection() },
                    onSaveElevenLabs = { k, v -> viewModel.saveElevenLabs(k, v) },
                    onDiscoverModels = { viewModel.discoverModels() },
                    onRunDiagnostics = { viewModel.runDiagnostics() },
                    onUpdateSettings = { viewModel.updateSettings(it) },
                    onTestVoice = { viewModel.testVoice() },
                    onToggleOrbService = { viewModel.toggleOrbService(it) },
                    onToggleWakeWordService = { viewModel.toggleWakeWordService(it) },
                    onOpenSettingsPanel = { viewModel.openSettingsPanel(it) },
                    onRequestRuntimePermissions = { viewModel.requestRuntimePermissions() },
                    backupStatus = backupStatus,
                    onExportEncryptedBackup = { viewModel.requestExportEncryptedBackup(it) },
                    onImportEncryptedBackup = { viewModel.requestImportEncryptedBackup(it) },
                    onRunTriggersNow = { viewModel.runSmartTriggersNow() },
                    probeResults = probeResults,
                    isProbingModels = isProbingModels,
                    backupAiKeyMasked = backupAiMasked,
                    onFindWorkingModel = { viewModel.findWorkingGeminiModel() },
                    onSaveBackupAiConfig = { url, model, key -> viewModel.saveBackupAiConfig(url, model, key) },
                    onClearBackupAiKey = { viewModel.clearBackupAiKey() }
                )
            }
        }

        if (useRail) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
            ) {
                NavigationRail(containerColor = AbyssNavy) {
                    Destinations.forEachIndexed { idx, dest ->
                        NavigationRailItem(
                            selected = selectedTab == idx,
                            onClick = { viewModel.setTab(idx) },
                            icon = { Icon(dest.icon, contentDescription = dest.label) },
                            label = { Text(dest.label) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = ElectricCyan,
                                selectedTextColor = IceCyan,
                                indicatorColor = ElectricCyan.copy(alpha = 0.16f),
                                unselectedIconColor = TextMuted,
                                unselectedTextColor = TextMuted
                            )
                        )
                    }
                }
                Box(modifier = Modifier.weight(1f)) { tabContent() }
            }
        } else {
            Scaffold(
                containerColor = OledBlack,
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    NavigationBar(containerColor = AbyssNavy) {
                        Destinations.forEachIndexed { idx, dest ->
                            NavigationBarItem(
                                selected = selectedTab == idx,
                                onClick = { viewModel.setTab(idx) },
                                icon = { Icon(dest.icon, contentDescription = dest.label) },
                                label = { Text(dest.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = ElectricCyan,
                                    selectedTextColor = IceCyan,
                                    indicatorColor = ElectricCyan.copy(alpha = 0.16f),
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted
                                )
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    tabContent()
                }
            }
        }
    }
}
