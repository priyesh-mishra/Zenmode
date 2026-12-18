package com.urbanmonk.zenmode.session

import android.content.Context
import java.time.LocalDate

/**
 * Local record of focus time, for the stats card, the streak and the widget.
 *
 * Stored as per-day aggregates rather than a list of sessions: every view the
 * app has (today, last 7 days, streak, lifetime) is a sum over days, and day
 * keys keep the file small no matter how long someone uses the app. Nothing
 * here ever leaves the device.
 *
 * A session's time is credited to the day it ended. A session that crosses
 * midnight is rare enough that splitting it is not worth the complexity.
 */
class SessionHistory(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * @param focusedMillis time actually spent in the session.
     * @param completed true if the timer ran out; false if it was ended early.
     */
    fun record(focusedMillis: Long, completed: Boolean, day: LocalDate = LocalDate.now()) {
        if (focusedMillis <= 0L && completed) return
        val key = day.toString()
        val editor = prefs.edit()
            .putLong(KEY_DAY_MS + key, focusedOn(day) + focusedMillis.coerceAtLeast(0L))
            .putLong(KEY_TOTAL_MS, totalFocusedMillis + focusedMillis.coerceAtLeast(0L))
        if (completed) {
            editor.putInt(KEY_DAY_DONE + key, completedOn(day) + 1)
            editor.putInt(KEY_COMPLETED, completedCount + 1)
        } else {
            editor.putInt(KEY_ENDED_EARLY, endedEarlyCount + 1)
        }
        editor.apply()

        if (completed) {
            // Ranks follow the best streak ever reached, so it only ratchets up.
            val streak = streakDays
            if (streak > prefs.getInt(KEY_BEST_STREAK, 0)) {
                prefs.edit().putInt(KEY_BEST_STREAK, streak).apply()
            }
        }
    }

    /** Longest streak ever reached. Ranks are earned from this and never lost. */
    val bestStreak: Int get() = maxOf(prefs.getInt(KEY_BEST_STREAK, 0), streakDays)

    /** Days-threshold of the last rank whose unlock was celebrated (0 = none). */
    var celebratedRankDays: Int
        get() = prefs.getInt(KEY_CELEBRATED, 0)
        set(value) = prefs.edit().putInt(KEY_CELEBRATED, value).apply()

    fun focusedOn(day: LocalDate): Long = prefs.getLong(KEY_DAY_MS + day, 0L)

    private fun completedOn(day: LocalDate): Int = prefs.getInt(KEY_DAY_DONE + day, 0)

    val todayMillis: Long get() = focusedOn(LocalDate.now())

    val totalFocusedMillis: Long get() = prefs.getLong(KEY_TOTAL_MS, 0L)

    val completedCount: Int get() = prefs.getInt(KEY_COMPLETED, 0)

    val endedEarlyCount: Int get() = prefs.getInt(KEY_ENDED_EARLY, 0)

    /** Focus time for the last [days] days, oldest first, ending today. */
    fun lastDays(days: Int = 7): List<Pair<LocalDate, Long>> {
        val today = LocalDate.now()
        return (days - 1 downTo 0).map { back ->
            val day = today.minusDays(back.toLong())
            day to focusedOn(day)
        }
    }

    /**
     * Consecutive days with at least one completed session. Today counts if it
     * has one; if it does not yet, the streak is still alive from yesterday -
     * it only breaks once a whole day passes without a finished session.
     * Ending a session early does not count towards a day.
     */
    val streakDays: Int
        get() {
            var day = LocalDate.now()
            if (completedOn(day) == 0) day = day.minusDays(1)
            var streak = 0
            while (completedOn(day) > 0 && streak < MAX_STREAK_SCAN) {
                streak++
                day = day.minusDays(1)
            }
            return streak
        }

    private companion object {
        const val PREFS_NAME = "zen_history"
        const val KEY_DAY_MS = "ms_"
        const val KEY_DAY_DONE = "done_"
        const val KEY_TOTAL_MS = "total_ms"
        const val KEY_COMPLETED = "completed"
        const val KEY_ENDED_EARLY = "ended_early"
        const val KEY_BEST_STREAK = "best_streak"
        const val KEY_CELEBRATED = "celebrated_rank_days"
        const val MAX_STREAK_SCAN = 3650
    }
}
