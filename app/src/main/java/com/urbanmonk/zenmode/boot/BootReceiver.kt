package com.urbanmonk.zenmode.boot

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.urbanmonk.zenmode.schedule.Scheduler
import com.urbanmonk.zenmode.session.SessionStore
import com.urbanmonk.zenmode.ui.ZenLockActivity

/**
 * Re-arms an interrupted session after a reboot.
 *
 * Rebooting is the cheapest way out of a session, so resuming here is what makes
 * the lock worth anything. Two constraints shape this:
 *
 *  1. It launches the activity, never the service. A `mediaPlayback` foreground
 *     service started from a background receiver would not have While-In-Use
 *     capability and its audio would be silently muted on Android 17. The
 *     activity starts the service once it is visible.
 *  2. Starting an activity from a receiver needs a background-activity-start
 *     exemption. Holding SYSTEM_ALERT_WINDOW provides one - that permission is
 *     requested during onboarding for this reason alone, not to draw an overlay.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

        // Alarms are wiped by a reboot, so every stored schedule must be re-armed.
        Scheduler.armAll(context)

        val store = SessionStore(context)
        if (!store.isActive) return

        // Credit the time the device spent powered off before deciding whether
        // there is anything left to resume.
        if (store.tick() <= 0L) return

        try {
            context.startActivity(ZenLockActivity.intent(context))
        } catch (e: SecurityException) {
            // No background-activity-start exemption - typically the overlay
            // permission was revoked. The session stays active and the ongoing
            // notification remains the way back in.
            Log.w(TAG, "Could not relaunch lock screen after boot", e)
        }
    }

    private companion object {
        const val TAG = "BootReceiver"
    }
}
