package com.urbanmonk.zenmode.ui.components

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.urbanmonk.zenmode.R
import kotlin.math.abs

private val itemHeight
    @Composable get() = with(androidx.compose.ui.platform.LocalDensity.current) {
        40.sp.toDp().coerceAtLeast(40.dp)
    }
private const val VISIBLE_ROWS = 3          // odd, so one row sits dead-centre
private const val HALF = VISIBLE_ROWS / 2

/**
 * A clock-style time picker: three scroll wheels for hours, minutes and seconds.
 *
 * Wheels beat the old fixed dial for this because the range is now huge (one
 * minute up to a full day) and the user wants exact values like "1 min 30 sec",
 * which a snap-to-5-minute dial could never express. Each column snaps to whole
 * values and the centred row is the selection, matching the phone's own timer.
 *
 * [onChange] fires continuously as a wheel settles. The caller clamps the total
 * to the allowed range; this component only reports raw h/m/s.
 */
@Composable
fun DurationWheelPicker(
    hours: Int,
    minutes: Int,
    seconds: Int,
    onChange: (hours: Int, minutes: Int, seconds: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.Center) {
            // Selection band, aligned with the centre row of all three wheels.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(itemHeight)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.14f))
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Wheel(Modifier.weight(1f), range = 0..24, selected = hours) { onChange(it, minutes, seconds) }
                Wheel(Modifier.weight(1f), range = 0..59, selected = minutes) { onChange(hours, it, seconds) }
                Wheel(Modifier.weight(1f), range = 0..59, selected = seconds) { onChange(hours, minutes, it) }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 6.dp)
        ) {
            listOf(R.string.wheel_hours, R.string.wheel_minutes, R.string.wheel_seconds).forEach { label ->
                Text(
                    text = stringResource(label),
                    color = Glass.textFaint,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun Wheel(
    modifier: Modifier,
    range: IntRange,
    selected: Int,
    onValueChange: (Int) -> Unit
) {
    val values = remember(range) { range.toList() }
    val initial = values.indexOf(selected).coerceAtLeast(0)
    // With HALF blank spacer rows above the data, the first visible list index
    // equals the centred value's data index, so this positions `selected` at the
    // centre on first show.
    val state = rememberLazyListState(initialFirstVisibleItemIndex = initial)
    val fling = rememberSnapFlingBehavior(lazyListState = state)
    val haptics = LocalHapticFeedback.current

    // The value whose row is closest to the viewport centre. Centre list index =
    // data index + HALF (the leading spacers), so subtract HALF to get the value.
    val centeredIndex by remember {
        derivedStateOf {
            val info = state.layoutInfo
            if (info.visibleItemsInfo.isEmpty()) return@derivedStateOf initial
            val center = (info.viewportStartOffset + info.viewportEndOffset) / 2f
            val closest = info.visibleItemsInfo.minByOrNull {
                abs((it.offset + it.size / 2f) - center)
            }
            ((closest?.index ?: (initial + HALF)) - HALF).coerceIn(0, values.lastIndex)
        }
    }

    LaunchedEffect(centeredIndex) {
        val value = values[centeredIndex]
        if (value != selected) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onValueChange(value)
        }
    }

    LazyColumn(
        state = state,
        flingBehavior = fling,
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .height(itemHeight * VISIBLE_ROWS)
    ) {
        items(HALF) { Spacer(Modifier.height(itemHeight)) }
        itemsIndexed(values) { index, value ->
            val isCenter = index == centeredIndex
            Box(
                modifier = Modifier
                    .height(itemHeight)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "%02d".format(value),
                    color = if (isCenter) Glass.textPrimary else Glass.textFaint.copy(alpha = 0.8f),
                    fontSize = if (isCenter) 30.sp else 20.sp,
                    fontWeight = if (isCenter) FontWeight.Medium else FontWeight.Normal
                )
            }
        }
        items(HALF) { Spacer(Modifier.height(itemHeight)) }
    }
}

/** Human-readable duration for buttons and summaries, e.g. "1h 30m", "45s". */
fun formatDuration(context: Context, totalSeconds: Int): String {
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return buildList {
        if (h > 0) add(context.getString(R.string.dur_hours_short, h))
        if (m > 0) add(context.getString(R.string.dur_minutes_short, m))
        if (s > 0) add(context.getString(R.string.dur_seconds_short, s))
    }.joinToString(" ").ifEmpty { context.getString(R.string.dur_seconds_short, 0) }
}
