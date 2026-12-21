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

    /** True while a phone or app call rings or runs. Enforcement stands down entirely. */
    @Volatile
    var inCall: Boolean = false

    /** Whether the Zen screen is in front, so a finished call knows to bring it back. */
    @Volatile
    var lockScreenVisible: Boolean = false

    /** Set while the session is being torn down, so teardown does not self-lock. */
    @Volatile
    var sessionEnding: Boolean = false

    @Volatile
    private var suppressUntilElapsed: Long = 0L

    /**
     * Suppress enforcement briefly. Needed around moments where *we* cause the
     * lock screen to lose focus - the permission prompts during start-up, our own
     * teardown - none of which are the user trying to escape.
     */
    fun suppressFor(millis: Long) {
        suppressUntilElapsed = SystemClock.elapsedRealtime() + millis
    }

    val suppressedMillis: Long
        get() = (suppressUntilElapsed - SystemClock.elapsedRealtime()).coerceAtLeast(0L)

    val isSuppressed: Boolean
        get() = suppressedMillis > 0L

    fun reset() {
        inCall = false
        sessionEnding = false
        suppressUntilElapsed = 0L
    }
}
