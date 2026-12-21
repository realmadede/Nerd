package org.commitmentblocker.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.commitmentblocker.MainActivity
import org.commitmentblocker.R
import org.commitmentblocker.focus.FocusTimerService

/**
 * Flagship 4x2 Smoked Architectural Glass Home Screen Widget for Nerd:
 * - Dynamic hero: live ticking Barlow Condensed countdown while Focus runs,
 *   or bold Shield commitment countdown (e.g. "29D") when active.
 * - Ticked ruler progress meter (precision instrument style) with Signal Burnt Orange indicator.
 * - Circular Discipline Score ring on top-right.
 * - 3 clean bottom metrics (Shield, Focus, Today Spend) + 1-tap circular Focus Start/Stop toggle.
 */
class NerdWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        widgetScope.launch {
            try {
                val snap = NerdWidgetDataLoader.load(context)
                val scoreBitmap = NerdWidgetBitmaps.renderScoreRing(context, snap.disciplineScore)
                val progressBitmap = if (snap.hasActiveCommitment) {
                    NerdWidgetBitmaps.renderTickedProgressMeter(context, snap.shieldProgress)
                } else {
                    null
                }

                appWidgetIds.forEach { appWidgetId ->
                    val views = RemoteViews(context.packageName, R.layout.widget_nerd)

                    views.setImageViewResource(
                        R.id.widget_status_dot,
                        if (snap.focusActive) R.drawable.widget_dot_idle else R.drawable.widget_dot_active
                    )
                    views.setTextViewText(
                        R.id.widget_kicker,
                        when {
                            snap.focusActive -> "FOCUS · DND ON"
                            snap.hasActiveCommitment -> "SHIELD · DAY ${snap.shieldElapsedDays} OF ${snap.shieldTotalDays}"
                            else -> "NERD"
                        }
                    )

                    val countdownBase = WidgetLogicMath.computeCountdownBaseElapsedMs(
                        focusActive = snap.focusActive,
                        focusEndWallMs = snap.focusEndWallMs,
                        nowWallMs = System.currentTimeMillis(),
                        nowElapsedMs = SystemClock.elapsedRealtime()
                    )
                    if (countdownBase != null) {
                        views.setViewVisibility(R.id.widget_hero_value, View.GONE)
                        views.setViewVisibility(R.id.widget_hero_chronometer, View.VISIBLE)
                        views.setChronometerCountDown(R.id.widget_hero_chronometer, true)
                        views.setChronometer(R.id.widget_hero_chronometer, countdownBase, null, true)
                    } else {
                        views.setChronometer(R.id.widget_hero_chronometer, SystemClock.elapsedRealtime(), null, false)
                        views.setViewVisibility(R.id.widget_hero_chronometer, View.GONE)
                        views.setViewVisibility(R.id.widget_hero_value, View.VISIBLE)
                        views.setTextViewText(
                            R.id.widget_hero_value,
                            when {
                                snap.focusActive -> "ACTIVE"
                                snap.hasActiveCommitment -> "${snap.shieldRemainingDays}D LEFT"
                                else -> "READY"
                            }
                        )
                    }

                    views.setTextViewText(
                        R.id.widget_subtitle,
                        when {
                            snap.focusActive -> "Deep focus running · tap stop to end"
                            snap.hasActiveCommitment -> "Commitment locked · Auto DND ready"
                            else -> "Auto DND · Tap play to start 25m focus"
                        }
                    )

                    views.setImageViewBitmap(R.id.widget_score_ring, scoreBitmap)

                    if (progressBitmap != null) {
                        views.setViewVisibility(R.id.widget_progress_bar, View.VISIBLE)
                        views.setImageViewBitmap(R.id.widget_progress_bar, progressBitmap)
                    } else {
                        views.setViewVisibility(R.id.widget_progress_bar, View.GONE)
                    }

                    views.setTextViewText(
                        R.id.widget_metric_shield,
                        if (snap.hasActiveCommitment) "${snap.shieldRemainingDays}d left" else "Idle"
                    )
                    views.setTextViewText(
                        R.id.widget_metric_focus,
                        if (snap.todayFocusMinutes >= 60) {
                            "${snap.todayFocusMinutes / 60}h ${snap.todayFocusMinutes % 60}m"
                        } else {
                            "${snap.todayFocusMinutes}m"
                        }
                    )
                    views.setTextViewText(
                        R.id.widget_metric_spend,
                        snap.selectedCurrency.formatMinorUnits(snap.todaySpendMinor)
                    )

                    views.setInt(
                        R.id.widget_focus_button,
                        "setBackgroundResource",
                        if (snap.focusActive) R.drawable.widget_circle_stop else R.drawable.widget_circle_accent
                    )
                    views.setImageViewResource(
                        R.id.widget_focus_icon,
                        if (snap.focusActive) R.drawable.ic_widget_stop else R.drawable.ic_widget_play
                    )

                    val openApp = openAppPendingIntent(context, 100)
                    views.setOnClickPendingIntent(R.id.widget_root, openApp)
                    views.setOnClickPendingIntent(R.id.widget_score_ring, openApp)
                    views.setOnClickPendingIntent(
                        R.id.widget_focus_button,
                        toggleFocusPendingIntent(context, snap.focusActive, 101)
                    )

                    appWidgetManager.updateAppWidget(appWidgetId, views)
                }
            } catch (_: Exception) {
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        private fun openAppPendingIntent(context: Context, requestCode: Int): PendingIntent =
            PendingIntent.getActivity(
                context,
                requestCode,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

        private fun toggleFocusPendingIntent(
            context: Context,
            focusActive: Boolean,
            requestCode: Int
        ): PendingIntent {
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
            return if (focusActive) {
                PendingIntent.getService(
                    context,
                    requestCode,
                    actionIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            } else {
                PendingIntent.getForegroundService(
                    context,
                    requestCode,
                    actionIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }
        }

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
