package com.urbanmonk.zenmode.schedule

import androidx.annotation.StringRes
import com.urbanmonk.zenmode.R
import java.util.Calendar

/** How often a scheduled focus session recurs. */
enum class Repeat(val id: String, @param:StringRes val label: Int) {
    ONCE("once", R.string.repeat_once),
    DAILY("daily", R.string.repeat_daily),
    WEEKDAYS("weekdays", R.string.repeat_weekdays);

    companion object {
        fun fromId(id: String?): Repeat = entries.firstOrNull { it.id == id } ?: ONCE
    }
}

/**
 * A focus session planned for a future time.
 *
 * Only a time-of-day plus a repeat rule is stored, not an absolute timestamp:
 * that keeps recurring schedules correct across days and reboots, and the next
 * concrete firing is always derived from the current clock via [nextStartMillis].
 * A one-time schedule simply fires at the next occurrence of its time (today if
 * still ahead, otherwise tomorrow) and is then removed by the receiver.
 */
data class ScheduledSession(
    val id: Int,
    val hour: Int,
    val minute: Int,
    val durationSeconds: Int,
    val repeat: Repeat
) {
    /**
     * The next wall-clock instant this schedule should start, strictly after
     * [afterMillis]. Weekday schedules skip Saturday and Sunday.
     */
    fun nextStartMillis(afterMillis: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = afterMillis
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= afterMillis) cal.add(Calendar.DAY_OF_YEAR, 1)
        if (repeat == Repeat.WEEKDAYS) {
            while (cal.get(Calendar.DAY_OF_WEEK).let {
                    it == Calendar.SATURDAY || it == Calendar.SUNDAY
                }
            ) {
                cal.add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return cal.timeInMillis
    }

    companion object {
        /** The reminder always lands this long before the start, as specified. */
        const val REMINDER_LEAD_MILLIS = 30 * 60 * 1000L
    }
}
