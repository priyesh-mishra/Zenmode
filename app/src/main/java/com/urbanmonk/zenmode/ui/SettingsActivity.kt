package com.urbanmonk.zenmode.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.urbanmonk.zenmode.R
import com.urbanmonk.zenmode.settings.ZenPrefs
import com.urbanmonk.zenmode.billing.RankProtection
import com.urbanmonk.zenmode.billing.RankProtectionBilling
import com.urbanmonk.zenmode.session.SessionHistory
import com.urbanmonk.zenmode.ui.components.Glass
import com.urbanmonk.zenmode.ui.components.GlassBox
import com.urbanmonk.zenmode.ui.components.GlassCard
import com.urbanmonk.zenmode.ui.components.ZenScaffold

private const val SUPPORT_URL = "https://ko-fi.com/mad0xx"

class SettingsActivity : ComponentActivity() {
    private var billing: RankProtectionBilling? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        billing = RankProtectionBilling(this).also { it.connect() }
        setContent { SettingsScreen(onDone = { finish() }, onBuyProtection = ::buyProtection) }
    }

    private fun buyProtection() {
        if (billing?.buy(this) != true) {
            Toast.makeText(this, "Rank protection isn't available right now. Try again later.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onDestroy() {
        billing?.close()
        super.onDestroy()
    }
}

@Composable
private fun SettingsScreen(onDone: () -> Unit, onBuyProtection: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { ZenPrefs(context) }

    // Sub-screens write straight to prefs, so this is re-read on return rather
    // than threaded back as a result.
    var refreshToken by remember { mutableIntStateOf(0) }
    val childLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { refreshToken++ }

    val sound = remember(refreshToken) { prefs.sound }
    val wallpaper = remember(refreshToken) { prefs.wallpaper }

    ZenScaffold(
        title = "Settings",
        wallpaper = wallpaper,
        onAction = onDone,
        overlay = {
            // Small coffee cup pinned to the bottom-left corner of the page.
            GlassBox(
                corner = 22.dp,
                onClick = {
                    try {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(SUPPORT_URL))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (e: Exception) {
                        // No browser available. Not worth interrupting the user.
                        Log.w("SettingsActivity", "Could not open support link", e)
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .systemBarsPadding()
                    .padding(start = 22.dp, bottom = 18.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_coffee),
                    contentDescription = "Buy me a coffee",
                    tint = Glass.accent,
                    modifier = Modifier.padding(11.dp).size(22.dp)
                )
            }
        }
    ) {
        val history = remember { SessionHistory(context) }
        SettingsRow(
            label = "Rank protection",
            value = if (RankProtection.active) {
                "Active · ${history.freezesLeft()} of 5 streak freezes left this month"
            } else {
                "Never lose a rank, plus 5 streak freezes a month. " +
                    (RankProtection.price?.let { "Tap to buy · $it" } ?: "Tap to buy")
            },
            onClick = { if (!RankProtection.active) onBuyProtection() }
        )

        SettingsRow(
            label = "Sound",
            value = sound.label,
            onClick = { childLauncher.launch(Intent(context, SoundActivity::class.java)) }
        )

        SettingsRow(
            label = "Background wallpaper",
            value = wallpaper.label + if (wallpaper.isLive) " (live)" else "",
            onClick = { childLauncher.launch(Intent(context, WallpaperActivity::class.java)) }
        )
    }
}

@Composable
private fun SettingsRow(label: String, value: String, onClick: () -> Unit) {
    GlassCard(
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
        corner = 20.dp,
        contentPadding = 18.dp,
        onClick = onClick
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(label, color = Glass.textPrimary, fontSize = 16.sp)
                Text(
                    value,
                    color = Glass.textFaint,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
            Text("›", color = Glass.textSecondary, fontSize = 20.sp)
        }
    }
}
