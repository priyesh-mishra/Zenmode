package com.urbanmonk.zenmode.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Frosted-glass surfaces.
 *
 * Compose has no backdrop blur - `Modifier.blur` blurs the composable itself,
 * not what sits behind it - so the effect is built the way it actually reads:
 * a translucent fill that lets the wallpaper through, a brighter top edge to
 * catch imaginary light, and a soft border. Over the animated backgrounds this
 * is convincing, and it costs a fraction of a real blur pass on a surface that
 * has to stay cheap for the whole session.
 */
object Glass {
    val fill = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = 0.11f), Color.White.copy(alpha = 0.045f))
    )

    val fillStrong = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = 0.18f), Color.White.copy(alpha = 0.08f))
    )

    val edge = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.06f))
    )

    val edgeStrong = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = 0.45f), Color.White.copy(alpha = 0.10f))
    )

    // Tuned to stay readable over photographic backgrounds. The earlier, dimmer
    // greys looked right on flat gradients and vanished into sunlit foliage.
    val textPrimary = Color(0xFFF7F9FC)
    val textSecondary = Color(0xFFD2D8E2)
    val textFaint = Color(0xFFA6AEBC)
    val accent = Color(0xFF9BD8EE)
    // A satisfied prerequisite reads as calm green, distinct from the cyan accent
    // that still asks for a tap.
    val success = Color(0xFF5DCAA5)
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    corner: Dp = 24.dp,
    selected: Boolean = false,
    contentPadding: Dp = 18.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(corner)
    Column(
        modifier = modifier
            .clip(shape)
            .background(if (selected) Glass.fillStrong else Glass.fill)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                brush = if (selected) Glass.edgeStrong else Glass.edge,
                shape = shape
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(contentPadding),
        content = content
    )
}

/** Glass without the column semantics, for arbitrary content such as previews. */
@Composable
fun GlassBox(
    modifier: Modifier = Modifier,
    corner: Dp = 20.dp,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(corner)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (selected) Glass.fillStrong else Glass.fill)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                brush = if (selected) Glass.edgeStrong else Glass.edge,
                shape = shape
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        content()
    }
}
