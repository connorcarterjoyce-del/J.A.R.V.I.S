package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.StopScreenShare
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ai.AgentStep
import com.example.ai.ChatMessageUi
import com.example.ai.ConfirmationRequest
import com.example.ai.SpecialistMode
import com.example.system.JarvisRuntimeMode
import com.example.ui.components.ArcReactorCore
import com.example.ui.components.AudioWaveformVisualizer
import com.example.ui.components.ConfirmationGateBanner
import com.example.ui.components.LiveTaskTraceCard
import com.example.ui.components.QuickActionChip
import com.example.ui.components.StatusPill
import com.example.ui.theme.AbyssNavy
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BorderCyan
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.DeepPanel
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldVerified
import com.example.ui.theme.IceCyan
import com.example.ui.theme.OledBlack
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary

@Composable
fun CoreScreen(
    runtimeMode: JarvisRuntimeMode,
    statusLine: String,
    activeSpecialist: SpecialistMode,
    selectedTextModel: String,
    selectedLiveModel: String,
    amplitude: Float,
    liveVoiceActive: Boolean,
    screenShareActive: Boolean,
    teachingActive: Boolean,
    recordedStepCount: Int,
    messages: List<ChatMessageUi>,
    agentSteps: List<AgentStep>,
    loopPaused: Boolean,
    pendingConfirmation: ConfirmationRequest?,
    onSendCommand: (String) -> Unit,
    onToggleLiveVoice: () -> Unit,
    onOpenCamera: () -> Unit,
    onToggleScreenShare: () -> Unit,
    onRunBriefing: () -> Unit,
    onToggleTeach: () -> Unit,
    onToggleLoopPause: () -> Unit,
    onEmergencyStop: () -> Unit,
    onResolveConfirmation: (String, Boolean) -> Unit,
    onQuickVoiceDictate: () -> Unit,
    onOpenDeskHud: () -> Unit = {},
    onOpenDrivingHud: () -> Unit = {},
    pendingAttachmentName: String? = null,
    onPickPhoto: () -> Unit = {},
    onPickDocument: () -> Unit = {},
    onClearAttachment: () -> Unit = {}
) {
    var input by remember { mutableStateOf("") }
    var showAttachMenu by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    val coreAccent = when (runtimeMode) {
        JarvisRuntimeMode.AWAITING_APPROVAL, JarvisRuntimeMode.PAUSED -> AmberWarning
        JarvisRuntimeMode.ERROR -> CrimsonAlert
        JarvisRuntimeMode.SPEAKING, JarvisRuntimeMode.LIVE_CAMERA, JarvisRuntimeMode.LIVE_SCREEN -> EmeraldVerified
        else -> ElectricCyan
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF04101D), OledBlack, AbyssNavy)
                )
            ),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .padding(horizontal = 14.dp)
        ) {
            // Top HUD Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "J.A.R.V.I.S.",
                        style = MaterialTheme.typography.headlineSmall,
                        color = ElectricCyan
                    )
                    Text(
                        text = selectedTextModel.ifBlank { "NO MODEL DISCOVERED" },
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        maxLines = 1
                    )
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StatusPill(label = statusLine.take(22), color = coreAccent)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(
                            onClick = onOpenDeskHud,
                            shape = RoundedCornerShape(50),
                            color = AbyssNavy,
                            border = BorderStroke(1.dp, BorderCyan.copy(alpha = 0.6f))
                        ) {
                            Text("DESK", style = MaterialTheme.typography.labelSmall, color = IceCyan, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                        }
                        Surface(
                            onClick = onOpenDrivingHud,
                            shape = RoundedCornerShape(50),
                            color = AbyssNavy,
                            border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.6f))
                        ) {
                            Text("DRIVE", style = MaterialTheme.typography.labelSmall, color = AmberWarning, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                        }
                        StatusPill(label = activeSpecialist.label.take(10).uppercase(), color = IceCyan, showDot = false)
                    }
                }
            }

            // Transcript & Live HUD Stack
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Hero Arc Reactor Core + Waveform
                item(key = "hero_core") {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ArcReactorCore(
                            mode = runtimeMode,
                            amplitude = amplitude,
                            onClick = {
                                if (runtimeMode == JarvisRuntimeMode.EXECUTING || liveVoiceActive || screenShareActive) {
                                    onEmergencyStop()
                                } else {
                                    onToggleLiveVoice()
                                }
                            },
                            sizeDp = 166.dp
                        )
                        AudioWaveformVisualizer(
                            amplitude = amplitude,
                            active = runtimeMode != JarvisRuntimeMode.STANDBY && runtimeMode != JarvisRuntimeMode.PAUSED,
                            color = coreAccent,
                            modifier = Modifier
                                .padding(horizontal = 24.dp, vertical = 4.dp)
                        )
                        if (selectedLiveModel.isNotBlank()) {
                            Text(
                                text = "LIVE LINK: $selectedLiveModel",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (liveVoiceActive) EmeraldVerified else TextMuted
                            )
                        }

                        // Quick Action Chips
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            QuickActionChip(
                                label = if (liveVoiceActive) "End Live" else "Voice",
                                icon = if (liveVoiceActive) Icons.Default.MicOff else Icons.Default.Mic,
                                active = liveVoiceActive,
                                accent = EmeraldVerified,
                                testTag = "chip_voice",
                                onClick = onToggleLiveVoice,
                                modifier = Modifier.weight(1f)
                            )
                            QuickActionChip(
                                label = "Camera",
                                icon = Icons.Default.CameraAlt,
                                active = runtimeMode == JarvisRuntimeMode.LIVE_CAMERA,
                                testTag = "chip_camera",
                                onClick = onOpenCamera,
                                modifier = Modifier.weight(1f)
                            )
                            QuickActionChip(
                                label = "Live Scr",
                                icon = if (screenShareActive) Icons.Default.StopScreenShare else Icons.Default.ScreenShare,
                                active = screenShareActive,
                                accent = EmeraldVerified,
                                testTag = "chip_live_screen",
                                onClick = onToggleScreenShare,
                                modifier = Modifier.weight(1f)
                            )
                            QuickActionChip(
                                label = "Brief",
                                icon = Icons.Default.Description,
                                testTag = "chip_brief",
                                onClick = onRunBriefing,
                                modifier = Modifier.weight(1f)
                            )
                            QuickActionChip(
                                label = if (teachingActive) "Rec:$recordedStepCount" else "Teach",
                                icon = Icons.Default.FiberManualRecord,
                                active = teachingActive,
                                accent = CrimsonAlert,
                                testTag = "chip_teach",
                                onClick = onToggleTeach,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Confirmation Gate
                if (pendingConfirmation != null) {
                    item(key = "confirmation_gate") {
                        ConfirmationGateBanner(
                            request = pendingConfirmation,
                            onApprove = { onResolveConfirmation(pendingConfirmation.id, true) },
                            onDeny = { onResolveConfirmation(pendingConfirmation.id, false) }
                        )
                    }
                }

                // Autonomous Loop Trace
                if (agentSteps.isNotEmpty()) {
                    item(key = "agent_trace") {
                        LiveTaskTraceCard(
                            steps = agentSteps,
                            paused = loopPaused,
                            onTogglePause = onToggleLoopPause,
                            onEmergencyStop = onEmergencyStop
                        )
                    }
                }

                // Empty state hint
                if (messages.isEmpty()) {
                    item(key = "empty_hint") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = DeepPanel.copy(alpha = 0.6f),
                            border = BorderStroke(1.dp, BorderCyan.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    "At your service.",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = IceCyan
                                )
                                Text(
                                    "Ask for a morning briefing, check system status, turn on the torch, draft a message, activate Focus protocol, or launch Mark VII Live Vision.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }
                    }
                }

                // Transcript Messages
                items(messages, key = { it.id }) { msg ->
                    val isUser = msg.role == "user"
                    val isSys = msg.role == "system" || msg.role == "tool"
                    val bg = when {
                        isUser -> ElectricCyan.copy(alpha = 0.14f)
                        isSys -> AbyssNavy.copy(alpha = 0.72f)
                        else -> DeepPanel.copy(alpha = 0.92f)
                    }
                    val border = when {
                        isUser -> ElectricCyan.copy(alpha = 0.5f)
                        isSys -> BorderCyan.copy(alpha = 0.3f)
                        else -> EmeraldVerified.copy(alpha = 0.35f)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = bg,
                            border = BorderStroke(1.dp, border),
                            modifier = Modifier.widthIn(max = 320.dp)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = when {
                                            isUser -> "YOU"
                                            isSys -> "SYSTEM"
                                            else -> "JARVIS"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isUser) IceCyan else if (isSys) AmberWarning else EmeraldVerified
                                    )
                                    if (!isUser && !isSys) {
                                        Text(
                                            text = "• ${msg.specialistMode.label}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextMuted
                                        )
                                    }
                                }
                                Text(
                                    text = msg.content,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary,
                                    modifier = Modifier.padding(top = 3.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Pending Attachment Chip
            if (pendingAttachmentName != null) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = ElectricCyan.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.6f)),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 12.dp, end = 4.dp)
                    ) {
                        Icon(Icons.Default.AttachFile, contentDescription = null, tint = IceCyan, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(pendingAttachmentName.take(28), style = MaterialTheme.typography.labelSmall, color = TextPrimary, maxLines = 1)
                        IconButton(onClick = onClearAttachment) {
                            Icon(Icons.Default.Close, contentDescription = "Remove attachment", tint = AmberWarning, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Bottom Command Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box {
                    IconButton(
                        onClick = { showAttachMenu = true },
                        modifier = Modifier.testTag("cmd_attach_btn")
                    ) {
                        Icon(Icons.Default.AttachFile, contentDescription = "Attach photo or document", tint = IceCyan)
                    }
                    DropdownMenu(
                        expanded = showAttachMenu,
                        onDismissRequest = { showAttachMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Attach Photo / Receipt") },
                            onClick = {
                                showAttachMenu = false
                                onPickPhoto()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Attach PDF / Document") },
                            onClick = {
                                showAttachMenu = false
                                onPickDocument()
                            }
                        )
                    }
                }
                IconButton(
                    onClick = onQuickVoiceDictate,
                    modifier = Modifier.testTag("cmd_mic_btn")
                ) {
                    Icon(Icons.Default.Mic, contentDescription = "Dictate command", tint = ElectricCyan)
                }
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = {
                        Text(
                            if (pendingAttachmentName != null) "Ask about attachment..." else "Command Jarvis...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted
                        )
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricCyan,
                        unfocusedBorderColor = BorderCyan,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        cursorColor = ElectricCyan,
                        focusedContainerColor = DeepPanel,
                        unfocusedContainerColor = AbyssNavy
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("command_input")
                )
                FilledIconButton(
                    onClick = {
                        val trimmed = input.trim()
                        if (trimmed.isNotEmpty() || pendingAttachmentName != null) {
                            onSendCommand(trimmed)
                            input = ""
                        }
                    },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = ElectricCyan,
                        contentColor = OledBlack
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("send_command_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send command")
                }
            }
        }
    }
}
