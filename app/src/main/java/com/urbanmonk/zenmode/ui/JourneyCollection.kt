package com.urbanmonk.zenmode.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.urbanmonk.zenmode.R
import com.urbanmonk.zenmode.billing.RankProtection
import com.urbanmonk.zenmode.session.Rank
import com.urbanmonk.zenmode.session.Ranks
import com.urbanmonk.zenmode.settings.ZenPrefs
import com.urbanmonk.zenmode.ui.components.Glass
import com.urbanmonk.zenmode.ui.wallpaper.ZenBackground
import com.urbanmonk.zenmode.ui.wallpaper.ZenWallpaper
import kotlinx.coroutines.launch

/** Collection positions are independent of streak days. Empty slots never enter Ranks.ladder. */
internal enum class Chapter(val label: Int, val slots: IntRange, private vararg val titles: Int) {
    START(R.string.journey_start, 0..0),
    EARTH(R.string.chapter_earth, 1..3),
    FIRE(R.string.premium_fire, 4..6),
    AIR(R.string.premium_air, 7..9,
        R.string.rank_breeze_walker, R.string.rank_storm_ascendant, R.string.rank_spirit_of_vayu),
    WATER(R.string.premium_water, 10..12,
        R.string.rank_aqua_initiate, R.string.rank_guardian_of_the_abyss, R.string.rank_soul_of_varuna),
    ULTIMATE(R.string.chapter_ultimate, 13..13, R.string.rank_enlighted_one);

    fun title(index: Int) = rank(index)?.name ?: titles[index - slots.first]

    fun earned(current: Int) = slots.count { it <= current }
    fun landing(current: Int) = if (current in slots) current else slots.first

    companion object {
        val count = entries.sumOf { it.slots.count() }
        fun at(index: Int) = entries.first { index in it.slots }
        fun rank(index: Int) = Ranks.ladder.getOrNull(index)
        fun replay(index: Int, current: Int) = rank(index)?.takeIf { index in 1..current }
    }
}

private val Chapter.symbol: ImageVector
    get() = when (this) {
        Chapter.START -> Icons.Outlined.AutoAwesome
        Chapter.EARTH -> Icons.Outlined.Landscape
        Chapter.FIRE -> Icons.Outlined.LocalFireDepartment
        Chapter.AIR -> Icons.Outlined.Air
        Chapter.WATER -> Icons.Outlined.WaterDrop
        Chapter.ULTIMATE -> Icons.Outlined.Spa
    }

private val Chapter.tint: Color
    get() = when (this) {
        Chapter.AIR -> Color(0xFFA5F7DE)
        Chapter.WATER -> Color(0xFFA1CEFF)
        Chapter.FIRE -> Color(0xFFFFB277)
        Chapter.EARTH -> Color(0xFFC5DC9E)
        else -> Glass.accent
    }

private val foil = Brush.linearGradient(listOf(
    Color(0xFFBD8C4E), Color(0xFFFFF6CB), Color(0xFF7AC8B2),
    Color(0xFFE7B469), Color(0xFFFFEECC), Color(0xFFB5965D)
))
private val shade = Brush.verticalGradient(listOf(
    Color(0x660C1421), Color(0x40101827), Color(0x80080F19)
))
private val cardTint = Brush.verticalGradient(listOf(
    Color(0xB3081F22), Color(0x40032527), Color(0xBF062427), Color(0xCC062427)
))

@Composable
fun JourneyDialog(bestStreak: Int, onBuy: () -> Unit, onDismiss: () -> Unit) {
    val current = Ranks.earned(bestStreak) ?: Ranks.ladder.first()
    val currentIndex = Ranks.ladder.indexOf(current)
    val pager = rememberPagerState(initialPage = currentIndex) { Chapter.count }
    val index = pager.currentPage
    val chapter = Chapter.at(index)
    val scope = rememberCoroutineScope()
    val go: (Int) -> Unit = { target ->
        scope.launch { pager.scrollToPage(target.mod(Chapter.count)) }
    }
    val context = LocalContext.current
    val wallpaper = remember { ZenPrefs(context).wallpaper }
    var showCard by rememberSaveable { mutableStateOf(false) }
    var replay by remember { mutableStateOf<Rank?>(null) }
    if (showCard) {
        RankCardDialog(current) { showCard = false }
        return
    }
    replay?.let { rank ->
        // Dismissing a replay must never write celebratedRankDays or advance a streak.
        RankUpDialog(rank) { replay = null }
        return
    }
    Dialog(onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color(0xFF08131B)), contentAlignment = Alignment.TopCenter) {
            ZenBackground(wallpaper, animated = false)
            Box(Modifier.matchParentSize().background(shade))
            Column(
                Modifier.widthIn(max = 520.dp).fillMaxSize().safeDrawingPadding()
                    .verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.journey_title), color = Glass.textPrimary,
                            fontFamily = FontFamily.Serif, fontSize = 27.sp)
                        Text(dotJoin(streakLabel(bestStreak), stringResource(R.string.collection_count,
                            currentIndex + 1, Chapter.count)), color = Glass.textSecondary, fontSize = 13.sp)
                    }
                    CloseAction(onDismiss)
                }
                ChapterTabs(chapter) { go(it.landing(currentIndex)) }
                Spacer(Modifier.weight(1f))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically) { page ->
                        FoilPage(page, currentIndex) { replay = it }
                    }
                    IconButton(onClick = { go(index - 1) }, modifier = Modifier.align(Alignment.CenterStart)
                        .background(Color(0x5C172536), CircleShape).border(1.dp, Glass.edgeStrong, CircleShape)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.previous_rank),
                            tint = Glass.textPrimary)
                    }
                    IconButton(onClick = { go(index + 1) }, modifier = Modifier.align(Alignment.CenterEnd)
                        .background(Color(0x5C172536), CircleShape).border(1.dp, Glass.edgeStrong, CircleShape)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.next_rank),
                            tint = Glass.textPrimary)
                    }
                }
                Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(chapter.label), Modifier.weight(1f), color = Glass.accent,
                        letterSpacing = 1.sp, fontWeight = FontWeight.Medium, fontSize = 15.sp)
                    Text(stringResource(R.string.collection_count, chapter.earned(currentIndex), chapter.slots.count()),
                        color = Glass.textSecondary, fontSize = 13.sp)
                }
                Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    chapter.slots.forEach { slot ->
                        Tier(Modifier.weight(1f), slot, index == slot, currentIndex) { go(slot) }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        SecondaryAction(stringResource(R.string.view_rank_card)) { showCard = true }
                    }
                    Row(Modifier.weight(1f).clip(CircleShape).clickable(role = Role.Button, onClick = onBuy)
                        .heightIn(min = 48.dp).padding(6.dp), horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically) {
                        Crown(20.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(if (RankProtection.active) R.string.premium_active else R.string.collection_premium),
                            color = Glass.accent, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun ChapterTabs(selected: Chapter, select: (Chapter) -> Unit) {
    val scale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
        .background(Color(0x5C071019)).padding(4.dp)) {
        val columns = if (maxWidth.value / scale >= 320f) 6 else 3
        Column(Modifier.selectableGroup()) {
            Chapter.entries.chunked(columns).forEach { group ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    group.forEach { tab ->
                        val on = selected == tab
                        Column(
                            Modifier.weight(if (tab == Chapter.ULTIMATE && columns == 6) 1.3f else 1f)
                                .clip(RoundedCornerShape(17.dp))
                                .background(if (on) Color(0x30FFFFFF) else Color.Transparent)
                                .selectable(on, role = Role.Tab) { select(tab) }
                                .heightIn(min = 54.dp).padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(tab.symbol, null, Modifier.size(20.dp), tint = if (on) tab.tint else Glass.textSecondary)
                            Text(stringResource(tab.label), fontSize = 12.sp, textAlign = TextAlign.Center,
                                color = if (on) tab.tint else Glass.textSecondary)
                        }
                    }
                }
            }
        }
    }
}

private fun tierName(chapter: Chapter, index: Int) =
    listOf("I", "II", "III")[index - chapter.slots.first]

@Composable
private fun Tier(modifier: Modifier, index: Int, selected: Boolean, current: Int, select: () -> Unit) {
    val chapter = Chapter.at(index)
    val rank = Chapter.rank(index)
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier.clip(shape).background(if (selected) Color(0x30FFFFFF) else Color(0x18FFFFFF))
            .border(1.dp, if (selected) Color.White.copy(alpha = .6f) else Color.Transparent, shape)
            .selectable(selected, role = Role.Tab, onClick = select)
            .heightIn(min = 50.dp).padding(4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        if (rank == null) Icon(chapter.symbol, null, Modifier.size(22.dp), tint = chapter.tint)
        else RankBadge(rank, size = 32.dp, locked = index > current, animate = false)
        Spacer(Modifier.width(4.dp))
        val label = when {
            rank != null -> stringResource(R.string.journey_day, rank.days)
            chapter == Chapter.ULTIMATE -> stringResource(chapter.label)
            else -> tierName(chapter, index)
        }
        Text(label, color = if (selected) Glass.textPrimary else Glass.textSecondary, fontSize = 13.sp)
    }
}

@Composable
private fun FoilPage(index: Int, current: Int, play: (Rank) -> Unit) {
    val chapter = Chapter.at(index)
    val rank = Chapter.rank(index)
    val shape = RoundedCornerShape(26.dp)
    val availableReplay = Chapter.replay(index, current)
    Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp).clip(shape).background(foil).padding(3.dp)
        .clip(RoundedCornerShape(23.dp)), contentAlignment = Alignment.Center) {
        Box(Modifier.matchParentSize()) {
            ZenBackground(ZenWallpaper.FOREST_STREAM, animated = false)
            Box(Modifier.matchParentSize().background(cardTint))
        }
        Column(
            Modifier.fillMaxWidth().padding(5.dp).border(1.dp, Color(0x70FFE7AF), RoundedCornerShape(19.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("BODHI", color = Glass.accent, fontSize = 12.sp, letterSpacing = 2.sp)
                Text("LV. " + (index + 1).toString().padStart(2, '0'), color = Glass.accent, fontSize = 12.sp)
            }
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val size = minOf(maxWidth, 216.dp)
                if (rank != null) {
                    RankBadge(rank, size = size, locked = index > current, animate = index == current)
                } else {
                    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(size * .86f).clip(CircleShape)
                            .background(Brush.radialGradient(listOf(chapter.tint.copy(alpha = .25f), Color(0xFF08151F))))
                            .border(1.dp, Glass.accent.copy(alpha = .7f), CircleShape).padding(7.dp)
                            .border(1.dp, Glass.edge, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(chapter.symbol, null, Modifier.size(size * .40f), tint = chapter.tint)
                        }
                    }
                }
            }
            Text(stringResource(chapter.title(index)), color = Color(0xFFFFF2D1), fontSize = 24.sp, fontFamily = FontFamily.Serif,
                textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            if (rank != null) {
                Text(stringResource(rank.motto), color = Glass.textPrimary, fontSize = 14.sp,
                    textAlign = TextAlign.Center)
            }
            val status = when {
                rank == null -> stringResource(R.string.collection_locked)
                index == current -> stringResource(R.string.journey_current)
                index < current -> stringResource(R.string.collection_earned)
                else -> stringResource(R.string.journey_reach, streakLabel(rank.days))
            }
            Text(status, color = Glass.accent, fontSize = 13.sp, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 10.dp))
            if (availableReplay != null) {
                Row(Modifier.clip(CircleShape).clickable(role = Role.Button) { play(availableReplay) }
                    .heightIn(min = 48.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Replay, null, Modifier.size(18.dp), tint = Glass.accent)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.replay_rank), fontSize = 13.sp, color = Glass.textPrimary)
                }
            }
        }
    }
}
