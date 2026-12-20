package com.urbanmonk.zenmode.ui

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.urbanmonk.zenmode.R
import com.urbanmonk.zenmode.admin.ZenDeviceAdminReceiver
import com.urbanmonk.zenmode.billing.RankProtection
import com.urbanmonk.zenmode.billing.RankProtectionBilling
import com.urbanmonk.zenmode.session.Ranks
import com.urbanmonk.zenmode.session.SessionHistory
import com.urbanmonk.zenmode.session.SessionStore
import com.urbanmonk.zenmode.settings.AppLanguage
import com.urbanmonk.zenmode.settings.ZenPrefs
import com.urbanmonk.zenmode.ui.components.DurationWheelPicker
import com.urbanmonk.zenmode.ui.components.Glass
import com.urbanmonk.zenmode.ui.components.GlassCard
import com.urbanmonk.zenmode.ui.components.formatDuration
import com.urbanmonk.zenmode.ui.wallpaper.ZenBackground
import com.urbanmonk.zenmode.update.ForcedUpdate

class MainActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    private var billing: RankProtectionBilling? = null
    private var updates: ForcedUpdate? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Bodhi's island sounds load in the background, ready before he is tapped.
        IslandSounds.warm(this)

        // A session outlives the process, so opening the launcher icon mid-session
        // must land on the lock screen rather than here.
        if (SessionStore(this).isActive) {
            startActivity(ZenLockActivity.intent(this))
            finish()
            return
        }

        // Quick Settings tile / widget: start straight away at the last length,
        // but only if a session could actually hold. Otherwise fall through to
        // the home screen, which shows what is still missing.
        if (intent.getBooleanExtra(EXTRA_QUICK_START, false) && isSetupComplete(this)) {
            startSession(ZenPrefs(this).lastDurationSeconds)
            return
        }

        // A start reminder tap arrives with the scheduled length, so the wheel is
        // pre-set and the user only has to confirm.
        val prefill = intent.getIntExtra(EXTRA_PREFILL_SECONDS, -1).takeIf { it > 0 }

        billing = RankProtectionBilling(this).also { it.connect() }
        updates = ForcedUpdate(this)
        setContent {
            HomeScreen(onStart = ::startSession, onBuyProtection = ::buyProtection, prefillSeconds = prefill)
        }
    }

    private fun buyProtection() {
        if (billing?.buy(this) != true) {
            Toast.makeText(this, R.string.protection_unavailable, Toast.LENGTH_LONG).show()
        }
    }

    override fun onResume() {
        super.onResume()
        // Never during a session: the update waits until the user is back here.
        if (!SessionStore(this).isActive) updates?.check()
    }

    override fun onDestroy() {
        billing?.close()
        super.onDestroy()
    }

    private fun startSession(totalSeconds: Int) {
        // One minute floor, twenty-four hour ceiling. The wheels can physically
        // land on 0 or on 24h + extra, so the real limit is enforced here.
        val clamped = totalSeconds.coerceIn(MIN_SECONDS, MAX_SECONDS)
        ZenPrefs(this).lastDurationSeconds = clamped
        SessionStore(this).start(clamped * 1000L)
        startActivity(ZenLockActivity.intent(this))
        finish()
    }

    companion object {
        private const val MIN_SECONDS = 60          // 1 minute
        private const val MAX_SECONDS = 24 * 60 * 60 // 24 hours

        /** Pre-selects the duration wheel, set when a start reminder is tapped. */
        const val EXTRA_PREFILL_SECONDS = "prefill_seconds"

        /** Start immediately at the last-used length (tile and widget). */
        const val EXTRA_QUICK_START = "quick_start"
    }
}

private fun isSetupComplete(context: Context): Boolean =
    buildPrerequisites(context, {}, {}, {}).all { it.satisfied }

private data class Prerequisite(
    @param:StringRes val title: Int,
    @param:StringRes val rationale: Int,
    val icon: ImageVector,
    val satisfied: Boolean,
    val action: () -> Unit
)

@Composable
private fun HomeScreen(onStart: (Int) -> Unit, onBuyProtection: () -> Unit, prefillSeconds: Int? = null) {
    val context = LocalContext.current
    val prefs = remember { ZenPrefs(context) }

    // Every check reads system state changed in Settings, so there is nothing to
    // observe - bumping this re-reads on return from each screen.
    var refreshToken by remember { mutableIntStateOf(0) }

    val startSeconds = remember { prefillSeconds ?: prefs.lastDurationSeconds }
    var hours by remember { mutableIntStateOf(startSeconds / 3600) }
    var minutes by remember { mutableIntStateOf((startSeconds % 3600) / 60) }
    var seconds by remember { mutableIntStateOf(startSeconds % 60) }
    val totalSeconds = hours * 3600 + minutes * 60 + seconds

    val adminLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { refreshToken++ }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refreshToken++ }

    val settingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { refreshToken++ }

    val prerequisites = remember(refreshToken) {
        buildPrerequisites(
            context = context,
            onRequestAdmin = { adminLauncher.launch(ZenDeviceAdminReceiver.addAdminIntent(context)) },
            onRequestPermission = { permissionLauncher.launch(it) },
            onOpenSettings = { settingsLauncher.launch(it) }
        )
    }

    val sound = remember(refreshToken) { prefs.sound }
    val wallpaper = remember(refreshToken) { prefs.wallpaper }
    val history = remember { SessionHistory(context) }
    val stats = remember(refreshToken) { FocusStats.load(history) }
    // Reading the streak settles any missed days, so it comes before the rest.
    val streak = remember(refreshToken) { history.streakDays }
    var notice by remember { mutableStateOf(history.takeNotice()) }
    LaunchedEffect(refreshToken) { if (notice == null) notice = history.takeNotice() }
    val protectedRanks = RankProtection.active
    // A purchase made while this screen is open can restore a rank: read again.
    var wasProtected by remember { mutableStateOf(protectedRanks) }
    LaunchedEffect(protectedRanks) {
        if (protectedRanks && !wasProtected) refreshToken++
        wasProtected = protectedRanks
    }
    val freezesLeft = if (protectedRanks) remember(refreshToken) { history.freezesLeft() } else null
    var showJourney by remember { mutableStateOf(false) }
    var showIntro by remember { mutableStateOf(!prefs.seenJourneyIntro) }
    var celebratedDays by remember(refreshToken) { mutableIntStateOf(history.celebratedRankDays) }
    // A rank earned since the last visit is celebrated once, here.
    val rankUp = Ranks.earned(streak)?.takeIf { it.days > celebratedDays }
    // Until that celebration has played, everything else still shows the old rank.
    val shownBest = Ranks.revealedBest(streak, celebratedDays)
    val outstanding = prerequisites.filterNot { it.satisfied }
    val setupComplete = outstanding.isEmpty()
    val durationValid = totalSeconds >= 60
    val ready = setupComplete && durationValid

    Box(modifier = Modifier.fillMaxSize()) {
        // Heavier than the lock screen: this page carries small secondary labels
        // that a photo background otherwise swallows.
        ZenBackground(wallpaper, scrim = 1.7f)

        if (showJourney) JourneyDialog(shownBest, onBuy = onBuyProtection, onDismiss = { showJourney = false })
        // The update pop-up comes first; any rank celebration waits behind it.
        if (showIntro) {
            JourneyIntroDialog(
                onBegin = { prefs.seenJourneyIntro = true; showIntro = false; showJourney = true },
                onLater = { prefs.seenJourneyIntro = true; showIntro = false }
            )
        }
        // Then anything that happened to the streak while away.
        if (!showIntro) notice?.let {
            StreakNoticeDialog(it, history.freezesLeft(), onBuy = onBuyProtection, onDismiss = { notice = null })
        }
        if (!showIntro && notice == null) rankUp?.let { rank ->
            RankUpDialog(rank, onDismiss = {
                history.celebratedRankDays = rank.days
                celebratedDays = rank.days
            })
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.app_name),
                        color = Glass.textPrimary,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        stringResource(R.string.home_tagline),
                        color = Glass.textFaint,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                GlassCard(
                    corner = 18.dp,
                    contentPadding = 12.dp,
                    onClick = { settingsLauncher.launch(Intent(context, SettingsActivity::class.java)) }
                ) {
                    Text(stringResource(R.string.home_settings), color = Glass.textSecondary, fontSize = 13.sp)
                }
            }

            // The duration wheel is pointless until a session can actually start,
            // so during setup it only steals space from the actions below.
            if (setupComplete) {
                Spacer(Modifier.height(16.dp))
                RankCard(
                    bestStreak = shownBest,
                    currentStreak = streak,
                    freezesLeft = freezesLeft,
                    onClick = { showJourney = true },
                    onBadgeClick = if (MeditateActivity.supported(context)) {
                        { context.startActivity(MeditateActivity.intent(context, Ranks.earned(shownBest))) }
                    } else null
                )
                Spacer(Modifier.height(12.dp))
                StatsCard(stats)
                Spacer(Modifier.height(12.dp))
                DurationWheelPicker(
                    hours = hours,
                    minutes = minutes,
                    seconds = seconds,
                    onChange = { h, m, s -> hours = h; minutes = m; seconds = s }
                )
                Spacer(Modifier.height(14.dp))
            } else {
                Spacer(Modifier.height(20.dp))
            }

            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                onClick = { settingsLauncher.launch(Intent(context, SettingsActivity::class.java)) }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.home_sound), color = Glass.textFaint, fontSize = 11.sp)
                        Text(stringResource(sound.label), color = Glass.textPrimary, fontSize = 15.sp)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.home_background), color = Glass.textFaint, fontSize = 11.sp)
                        Text(
                            wallpaperName(wallpaper),
                            color = Glass.textPrimary,
                            fontSize = 15.sp
                        )
                    }
                }
            }

            // Only the outstanding actions ever appear. Once everything is granted
            // the section vanishes for good, and it only returns - showing just the
            // offending item - if a privilege is later revoked in system settings.
            if (outstanding.isNotEmpty()) {
                Spacer(Modifier.height(20.dp))
                Text(
                    stringResource(R.string.home_actions_title),
                    color = Glass.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    stringResource(R.string.home_actions_subtitle),
                    color = Glass.textFaint,
                    fontSize = 12.sp,
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 10.dp)
                )
                outstanding.forEach { prerequisite ->
                    PrerequisiteRow(prerequisite)
                }
            }

            Spacer(Modifier.height(16.dp))

            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                selected = ready,
                contentPadding = 20.dp,
                onClick = { if (ready) onStart(totalSeconds) }
            ) {
                Text(
                    text = when {
                        !setupComplete -> stringResource(R.string.home_finish_setup)
                        !durationValid -> stringResource(R.string.home_min_duration)
                        else -> stringResource(R.string.home_begin, formatDuration(context, totalSeconds))
                    },
                    color = if (ready) Glass.textPrimary else Glass.textFaint,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            }

            // Scheduling a future session is meaningless until the app can run one,
            // so it stays hidden alongside the duration wheel during setup.
            if (setupComplete) {
                Spacer(Modifier.height(12.dp))

                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    corner = 18.dp,
                    contentPadding = 14.dp,
                    onClick = { settingsLauncher.launch(Intent(context, ScheduleActivity::class.java)) }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.home_schedule_later), color = Glass.textSecondary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text(forwardArrow(), color = Glass.textFaint, fontSize = 16.sp)
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun PrerequisiteRow(prerequisite: Prerequisite) {
    // Only ever called for outstanding actions, so the row always invites the tap.
    GlassCard(
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
        contentPadding = 14.dp,
        onClick = prerequisite.action
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = prerequisite.icon,
                contentDescription = null,
                tint = Glass.accent,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(prerequisite.title), color = Glass.textPrimary, fontSize = 15.sp)
                Text(
                    stringResource(prerequisite.rationale),
                    color = Glass.textFaint,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.action_allow),
                color = Glass.accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

private fun buildPrerequisites(
    context: Context,
    onRequestAdmin: () -> Unit,
    onRequestPermission: (String) -> Unit,
    onOpenSettings: (Intent) -> Unit
): List<Prerequisite> {
    val keyguardManager = context.getSystemService(KeyguardManager::class.java)
    val prerequisites = mutableListOf<Prerequisite>()

    prerequisites += Prerequisite(
        title = R.string.prereq_admin_title,
        rationale = R.string.prereq_admin_body,
        icon = Icons.Filled.AdminPanelSettings,
        satisfied = ZenDeviceAdminReceiver.isActive(context),
        action = onRequestAdmin
    )

    prerequisites += Prerequisite(
        title = R.string.prereq_lock_title,
        rationale = R.string.prereq_lock_body,
        icon = Icons.Filled.Lock,
        satisfied = keyguardManager?.isDeviceSecure == true,
        action = { onOpenSettings(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
    )

    prerequisites += Prerequisite(
        title = R.string.prereq_overlay_title,
        rationale = R.string.prereq_overlay_body,
        icon = Icons.Filled.Layers,
        satisfied = Settings.canDrawOverlays(context),
        action = {
            onOpenSettings(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                )
            )
        }
    )

    prerequisites += Prerequisite(
        title = R.string.prereq_phone_title,
        rationale = R.string.prereq_phone_body,
        icon = Icons.Filled.Phone,
        satisfied = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED,
        action = { onRequestPermission(Manifest.permission.READ_PHONE_STATE) }
    )

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        prerequisites += Prerequisite(
            title = R.string.prereq_notif_title,
            rationale = R.string.prereq_notif_body,
            icon = Icons.Filled.Notifications,
            satisfied = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED,
            action = { onRequestPermission(Manifest.permission.POST_NOTIFICATIONS) }
        )
    }

    return prerequisites
}
