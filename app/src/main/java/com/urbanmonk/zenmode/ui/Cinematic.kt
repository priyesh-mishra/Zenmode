package com.urbanmonk.zenmode.ui

import android.content.Intent
import androidx.core.net.toUri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Landscape
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.urbanmonk.zenmode.BuildConfig
import com.urbanmonk.zenmode.R
import com.urbanmonk.zenmode.billing.RankProtection
import com.urbanmonk.zenmode.session.SessionHistory
import com.urbanmonk.zenmode.ui.components.Glass
import com.urbanmonk.zenmode.ui.wallpaper.ZenBackground
import com.urbanmonk.zenmode.ui.wallpaper.ZenWallpaper

private val midnight = Brush.linearGradient(
    listOf(Color(0x5C2A3B47), Color(0x5C16222F), Color(0x66080E17))
)
private val pearl = Brush.verticalGradient(
    listOf(Color(0xFFFFFFFF), Color(0xFFF4F6F8), Color(0xFFE4E9EE))
)

@Composable
fun CinemaPanel(
    modifier: Modifier = Modifier,
    padding: Dp = 18.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(30.dp)
    Column(
        modifier.fillMaxWidth().clip(shape).background(midnight)
            .border(1.dp, Glass.edgeStrong, shape).padding(padding),
        horizontalAlignment = Alignment.CenterHorizontally, content = content
    )
}

@Composable
fun GoldAction(text: String, enabled: Boolean = true, compact: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val size = if (compact) Modifier.heightIn(min = 48.dp) else Modifier.fillMaxWidth().heightIn(min = 52.dp)
    Box(
        size.clip(shape)
            .background(if (enabled) pearl else Glass.fill)
            .border(1.dp, Glass.edgeStrong, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = if (enabled) Color(0xFF102132) else Glass.textSecondary,
            fontSize = if (compact) 14.sp else 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

@Composable
fun CloseAction(onClose: () -> Unit) {
    GoldAction(stringResource(R.string.action_close), compact = true, onClick = onClose)
}

@Composable
fun SecondaryAction(label: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier.heightIn(min = 48.dp).clip(shape).background(Color(0x4D102030))
            .background(Glass.fill).border(1.dp, Glass.edge, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Glass.textPrimary, fontSize = 14.sp,
            fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    }
}

@Composable
fun Crown(size: Dp = 24.dp, description: String? = null) {
    Icon(painterResource(R.drawable.ic_premium_crown), description, Modifier.size(size), tint = Glass.accent)
}

@Composable
fun HomeTools(onPremium: () -> Unit, onSettings: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.clip(shape).background(Color(0x5C0B1A2B)).background(Glass.fill)
            .border(1.dp, Glass.edgeStrong, shape).padding(horizontal = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onPremium) {
            Crown(26.dp, stringResource(if (RankProtection.active) R.string.premium_active else R.string.premium_title))
        }
        Box(Modifier.width(1.dp).height(20.dp).background(Color.White.copy(alpha = .25f)))
        IconButton(onClick = onSettings) {
            Icon(Icons.Filled.Settings, stringResource(R.string.home_settings), tint = Glass.textPrimary)
        }
    }
}

enum class DetailPage { PREMIUM, FREEZES, ABOUT }

@Composable
private fun PremiumEnvironments() {
    Text(stringResource(R.string.premium_environments), color = Glass.textPrimary,
        fontSize = 18.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 14.dp))
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        val compact = maxWidth < 270.dp || androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.25f
        val entries = listOf(
            Triple(R.string.island_name_earth, Icons.Outlined.Landscape, Glass.accent),
            Triple(R.string.premium_fire, Icons.Outlined.LocalFireDepartment, Color(0xFFFFAB82)),
            Triple(R.string.premium_water, Icons.Outlined.WaterDrop, Color(0xFF8FD9FF)),
            Triple(R.string.premium_air, Icons.Outlined.Air, Color(0xFFADEBD9))
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            entries.chunked(if (compact) 2 else 4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { (label, icon, tint) ->
                        val shape = RoundedCornerShape(16.dp)
                        Column(
                            Modifier.weight(1f).clip(shape).background(tint.copy(alpha = .07f))
                                .background(Glass.fill).border(1.dp, Glass.edge, shape).padding(vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(icon, null, Modifier.size(27.dp), tint = tint)
                            Text(stringResource(label), color = Glass.textPrimary, fontSize = 13.sp,
                                textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Benefit(icon: ImageVector, label: Int, detail: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Icon(icon, null, Modifier.padding(end = 14.dp).size(24.dp), tint = Glass.accent)
        Column {
            Text(stringResource(label), color = Glass.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Medium)
            Text(detail, color = Glass.textSecondary, fontSize = 14.sp, lineHeight = 20.sp,
                modifier = Modifier.padding(top = 3.dp))
        }
    }
}

/** Uses the existing Play product. A static poster avoids a second decoder behind the dialog. */
@Composable
fun DetailDialog(
    page: DetailPage, wallpaper: ZenWallpaper, onDismiss: () -> Unit,
    onBuy: () -> Unit, onPremium: () -> Unit = {}
) {
    val context = LocalContext.current
    val owned = RankProtection.active
    val price = RankProtection.price
    val history = remember { SessionHistory(context) }
    val supported = remember { MeditateActivity.supported(context) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color(0xFF08111B)), contentAlignment = Alignment.Center) {
            ZenBackground(wallpaper, animated = false, scrim = 1.45f)
            key(page) {
                Column(
                    Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())
                        .padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        CloseAction(onDismiss)
                    }
                    Spacer(Modifier.height(20.dp))
                    when (page) {
                        DetailPage.FREEZES -> Icon(Icons.Outlined.AcUnit, null, Modifier.size(50.dp), tint = Glass.accent)
                        DetailPage.PREMIUM -> Crown(54.dp)
                        DetailPage.ABOUT -> RankBadge(com.urbanmonk.zenmode.session.Ranks.ladder.first(), size = 96.dp)
                    }
                    Text(stringResource(when (page) {
                        DetailPage.PREMIUM -> R.string.premium_title
                        DetailPage.FREEZES -> R.string.freeze_title
                        DetailPage.ABOUT -> R.string.about_title
                    }), fontSize = 30.sp, fontFamily = FontFamily.Serif, color = Glass.textPrimary,
                        textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 14.dp))
                    CinemaPanel(Modifier.widthIn(max = 520.dp)) {
                        when (page) {
                            DetailPage.ABOUT -> {
                                Text(stringResource(R.string.app_name) + " · " + BuildConfig.VERSION_NAME,
                                    color = Glass.accent, fontSize = 18.sp)
                                Text(stringResource(R.string.home_tagline), color = Glass.textPrimary,
                                    modifier = Modifier.padding(vertical = 20.dp))
                                GoldAction(stringResource(R.string.settings_coffee)) {
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, "https://ko-fi.com/mad0xx".toUri()))
                                    } catch (e: android.content.ActivityNotFoundException) {
                                        android.util.Log.w("ZenMode", "No browser for support link", e)
                                    }
                                }
                            }
                            DetailPage.FREEZES -> {
                                Text(stringResource(R.string.freeze_info), color = Glass.textPrimary,
                                    fontSize = 16.sp, lineHeight = 23.sp, modifier = Modifier.padding(bottom = 18.dp))
                                if (owned) {
                                    Text(stringResource(R.string.settings_protection_active, history.freezesLeft()),
                                        color = Glass.success, modifier = Modifier.padding(vertical = 12.dp))
                                }
                                GoldAction(stringResource(if (owned) R.string.action_done else R.string.premium_details),
                                    onClick = if (owned) onDismiss else onPremium)
                            }
                            DetailPage.PREMIUM -> {
                                Text(stringResource(if (owned) R.string.premium_active else R.string.premium_once),
                                    color = if (owned) Glass.success else Glass.accent, fontSize = 15.sp)
                                if (supported) PremiumEnvironments()
                                Benefit(Icons.Outlined.Wallpaper, R.string.premium_wallpapers,
                                    stringResource(R.string.premium_wallpaper_access))
                                Benefit(Icons.Outlined.Shield, R.string.settings_protection, stringResource(R.string.premium_rank))
                                Benefit(Icons.Outlined.AcUnit, R.string.freeze_title, stringResource(R.string.freeze_info))
                                Spacer(Modifier.height(10.dp))
                                if (owned) {
                                    Text(stringResource(R.string.settings_protection_active, history.freezesLeft()),
                                        color = Glass.success, modifier = Modifier.padding(bottom = 16.dp))
                                    GoldAction(stringResource(R.string.action_done), onClick = onDismiss)
                                } else {
                                    if (price != null) {
                                        GoldAction(stringResource(R.string.protect_buy_price, price), onClick = onBuy)
                                    }
                                    Text(stringResource(R.string.premium_restore), color = Glass.textSecondary,
                                        fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
