package com.urbanmonk.zenmode.ui

import android.app.TimePickerDialog
import android.content.Context
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.urbanmonk.zenmode.R
import com.urbanmonk.zenmode.schedule.Repeat
import com.urbanmonk.zenmode.schedule.ScheduleReceiver
import com.urbanmonk.zenmode.schedule.ScheduleStore
import com.urbanmonk.zenmode.schedule.ScheduledSession
import com.urbanmonk.zenmode.schedule.Scheduler
import com.urbanmonk.zenmode.settings.AppLanguage
import com.urbanmonk.zenmode.settings.ZenPrefs
import com.urbanmonk.zenmode.ui.components.DurationWheelPicker
import com.urbanmonk.zenmode.ui.components.Glass
import com.urbanmonk.zenmode.ui.components.GlassCard
import com.urbanmonk.zenmode.ui.components.ZenScaffold
import java.util.Calendar
import java.util.Date

/** Plan a focus session for later, with a reminder 30 minutes before it starts. */
class ScheduleActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { ScheduleScreen(onDone = ::finish) }
    }
}

@Composable
private fun ScheduleScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { ZenPrefs(context) }
    val store = remember { ScheduleStore(context) }

    var refreshToken by remember { mutableIntStateOf(0) }

    // Default the start to the next whole hour - a sensible "later today".
    val defaultStart = remember {
        Calendar.getInstance().apply {
            add(Calendar.HOUR_OF_DAY, 1)
            set(Calendar.MINUTE, 0)
        }
    }
    var hour by remember { mutableIntStateOf(defaultStart.get(Calendar.HOUR_OF_DAY)) }
    var minute by remember { mutableIntStateOf(defaultStart.get(Calendar.MINUTE)) }

    val startSeconds = remember { prefs.lastDurationSeconds }
    var durHours by remember { mutableIntStateOf(startSeconds / 3600) }
    var durMinutes by remember { mutableIntStateOf((startSeconds % 3600) / 60) }
    var durSeconds by remember { mutableIntStateOf(startSeconds % 60) }
    val totalSeconds = durHours * 3600 + durMinutes * 60 + durSeconds

    var repeat by remember { mutableStateOf(Repeat.ONCE) }
    var lengthExpanded by remember { mutableStateOf(false) }

    val exactAlarmLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { refreshToken++ }
    val canScheduleExact = remember(refreshToken) { Scheduler.canScheduleExact(context) }

    val upcoming = remember(refreshToken) {
        store.all().sortedBy { it.nextStartMillis() }
    }

    val previewStart = remember(hour, minute, repeat) {
        ScheduledSession(0, hour, minute, totalSeconds, repeat).nextStartMillis()
    }

    ZenScaffoldWrapper(onDone) {
        // Start time.
        GlassCard(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            contentPadding = 16.dp,
            onClick = {
                TimePickerDialog(
                    context,
                    { _, h, m -> hour = h; minute = m },
                    hour,
                    minute,
                    DateFormat.is24HourFormat(context)
                ).show()
            }
        ) {
            Text(stringResource(R.string.schedule_starts_at), color = Glass.textFaint, fontSize = 11.sp)
            Text(
                formatClock(context, previewStart),
                color = Glass.textPrimary,
                fontSize = 30.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 2.dp)
            )
            Text(
                dotJoin(relativeDay(context, previewStart), stringResource(R.string.schedule_tap_to_change)),
                color = Glass.textFaint,
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 2.dp)
            )
        }

        // Length - a compact row that expands the wheel on tap.
        GlassCard(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            contentPadding = 16.dp,
            onClick = { lengthExpanded = !lengthExpanded }
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.schedule_length), color = Glass.textFaint, fontSize = 11.sp, modifier = Modifier.weight(1f))
                Text(
                    ScheduleReceiver.formatLength(context, totalSeconds.coerceAtLeast(60)),
                    color = Glass.textPrimary,
                    fontSize = 16.sp
                )
            }
            AnimatedVisibility(visible = lengthExpanded) {
                Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                    DurationWheelPicker(
                        hours = durHours,
                        minutes = durMinutes,
                        seconds = durSeconds,
                        onChange = { h, m, s -> durHours = h; durMinutes = m; durSeconds = s }
                    )
                }
            }
        }

        // Repeat.
        Text(
            stringResource(R.string.schedule_repeat),
            color = Glass.textFaint,
            fontSize = 11.sp,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Repeat.entries.forEach { option ->
                val selected = repeat == option
                val shape = RoundedCornerShape(50)
                Box(
                    modifier = Modifier.weight(1f).clip(shape)
                        .background(if (selected) Color(0xFFF4F6F8) else Color.Transparent)
                        .background(Glass.fill).border(1.dp, Glass.edge, shape)
                        .selectable(selected, role = Role.RadioButton) { repeat = option }
                        .heightIn(min = 48.dp).padding(horizontal = 6.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        stringResource(option.label),
                        color = if (selected) Color(0xFF102132) else Glass.textSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        // Reminder notice.
        GlassCard(
            modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
            corner = 12.dp,
            contentPadding = 12.dp
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Notifications, contentDescription = null, tint = Glass.success, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    stringResource(R.string.schedule_reminder_notice),
                    color = Glass.textFaint,
                    fontSize = 11.sp
                )
            }
        }

        // Exact-alarm nudge, only when the OS is withholding on-time alarms.
        if (!canScheduleExact) {
            GlassCard(
                modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
                corner = 12.dp,
                contentPadding = 12.dp,
                onClick = {
                    exactAlarmLauncher.launch(android.content.Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM))
                }
            ) {
                Text(stringResource(R.string.schedule_exact_title), color = Glass.textPrimary, fontSize = 14.sp)
                Text(
                    stringResource(R.string.schedule_exact_body),
                    color = Glass.textFaint,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
                Text(stringResource(R.string.schedule_exact_action), color = Glass.accent, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }

        // Schedule action.
        val valid = totalSeconds >= 60
        GoldAction(stringResource(if (valid) R.string.schedule_action else R.string.home_min_duration),
            enabled = valid) {
            prefs.lastDurationSeconds = totalSeconds
            val session = store.add(hour, minute, totalSeconds, repeat)
            Scheduler.arm(context, session)
            refreshToken++
        }
        Spacer(Modifier.height(24.dp))

        // Upcoming list.
        if (upcoming.isNotEmpty()) {
            Text(
                stringResource(R.string.schedule_upcoming),
                color = Glass.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
            )
            upcoming.forEach { session ->
                UpcomingRow(
                    context = context,
                    session = session,
                    onCancel = {
                        Scheduler.cancel(context, session)
                        store.remove(session.id)
                        refreshToken++
                    }
                )
            }
        }
    }
}

@Composable
private fun UpcomingRow(
    context: android.content.Context,
    session: ScheduledSession,
    onCancel: () -> Unit
) {
    val start = session.nextStartMillis()
    val reminder = start - ScheduledSession.REMINDER_LEAD_MILLIS
    GlassCard(
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
        contentPadding = 14.dp
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Schedule, contentDescription = null, tint = Glass.accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    stringResource(
                        R.string.schedule_row_title,
                        relativeDay(context, start),
                        formatClock(context, start),
                        ScheduleReceiver.formatLength(context, session.durationSeconds)
                    ),
                    color = Glass.textPrimary,
                    fontSize = 14.sp
                )
                Text(
                    stringResource(R.string.schedule_row_reminder, stringResource(session.repeat.label), formatClock(context, reminder)),
                    color = Glass.textFaint,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            IconButton(onClick = onCancel, modifier = Modifier.size(48.dp)
                .background(Glass.fill, RoundedCornerShape(50))
                .border(1.dp, Glass.edge, RoundedCornerShape(50))) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_cancel),
                    tint = Glass.textPrimary, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** ZenScaffold draws the wallpaper and title row; the schedule body slots in. */
@Composable
private fun ZenScaffoldWrapper(
    onDone: () -> Unit,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    val context = LocalContext.current
    val wallpaper = remember { ZenPrefs(context).wallpaper }
    ZenScaffold(
        title = stringResource(R.string.schedule_title),
        subtitle = stringResource(R.string.schedule_subtitle),
        wallpaper = wallpaper,
        onAction = onDone,
        content = content
    )
}

private fun formatClock(context: android.content.Context, millis: Long): String =
    DateFormat.getTimeFormat(context).format(Date(millis))

/** "Today" / "Tomorrow" / weekday for the given instant relative to now. */
private fun relativeDay(context: android.content.Context, millis: Long): String {
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = millis }
    val today = now.get(Calendar.DAY_OF_YEAR)
    val year = now.get(Calendar.YEAR)
    return when {
        then.get(Calendar.YEAR) == year && then.get(Calendar.DAY_OF_YEAR) == today -> context.getString(R.string.schedule_today)
        then.get(Calendar.YEAR) == year && then.get(Calendar.DAY_OF_YEAR) == today + 1 -> context.getString(R.string.schedule_tomorrow)
        else -> android.text.format.DateFormat.format("EEE", then).toString()
    }
}
