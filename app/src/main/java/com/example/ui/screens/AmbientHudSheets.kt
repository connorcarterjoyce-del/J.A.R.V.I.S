package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.automation.DeviceContextSnapshot
import com.example.data.NotificationEntity
import com.example.system.JarvisRuntimeMode
import com.example.ui.components.ArcReactorCore
import com.example.ui.components.GlassHudCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BorderCyan
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldVerified
import com.example.ui.theme.IceCyan
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.OledBlack
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * OLED burn-in-safe bedside/desk clock HUD with live weather, battery, next event,
 * latest notification, and periodic pixel drift. Keeps the screen on while docked.
 */
@Composable
fun DeskHudSheet(
    runtimeMode: JarvisRuntimeMode,
    amplitude: Float,
    contextSnapshot: DeviceContextSnapshot?,
    latestNotification: NotificationEntity?,
    onVoice: () -> Unit,
    onBriefing: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler { onClose() }
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? android.app.Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    var driftTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(15_000L)
            driftTick = (driftTick + 1) % 4
        }
    }
    val driftTarget = when (driftTick) {
        0 -> IntOffset(0, 0)
        1 -> IntOffset(6, 4)
        2 -> IntOffset(-6, 6)
        else -> IntOffset(4, -5)
    }
    val drift by animateIntOffsetAsState(targetValue = driftTarget, label = "oled_drift")
    val clockFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val dateFmt = remember { SimpleDateFormat("EEEE • d MMMM", Locale.getDefault()) }
    val eventFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBlack)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("desk_hud_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .offset { drift }
                .padding(horizontal = 22.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill("AMBIENT DESK HUD", ElectricCyan)
                StatusPill(
                    label = contextSnapshot?.let {
                        "${it.batteryPercent}%${if (it.isCharging) " CHG" else ""}"
                    } ?: "STANDBY",
                    color = EmeraldVerified
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = clockFmt.format(Date(nowMs)),
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 68.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = IceCyan
                )
                Text(
                    text = dateFmt.format(Date(nowMs)).uppercase(Locale.getDefault()),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextMuted
                )
                Spacer(Modifier.height(14.dp))
                ArcReactorCore(
                    mode = runtimeMode,
                    amplitude = amplitude,
                    onClick = onVoice,
                    sizeDp = 152.dp
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                contextSnapshot?.weather?.let { w ->
                    GlassHudCard(borderColor = BorderCyan.copy(alpha = 0.45f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.WbSunny, contentDescription = null, tint = AmberWarning, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "${w.locationName}  •  ${"%.1f".format(w.temperatureC)}°C  •  ${w.condition}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary
                            )
                        }
                    }
                }
                contextSnapshot?.upcomingEvents?.firstOrNull()?.let { ev ->
                    GlassHudCard(borderColor = if (ev.hasConflict) AmberWarning else BorderCyan.copy(alpha = 0.45f)) {
                        Text(
                            "NEXT: ${eventFmt.format(Date(ev.startMs))} — ${ev.title}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (ev.hasConflict) AmberWarning else IceCyan,
                            maxLines = 1
                        )
                    }
                }
                latestNotification?.let { n ->
                    GlassHudCard(borderColor = BorderCyan.copy(alpha = 0.35f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Notifications, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "${n.appLabel}: ${n.title}",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onVoice,
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = OledBlack),
                        modifier = Modifier.weight(1f).height(52.dp)
                    ) {
                        Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("TALK", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = onBriefing,
                        border = BorderStroke(1.dp, EmeraldVerified),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = EmeraldVerified),
                        modifier = Modifier.weight(1f).height(52.dp)
                    ) {
                        Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("BRIEF", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = onClose,
                        border = BorderStroke(1.dp, BorderCyan),
                        modifier = Modifier.height(52.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Exit Desk HUD", tint = TextPrimary)
                    }
                }
            }
        }
    }
}

/**
 * High-contrast hands-free Driving HUD with oversized touch targets (>= 68.dp),
 * live GPS speed readout (when location permission granted), and quick voice alert readout.
 */
@SuppressLint("MissingPermission")
@Composable
fun DrivingHudSheet(
    runtimeMode: JarvisRuntimeMode,
    amplitude: Float,
    contextSnapshot: DeviceContextSnapshot?,
    loopPaused: Boolean,
    onVoice: () -> Unit,
    onReadAlerts: () -> Unit,
    onTogglePause: () -> Unit,
    onEmergencyStop: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler { onClose() }
    val context = LocalContext.current
    val view = LocalView.current
    var speedKmh by remember { mutableStateOf<Int?>(null) }

    DisposableEffect(view) {
        val window = (view.context as? android.app.Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val hasFine = ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (location.hasSpeed()) {
                    speedKmh = (location.speed * 3.6f).toInt().coerceAtLeast(0)
                }
            }
        }
        if (hasFine && lm != null) {
            runCatching {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1500L, 2f, listener)
            }
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            runCatching { lm?.removeUpdates(listener) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBlack)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(18.dp)
            .testTag("driving_hud_sheet"),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.DirectionsCar, contentDescription = null, tint = AmberWarning)
                Text("DRIVING HUD", style = MaterialTheme.typography.titleMedium, color = AmberWarning)
            }
            OutlinedButton(onClick = onClose, border = BorderStroke(1.dp, BorderCyan)) {
                Icon(Icons.Default.Close, contentDescription = "Exit Driving HUD", tint = TextPrimary)
                Spacer(Modifier.width(4.dp))
                Text("EXIT", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = speedKmh?.toString() ?: "--",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 84.sp,
                fontWeight = FontWeight.Bold,
                color = IceCyan
            )
            Text(
                text = if (speedKmh != null) "KM/H  •  LIVE GPS" else "KM/H  •  EYES ON THE ROAD",
                style = MaterialTheme.typography.labelMedium,
                color = TextMuted
            )
            Spacer(Modifier.height(10.dp))
            ArcReactorCore(
                mode = runtimeMode,
                amplitude = amplitude,
                onClick = onVoice,
                sizeDp = 126.dp
            )
            contextSnapshot?.upcomingEvents?.firstOrNull()?.let { ev ->
                Spacer(Modifier.height(8.dp))
                StatusPill("NEXT: ${ev.title.take(28)}", AmberWarning, showDot = false)
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = onVoice,
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = OledBlack),
                modifier = Modifier.fillMaxWidth().height(84.dp)
            ) {
                Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(32.dp))
                Spacer(Modifier.width(12.dp))
                Text("SPEAK TO JARVIS", style = MaterialTheme.typography.titleMedium)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onReadAlerts,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.5.dp, EmeraldVerified),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = EmeraldVerified),
                    modifier = Modifier.weight(1f).height(68.dp)
                ) {
                    Icon(Icons.Default.Notifications, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("READ ALERTS", style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = onTogglePause,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.5.dp, AmberWarning),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AmberWarning),
                    modifier = Modifier.weight(1f).height(68.dp)
                ) {
                    Icon(
                        if (loopPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (loopPaused) "RESUME" else "PAUSE", style = MaterialTheme.typography.labelLarge)
                }
            }
            Button(
                onClick = onEmergencyStop,
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert, contentColor = OledBlack),
                modifier = Modifier.fillMaxWidth().height(60.dp)
            ) {
                Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text("EMERGENCY STOP", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
