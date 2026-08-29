package com.urbanmonk.zenmode.session

import android.os.SystemClock

/**
 * Cross-component enforcement flags.
 *
 * The lock activity, the session service and the call monitor all need to agree
 * on whether a screen-lock is currently appropriate, and they run on different
 * threads with no shared owner. These are deliberately plain volatile fields
 * rather than flows: [LockEnforcer] reads them on the main thread inside
 * lifecycle callbacks where a suspending read would arrive too late to matter.
 */
object ZenState {

    /** True between RINGING/OFFHOOK and IDLE. Enforcement stands down entirely. */
    @Volatile
    var inCall: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            callStateListener?.invoke(value)
        }

    /**
     * Notified each time [inCall] flips, on whatever thread set it - [CallMonitor]
     * runs on the main thread, which is what the lock activity relies on.
     *
     * Standing enforcement down is not enough to let a call through: the lock
     * activity also holds the task in screen pinning, and a pinned task draws over
     * the incoming-call screen, so the phone rings but the Answer button never
     * appears. The activity registers here to drop pinning for the duration of a
     * call and restore it afterwards.
     */
    @Volatile
    var callStateListener: ((Boolean) -> Unit)? = null

    /** Set while the session is being torn down, so teardown does not self-lock. */
    @Volatile
    var sessionEnding: Boolean = false

    @Volatile
    private var suppressUntilElapsed: Long = 0L

    /**
     * Suppress enforcement briefly. Needed around moments where *we* cause the
     * lock screen to lose focus - the screen-pinning confirmation dialog, the
     * permission prompts during start-up, our own teardown - none of which are
     * the user trying to escape.
     */
    fun suppressFor(millis: Long) {
        suppressUntilElapsed = SystemClock.elapsedRealtime() + millis
    }

    val isSuppressed: Boolean
        get() = SystemClock.elapsedRealtime() < suppressUntilElapsed

    fun reset() {
        inCall = false
        sessionEnding = false
        suppressUntilElapsed = 0L
    }
}
