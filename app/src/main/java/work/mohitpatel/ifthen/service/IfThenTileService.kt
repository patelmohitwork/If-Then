package work.mohitpatel.ifthen.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import work.mohitpatel.ifthen.IfThenApp

class IfThenTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val app = applicationContext as IfThenApp
        app.securityManager.isEngineEnabled = !app.securityManager.isEngineEnabled
        app.coordinator.syncEngineState(app.repository.rules.value)
        refreshTile()
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val app = applicationContext as IfThenApp
        val enabled = app.securityManager.isEngineEnabled
        tile.state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "If Then"
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            tile.subtitle = if (enabled) "Engine ON" else "Paused"
        }
        tile.updateTile()
    }
}
