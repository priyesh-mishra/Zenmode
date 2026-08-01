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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.urbanmonk.zenmode.BuildConfig
import com.urbanmonk.zenmode.admin.ZenDeviceAdminReceiver
import com.urbanmonk.zenmode.session.SessionStore
import com.urbanmonk.zenmode.settings.ZenPrefs
import com.urbanmonk.zenmode.ui.components.DurationDial
import com.urbanmonk.zenmode.ui.components.Glass
import com.urbanmonk.zenmode.ui.components.GlassCard
import com.urbanmonk.zenmode.ui.components.formatDialDuration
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

        setContent { HomeScreen(onStart = ::startSession) }
    }

    private fun startSession(durationMinutes: Int) {
        ZenPrefs(this).lastDurationMinutes = durationMinutes
        SessionStore(this).start(durationMinutes * 60_000L)
        startActivity(ZenLockActivity.intent(this))
        finish()
    }
}

private data class Prerequisite(
    val title: String,
    val rationale: String,
    val satisfied: Boolean,
    val action: () -> Unit
)

@Composable
private fun HomeScreen(onStart: (Int) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { ZenPrefs(context) }

    // Every check reads system state changed in Settings, so there is nothing to
    // observe - bumping this re-reads on return from each screen.
    var refreshToken by remember { mutableIntStateOf(0) }
    var minutes by remember { mutableStateOf(prefs.lastDurationMinutes) }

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
    val outstanding = prerequisites.filterNot { it.satisfied }
    val ready = outstanding.isEmpty()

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

            Spacer(Modifier.height(28.dp))

            DurationDial(
                minutes = minutes,
                onMinutesChange = { minutes = it },
                modifier = Modifier.fillMaxWidth(0.82f),
                // Debug builds can dial down to a single minute. Testing a
                // screen-locking app otherwise costs five minutes per attempt.
                minMinutes = if (BuildConfig.DEBUG) 1 else 5,
                maxMinutes = 180,
                step = 5
            )

            Spacer(Modifier.height(24.dp))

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
                            wallpaper.label + if (wallpaper.isLive) "  Â·  live" else "",
                            color = Glass.textPrimary,
                            fontSize = 15.sp
                        )
                    }
                }
            }

            if (outstanding.isNotEmpty()) {
                Spacer(Modifier.height(20.dp))
                Text(
                    "Before you can start",
                    color = Glass.textSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
                )
                outstanding.forEach { prerequisite ->
                    GlassCard(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                        onClick = prerequisite.action
                    ) {
                        Text(prerequisite.title, color = Glass.textPrimary, fontSize = 15.sp)
                        Text(
                            prerequisite.rationale,
                            color = Glass.textFaint,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        Text(
                            "Tap to set up",
                            color = Glass.accent,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(24.dp))

            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                selected = ready,
                contentPadding = 20.dp,
                onClick = { if (ready) onStart(minutes) }
            ) {
                Text(
                    text = if (ready) "Begin ${formatDialDuration(minutes)}" else "Finish setup first",
                    color = if (ready) Glass.textPrimary else Glass.textFaint,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            }

            Spacer(Modifier.height(24.dp))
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
        title = "Device admin",
        rationale = "Lets Zen Mode lock the screen when you leave a session. " +
            "It cannot erase data or read your screen.",
        satisfied = ZenDeviceAdminReceiver.isActive(context),
        action = onRequestAdmin
    )

    prerequisites += Prerequisite(
        title = "Screen lock",
        rationale = "A PIN, pattern or biometric is what makes locking mean " +
            "anything. Without one the lock screen is a single swipe.",
        satisfied = keyguardManager?.isDeviceSecure == true,
        action = { onOpenSettings(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
    )

    prerequisites += Prerequisite(
        title = "Display over other apps",
        rationale = "Used only to bring the Zen screen back after a restart.",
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
        title = "Phone state",
        rationale = "Detects incoming calls so a session steps aside instead of " +
            "locking you out of answering.",
        satisfied = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED,
        action = { onRequestPermission(Manifest.permission.READ_PHONE_STATE) }
    )

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        prerequisites += Prerequisite(
            title = "Notifications",
            rationale = "Carries the ongoing session notification, which keeps " +
                "the timer and ambience running.",
            satisfied = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED,
            action = { onRequestPermission(Manifest.permission.POST_NOTIFICATIONS) }
        )
    }

    return prerequisites
}
