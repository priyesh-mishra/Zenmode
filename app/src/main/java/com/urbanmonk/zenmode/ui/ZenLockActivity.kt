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
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import com.urbanmonk.zenmode.ui.components.Glass
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.urbanmonk.zenmode.R
import com.urbanmonk.zenmode.service.ZenSessionService
import com.urbanmonk.zenmode.session.SessionStore
import com.urbanmonk.zenmode.session.ZenState
import com.urbanmonk.zenmode.settings.AppLanguage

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

    private val island3D = lazy { Island3D(this) }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    private lateinit var store: SessionStore
    private lateinit var enforcer: com.urbanmonk.zenmode.enforce.LockEnforcer

    private val handler = Handler(Looper.getMainLooper())
    private val remaining: MutableState<Long> = mutableLongStateOf(0L)

    private var serviceStarted = false

    // Whether we are between onResume and onPause.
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
        // Bodhi's island sounds load in the background, ready before he is tapped.
        IslandSounds.warm(this)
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
        setContent { LockScreen(remaining.value, wallpaper, island3D, onEndEarly = ::endEarly) }
    }

    override fun onResume() {
        super.onResume()
        resumed = true

        ZenState.lockScreenVisible = true

        // No screen pinning (startLockTask): while a task is pinned Android blocks
        // every notification's pop-up, sound and full-screen call, even with the
        // screen off, so WhatsApp-style calls were lost without a trace.

        // The unlock transition churns window focus, which looks identical to an
        // escape attempt, so hold enforcement off briefly on every resume.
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

        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        resumed = false
        ZenState.lockScreenVisible = false
        handler.removeCallbacks(ticker)
        // Even in a grace period: Home pressed right after unlocking must still
        // lock, so the check waits the grace out instead of being skipped.
        checkSoon(maxOf(LEAVE_CHECK_MS, ZenState.suppressedMillis + 50L))
    }

    /**
     * Lock, unless the user is back - or a call has started - a moment later.
     * Answering an app call opens that app before the call itself registers, and
     * with the phone on silent nothing gives it away until then.
     */
    private val lockCheck = Runnable {
        if (!(resumed && hasWindowFocus())) enforcer.enforce("left the Zen screen")
    }

    private fun checkSoon(delay: Long) {
        if (ZenState.sessionEnding) return
        handler.removeCallbacks(lockCheck)
        handler.postDelayed(lockCheck, delay)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Judged now, not at the check: a loss of focus we caused is not an escape.
        if (!hasFocus && !ZenState.isSuppressed) checkSoon(LEAVE_CHECK_MS)
    }

    override fun onDestroy() {
        // Swiped away before the check ran.
        if (handler.hasCallbacks(lockCheck)) enforcer.enforce("Zen screen closed")
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
        if (island3D.isInitialized()) island3D.value.destroy()
    }

    /**
     * The emergency exit. Reached only after a long deliberate hold on the Zen
     * screen, so it is a real choice rather than a reflex - and it is recorded
     * as an early end, which does not count towards the streak. Safer than the
     * alternative people reach for, which is force-rebooting the phone.
     */
    private fun endEarly() {
        if (ZenState.sessionEnding) return
        ZenState.sessionEnding = true
        store.abort()
        endSession()
    }

    private fun endSession() {
        ZenState.sessionEnding = true
        handler.removeCallbacksAndMessages(null)
        store.finish()
        ZenSessionService.stop(this)
        ZenState.reset()
        finish()
    }

    companion object {
        private const val TAG = "ZenLockActivity"
        private const val RESUME_GRACE_MS = 1_200L
        private const val LEAVE_CHECK_MS = 900L

        fun intent(context: Context): Intent =
            Intent(context, ZenLockActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

@Composable
private fun LockScreen(
    remainingMillis: Long,
    wallpaper: com.urbanmonk.zenmode.ui.wallpaper.ZenWallpaper,
    island3D: Lazy<Island3D>,
    onEndEarly: () -> Unit
) {
    var endPanelOpen by remember { mutableStateOf(false) }
    // Bodhi keeps you company: tap him to see him meditate on his island.
    val context = androidx.compose.ui.platform.LocalContext.current
    val rank = remember {
        val history = com.urbanmonk.zenmode.session.SessionHistory(context)
        com.urbanmonk.zenmode.session.Ranks.earned(
            com.urbanmonk.zenmode.session.Ranks.revealedBest(history.streakDays, history.celebratedRankDays)
        ) ?: com.urbanmonk.zenmode.session.Ranks.ladder.first()
    }
    var bodhiOpen by remember { mutableStateOf(false) }
    var bodhiIn by remember { mutableStateOf(0f) }

    // A soft drop shadow rather than a heavier scrim: it buys legibility over an
    // arbitrary photo without dulling the image behind it.
    val glow = androidx.compose.ui.graphics.Shadow(
        color = Color.Black.copy(alpha = 0.75f),
        offset = androidx.compose.ui.geometry.Offset(0f, 2f),
        blurRadius = 28f
    )

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        // Everything behind the island softens while it is up (blur needs Android 12+).
        val behind = Modifier.fillMaxSize().blur((10f * bodhiIn).dp)
        Box(behind) { com.urbanmonk.zenmode.ui.wallpaper.ZenBackground(wallpaper) }
        Column(
            Modifier.widthIn(max = 540.dp).fillMaxSize().safeDrawingPadding()
                .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val can3d = remember { MeditateActivity.supported(context) }
            Column(
                Modifier.fillMaxWidth().weight(1f).blur((10f * bodhiIn).dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(16.dp))
                RankBadge(rank, size = 112.dp, modifier = Modifier.clip(androidx.compose.foundation.shape.CircleShape)
                    .then(if (can3d && !endPanelOpen) Modifier.clickable(onClickLabel = stringResource(R.string.visit_bodhi)) {
                        bodhiOpen = true
                    } else Modifier))
                Text(stringResource(R.string.app_name), color = Glass.accent, fontSize = 19.sp,
                    fontFamily = FontFamily.Serif, style = androidx.compose.ui.text.TextStyle(shadow = glow))
                Spacer(Modifier.weight(1f))
                val remaining = ZenSessionService.formatRemaining(remainingMillis)
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center) {
                    val limit = with(LocalDensity.current) { (maxWidth / (remaining.length * .62f)).toSp() }
                    Text(remaining, color = Glass.textPrimary, fontWeight = FontWeight.Light,
                        fontSize = minOf(64f, limit.value).sp, maxLines = 1,
                        style = androidx.compose.ui.text.TextStyle(shadow = glow, fontFeatureSettings = "tnum"))
                }
                Text(stringResource(R.string.lock_calls), color = Glass.textSecondary, fontSize = 14.sp,
                    textAlign = TextAlign.Center, style = androidx.compose.ui.text.TextStyle(shadow = glow),
                    modifier = Modifier.padding(vertical = 14.dp))
                Spacer(Modifier.weight(1f))
            }
            if (!bodhiOpen) {
                if (endPanelOpen) {
                    EndEarlyPanel(onComplete = onEndEarly, onCancel = { endPanelOpen = false })
                } else {
                    SecondaryAction(stringResource(R.string.lock_end_early)) { endPanelOpen = true }
                }
            }
        }

        // The 3D engine is made on the first tap and then kept for the rest of
        // the session, so closing the island never tears it down (see Island3D).
        if (bodhiOpen) {
            BodhiIsland(
                rank,
                onClose = { bodhiOpen = false; bodhiIn = 0f },
                onProgress = { bodhiIn = it },
                island3D = island3D.value
            )
        }
    }
}

private const val END_EARLY_HOLD_MS = 20_000

/**
 * Hold-to-confirm for leaving a session. Twenty seconds is long enough that it
 * cannot be done on impulse, short enough for a real emergency. Letting go
 * drains the progress back to zero.
 */
@Composable
private fun EndEarlyPanel(onComplete: () -> Unit, onCancel: () -> Unit) {
    val progress = remember { Animatable(0f) }
    var holding by remember { mutableStateOf(false) }

    LaunchedEffect(holding) {
        if (holding) {
            val left = ((1f - progress.value) * END_EARLY_HOLD_MS).toInt().coerceAtLeast(1)
            progress.animateTo(1f, tween(durationMillis = left, easing = LinearEasing))
            onComplete()
        } else {
            progress.animateTo(0f, tween(durationMillis = 500))
        }
    }

    val secondsLeft = kotlin.math.ceil((1f - progress.value) * END_EARLY_HOLD_MS / 1000f).toInt()

    CinemaPanel {
        Text(
            stringResource(R.string.lock_end_title),
            color = Color(0xFFF7F9FC),
            fontSize = 16.sp
        )
        Text(
            stringResource(R.string.lock_end_body),
            color = Glass.textSecondary,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 4.dp, bottom = 14.dp)
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White.copy(alpha = 0.10f))
                .pointerInput(Unit) {
                    detectTapGestures(onPress = {
                        holding = true
                        tryAwaitRelease()
                        holding = false
                    })
                },
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(progress.value)
                    .background(Color(0x66E8907A))
            )
            Text(
                text = if (holding) stringResource(R.string.lock_keep_holding, secondsLeft) else stringResource(R.string.lock_press_hold),
                color = Color(0xFFF7F9FC),
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(Modifier.height(10.dp))
        GoldAction(stringResource(R.string.lock_keep_focusing), onClick = onCancel)
    }
}
