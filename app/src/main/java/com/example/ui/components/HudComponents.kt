package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ai.AgentStep
import com.example.ai.ConfirmationRequest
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
fun GlassHudCard(
    modifier: Modifier = Modifier,
    borderColor: Color = BorderCyan,
    containerColor: Color = DeepPanel.copy(alpha = 0.88f),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            content = content
        )
    }
}

@Composable
fun StatusPill(
    label: String,
    color: Color = ElectricCyan,
    modifier: Modifier = Modifier,
    showDot: Boolean = true
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        if (showDot) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1
        )
    }
}

@Composable
fun QuickActionChip(
    label: String,
    icon: ImageVector,
    active: Boolean = false,
    accent: Color = ElectricCyan,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (active) accent.copy(alpha = 0.22f) else AbyssNavy,
        border = BorderStroke(1.dp, if (active) accent else BorderCyan.copy(alpha = 0.55f)),
        modifier = modifier.testTag(testTag)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) accent else IceCyan,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (active) accent else TextPrimary,
                maxLines = 1,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

@Composable
fun ConfirmationGateBanner(
    request: ConfirmationRequest,
    onApprove: () -> Unit,
    onDeny: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassHudCard(
        modifier = modifier.testTag("confirmation_gate_banner"),
        borderColor = AmberWarning,
        containerColor = Color(0xFF1F1606)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Shield, contentDescription = "Confirmation required", tint = AmberWarning, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("CONFIRMATION REQUIRED", style = MaterialTheme.typography.labelMedium, color = AmberWarning)
        }
        Text(
            text = request.title,
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
            modifier = Modifier.padding(top = 6.dp)
        )
        Text(
            text = request.detail,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary.copy(alpha = 0.9f),
            modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onApprove,
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldVerified, contentColor = OledBlack),
                modifier = Modifier.weight(1f).testTag("confirm_approve_btn")
            ) {
                Text("APPROVE", style = MaterialTheme.typography.labelLarge)
            }
            OutlinedButton(
                onClick = onDeny,
                border = BorderStroke(1.dp, CrimsonAlert),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonAlert),
                modifier = Modifier.weight(1f).testTag("confirm_deny_btn")
            ) {
                Text("DENY", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
fun LiveTaskTraceCard(
    steps: List<AgentStep>,
    paused: Boolean,
    onTogglePause: () -> Unit,
    onEmergencyStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassHudCard(
        modifier = modifier.testTag("live_task_trace_card"),
        borderColor = if (paused) AmberWarning else ElectricCyan
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            StatusPill(
                label = if (paused) "PAUSED" else "AUTONOMOUS LOOP",
                color = if (paused) AmberWarning else ElectricCyan
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = onTogglePause,
                    border = BorderStroke(1.dp, AmberWarning),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AmberWarning),
                    modifier = Modifier.testTag("loop_pause_btn")
                ) {
                    Icon(
                        if (paused) Icons.Default.PlayArrow else Icons.Default.Pause,
                        contentDescription = if (paused) "Resume" else "Pause",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (paused) "RESUME" else "PAUSE", style = MaterialTheme.typography.labelSmall)
                }
                Button(
                    onClick = onEmergencyStop,
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert, contentColor = OledBlack),
                    modifier = Modifier.testTag("loop_stop_btn")
                ) {
                    Icon(Icons.Default.Stop, contentDescription = "Emergency Stop", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("STOP", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(top = 10.dp)
        ) {
            steps.takeLast(5).forEach { step ->
                val tone = when (step.status) {
                    "OK" -> EmeraldVerified
                    "WARN" -> AmberWarning
                    "ERROR" -> CrimsonAlert
                    else -> IceCyan
                }
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        text = "[${step.index}:${step.phase}]",
                        style = MaterialTheme.typography.labelSmall,
                        color = tone,
                        modifier = Modifier.width(92.dp)
                    )
                    Text(
                        text = step.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (step.status == "ERROR") CrimsonAlert else TextMuted,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
