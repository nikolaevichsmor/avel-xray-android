package io.github.nikolaevichsmor.avel.service

import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.nikolaevichsmor.avel.AvelApp
import io.github.nikolaevichsmor.avel.ui.MainActivity

class AvelTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        syncTile()
    }

    override fun onClick() {
        super.onClick()
        val phase = TunnelState.snapshot.value.phase
        if (phase == TunnelPhase.RUNNING || phase == TunnelPhase.STARTING) {
            val stopIntent = Intent(this, AvelVpnService::class.java).setAction(AvelVpnService.ACTION_STOP)
            startService(stopIntent)
            syncTile()
            return
        }

        val app = application as AvelApp
        if (app.repository.current.selectedNode == null || VpnService.prepare(this) != null) {
            val openIntent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pi = android.app.PendingIntent.getActivity(
                    this,
                    2,
                    openIntent,
                    android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
                )
                startActivityAndCollapse(pi)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(openIntent)
            }
            return
        }

        val startIntent = Intent(this, AvelVpnService::class.java).setAction(AvelVpnService.ACTION_START)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(startIntent)
        } else {
            startService(startIntent)
        }
        syncTile()
    }

    private fun syncTile() {
        val tile = qsTile ?: return
        val snap = TunnelState.snapshot.value
        tile.state = when (snap.phase) {
            TunnelPhase.RUNNING, TunnelPhase.STARTING -> Tile.STATE_ACTIVE
            TunnelPhase.STOPPED, TunnelPhase.STOPPING, TunnelPhase.ERROR -> Tile.STATE_INACTIVE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when (snap.phase) {
                TunnelPhase.RUNNING -> snap.activeNodeName.ifBlank { "Connected" }
                TunnelPhase.STARTING -> "Starting"
                TunnelPhase.STOPPING -> "Stopping"
                TunnelPhase.ERROR -> "Error"
                TunnelPhase.STOPPED -> "Off"
            }
        }
        tile.updateTile()
    }
}
