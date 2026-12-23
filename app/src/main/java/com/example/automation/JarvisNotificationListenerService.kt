package com.example.automation

import android.app.Notification
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.data.JarvisDatabase
import com.example.data.JarvisRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

data class CachedReplyTarget(
    val key: String,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val action: Notification.Action,
    val remoteInput: RemoteInput,
    val postedAt: Long
)

class JarvisNotificationListenerService : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isConnected.value = true
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        _isConnected.value = false
        replyTargets.clear()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val pkg = sbn.packageName.orEmpty()
        if (pkg.isBlank() || pkg == packageName) return
        if (sbn.isOngoing) return
        if (SensitiveAppGuard.isPackageSensitive(pkg, JarvisAccessibilityService.extraExclusions)) return

        val notification = sbn.notification ?: return
        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        val safeTitle = SensitiveAppGuard.redactTextIfSensitive(title, isPasswordField = false)
        val safeText = SensitiveAppGuard.redactTextIfSensitive(text, isPasswordField = false)
        val appLabel = runCatching {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(pkg.substringAfterLast("."))

        // Cache inline RemoteInput reply action for WhatsApp / SMS / email quick-reply
        extractReplyAction(notification)?.let { (act, ri) ->
            if (replyTargets.size > 40) {
                val oldestKey = replyTargets.values.minByOrNull { it.postedAt }?.key
                if (oldestKey != null) replyTargets.remove(oldestKey)
            }
            val key = sbn.key ?: "$pkg:$safeTitle"
            replyTargets[key] = CachedReplyTarget(
                key = key,
                packageName = pkg,
                appLabel = appLabel,
                title = safeTitle,
                action = act,
                remoteInput = ri,
                postedAt = System.currentTimeMillis()
            )
        }

        scope.launch {
            runCatching {
                val repo = JarvisRepository(JarvisDatabase.getInstance(applicationContext).jarvisDao())
                repo.addNotification(pkg, appLabel, safeTitle, safeText)
            }
        }
    }

    private fun extractReplyAction(notification: Notification): Pair<Notification.Action, RemoteInput>? {
        val actions = notification.actions ?: return null
        for (act in actions) {
            val inputs = act.remoteInputs ?: continue
            val textInput = inputs.firstOrNull { it.allowFreeFormInput } ?: continue
            if (act.actionIntent != null) return act to textInput
        }
        return null
    }

    companion object {
        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val replyTargets = ConcurrentHashMap<String, CachedReplyTarget>()

        fun listReplyableTargets(): List<CachedReplyTarget> =
            replyTargets.values.sortedByDescending { it.postedAt }

        fun findReplyTarget(query: String): CachedReplyTarget? {
            val q = query.trim()
            if (q.isBlank()) return listReplyableTargets().firstOrNull()
            return listReplyableTargets().firstOrNull {
                it.title.contains(q, ignoreCase = true) ||
                    it.appLabel.contains(q, ignoreCase = true) ||
                    it.packageName.contains(q, ignoreCase = true)
            }
        }

        fun sendInlineReply(context: Context, target: CachedReplyTarget, replyText: String): Result<Unit> = runCatching {
            val intent = Intent()
            val bundle = Bundle().apply {
                putCharSequence(target.remoteInput.resultKey, replyText)
            }
            RemoteInput.addResultsToIntent(arrayOf(target.remoteInput), intent, bundle)
            target.action.actionIntent.send(context, 0, intent)
        }
    }
}
