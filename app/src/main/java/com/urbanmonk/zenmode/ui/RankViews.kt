package com.urbanmonk.zenmode.ui

import android.annotation.SuppressLint
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.urbanmonk.zenmode.R
import com.urbanmonk.zenmode.billing.RankProtection
import com.urbanmonk.zenmode.session.Element
import com.urbanmonk.zenmode.session.Rank
import com.urbanmonk.zenmode.session.Ranks
import com.urbanmonk.zenmode.session.StreakNotice
import com.urbanmonk.zenmode.ui.components.Glass
import com.urbanmonk.zenmode.ui.components.GlassCard
import kotlinx.coroutines.delay

fun elementColor(element: Element): Color = when (element) {
    Element.FIRE -> Color(0xFFFF9A4D)
    Element.EARTH -> Color(0xFFB8C977)
    Element.WATER -> Color(0xFF6CC4F5)
    Element.AIR -> Color(0xFFD8ECFA)
    Element.SPIRIT -> Color(0xFFFFD86B)
}

/** Home card: current rank, live streak, and how far the next rank is. */
@Composable
fun RankCard(
    bestStreak: Int,
    currentStreak: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    freezesLeft: Int? = null,
    onBadgeClick: (() -> Unit)? = null
) {
    val rank = Ranks.earned(bestStreak)
    val next = Ranks.next(bestStreak)

    GlassCard(modifier = modifier.fillMaxWidth(), contentPadding = 14.dp, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Cross-fade when a new rank replaces the old one.
            // Tapping Bodhi opens him meditating in 3D.
            val badgeTap = if (onBadgeClick != null) Modifier.clip(CircleShape).clickable(onClick = onBadgeClick) else Modifier
            Crossfade(targetState = rank, animationSpec = tween(700), label = "rank", modifier = badgeTap) { shown ->
                if (shown != null) {
                    RankBadge(shown, size = 76.dp)
                } else {
                    // Before day one: tease the first rank, greyed.
                    RankBadge(Ranks.ladder.first(), size = 76.dp, locked = true)
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    rank?.let { stringResource(it.name) } ?: stringResource(R.string.rank_begin_journey),
                    color = Glass.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Medium
                )
                Text(
                    when {
                        currentStreak <= 0 -> stringResource(R.string.rank_start_streak_today)
                        freezesLeft != null -> dotJoin(streakLabel(currentStreak), pluralStringResource(R.plurals.rank_freezes_left, freezesLeft, freezesLeft))
                        else -> streakLabel(currentStreak)
                    },
                    color = Glass.textFaint, fontSize = 12.sp
                )
                if (next != null) {
                    val from = rank?.days ?: 0
                    val target = ((currentStreak - from).toFloat() / (next.days - from)).coerceIn(0f, 1f)
                    // Fills from empty on open, then glides as the streak grows.
                    val fill = remember { Animatable(0f) }
                    LaunchedEffect(target) { fill.animateTo(target, tween(900)) }
                    val progress = fill.value
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))
                            .background(Color.White.copy(alpha = 0.12f))
                    ) {
                        Box(
                            Modifier.fillMaxWidth(progress).height(5.dp).clip(RoundedCornerShape(3.dp))
                                .background(elementColor(next.element))
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    if (currentStreak >= next.days) {
                        // Earned, but its evolution has not played yet.
                        Text(stringResource(R.string.rank_ready_to_evolve), color = elementColor(next.element), fontSize = 11.sp)
                    } else {
                        Text(stringResource(R.string.rank_days_to_next, daysLabel(next.days - currentStreak), stringResource(next.name)), color = Glass.textFaint, fontSize = 11.sp)
                    }
                } else {
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(R.string.rank_all_earned), color = elementColor(Element.SPIRIT), fontSize = 11.sp)
                }
            }
        }
    }
}

/** Full ladder: earned ranks lit, the rest greyed with their day count. */
@Composable
fun JourneyDialog(bestStreak: Int, onBuy: () -> Unit, onDismiss: () -> Unit) {
    val current = Ranks.earned(bestStreak)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color(0xFF0D1015)).systemBarsPadding()) {
            Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.journey_title), color = Glass.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Medium)
                        Text(
                            dotJoin(
                                streakLabel(bestStreak),
                                stringResource(if (RankProtection.active) R.string.journey_protected else R.string.journey_unprotected)
                            ),
                            color = Glass.textFaint, fontSize = 12.sp
                        )
                    }
                    Text(
                        stringResource(R.string.action_close), color = Glass.textSecondary, fontSize = 14.sp,
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onDismiss).padding(10.dp)
                    )
                }
                Spacer(Modifier.height(12.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!RankProtection.active) item(key = "protect") { ProtectCard(onBuy) }
                    items(Ranks.ladder, key = { it.key }) { rank ->
                        JourneyRow(rank, earned = rank.days <= bestStreak, isCurrent = rank == current)
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
        }
    }
}

@Composable
private fun JourneyRow(rank: Rank, earned: Boolean, isCurrent: Boolean) {
    val accent = elementColor(rank.element)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (isCurrent) accent.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.04f))
            .padding(10.dp)
    ) {
        RankBadge(rank, size = 72.dp, locked = !earned, animate = isCurrent)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(rank.name),
                color = if (earned) Glass.textPrimary else Glass.textFaint,
                fontSize = 16.sp, fontWeight = FontWeight.Medium
            )
            Text(
                if (earned) stringResource(rank.motto) else stringResource(R.string.journey_reach, streakLabel(rank.days)),
                color = Glass.textFaint, fontSize = 12.sp
            )
        }
        Text(
            when {
                isCurrent -> stringResource(R.string.journey_current)
                rank.days == 0 -> stringResource(R.string.journey_start)
                else -> stringResource(R.string.journey_day, rank.days)
            },
            color = if (isCurrent) accent else Glass.textFaint,
            fontSize = 11.sp
        )
    }
}

/** Shown once, the first time the home screen opens after a rank is earned. */
@Composable
fun RankUpDialog(rank: Rank, onDismiss: () -> Unit) {
    // Three beats: the rank you had, the evolution, the rank you earned.
    // The evolution is the rank's upgrade clip (res/raw/rank_up_<key>) when
    // there is one, otherwise a short cross-fade.
    val previous = Ranks.ladder.getOrNull(Ranks.ladder.indexOf(rank) - 1)
    val upgradeClip = rememberUpgradeClip(rank.key)
    var phase by remember(rank) { mutableStateOf(if (previous != null) RankUpPhase.OLD else RankUpPhase.NEW) }
    LaunchedEffect(rank) {
        if (phase == RankUpPhase.OLD) {
            delay(1400)
            phase = if (upgradeClip != null) RankUpPhase.EVOLVING else RankUpPhase.NEW
        }
    }
    // After a clip the badge is already full size, so only a gentle settle;
    // otherwise it pops in from small.
    val pop = remember(rank) { Animatable(if (upgradeClip != null) 0.92f else 0.6f) }
    LaunchedEffect(rank, phase) {
        if (phase == RankUpPhase.NEW) {
            pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
        }
    }
    val shown = if (phase == RankUpPhase.OLD && previous != null) previous else rank
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().background(Color(0xFF080A0E)).clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                Text(stringResource(if (phase == RankUpPhase.NEW) R.string.rankup_new else R.string.rankup_yours), color = Glass.textFaint, fontSize = 12.sp, letterSpacing = 3.sp)
                // Your burst video behind, badge on top covering its bright core.
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(360.dp)) {
                    Crossfade(targetState = phase, animationSpec = tween(450), label = "rankUp") { p ->
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            when (p) {
                                RankUpPhase.OLD -> RankBadge(previous ?: rank, size = 262.dp)
                                RankUpPhase.EVOLVING -> {
                                    // The old badge stays underneath so there is no blank
                                    // moment while the clip loads its first frame.
                                    RankBadge(previous ?: rank, size = 262.dp, animate = false)
                                    BurstVideo(
                                        upgradeClip ?: R.raw.rank_burst, background = Color(0xFF080A0E),
                                        modifier = Modifier.size(240.dp),
                                        loop = false, fadeFrom = 0.9f,
                                        onComplete = { phase = RankUpPhase.NEW }
                                    )
                                }
                                RankUpPhase.NEW -> {
                                    BurstVideo(R.raw.rank_burst, background = Color(0xFF080A0E), modifier = Modifier.fillMaxSize())
                                    RankBadge(rank, size = 262.dp, modifier = Modifier.scale(pop.value))
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    when (phase) {
                        RankUpPhase.OLD -> stringResource(shown.name)
                        RankUpPhase.EVOLVING -> stringResource(R.string.rankup_evolving)
                        RankUpPhase.NEW -> stringResource(rank.name)
                    },
                    color = Glass.textPrimary, fontSize = 26.sp, fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    if (phase == RankUpPhase.NEW) stringResource(rank.motto) else " ",
                    color = Glass.textSecondary, fontSize = 14.sp, textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    if (phase == RankUpPhase.NEW) streakLabel(rank.days) else " ",
                    color = elementColor(rank.element), fontSize = 12.sp
                )
                Spacer(Modifier.height(28.dp))
                Text(
                    stringResource(R.string.action_continue),
                    color = Color(0xFF0D1015), fontSize = 15.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(24.dp))
                        .background(Glass.textPrimary)
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 36.dp, vertical = 12.dp)
                )
            }
        }
    }
}

@SuppressLint("DiscouragedApi")
@Composable
private fun rememberUpgradeClip(key: String): Int? {
    val context = LocalContext.current
    return remember(key) {
        context.resources.getIdentifier("rank_up_$key", "raw", context.packageName).takeIf { it != 0 }
    }
}

private enum class RankUpPhase { OLD, EVOLVING, NEW }

/**
 * One-time update pop-up introducing the rank journey and Bodhi, the monk
 * whose badges evolve as the streak grows.
 */
@Composable
fun JourneyIntroDialog(onBegin: () -> Unit, onLater: () -> Unit) {
    val pop = remember { Animatable(0.6f) }
    LaunchedEffect(Unit) {
        pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }
    val ladder = Ranks.ladder
    Dialog(onDismissRequest = onLater, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().background(Color(0xFF080A0E)).systemBarsPadding(),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(28.dp)) {
                Text(stringResource(R.string.intro_label), color = Glass.textFaint, fontSize = 12.sp, letterSpacing = 3.sp)
                Spacer(Modifier.height(10.dp))
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(300.dp)) {
                    BurstVideo(R.raw.rank_burst, background = Color(0xFF080A0E), modifier = Modifier.fillMaxSize())
                    RankBadge(ladder.first(), size = 220.dp, modifier = Modifier.scale(pop.value))
                }
                Text(
                    stringResource(R.string.intro_title),
                    color = Glass.textPrimary, fontSize = 24.sp, fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center, lineHeight = 30.sp
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.intro_body),
                    color = Glass.textSecondary, fontSize = 14.sp, textAlign = TextAlign.Center, lineHeight = 20.sp
                )
                Spacer(Modifier.height(16.dp))
                // A peek at the path ahead: the next few badges, locked.
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    ladder.drop(1).take(4).forEach { RankBadge(it, size = 54.dp, locked = true, animate = false) }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.intro_warning),
                    color = Glass.textFaint, fontSize = 12.sp, textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(24.dp))
                Text(
                    stringResource(R.string.intro_begin),
                    color = Color(0xFF0D1015), fontSize = 15.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(24.dp))
                        .background(Glass.textPrimary)
                        .clickable(onClick = onBegin)
                        .padding(horizontal = 36.dp, vertical = 12.dp)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.action_later), color = Glass.textSecondary, fontSize = 14.sp,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onLater).padding(12.dp)
                )
            }
        }
    }
}

/**
 * Shown once after missed days were settled: freezes used, a protected fall
 * back to the start of the rank, or (free) a streak that ended.
 */
@Composable
fun StreakNoticeDialog(notice: StreakNotice, freezesLeft: Int, onBuy: () -> Unit, onDismiss: () -> Unit) {
    val bg = Color(0xFF080A0E)
    // Buying from here restores the rank, which settles the notice.
    LaunchedEffect(RankProtection.active) { if (RankProtection.active && notice is StreakNotice.Reset) onDismiss() }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(bg).systemBarsPadding(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(28.dp)) {
                val (label, rank, locked) = when (notice) {
                    is StreakNotice.Frozen -> Triple(stringResource(R.string.notice_frozen_label), Ranks.earned(notice.streak), false)
                    is StreakNotice.FellBack -> Triple(stringResource(R.string.notice_protected_label), Ranks.earned(notice.to), false)
                    is StreakNotice.Reset -> Triple(stringResource(R.string.notice_ended_label), Ranks.earned(notice.from), true)
                }
                Text(label, color = Glass.textFaint, fontSize = 12.sp, letterSpacing = 3.sp)
                Spacer(Modifier.height(18.dp))
                RankBadge(rank ?: Ranks.ladder.first(), size = 220.dp, locked = locked)
                Spacer(Modifier.height(22.dp))
                val (title, body) = when (notice) {
                    is StreakNotice.Frozen -> Pair(
                        stringResource(R.string.notice_frozen_title),
                        pluralStringResource(R.plurals.notice_frozen_body, notice.days, notice.days, streakLabel(notice.streak), freezesLeft)
                    )
                    is StreakNotice.FellBack -> Pair(
                        stringResource(R.string.notice_fellback_title, stringResource((rank ?: Ranks.ladder.first()).name)),
                        stringResource(R.string.notice_fellback_body, notice.from, notice.to)
                    )
                    is StreakNotice.Reset -> Pair(
                        stringResource(R.string.notice_reset_title, stringResource(Ranks.ladder.first().name)),
                        stringResource(R.string.notice_reset_body, streakLabel(notice.from))
                    )
                }
                Text(title, color = Glass.textPrimary, fontSize = 24.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Text(body, color = Glass.textSecondary, fontSize = 14.sp, textAlign = TextAlign.Center, lineHeight = 20.sp)
                Spacer(Modifier.height(24.dp))
                if (notice is StreakNotice.Reset && rank != null) {
                    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.protection_title), color = Glass.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                stringResource(R.string.protection_restore_body, stringResource(rank.name)),
                                color = Glass.textSecondary, fontSize = 13.sp, textAlign = TextAlign.Center, lineHeight = 18.sp
                            )
                            Spacer(Modifier.height(14.dp))
                            PillButton(
                                RankProtection.price?.let { stringResource(R.string.protection_buy_ranks_price, it) } ?: stringResource(R.string.protection_buy_ranks),
                                onClick = onBuy
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.protection_start_again), color = Glass.textSecondary, fontSize = 14.sp,
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onDismiss).padding(12.dp)
                    )
                } else {
                    PillButton(stringResource(R.string.action_continue), onClick = onDismiss)
                }
            }
        }
    }
}

/** The standing offer at the top of the journey, until rank protection is bought. */
@Composable
private fun ProtectCard(onBuy: () -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.protect_card_title), color = Glass.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.protect_card_body),
                color = Glass.textSecondary, fontSize = 13.sp, textAlign = TextAlign.Center, lineHeight = 18.sp
            )
            Spacer(Modifier.height(14.dp))
            PillButton(RankProtection.price?.let { stringResource(R.string.protect_buy_price, it) } ?: stringResource(R.string.protect_buy), onClick = onBuy)
        }
    }
}

@Composable
private fun PillButton(text: String, onClick: () -> Unit) {
    Text(
        text,
        color = Color(0xFF0D1015), fontSize = 15.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(24.dp))
            .background(Glass.textPrimary)
            .clickable(onClick = onClick)
            .padding(horizontal = 32.dp, vertical = 12.dp)
    )
}
