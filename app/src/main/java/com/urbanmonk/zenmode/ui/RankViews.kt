package com.urbanmonk.zenmode.ui

import android.annotation.SuppressLint
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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

    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        val tap = if (onBadgeClick == null) Modifier else Modifier.clip(CircleShape)
            .clickable(onClickLabel = stringResource(R.string.visit_bodhi), onClick = onBadgeClick)
        Crossfade(targetState = rank, animationSpec = tween(700), label = "rank", modifier = tap) {
            RankBadge(it ?: Ranks.ladder.first(), size = 112.dp, locked = it == null)
        }
        Column(
            Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0x5C081420))
                .clickable(onClickLabel = stringResource(R.string.journey_title), onClick = onClick)
                .padding(horizontal = 18.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(stringResource(rank?.name ?: R.string.rank_begin_journey) + "  " + forwardArrow(),
                color = Glass.accent, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(when {
                next == null -> stringResource(R.string.journey_title)
                currentStreak <= 0 -> stringResource(R.string.rank_start_streak_today)
                currentStreak >= next.days -> stringResource(R.string.rank_ready_to_evolve)
                else -> stringResource(R.string.rank_days_to_next, daysLabel(next.days - currentStreak), stringResource(next.name))
            }, color = Glass.textPrimary, fontSize = 13.sp, textAlign = TextAlign.Center)
            if (freezesLeft != null) {
                Text(pluralStringResource(R.plurals.rank_freezes_left, freezesLeft, freezesLeft),
                    color = Glass.textSecondary, fontSize = 12.sp)
            }
        }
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
            Modifier.fillMaxSize().background(Color(0xFF080A0E)).systemBarsPadding().clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.verticalScroll(rememberScrollState()).padding(32.dp)) {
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
                GoldAction(stringResource(R.string.action_continue), onClick = onDismiss)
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
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.verticalScroll(rememberScrollState()).padding(28.dp)) {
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
                GoldAction(stringResource(R.string.intro_begin), onClick = onBegin)
                Spacer(Modifier.height(6.dp))
                SecondaryAction(stringResource(R.string.action_later), onLater)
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
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.verticalScroll(rememberScrollState()).padding(28.dp)) {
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
                    GoldAction(stringResource(R.string.protection_start_again), onClick = onDismiss)
                    Spacer(Modifier.height(12.dp))
                    ProtectCard(onBuy)
                } else {
                    GoldAction(stringResource(R.string.action_continue), onClick = onDismiss)
                }
            }
        }
    }
}

/** Open benefits first. Only the explicit purchase action starts checkout. */
@Composable
private fun ProtectCard(onBuy: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), onClick = onBuy) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Crown()
            Spacer(Modifier.width(12.dp))
            Text(stringResource(if (RankProtection.active) R.string.premium_active else R.string.premium_details),
                color = Glass.textPrimary, fontSize = 16.sp)
        }
    }
}
