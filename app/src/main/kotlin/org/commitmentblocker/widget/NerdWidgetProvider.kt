package org.commitmentblocker.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import kotlinx.coroutines.runBlocking
import org.commitmentblocker.MainActivity
import org.commitmentblocker.R
import org.commitmentblocker.focus.FocusTimerService
import org.commitmentblocker.persistence.AppPreferencesDataStore

/**
 * Live translucent Liquid Glass Home Screen Widget for Nerd showing today's Discipline Score,
 * live Focus/DND status, and a dynamic 1-tap Start / Stop 25m Focus toggle.
 */
class NerdWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val prefs = AppPreferencesDataStore(context.applicationContext)
        val (score, focusActive) = try {
            runBlocking {
                prefs.getLastDisciplineScore() to prefs.isFocusLockActiveNow()
            }
        } catch (_: Exception) {
            0 to false
        }

        appWidgetIds.forEach { appWidgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_nerd)
            views.setTextViewText(R.id.widget_title, "Nerd")
            views.setImageViewResource(
                R.id.widget_status_dot,
                if (focusActive) R.drawable.widget_dot_active else R.drawable.widget_dot_idle
            )
            views.setTextViewText(
                R.id.widget_subtitle,
                if (focusActive) "Focus active · DND on" else "Ready · Auto DND"
            )
            views.setTextViewText(R.id.widget_score_badge, "Score $score")

            views.setTextViewText(
                R.id.widget_focus_button,
                if (focusActive) "End Focus" else "Focus 25m"
            )
            views.setInt(
                R.id.widget_focus_button,
                "setBackgroundResource",
                if (focusActive) R.drawable.widget_pill_stop else R.drawable.widget_pill_accent
            )
            views.setTextColor(
                R.id.widget_focus_button,
                if (focusActive) Color.WHITE else Color.parseColor("#0E0E11")
            )

            val openAppIntent = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openAppIntent)
            views.setOnClickPendingIntent(R.id.widget_score_badge, openAppIntent)

            val actionIntent = if (focusActive) {
                Intent(context, FocusTimerService::class.java).apply {
                    action = FocusTimerService.ACTION_STOP
                }
            } else {
                Intent(context, FocusTimerService::class.java).apply {
                    action = FocusTimerService.ACTION_START
                    putExtra(FocusTimerService.EXTRA_MODE, "Timer")
                    putExtra(FocusTimerService.EXTRA_MINUTES, 25)
                    putExtra(FocusTimerService.EXTRA_TITLE, "Widget Focus")
                    putExtra(FocusTimerService.EXTRA_CATEGORY, "")
                }
            }
            val focusPending = if (focusActive) {
                PendingIntent.getService(
                    context,
                    1,
                    actionIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            } else {
                PendingIntent.getForegroundService(
                    context,
                    1,
                    actionIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }
            views.setOnClickPendingIntent(R.id.widget_focus_button, focusPending)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }

    companion object {
        fun refreshAll(context: Context) {
            try {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, NerdWidgetProvider::class.java))
                if (ids.isNotEmpty()) {
                    val intent = Intent(context, NerdWidgetProvider::class.java).apply {
                        action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                    }
                    context.sendBroadcast(intent)
                }
            } catch (_: Exception) {
            }
        }
    }
}
