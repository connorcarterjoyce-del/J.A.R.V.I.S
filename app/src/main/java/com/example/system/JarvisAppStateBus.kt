package com.example.system

import com.example.ai.ConfirmationRequest
import com.example.ai.VisionCallout
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

enum class JarvisRuntimeMode {
    STANDBY, LISTENING, THINKING, EXECUTING, SPEAKING, LIVE_VOICE, LIVE_CAMERA, LIVE_SCREEN, PAUSED, AWAITING_APPROVAL, ERROR
}

sealed interface JarvisExternalEvent {
    data object TriggerVoice : JarvisExternalEvent
    data object TriggerVision : JarvisExternalEvent
    data object TriggerBriefing : JarvisExternalEvent
    data class RunProtocol(val name: String) : JarvisExternalEvent
    data class RunCommand(val query: String) : JarvisExternalEvent
    data object TogglePause : JarvisExternalEvent
    data object EmergencyStop : JarvisExternalEvent
    data class ResolveConfirmation(val id: String, val approved: Boolean) : JarvisExternalEvent
    data object StopScreenCapture : JarvisExternalEvent
    data object OpenDeskHud : JarvisExternalEvent
    data object OpenDrivingHud : JarvisExternalEvent
    data class WakeWordDetected(val phrase: String) : JarvisExternalEvent
}

/**
 * Process-local event & status bus bridging foreground services, Accessibility,
 * Floating Orb, Quick Settings Tile, Widget, and JarvisViewModel.
 */
object JarvisAppStateBus {
    private val _mode = MutableStateFlow(JarvisRuntimeMode.STANDBY)
    val mode: StateFlow<JarvisRuntimeMode> = _mode.asStateFlow()

    private val _statusLine = MutableStateFlow("STANDBY • READY")
    val statusLine: StateFlow<String> = _statusLine.asStateFlow()

    private val _pendingConfirmation = MutableStateFlow<ConfirmationRequest?>(null)
    val pendingConfirmation: StateFlow<ConfirmationRequest?> = _pendingConfirmation.asStateFlow()

    private val _screenCaptureActive = MutableStateFlow(false)
    val screenCaptureActive: StateFlow<Boolean> = _screenCaptureActive.asStateFlow()

    private val _wakeWordServiceActive = MutableStateFlow(false)
    val wakeWordServiceActive: StateFlow<Boolean> = _wakeWordServiceActive.asStateFlow()

    private val _visionCallouts = MutableStateFlow<List<VisionCallout>>(emptyList())
    val visionCallouts: StateFlow<List<VisionCallout>> = _visionCallouts.asStateFlow()

    private val _events = MutableSharedFlow<JarvisExternalEvent>(extraBufferCapacity = 32)
    val events: SharedFlow<JarvisExternalEvent> = _events.asSharedFlow()

    @Volatile
    var onVideoFrameCallback: ((String) -> Unit)? = null

    fun setMode(mode: JarvisRuntimeMode, status: String) {
        _mode.value = mode
        _statusLine.value = status
    }

    fun setPendingConfirmation(req: ConfirmationRequest?) {
        _pendingConfirmation.value = req
    }

    fun setScreenCaptureActive(active: Boolean) {
        _screenCaptureActive.value = active
    }

    fun setWakeWordActive(active: Boolean) {
        _wakeWordServiceActive.value = active
    }

    fun addVisionCallout(callout: VisionCallout) {
        val now = System.currentTimeMillis()
        val kept = _visionCallouts.value.filterNot { it.isExpired(now) }.takeLast(5)
        _visionCallouts.value = kept + callout
    }

    fun clearVisionCallouts() {
        _visionCallouts.value = emptyList()
    }

    fun emit(event: JarvisExternalEvent) {
        _events.tryEmit(event)
    }
}
