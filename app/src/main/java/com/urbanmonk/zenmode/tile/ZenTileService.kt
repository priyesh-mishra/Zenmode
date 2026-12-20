package com.urbanmonk.zenmode.tile

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.urbanmonk.zenmode.R
import com.urbanmonk.zenmode.session.SessionStore
import com.urbanmonk.zenmode.settings.AppLanguage
import com.urbanmonk.zenmode.settings.ZenPrefs
import com.urbanmonk.zenmode.ui.ZenLockActivity
import com.urbanmonk.zenmode.ui.components.formatDuration
import com.urbanmonk.zenmode.widget.ZenSurfaces

/**
 * Quick Settings tile: one tap from the shade starts a session at the last
 * length used. While a session runs the tile shows as active and tapping it
 * returns to the Zen screen.
 */
class ZenTileService : TileService() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        val active = SessionStore(this).isActive
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.tile_label)
        tile.subtitle = if (active) {
            getString(R.string.tile_subtitle_active)
        } else {
            formatDuration(this, ZenPrefs(this).lastDurationSeconds)
        }
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        val launch = {
            val intent = if (SessionStore(this).isActive) {
                ZenLockActivity.intent(this)
            } else {
                ZenSurfaces.quickStartIntent(this)
            }
            launchAndCollapse(intent)
        }
        // From the lock screen, ask for the PIN first: starting a focus session
        // is fine, but the shade must not become a way past the keyguard.
        if (isLocked) unlockAndRun(launch) else launch()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun launchAndCollapse(intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(
                    this, 0, intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
