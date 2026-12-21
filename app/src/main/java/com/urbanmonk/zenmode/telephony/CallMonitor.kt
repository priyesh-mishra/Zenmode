package com.urbanmonk.zenmode.telephony

import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.SystemClock
import android.telecom.TelecomManager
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
 * Phone calls arrive through the callback. App calls (WhatsApp, Telegram, Meet)
 * never reach telephony state, so the session service also calls [poll].
 *
 * This governs the *lock*, not the audio. Ambient playback ducks via audio focus
 * instead, which also covers alarms and notifications that never touch telephony
 * state.
 */
class CallMonitor(context: Context, private val onCallEnded: () -> Unit) {

    private val appContext = context.applicationContext
    private val telephonyManager = appContext.getSystemService(TelephonyManager::class.java)
    private val executor: Executor = ContextCompat.getMainExecutor(appContext)

    private var callback: TelephonyCallback? = null

    private inner class StateCallback :
        TelephonyCallback(), TelephonyCallback.CallStateListener {
        override fun onCallStateChanged(state: Int) {
            phoneCall = state != TelephonyManager.CALL_STATE_IDLE
            poll()
        }
    }

    private var phoneCall = false
    private var lastLiveElapsed = 0L

    /** Refreshes [ZenState.inCall]. Main thread. */
    fun poll() {
        if (phoneCall || isCallLive(appContext)) {
            lastLiveElapsed = SystemClock.elapsedRealtime()
            ZenState.inCall = true
            return
        }
        // An app call goes quiet between its ringtone and the conversation, so
        // only a few seconds of silence count as hanging up.
        if (!ZenState.inCall || SystemClock.elapsedRealtime() - lastLiveElapsed < HANG_UP_MS) return
        ZenState.inCall = false

        // Coming off a call, the user is dropped back at whatever the dialer
        // left on screen. Give the lock activity a moment to come forward
        // again before enforcement resumes, or the first frame after hang-up
        // reads as an escape and locks the screen immediately.
        ZenState.suppressFor(POST_CALL_GRACE_MS)
        onCallEnded()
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

    private fun hasPhoneStatePermission(): Boolean = hasPhoneStatePermission(appContext)

    companion object {
        private const val POST_CALL_GRACE_MS = 2_500L
        private const val HANG_UP_MS = 2_500L

        private fun hasPhoneStatePermission(context: Context): Boolean =
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.READ_PHONE_STATE
            ) == PackageManager.PERMISSION_GRANTED

        /** Any call ringing or running right now, from the phone or from an app. */
        fun isCallLive(context: Context): Boolean {
            val audio = context.getSystemService(AudioManager::class.java)
            // Ringing or talking: apps put the audio system in communication mode.
            if (audio != null && audio.mode > AudioManager.MODE_NORMAL) return true
            // An app playing its own ringtone.
            if (audio?.activePlaybackConfigurations.orEmpty().any {
                    it.audioAttributes.usage == AudioAttributes.USAGE_NOTIFICATION_RINGTONE
                }) return true
            // Also covers app calls registered with Android's call system.
            return hasPhoneStatePermission(context) && runCatching {
                @android.annotation.SuppressLint("MissingPermission")
                val live = context.getSystemService(TelecomManager::class.java)?.isInCall == true
                live
            }.getOrDefault(false)
        }
    }
}
