package com.urbanmonk.zenmode.ui.wallpaper

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale

/**
 * A photograph as a Zen background, with a slow drift and a legibility scrim.
 *
 * The drift is a Ken Burns pan and zoom over 50 seconds, reversing rather than
 * looping so there is never a jump cut. It is deliberately slight - the point is
 * that the screen feels alive when glanced at, not that anything is happening.
 *
 * The scrim is not decoration. The countdown is near-white and sits over
 * whatever the photo happens to contain; on this forest stream that is the
 * brightest part of the frame. Without darkening, the timer becomes unreadable
 * on exactly the images people are most likely to choose.
 */
@Composable
fun PhotoBackground(
    image: ImageBitmap,
    modifier: Modifier = Modifier,
    animated: Boolean = true,
    /**
     * Multiplier on the darkening. The lock screen shows one large numeral and
     * looks best with the photo close to full strength; the home and settings
     * screens carry small secondary labels that disappear into bright foliage
     * without noticeably more shade.
     */
    scrim: Float = 1f
) {
    val transition = rememberInfiniteTransition(label = "photo")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(50_000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "drift"
    )

    // Freeze mid-drift for thumbnails so previews are representative.
    val t = if (animated) phase else 0.5f

    Box(modifier.fillMaxSize()) {
        Image(
            bitmap = image,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // Start above 1.0 so the pan never exposes an empty edge.
                    val scale = 1.08f + 0.10f * t
                    scaleX = scale
                    scaleY = scale
                    translationX = size.width * (t - 0.5f) * 0.05f
                    translationY = size.height * (t - 0.5f) * 0.07f
                }
        )

        PhotoScrim(scrim)
    }
}

/** Darkening over a photo or video background so the white countdown stays readable. */
@Composable
internal fun PhotoScrim(scrim: Float) {
    Canvas(Modifier.fillMaxSize()) {
        fun shade(alpha: Float) = Color.Black.copy(alpha = (alpha * scrim).coerceIn(0f, 1f))

        // Overall knock-down, weighted to the edges.
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(shade(0.52f), shade(0.30f), shade(0.36f), shade(0.62f))
            )
        )
        // Extra shade behind the countdown, which sits at ~44% height.
        val focus = Offset(size.width * 0.5f, size.height * 0.44f)
        val radius = size.minDimension * 0.85f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(shade(0.34f), Color.Transparent),
                center = focus,
                radius = radius
            ),
            radius = radius,
            center = focus
        )
    }
}
