package com.urbanmonk.zenmode.session

import android.content.Context
import android.os.SystemClock
import com.urbanmonk.zenmode.widget.ZenSurfaces
import kotlin.math.max
import kotlin.math.min

/**
 * Persisted countdown for a Zen session.
 *
 * Time is stored as *remaining* rather than as an end timestamp, and is credited
 * forward on each tick. Without a Device Owner we cannot set
 * DISALLOW_CONFIG_DATE_TIME, so the wall clock is user-mutable and cannot be
 * trusted on its own: an end-timestamp scheme would let anyone finish a session
 * instantly by moving the system clock forward.
 *
 * Each tick credits `min(monotonicDelta, wallDelta)`. Winding the clock forward
 * inflates only the wall delta, so the monotonic delta caps the credit and the
 * session does not advance. Winding it backwards produces a negative wall delta,
 * which clamps to zero.
 *
 * Reboots are the one gap: SystemClock.elapsedRealtime() resets to zero, so
 * there is no monotonic source spanning the restart and we fall back to the wall
 * clock for that single interval. This is a deliberate trade. Refusing to credit
 * offline time would be stricter, but a phone that dies overnight would then
 * resume a locked session in the morning, which is a worse failure than the
 * narrow bypass of rebooting with an altered clock.
 */
class SessionStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // Process-wide, not per instance: the lock activity and the service each
    // hold their own SessionStore and both tick, and the active -> ended
    // transition (which records history) must happen exactly once.
    private val lock = LOCK

    val isActive: Boolean
        get() = prefs.getBoolean(KEY_ACTIVE, false)

    val totalMillis: Long
        get() = prefs.getLong(KEY_TOTAL, 0L)

    val remainingMillis: Long
        get() = prefs.getLong(KEY_REMAINING, 0L)

    fun start(durationMillis: Long) = synchronized(lock) {
        prefs.edit()
            .putBoolean(KEY_ACTIVE, true)
            .putLong(KEY_TOTAL, durationMillis)
            .putLong(KEY_REMAINING, durationMillis)
            .putLong(KEY_LAST_ELAPSED, SystemClock.elapsedRealtime())
            .putLong(KEY_LAST_WALL, System.currentTimeMillis())
            .apply()
        ZenState.reset()
        ZenSurfaces.refresh(appContext)
    }

    /**
     * Credits elapsed time against the session and returns what is left.
     * Returns 0 once the session is over; callers treat that as the end signal.
     */
    fun tick(): Long = synchronized(lock) {
        if (!isActive) return 0L

        val nowElapsed = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        val lastElapsed = prefs.getLong(KEY_LAST_ELAPSED, nowElapsed)
        val lastWall = prefs.getLong(KEY_LAST_WALL, nowWall)

        val monotonicDelta = nowElapsed - lastElapsed
        val wallDelta = nowWall - lastWall

        val credit = if (monotonicDelta < 0L) {
            // elapsedRealtime went backwards, so the device rebooted between
            // ticks. The wall clock is all we have for this interval.
            max(0L, wallDelta)
        } else {
            min(monotonicDelta, max(0L, wallDelta))
        }

        val remaining = max(0L, prefs.getLong(KEY_REMAINING, 0L) - credit)

        val editor = prefs.edit()
            .putLong(KEY_REMAINING, remaining)
            .putLong(KEY_LAST_ELAPSED, nowElapsed)
            .putLong(KEY_LAST_WALL, nowWall)
        if (remaining == 0L) editor.putBoolean(KEY_ACTIVE, false)
        editor.apply()

        if (remaining == 0L) {
            // The one place a session completes: record it while still holding
            // the lock, so a second ticker sees isActive == false and skips.
            SessionHistory(appContext).record(focusedMillis = totalMillis, completed = true)
            ZenSurfaces.refresh(appContext)
        }

        remaining
    }

    /**
     * Ends the session before the timer ran out - the emergency exit, or device
     * admin being switched off mid-session. Records the time actually spent as
     * an early end, which does not count towards the streak.
     */
    fun abort() = synchronized(lock) {
        if (!isActive) return@synchronized
        tick()
        if (!isActive) return@synchronized // ran out on this very tick
        val focused = (totalMillis - remainingMillis).coerceAtLeast(0L)
        prefs.edit()
            .putBoolean(KEY_ACTIVE, false)
            .putLong(KEY_REMAINING, 0L)
            .apply()
        SessionHistory(appContext).record(focusedMillis = focused, completed = false)
        ZenSurfaces.refresh(appContext)
    }

    fun finish() = synchronized(lock) {
        prefs.edit()
            .putBoolean(KEY_ACTIVE, false)
            .putLong(KEY_REMAINING, 0L)
            .apply()
    }

    private companion object {
        val LOCK = Any()
        const val PREFS_NAME = "zen_session"
        const val KEY_ACTIVE = "active"
        const val KEY_TOTAL = "total_ms"
        const val KEY_REMAINING = "remaining_ms"
        const val KEY_LAST_ELAPSED = "last_elapsed"
        const val KEY_LAST_WALL = "last_wall"
    }
}
