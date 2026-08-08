package com.urbanmonk.zenmode.session

import android.content.Context
import java.time.LocalDate

/**
 * The daily focus streak: how many consecutive calendar days the user has run a
 * Zen session through to completion.
 *
 * Kept in its own preferences file, and deliberately separate from
 * [SessionStore]. That file is enforcement state with a tamper-resistant clock
 * and is cleared the moment a session ends; a streak is a personal record that
 * must outlive every session, so the two never share storage.
 *
 * A day counts once at least one session finishes on it. Recording is keyed to
 * the completing session's id, so the two independent end-of-session paths - the
 * foreground service and the lock activity, either of which can reach zero first
 * - credit any single session exactly once.
 *
 * Streak days are read from the wall-clock calendar date. That clock is
 * user-mutable, but a streak is a motivation number with nothing to enforce, so
 * the monotonic-clock defence [SessionStore] needs does not apply here.
 */
class StreakStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val lock = Any()

    /** Longest streak ever reached. Never decreases. */
    val longestStreak: Int
        get() = prefs.getInt(KEY_LONGEST, 0)

    /** Total number of sessions completed, across all days. */
    val totalSessions: Int
        get() = prefs.getInt(KEY_TOTAL, 0)

    /** True once a session has completed on today's date. */
    val completedToday: Boolean
        get() = prefs.getLong(KEY_LAST_DAY, NO_DAY) == LocalDate.now().toEpochDay()

    /**
     * The streak as it stands *right now*. The stored counter only advances when
     * a session completes, so a day that passes with no session silently breaks
     * the streak without rewriting anything. This reports that honestly: the
     * counter still holds while today or yesterday was the last completion, and
     * reads as 0 the moment an unbroken chain is no longer possible.
     */
    val currentStreak: Int
        get() {
            val lastDay = prefs.getLong(KEY_LAST_DAY, NO_DAY)
            val today = LocalDate.now().toEpochDay()
            return if (lastDay == today || lastDay == today - 1) {
                prefs.getInt(KEY_CURRENT, 0)
            } else {
                0
            }
        }

    /**
     * Credits one completed session to the streak.
     *
     * Idempotent for a given [sessionId]: only the first call for that id counts,
     * so the service and the activity calling this for the same completion cannot
     * double-credit it. Pass the session's [SessionStore.sessionId].
     */
    fun recordCompletion(sessionId: Long, today: LocalDate = LocalDate.now()) = synchronized(lock) {
        if (sessionId != NO_SESSION && prefs.getLong(KEY_LAST_SESSION_ID, NO_SESSION) == sessionId) {
            return
        }

        val todayEpoch = today.toEpochDay()
        val lastDay = prefs.getLong(KEY_LAST_DAY, NO_DAY)
        val storedStreak = prefs.getInt(KEY_CURRENT, 0)

        val streak = when (lastDay) {
            todayEpoch -> storedStreak.coerceAtLeast(1) // another session, same day
            todayEpoch - 1 -> storedStreak + 1          // next consecutive day
            else -> 1                                   // first ever, or the chain broke
        }

        prefs.edit()
            .putInt(KEY_CURRENT, streak)
            .putInt(KEY_LONGEST, maxOf(streak, longestStreak))
            .putInt(KEY_TOTAL, totalSessions + 1)
            .putLong(KEY_LAST_DAY, todayEpoch)
            .putLong(KEY_LAST_SESSION_ID, sessionId)
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "zen_streak"
        const val KEY_CURRENT = "current_streak"
        const val KEY_LONGEST = "longest_streak"
        const val KEY_TOTAL = "total_sessions"
        const val KEY_LAST_DAY = "last_completion_day"
        const val KEY_LAST_SESSION_ID = "last_session_id"

        const val NO_DAY = Long.MIN_VALUE
        const val NO_SESSION = -1L
    }
}
