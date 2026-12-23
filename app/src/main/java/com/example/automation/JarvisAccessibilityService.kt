package com.example.automation

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class RecordedSkillStep(
    val action: String, // CLICK, TEXT, SCROLL
    val targetText: String,
    val viewId: String,
    val packageName: String,
    val timestamp: Long = System.currentTimeMillis()
)

class JarvisAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance === this) {
            instance = null
            _isConnected.value = false
        }
    }

    override fun onInterrupt() {
        // No continuous feedback queued
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg.isNotEmpty() && pkg != packageName) {
            _currentPackage.value = pkg
        }
        if (!_isRecording.value || pkg.isEmpty() || pkg == packageName) return
        if (SensitiveAppGuard.isPackageSensitive(pkg, extraExclusions)) return

        val action = when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> "CLICK"
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> "TEXT"
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> "SCROLL"
            else -> return
        }
        val source = event.source
        val isPassword = source?.isPassword == true || event.isPassword
        if (isPassword) {
            return
        }
        val label = event.text.joinToString(" ").ifBlank {
            source?.contentDescription?.toString().orEmpty()
        }.take(80)
        val viewId = source?.viewIdResourceName.orEmpty()
        recordedSteps.add(
            RecordedSkillStep(
                action = action,
                targetText = label,
                viewId = viewId,
                packageName = pkg
            )
        )
        _recordedStepCount.value = recordedSteps.size
    }

    fun readScreenStructured(extraExclusionsRaw: String = extraExclusions): JSONObject {
        val result = JSONObject()
        val pkg = rootInActiveWindow?.packageName?.toString() ?: _currentPackage.value
        result.put("packageName", pkg)

        if (SensitiveAppGuard.isPackageSensitive(pkg, extraExclusionsRaw)) {
            result.put("redacted", true)
            result.put("reason", "Protected or banking/wallet app excluded by Jarvis privacy guard.")
            result.put("elements", JSONArray())
            return result
        }

        val root = rootInActiveWindow
        if (root == null) {
            result.put("redacted", false)
            result.put("error", "No active window content available.")
            result.put("elements", JSONArray())
            return result
        }

        val elements = JSONArray()
        val bounds = Rect()
        collectNodes(root, elements, bounds, 0)
        result.put("redacted", false)
        result.put("elementCount", elements.length())
        result.put("elements", elements)
        return result
    }

    private fun collectNodes(
        node: AccessibilityNodeInfo?,
        out: JSONArray,
        bounds: Rect,
        depth: Int
    ) {
        if (node == null || out.length() >= 85 || depth > 14) return
        val rawText = node.text?.toString().orEmpty()
        val contentDesc = node.contentDescription?.toString().orEmpty()
        val viewId = node.viewIdResourceName.orEmpty()
        val isPassword = node.isPassword
        val interactive = node.isClickable || node.isEditable || node.isScrollable || node.isLongClickable

        if (rawText.isNotBlank() || contentDesc.isNotBlank() || interactive) {
            node.getBoundsInScreen(bounds)
            val obj = JSONObject().apply {
                if (rawText.isNotBlank()) {
                    put("text", SensitiveAppGuard.redactTextIfSensitive(rawText, isPassword).take(120))
                }
                if (contentDesc.isNotBlank()) {
                    put("desc", SensitiveAppGuard.redactTextIfSensitive(contentDesc, isPassword).take(100))
                }
                if (viewId.isNotBlank()) put("id", viewId.substringAfterLast("/"))
                if (node.isClickable) put("clickable", true)
                if (node.isEditable) put("editable", true)
                if (node.isScrollable) put("scrollable", true)
                if (isPassword) put("password", true)
                put("bounds", "${bounds.centerX()},${bounds.centerY()}")
            }
            out.put(obj)
        }
        for (i in 0 until node.childCount) {
            collectNodes(node.getChild(i), out, bounds, depth + 1)
        }
    }

    fun tapElement(
        text: String?,
        viewId: String?,
        x: Float?,
        y: Float?,
        longPress: Boolean = false
    ): Boolean {
        val root = rootInActiveWindow
        if (root != null) {
            val target = findNode(root, text, viewId)
            if (target != null) {
                if (longPress) {
                    if (target.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) return true
                } else {
                    var node: AccessibilityNodeInfo? = target
                    repeat(3) {
                        if (node?.isClickable == true && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                            return true
                        }
                        node = node?.parent
                    }
                    val r = Rect()
                    target.getBoundsInScreen(r)
                    if (!r.isEmpty) {
                        return dispatchTap(r.centerX().toFloat(), r.centerY().toFloat(), longPress)
                    }
                }
            }
        }
        return if (x != null && y != null) dispatchTap(x, y, longPress) else false
    }

    fun inputText(text: String, targetHint: String?, append: Boolean): Boolean {
        val root = rootInActiveWindow ?: return false
        val pkg = root.packageName?.toString().orEmpty()
        if (SensitiveAppGuard.isPackageSensitive(pkg, extraExclusions)) return false

        val node = findEditableNode(root, targetHint) ?: return false
        if (node.isPassword) return false
        val finalValue = if (append) "${node.text?.toString().orEmpty()}$text" else text
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, finalValue)
        }
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    fun scrollOrSwipe(direction: String): Boolean {
        val dm = resources.displayMetrics
        val w = dm.widthPixels.toFloat()
        val h = dm.heightPixels.toFloat()
        val (sx, sy, ex, ey) = when (direction.uppercase()) {
            "UP" -> listOf(w * 0.5f, h * 0.30f, w * 0.5f, h * 0.78f)
            "DOWN" -> listOf(w * 0.5f, h * 0.78f, w * 0.5f, h * 0.30f)
            "LEFT" -> listOf(w * 0.80f, h * 0.5f, w * 0.20f, h * 0.5f)
            "RIGHT" -> listOf(w * 0.20f, h * 0.5f, w * 0.80f, h * 0.5f)
            else -> return false
        }
        val path = Path().apply {
            moveTo(sx, sy)
            lineTo(ex, ey)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 320))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun performNamedGlobalAction(action: String): Boolean {
        val code = when (action.uppercase()) {
            "BACK" -> GLOBAL_ACTION_BACK
            "HOME" -> GLOBAL_ACTION_HOME
            "RECENTS" -> GLOBAL_ACTION_RECENTS
            "NOTIFICATIONS" -> GLOBAL_ACTION_NOTIFICATIONS
            "QUICK_SETTINGS" -> GLOBAL_ACTION_QUICK_SETTINGS
            "SCREENSHOT" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) GLOBAL_ACTION_TAKE_SCREENSHOT else return false
            else -> return false
        }
        return performGlobalAction(code)
    }

    private fun dispatchTap(x: Float, y: Float, longPress: Boolean): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val duration = if (longPress) 750L else 60L
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, duration))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    private fun findNode(
        root: AccessibilityNodeInfo,
        text: String?,
        viewId: String?
    ): AccessibilityNodeInfo? {
        if (!viewId.isNullOrBlank()) {
            val byId = root.findAccessibilityNodeInfosByViewId(viewId)
            if (!byId.isNullOrEmpty()) return byId.first()
        }
        if (!text.isNullOrBlank()) {
            val byText = root.findAccessibilityNodeInfosByText(text)
            if (!byText.isNullOrEmpty()) return byText.first()
            return findByContentDesc(root, text)
        }
        return null
    }

    private fun findByContentDesc(node: AccessibilityNodeInfo?, query: String): AccessibilityNodeInfo? {
        node ?: return null
        val desc = node.contentDescription?.toString().orEmpty()
        if (desc.contains(query, ignoreCase = true)) return node
        for (i in 0 until node.childCount) {
            findByContentDesc(node.getChild(i), query)?.let { return it }
        }
        return null
    }

    private fun findEditableNode(root: AccessibilityNodeInfo, hint: String?): AccessibilityNodeInfo? {
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (hint.isNullOrBlank() && focused != null && focused.isEditable) return focused
        return findEditableRecursive(root, hint) ?: focused
    }

    private fun findEditableRecursive(node: AccessibilityNodeInfo?, hint: String?): AccessibilityNodeInfo? {
        node ?: return null
        if (node.isEditable) {
            if (hint.isNullOrBlank()) return node
            val matches = node.hintText?.toString()?.contains(hint, ignoreCase = true) == true ||
                node.contentDescription?.toString()?.contains(hint, ignoreCase = true) == true ||
                node.text?.toString()?.contains(hint, ignoreCase = true) == true
            if (matches) return node
        }
        for (i in 0 until node.childCount) {
            findEditableRecursive(node.getChild(i), hint)?.let { return it }
        }
        return null
    }

    companion object {
        @Volatile
        var instance: JarvisAccessibilityService? = null
            private set

        @Volatile
        var extraExclusions: String = ""

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _currentPackage = MutableStateFlow("")
        val currentPackage: StateFlow<String> = _currentPackage.asStateFlow()

        private val _isRecording = MutableStateFlow(false)
        val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

        private val _recordedStepCount = MutableStateFlow(0)
        val recordedStepCount: StateFlow<Int> = _recordedStepCount.asStateFlow()

        private val recordedSteps = mutableListOf<RecordedSkillStep>()

        fun startRecording() {
            recordedSteps.clear()
            _recordedStepCount.value = 0
            _isRecording.value = true
        }

        fun stopRecordingAndSerialize(): Pair<String, String> {
            _isRecording.value = false
            val targetPkg = recordedSteps.firstOrNull()?.packageName.orEmpty()
            val arr = JSONArray()
            recordedSteps.forEach { step ->
                arr.put(JSONObject().apply {
                    put("action", step.action)
                    put("targetText", step.targetText)
                    put("viewId", step.viewId)
                    put("packageName", step.packageName)
                })
            }
            val result = targetPkg to arr.toString()
            recordedSteps.clear()
            _recordedStepCount.value = 0
            return result
        }
    }
}
