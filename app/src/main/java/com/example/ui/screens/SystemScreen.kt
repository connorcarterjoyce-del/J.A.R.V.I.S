package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.ai.DiagnosticsResult
import com.example.ai.DiscoveredModel
import com.example.automation.PermissionsSnapshot
import com.example.core.JarvisSettings
import com.example.core.ProactivityLevel
import com.example.core.SirFrequency
import com.example.core.TtsEnginePreference
import com.example.ui.components.GlassHudCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BorderCyan
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldVerified
import com.example.ui.theme.IceCyan
import com.example.ui.theme.OledBlack
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary

@Composable
fun SystemScreen(
    settings: JarvisSettings,
    geminiKeyMasked: String,
    haTokenMasked: String,
    elevenKeyMasked: String,
    discoveredModels: List<DiscoveredModel>,
    discoveryStatus: String,
    diagnostics: DiagnosticsResult?,
    haStatus: String,
    activeVoiceLabel: String,
    permissions: PermissionsSnapshot,
    onSaveGeminiKey: (String) -> Unit,
    onSaveHaConfig: (String, String) -> Unit,
    onTestHa: () -> Unit,
    onSaveElevenLabs: (String, String) -> Unit,
    onDiscoverModels: () -> Unit,
    onRunDiagnostics: () -> Unit,
    onUpdateSettings: ((JarvisSettings) -> JarvisSettings) -> Unit,
    onTestVoice: () -> Unit,
    onToggleOrbService: (Boolean) -> Unit,
    onToggleWakeWordService: (Boolean) -> Unit,
    onOpenSettingsPanel: (String) -> Unit,
    onRequestRuntimePermissions: () -> Unit,
    backupStatus: String = "",
    onExportEncryptedBackup: (String) -> Unit = {},
    onImportEncryptedBackup: (String) -> Unit = {},
    onRunTriggersNow: () -> Unit = {},
    probeResults: List<DiagnosticsResult> = emptyList(),
    isProbingModels: Boolean = false,
    backupAiKeyMasked: String = "Not configured",
    onFindWorkingModel: () -> Unit = {},
    onSaveBackupAiConfig: (String, String, String) -> Unit = { _, _, _ -> },
    onClearBackupAiKey: () -> Unit = {}
) {
    var geminiInput by remember { mutableStateOf("") }
    var haUrlInput by remember(settings.homeAssistantUrl) { mutableStateOf(settings.homeAssistantUrl) }
    var haTokenInput by remember { mutableStateOf("") }
    var elevenKeyInput by remember { mutableStateOf("") }
    var elevenVoiceInput by remember(settings.elevenLabsVoiceId) { mutableStateOf(settings.elevenLabsVoiceId) }
    var cityInput by remember(settings.fallbackWeatherCity) { mutableStateOf(settings.fallbackWeatherCity) }
    var excludedInput by remember(settings.extraExcludedPackages) { mutableStateOf(settings.extraExcludedPackages) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBlack),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Encrypted Key Vault
        item(key = "vault") {
            GlassHudCard(modifier = Modifier.widthIn(max = 760.dp)) {
                Text("Encrypted Key Vault (AES-256-GCM)", style = MaterialTheme.typography.titleMedium, color = ElectricCyan)
                Text("Gemini: $geminiKeyMasked", style = MaterialTheme.typography.labelSmall, color = IceCyan, modifier = Modifier.padding(top = 4.dp))
                OutlinedTextField(
                    value = geminiInput,
                    onValueChange = { geminiInput = it },
                    label = { Text("Update Gemini API Key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag("system_gemini_key_input")
                )
                Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            onSaveGeminiKey(geminiInput)
                            geminiInput = ""
                        },
                        enabled = geminiInput.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = OledBlack),
                        modifier = Modifier.weight(1f)
                    ) { Text("SAVE KEY", style = MaterialTheme.typography.labelSmall) }
                    OutlinedButton(
                        onClick = onDiscoverModels,
                        border = BorderStroke(1.dp, ElectricCyan),
                        modifier = Modifier.weight(1f).testTag("discover_models_btn")
                    ) { Text("DISCOVER MODELS", style = MaterialTheme.typography.labelSmall) }
                }
            }
        }

        // Dynamic Model Discovery & Diagnostics
        item(key = "models") {
            GlassHudCard(modifier = Modifier.widthIn(max = 760.dp)) {
                Text("Dynamic Model Discovery (v1beta/models)", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                if (discoveryStatus.isNotBlank()) {
                    Text(discoveryStatus, style = MaterialTheme.typography.bodySmall, color = IceCyan, modifier = Modifier.padding(top = 4.dp))
                }
                Text("Text Model: ${settings.preferredTextModelId.ifBlank { "None selected" }}", style = MaterialTheme.typography.labelSmall, color = EmeraldVerified, modifier = Modifier.padding(top = 6.dp))
                Text("Live Model: ${settings.preferredLiveModelId.ifBlank { "None selected" }}", style = MaterialTheme.typography.labelSmall, color = EmeraldVerified)

                if (discoveredModels.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    discoveredModels.take(12).forEach { model ->
                        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(model.id, style = MaterialTheme.typography.labelSmall, color = TextPrimary, modifier = Modifier.weight(1f), maxLines = 1)
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    model.capabilities.take(3).forEach { cap ->
                                        StatusPill(cap.badge, if (cap.badge == "LIVE") EmeraldVerified else ElectricCyan, showDot = false)
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 3.dp)) {
                                if (model.supportsGenerateContent) {
                                    OutlinedButton(
                                        onClick = { onUpdateSettings { it.copy(preferredTextModelId = model.id) } },
                                        border = BorderStroke(1.dp, if (settings.preferredTextModelId == model.id) EmeraldVerified else BorderCyan)
                                    ) { Text("USE TEXT", style = MaterialTheme.typography.labelSmall) }
                                }
                                if (model.supportsLive) {
                                    OutlinedButton(
                                        onClick = { onUpdateSettings { it.copy(preferredLiveModelId = model.id) } },
                                        border = BorderStroke(1.dp, if (settings.preferredLiveModelId == model.id) EmeraldVerified else BorderCyan)
                                    ) { Text("USE LIVE", style = MaterialTheme.typography.labelSmall) }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onFindWorkingModel,
                        enabled = !isProbingModels,
                        border = BorderStroke(1.dp, EmeraldVerified),
                        modifier = Modifier.weight(1f).testTag("find_working_model_btn")
                    ) {
                        Text(if (isProbingModels) "PROBING..." else "FIND WORKING MODEL", style = MaterialTheme.typography.labelSmall, color = EmeraldVerified)
                    }
                    Button(
                        onClick = onRunDiagnostics,
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = OledBlack),
                        modifier = Modifier.weight(1f).testTag("run_diagnostics_btn")
                    ) { Text("DIAGNOSTICS", style = MaterialTheme.typography.labelSmall) }
                }

                if (probeResults.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    probeResults.forEach { p ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(p.modelId, style = MaterialTheme.typography.labelSmall, color = TextPrimary, modifier = Modifier.weight(1f), maxLines = 1)
                            StatusPill(
                                label = if (p.success) "OK ${p.latencyMs}ms" else "HTTP ${p.httpCode}",
                                color = if (p.success) EmeraldVerified else CrimsonAlert,
                                showDot = false
                            )
                        }
                    }
                }

                diagnostics?.let { d ->
                    Spacer(Modifier.height(8.dp))
                    StatusPill(
                        "HTTP ${d.httpCode} • ${d.latencyMs}ms • ${if (d.success) "NOMINAL" else "ERROR"}",
                        if (d.success) EmeraldVerified else CrimsonAlert
                    )
                    Text(
                        if (d.success) d.sampleResponse else d.errorDetail,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (d.success) TextPrimary else CrimsonAlert,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }

        // Optional Backup AI Failover (OpenAI-compatible)
        item(key = "backup_ai_failover") {
            var backupUrl by remember(settings.backupAiBaseUrl) { mutableStateOf(settings.backupAiBaseUrl) }
            var backupModel by remember(settings.backupAiModelId) { mutableStateOf(settings.backupAiModelId) }
            var backupKey by remember { mutableStateOf("") }
            GlassHudCard(modifier = Modifier.widthIn(max = 760.dp)) {
                Text("Backup AI Failover (Optional)", style = MaterialTheme.typography.titleMedium, color = IceCyan)
                Text(
                    "If all Gemini models return HTTP 503/429, Jarvis automatically fails over to any OpenAI-compatible API you configure (e.g., Groq, OpenRouter, OpenAI).",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    modifier = Modifier.padding(top = 4.dp)
                )
                Text("Backup Key: $backupAiKeyMasked", style = MaterialTheme.typography.labelSmall, color = EmeraldVerified, modifier = Modifier.padding(top = 6.dp))
                OutlinedTextField(
                    value = backupUrl,
                    onValueChange = { backupUrl = it },
                    label = { Text("Base URL (e.g. https://api.groq.com/openai/v1)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag("backup_ai_url_input")
                )
                OutlinedTextField(
                    value = backupModel,
                    onValueChange = { backupModel = it },
                    label = { Text("Model ID (e.g. llama-3.3-70b-versatile)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag("backup_ai_model_input")
                )
                OutlinedTextField(
                    value = backupKey,
                    onValueChange = { backupKey = it },
                    label = { Text("Backup API Key (stored encrypted)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag("backup_ai_key_input")
                )
                Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            onSaveBackupAiConfig(backupUrl, backupModel, backupKey)
                            backupKey = ""
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = OledBlack),
                        modifier = Modifier.weight(1f).testTag("save_backup_ai_btn")
                    ) { Text("SAVE BACKUP", style = MaterialTheme.typography.labelSmall) }
                    OutlinedButton(
                        onClick = onClearBackupAiKey,
                        border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.7f)),
                        modifier = Modifier.weight(1f).testTag("clear_backup_ai_btn")
                    ) { Text("CLEAR KEY", style = MaterialTheme.typography.labelSmall, color = CrimsonAlert) }
                }
            }
        }

        // Voice, Personality & Quiet Hours
        item(key = "voice_personality") {
            GlassHudCard(modifier = Modifier.widthIn(max = 760.dp)) {
                Text("Voice & Personality", style = MaterialTheme.typography.titleMedium, color = ElectricCyan)
                Text(activeVoiceLabel, style = MaterialTheme.typography.labelSmall, color = IceCyan, modifier = Modifier.padding(top = 4.dp))

                Text("British Wit Level: ${(settings.witLevel * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = TextPrimary, modifier = Modifier.padding(top = 8.dp))
                Slider(value = settings.witLevel, onValueChange = { v -> onUpdateSettings { it.copy(witLevel = v) } })

                Text("\"Sir\" Frequency", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SirFrequency.entries.forEach { freq ->
                        FilterChip(
                            selected = settings.sirFrequency == freq,
                            onClick = { onUpdateSettings { it.copy(sirFrequency = freq) } },
                            label = { Text(freq.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Text("TTS Engine", style = MaterialTheme.typography.bodySmall, color = TextPrimary, modifier = Modifier.padding(top = 6.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TtsEnginePreference.entries.forEach { eng ->
                        FilterChip(
                            selected = settings.ttsEngine == eng,
                            onClick = { onUpdateSettings { it.copy(ttsEngine = eng) } },
                            label = { Text(eng.name, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Text("ElevenLabs Key: $elevenKeyMasked", style = MaterialTheme.typography.labelSmall, color = TextMuted, modifier = Modifier.padding(top = 8.dp))
                OutlinedTextField(
                    value = elevenKeyInput,
                    onValueChange = { elevenKeyInput = it },
                    label = { Text("ElevenLabs API Key (optional)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = elevenVoiceInput,
                    onValueChange = { elevenVoiceInput = it },
                    label = { Text("ElevenLabs Voice ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                )
                Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            onSaveElevenLabs(elevenKeyInput, elevenVoiceInput)
                            elevenKeyInput = ""
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("SAVE VOICE", style = MaterialTheme.typography.labelSmall) }
                    Button(
                        onClick = onTestVoice,
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldVerified, contentColor = OledBlack),
                        modifier = Modifier.weight(1f)
                    ) { Text("TEST SPEECH", style = MaterialTheme.typography.labelSmall) }
                }

                ToggleRow("Quiet Hours (soften TTS)", settings.quietHoursEnabled) { en ->
                    onUpdateSettings { it.copy(quietHoursEnabled = en) }
                }
                Text("Proactivity", style = MaterialTheme.typography.bodySmall, color = TextPrimary, modifier = Modifier.padding(top = 6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ProactivityLevel.entries.forEach { lvl ->
                        FilterChip(
                            selected = settings.proactivityLevel == lvl,
                            onClick = { onUpdateSettings { it.copy(proactivityLevel = lvl) } },
                            label = { Text(lvl.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
        }

        // Immersion, Safety & Automation
        item(key = "immersion") {
            GlassHudCard(modifier = Modifier.widthIn(max = 760.dp)) {
                Text("Immersion, Safety & Weather", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                ToggleRow("Live Google Search Grounding", settings.webSearchGroundingEnabled) { en ->
                    onUpdateSettings { it.copy(webSearchGroundingEnabled = en) }
                }
                ToggleRow("Confirm Settings Changes", settings.confirmSettingsChanges) { en ->
                    onUpdateSettings { it.copy(confirmSettingsChanges = en) }
                }
                ToggleRow("Confirm Sensitive Smart Home", settings.confirmSensitiveHomeAssistant) { en ->
                    onUpdateSettings { it.copy(confirmSensitiveHomeAssistant = en) }
                }
                ToggleRow("Biometric Gate for High-Risk Actions", settings.requireBiometricForSensitive) { en ->
                    onUpdateSettings { it.copy(requireBiometricForSensitive = en) }
                }
                ToggleRow("Screen-Edge Bezel Glow", settings.bezelGlowEnabled) { en ->
                    onUpdateSettings { it.copy(bezelGlowEnabled = en) }
                }
                ToggleRow("Sci-Fi Audio Cues & Haptics", settings.soundEffectsEnabled) { en ->
                    onUpdateSettings { it.copy(soundEffectsEnabled = en) }
                }
                ToggleRow("Floating Holographic Orb", settings.floatingOrbEnabled) { en ->
                    onToggleOrbService(en)
                }
                ToggleRow("Background Wake-Word (\"Hey Jarvis\")", settings.wakeWordEnabled) { en ->
                    onToggleWakeWordService(en)
                }
                ToggleRow("Stream Replies Word-by-Word (SSE)", settings.streamingEnabled) { en ->
                    onUpdateSettings { it.copy(streamingEnabled = en) }
                }
                ToggleRow("Calendar Meeting Auto-DND", settings.calendarAutoDndEnabled) { en ->
                    onUpdateSettings { it.copy(calendarAutoDndEnabled = en) }
                }
                OutlinedTextField(
                    value = cityInput,
                    onValueChange = { cityInput = it },
                    label = { Text("Fallback Weather City (Open-Meteo)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                )
                OutlinedTextField(
                    value = excludedInput,
                    onValueChange = { excludedInput = it },
                    label = { Text("Extra Excluded Packages (comma separated)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                )
                OutlinedButton(
                    onClick = { onUpdateSettings { it.copy(fallbackWeatherCity = cityInput, extraExcludedPackages = excludedInput) } },
                    modifier = Modifier.padding(top = 6.dp)
                ) { Text("SAVE CONTEXT & PRIVACY", style = MaterialTheme.typography.labelSmall) }
            }
        }

        // Scheduled Briefings & Automatic Context Triggers
        item(key = "context_triggers") {
            var btDeviceInput by remember(settings.autoDriveBluetoothName) { mutableStateOf(settings.autoDriveBluetoothName) }
            var morningTimeInput by remember(settings.morningBriefHour, settings.morningBriefMinute) {
                mutableStateOf("%02d:%02d".format(settings.morningBriefHour, settings.morningBriefMinute))
            }
            var eveningTimeInput by remember(settings.eveningBriefHour, settings.eveningBriefMinute) {
                mutableStateOf("%02d:%02d".format(settings.eveningBriefHour, settings.eveningBriefMinute))
            }
            GlassHudCard(modifier = Modifier.widthIn(max = 760.dp)) {
                Text("Scheduled Briefings & Auto Triggers", style = MaterialTheme.typography.titleMedium, color = ElectricCyan)
                ToggleRow("Daily Morning Briefing Alarm", settings.morningBriefEnabled) { en ->
                    onUpdateSettings { it.copy(morningBriefEnabled = en) }
                }
                OutlinedTextField(
                    value = morningTimeInput,
                    onValueChange = { morningTimeInput = it },
                    label = { Text("Morning Time (HH:MM)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                ToggleRow("Daily Evening Summary Alarm", settings.eveningBriefEnabled) { en ->
                    onUpdateSettings { it.copy(eveningBriefEnabled = en) }
                }
                OutlinedTextField(
                    value = eveningTimeInput,
                    onValueChange = { eveningTimeInput = it },
                    label = { Text("Evening Time (HH:MM)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                ToggleRow("Auto Desk HUD When Charging", settings.autoDeskHudOnCharge) { en ->
                    onUpdateSettings { it.copy(autoDeskHudOnCharge = en) }
                }
                OutlinedTextField(
                    value = btDeviceInput,
                    onValueChange = { btDeviceInput = it },
                    label = { Text("Car Bluetooth Name (auto-run Driving)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                )
                Button(
                    onClick = {
                        val mParts = morningTimeInput.split(":")
                        val eParts = eveningTimeInput.split(":")
                        val mh = mParts.getOrNull(0)?.toIntOrNull() ?: settings.morningBriefHour
                        val mm = mParts.getOrNull(1)?.toIntOrNull() ?: settings.morningBriefMinute
                        val eh = eParts.getOrNull(0)?.toIntOrNull() ?: settings.eveningBriefHour
                        val em = eParts.getOrNull(1)?.toIntOrNull() ?: settings.eveningBriefMinute
                        onUpdateSettings {
                            it.copy(
                                morningBriefHour = mh.coerceIn(0, 23),
                                morningBriefMinute = mm.coerceIn(0, 59),
                                eveningBriefHour = eh.coerceIn(0, 23),
                                eveningBriefMinute = em.coerceIn(0, 59),
                                autoDriveBluetoothName = btDeviceInput.trim()
                            )
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = OledBlack),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                ) { Text("SAVE & ARM TRIGGERS", style = MaterialTheme.typography.labelSmall) }
                OutlinedButton(
                    onClick = onRunTriggersNow,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                ) { Text("CHECK WI-FI / PLACE / CALENDAR DND NOW", style = MaterialTheme.typography.labelSmall) }
            }
        }

        // Encrypted Backup & Restore (AES-256-GCM)
        item(key = "encrypted_backup") {
            var passphrase by remember { mutableStateOf("") }
            GlassHudCard(modifier = Modifier.widthIn(max = 760.dp), borderColor = EmeraldVerified.copy(alpha = 0.5f)) {
                Text("Encrypted Backup & Restore", style = MaterialTheme.typography.titleMedium, color = EmeraldVerified)
                Text(
                    "Exports memories, notes, skills, habits, expenses, triggers, and protocols sealed with AES-256-GCM + PBKDF2.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    modifier = Modifier.padding(top = 2.dp)
                )
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text("Backup Passphrase (min 6 chars)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("backup_passphrase_input")
                )
                Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onExportEncryptedBackup(passphrase) },
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = OledBlack),
                        modifier = Modifier.weight(1f).testTag("btn_export_backup")
                    ) { Text("EXPORT BACKUP", style = MaterialTheme.typography.labelSmall) }
                    OutlinedButton(
                        onClick = { onImportEncryptedBackup(passphrase) },
                        border = BorderStroke(1.dp, EmeraldVerified),
                        modifier = Modifier.weight(1f).testTag("btn_import_backup")
                    ) { Text("RESTORE FILE", style = MaterialTheme.typography.labelSmall) }
                }
                if (backupStatus.isNotBlank()) {
                    Text(backupStatus, style = MaterialTheme.typography.bodySmall, color = IceCyan, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }

        // Home Assistant
        item(key = "home_assistant") {
            GlassHudCard(modifier = Modifier.widthIn(max = 760.dp)) {
                Text("Home Assistant REST", style = MaterialTheme.typography.titleMedium, color = ElectricCyan)
                Text("Token: $haTokenMasked", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                OutlinedTextField(
                    value = haUrlInput,
                    onValueChange = { haUrlInput = it },
                    label = { Text("Base URL (e.g. http://homeassistant.local:8123)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                )
                OutlinedTextField(
                    value = haTokenInput,
                    onValueChange = { haTokenInput = it },
                    label = { Text("Long-Lived Access Token") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                )
                Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            onSaveHaConfig(haUrlInput, haTokenInput)
                            haTokenInput = ""
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("SAVE HA", style = MaterialTheme.typography.labelSmall) }
                    Button(
                        onClick = onTestHa,
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = OledBlack),
                        modifier = Modifier.weight(1f)
                    ) { Text("TEST HA", style = MaterialTheme.typography.labelSmall) }
                }
                if (haStatus.isNotBlank()) {
                    Text(haStatus, style = MaterialTheme.typography.bodySmall, color = IceCyan, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }

        // Galaxy S25 Ultra / Routines / NFC & Permissions Hub
        item(key = "permissions_hub") {
            GlassHudCard(modifier = Modifier.widthIn(max = 760.dp)) {
                Text("Permissions Hub & Galaxy S25 Ultra Hooks", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Spacer(Modifier.height(6.dp))
                val itemsList = listOf(
                    "Microphone" to permissions.microphone,
                    "Camera" to permissions.camera,
                    "Notifications" to permissions.notifications,
                    "Contacts" to permissions.contacts,
                    "Calendar" to permissions.calendarRead,
                    "Bluetooth" to permissions.bluetoothConnect,
                    "Accessibility" to permissions.accessibility,
                    "Notif Listener" to permissions.notificationListener,
                    "Overlay Orb" to permissions.overlay,
                    "Write Settings" to permissions.writeSettings,
                    "DND Policy" to permissions.dndPolicy
                )
                itemsList.chunked(3).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        row.forEach { (name, ok) ->
                            StatusPill(
                                label = "${name.take(9)} ${if (ok) "OK" else "NO"}",
                                color = if (ok) EmeraldVerified else AmberWarning,
                                showDot = false
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onRequestRuntimePermissions,
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = OledBlack),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("REQUEST RUNTIME PERMISSIONS", style = MaterialTheme.typography.labelSmall) }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { onOpenSettingsPanel("ACCESSIBILITY") }, modifier = Modifier.weight(1f)) {
                        Text("A11Y", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(onClick = { onOpenSettingsPanel("NOTIFICATIONS") }, modifier = Modifier.weight(1f)) {
                        Text("NOTIF LISTENER", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(onClick = { onOpenSettingsPanel("OVERLAY") }, modifier = Modifier.weight(1f)) {
                        Text("OVERLAY", style = MaterialTheme.typography.labelSmall)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                    OutlinedButton(onClick = { onOpenSettingsPanel("WRITE_SETTINGS") }, modifier = Modifier.weight(1f)) {
                        Text("WRITE SET", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(onClick = { onOpenSettingsPanel("ASSISTANT") }, modifier = Modifier.weight(1f)) {
                        Text("DEFAULT ASST", style = MaterialTheme.typography.labelSmall)
                    }
                }
                Text(
                    "Deep links for Samsung Modes & Routines / NFC:\njarvis://voice • jarvis://vision • jarvis://briefing • jarvis://protocol?name=focus • jarvis://command?q=...",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    modifier = Modifier.padding(top = 10.dp)
                )
            }
        }

        // Transparent Android Platform Restrictions Card
        item(key = "restrictions_card") {
            GlassHudCard(modifier = Modifier.widthIn(max = 760.dp), borderColor = AmberWarning.copy(alpha = 0.6f)) {
                Text("Android Platform Restrictions (Transparency)", style = MaterialTheme.typography.titleSmall, color = AmberWarning)
                Text(
                    "• Background wake-word requires a visible foreground microphone notification; OEM battery policies may restrict screen-off hotwording.\n" +
                        "• Protected screens (banking, wallet, passwords, FLAG_SECURE) are strictly redacted and never logged or sent to cloud vision.\n" +
                        "• On Android 14–16 sideloaded APKs, enabling Accessibility may require tapping 'Allow restricted settings' in App Info first.\n" +
                        "• Direct calls, message drafts, note deletion, and sensitive smart-home locks/alarms always pause for explicit approval.\n" +
                        "• MediaProjection live screen sharing requires system consent once per session.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = TextPrimary, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
