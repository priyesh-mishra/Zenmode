package com.urbanmonk.zenmode.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.urbanmonk.zenmode.R
import com.urbanmonk.zenmode.audio.AmbientPlayer
import com.urbanmonk.zenmode.session.SessionStore
import com.urbanmonk.zenmode.session.StreakStore
import com.urbanmonk.zenmode.session.ZenState
import com.urbanmonk.zenmode.settings.ZenPrefs
import com.urbanmonk.zenmode.telephony.CallMonitor
import com.urbanmonk.zenmode.ui.ZenLockActivity

/**
 * Owns the running session: the countdown, the ambient audio and the call
 * monitor.
 *
 * IMPORTANT: only ever start this from a visible activity. A `mediaPlayback`
 * foreground service acquires While-In-Use capability from being started while
 * the app is in the foreground, and on Android 17 audio without WIU is silently
 * muted rather than throwing. Starting it from BootReceiver directly would
 * produce a session with no sound and no error - which is why BootReceiver
 * launches [ZenLockActivity] and lets the activity start this service instead.
 */
class ZenSessionService : Service() {

    private lateinit var store: SessionStore
    private lateinit var player: AmbientPlayer
    private lateinit var callMonitor: CallMonitor

    private val handler = Handler(Looper.getMainLooper())
    private var ticking = false

    private val tick = object : Runnable {
        override fun run() {
            val remaining = store.tick()
            if (remaining <= 0L) {
                endSession()
                return
            }
            updateNotification(remaining)
            handler.postDelayed(this, TICK_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        store = SessionStore(this)
        player = AmbientPlayer(this)
        callMonitor = CallMonitor(this)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!store.isActive) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForeground(
            NOTIFICATION_ID,
            buildNotification(store.remainingMillis),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        )

        if (!ticking) {
            ticking = true
            callMonitor.start()
            // Defaults to AmbientSound.NONE, in which case the player takes no
            // audio focus at all and the user's own playback is left alone.
            player.start(ZenPrefs(this).sound)
            handler.post(tick)
        }

        // START_STICKY so an OEM low-memory kill is followed by a restart; the
        // persisted countdown means the session picks up where it left off.
        return START_STICKY
    }

    private fun endSession() {
        // Reaching here means the countdown ran out - a completed session - so
        // it counts toward the daily streak. Keyed to the session id, so the
        // lock activity crediting the same completion does not double-count it.
        StreakStore(this).recordCompletion(store.sessionId)
        ZenState.sessionEnding = true
        store.finish()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        ticking = false
        player.stop()
        callMonitor.stop()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.channel_session_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.channel_session_desc)
            setShowBadge(false)
            setSound(null, null)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(remainingMillis: Long): android.app.Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, ZenLockActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(formatRemaining(remainingMillis))
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            // No action buttons: anything actionable here is reachable from the
            // notification shade, which is one of the surfaces a session is
            // meant to make useless.
            .build()
    }

    private fun updateNotification(remainingMillis: Long) {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, buildNotification(remainingMillis))
    }

    companion object {
        private const val CHANNEL_ID = "zen_session"
        private const val NOTIFICATION_ID = 1001
        private const val TICK_INTERVAL_MS = 1_000L

        fun start(context: Context) {
            context.startForegroundService(Intent(context, ZenSessionService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ZenSessionService::class.java))
        }

        fun formatRemaining(millis: Long): String {
            val totalSeconds = millis / 1000
            val hours = totalSeconds / 3600
            val minutes = (totalSeconds % 3600) / 60
            val seconds = totalSeconds % 60
            return if (hours > 0) {
                String.format("%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format("%02d:%02d", minutes, seconds)
            }
        }
    }
}
