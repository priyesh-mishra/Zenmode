package com.urbanmonk.zenmode.enforce

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import com.urbanmonk.zenmode.admin.ZenDeviceAdminReceiver
import com.urbanmonk.zenmode.session.SessionStore
import com.urbanmonk.zenmode.session.ZenState
import com.urbanmonk.zenmode.telephony.CallMonitor

/**
 * Turns "the user left the Zen screen" into a screen lock.
 *
 * DevicePolicyManager.lockNow() is the whole enforcement mechanism. It needs only
 * the force-lock device-admin policy, which survived the device-admin deprecation
 * for consumer apps, and unlike an overlay it does not need to out-draw the
 * system UI - the notification shade and Recents are irrelevant once the screen
 * is off behind a keyguard.
 */
class LockEnforcer(context: Context) {

    private val appContext = context.applicationContext
    private val dpm = appContext.getSystemService(DevicePolicyManager::class.java)
    private val powerManager = appContext.getSystemService(PowerManager::class.java)
    private val store = SessionStore(appContext)
    private val adminComponent = ZenDeviceAdminReceiver.componentName(appContext)

    @Volatile
    private var lastLockElapsed = 0L

    fun enforce(reason: String) {
        if (!store.isActive) return
        if (ZenState.sessionEnding || ZenState.inCall || ZenState.isSuppressed) return

        // The screen being off is the goal state, not a trigger. Without this
        // guard lockNow() would loop: locking pauses the activity and drops its
        // window focus, which calls straight back into enforce().
        if (powerManager?.isInteractive != true) return

        // Asked directly as well: the call flag can trail a call by a second.
        if (CallMonitor.isCallLive(appContext)) return

        val now = SystemClock.elapsedRealtime()
        if (now - lastLockElapsed < MIN_LOCK_INTERVAL_MS) return

        if (dpm?.isAdminActive(adminComponent) != true) {
            Log.w(TAG, "Cannot enforce ($reason): device admin is not active")
            return
        }

        lastLockElapsed = now
        try {
            dpm.lockNow()
        } catch (e: SecurityException) {
            // Only reachable if force-lock was revoked between the check above
            // and the call. Nothing to recover here beyond not crashing.
            Log.e(TAG, "lockNow() denied", e)
        }
    }

    private companion object {
        const val TAG = "LockEnforcer"

        // Long enough that a single escape attempt produces one lock rather than
        // a burst, short enough that a fast Settings dash still gets caught.
        const val MIN_LOCK_INTERVAL_MS = 700L
    }
}
