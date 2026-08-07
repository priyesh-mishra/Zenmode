package com.urbanmonk.zenmode.schedule

import android.app.AlarmManager
import android.content.Context
import android.os.Build
import android.util.Log

/**
 * Arms and cancels the two alarms behind each schedule: the reminder 30 minutes
 * ahead, and the start nudge at the set time.
 *
 * Exact alarms are preferred so a "starts at 3:00" reminder is not drifted by
 * Doze. When the OS withholds the exact-alarm capability (Android 13+ requires a
 * user grant) we fall back to an inexact wake so the feature still works, just
 * with looser timing - never silently dropping the alarm.
 */
object Scheduler {

    /**
     * Arm both alarms for [session]'s next occurrence after [afterMillis].
     * Any previously set alarms for the same schedule are overwritten because
     * the PendingIntents are keyed only by the schedule id.
     */
    fun arm(context: Context, session: ScheduledSession, afterMillis: Long = System.currentTimeMillis()) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val start = session.nextStartMillis(afterMillis)
        val reminder = start - ScheduledSession.REMINDER_LEAD_MILLIS

        setWake(am, context, start, ScheduleReceiver.startIntent(context, session.id))

        val reminderPi = ScheduleReceiver.reminderIntent(context, session.id)
        if (reminder > System.currentTimeMillis()) {
            setWake(am, context, reminder, reminderPi)
        } else {
            // Scheduled less than 30 minutes out: there is no room for a reminder,
            // so make sure no stale one lingers from a previous arming.
            am.cancel(reminderPi)
        }
    }

    fun cancel(context: Context, session: ScheduledSession) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(ScheduleReceiver.startIntent(context, session.id))
        am.cancel(ScheduleReceiver.reminderIntent(context, session.id))
    }

    /** Re-arm every stored schedule. Used after a reboot, which clears alarms. */
    fun armAll(context: Context) {
        ScheduleStore(context).all().forEach { arm(context, it) }
    }

    /** Whether on-time (exact) alarms are currently permitted. */
    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.getSystemService(AlarmManager::class.java) ?: return false
        return am.canScheduleExactAlarms()
    }

    private fun setWake(
        am: AlarmManager,
        context: Context,
        atMillis: Long,
        pendingIntent: android.app.PendingIntent
    ) {
        try {
            if (canScheduleExact(context)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pendingIntent)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pendingIntent)
            }
        } catch (e: SecurityException) {
            // Capability was revoked between the check and the call. Degrade to an
            // inexact wake rather than losing the schedule entirely.
            Log.w(TAG, "Exact alarm denied, falling back to inexact", e)
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pendingIntent)
        }
    }

    private const val TAG = "Scheduler"
}
