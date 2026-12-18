package com.urbanmonk.zenmode.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.urbanmonk.zenmode.service.ZenSessionService
import com.urbanmonk.zenmode.session.SessionStore
import com.urbanmonk.zenmode.session.ZenState

/**
 * The Zen screen, and the place enforcement is actually triggered.
 *
 * Two lifecycle signals matter, and they are not redundant:
 *
 *  - [onPause] fires when another activity comes forward - Home, Recents, an app
 *    switch.
 *  - [onWindowFocusChanged] with `false` fires when a *system* window takes input
 *    focus without pausing us. The notification shade is exactly this case, and
 *    it is the surface an overlay-based blocker cannot cover, since third-party
 *    overlays draw beneath the status bar. We do not try to cover it; we treat
 *    touching it as an exit attempt and lock the screen.
 */
class ZenLockActivity : ComponentActivity() {

    private lateinit var store: SessionStore
    private lateinit var enforcer: com.urbanmonk.zenmode.enforce.LockEnforcer

    private val handler = Handler(Looper.getMainLooper())
    private val remaining: MutableState<Long> = mutableLongStateOf(0L)

    private var serviceStarted = false

    // Whether we are between onResume and onPause. Re-pinning is only legal from a
    // foreground activity, so a call that ends while we are paused must defer to
    // onResume rather than re-pin from the call callback.
    private var resumed = false

    private val ticker = object : Runnable {
        override fun run() {
            // Ticks here as well as in the service. SessionStore credits elapsed
            // time from stored timestamps rather than counting calls, so a second
            // caller is harmless - whichever runs first advances the clock and
            // the other sees a ~zero delta. That redundancy matters: if an OEM
            // battery manager kills the service, a countdown that only advanced
            // there would freeze and the session would never end.
            val left = store.tick()
            remaining.value = left
            if (left <= 0L) {
                endSession()
                return
            }
            handler.postDelayed(this, 500L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = SessionStore(this)
        enforcer = com.urbanmonk.zenmode.enforce.LockEnforcer(this)

        if (!store.isActive) {
            finish()
            return
        }

        // Back must not leave the session. Registering a callback that does
        // nothing is the supported replacement for overriding onBackPressed and
        // works with predictive back.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = Unit
        })

        remaining.value = store.remainingMillis
        val wallpaper = com.urbanmonk.zenmode.settings.ZenPrefs(this).wallpaper
        setContent { LockScreen(remaining.value, wallpaper) }
    }

    override fun onResume() {
        super.onResume()
        resumed = true

        // React to call state so pinning can be released while a call is live: a
        // pinned task sits over the incoming-call screen, so without this the phone
        // rings but there is no way to answer. Registered here (not onCreate) and
        // cleared in onDestroy so it stays live across the pause a call causes.
        ZenState.callStateListener = ::onCallStateChanged

        // Screen pinning shows a system confirmation the first time and the
        // unlock transition churns window focus. Both look identical to an escape
        // attempt, so hold enforcement off briefly on every resume.
        ZenState.suppressFor(RESUME_GRACE_MS)

        // Start the service here rather than in onCreate: a mediaPlayback
        // foreground service only gets While-In-Use capability if it is started
        // while the app is genuinely foreground, and without WIU the ambient
        // audio is silently muted on Android 17.
        // Only while the session is live: a service started for a session that has
        // already ended would stop without ever calling startForeground(), which
        // the system punishes with ForegroundServiceDidNotStartInTimeException.
        if (!serviceStarted && store.isActive) {
            serviceStarted = ZenSessionService.start(this)
        }

        // Not while a call is live: re-pinning now would put the task back on top
        // of the in-call screen. onCallStateChanged re-pins once the call ends.
        if (!ZenState.inCall) enterPinning()
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        resumed = false
        handler.removeCallbacks(ticker)
        enforcer.enforce("activity paused")
    }

    /**
     * Called on the main thread when a call starts or ends. A pinned task draws
     * over the incoming-call screen, so we drop pinning for the call and put it
     * back afterwards - enforcement itself stands down separately via
     * [ZenState.inCall].
     */
    private fun onCallStateChanged(inCall: Boolean) {
        if (ZenState.sessionEnding) return
        if (inCall) {
            exitPinning()
        } else if (resumed) {
            // Call ended without ever pausing us (declined, missed, rejected from
            // the shade). If it did pause us, onResume re-pins on our way back.
            enterPinning()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) {
            enforcer.enforce("window focus lost")
        } else if (resumed && !ZenState.inCall && !ZenState.sessionEnding) {
            // onResume can run before the task is actually in front (unlock
            // transition, keyguard), where startLockTask() is refused. Gaining
            // window focus is the reliable "we are on top now" signal, so retry.
            enterPinning()
        }
    }

    override fun onDestroy() {
        if (ZenState.callStateListener == ::onCallStateChanged) {
            ZenState.callStateListener = null
        }
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    /**
     * Screen pinning is available to any app without Device Owner. It is
     * user-exitable by design (long-press Back and Recents), which is what keeps
     * the app on the right side of Play policy - it is a friction layer on top of
     * lockNow(), not the primary mechanism.
     */
    private fun enterPinning() {
        try {
            val am = getSystemService(android.app.ActivityManager::class.java)
            if (am?.lockTaskModeState == android.app.ActivityManager.LOCK_TASK_MODE_NONE) {
                startLockTask()
            }
        } catch (e: RuntimeException) {
            // Pinning can be unavailable (disabled in Settings, or an OEM policy),
            // and the system throws IllegalArgumentException "Invalid task, not in
            // foreground" when we are resumed but not yet the top task - e.g. while
            // the keyguard is still up. Enforcement works without pinning, and
            // onWindowFocusChanged retries once we really are in front.
            Log.i(TAG, "Screen pinning unavailable", e)
        }
    }

    private fun exitPinning() {
        try {
            val am = getSystemService(android.app.ActivityManager::class.java)
            if (am?.lockTaskModeState != android.app.ActivityManager.LOCK_TASK_MODE_NONE) {
                stopLockTask()
            }
        } catch (e: RuntimeException) {
            Log.i(TAG, "stopLockTask failed", e)
        }
    }

    private fun endSession() {
        ZenState.sessionEnding = true
        handler.removeCallbacksAndMessages(null)
        store.finish()
        exitPinning()
        ZenSessionService.stop(this)
        ZenState.reset()
        finish()
    }

    companion object {
        private const val TAG = "ZenLockActivity"
        private const val RESUME_GRACE_MS = 1_200L

        fun intent(context: Context): Intent =
            Intent(context, ZenLockActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

@Composable
private fun LockScreen(
    remainingMillis: Long,
    wallpaper: com.urbanmonk.zenmode.ui.wallpaper.ZenWallpaper
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        com.urbanmonk.zenmode.ui.wallpaper.ZenBackground(wallpaper)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(32.dp)
        ) {
            // A soft drop shadow rather than a heavier scrim: it buys legibility
            // over an arbitrary photo without dulling the image behind it.
            val glow = androidx.compose.ui.graphics.Shadow(
                color = Color.Black.copy(alpha = 0.75f),
                offset = androidx.compose.ui.geometry.Offset(0f, 2f),
                blurRadius = 28f
            )

            Text(
                text = ZenSessionService.formatRemaining(remainingMillis),
                color = Color(0xFFF7F9FC),
                fontSize = 64.sp,
                style = androidx.compose.ui.text.TextStyle(shadow = glow)
            )
            Text(
                text = "Zen Mode",
                color = Color(0xFFD2D8E2),
                fontSize = 16.sp,
                style = androidx.compose.ui.text.TextStyle(shadow = glow),
                modifier = Modifier.padding(top = 16.dp)
            )
            Text(
                text = "Calls will still reach you.",
                color = Color(0xFFB4BCC9),
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                style = androidx.compose.ui.text.TextStyle(shadow = glow),
                modifier = Modifier.padding(top = 48.dp)
            )
        }
    }
}
