package ai.jarvis.mobile

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class JarvisOfflineTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val enabled = !prefs.getBoolean(KEY_OFFLINE, false)
        prefs.edit().putBoolean(KEY_OFFLINE, enabled).apply()
        refreshTile()
    }

    private fun refreshTile() {
        val enabled = getSharedPreferences(PREFS, MODE_PRIVATE)
            .getBoolean(KEY_OFFLINE, false)
        qsTile?.apply {
            state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = if (enabled) "JARVIS: офлайн" else "JARVIS: онлайн"
            contentDescription = if (enabled) {
                "Офлайн-режим JARVIS включён"
            } else {
                "Офлайн-режим JARVIS выключен"
            }
            updateTile()
        }
    }

    companion object {
        const val PREFS = "jarvis_settings"
        const val KEY_OFFLINE = "offline_mode"
    }
}
