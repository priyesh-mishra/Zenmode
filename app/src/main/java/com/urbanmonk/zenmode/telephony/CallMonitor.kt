package com.urbanmonk.zenmode.telephony

import android.content.Context
import android.content.pm.PackageManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.urbanmonk.zenmode.session.ZenState
import java.util.concurrent.Executor

/**
 * Stands enforcement down for the duration of a call.
 *
 * Incoming calls are the one thing a session must not block, and answering one
 * means leaving the Zen activity - which is exactly the signal [LockEnforcer]
 * treats as an escape attempt. Flipping [ZenState.inCall] suppresses that.
 *
 * This governs the *lock*, not the audio. Ambient playback ducks via audio focus
 * instead, which also covers alarms and notifications that never touch telephony
 * state.
 */
class CallMonitor(context: Context) {

    private val appContext = context.applicationContext
    private val telephonyManager = appContext.getSystemService(TelephonyManager::class.java)
    private val executor: Executor = ContextCompat.getMainExecutor(appContext)

    private var callback: TelephonyCallback? = null

    private inner class StateCallback :
        TelephonyCallback(), TelephonyCallback.CallStateListener {
        override fun onCallStateChanged(state: Int) {
            ZenState.inCall = state != TelephonyManager.CALL_STATE_IDLE

            // Coming off a call, the user is dropped back at whatever the dialer
            // left on screen. Give the lock activity a moment to come forward
            // again before enforcement resumes, or the first frame after hang-up
            // reads as an escape and locks the screen immediately.
            if (!ZenState.inCall) ZenState.suppressFor(POST_CALL_GRACE_MS)
        }
    }

    fun start() {
        if (callback != null) return
        if (!hasPhoneStatePermission()) return

        val cb = StateCallback()
        callback = cb
        telephonyManager?.registerTelephonyCallback(executor, cb)
    }

    fun stop() {
        callback?.let { telephonyManager?.unregisterTelephonyCallback(it) }
        callback = null
        ZenState.inCall = false
    }

    private fun hasPhoneStatePermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            android.Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

    private companion object {
        const val POST_CALL_GRACE_MS = 2_500L
    }
}
