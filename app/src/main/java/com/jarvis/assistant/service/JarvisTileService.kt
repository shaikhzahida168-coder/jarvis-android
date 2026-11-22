package com.jarvis.assistant.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.jarvis.assistant.MainActivity

/**
 * The "Jarvis" button in your Quick Settings panel (swipe down from the top).
 * Tapping it opens Jarvis and starts listening straight away.
 * Add it via: swipe down -> edit (pencil) -> drag "Jarvis" into the panel.
 */
class JarvisTileService : TileService() {

    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = "Jarvis"
            updateTile()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        val intent = MainActivity.listenIntent(this)
        if (Build.VERSION.SDK_INT >= 34) {
            // Android 14+ requires a PendingIntent here.
            val pending = PendingIntent.getActivity(
                this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            startActivityAndCollapse(pending)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
