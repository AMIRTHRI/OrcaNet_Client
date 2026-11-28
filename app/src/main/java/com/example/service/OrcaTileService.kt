package com.example.service

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.ui.components.ConnectionStatus

@RequiresApi(Build.VERSION_CODES.N)
class OrcaTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTileState()
    }

    override fun onClick() {
        super.onClick()
        val currentStatus = VpnController.status.value
        if (currentStatus == ConnectionStatus.Connected ||
            currentStatus == ConnectionStatus.Connecting ||
            currentStatus == ConnectionStatus.Reconnecting
        ) {
            VpnController.stopVpn(this)
        } else {
            val prepareIntent = VpnService.prepare(this)
            if (prepareIntent != null) {
                val mainIntent = Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val pending = PendingIntent.getActivity(
                        this,
                        0,
                        mainIntent,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                    )
                    startActivityAndCollapse(pending)
                } else {
                    @Suppress("DEPRECATION")
                    startActivityAndCollapse(mainIntent)
                }
            } else {
                VpnController.updateError(null)
                val intent = Intent(this, OrcaVpnService::class.java).apply {
                    action = OrcaVpnService.ACTION_START
                    VpnController.activeProfile.value?.id?.let { putExtra("profile_id", it) }
                    putExtra("profile_name", VpnController.activeServerName.value ?: "OrcaNet")
                }
                ContextCompat.startForegroundService(this, intent)
                VpnController.updateStatus(ConnectionStatus.Connecting)
            }
        }
        updateTileState()
    }

    private fun updateTileState() {
        val tile = qsTile ?: return
        val status = VpnController.status.value
        val isActive = status == ConnectionStatus.Connected ||
            status == ConnectionStatus.Connecting ||
            status == ConnectionStatus.Reconnecting

        tile.state = if (isActive) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = when (status) {
            ConnectionStatus.Connected -> "OrcaNet"
            ConnectionStatus.Connecting -> "Connecting…"
            ConnectionStatus.Reconnecting -> "Reconnecting…"
            else -> "OrcaNet"
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val serverName = VpnController.activeServerName.value?.takeIf { it.isNotBlank() }
            val downSpeed = VpnController.downlinkSpeed.value
            tile.subtitle = when (status) {
                ConnectionStatus.Connected -> if (serverName != null) "$serverName • ↓$downSpeed" else "Protected • ↓$downSpeed"
                ConnectionStatus.Connecting, ConnectionStatus.Reconnecting -> serverName ?: "Starting tunnel…"
                else -> serverName ?: "Tap to connect"
            }
        }
        tile.icon = Icon.createWithResource(this, R.drawable.orca_icon_1792753208031)
        tile.updateTile()
    }
}
