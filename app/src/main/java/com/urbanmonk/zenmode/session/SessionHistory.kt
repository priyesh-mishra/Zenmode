package com.urbanmonk.zenmode.session

import android.content.Context
import com.urbanmonk.zenmode.billing.RankProtection
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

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

    private val context = context.applicationContext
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

        if (completed) countDay(day)
    }

    /** Longest streak ever reached. Rank protection restores the rank it earned. */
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
     * The current streak: days in a row with a completed session. Today counts
     * once it has one; until then the streak is still alive from yesterday.
     *
     * Missed days are settled when the streak is next read or added to:
     * - Free: the streak ends and Bodhi goes back to the rank that fits.
     * - Rank protection: each missed day uses a streak freeze (5 a month), and
     *   the streak carries on as if nothing was missed. With too few freezes
     *   left, the streak drops back to the first day of its current rank, so
     *   the rank itself is never lost.
     */
    val streakDays: Int
        get() = synchronized(LOCK) {
            settle(LocalDate.now())
            prefs.getInt(KEY_STREAK, 0)
        }

    /** Streak freezes still unused this month (only paid users have any). */
    fun freezesLeft(month: YearMonth = YearMonth.now()): Int =
        (FREEZES_PER_MONTH - prefs.getInt(KEY_FREEZES + month, 0)).coerceAtLeast(0)

    /** What happened to the streak since it was last shown; cleared once read. */
    fun takeNotice(): StreakNotice? = synchronized(LOCK) {
        val notice = when (prefs.getString(KEY_NOTICE, null)) {
            NOTICE_FROZEN -> StreakNotice.Frozen(prefs.getInt(KEY_NOTICE_A, 0), prefs.getInt(KEY_NOTICE_B, 0))
            NOTICE_FELL_BACK -> StreakNotice.FellBack(prefs.getInt(KEY_NOTICE_A, 0), prefs.getInt(KEY_NOTICE_B, 0))
            NOTICE_RESET -> StreakNotice.Reset(prefs.getInt(KEY_NOTICE_A, 0))
            else -> null
        }
        if (notice != null) prefs.edit().remove(KEY_NOTICE).apply()
        notice
    }

    /**
     * Called when rank protection is bought: brings back the rank of the best
     * streak ever reached, if a missed day had taken it away.
     */
    fun restoreProtectedRank() = synchronized(LOCK) {
        val today = LocalDate.now()
        settle(today)
        val floor = Ranks.earned(bestStreak)?.days ?: 0
        val streak = prefs.getInt(KEY_STREAK, 0)
        if (floor <= streak) return@synchronized
        val last = lastCounted()
        prefs.edit()
            .putInt(KEY_STREAK, floor)
            // Today still needs its own session to count.
            .putString(KEY_LAST_DAY, (if (last == today) today else today.minusDays(1)).toString())
            .putInt(KEY_CELEBRATED, maxOf(celebratedRankDays, floor))
            .remove(KEY_NOTICE)
            .apply()
    }

    private fun countDay(day: LocalDate) = synchronized(LOCK) {
        settle(day)
        if (lastCounted() == day) return@synchronized
        val streak = prefs.getInt(KEY_STREAK, 0) + 1
        prefs.edit()
            .putInt(KEY_STREAK, streak)
            .putString(KEY_LAST_DAY, day.toString())
            .putInt(KEY_BEST_STREAK, maxOf(prefs.getInt(KEY_BEST_STREAK, 0), streak))
            .apply()
    }

    private fun lastCounted(): LocalDate? =
        prefs.getString(KEY_LAST_DAY, null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    /** Applies any days missed between the last counted day and [today]. */
    private fun settle(today: LocalDate) {
        migrate(today)
        val last = lastCounted() ?: return
        val yesterday = today.minusDays(1)
        if (!last.isBefore(yesterday)) return
        val streak = prefs.getInt(KEY_STREAK, 0)
        val missed = ChronoUnit.DAYS.between(last, today) - 1
        val editor = prefs.edit()

        if (RankProtection.isOwned(context)) {
            // Freezes come from the month of each missed day.
            val need = mutableMapOf<YearMonth, Int>()
            if (missed <= MAX_FREEZE_GAP) {
                var d = last.plusDays(1)
                while (!d.isAfter(yesterday)) {
                    val m = YearMonth.from(d); need[m] = (need[m] ?: 0) + 1; d = d.plusDays(1)
                }
            }
            val covered = missed <= MAX_FREEZE_GAP && need.all { (m, n) -> n <= freezesLeft(m) }
            if (covered) {
                need.forEach { (m, n) -> editor.putInt(KEY_FREEZES + m, prefs.getInt(KEY_FREEZES + m, 0) + n) }
                editor.putString(KEY_LAST_DAY, yesterday.toString())
                    .putString(KEY_NOTICE, NOTICE_FROZEN)
                    .putInt(KEY_NOTICE_A, missed.toInt())
                    .putInt(KEY_NOTICE_B, streak)
                editor.apply()
                return
            }
            val floor = Ranks.earned(streak)?.days ?: 0
            if (floor > 0) {
                editor.putInt(KEY_STREAK, floor)
                    .putString(KEY_LAST_DAY, yesterday.toString())
                    .putString(KEY_NOTICE, NOTICE_FELL_BACK)
                    .putInt(KEY_NOTICE_A, streak)
                    .putInt(KEY_NOTICE_B, floor)
                editor.apply()
                return
            }
        }

        // The streak ends. Ranks above the start fade, to be evolved into again.
        editor.putInt(KEY_STREAK, 0)
            .remove(KEY_LAST_DAY)
            .putInt(KEY_CELEBRATED, 0)
        if (streak > 0) editor.putString(KEY_NOTICE, NOTICE_RESET).putInt(KEY_NOTICE_A, streak)
        editor.apply()
    }

    /**
     * First run of this version: builds the stored streak from the day-by-day
     * history, which is how the streak used to be worked out.
     */
    private fun migrate(today: LocalDate) {
        if (prefs.getBoolean(KEY_STREAK_READY, false)) return
        var day = today
        if (completedOn(day) == 0) day = day.minusDays(1)
        val lastDone = day
        var streak = 0
        while (completedOn(day) > 0 && streak < MAX_STREAK_SCAN) {
            streak++
            day = day.minusDays(1)
        }
        val editor = prefs.edit().putBoolean(KEY_STREAK_READY, true).putInt(KEY_STREAK, streak)
        if (streak > 0) editor.putString(KEY_LAST_DAY, lastDone.toString())
        editor.apply()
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
        const val KEY_STREAK = "streak"
        const val KEY_LAST_DAY = "streak_last_day"
        const val KEY_STREAK_READY = "streak_ready"
        const val KEY_FREEZES = "freezes_used_"
        const val KEY_NOTICE = "streak_notice"
        const val KEY_NOTICE_A = "streak_notice_a"
        const val KEY_NOTICE_B = "streak_notice_b"
        const val NOTICE_FROZEN = "frozen"
        const val NOTICE_FELL_BACK = "fell_back"
        const val NOTICE_RESET = "reset"
        const val FREEZES_PER_MONTH = 5
        // Longer than two months of freezes could ever cover.
        const val MAX_FREEZE_GAP = 62L
        val LOCK = Any()
    }
}

/** A change to the streak that the user has not been shown yet. */
sealed interface StreakNotice {
    /** Paid: [days] missed days were covered by freezes; the streak stayed at [streak]. */
    data class Frozen(val days: Int, val streak: Int) : StreakNotice
    /** Paid: too few freezes, so the streak went from [from] back to [to], its rank's first day. */
    data class FellBack(val from: Int, val to: Int) : StreakNotice
    /** Free: the streak of [from] days ended. */
    data class Reset(val from: Int) : StreakNotice
}
