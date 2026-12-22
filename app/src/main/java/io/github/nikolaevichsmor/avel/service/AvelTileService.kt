package io.github.nikolaevichsmor.avel.service

import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.service.quicksettings.PendingIntentActivityWrapper
import androidx.core.service.quicksettings.TileServiceCompat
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
            try {
                startService(stopIntent)
            } catch (_: Exception) {
            }
            syncTile()
            return
        }

        val app = application as AvelApp
        if (app.repository.current.selectedNode == null || VpnService.prepare(this) != null) {
            val openIntent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val wrapper = PendingIntentActivityWrapper(
                this,
                2,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT,
                false,
            )
            TileServiceCompat.startActivityAndCollapse(this, wrapper)
            return
        }

        val startIntent = Intent(this, AvelVpnService::class.java).setAction(AvelVpnService.ACTION_START)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(startIntent)
            } else {
                startService(startIntent)
            }
        } catch (_: Exception) {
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
