package com.urbanmonk.zenmode.ui

import android.content.Context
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.urbanmonk.zenmode.R
import com.urbanmonk.zenmode.billing.RankProtection
import com.urbanmonk.zenmode.billing.RankProtectionBilling
import com.urbanmonk.zenmode.session.SessionHistory
import com.urbanmonk.zenmode.settings.AppLanguage
import com.urbanmonk.zenmode.settings.ZenPrefs
import com.urbanmonk.zenmode.ui.components.Glass
import com.urbanmonk.zenmode.ui.components.GlassBox
import com.urbanmonk.zenmode.ui.components.GlassCard
import com.urbanmonk.zenmode.ui.components.ZenScaffold

private const val SUPPORT_URL = "https://ko-fi.com/mad0xx"

class SettingsActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }
    private var billing: RankProtectionBilling? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        billing = RankProtectionBilling(this).also { it.connect() }
        setContent { SettingsScreen(onDone = { finish() }, onBuyProtection = ::buyProtection) }
    }

    private fun buyProtection() {
        if (billing?.buy(this) != true) {
            Toast.makeText(this, R.string.protection_unavailable, Toast.LENGTH_LONG).show()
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
        title = stringResource(R.string.settings_title),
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
                    contentDescription = stringResource(R.string.settings_coffee),
                    tint = Glass.accent,
                    modifier = Modifier.padding(11.dp).size(22.dp)
                )
            }
        }
    ) {
        val history = remember { SessionHistory(context) }
        SettingsRow(
            label = stringResource(R.string.settings_protection),
            value = if (RankProtection.active) {
                stringResource(R.string.settings_protection_active, history.freezesLeft())
            } else {
                RankProtection.price?.let { stringResource(R.string.settings_protection_offer_price, it) }
                    ?: stringResource(R.string.settings_protection_offer)
            },
            onClick = { if (!RankProtection.active) onBuyProtection() }
        )

        SettingsRow(
            label = stringResource(R.string.settings_sound),
            value = stringResource(sound.label),
            onClick = { childLauncher.launch(Intent(context, SoundActivity::class.java)) }
        )

        SettingsRow(
            label = stringResource(R.string.settings_wallpaper),
            value = wallpaperName(wallpaper),
            onClick = { childLauncher.launch(Intent(context, WallpaperActivity::class.java)) }
        )

        SettingsRow(
            label = stringResource(R.string.settings_language),
            value = AppLanguage.currentName(context),
            onClick = { childLauncher.launch(Intent(context, LanguageActivity::class.java)) }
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
            Text(if (LocalLayoutDirection.current == LayoutDirection.Rtl) "‹" else "›", color = Glass.textSecondary, fontSize = 20.sp)
        }
    }
}
