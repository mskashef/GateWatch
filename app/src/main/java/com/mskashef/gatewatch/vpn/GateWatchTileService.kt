package com.mskashef.gatewatch.vpn

import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.mskashef.gatewatch.MainActivity
import com.mskashef.gatewatch.R

/**
 * Quick Settings tile allowing one-tap start/stop of GateWatch VPN from the shade.
 */
class GateWatchTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val running = VpnStatusBus.state.value.isRunning
        if (running) {
            GateWatchVpnService.stop(this)
            refreshTile(forceState = false)
        } else {
            val prepareIntent = VpnService.prepare(this)
            if (prepareIntent != null) {
                val openApp = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val pi = android.app.PendingIntent.getActivity(
                        this,
                        0,
                        openApp,
                        android.app.PendingIntent.FLAG_IMMUTABLE
                    )
                    startActivityAndCollapse(pi)
                } else {
                    @Suppress("DEPRECATION")
                    startActivityAndCollapse(openApp)
                }
            } else {
                GateWatchVpnService.start(this)
                refreshTile(forceState = true)
            }
        }
    }

    private fun refreshTile(forceState: Boolean? = null) {
        val tile = qsTile ?: return
        val running = forceState ?: VpnStatusBus.state.value.isRunning
        tile.state = if (running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.app_name)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = getString(
                if (running) R.string.tile_state_on else R.string.tile_state_off
            )
        }
        tile.updateTile()
    }
}
