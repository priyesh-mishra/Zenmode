package com.urbanmonk.zenmode.ui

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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.urbanmonk.zenmode.session.SessionHistory
import com.urbanmonk.zenmode.ui.components.Glass
import com.urbanmonk.zenmode.ui.components.GlassCard
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** "0m", "45m", "1h 20m", "12h". Minutes are floored; seconds never shown. */
fun formatFocus(millis: Long): String {
    val totalMinutes = millis / 60_000
    val h = totalMinutes / 60
    val m = totalMinutes % 60
    return when {
        h == 0L -> "${m}m"
        m == 0L -> "${h}h"
        else -> "${h}h ${m}m"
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
    GlassCard(modifier = modifier.fillMaxWidth(), contentPadding = 16.dp) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Stat("Today", formatFocus(stats.todayMillis), Modifier.weight(1f))
            Stat(
                "Streak",
                if (stats.streakDays == 1) "1 day" else "${stats.streakDays} days",
                Modifier.weight(1f),
                valueColor = if (stats.streakDays > 0) Glass.accent else Glass.textPrimary
            )
            Stat("All time", formatFocus(stats.totalMillis), Modifier.weight(1f))
        }

        Spacer(Modifier.height(14.dp))
        WeekBars(stats.week)

        Spacer(Modifier.height(10.dp))
        Text(
            text = when {
                stats.completed == 0 && stats.endedEarly == 0 ->
                    "Finish a session to start your streak."
                stats.endedEarly == 0 ->
                    "${stats.completed} sessions completed."
                else ->
                    "${stats.completed} completed · ${stats.endedEarly} ended early"
            },
            color = Glass.textFaint,
            fontSize = 11.sp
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
    Column(modifier = modifier) {
        Text(label, color = Glass.textFaint, fontSize = 11.sp)
        Text(value, color = valueColor, fontSize = 17.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun WeekBars(week: List<Pair<LocalDate, Long>>) {
    val max = week.maxOfOrNull { it.second }?.takeIf { it > 0 } ?: 1L
    val today = LocalDate.now()
    val barArea = 44.dp

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
    ) {
        week.forEach { (day, millis) ->
            val dayName = day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = "$dayName: ${formatFocus(millis)}" }
            ) {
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
                    dayName.take(1),
                    color = if (day == today) Glass.textPrimary else Glass.textFaint,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}
