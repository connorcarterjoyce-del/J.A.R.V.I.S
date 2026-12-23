package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.ai.DiscoveredModel
import com.example.automation.PermissionsSnapshot
import com.example.system.JarvisRuntimeMode
import com.example.ui.components.ArcReactorCore
import com.example.ui.components.GlassHudCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.BorderCyan
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldVerified
import com.example.ui.theme.IceCyan
import com.example.ui.theme.OledBlack
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary

@Composable
fun OnboardingScreen(
    discoveredModels: List<DiscoveredModel>,
    discoveryStatus: String,
    activeVoiceLabel: String,
    permissions: PermissionsSnapshot,
    onSaveKeyAndDiscover: (String) -> Unit,
    onTestVoice: () -> Unit,
    onRequestCorePermissions: () -> Unit,
    onOpenSettingsPanel: (String) -> Unit,
    onComplete: () -> Unit
) {
    var step by remember { mutableIntStateOf(0) }
    var apiKey by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBlack)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ArcReactorCore(
            mode = JarvisRuntimeMode.STANDBY,
            amplitude = 0.2f,
            onClick = { onTestVoice() },
            sizeDp = 128.dp
        )
        Text(
            text = "J.A.R.V.I.S.",
            style = MaterialTheme.typography.displaySmall,
            color = ElectricCyan,
            modifier = Modifier.padding(top = 8.dp)
        )
        Text(
            text = "STEP ${step + 1} OF 4 • INITIALISATION",
            style = MaterialTheme.typography.labelMedium,
            color = TextMuted,
            modifier = Modifier.padding(top = 4.dp, bottom = 18.dp)
        )

        when (step) {
            0 -> GlassHudCard {
                Text("1. Encrypted Gemini Vault", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text(
                    "Your Gemini API key is encrypted on-device with AndroidKeyStore AES-256-GCM. Jarvis dynamically discovers available text and Live models directly from Google's v1beta API — zero hardcoded model IDs.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    modifier = Modifier.padding(top = 6.dp, bottom = 12.dp)
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("Gemini API Key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth().testTag("onboarding_api_key_input")
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { onSaveKeyAndDiscover(apiKey) },
                    enabled = apiKey.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = OledBlack),
                    modifier = Modifier.fillMaxWidth().testTag("onboarding_discover_btn")
                ) {
                    Text("VAULT KEY & DISCOVER MODELS", style = MaterialTheme.typography.labelLarge)
                }
                if (discoveryStatus.isNotBlank()) {
                    Text(
                        discoveryStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (discoveredModels.isNotEmpty()) EmeraldVerified else IceCyan,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }

            1 -> GlassHudCard {
                Text("2. British Voice Calibration", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text(
                    "Jarvis always pronounces his name naturally as \"Jarvis\". By default he uses Gemini Live audio, optional ElevenLabs British studio TTS, or local UK male Android TTS.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    modifier = Modifier.padding(top = 6.dp, bottom = 10.dp)
                )
                StatusPill(label = activeVoiceLabel, color = IceCyan)
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onTestVoice,
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = OledBlack),
                    modifier = Modifier.fillMaxWidth().testTag("onboarding_voice_test_btn")
                ) {
                    Text("CALIBRATE VOICE", style = MaterialTheme.typography.labelLarge)
                }
            }

            2 -> GlassHudCard {
                Text("3. Core Permissions Hub", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text(
                    "Grant only what you need. Banking, wallet, password fields, and FLAG_SECURE windows remain strictly excluded.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    modifier = Modifier.padding(top = 6.dp, bottom = 10.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    StatusPill("MIC ${if (permissions.microphone) "ON" else "OFF"}", if (permissions.microphone) EmeraldVerified else TextMuted)
                    StatusPill("CAM ${if (permissions.camera) "ON" else "OFF"}", if (permissions.camera) EmeraldVerified else TextMuted)
                    StatusPill("A11Y ${if (permissions.accessibility) "ON" else "OFF"}", if (permissions.accessibility) EmeraldVerified else TextMuted)
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onRequestCorePermissions,
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = OledBlack),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("GRANT MIC / CAMERA / NOTIFS", style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onOpenSettingsPanel("ACCESSIBILITY") },
                        border = BorderStroke(1.dp, BorderCyan),
                        modifier = Modifier.weight(1f)
                    ) { Text("ACCESSIBILITY", style = MaterialTheme.typography.labelSmall) }
                    OutlinedButton(
                        onClick = { onOpenSettingsPanel("OVERLAY") },
                        border = BorderStroke(1.dp, BorderCyan),
                        modifier = Modifier.weight(1f)
                    ) { Text("OVERLAY ORB", style = MaterialTheme.typography.labelSmall) }
                }
            }

            else -> GlassHudCard {
                Text("4. Ready for Deployment", style = MaterialTheme.typography.titleMedium, color = EmeraldVerified)
                Text(
                    "Note on Android platform limits: background wake-word requires a foreground notification, sideloaded Accessibility on Android 14–16 may require 'Allow restricted settings', and live screen share requires one consent tap per session.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    modifier = Modifier.padding(top = 6.dp, bottom = 12.dp)
                )
                Button(
                    onClick = onComplete,
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldVerified, contentColor = OledBlack),
                    modifier = Modifier.fillMaxWidth().testTag("onboarding_enter_hud_btn")
                ) {
                    Text("ENTER HUD", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            OutlinedButton(
                onClick = { if (step > 0) step-- else onComplete() },
                border = BorderStroke(1.dp, BorderCyan)
            ) {
                Text(if (step > 0) "BACK" else "SKIP TO HUD", style = MaterialTheme.typography.labelLarge)
            }
            if (step < 3) {
                Button(
                    onClick = { step++ },
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = OledBlack),
                    modifier = Modifier.width(130.dp)
                ) {
                    Text("NEXT", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
