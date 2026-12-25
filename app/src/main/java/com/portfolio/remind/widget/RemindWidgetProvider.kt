package com.portfolio.remind.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews
import com.portfolio.remind.R
import com.portfolio.remind.ui.VoiceOverlayActivity

class RemindWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val launchIntent = VoiceOverlayActivity.createLaunchIntent(context)
        val pendingIntent = PendingIntent.getActivity(
            context,
            801,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        for (widgetId in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_remind).apply {
                setOnClickPendingIntent(R.id.widget_root, pendingIntent)
            }
            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }
}
