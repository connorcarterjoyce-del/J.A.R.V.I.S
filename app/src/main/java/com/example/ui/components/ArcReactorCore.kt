package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.system.JarvisRuntimeMode
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldVerified
import com.example.ui.theme.IceCyan
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun ArcReactorCore(
    mode: JarvisRuntimeMode,
    amplitude: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    sizeDp: Dp = 188.dp
) {
    val accent = when (mode) {
        JarvisRuntimeMode.AWAITING_APPROVAL, JarvisRuntimeMode.PAUSED -> AmberWarning
        JarvisRuntimeMode.ERROR -> CrimsonAlert
        JarvisRuntimeMode.SPEAKING, JarvisRuntimeMode.LIVE_CAMERA, JarvisRuntimeMode.LIVE_SCREEN -> EmeraldVerified
        else -> ElectricCyan
    }
    val secondary = if (accent == ElectricCyan) IceCyan else accent.copy(alpha = 0.7f)
    val speedFactor = when (mode) {
        JarvisRuntimeMode.THINKING, JarvisRuntimeMode.EXECUTING -> 0.48f
        JarvisRuntimeMode.LISTENING, JarvisRuntimeMode.LIVE_VOICE, JarvisRuntimeMode.SPEAKING -> 0.65f
        else -> 1.0f
    }

    val transition = rememberInfiniteTransition(label = "arc_reactor")
    val outerAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween((18000 * speedFactor).toInt(), easing = LinearEasing)
        ),
        label = "outer_rot"
    )
    val midAngle by transition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween((11000 * speedFactor).toInt(), easing = LinearEasing)
        ),
        label = "mid_rot"
    )
    val innerAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween((7000 * speedFactor).toInt(), easing = LinearEasing)
        ),
        label = "inner_rot"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600),
            repeatMode = RepeatMode.Reverse
        ),
        label = "core_pulse"
    )

    val reactiveScale = (pulse + amplitude * 0.22f).coerceIn(0.82f, 1.24f)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(sizeDp)
            .testTag("arc_reactor_core")
            .semantics { contentDescription = "Jarvis Core, tap to talk or stop" }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val minSide = size.minDimension
            val center = Offset(size.width / 2f, size.height / 2f)
            val rOuter = minSide * 0.48f
            val rMid = minSide * 0.37f
            val rInner = minSide * 0.25f

            // Ambient radial energy halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.32f), accent.copy(alpha = 0.08f), Color.Transparent),
                    center = center,
                    radius = rOuter * 1.15f * reactiveScale
                ),
                radius = rOuter * 1.1f,
                center = center
            )

            // Outer tick ring
            rotate(outerAngle, pivot = center) {
                for (i in 0 until 36) {
                    val rad = (i * 10.0) * PI / 180.0
                    val isMajor = i % 3 == 0
                    val startR = if (isMajor) rOuter - minSide * 0.055f else rOuter - minSide * 0.03f
                    val p1 = Offset(center.x + (cos(rad) * startR).toFloat(), center.y + (sin(rad) * startR).toFloat())
                    val p2 = Offset(center.x + (cos(rad) * rOuter).toFloat(), center.y + (sin(rad) * rOuter).toFloat())
                    drawLine(
                        color = accent.copy(alpha = if (isMajor) 0.9f else 0.35f),
                        start = p1,
                        end = p2,
                        strokeWidth = if (isMajor) 3.2f else 1.6f,
                        cap = StrokeCap.Round
                    )
                }
            }

            // Segmented mid holographic arc ring
            rotate(midAngle, pivot = center) {
                val topLeft = Offset(center.x - rMid, center.y - rMid)
                val arcSize = Size(rMid * 2f, rMid * 2f)
                listOf(0f to 62f, 92f to 48f, 175f to 78f, 280f to 55f).forEach { (start, sweep) ->
                    drawArc(
                        color = secondary.copy(alpha = 0.85f),
                        startAngle = start,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = minSide * 0.022f, cap = StrokeCap.Round)
                    )
                }
            }

            // Inner fast arc ring
            rotate(innerAngle, pivot = center) {
                val topLeft = Offset(center.x - rInner, center.y - rInner)
                val arcSize = Size(rInner * 2f, rInner * 2f)
                listOf(15f to 105f, 145f to 85f, 255f to 80f).forEach { (start, sweep) ->
                    drawArc(
                        color = accent,
                        startAngle = start,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = minSide * 0.016f, cap = StrokeCap.Round)
                    )
                }
            }

            // Central core glow & crisp ring
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.92f), secondary, accent.copy(alpha = 0.25f), Color.Transparent),
                    center = center,
                    radius = minSide * 0.19f * reactiveScale
                ),
                radius = minSide * 0.19f * reactiveScale,
                center = center
            )
            drawCircle(
                color = accent,
                radius = minSide * 0.135f * reactiveScale,
                center = center,
                style = Stroke(width = 3f)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.95f),
                radius = minSide * 0.058f * reactiveScale,
                center = center
            )
        }
    }
}

@Composable
fun AudioWaveformVisualizer(
    amplitude: Float,
    active: Boolean,
    color: Color = ElectricCyan,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "waveform")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)),
        label = "wave_phase"
    )
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
    ) {
        val bars = 32
        val gap = size.width / bars
        val barWidth = (gap * 0.52f).coerceAtLeast(3f)
        val centerY = size.height / 2f
        val baseAmp = if (active) (0.28f + amplitude * 0.72f).coerceIn(0.22f, 1f) else 0.08f
        for (i in 0 until bars) {
            val norm = (i.toFloat() / (bars - 1)) * 2f - 1f
            val envelope = (1f - norm * norm * 0.85f).coerceAtLeast(0.15f)
            val ripple = if (active) {
                (0.45f + 0.55f * abs(sin(phase + i * 0.45f)))
            } else {
                0.35f + 0.2f * abs(sin(phase * 0.5f + i * 0.35f))
            }
            val barH = (size.height * baseAmp * envelope * ripple).coerceIn(4f, size.height)
            drawRoundRect(
                color = color.copy(alpha = if (active) 0.88f else 0.38f),
                topLeft = Offset(i * gap + (gap - barWidth) / 2f, centerY - barH / 2f),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}
