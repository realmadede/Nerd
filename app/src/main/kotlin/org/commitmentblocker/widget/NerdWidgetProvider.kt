package org.commitmentblocker.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.commitmentblocker.focus.FocusTimerService
import org.commitmentblocker.persistence.WidgetFocusConfig
import org.commitmentblocker.persistence.WidgetRefreshSignal

/**
 * Nerd Home Screen widget — responsive (compact / 4x2 / 4x3 / 4x4):
 * - Hero: live Barlow Condensed countdown or stopwatch while Focus runs, otherwise the Shield
 *   commitment countdown ("25D"), numbered exactly like the Shield tab.
 * - Discipline Score ring (live), ticked commitment ruler, today's Focus time and spend.
 * - Mode chip + one-tap button start/stop Timer, Pomodoro (with skip-break) or Stopwatch.
 * - Larger sizes list your per-app daily allowances.
 *
 * Rendering lives in [NerdWidgetRenderer]; data in [NerdWidgetDataLoader].
 */
class NerdWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        renderAsync(context, goAsync(), appWidgetManager, appWidgetIds)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        renderAsync(context, goAsync(), appWidgetManager, intArrayOf(appWidgetId))
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_CYCLE_MODE -> cycleMode(context, goAsync())
            ACTION_STOP_FOCUS -> handleFocusAction(context, goAsync(), FocusControl.STOP)
            ACTION_SKIP_BREAK -> handleFocusAction(context, goAsync(), FocusControl.SKIP_BREAK)
            ACTION_PAUSE_FOCUS -> handleFocusAction(context, goAsync(), FocusControl.PAUSE)
            ACTION_RESUME_FOCUS -> handleFocusAction(context, goAsync(), FocusControl.RESUME)
            WidgetRefreshSignal.ACTION_REFRESH,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, NerdWidgetProvider::class.java))
                if (ids.isNotEmpty()) renderAsync(context, goAsync(), manager, ids)
            }
            else -> super.onReceive(context, intent)
        }
    }

    private enum class FocusControl { STOP, SKIP_BREAK, PAUSE, RESUME }

    /**
     * Handles Stop / Pause / Resume / Skip Break safely via broadcast: if the service is running
     * we forward to [FocusTimerService]; if the widget was stale after process death we recover or
     * clear any lingering flag and redraw cleanly.
     */
    private fun handleFocusAction(context: Context, pending: BroadcastReceiver.PendingResult, control: FocusControl) {
        widgetScope.launch {
            try {
                val ep = EntryPointAccessors.fromApplication(
                    context.applicationContext,
                    NerdWidgetEntryPoint::class.java
                )
                val isRunning = ep.focusTimerController().state.value.isRunning
                val hasPersisted = ep.preferences().getActiveFocusSnapshotNow() != null
                if (isRunning) {
                    when (control) {
                        FocusControl.STOP -> FocusTimerService.stop(context)
                        FocusControl.SKIP_BREAK -> FocusTimerService.skipBreak(context)
                        FocusControl.PAUSE -> FocusTimerService.pause(context)
                        FocusControl.RESUME -> FocusTimerService.resume(context)
                    }
                } else if (hasPersisted && control == FocusControl.RESUME) {
                    FocusTimerService.recoverIfNeeded(context)
                } else {
                    ep.preferences().setFocusSessionActive(false)
                    ep.preferences().setFocusSessionEndEpochMs(0L)
                    ep.preferences().clearActiveFocusSnapshot()
                    val manager = AppWidgetManager.getInstance(context)
                    val ids = manager.getAppWidgetIds(ComponentName(context, NerdWidgetProvider::class.java))
                    if (ids.isNotEmpty()) render(context, manager, ids)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Widget focus action failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    /** Idle-only: Timer → Pomodoro → Stopwatch → Timer. Ignored if a session is already running. */
    private fun cycleMode(context: Context, pending: BroadcastReceiver.PendingResult) {
        widgetScope.launch {
            try {
                val ep = EntryPointAccessors.fromApplication(
                    context.applicationContext,
                    NerdWidgetEntryPoint::class.java
                )
                if (!ep.focusTimerController().state.value.isRunning) {
                    val current = ep.preferences().getWidgetFocusConfig().mode
                    ep.preferences().setWidgetFocusMode(WidgetFocusConfig.nextMode(current))
                }
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, NerdWidgetProvider::class.java))
                if (ids.isNotEmpty()) render(context, manager, ids)
            } catch (e: Exception) {
                Log.w(TAG, "Widget mode change failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    private fun renderAsync(
        context: Context,
        pending: BroadcastReceiver.PendingResult,
        manager: AppWidgetManager,
        ids: IntArray
    ) {
        widgetScope.launch {
            try {
                render(context, manager, ids)
            } catch (e: Exception) {
                Log.w(TAG, "Widget render failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        /** Mode-chip tap while idle. Handled by this provider (not exported, so only Nerd can send it). */
        const val ACTION_CYCLE_MODE = "org.commitmentblocker.widget.ACTION_CYCLE_MODE"
        const val ACTION_STOP_FOCUS = "org.commitmentblocker.widget.ACTION_STOP_FOCUS"
        const val ACTION_SKIP_BREAK = "org.commitmentblocker.widget.ACTION_SKIP_BREAK"
        const val ACTION_PAUSE_FOCUS = "org.commitmentblocker.widget.ACTION_PAUSE_FOCUS"
        const val ACTION_RESUME_FOCUS = "org.commitmentblocker.widget.ACTION_RESUME_FOCUS"

        private const val TAG = "NerdWidget"

        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        private suspend fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val snapshot = NerdWidgetDataLoader.load(context)
            ids.forEach { id ->
                val views = NerdWidgetRenderer.build(context, snapshot, manager.getAppWidgetOptions(id))
                manager.updateAppWidget(id, views)
            }
        }

        /** Redraws every placed widget. Safe to call from anywhere in the app (never throws). */
        fun refreshAll(context: Context) {
            WidgetRefreshSignal.send(context)
        }
    }
}
