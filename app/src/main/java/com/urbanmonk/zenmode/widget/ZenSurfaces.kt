package com.urbanmonk.zenmode.widget

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.service.quicksettings.TileService
import android.util.Log
import com.urbanmonk.zenmode.tile.ZenTileService
import com.urbanmonk.zenmode.ui.MainActivity

/**
 * The surfaces outside the app that mirror session state: the Quick Settings
 * tile and the home-screen widget. Called whenever a session starts or ends.
 */
object ZenSurfaces {

    private const val TAG = "ZenSurfaces"

    fun refresh(context: Context) {
        val app = context.applicationContext
        try {
            TileService.requestListeningState(app, ComponentName(app, ZenTileService::class.java))
        } catch (e: RuntimeException) {
            // Tile not added, or the system refused the request. Not fatal.
            Log.d(TAG, "Tile refresh skipped", e)
        }
        ZenWidgetProvider.updateAll(app)
    }

    /**
     * Starts a session at the last-used length, going through MainActivity so
     * the setup checks and the "already running" redirect stay in one place.
     */
    fun quickStartIntent(context: Context): Intent =
        Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_QUICK_START, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
}
