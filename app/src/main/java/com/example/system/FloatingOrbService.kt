package com.example.system

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Floating draggable holographic arc reactor orb + expanded translucent HUD card
 * (OK/DENY, PAUSE/RESUME, STOP) + pass-through FLAG_NOT_TOUCHABLE screen-edge bezel glow.
 */
class FloatingOrbService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var windowManager: WindowManager? = null
    private var orbView: LinearLayout? = null
    private var bezelGlowView: View? = null
    private var orbParams: WindowManager.LayoutParams? = null
    private var expanded = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        val notif = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
        if (Settings.canDrawOverlays(this) && orbView == null) {
            windowManager = getSystemService(WINDOW_SERVICE) as? WindowManager
            attachBezelGlow()
            attachOrb()
            observeState()
        } else if (!Settings.canDrawOverlays(this)) {
            stopSelf()
        }
        return START_STICKY
    }

    private fun overlayType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    private fun attachBezelGlow() {
        val view = View(this).apply {
            background = createBezelBorder(Color.parseColor("#00D4FF"), 0)
            visibility = View.GONE
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        runCatching {
            windowManager?.addView(view, params)
            bezelGlowView = view
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachOrb() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
            background = createPillBackground(Color.parseColor("#DD050A14"), Color.parseColor("#CC00D4FF"))
        }

        val icon = ImageView(this).apply {
            setImageResource(R.drawable.ic_stat_jarvis)
            setColorFilter(Color.parseColor("#00D4FF"))
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
        }
        root.addView(icon)

        val statusLabel = TextView(this).apply {
            tag = "status"
            text = "STANDBY"
            setTextColor(Color.parseColor("#EAF6FF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(dp(8), 0, dp(6), 0)
            visibility = View.GONE
        }
        root.addView(statusLabel)

        val okBtn = makeCompactBtn("OK", "#00E5A0") {
            JarvisAppStateBus.pendingConfirmation.value?.let {
                JarvisAppStateBus.emit(JarvisExternalEvent.ResolveConfirmation(it.id, true))
            }
        }.apply { tag = "ok"; visibility = View.GONE }

        val denyBtn = makeCompactBtn("DENY", "#FF4D6A") {
            JarvisAppStateBus.pendingConfirmation.value?.let {
                JarvisAppStateBus.emit(JarvisExternalEvent.ResolveConfirmation(it.id, false))
            }
        }.apply { tag = "deny"; visibility = View.GONE }

        val pauseBtn = makeCompactBtn("PAUSE", "#FFB020") {
            JarvisAppStateBus.emit(JarvisExternalEvent.TogglePause)
        }.apply { tag = "pause"; visibility = View.GONE }

        val stopBtn = makeCompactBtn("STOP", "#FF4D6A") {
            JarvisAppStateBus.emit(JarvisExternalEvent.EmergencyStop)
        }.apply { tag = "stop"; visibility = View.GONE }

        root.addView(okBtn)
        root.addView(denyBtn)
        root.addView(pauseBtn)
        root.addView(stopBtn)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(12)
            y = dp(180)
        }

        var downX = 0f
        var downY = 0f
        var origX = 0
        var origY = 0
        var moved = false

        root.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX; downY = ev.rawY
                    origX = params.x; origY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.rawX - downX).toInt()
                    val dy = (ev.rawY - downY).toInt()
                    if (kotlin.math.abs(dx) > 8 || kotlin.math.abs(dy) > 8) moved = true
                    params.x = origX - dx
                    params.y = origY + dy
                    runCatching { windowManager?.updateViewLayout(root, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        expanded = !expanded
                        refreshOrbUi(
                            JarvisAppStateBus.mode.value,
                            JarvisAppStateBus.statusLine.value,
                            JarvisAppStateBus.pendingConfirmation.value != null
                        )
                    }
                    true
                }
                else -> false
            }
        }

        runCatching {
            windowManager?.addView(root, params)
            orbView = root
            orbParams = params
        }
    }

    private fun observeState() {
        scope.launch {
            combine(
                JarvisAppStateBus.mode,
                JarvisAppStateBus.statusLine,
                JarvisAppStateBus.pendingConfirmation
            ) { mode, status, conf ->
                Triple(mode, status, conf != null)
            }.collect { (mode, status, hasConf) ->
                if (hasConf || mode == JarvisRuntimeMode.EXECUTING || mode == JarvisRuntimeMode.LIVE_SCREEN) {
                    expanded = true
                }
                refreshOrbUi(mode, status, hasConf)
            }
        }
    }

    private fun refreshOrbUi(mode: JarvisRuntimeMode, status: String, hasConf: Boolean) {
        val root = orbView ?: return
        val statusTv = root.findViewWithTag<TextView>("status")
        val okBtn = root.findViewWithTag<Button>("ok")
        val denyBtn = root.findViewWithTag<Button>("deny")
        val pauseBtn = root.findViewWithTag<Button>("pause")
        val stopBtn = root.findViewWithTag<Button>("stop")

        val active = mode != JarvisRuntimeMode.STANDBY
        val isAmber = mode == JarvisRuntimeMode.PAUSED || mode == JarvisRuntimeMode.AWAITING_APPROVAL || hasConf
        val strokeColor = if (isAmber) Color.parseColor("#FFB020") else Color.parseColor("#00D4FF")

        root.background = createPillBackground(Color.parseColor("#EE050A14"), strokeColor)
        statusTv?.visibility = if (expanded) View.VISIBLE else View.GONE
        statusTv?.text = status.take(26)

        okBtn?.visibility = if (expanded && hasConf) View.VISIBLE else View.GONE
        denyBtn?.visibility = if (expanded && hasConf) View.VISIBLE else View.GONE
        pauseBtn?.visibility = if (expanded && active && !hasConf) View.VISIBLE else View.GONE
        pauseBtn?.text = if (mode == JarvisRuntimeMode.PAUSED) "RESUME" else "PAUSE"
        stopBtn?.visibility = if (expanded && active) View.VISIBLE else View.GONE

        bezelGlowView?.apply {
            if (active) {
                background = createBezelBorder(strokeColor, dp(4))
                visibility = View.VISIBLE
            } else {
                visibility = View.GONE
            }
        }
    }

    private fun makeCompactBtn(label: String, hexColor: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            setTextColor(Color.parseColor(hexColor))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setBackgroundColor(Color.TRANSPARENT)
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(8), dp(2), dp(8), dp(2))
            setOnClickListener { onClick() }
        }
    }

    private fun createPillBackground(fill: Int, stroke: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(24).toFloat()
            setColor(fill)
            setStroke(dp(1), stroke)
        }
    }

    private fun createBezelBorder(strokeColor: Int, widthPx: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.TRANSPARENT)
            setStroke(widthPx, (strokeColor and 0x00FFFFFF) or 0xAA000000.toInt())
        }
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics
        ).toInt()
    }

    override fun onDestroy() {
        scope.cancel()
        orbView?.let { runCatching { windowManager?.removeView(it) } }
        bezelGlowView?.let { runCatching { windowManager?.removeView(it) } }
        orbView = null
        bezelGlowView = null
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.channel_orb_name),
                NotificationManager.IMPORTANCE_MIN
            )
            (getSystemService(NOTIFICATION_SERVICE) as? NotificationManager)?.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 3, Intent(this, FloatingOrbService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_jarvis)
            .setContentTitle("Jarvis Floating HUD")
            .setContentText("Holographic orb active")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.action_stop), stopIntent)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "jarvis_orb_channel"
        const val NOTIF_ID = 4103
        const val ACTION_STOP = "com.example.system.ACTION_STOP_ORB"
    }
}
