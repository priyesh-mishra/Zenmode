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
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.urbanmonk.zenmode.admin.ZenDeviceAdminReceiver
import com.urbanmonk.zenmode.session.SessionStore
import com.urbanmonk.zenmode.session.StreakStore
import com.urbanmonk.zenmode.settings.ZenPrefs
import com.urbanmonk.zenmode.ui.components.DurationWheelPicker
import com.urbanmonk.zenmode.ui.components.Glass
import com.urbanmonk.zenmode.ui.components.GlassCard
import com.urbanmonk.zenmode.ui.components.formatDuration
import com.urbanmonk.zenmode.ui.wallpaper.ZenBackground

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        // A session outlives the process, so opening the launcher icon mid-session
        // must land on the lock screen rather than here.
        if (SessionStore(this).isActive) {
            startActivity(ZenLockActivity.intent(this))
            finish()
            return
        }

        // A start reminder tap arrives with the scheduled length, so the wheel is
        // pre-set and the user only has to confirm.
        val prefill = intent.getIntExtra(EXTRA_PREFILL_SECONDS, -1).takeIf { it > 0 }

        setContent { HomeScreen(onStart = ::startSession, prefillSeconds = prefill) }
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
    }
}

private data class Prerequisite(
    val title: String,
    val rationale: String,
    val icon: ImageVector,
    val satisfied: Boolean,
    val action: () -> Unit
)

@Composable
private fun HomeScreen(onStart: (Int) -> Unit, prefillSeconds: Int? = null) {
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

    // Re-read on every return so a session just finished shows up immediately,
    // and so a broken streak (a day skipped while the app was closed) resolves
    // to 0 the next time this screen is looked at.
    val streak = remember { StreakStore(context) }
    val currentStreak = remember(refreshToken) { streak.currentStreak }
    val longestStreak = remember(refreshToken) { streak.longestStreak }
    val totalSessions = remember(refreshToken) { streak.totalSessions }
    val completedToday = remember(refreshToken) { streak.completedToday }
    val outstanding = prerequisites.filterNot { it.satisfied }
    val setupComplete = outstanding.isEmpty()
    val durationValid = totalSeconds >= 60
    val ready = setupComplete && durationValid

    Box(modifier = Modifier.fillMaxSize()) {
        // Heavier than the lock screen: this page carries small secondary labels
        // that a photo background otherwise swallows.
        ZenBackground(wallpaper, scrim = 1.7f)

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
                        "Zen Mode",
                        color = Glass.textPrimary,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        "Leaving locks the screen. Calls still reach you.",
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
                    Text("Settings", color = Glass.textSecondary, fontSize = 13.sp)
                }
            }

            // The duration wheel is pointless until a session can actually start,
            // so during setup it only steals space from the actions below.
            if (setupComplete) {
                Spacer(Modifier.height(20.dp))
                StreakCard(
                    current = currentStreak,
                    longest = longestStreak,
                    total = totalSessions,
                    completedToday = completedToday
                )
                Spacer(Modifier.height(20.dp))
                DurationWheelPicker(
                    hours = hours,
                    minutes = minutes,
                    seconds = seconds,
                    onChange = { h, m, s -> hours = h; minutes = m; seconds = s }
                )
                Spacer(Modifier.height(24.dp))
            } else {
                Spacer(Modifier.height(20.dp))
            }

            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                onClick = { settingsLauncher.launch(Intent(context, SettingsActivity::class.java)) }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Sound", color = Glass.textFaint, fontSize = 11.sp)
                        Text(sound.label, color = Glass.textPrimary, fontSize = 15.sp)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Background", color = Glass.textFaint, fontSize = 11.sp)
                        Text(
                            wallpaper.label + if (wallpaper.isLive) " (live)" else "",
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
                    "Perform the following actions",
                    color = Glass.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Grant these so Zen Mode can hold your focus. Tap each to set it up.",
                    color = Glass.textFaint,
                    fontSize = 12.sp,
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 10.dp)
                )
                outstanding.forEach { prerequisite ->
                    PrerequisiteRow(prerequisite)
                }
            }

            Spacer(Modifier.height(24.dp))

            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                selected = ready,
                contentPadding = 20.dp,
                onClick = { if (ready) onStart(totalSeconds) }
            ) {
                Text(
                    text = when {
                        !setupComplete -> "Finish setup first"
                        !durationValid -> "Set at least 1 minute"
                        else -> "Begin ${formatDuration(totalSeconds)}"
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
                        Text("Schedule for later", color = Glass.textSecondary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text("→", color = Glass.textFaint, fontSize = 16.sp)
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun StreakCard(current: Int, longest: Int, total: Int, completedToday: Boolean) {
    val headline = if (current > 0) {
        "$current day${if (current == 1) "" else "s"} in a row"
    } else {
        "No streak yet"
    }
    val subtitle = when {
        current > 0 && completedToday ->
            "Done for today - come back tomorrow to keep it going."
        current > 0 ->
            "Finish a session today to keep your streak alive."
        total > 0 ->
            "Your streak reset. Finish a session to start a new one."
        else ->
            "Finish a session to start your streak."
    }

    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "🔥",
                fontSize = 30.sp,
                modifier = Modifier.padding(end = 14.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(headline, color = Glass.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                Text(
                    subtitle,
                    color = Glass.textFaint,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            if (total > 0) {
                Spacer(Modifier.width(12.dp))
                StreakStat(label = "Best", value = longest.toString())
                Spacer(Modifier.width(16.dp))
                StreakStat(label = "Total", value = total.toString())
            }
        }
    }
}

@Composable
private fun StreakStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = Glass.textSecondary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Text(label, color = Glass.textFaint, fontSize = 10.sp, modifier = Modifier.padding(top = 1.dp))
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
                Text(prerequisite.title, color = Glass.textPrimary, fontSize = 15.sp)
                Text(
                    prerequisite.rationale,
                    color = Glass.textFaint,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = "Allow",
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
        title = "Allow admin mode",
        rationale = "Lets Zen Mode lock the screen when you leave a session. " +
            "It cannot erase data or read your screen.",
        icon = Icons.Filled.AdminPanelSettings,
        satisfied = ZenDeviceAdminReceiver.isActive(context),
        action = onRequestAdmin
    )

    prerequisites += Prerequisite(
        title = "Set a screen lock",
        rationale = "A PIN, pattern or biometric is what makes locking mean " +
            "anything. Without one the lock screen is a single swipe.",
        icon = Icons.Filled.Lock,
        satisfied = keyguardManager?.isDeviceSecure == true,
        action = { onOpenSettings(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
    )

    prerequisites += Prerequisite(
        title = "Allow display over apps",
        rationale = "Used only to bring the Zen screen back after a restart.",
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
        title = "Allow phone state",
        rationale = "Detects incoming calls so a session steps aside instead of " +
            "locking you out of answering.",
        icon = Icons.Filled.Phone,
        satisfied = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED,
        action = { onRequestPermission(Manifest.permission.READ_PHONE_STATE) }
    )

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        prerequisites += Prerequisite(
            title = "Allow notifications",
            rationale = "Carries the ongoing session notification, which keeps " +
                "the timer and ambience running.",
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
