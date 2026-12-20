package com.urbanmonk.zenmode.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import com.urbanmonk.zenmode.session.Ranks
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
import com.urbanmonk.zenmode.ui.components.ZenScaffold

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

    var detail by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<DetailPage?>(null) }
    detail?.let { page ->
        DetailDialog(page, wallpaper, onDismiss = { detail = null },
            onBuy = onBuyProtection, onPremium = { detail = DetailPage.PREMIUM })
    }
    val history = remember { SessionHistory(context) }
    val rank = remember(refreshToken, RankProtection.active) {
        Ranks.earned(Ranks.revealedBest(history.streakDays, history.celebratedRankDays)) ?: Ranks.ladder.first()
    }
    ZenScaffold(
        title = stringResource(R.string.settings_title), wallpaper = wallpaper, onAction = onDone,
        hero = {
            RankBadge(rank, size = 110.dp)
            Text(stringResource(R.string.app_name), color = Glass.textPrimary, fontSize = 26.sp,
                fontFamily = FontFamily.Serif)
        }
    ) {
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
        SettingsRow(stringResource(R.string.settings_protection),
            stringResource(if (RankProtection.active) R.string.premium_active else R.string.premium_details),
            crown = true) { detail = DetailPage.PREMIUM }
        SettingsRow(stringResource(R.string.freeze_title),
            if (RankProtection.active) stringResource(R.string.settings_protection_active, history.freezesLeft())
            else stringResource(R.string.premium_included),
            crown = true) { detail = DetailPage.FREEZES }
        SettingsRow(stringResource(R.string.about_title), "") { detail = DetailPage.ABOUT }
    }
}

@Composable
private fun SettingsRow(label: String, value: String, crown: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (crown) {
            Crown()
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(label, color = Glass.textPrimary, fontSize = 16.sp)
            if (value.isNotEmpty()) Text(value, color = Glass.textSecondary, fontSize = 13.sp,
                modifier = Modifier.padding(top = 3.dp))
        }
        Text(if (LocalLayoutDirection.current == LayoutDirection.Rtl) "‹" else "›",
            color = Glass.accent, fontSize = 22.sp)
    }
    HorizontalDivider(color = Glass.textSecondary.copy(alpha = 0.13f))
}
