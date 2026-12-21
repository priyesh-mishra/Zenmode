package com.urbanmonk.zenmode.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.urbanmonk.zenmode.R
import com.urbanmonk.zenmode.audio.AmbientPlayer
import com.urbanmonk.zenmode.session.SessionStore
import com.urbanmonk.zenmode.session.ZenState
import com.urbanmonk.zenmode.settings.AppLanguage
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

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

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
            callMonitor.poll()
            player.setCallLive(ZenState.inCall)
            updateNotification(remaining)
            handler.postDelayed(this, TICK_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        store = SessionStore(this)
        player = AmbientPlayer(this)
        callMonitor = CallMonitor(this, ::returnAfterCall)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // startForeground() must come first, unconditionally. Every
        // startForegroundService() call obliges the service to promote itself
        // within a few seconds, even if it is about to stop - bailing out early
        // (session already over by the time we run) crashes the process with
        // ForegroundServiceDidNotStartInTimeException.
        try {
            startForeground(
                NOTIFICATION_ID,
                buildNotification(store.remainingMillis),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } catch (e: RuntimeException) {
            // ForegroundServiceStartNotAllowedException / SecurityException when
            // the OS refuses promotion (e.g. a sticky restart in the background).
            // The lock activity keeps its own countdown, so the session survives.
            Log.w(TAG, "startForeground refused", e)
            stopSelf()
            return START_NOT_STICKY
        }

        if (!store.isActive) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        if (!ticking) {
            ticking = true
            registerUnlockReceiver()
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
        ZenState.sessionEnding = true
        store.finish()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        ticking = false
        unregisterUnlockReceiver()
        player.stop()
        callMonitor.stop()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /**
     * Brings the Zen screen back every time the user unlocks during a session.
     *
     * Leaving the Zen screen locks the phone, but the task that comes forward
     * after unlock is whatever the user escaped to - the launcher, Settings,
     * another app. Without this the lock costs one PIN entry and then the
     * session is effectively over.
     *
     * USER_PRESENT cannot be declared in the manifest (implicit broadcast), so it
     * is registered here, for exactly the lifetime of a running session. The
     * relaunch relies on the same background-activity-start exemption as
     * BootReceiver (SYSTEM_ALERT_WINDOW).
     */
    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_USER_PRESENT) return
            if (!store.isActive || ZenState.sessionEnding) return
            // Unlocking to take or make a call is allowed; the activity returns
            // on its own once the call ends.
            if (ZenState.inCall || CallMonitor.isCallLive(context)) return
            bringLockScreenBack()
        }
    }

    /** Answering leaves the Zen screen; hanging up may land on the caller's app or Home. */
    private fun returnAfterCall() {
        if (!store.isActive || ZenState.sessionEnding || ZenState.lockScreenVisible) return
        // Screen off: unlocking brings it back instead.
        if (getSystemService(PowerManager::class.java)?.isInteractive != true) return
        bringLockScreenBack()
    }

    private fun bringLockScreenBack() {
        try {
            startActivity(ZenLockActivity.intent(this))
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not bring the lock screen back", e)
        }
    }

    private var unlockReceiverRegistered = false

    private fun registerUnlockReceiver() {
        if (unlockReceiverRegistered) return
        // EXPORTED is required: USER_PRESENT is sent by SystemUI, which runs
        // under its own app uid, so a NOT_EXPORTED receiver never hears it. This
        // is safe because USER_PRESENT is a protected broadcast - no third-party
        // app can send it to us.
        ContextCompat.registerReceiver(
            this,
            unlockReceiver,
            IntentFilter(Intent.ACTION_USER_PRESENT),
            ContextCompat.RECEIVER_EXPORTED
        )
        unlockReceiverRegistered = true
    }

    private fun unregisterUnlockReceiver() {
        if (!unlockReceiverRegistered) return
        runCatching { unregisterReceiver(unlockReceiver) }
        unlockReceiverRegistered = false
    }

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
        private const val TAG = "ZenSessionService"
        private const val CHANNEL_ID = "zen_session"
        private const val NOTIFICATION_ID = 1001
        private const val TICK_INTERVAL_MS = 1_000L

        /** Returns false if the OS refused the start, so the caller can retry later. */
        fun start(context: Context): Boolean = try {
            context.startForegroundService(Intent(context, ZenSessionService::class.java))
            true
        } catch (e: RuntimeException) {
            // ForegroundServiceStartNotAllowedException if we are not considered
            // foreground at this instant (resumed behind the keyguard, etc.).
            Log.w(TAG, "Could not start session service", e)
            false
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
