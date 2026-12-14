package com.jarvis.assistant

import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.os.Build

class JarvisQuickTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        updateTileState()
    }

    override fun onClick() {
        super.onClick()
        val active = getSharedPreferences("jarvis_v2", MODE_PRIVATE)
            .getBoolean("wake_service_enabled", false)
        if (active) {
            stopService(Intent(this, JarvisWakeService::class.java))
            getSharedPreferences("jarvis_v2", MODE_PRIVATE).edit()
                .putBoolean("wake_service_enabled", false).apply()
        } else {
            val start = Intent(this, JarvisWakeService::class.java).setAction(JarvisWakeService.ACTION_START_WITH_GREETING)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(start)
                else startService(start)
                getSharedPreferences("jarvis_v2", MODE_PRIVATE).edit()
                    .putBoolean("wake_service_enabled", true).apply()
            } catch (_: Exception) {
                getSharedPreferences("jarvis_v2", MODE_PRIVATE).edit()
                    .putBoolean("wake_service_enabled", false).apply()
            }
        }
        updateTileState()
    }

    private fun updateTileState() {
        val active = getSharedPreferences("jarvis_v2", MODE_PRIVATE)
            .getBoolean("wake_service_enabled", false)
        qsTile?.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        qsTile?.label = if (active) "JARVIS ON" else "JARVIS"
        qsTile?.updateTile()
    }
}
