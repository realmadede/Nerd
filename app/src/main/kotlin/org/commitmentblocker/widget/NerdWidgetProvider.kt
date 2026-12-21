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
 * Widget #1: Nerd Command (4x2 Smoked Architectural Glass + Signal Burnt Orange)
 * Displays Shield commitment countdown / Focus status, circular Discipline Score ring,
 * commitment progress bar, 3 live bottom metrics (Shield, Focus, Today Spend), and a
 * 1-tap circular Focus Start/Stop toggle.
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
                    NerdWidgetBitmaps.renderProgressBar(context, snap.shieldProgress)
                } else {
                    null
                }

                appWidgetIds.forEach { appWidgetId ->
                    val views = RemoteViews(context.packageName, R.layout.widget_nerd)

                    views.setImageViewResource(
                        R.id.widget_status_dot,
                        if (snap.focusActive) R.drawable.widget_dot_active else R.drawable.widget_dot_idle
                    )
                    views.setTextViewText(
                        R.id.widget_kicker,
                        when {
                            snap.focusActive -> "FOCUS ACTIVE"
                            snap.hasActiveCommitment -> "NERD SHIELD · DAY ${snap.shieldElapsedDays}/${snap.shieldTotalDays}"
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
                                snap.focusActive -> "DND ON"
                                snap.hasActiveCommitment -> "${snap.shieldRemainingDays}D LEFT"
                                else -> "READY"
                            }
                        )
                    }
                    views.setTextViewText(
                        R.id.widget_subtitle,
                        when {
                            snap.focusActive -> "Focus session running · tap stop to end"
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

        internal fun openAppPendingIntent(context: Context, requestCode: Int): PendingIntent =
            PendingIntent.getActivity(
                context,
                requestCode,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

        internal fun openQuickExpensePendingIntent(context: Context, requestCode: Int): PendingIntent =
            PendingIntent.getActivity(
                context,
                requestCode,
                Intent(context, MainActivity::class.java).apply {
                    putExtra(MainActivity.EXTRA_OPEN_QUICK_EXPENSE, true)
                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

        internal fun toggleFocusPendingIntent(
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
            val providers = listOf(
                NerdWidgetProvider::class.java,
                NerdFocusSquareWidgetProvider::class.java,
                NerdWeeklySpendWidgetProvider::class.java,
                NerdCalendarWidgetProvider::class.java
            )
            try {
                val manager = AppWidgetManager.getInstance(context)
                providers.forEach { cls ->
                    val ids = manager.getAppWidgetIds(ComponentName(context, cls))
                    if (ids.isNotEmpty()) {
                        val intent = Intent(context, cls).apply {
                            action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                            putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                        }
                        context.sendBroadcast(intent)
                    }
                }
            } catch (_: Exception) {
            }
        }
    }
}

/**
 * Widget #2: Nerd Focus (2x2 Smoked Glass Square with Signal Burnt Orange ember glow)
 * Compact 1-tap Focus starter + Shield/Score glance.
 */
class NerdFocusSquareWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        scope.launch {
            try {
                val snap = NerdWidgetDataLoader.load(context)
                appWidgetIds.forEach { appWidgetId ->
                    val views = RemoteViews(context.packageName, R.layout.widget_nerd_focus_square)

                    views.setTextViewText(
                        R.id.widget_sq_kicker,
                        if (snap.focusActive) "FOCUS · DND" else "FOCUS"
                    )
                    val countdownBase = WidgetLogicMath.computeCountdownBaseElapsedMs(
                        focusActive = snap.focusActive,
                        focusEndWallMs = snap.focusEndWallMs,
                        nowWallMs = System.currentTimeMillis(),
                        nowElapsedMs = SystemClock.elapsedRealtime()
                    )
                    if (countdownBase != null) {
                        views.setViewVisibility(R.id.widget_sq_hero, View.GONE)
                        views.setViewVisibility(R.id.widget_sq_chronometer, View.VISIBLE)
                        views.setChronometerCountDown(R.id.widget_sq_chronometer, true)
                        views.setChronometer(R.id.widget_sq_chronometer, countdownBase, null, true)
                    } else {
                        views.setChronometer(R.id.widget_sq_chronometer, SystemClock.elapsedRealtime(), null, false)
                        views.setViewVisibility(R.id.widget_sq_chronometer, View.GONE)
                        views.setViewVisibility(R.id.widget_sq_hero, View.VISIBLE)
                        views.setTextViewText(
                            R.id.widget_sq_hero,
                            if (snap.focusActive) "ACTIVE" else "25:00"
                        )
                    }
                    views.setTextViewText(
                        R.id.widget_sq_subtitle,
                        when {
                            snap.focusActive -> "${snap.todayFocusMinutes}m today"
                            snap.hasActiveCommitment -> "${snap.shieldRemainingDays}D Shield"
                            else -> "Ready · DND"
                        }
                    )
                    views.setTextViewText(R.id.widget_sq_score, "Score ${snap.disciplineScore}")

                    views.setInt(
                        R.id.widget_sq_focus_btn,
                        "setBackgroundResource",
                        if (snap.focusActive) R.drawable.widget_circle_stop else R.drawable.widget_circle_accent
                    )
                    views.setImageViewResource(
                        R.id.widget_sq_focus_icon,
                        if (snap.focusActive) R.drawable.ic_widget_stop else R.drawable.ic_widget_play
                    )

                    views.setOnClickPendingIntent(
                        R.id.widget_sq_root,
                        NerdWidgetProvider.openAppPendingIntent(context, 200)
                    )
                    views.setOnClickPendingIntent(
                        R.id.widget_sq_focus_btn,
                        NerdWidgetProvider.toggleFocusPendingIntent(context, snap.focusActive, 201)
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
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}

/**
 * Widget #3: Nerd Weekly Spend (4x2 Smoked Glass + Signal Burnt Orange Spline Chart)
 * Displays 7-day spend total in the active currency, peak day chip, and smooth Catmull-Rom curve.
 */
class NerdWeeklySpendWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        scope.launch {
            try {
                val snap = NerdWidgetDataLoader.load(context)
                val splineBitmap = NerdWidgetBitmaps.renderWeeklySpendSpline(
                    context = context,
                    labels = snap.weeklyDayLabels,
                    values = snap.weeklyDayTotals
                )

                appWidgetIds.forEach { appWidgetId ->
                    val views = RemoteViews(context.packageName, R.layout.widget_nerd_weekly_spend)
                    views.setTextViewText(
                        R.id.widget_spend_total,
                        snap.selectedCurrency.formatMinorUnits(snap.weeklySpendTotalMinor)
                    )
                    views.setTextViewText(
                        R.id.widget_spend_peak,
                        if (snap.peakDayMinor > 0L && snap.peakDayLabel.isNotBlank()) {
                            "${snap.peakDayLabel} · ${snap.selectedCurrency.formatMinorUnits(snap.peakDayMinor)}"
                        } else {
                            "Last 7 days"
                        }
                    )
                    views.setImageViewBitmap(R.id.widget_spend_chart, splineBitmap)
                    views.setOnClickPendingIntent(
                        R.id.widget_spend_root,
                        NerdWidgetProvider.openAppPendingIntent(context, 300)
                    )
                    views.setOnClickPendingIntent(
                        R.id.widget_spend_add_btn,
                        NerdWidgetProvider.openQuickExpensePendingIntent(context, 301)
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
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}

/**
 * Widget #4: Nerd Daily Activity (4x3 Smoked Glass + Signal Burnt Orange Monthly Calendar)
 * Highlights disciplined days (Focus, Habits, Shield) across the current month with a glowing
 * Signal Burnt Orange circle on today.
 */
class NerdCalendarWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        scope.launch {
            try {
                val snap = NerdWidgetDataLoader.load(context)
                val calBitmap = NerdWidgetBitmaps.renderMonthlyActivityCalendar(
                    context = context,
                    year = snap.currentYear,
                    month = snap.currentMonth,
                    todayDay = snap.todayDayOfMonth,
                    activeDays = snap.activeMonthDays
                )

                appWidgetIds.forEach { appWidgetId ->
                    val views = RemoteViews(context.packageName, R.layout.widget_nerd_calendar)
                    views.setTextViewText(R.id.widget_cal_month, snap.currentMonthTitle)
                    views.setImageViewBitmap(R.id.widget_cal_grid, calBitmap)
                    views.setOnClickPendingIntent(
                        R.id.widget_cal_root,
                        NerdWidgetProvider.openAppPendingIntent(context, 400)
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
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
