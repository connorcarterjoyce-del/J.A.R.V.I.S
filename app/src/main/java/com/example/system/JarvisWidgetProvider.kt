package com.example.system

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R

class JarvisWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { id ->
            appWidgetManager.updateAppWidget(id, buildViews(context, JarvisAppStateBus.statusLine.value))
        }
    }

    companion object {
        fun updateAll(context: Context, statusText: String) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, JarvisWidgetProvider::class.java))
            if (ids.isEmpty()) return
            ids.forEach { id -> mgr.updateAppWidget(id, buildViews(context, statusText)) }
        }

        private fun buildViews(context: Context, statusText: String): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_jarvis)
            views.setTextViewText(R.id.widget_status, statusText.take(36))
            views.setOnClickPendingIntent(R.id.widget_btn_talk, deepLinkPi(context, 10, "jarvis://voice"))
            views.setOnClickPendingIntent(R.id.widget_btn_vision, deepLinkPi(context, 11, "jarvis://vision"))
            views.setOnClickPendingIntent(R.id.widget_btn_brief, deepLinkPi(context, 12, "jarvis://briefing"))
            views.setOnClickPendingIntent(R.id.widget_btn_focus, deepLinkPi(context, 13, "jarvis://protocol?name=focus"))
            views.setOnClickPendingIntent(R.id.widget_root, deepLinkPi(context, 14, "jarvis://voice"))
            return views
        }

        private fun deepLinkPi(context: Context, reqCode: Int, uri: String): PendingIntent {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri), context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            return PendingIntent.getActivity(
                context, reqCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
