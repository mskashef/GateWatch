package com.mskashef.gatewatch.vpn

import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.mskashef.gatewatch.GateWatchApp
import com.mskashef.gatewatch.MainActivity
import com.mskashef.gatewatch.R
import com.mskashef.gatewatch.data.ProxyMode

/**
 * Quick Settings tile allowing one-tap toggle of GateWatch VPN from the shade.
 * In Always-on Firewall mode, tapping toggles between Proxy (Xray/External) and Direct
 * while keeping the firewall alive.
 */
class GateWatchTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val app = application as GateWatchApp
        val settings = app.settingsStore.settings.value
        val state = VpnStatusBus.state.value

        if (state.isRunning) {
            if (settings.alwaysOnFirewallMode) {
                val nextMode = if (state.proxyMode == ProxyMode.DIRECT) {
                    settings.lastProxyMode
                } else {
                    ProxyMode.DIRECT
                }
                app.settingsStore.setProxyMode(nextMode)
                GateWatchVpnService.restart(this)
                refreshTile(forceActive = nextMode != ProxyMode.DIRECT)
            } else {
                GateWatchVpnService.stop(this)
                refreshTile(forceActive = false)
            }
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
                refreshTile(forceActive = true)
            }
        }
    }

    private fun refreshTile(forceActive: Boolean? = null) {
        val tile = qsTile ?: return
        val app = application as GateWatchApp
        val settings = app.settingsStore.settings.value
        val state = VpnStatusBus.state.value
        val active = forceActive ?: if (settings.alwaysOnFirewallMode) {
            state.isRunning && state.proxyMode != ProxyMode.DIRECT
        } else {
            state.isRunning
        }
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.app_name)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                active -> getString(R.string.tile_state_on)
                state.isRunning && settings.alwaysOnFirewallMode -> getString(R.string.home_mode_direct)
                else -> getString(R.string.tile_state_off)
            }
        }
        tile.updateTile()
    }
}
