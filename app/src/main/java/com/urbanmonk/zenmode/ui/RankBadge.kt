package com.urbanmonk.zenmode.ui

import android.annotation.SuppressLint
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.urbanmonk.zenmode.R
import com.urbanmonk.zenmode.session.Element
import com.urbanmonk.zenmode.session.Glow
import com.urbanmonk.zenmode.session.Rank

/**
 * A rank medallion.
 *
 * Shows the illustrated art in `res/drawable-nodpi/rank_<key>.webp` (square,
 * transparent outside its own frame). Swapping art means replacing those
 * files - no code changes. A rank without art falls back to an element glyph
 * drawn in code.
 *
 * Glow rises with the ladder: plain, a soft halo, a silver halo, then a gold
 * halo with a slow pulse that grows brighter at the top ranks.
 */
@Composable
fun RankBadge(
    rank: Rank,
    size: Dp,
    modifier: Modifier = Modifier,
    locked: Boolean = false,
    animate: Boolean = true
) {
    val art = rememberRankArt(rank.key, rank.fallbackArt)
    val palette = paletteFor(rank.element)
    val glow = if (locked) Glow.NONE else rank.glow

    val transition = rememberInfiniteTransition(label = "badge")
    val pulse by transition.animateFloat(
        initialValue = 0.55f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800), RepeatMode.Reverse),
        label = "pulse"
    )
    val live = animate && !locked
    val pulseNow = if (live) pulse else 0.8f

    val name = stringResource(rank.name)
    val description = if (locked) stringResource(R.string.rank_locked_description, name) else name
    Box(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        // Halo and rim sit behind/around the face.
        Canvas(Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2f
            val haloAlpha = when (glow) {
                Glow.NONE -> 0f
                Glow.SOFT -> 0.30f
                Glow.SILVER -> 0.38f
                Glow.GOLD -> 0.50f * pulseNow
                Glow.RADIANT -> 0.65f * pulseNow
            }
            if (haloAlpha > 0f) {
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(haloColor(glow, palette).copy(alpha = haloAlpha), Color.Transparent),
                        center = center, radius = r
                    ),
                    radius = r
                )
            }
        }

        if (art != null) {
            // Illustrated art carries its own frame: show it whole, no extra rim.
            Image(
                painter = painterResource(art),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                colorFilter = if (locked) greyscale else null,
                modifier = Modifier
                    .size(size * 0.86f)
                    .alpha(if (locked) 0.4f else 1f)
            )
        } else {
            Canvas(
                Modifier
                    .size(size * 0.74f)
                    .clip(CircleShape)
                    .alpha(if (locked) 0.35f else 1f)
            ) {
                val disc = if (locked) listOf(Color(0xFF3A3F47), Color(0xFF22262C))
                else listOf(palette.light, palette.dark)
                drawCircle(Brush.linearGradient(disc, start = Offset.Zero, end = Offset(this.size.width, this.size.height)))
                drawElementGlyph(rank.element, if (locked) Color(0xFF8A919C) else palette.glyph)
            }
        }

        // Drawn badges get a rim; illustrated art already has its own frame.
        if (art == null) {
            Canvas(Modifier.fillMaxSize().padding(size * 0.11f)) {
                val r = this.size.minDimension / 2f
                val rimWidth = r * 0.09f
                drawCircle(brush = rimBrush(glow, palette, locked), radius = r - rimWidth / 2f, style = Stroke(rimWidth))
            }
        }
    }
}

private data class ElementPalette(val light: Color, val dark: Color, val glyph: Color, val halo: Color)

private fun paletteFor(element: Element) = when (element) {
    Element.FIRE -> ElementPalette(Color(0xFFE8743B), Color(0xFF7A2410), Color(0xFFFFE3A3), Color(0xFFFF9A4D))
    Element.EARTH -> ElementPalette(Color(0xFF8DA05A), Color(0xFF3B4A22), Color(0xFFF1E6C8), Color(0xFFB8C977))
    Element.WATER -> ElementPalette(Color(0xFF3E9BD6), Color(0xFF123E6E), Color(0xFFDDF3FF), Color(0xFF6CC4F5))
    Element.AIR -> ElementPalette(Color(0xFFB9D3E8), Color(0xFF4F6E8C), Color(0xFFFFFFFF), Color(0xFFD8ECFA))
    Element.SPIRIT -> ElementPalette(Color(0xFF9B7BE0), Color(0xFF2E1F5C), Color(0xFFFFF2C7), Color(0xFFFFD86B))
}

private val Gold = listOf(Color(0xFFFFF3B0), Color(0xFFE0A93A), Color(0xFF9C6A12), Color(0xFFFFE07A))
private val Silver = listOf(Color(0xFFFFFFFF), Color(0xFFB8C0CC), Color(0xFF6E7784), Color(0xFFE4E9F0))

private fun haloColor(glow: Glow, p: ElementPalette) = when (glow) {
    Glow.GOLD, Glow.RADIANT -> Color(0xFFFFD36B)
    Glow.SILVER -> Color(0xFFDCE6F2)
    else -> p.halo
}

private fun DrawScope.rimBrush(glow: Glow, p: ElementPalette, locked: Boolean): Brush = when {
    locked -> Brush.linearGradient(listOf(Color(0xFF555B64), Color(0xFF30343A)))
    glow == Glow.GOLD || glow == Glow.RADIANT -> Brush.sweepGradient(Gold + Gold.first(), center)
    glow == Glow.SILVER -> Brush.sweepGradient(Silver + Silver.first(), center)
    else -> Brush.linearGradient(listOf(p.light, p.dark))
}

private fun DrawScope.drawElementGlyph(element: Element, color: Color) {
    val w = size.width
    val h = size.height
    when (element) {
        Element.FIRE -> {
            val outer = Path().apply {
                moveTo(w * 0.50f, h * 0.18f)
                cubicTo(w * 0.62f, h * 0.36f, w * 0.76f, h * 0.48f, w * 0.72f, h * 0.64f)
                cubicTo(w * 0.69f, h * 0.78f, w * 0.58f, h * 0.84f, w * 0.50f, h * 0.84f)
                cubicTo(w * 0.42f, h * 0.84f, w * 0.31f, h * 0.78f, w * 0.28f, h * 0.64f)
                cubicTo(w * 0.25f, h * 0.50f, w * 0.36f, h * 0.42f, w * 0.40f, h * 0.30f)
                cubicTo(w * 0.44f, h * 0.40f, w * 0.47f, h * 0.44f, w * 0.50f, h * 0.18f)
                close()
            }
            drawPath(outer, color)
            val inner = Path().apply {
                moveTo(w * 0.50f, h * 0.50f)
                cubicTo(w * 0.58f, h * 0.60f, w * 0.60f, h * 0.70f, w * 0.56f, h * 0.76f)
                cubicTo(w * 0.53f, h * 0.80f, w * 0.47f, h * 0.80f, w * 0.44f, h * 0.76f)
                cubicTo(w * 0.40f, h * 0.70f, w * 0.43f, h * 0.60f, w * 0.50f, h * 0.50f)
                close()
            }
            drawPath(inner, Color(0xFFE8743B).copy(alpha = 0.85f))
        }
        Element.EARTH -> {
            val back = Path().apply {
                moveTo(w * 0.52f, h * 0.70f); lineTo(w * 0.68f, h * 0.36f); lineTo(w * 0.86f, h * 0.70f); close()
            }
            drawPath(back, color.copy(alpha = 0.6f))
            val front = Path().apply {
                moveTo(w * 0.16f, h * 0.72f); lineTo(w * 0.42f, h * 0.24f); lineTo(w * 0.68f, h * 0.72f); close()
            }
            drawPath(front, color)
            val snow = Path().apply {
                moveTo(w * 0.42f, h * 0.24f); lineTo(w * 0.50f, h * 0.39f); lineTo(w * 0.45f, h * 0.37f)
                lineTo(w * 0.42f, h * 0.41f); lineTo(w * 0.38f, h * 0.37f); lineTo(w * 0.34f, h * 0.39f); close()
            }
            drawPath(snow, Color.White)
        }
        Element.WATER -> {
            val stroke = Stroke(width = w * 0.065f, cap = StrokeCap.Round)
            listOf(0.38f, 0.52f, 0.66f).forEachIndexed { i, y ->
                val p = Path().apply {
                    val inset = if (i == 1) 0.18f else 0.24f
                    moveTo(w * inset, h * y)
                    val seg = (1f - inset * 2f) / 4f
                    for (k in 0 until 4) {
                        val x0 = inset + seg * k
                        quadraticTo(w * (x0 + seg / 2f), h * (y + if (k % 2 == 0) -0.06f else 0.06f), w * (x0 + seg), h * y)
                    }
                }
                drawPath(p, color.copy(alpha = if (i == 1) 1f else 0.75f), style = stroke)
            }
        }
        Element.AIR -> {
            val stroke = Stroke(width = w * 0.06f, cap = StrokeCap.Round)
            // Three nested arcs spiralling inwards: a gust curling on itself.
            listOf(0.30f to 0f, 0.21f to 110f, 0.12f to 220f).forEach { (radius, start) ->
                drawArc(
                    color = color,
                    startAngle = start, sweepAngle = 250f, useCenter = false,
                    topLeft = Offset(w * (0.5f - radius), h * (0.5f - radius)),
                    size = Size(w * radius * 2f, h * radius * 2f),
                    style = stroke
                )
            }
        }
        Element.SPIRIT -> {
            // A lotus: five petals fanned from a common base.
            val base = Offset(w * 0.5f, h * 0.70f)
            listOf(-64f, -32f, 0f, 32f, 64f).forEach { angle ->
                rotate(angle, pivot = base) {
                    val petal = Path().apply {
                        moveTo(base.x, base.y)
                        cubicTo(base.x - w * 0.13f, base.y - h * 0.18f, base.x - w * 0.06f, base.y - h * 0.40f, base.x, base.y - h * 0.46f)
                        cubicTo(base.x + w * 0.06f, base.y - h * 0.40f, base.x + w * 0.13f, base.y - h * 0.18f, base.x, base.y)
                        close()
                    }
                    drawPath(petal, color.copy(alpha = if (angle == 0f) 1f else 0.78f))
                }
            }
        }
    }
}

private val greyscale = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

/** Drop-in illustrated art, if the app ships a `rank_<key>` drawable. */
@SuppressLint("DiscouragedApi")
@Composable
internal fun rememberRankArt(key: String, fallback: String?): Int? {
    val context = LocalContext.current
    return remember(key, fallback) {
        fun find(name: String) =
            context.resources.getIdentifier("rank_$name", "drawable", context.packageName).takeIf { it != 0 }
        find(key) ?: fallback?.let(::find)
    }
}
