package com.urbanmonk.zenmode.schedule

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import com.urbanmonk.zenmode.R
import com.urbanmonk.zenmode.settings.AppLanguage
import com.urbanmonk.zenmode.ui.MainActivity
import com.urbanmonk.zenmode.ui.ScheduleActivity
import java.util.Date

/**
 * Fires for every alarm a schedule sets, and for the two buttons on the reminder.
 *
 *  - [ACTION_REMINDER] (30 min before): posts the reminder with Cancel / Keep.
 *  - [ACTION_START] (at the set time): posts the "time to focus" nudge. The
 *    session is never started here - by design the user taps the nudge to begin,
 *    so nothing locks the phone without a deliberate tap.
 *  - [ACTION_CANCEL] / [ACTION_KEEP]: the reminder's buttons.
 *
 * Recurring schedules re-arm their next occurrence both when the start fires and
 * when an occurrence is cancelled, so the chain never breaks.
 */
class ScheduleReceiver : BroadcastReceiver() {

    override fun onReceive(receiverContext: Context, intent: Intent) {
        val context = AppLanguage.wrap(receiverContext)
        val id = intent.getIntExtra(EXTRA_ID, -1)
        if (id < 0) return
        when (intent.action) {
            ACTION_REMINDER -> showReminder(context, id)
            ACTION_START -> onStart(context, id)
            ACTION_CANCEL -> onCancel(context, id)
            ACTION_KEEP -> notificationManager(context).cancel(reminderNotifId(id))
        }
    }

    private fun showReminder(context: Context, id: Int) {
        val session = ScheduleStore(context).find(id) ?: return
        createChannel(context)

        val start = session.nextStartMillis()
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setContentTitle(context.getString(R.string.notif_reminder_title))
            .setContentText(
                context.getString(
                    R.string.notif_reminder_text,
                    formatLength(context, session.durationSeconds),
                    formatClock(context, start)
                )
            )
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openScheduleIntent(context))
            .addAction(
                0,
                context.getString(R.string.notif_action_cancel),
                broadcast(context, ACTION_CANCEL, id, requestCode = id * 4 + 2)
            )
            .addAction(
                0,
                context.getString(R.string.notif_action_keep),
                broadcast(context, ACTION_KEEP, id, requestCode = id * 4 + 3)
            )
            .build()

        notificationManager(context).notify(reminderNotifId(id), notification)
    }

    private fun onStart(context: Context, id: Int) {
        val session = ScheduleStore(context).find(id) ?: return
        val nm = notificationManager(context)
        nm.cancel(reminderNotifId(id))
        createChannel(context)

        val beginIntent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_PREFILL_SECONDS, session.durationSeconds)
        val contentIntent = PendingIntent.getActivity(
            context,
            id * 4 + 1,
            beginIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setContentTitle(context.getString(R.string.notif_start_title))
            .setContentText(
                context.getString(
                    R.string.notif_start_text,
                    formatLength(context, session.durationSeconds)
                )
            )
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()
        nm.notify(startNotifId(id), notification)

        // Keep the recurrence alive, or retire a one-time schedule now that it
        // has fired.
        if (session.repeat == Repeat.ONCE) {
            ScheduleStore(context).remove(id)
        } else {
            Scheduler.arm(context, session)
        }
    }

    private fun onCancel(context: Context, id: Int) {
        val session = ScheduleStore(context).find(id) ?: return
        notificationManager(context).cancel(reminderNotifId(id))
        Scheduler.cancel(context, session)

        if (session.repeat == Repeat.ONCE) {
            ScheduleStore(context).remove(id)
        } else {
            // Skip only this occurrence: re-arm starting strictly after the start
            // we just cancelled, so the next day/weekday still fires.
            val cancelledStart = session.nextStartMillis()
            Scheduler.arm(context, session, afterMillis = cancelledStart + 60_000L)
        }
    }

    private fun openScheduleIntent(context: Context): PendingIntent {
        val intent = Intent(context, ScheduleActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        private const val CHANNEL_ID = "zen_reminders"

        const val ACTION_REMINDER = "com.urbanmonk.zenmode.REMINDER"
        const val ACTION_START = "com.urbanmonk.zenmode.START"
        const val ACTION_CANCEL = "com.urbanmonk.zenmode.CANCEL"
        const val ACTION_KEEP = "com.urbanmonk.zenmode.KEEP"
        const val EXTRA_ID = "schedule_id"

        private fun reminderNotifId(id: Int) = 2000 + id
        private fun startNotifId(id: Int) = 3000 + id

        private fun notificationManager(context: Context) =
            context.getSystemService(NotificationManager::class.java)

        /** PendingIntent the AlarmManager fires 30 minutes before the start. */
        fun reminderIntent(context: Context, id: Int): PendingIntent =
            broadcast(context, ACTION_REMINDER, id, requestCode = id * 4 + 0)

        /** PendingIntent the AlarmManager fires at the start time. */
        fun startIntent(context: Context, id: Int): PendingIntent =
            broadcast(context, ACTION_START, id, requestCode = id * 4 + 1)

        private fun broadcast(context: Context, action: String, id: Int, requestCode: Int): PendingIntent {
            val intent = Intent(context, ScheduleReceiver::class.java)
                .setAction(action)
                .putExtra(EXTRA_ID, id)
            return PendingIntent.getBroadcast(
                context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun createChannel(context: Context) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.channel_reminder_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.channel_reminder_desc)
            }
            notificationManager(context).createNotificationChannel(channel)
        }

        private fun formatClock(context: Context, millis: Long): String =
            DateFormat.getTimeFormat(context).format(Date(millis))

        /** Human-readable session length, e.g. "25 min" or "1 h 30 min". */
        fun formatLength(context: Context, totalSeconds: Int): String {
            val hours = totalSeconds / 3600
            val minutes = (totalSeconds % 3600) / 60
            return when {
                hours > 0 && minutes > 0 -> context.getString(R.string.len_hours_minutes, hours, minutes)
                hours > 0 -> context.getString(R.string.len_hours, hours)
                else -> context.getString(R.string.len_minutes, minutes)
            }
        }
    }
}
