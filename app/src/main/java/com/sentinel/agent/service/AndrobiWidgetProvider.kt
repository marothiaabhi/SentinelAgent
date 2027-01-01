package com.sentinel.agent.service

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.sentinel.agent.R
import com.sentinel.agent.ui.MainActivity

/**
 * Sleek dark pill Home Screen Widget with direct shortcuts to Ask Androbi, Voice Mode, and Control Deck.
 */
class AndrobiWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { appWidgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_androbi_bar)
            views.setOnClickPendingIntent(R.id.widget_ask, launchIntent(context, 101, MainActivity.DEST_CHAT))
            views.setOnClickPendingIntent(R.id.widget_voice, launchIntent(context, 102, MainActivity.DEST_VOICE))
            views.setOnClickPendingIntent(R.id.widget_controls, launchIntent(context, 103, MainActivity.DEST_CONTROLS))
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }

    private fun launchIntent(context: Context, reqCode: Int, dest: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(MainActivity.EXTRA_OPEN_DEST, dest)
        }
        return PendingIntent.getActivity(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
