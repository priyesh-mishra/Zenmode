package com.urbanmonk.zenmode.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.material3.Text
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Clock-face duration picker. Drag around the ring to set the session length.
 *
 * One full revolution spans [maxMinutes], so position on the dial maps directly
 * to duration without any hidden multi-turn state. Values snap to [step] and
 * fire a haptic tick on each change, which is what makes a dial feel like a
 * physical control rather than a slider bent into a circle.
 */
@Composable
fun DurationDial(
    minutes: Int,
    onMinutesChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    minMinutes: Int = 5,
    maxMinutes: Int = 180,
    step: Int = 5
) {
    val haptics = LocalHapticFeedback.current
    val currentMinutes by rememberUpdatedState(minutes)
    val onChange by rememberUpdatedState(onMinutesChange)

    fun resolve(position: Offset, canvasSize: Size): Int? {
        val center = Offset(canvasSize.width / 2f, canvasSize.height / 2f)
        val degrees = Math
            .toDegrees(atan2(position.y - center.y, position.x - center.x).toDouble())
            .toFloat()
            .let { it + 90f }
            .let { if (it < 0f) it + 360f else it }

        val fraction = degrees / 360f
        val existing = currentMinutes.toFloat() / maxMinutes

        // Reject jumps across the 12 o'clock seam. Without this, dragging just
        // past the top snaps a 3-hour session down to the minimum.
        if (kotlin.math.abs(fraction - existing) > 0.5f) return null

        val snapped = ((fraction * maxMinutes) / step).roundToInt() * step
        return snapped.coerceIn(minMinutes, maxMinutes)
    }

    Box(modifier = modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(maxMinutes, step, minMinutes) {
                    detectDragGestures(
                        onDragStart = { position ->
                            resolve(position, size.toSize())?.let {
                                if (it != currentMinutes) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onChange(it)
                                }
                            }
                        },
                        onDrag = { change, _ ->
                            resolve(change.position, size.toSize())?.let {
                                if (it != currentMinutes) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onChange(it)
                                }
                            }
                            change.consume()
                        }
                    )
                }
                .pointerInput(maxMinutes, step, minMinutes) {
                    detectTapGestures { position ->
                        resolve(position, size.toSize())?.let {
                            if (it != currentMinutes) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onChange(it)
                            }
                        }
                    }
                }
        ) {
            val stroke = size.minDimension * 0.055f
            val radius = size.minDimension / 2f - stroke
            val center = Offset(size.width / 2f, size.height / 2f)
            val sweep = (minutes.toFloat() / maxMinutes) * 360f

            // Hour ticks around the face.
            val tickCount = 12
            repeat(tickCount) { index ->
                val angle = Math.toRadians((index * 360f / tickCount - 90f).toDouble())
                val isMajor = index % 3 == 0
                val inner = radius - stroke * (if (isMajor) 1.15f else 0.75f)
                val outer = radius - stroke * 0.25f
                drawLine(
                    color = Color.White.copy(alpha = if (isMajor) 0.34f else 0.16f),
                    start = Offset(
                        center.x + cos(angle).toFloat() * inner,
                        center.y + sin(angle).toFloat() * inner
                    ),
                    end = Offset(
                        center.x + cos(angle).toFloat() * outer,
                        center.y + sin(angle).toFloat() * outer
                    ),
                    strokeWidth = if (isMajor) stroke * 0.16f else stroke * 0.10f,
                    cap = StrokeCap.Round
                )
            }

            drawArc(
                color = Color.White.copy(alpha = 0.18f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = Size(radius * 2, radius * 2),
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )

            drawArc(
                brush = Brush.sweepGradient(
                    listOf(
                        Glass.accent.copy(alpha = 0.55f),
                        Glass.accent,
                        Color(0xFFB8E0EF),
                        Glass.accent.copy(alpha = 0.55f)
                    ),
                    center = center
                ),
                startAngle = -90f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = Size(radius * 2, radius * 2),
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )

            val handleAngle = Math.toRadians((sweep - 90f).toDouble())
            val handle = Offset(
                center.x + cos(handleAngle).toFloat() * radius,
                center.y + sin(handleAngle).toFloat() * radius
            )
            drawCircle(color = Color.White.copy(alpha = 0.14f), radius = stroke * 1.35f, center = handle)
            drawCircle(color = Color(0xFFF4FAFC), radius = stroke * 0.62f, center = handle)
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = formatDialDuration(minutes),
                color = Glass.textPrimary,
                fontSize = 44.sp,
                fontWeight = FontWeight.Light
            )
            Text(
                text = "drag to adjust",
                color = Glass.textFaint,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}

fun formatDialDuration(minutes: Int): String = when {
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 -> "${minutes / 60} hr"
    else -> "${minutes / 60}h ${minutes % 60}m"
}
