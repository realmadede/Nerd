package org.commitmentblocker.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import org.commitmentblocker.MainActivity
import org.commitmentblocker.R
import org.commitmentblocker.analytics.DisciplineScoreCalculator
import org.commitmentblocker.analytics.TrendMath
import org.commitmentblocker.focus.FocusTimerService
import org.commitmentblocker.persistence.WidgetFocusConfig
import kotlin.math.roundToInt

/**
 * Builds the Nerd Home Screen widget's [RemoteViews] for every size.
 *
 * Android 12+ gets one responsive RemoteViews that carries all layouts (the launcher picks the best fit
 * as the widget is resized); older versions pick a layout from the widget's reported size.
 */
object NerdWidgetRenderer {

    private const val RC_OPEN_APP = 100
    private const val RC_TOGGLE_FOCUS = 101
    private const val RC_CYCLE_MODE = 102
    private const val RC_SKIP_BREAK = 103
    private const val RC_PAUSE_FOCUS = 104
    private const val RC_RESUME_FOCUS = 105
    private const val RC_STOP_FOCUS_CHIP = 106
    private const val RC_QUICK_EXPENSE = 107

    // Chart bitmap sizes (dp). Bitmaps match the aspect ratio of their containers for edge-to-edge clarity.
    private const val SPARK_WIDTH_DP = 88f
    private const val ANALYSIS_HEIGHT_DP = 64f
    private const val ANALYSIS_TREND_WIDTH_DP = 204f
    private const val ANALYSIS_FOCUS_WIDTH_DP = 116f

    /** Breakpoints (dp) for the responsive map; the launcher uses the largest entry that fits. */
    private val BREAKPOINTS: List<Pair<SizeF, WidgetLayoutKind>> = listOf(
        SizeF(180f, WidgetSizing.COMPACT_MIN_HEIGHT_DP.toFloat()) to WidgetLayoutKind.COMPACT,
        SizeF(WidgetSizing.STANDARD_MIN_WIDTH_DP.toFloat(), WidgetSizing.STANDARD_MIN_HEIGHT_DP.toFloat()) to WidgetLayoutKind.STANDARD,
        SizeF(WidgetSizing.STANDARD_MIN_WIDTH_DP.toFloat(), WidgetSizing.EXPANDED_MIN_HEIGHT_DP.toFloat()) to WidgetLayoutKind.EXPANDED,
        SizeF(WidgetSizing.STANDARD_MIN_WIDTH_DP.toFloat(), WidgetSizing.TALL_MIN_HEIGHT_DP.toFloat()) to WidgetLayoutKind.TALL
    )

    private class AppRowIds(val row: Int, val name: Int, val value: Int, val bar: Int, val barDanger: Int)

    private val APP_ROWS = listOf(
        AppRowIds(R.id.widget_app_row_1, R.id.widget_app_name_1, R.id.widget_app_value_1, R.id.widget_app_bar_1, R.id.widget_app_bar_danger_1),
        AppRowIds(R.id.widget_app_row_2, R.id.widget_app_name_2, R.id.widget_app_value_2, R.id.widget_app_bar_2, R.id.widget_app_bar_danger_2)
    )

    /** Shared bitmaps reused between EXPANDED and TALL so API 31+ doesn't allocate duplicates. */
    internal class SharedLargeBitmaps(val ring: Bitmap, val ruler: Bitmap?)

    fun build(context: Context, snapshot: NerdWidgetSnapshot, options: Bundle?): RemoteViews =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val sharedLarge = SharedLargeBitmaps(
                ring = NerdWidgetBitmaps.renderScoreRing(context, snapshot.disciplineScore, sizeDp = 56f, showLabel = true),
                ruler = if (snapshot.hasActiveCommitment) {
                    NerdWidgetBitmaps.renderTickedProgressMeter(context, snapshot.shieldProgress, widthDp = 300f, heightDp = 16f)
                } else {
                    null
                }
            )
            RemoteViews(BREAKPOINTS.associate { (size, kind) -> size to buildFor(context, snapshot, kind, sharedLarge) })
        } else {
            buildFor(context, snapshot, kindFromOptions(context, options))
        }

    /** Android < 12: choose from the size the launcher reports for the current orientation. */
    internal fun kindFromOptions(context: Context, options: Bundle?): WidgetLayoutKind {
        if (options == null) return WidgetLayoutKind.STANDARD
        val landscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val width = options.getInt(
            if (landscape) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH
        )
        val height = options.getInt(
            if (landscape) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT
        )
        if (width <= 0 || height <= 0) return WidgetLayoutKind.STANDARD
        return WidgetSizing.layoutKindFor(width, height)
    }

    internal fun buildFor(
        context: Context,
        snap: NerdWidgetSnapshot,
        kind: WidgetLayoutKind,
        sharedLarge: SharedLargeBitmaps? = null
    ): RemoteViews {
        val layout = when (kind) {
            WidgetLayoutKind.COMPACT -> R.layout.widget_nerd_compact
            WidgetLayoutKind.STANDARD -> R.layout.widget_nerd
            WidgetLayoutKind.EXPANDED, WidgetLayoutKind.TALL -> R.layout.widget_nerd_expanded
        }
        val views = RemoteViews(context.packageName, layout)

        bindStatus(context, views, snap, kind)
        bindHero(context, views, snap)
        bindFocusButton(context, views, snap)
        views.setOnClickPendingIntent(R.id.widget_root, openAppPendingIntent(context))

        if (kind == WidgetLayoutKind.COMPACT) return views

        bindSubtitle(context, views, snap, kind)
        bindRingAndRuler(context, views, snap, kind, sharedLarge)
        bindCharts(context, views, snap, kind)
        bindMetrics(context, views, snap)
        bindModeChip(context, views, snap)
        if (kind.appSlots > 0) bindApps(context, views, snap, kind.appSlots)
        return views
    }

    // ---------------------------------------------------------------- status, hero, subtitle

    private fun bindStatus(context: Context, views: RemoteViews, snap: NerdWidgetSnapshot, kind: WidgetLayoutKind) {
        val (dotRes, dotDescription) = when (snap.dot) {
            WidgetDot.FOCUS -> R.drawable.widget_dot_focus to R.string.widget_cd_status_focus
            WidgetDot.DANGER -> R.drawable.widget_dot_danger to R.string.widget_cd_status_unverified
            WidgetDot.SHIELD -> R.drawable.widget_dot_shield to R.string.widget_cd_status_shield
            WidgetDot.NEUTRAL -> R.drawable.widget_dot_neutral to R.string.widget_cd_status_idle
        }
        views.setImageViewResource(R.id.widget_status_dot, dotRes)
        views.setContentDescription(R.id.widget_status_dot, context.getString(dotDescription))
        views.setTextViewText(R.id.widget_kicker, kickerText(context, snap, kind))
    }

    private fun kickerText(context: Context, snap: NerdWidgetSnapshot, kind: WidgetLayoutKind): String {
        val f = snap.focus
        return when {
            f.active && f.isPaused -> "PAUSED · ${f.mode.uppercase()}"
            f.active && f.isStopwatch -> context.getString(R.string.widget_kicker_stopwatch)
            f.active && f.isPomodoro && f.isBreak -> context.getString(
                if (f.isLongBreak) R.string.widget_kicker_long_break else R.string.widget_kicker_short_break,
                f.round
            )
            f.active && f.isPomodoro -> context.getString(R.string.widget_kicker_pomodoro_focus, f.round)
            f.active -> context.getString(if (f.dndActive) R.string.widget_kicker_focus_dnd else R.string.widget_kicker_focus)
            snap.needsAttention -> context.getString(R.string.widget_kicker_unverified)
            snap.hasActiveCommitment -> context.getString(
                if (kind == WidgetLayoutKind.COMPACT) R.string.widget_kicker_shield_short else R.string.widget_kicker_shield,
                snap.shieldDayNumber,
                snap.shieldTotalDays
            )
            else -> context.getString(R.string.widget_kicker_idle)
        }
    }

    private fun bindHero(context: Context, views: RemoteViews, snap: NerdWidgetSnapshot) {
        val f = snap.focus
        val nowElapsed = SystemClock.elapsedRealtime()
        if (f.active && f.isPaused) {
            views.setChronometer(R.id.widget_hero_chronometer, nowElapsed, null, false)
            views.setViewVisibility(R.id.widget_hero_chronometer, View.GONE)
            views.setViewVisibility(R.id.widget_hero_value, View.VISIBLE)
            views.setTextViewText(R.id.widget_hero_value, f.formattedPausedClock)
            return
        }
        when (snap.hero) {
            WidgetHero.COUNTDOWN -> {
                views.setViewVisibility(R.id.widget_hero_value, View.GONE)
                views.setViewVisibility(R.id.widget_hero_chronometer, View.VISIBLE)
                views.setChronometerCountDown(R.id.widget_hero_chronometer, true)
                views.setChronometer(
                    R.id.widget_hero_chronometer,
                    WidgetLogicMath.countdownBaseElapsedMs(f.remainingSeconds, nowElapsed),
                    null,
                    true
                )
            }
            WidgetHero.STOPWATCH -> {
                views.setViewVisibility(R.id.widget_hero_value, View.GONE)
                views.setViewVisibility(R.id.widget_hero_chronometer, View.VISIBLE)
                views.setChronometerCountDown(R.id.widget_hero_chronometer, false)
                views.setChronometer(
                    R.id.widget_hero_chronometer,
                    WidgetLogicMath.stopwatchBaseElapsedMs(f.elapsedSeconds, nowElapsed),
                    null,
                    true
                )
            }
            else -> {
                // Stop any running ticker, then show the static hero.
                views.setChronometer(R.id.widget_hero_chronometer, nowElapsed, null, false)
                views.setViewVisibility(R.id.widget_hero_chronometer, View.GONE)
                views.setViewVisibility(R.id.widget_hero_value, View.VISIBLE)
                views.setTextViewText(R.id.widget_hero_value, heroText(context, snap))
            }
        }
    }

    private fun heroText(context: Context, snap: NerdWidgetSnapshot): String = when (snap.hero) {
        WidgetHero.SHIELD_DAYS -> context.getString(R.string.widget_hero_days, snap.shieldRemainingDays)
        WidgetHero.LOCKED -> context.getString(R.string.widget_hero_locked)
        else -> context.getString(R.string.widget_hero_ready)
    }

    private fun subtitleText(context: Context, snap: NerdWidgetSnapshot, kind: WidgetLayoutKind): String {
        val f = snap.focus
        if (f.active) {
            return when {
                f.isStopwatch -> context.getString(R.string.widget_sub_focus_stopwatch)
                f.isPomodoro && f.isBreak -> context.getString(R.string.widget_sub_break)
                f.isPomodoro -> context.getString(R.string.widget_sub_focus_pomodoro, f.round)
                else -> context.getString(R.string.widget_sub_focus_timer)
            }
        }
        if (snap.needsAttention) return context.getString(R.string.widget_sub_unverified)
        if (!snap.hasActiveCommitment) {
            return when {
                snap.upNextTitle.isNotBlank() -> "${snap.upNextTitle} · ${snap.upNextMeta}"
                snap.habitsScheduledToday > 0 -> "${snap.habitsDoneToday}/${snap.habitsScheduledToday} habits today"
                else -> context.getString(R.string.widget_sub_idle)
            }
        }

        if (kind.appSlots > 0) {
            var footer = context.getString(R.string.widget_resets_in, WidgetLogicMath.formatDuration(snap.resetsInMinutes))
            val hiddenApps = (snap.apps.size - kind.appSlots).coerceAtLeast(0)
            if (hiddenApps > 0) {
                footer = context.getString(
                    R.string.widget_footer_join,
                    footer,
                    context.getString(R.string.widget_footer_more_apps, hiddenApps)
                )
            }
            if (snap.blockedSiteCount > 0) {
                footer = context.getString(
                    R.string.widget_footer_join,
                    footer,
                    context.resources.getQuantityString(
                        R.plurals.widget_sites_blocked,
                        snap.blockedSiteCount,
                        snap.blockedSiteCount
                    )
                )
            }
            return footer
        }

        // Standard: the allowance that matters most right now.
        val top = snap.apps.firstOrNull() ?: return context.getString(R.string.widget_sub_committed)
        return if (top.limitReached) {
            context.getString(R.string.widget_sub_top_app_locked, top.label)
        } else {
            context.getString(R.string.widget_sub_top_app, top.label, top.usedMinutes, top.limitMinutes)
        }
    }

    private fun bindSubtitle(context: Context, views: RemoteViews, snap: NerdWidgetSnapshot, kind: WidgetLayoutKind) {
        views.setTextViewText(R.id.widget_subtitle, subtitleText(context, snap, kind))
    }

    // ---------------------------------------------------------------- ring, ruler, metrics

    private fun bindRingAndRuler(
        context: Context,
        views: RemoteViews,
        snap: NerdWidgetSnapshot,
        kind: WidgetLayoutKind,
        sharedLarge: SharedLargeBitmaps? = null
    ) {
        val large = kind.appSlots > 0
        val ring = if (large && sharedLarge != null) {
            sharedLarge.ring
        } else {
            NerdWidgetBitmaps.renderScoreRing(
                context,
                snap.disciplineScore,
                sizeDp = if (large) 56f else 46f,
                showLabel = large
            )
        }
        views.setImageViewBitmap(R.id.widget_score_ring, ring)
        views.setContentDescription(
            R.id.widget_score_ring,
            context.getString(R.string.widget_cd_score, snap.disciplineScore)
        )
        views.setOnClickPendingIntent(R.id.widget_score_ring, openAppPendingIntent(context))

        if (snap.hasActiveCommitment) {
            val ruler = if (large && sharedLarge?.ruler != null) {
                sharedLarge.ruler
            } else {
                NerdWidgetBitmaps.renderTickedProgressMeter(
                    context,
                    snap.shieldProgress,
                    widthDp = 300f,
                    heightDp = if (large) 16f else 12f
                )
            }
            views.setViewVisibility(R.id.widget_progress_bar, View.VISIBLE)
            views.setImageViewBitmap(R.id.widget_progress_bar, ruler)
            views.setContentDescription(
                R.id.widget_progress_bar,
                context.getString(R.string.widget_cd_progress, snap.shieldDayNumber, snap.shieldTotalDays)
            )
        } else {
            views.setViewVisibility(R.id.widget_progress_bar, View.GONE)
        }
    }

    // ---------------------------------------------------------------- charts

    private fun trendDescription(context: Context, snap: NerdWidgetSnapshot): String {
        val summary = snap.trendSummary ?: return context.getString(R.string.widget_cd_trend_none)
        return context.getString(
            R.string.widget_cd_trend,
            snap.scoreTrend.size,
            snap.scoreTrend.first(),
            snap.scoreTrend.last(),
            WidgetLogicMath.formatSlope(summary.slopePerStep),
            summary.projectedNext.roundToInt()
        )
    }

    /** Inline sparkline (4x2 / 4x3) or the analysis panel (4x4+). Compact has no charts. */
    private fun bindCharts(context: Context, views: RemoteViews, snap: NerdWidgetSnapshot, kind: WidgetLayoutKind) {
        val openApp = openAppPendingIntent(context)
        val building = context.getString(R.string.widget_trend_building)

        if (kind.showsSparkline) {
            // Show the 7-day sparkline whenever a commitment is active OR the user has Focus/Habit score history.
            if (!snap.hasActiveCommitment && !snap.hasTrend) {
                views.setViewVisibility(R.id.widget_trend_spark, View.GONE)
            } else {
                val heightDp = if (kind == WidgetLayoutKind.EXPANDED) 48f else 40f
                views.setViewVisibility(R.id.widget_trend_spark, View.VISIBLE)
                views.setImageViewBitmap(
                    R.id.widget_trend_spark,
                    NerdWidgetBitmaps.renderSparkline(context, snap.scoreTrend, SPARK_WIDTH_DP, heightDp, building)
                )
                views.setContentDescription(R.id.widget_trend_spark, trendDescription(context, snap))
                views.setOnClickPendingIntent(R.id.widget_trend_spark, openApp)
            }
        }

        if (kind.showsAnalysis) {
            views.setViewVisibility(R.id.widget_trend_spark, View.GONE)
            views.setViewVisibility(R.id.widget_analysis_panel, View.VISIBLE)

            val summary = snap.trendSummary
            val headline = summary?.let {
                context.getString(R.string.widget_trend_headline, WidgetLogicMath.formatSlope(it.slopePerStep))
            }.orEmpty()
            val subline = summary?.let {
                context.getString(R.string.widget_trend_subline, it.projectedNext.roundToInt())
            }.orEmpty()
            views.setImageViewBitmap(
                R.id.widget_analysis_trend,
                NerdWidgetBitmaps.renderAnalysisChart(
                    context,
                    snap.scoreTrend,
                    widthDp = ANALYSIS_TREND_WIDTH_DP,
                    heightDp = ANALYSIS_HEIGHT_DP,
                    headline = headline,
                    subline = subline,
                    direction = summary?.direction ?: TrendMath.Direction.FLAT,
                    placeholder = building
                )
            )
            views.setContentDescription(R.id.widget_analysis_trend, trendDescription(context, snap))
            views.setOnClickPendingIntent(R.id.widget_analysis_trend, openApp)

            val goal = DisciplineScoreCalculator.FOCUS_TARGET_MINUTES
            val week = snap.focusWeekMinutes
            views.setImageViewBitmap(
                R.id.widget_analysis_focus,
                NerdWidgetBitmaps.renderFocusBars(
                    context,
                    minutes = week,
                    dayLabels = snap.weekDayLabels,
                    goalMinutes = goal,
                    widthDp = ANALYSIS_FOCUS_WIDTH_DP,
                    heightDp = ANALYSIS_HEIGHT_DP,
                    headline = context.getString(
                        R.string.widget_focus_week_headline,
                        WidgetLogicMath.formatFocusMinutes(week.sum())
                    ),
                    goalLabel = context.getString(R.string.widget_goal_label, goal)
                )
            )
            views.setContentDescription(
                R.id.widget_analysis_focus,
                if (week.isEmpty()) {
                    context.getString(R.string.widget_cd_focus_week_none)
                } else {
                    context.getString(
                        R.string.widget_cd_focus_week,
                        WidgetLogicMath.formatFocusMinutes(week.sum()),
                        WidgetLogicMath.formatFocusMinutes(week.last()),
                        WidgetLogicMath.formatFocusMinutes(goal)
                    )
                }
            )
            views.setOnClickPendingIntent(R.id.widget_analysis_focus, openApp)
        }
    }

    private fun bindMetrics(context: Context, views: RemoteViews, snap: NerdWidgetSnapshot) {
        views.setTextViewText(R.id.widget_metric_focus, WidgetLogicMath.formatFocusMinutes(snap.todayFocusMinutes))
        views.setTextViewText(
            R.id.widget_metric_spend,
            snap.selectedCurrency.formatMinorUnits(snap.todaySpendMinor)
        )
        views.setContentDescription(R.id.widget_metric_spend_group, context.getString(R.string.widget_cd_quick_expense))
        views.setOnClickPendingIntent(R.id.widget_metric_spend_group, quickExpensePendingIntent(context))
    }

    // ---------------------------------------------------------------- Focus controls

    private fun bindModeChip(context: Context, views: RemoteViews, snap: NerdWidgetSnapshot) {
        val f = snap.focus
        val config = snap.config
        val (label, value) = when {
            !f.active -> idleChipText(context, config)
            f.isPaused -> context.getString(R.string.widget_chip_paused) to context.getString(R.string.widget_chip_action_end)
            f.isPomodoro && f.isBreak -> context.getString(
                if (f.isLongBreak) R.string.widget_chip_phase_long_break else R.string.widget_chip_phase_short_break
            ) to context.getString(R.string.widget_chip_value_skip)
            f.isStopwatch -> context.getString(R.string.widget_chip_stopwatch) to context.getString(R.string.widget_chip_action_pause)
            f.isPomodoro -> context.getString(R.string.widget_chip_phase_focus) to context.getString(R.string.widget_chip_action_pause)
            else -> context.getString(R.string.widget_chip_timer) to context.getString(R.string.widget_chip_action_pause)
        }
        views.setTextViewText(R.id.widget_mode_label, label)
        views.setTextViewText(R.id.widget_mode_value, value)

        when (snap.chipAction) {
            WidgetChipAction.CYCLE_MODE -> {
                views.setOnClickPendingIntent(R.id.widget_mode_chip, cycleModePendingIntent(context))
                views.setContentDescription(
                    R.id.widget_mode_chip,
                    context.getString(R.string.widget_cd_cycle_mode, config.mode)
                )
            }
            WidgetChipAction.PAUSE_FOCUS -> {
                views.setOnClickPendingIntent(R.id.widget_mode_chip, pauseFocusPendingIntent(context))
                views.setContentDescription(R.id.widget_mode_chip, context.getString(R.string.widget_cd_pause_focus))
            }
            WidgetChipAction.STOP_FOCUS -> {
                views.setOnClickPendingIntent(R.id.widget_mode_chip, stopFocusPendingIntent(context, RC_STOP_FOCUS_CHIP))
                views.setContentDescription(R.id.widget_mode_chip, context.getString(R.string.widget_cd_stop_focus))
            }
            WidgetChipAction.SKIP_BREAK -> {
                views.setOnClickPendingIntent(R.id.widget_mode_chip, skipBreakPendingIntent(context))
                views.setContentDescription(R.id.widget_mode_chip, context.getString(R.string.widget_cd_skip_break))
            }
            WidgetChipAction.OPEN_APP -> {
                views.setOnClickPendingIntent(R.id.widget_mode_chip, openAppPendingIntent(context))
                views.setContentDescription(R.id.widget_mode_chip, "$label $value")
            }
        }
    }

    private fun idleChipText(context: Context, config: WidgetFocusConfig): Pair<String, String> = when (config.mode) {
        WidgetFocusConfig.MODE_POMODORO -> context.getString(R.string.widget_chip_pomodoro) to
            context.getString(R.string.widget_chip_value_pomodoro, config.pomodoroMinutes, config.shortBreakMinutes)
        WidgetFocusConfig.MODE_STOPWATCH -> context.getString(R.string.widget_chip_stopwatch) to
            context.getString(R.string.widget_chip_value_stopwatch)
        else -> context.getString(R.string.widget_chip_timer) to
            context.getString(R.string.widget_chip_value_timer, config.timerMinutes)
    }

    private fun bindFocusButton(context: Context, views: RemoteViews, snap: NerdWidgetSnapshot) {
        val runningUnpaused = snap.focusActive && !snap.focus.isPaused
        val isPaused = snap.focusActive && snap.focus.isPaused
        views.setInt(
            R.id.widget_focus_button,
            "setBackgroundResource",
            if (runningUnpaused) R.drawable.widget_circle_stop else R.drawable.widget_circle_accent
        )
        views.setImageViewResource(
            R.id.widget_focus_icon,
            if (runningUnpaused) R.drawable.ic_widget_stop else R.drawable.ic_widget_play
        )
        views.setContentDescription(
            R.id.widget_focus_button,
            when {
                isPaused -> context.getString(R.string.widget_cd_resume_focus)
                runningUnpaused -> context.getString(R.string.widget_cd_stop_focus)
                else -> context.getString(R.string.widget_cd_start_focus, snap.config.mode)
            }
        )
        views.setOnClickPendingIntent(R.id.widget_focus_button, toggleFocusPendingIntent(context, snap))
    }

    // ---------------------------------------------------------------- per-app allowances / daily pulse

    private fun bindApps(context: Context, views: RemoteViews, snap: NerdWidgetSnapshot, slots: Int) {
        val openApp = openAppPendingIntent(context)
        val secondary = ContextCompat.getColor(context, R.color.nerd_text_secondary)

        // When no Shield commitment is active, populate the rows with today's Habits & Up Next class
        // so 4x3 and 4x4 stay balanced and purposeful with zero awkward empty whitespace.
        if (!snap.hasActiveCommitment) {
            val hasHabits = snap.habitsScheduledToday > 0
            val hasClass = snap.upNextTitle.isNotBlank()
            if (!hasHabits && !hasClass) {
                views.setViewVisibility(R.id.widget_apps_container, View.GONE)
                return
            }
            views.setViewVisibility(R.id.widget_apps_container, View.VISIBLE)
            views.setViewVisibility(R.id.widget_apps_note, View.GONE)

            val row1 = APP_ROWS[0]
            val row2 = APP_ROWS[1]
            if (hasHabits) {
                views.setViewVisibility(row1.row, View.VISIBLE)
                views.setTextViewText(row1.name, "Habits today")
                views.setTextViewText(row1.value, "${snap.habitsDoneToday}/${snap.habitsScheduledToday}")
                views.setTextColor(row1.value, secondary)
                views.setViewVisibility(row1.bar, View.VISIBLE)
                views.setViewVisibility(row1.barDanger, View.GONE)
                views.setProgressBar(
                    row1.bar,
                    100,
                    WidgetLogicMath.progressPercent(snap.habitsDoneToday, snap.habitsScheduledToday),
                    false
                )
                views.setOnClickPendingIntent(row1.row, openApp)
            } else {
                views.setViewVisibility(row1.row, View.GONE)
            }

            if (hasClass) {
                val target = if (hasHabits) row2 else row1
                if (hasHabits) {
                    views.setViewVisibility(row2.row, View.VISIBLE)
                } else {
                    views.setViewVisibility(row1.row, View.VISIBLE)
                    views.setViewVisibility(row2.row, View.GONE)
                }
                views.setTextViewText(target.name, snap.upNextTitle)
                views.setTextViewText(target.value, snap.upNextMeta)
                views.setTextColor(target.value, secondary)
                views.setViewVisibility(target.bar, View.VISIBLE)
                views.setViewVisibility(target.barDanger, View.GONE)
                views.setProgressBar(target.bar, 100, if (snap.upNextMeta.startsWith("Now")) 100 else 35, false)
                views.setOnClickPendingIntent(target.row, openApp)
            } else {
                views.setViewVisibility(row2.row, View.GONE)
            }
            return
        }
        views.setViewVisibility(R.id.widget_apps_container, View.VISIBLE)

        val danger = ContextCompat.getColor(context, R.color.nerd_danger)
        val visibleApps = snap.apps.take(minOf(slots, APP_ROWS.size))

        APP_ROWS.forEachIndexed { index, ids ->
            val app = visibleApps.getOrNull(index)
            if (app == null) {
                views.setViewVisibility(ids.row, View.GONE)
                return@forEachIndexed
            }
            views.setViewVisibility(ids.row, View.VISIBLE)
            views.setTextViewText(ids.name, app.label)
            if (app.limitReached) {
                views.setTextViewText(ids.value, context.getString(R.string.widget_app_locked))
                views.setTextColor(ids.value, danger)
                views.setViewVisibility(ids.bar, View.GONE)
                views.setViewVisibility(ids.barDanger, View.VISIBLE)
                views.setContentDescription(ids.row, context.getString(R.string.widget_cd_app_row_locked, app.label))
            } else {
                views.setTextViewText(
                    ids.value,
                    context.getString(R.string.widget_app_value, app.usedMinutes, app.limitMinutes)
                )
                views.setTextColor(ids.value, secondary)
                views.setViewVisibility(ids.bar, View.VISIBLE)
                views.setViewVisibility(ids.barDanger, View.GONE)
                views.setProgressBar(ids.bar, 100, WidgetLogicMath.progressPercent(app.usedMinutes, app.limitMinutes), false)
                views.setContentDescription(
                    ids.row,
                    context.getString(R.string.widget_cd_app_row, app.label, app.usedMinutes, app.limitMinutes)
                )
            }
            views.setOnClickPendingIntent(ids.row, openApp)
        }

        when {
            snap.apps.isEmpty() -> {
                views.setViewVisibility(R.id.widget_apps_note, View.VISIBLE)
                views.setTextViewText(R.id.widget_apps_note, context.getString(R.string.widget_apps_empty))
            }
            // "+N more apps" lives in the footer subtitle so this note never adds height to a full layout.
            else -> views.setViewVisibility(R.id.widget_apps_note, View.GONE)
        }
    }

    // ---------------------------------------------------------------- pending intents

    private fun openAppPendingIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            RC_OPEN_APP,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun quickExpensePendingIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            RC_QUICK_EXPENSE,
            Intent(context, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_OPEN_QUICK_EXPENSE, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun cycleModePendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            RC_CYCLE_MODE,
            Intent(context, NerdWidgetProvider::class.java).setAction(NerdWidgetProvider.ACTION_CYCLE_MODE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun skipBreakPendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            RC_SKIP_BREAK,
            Intent(context, NerdWidgetProvider::class.java).setAction(NerdWidgetProvider.ACTION_SKIP_BREAK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun pauseFocusPendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            RC_PAUSE_FOCUS,
            Intent(context, NerdWidgetProvider::class.java).setAction(NerdWidgetProvider.ACTION_PAUSE_FOCUS),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun resumeFocusPendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            RC_RESUME_FOCUS,
            Intent(context, NerdWidgetProvider::class.java).setAction(NerdWidgetProvider.ACTION_RESUME_FOCUS),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun stopFocusPendingIntent(context: Context, requestCode: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, NerdWidgetProvider::class.java).setAction(NerdWidgetProvider.ACTION_STOP_FOCUS),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    /** Resume when paused, stop when running, otherwise start the selected Timer / Pomodoro / Stopwatch. */
    private fun toggleFocusPendingIntent(context: Context, snap: NerdWidgetSnapshot): PendingIntent {
        if (snap.focusActive && snap.focus.isPaused) {
            return resumeFocusPendingIntent(context)
        }
        if (snap.focusActive) {
            return stopFocusPendingIntent(context, RC_TOGGLE_FOCUS)
        }
        val config = snap.config
        val start = Intent(context, FocusTimerService::class.java).apply {
            action = FocusTimerService.ACTION_START
            putExtra(FocusTimerService.EXTRA_MODE, config.mode)
            putExtra(
                FocusTimerService.EXTRA_MINUTES,
                config.minutesForMode.takeIf { it > 0 } ?: WidgetFocusConfig.DEFAULT_MINUTES
            )
            putExtra(FocusTimerService.EXTRA_SHORT_BREAK, config.shortBreakMinutes)
            putExtra(FocusTimerService.EXTRA_LONG_BREAK, config.longBreakMinutes)
            putExtra(FocusTimerService.EXTRA_TITLE, "Widget Focus")
            putExtra(FocusTimerService.EXTRA_CATEGORY, "")
        }
        return PendingIntent.getForegroundService(
            context,
            RC_TOGGLE_FOCUS,
            start,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
