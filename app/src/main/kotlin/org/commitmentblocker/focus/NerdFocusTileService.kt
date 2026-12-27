package org.commitmentblocker.focus

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.commitmentblocker.persistence.AppPreferencesDataStore
import org.commitmentblocker.persistence.WidgetFocusConfig
import javax.inject.Inject

/**
 * Android Quick Settings Tile allowing 1-tap DND Focus Mode directly from the notification shade,
 * respecting the user's preferred Focus mode and duration from [WidgetFocusConfig].
 */
@AndroidEntryPoint
class NerdFocusTileService : TileService() {

    @Inject lateinit var controller: FocusTimerController
    @Inject lateinit var preferences: AppPreferencesDataStore

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var listenJob: Job? = null
    @Volatile
    private var lastConfig: WidgetFocusConfig = WidgetFocusConfig()

    override fun onStartListening() {
        super.onStartListening()
        listenJob?.cancel()
        listenJob = scope.launch {
            lastConfig = runCatching { preferences.getWidgetFocusConfig() }.getOrDefault(WidgetFocusConfig())
            controller.state.collectLatest { state ->
                renderTile(state.isRunning, state.formattedRemaining, lastConfig)
            }
        }
    }

    override fun onStopListening() {
        listenJob?.cancel()
        listenJob = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val running = controller.state.value.isRunning
        if (running) {
            renderTile(isRunning = false, formattedRemaining = "", config = lastConfig)
            FocusTimerService.stop(this)
        } else {
            // Start synchronously inside onClick() so TileService's Android 12+ foreground-service
            // start exemption is preserved instead of lost across a Dispatchers.IO hop.
            val cfg = lastConfig
            val minutes = cfg.minutesForMode.takeIf { it > 0 } ?: WidgetFocusConfig.DEFAULT_MINUTES
            FocusTimerService.start(
                context = this,
                mode = cfg.mode,
                plannedMinutes = minutes,
                title = "Quick Focus",
                category = "",
                taskId = null,
                shortBreakMinutes = cfg.shortBreakMinutes,
                longBreakMinutes = cfg.longBreakMinutes
            )
            renderTile(isRunning = true, formattedRemaining = "", config = cfg)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun renderTile(isRunning: Boolean, formattedRemaining: String, config: WidgetFocusConfig) {
        val tile = qsTile ?: return
        tile.state = if (isRunning) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = if (isRunning) {
            if (formattedRemaining.isNotBlank()) "Focus · $formattedRemaining" else "Nerd Focus On"
        } else {
            when (config.mode) {
                WidgetFocusConfig.MODE_STOPWATCH -> "Nerd Stopwatch"
                WidgetFocusConfig.MODE_POMODORO -> "Pomodoro ${config.pomodoroMinutes}m"
                else -> "Nerd Focus ${config.timerMinutes}m"
            }
        }
        tile.updateTile()
    }

    companion object {
        fun requestRefresh(context: Context) {
            try {
                requestListeningState(context, ComponentName(context, NerdFocusTileService::class.java))
            } catch (_: Exception) {
            }
        }
    }
}
