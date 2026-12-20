package org.commitmentblocker.focus

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Android Quick Settings Tile allowing 1-tap 25-minute DND Focus Mode
 * directly from the notification shade without opening Nerd.
 */
@AndroidEntryPoint
class NerdFocusTileService : TileService() {

    @Inject lateinit var controller: FocusTimerController

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val running = controller.state.value.isRunning
        if (running) {
            FocusTimerService.stop(this)
        } else {
            FocusTimerService.start(
                context = this,
                mode = "Timer",
                plannedMinutes = 25,
                title = "Quick Focus",
                category = "",
                taskId = null
            )
        }
        refreshTile()
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val running = controller.state.value.isRunning
        tile.state = if (running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = if (running) "Nerd Focus On" else "Nerd Focus 25m"
        tile.updateTile()
    }
}
