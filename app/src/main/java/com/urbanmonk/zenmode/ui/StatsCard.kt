package com.urbanmonk.zenmode.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.urbanmonk.zenmode.R
import com.urbanmonk.zenmode.session.SessionHistory
import com.urbanmonk.zenmode.ui.components.Glass
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** "0m", "45m", "1h 20m", "12h". Minutes are floored; seconds never shown. */
fun formatFocus(context: Context, millis: Long): String {
    val totalMinutes = millis / 60_000
    val h = (totalMinutes / 60).toInt()
    val m = (totalMinutes % 60).toInt()
    val hours = context.getString(R.string.dur_hours_short, h)
    val minutes = context.getString(R.string.dur_minutes_short, m)
    return when {
        h == 0 -> minutes
        m == 0 -> hours
        else -> "$hours $minutes"
    }
}

/** A snapshot, read once per visit to the home screen. */
data class FocusStats(
    val todayMillis: Long,
    val streakDays: Int,
    val totalMillis: Long,
    val completed: Int,
    val endedEarly: Int,
    val week: List<Pair<LocalDate, Long>>
) {
    companion object {
        fun load(history: SessionHistory) = FocusStats(
            todayMillis = history.todayMillis,
            streakDays = history.streakDays,
            totalMillis = history.totalFocusedMillis,
            completed = history.completedCount,
            endedEarly = history.endedEarlyCount,
            week = history.lastDays(7)
        )
    }
}

@Composable
fun StatsCard(stats: FocusStats, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Stat(stringResource(R.string.stats_today), formatFocus(context, stats.todayMillis), Modifier.weight(1f))
            Stat(
                stringResource(R.string.stats_streak),
                pluralStringResource(R.plurals.days, stats.streakDays, stats.streakDays),
                Modifier.weight(1f),
                valueColor = if (stats.streakDays > 0) Glass.accent else Glass.textPrimary
            )
            Stat(stringResource(R.string.stats_all_time), formatFocus(context, stats.totalMillis), Modifier.weight(1f))
        }

        Spacer(Modifier.height(10.dp))
        Text(stringResource(R.string.weekly_focus), color = Glass.textSecondary,
            fontSize = 12.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        WeekBars(stats.week)

        Spacer(Modifier.height(6.dp))
        Text(
            text = when {
                stats.completed == 0 && stats.endedEarly == 0 ->
                    stringResource(R.string.stats_empty)
                stats.endedEarly == 0 ->
                    pluralStringResource(R.plurals.stats_completed, stats.completed, stats.completed)
                else ->
                    stringResource(R.string.stats_completed_and_early, stats.completed, stats.endedEarly)
            },
            color = Glass.textFaint,
            textAlign = TextAlign.Center,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun Stat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = Glass.textPrimary
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = Glass.textFaint, fontSize = 12.sp, textAlign = TextAlign.Center)
        Text(value, color = valueColor, fontSize = 17.sp, fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center)
    }
}

@Composable
private fun WeekBars(week: List<Pair<LocalDate, Long>>) {
    val max = week.maxOfOrNull { it.second }?.takeIf { it > 0 } ?: 1L
    val today = LocalDate.now()
    val barArea = 42.dp

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
    ) {
        week.forEach { (day, millis) ->
            val dayName = day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
            // NARROW, not the first letter of SHORT: in Arabic every short name
            // starts with the same letter, and in Chinese with the same character.
            val initial = day.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault())
            val description = stringResource(R.string.stats_day_description, dayName, formatFocus(LocalContext.current, millis))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = description }
            ) {
                Text((millis / 60_000L).toString(), color = Glass.textSecondary, fontSize = 12.sp)
                Box(
                    modifier = Modifier.height(barArea).width(14.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    // A sliver even for empty days, so the week reads as a row of
                    // seven slots rather than a gap.
                    val fraction = (millis.toFloat() / max).coerceIn(0.06f, 1f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(fraction)
                            .background(
                                color = if (millis > 0) Glass.accent.copy(alpha = if (day == today) 1f else 0.7f)
                                else Color.White.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(4.dp)
                            )
                    )
                }
                Text(
                    initial,
                    color = if (day == today) Glass.textPrimary else Glass.textFaint,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}
