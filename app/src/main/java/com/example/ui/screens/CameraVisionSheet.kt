package com.example.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.Display
import android.view.Surface
import androidx.activity.compose.BackHandler
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.components.GlassHudCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.AbyssNavy
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BorderCyan
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldVerified
import com.example.ui.theme.IceCyan
import com.example.ui.theme.OledBlack
import com.example.ui.theme.TextPrimary
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.roundToInt

/**
 * Mark VII Helmet Camera HUD:
 * - Live Video mode: CameraX ImageAnalysis streaming ~1 fps 640px JPEG frames to Gemini Live
 * - Snapshot mode: high-detail capture with quick prompts
 * - Rotating targeting reticle, visor brackets, live compass heading & pitch (DisplayManager remapped)
 */
@Composable
fun CameraVisionSheet(
    liveConnected: Boolean,
    latestReply: String,
    callouts: List<com.example.ai.VisionCallout> = emptyList(),
    onStartLiveVision: () -> Unit,
    onSendLiveFrame: (String) -> Unit,
    onAnalyzeSnapshot: (String, String) -> Unit,
    onClearCallouts: () -> Unit = {},
    onInterrupt: () -> Unit,
    onStopAndClose: () -> Unit
) {
    BackHandler { onStopAndClose() }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    var isLiveMode by remember { mutableStateOf(true) }
    var isFrozen by remember { mutableStateOf(false) }
    var torchOn by remember { mutableStateOf(false) }
    var useFrontCamera by remember { mutableStateOf(false) }
    var activeZoom by remember { mutableFloatStateOf(1f) }
    var minZoom by remember { mutableFloatStateOf(1f) }
    var maxZoom by remember { mutableFloatStateOf(5f) }
    var framesSent by remember { mutableIntStateOf(0) }
    var headingDeg by remember { mutableIntStateOf(0) }
    var pitchDeg by remember { mutableIntStateOf(0) }
    var pendingPrompt by remember { mutableStateOf("What's this?") }
    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }

    val latestLiveMode by rememberUpdatedState(isLiveMode)
    val latestFrozen by rememberUpdatedState(isFrozen)
    val latestLiveConnected by rememberUpdatedState(liveConnected)
    val latestOnFrame by rememberUpdatedState(onSendLiveFrame)
    val lastFrameSentMs = remember { AtomicLong(0L) }

    // Compass heading & pitch telemetry via TYPE_ROTATION_VECTOR remapped exclusively via DisplayManager
    DisposableEffect(context) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val displayManager = context.getSystemService(DisplayManager::class.java)
        val rotationSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val rotMatrix = FloatArray(9)
        val remapped = FloatArray(9)
        val orientation = FloatArray(3)

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (event.sensor.type != Sensor.TYPE_ROTATION_VECTOR) return
                SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                val rotation = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
                val (axisX, axisY) = when (rotation) {
                    Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
                    Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
                    Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
                    else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
                }
                SensorManager.remapCoordinateSystem(rotMatrix, axisX, axisY, remapped)
                SensorManager.getOrientation(remapped, orientation)
                val az = ((orientation[0] * 180.0 / PI) + 360.0) % 360.0
                val pt = (orientation[1] * 180.0 / PI)
                headingDeg = az.roundToInt()
                pitchDeg = pt.roundToInt()
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (rotationSensor != null) {
            sensorManager.registerListener(listener, rotationSensor, SensorManager.SENSOR_DELAY_UI)
        }
        onDispose {
            sensorManager?.unregisterListener(listener)
            analysisExecutor.shutdown()
        }
    }

    LaunchedEffect(isLiveMode) {
        if (isLiveMode && !liveConnected) {
            onStartLiveVision()
        }
    }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    LaunchedEffect(useFrontCamera, lifecycleOwner) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            val provider = runCatching { future.get() }.getOrNull() ?: return@addListener
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }
            val capture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .build()
            imageCaptureRef = capture

            val analyzer = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .apply {
                    setAnalyzer(analysisExecutor) { image ->
                        try {
                            if (latestLiveMode && !latestFrozen && latestLiveConnected) {
                                val now = System.currentTimeMillis()
                                if (now - lastFrameSentMs.get() >= 1000L) {
                                    lastFrameSentMs.set(now)
                                    val b64 = imageProxyToJpegBase64(image, targetWidth = 640, quality = 62)
                                    if (b64 != null) {
                                        latestOnFrame(b64)
                                        mainHandler.post { framesSent++ }
                                    }
                                }
                            }
                        } finally {
                            image.close()
                        }
                    }
                }

            val selector = if (useFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
            runCatching {
                provider.unbindAll()
                val cam = provider.bindToLifecycle(lifecycleOwner, selector, preview, capture, analyzer)
                cameraRef = cam
                val zs = cam.cameraInfo.zoomState.value
                minZoom = zs?.minZoomRatio ?: 1f
                maxZoom = zs?.maxZoomRatio ?: 5f
                activeZoom = activeZoom.coerceIn(minZoom, maxZoom)
                cam.cameraControl.setZoomRatio(activeZoom)
                cam.cameraControl.enableTorch(torchOn && !useFrontCamera)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    val captureSnapshot: (String) -> Unit = { prompt ->
        val cap = imageCaptureRef
        if (cap != null) {
            pendingPrompt = prompt
            cap.takePicture(
                analysisExecutor,
                object : ImageCapture.OnImageCapturedCallback() {
                    override fun onCaptureSuccess(image: ImageProxy) {
                        val b64 = imageProxyToJpegBase64(image, targetWidth = 1024, quality = 78)
                        image.close()
                        if (b64 != null) {
                            mainHandler.post { onAnalyzeSnapshot(prompt, b64) }
                        }
                    }

                    override fun onError(exception: ImageCaptureException) = Unit
                }
            )
        }
    }

    val transition = rememberInfiniteTransition(label = "reticle")
    val reticleRot by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(14000, easing = LinearEasing)),
        label = "reticle_spin"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBlack)
            .testTag("camera_vision_sheet")
    ) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
        )

        // Mark VII Helmet HUD Overlay Canvas
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h * 0.45f
            val r = minOf(w, h) * 0.21f
            val hudColor = if (isFrozen) AmberWarning else ElectricCyan

            // Subtle dark vignette frame
            val bracketLen = minOf(w, h) * 0.085f
            val m = 42f
            val stroke = 4f
            // Top-left bracket
            drawLine(hudColor, Offset(m, m + 90f), Offset(m + bracketLen, m + 90f), stroke, StrokeCap.Round)
            drawLine(hudColor, Offset(m, m + 90f), Offset(m, m + 90f + bracketLen), stroke, StrokeCap.Round)
            // Top-right bracket
            drawLine(hudColor, Offset(w - m, m + 90f), Offset(w - m - bracketLen, m + 90f), stroke, StrokeCap.Round)
            drawLine(hudColor, Offset(w - m, m + 90f), Offset(w - m, m + 90f + bracketLen), stroke, StrokeCap.Round)
            // Bottom-left bracket
            drawLine(hudColor, Offset(m, h - m - 260f), Offset(m + bracketLen, h - m - 260f), stroke, StrokeCap.Round)
            drawLine(hudColor, Offset(m, h - m - 260f), Offset(m, h - m - 260f - bracketLen), stroke, StrokeCap.Round)
            // Bottom-right bracket
            drawLine(hudColor, Offset(w - m, h - m - 260f), Offset(w - m - bracketLen, h - m - 260f), stroke, StrokeCap.Round)
            drawLine(hudColor, Offset(w - m, h - m - 260f), Offset(w - m, h - m - 260f - bracketLen), stroke, StrokeCap.Round)

            // Rotating targeting reticle
            rotate(reticleRot, pivot = Offset(cx, cy)) {
                val tl = Offset(cx - r, cy - r)
                val sz = Size(r * 2f, r * 2f)
                listOf(10f to 55f, 100f to 45f, 190f to 55f, 280f to 45f).forEach { (s, sw) ->
                    drawArc(hudColor.copy(alpha = 0.78f), s, sw, false, tl, sz, style = Stroke(3f, cap = StrokeCap.Round))
                }
            }
            drawCircle(hudColor.copy(alpha = 0.45f), r * 0.55f, Offset(cx, cy), style = Stroke(1.8f))
            drawLine(hudColor, Offset(cx - 18f, cy), Offset(cx + 18f, cy), 2f)
            drawLine(hudColor, Offset(cx, cy - 18f), Offset(cx, cy + 18f), 2f)

            // Holographic targeting callouts returned by highlight_target
            val nowMs = System.currentTimeMillis()
            callouts.filterNot { it.isExpired(nowMs) }.forEach { c ->
                val tx = c.xNorm * w
                val ty = c.yNorm * h
                drawCircle(EmeraldVerified.copy(alpha = 0.22f), 46f, Offset(tx, ty))
                drawCircle(EmeraldVerified, 46f, Offset(tx, ty), style = Stroke(3.2f))
                drawCircle(IceCyan, 8f, Offset(tx, ty))
                drawLine(EmeraldVerified, Offset(tx + 34f, ty - 34f), Offset(tx + 96f, ty - 66f), 2.5f)
                drawLine(EmeraldVerified, Offset(tx + 96f, ty - 66f), Offset(tx + 170f, ty - 66f), 2.5f)
            }
        }

        // Crisp Compose text badges matching Canvas callout leader lines
        val activeCallouts = callouts.filterNot { it.isExpired() }
        if (activeCallouts.isNotEmpty()) {
            androidx.compose.foundation.layout.BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val maxW = maxWidth
                val maxH = maxHeight
                activeCallouts.forEach { c ->
                    Surface(
                        onClick = onClearCallouts,
                        shape = RoundedCornerShape(8.dp),
                        color = AbyssNavy.copy(alpha = 0.9f),
                        border = BorderStroke(1.dp, EmeraldVerified),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(
                                start = (maxW * c.xNorm).coerceIn(12.dp, (maxW - 140.dp).coerceAtLeast(12.dp)),
                                top = (maxH * c.yNorm - 42.dp).coerceIn(96.dp, (maxH - 220.dp).coerceAtLeast(96.dp))
                            )
                    ) {
                        Text(
                            text = c.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldVerified,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        // Top Telemetry Bar
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusPill(
                        label = when {
                            isFrozen -> "HOLD / FROZEN"
                            isLiveMode && liveConnected -> "LIVE • ${framesSent}F"
                            isLiveMode -> "LINKING..."
                            else -> "SNAPSHOT"
                        },
                        color = when {
                            isFrozen -> AmberWarning
                            isLiveMode && liveConnected -> EmeraldVerified
                            else -> ElectricCyan
                        }
                    )
                    StatusPill(
                        label = "HDG ${headingDeg}°  PIT ${pitchDeg}°",
                        color = IceCyan,
                        showDot = false
                    )
                }
                IconButton(
                    onClick = onStopAndClose,
                    modifier = Modifier.testTag("camera_close_btn")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close vision HUD", tint = TextPrimary)
                }
            }

            // Mode toggle row
            Row(
                modifier = Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    onClick = { isLiveMode = true },
                    shape = RoundedCornerShape(50),
                    color = if (isLiveMode) ElectricCyan.copy(alpha = 0.25f) else AbyssNavy.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, if (isLiveMode) ElectricCyan else BorderCyan)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Videocam, contentDescription = null, tint = IceCyan, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("LIVE VIDEO", style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                    }
                }
                Surface(
                    onClick = { isLiveMode = false },
                    shape = RoundedCornerShape(50),
                    color = if (!isLiveMode) ElectricCyan.copy(alpha = 0.25f) else AbyssNavy.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, if (!isLiveMode) ElectricCyan else BorderCyan)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.PhotoCamera, contentDescription = null, tint = IceCyan, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("SNAPSHOT", style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                    }
                }
            }
        }

        // Bottom Controls
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (latestReply.isNotBlank()) {
                GlassHudCard(containerColor = AbyssNavy.copy(alpha = 0.85f)) {
                    Text(
                        text = latestReply,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary,
                        maxLines = 4
                    )
                }
            }

            // Zoom pills clamped to camera zoomState
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(0.5f, 1f, 2f, 5f).forEach { target ->
                    val clamped = target.coerceIn(minZoom, maxZoom)
                    val selected = kotlin.math.abs(activeZoom - clamped) < 0.15f && (target >= minZoom || minZoom >= 0.9f && target == 1f)
                    Surface(
                        onClick = {
                            activeZoom = clamped
                            cameraRef?.cameraControl?.setZoomRatio(clamped)
                        },
                        shape = RoundedCornerShape(50),
                        color = if (selected) ElectricCyan.copy(alpha = 0.30f) else AbyssNavy.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, if (selected) ElectricCyan else BorderCyan),
                        modifier = Modifier.padding(horizontal = 4.dp)
                    ) {
                        Text(
                            text = if (target < 1f) "0.5x" else "${target.toInt()}x",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) IceCyan else TextPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            if (!isLiveMode) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("What's this?", "Read this", "Spot the error").forEach { prompt ->
                            OutlinedButton(
                                onClick = { captureSnapshot(prompt) },
                                border = BorderStroke(1.dp, ElectricCyan),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = AbyssNavy.copy(alpha = 0.78f),
                                    contentColor = IceCyan
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(prompt, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                captureSnapshot("Scan any QR code, barcode, Wi-Fi code, URL, or tracking number visible and return the exact decoded value cleanly.")
                            },
                            border = BorderStroke(1.dp, EmeraldVerified),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = AbyssNavy.copy(alpha = 0.82f),
                                contentColor = EmeraldVerified
                            ),
                            modifier = Modifier.weight(1f).testTag("camera_scan_qr_btn")
                        ) {
                            Text("SCAN QR / BARCODE", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                captureSnapshot("Extract all text, totals, dates, contact details, or action items (OCR) accurately from this receipt, card, or whiteboard.")
                            },
                            border = BorderStroke(1.dp, AmberWarning),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = AbyssNavy.copy(alpha = 0.82f),
                                contentColor = AmberWarning
                            ),
                            modifier = Modifier.weight(1f).testTag("camera_ocr_btn")
                        ) {
                            Text("OCR / RECEIPT", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                }
            }

            // Action strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        torchOn = !torchOn
                        cameraRef?.cameraControl?.enableTorch(torchOn && !useFrontCamera)
                    }
                ) {
                    Icon(
                        if (torchOn) Icons.Default.FlashOn else Icons.Default.FlashOff,
                        contentDescription = "Toggle torch",
                        tint = if (torchOn) AmberWarning else TextPrimary
                    )
                }
                IconButton(onClick = { useFrontCamera = !useFrontCamera }) {
                    Icon(Icons.Default.Cameraswitch, contentDescription = "Flip camera", tint = TextPrimary)
                }
                if (isLiveMode) {
                    OutlinedButton(
                        onClick = { isFrozen = !isFrozen },
                        border = BorderStroke(1.dp, if (isFrozen) AmberWarning else ElectricCyan),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = AbyssNavy.copy(alpha = 0.8f),
                            contentColor = if (isFrozen) AmberWarning else IceCyan
                        )
                    ) {
                        Icon(
                            if (isFrozen) Icons.Default.PlayArrow else Icons.Default.Pause,
                            contentDescription = "Hold or Resume",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (isFrozen) "RESUME" else "HOLD", style = MaterialTheme.typography.labelSmall)
                    }
                    IconButton(onClick = onInterrupt) {
                        Icon(Icons.Default.GraphicEq, contentDescription = "Interrupt Jarvis", tint = AmberWarning)
                    }
                } else {
                    Button(
                        onClick = { captureSnapshot(pendingPrompt) },
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = OledBlack)
                    ) {
                        Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("CAPTURE", style = MaterialTheme.typography.labelLarge)
                    }
                }
                Button(
                    onClick = onStopAndClose,
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert, contentColor = OledBlack)
                ) {
                    Icon(Icons.Default.Stop, contentDescription = "Stop", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("STOP", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

private fun imageProxyToJpegBase64(image: ImageProxy, targetWidth: Int, quality: Int): String? {
    return runCatching {
        val rawBitmap = if (image.format == ImageFormat.JPEG) {
            val buf = image.planes[0].buffer
            val bytes = ByteArray(buf.remaining())
            buf.get(bytes)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } else {
            yuvToBitmap(image)
        } ?: return null

        val rot = image.imageInfo.rotationDegrees
        val rotated = if (rot != 0) {
            val m = Matrix().apply { postRotate(rot.toFloat()) }
            Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, m, true).also {
                if (it !== rawBitmap) rawBitmap.recycle()
            }
        } else rawBitmap

        val scale = if (rotated.width > targetWidth) targetWidth.toFloat() / rotated.width else 1f
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                rotated,
                targetWidth,
                (rotated.height * scale).toInt().coerceAtLeast(1),
                true
            ).also { if (it !== rotated) rotated.recycle() }
        } else rotated

        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        scaled.recycle()
        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }.getOrNull()
}

private fun yuvToBitmap(image: ImageProxy): Bitmap? {
    val yBuffer = image.planes[0].buffer
    val uBuffer = image.planes[1].buffer
    val vBuffer = image.planes[2].buffer
    val ySize = yBuffer.remaining()
    val uSize = uBuffer.remaining()
    val vSize = vBuffer.remaining()
    val nv21 = ByteArray(ySize + uSize + vSize)
    yBuffer.get(nv21, 0, ySize)
    vBuffer.get(nv21, ySize, vSize)
    uBuffer.get(nv21, ySize + vSize, uSize)
    val yuv = YuvImage(nv21, ImageFormat.NV21, image.width, image.height, null)
    val out = ByteArrayOutputStream()
    yuv.compressToJpeg(Rect(0, 0, image.width, image.height), 72, out)
    val bytes = out.toByteArray()
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
}
