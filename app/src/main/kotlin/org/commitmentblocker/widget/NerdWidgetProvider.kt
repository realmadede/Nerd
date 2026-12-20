package org.commitmentblocker.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import org.commitmentblocker.MainActivity
import org.commitmentblocker.R
import org.commitmentblocker.focus.FocusTimerService

/**
 * Compact dark glass-styled Home Screen Widget for Nerd with 1-tap 25m DND Focus launch.
 */
class NerdWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { appWidgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_nerd)

            val openAppIntent = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openAppIntent)

            val focusIntent = Intent(context, FocusTimerService::class.java).apply {
                action = FocusTimerService.ACTION_START
                putExtra(FocusTimerService.EXTRA_MODE, "Timer")
                putExtra(FocusTimerService.EXTRA_MINUTES, 25)
                putExtra(FocusTimerService.EXTRA_TITLE, "Widget Focus")
                putExtra(FocusTimerService.EXTRA_CATEGORY, "")
            }
            val focusPending = PendingIntent.getForegroundService(
                context,
                1,
                focusIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_focus_button, focusPending)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
