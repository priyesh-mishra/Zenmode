package com.urbanmonk.zenmode.ui.wallpaper

import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import com.urbanmonk.zenmode.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * Backgrounds for the Zen screen.
 *
 * "Live" ones animate. They are drawn in Compose rather than installed as an
 * Android live wallpaper (WallpaperService): the goal is a moving backdrop
 * inside a session, not to replace the user's home screen wallpaper - which
 * would outlive the session and change the device far beyond what was asked.
 *
 * Motion is kept slow and low-contrast throughout. This surface is looked at
 * for long stretches by someone trying not to be stimulated, and it also spends
 * much of a session switched off behind the keyguard.
 */
enum class ZenWallpaper(
    val id: String,
    @param:StringRes val label: Int,
    val isLive: Boolean,
    internal val palette: List<Color>,
    /** Bundled photograph, if this is a photo background rather than a drawn one. */
    @DrawableRes internal val photoRes: Int? = null,
    /** Bundled looping clip; [photoRes] is then its first frame, shown as a still. */
    @RawRes internal val videoRes: Int? = null
) {
    FOREST_STREAM(
        "forest_stream",
        R.string.wallpaper_forest_stream,
        true,
        listOf(Color(0xFF05100A), Color(0xFF16301C)),
        R.drawable.wallpaper_forest_stream_poster,
        R.raw.wallpaper_forest_stream
    ),
    MOUNTAIN_RIVER(
        "mountain_river",
        R.string.wallpaper_mountain_river,
        true,
        listOf(Color(0xFF08131C), Color(0xFF1B3348)),
        R.drawable.wallpaper_mountain_river_poster,
        R.raw.wallpaper_mountain_river
    ),
    APPLE_ORCHARD(
        "apple_orchard",
        R.string.wallpaper_orchard,
        true,
        listOf(Color(0xFF0B0F08), Color(0xFF243318)),
        R.drawable.wallpaper_apple_orchard
    ),
    BLACK_HOLE(
        "black_hole",
        R.string.wallpaper_black_hole,
        true,
        listOf(Color(0xFF020106), Color(0xFF120A22)),
        R.drawable.wallpaper_blackhole_poster,
        R.raw.wallpaper_blackhole
    ),
    SINGULARITY(
        "singularity",
        R.string.wallpaper_singularity,
        true,
        listOf(Color(0xFF020106), Color(0xFF1A0E08)),
        R.drawable.wallpaper_singularity_poster,
        R.raw.wallpaper_singularity
    ),

    /** The user's own gallery image. Falls back to a gradient until one is set. */
    USER_PHOTO("user_photo", R.string.wallpaper_user_photo, true, listOf(Color(0xFF0A0A0C), Color(0xFF1C1C22))),

    MIDNIGHT("midnight", R.string.wallpaper_midnight, false, listOf(Color(0xFF05070D), Color(0xFF101A2E))),
    SLATE("slate", R.string.wallpaper_slate, false, listOf(Color(0xFF0B0B0D), Color(0xFF23262B))),
    MOSS("moss", R.string.wallpaper_moss, false, listOf(Color(0xFF060B08), Color(0xFF14261C))),
    EMBER("ember", R.string.wallpaper_ember, false, listOf(Color(0xFF0C0604), Color(0xFF2B1710))),

    BREATH("breath", R.string.wallpaper_breath, true, listOf(Color(0xFF04060A), Color(0xFF1B3A52))),
    AURORA("aurora", R.string.wallpaper_aurora, true, listOf(Color(0xFF03060A), Color(0xFF0E2A3A))),
    DRIFT("drift", R.string.wallpaper_drift, true, listOf(Color(0xFF060507), Color(0xFF1D1A24))),
    TIDE("tide", R.string.wallpaper_tide, true, listOf(Color(0xFF03080C), Color(0xFF0C2C33))),
    STARFIELD("starfield", R.string.wallpaper_starfield, true, listOf(Color(0xFF010205), Color(0xFF0A0F1E)));

    companion object {
        val DEFAULT = FOREST_STREAM

        fun fromId(id: String?): ZenWallpaper =
            entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

/**
 * Draws [wallpaper] to fill the available space.
 *
 * Set [animated] false for previews and thumbnails - a settings grid of nine
 * independently animating canvases is a lot of recomposition for content the
 * user is scrolling past.
 */
@Composable
fun ZenBackground(
    wallpaper: ZenWallpaper,
    modifier: Modifier = Modifier,
    animated: Boolean = true,
    /** Passed through to photo backgrounds; ignored by the drawn ones. */
    scrim: Float = 1f
) {
    // Video and photo backgrounds bypass the drawn wallpapers entirely.
    if (wallpaper.videoRes != null && wallpaper.photoRes != null) {
        VideoBackground(wallpaper.videoRes, wallpaper.photoRes, modifier, animated, scrim)
        return
    }
    wallpaper.photoRes?.let { res ->
        PhotoBackground(ImageBitmap.imageResource(res), modifier, animated, scrim)
        return
    }
    if (wallpaper == ZenWallpaper.USER_PHOTO) {
        val context = LocalContext.current
        // Keyed on the file timestamp so picking a new image replaces the
        // decoded bitmap without any explicit invalidation.
        val stamp = PhotoStore.stamp(context)
        val userPhoto = remember(stamp) { PhotoStore.load(context)?.asImageBitmap() }
        if (userPhoto != null) {
            PhotoBackground(userPhoto, modifier, animated, scrim)
            return
        }
        // No photo chosen yet - fall through to the placeholder gradient.
    }

    val base = Brush.verticalGradient(wallpaper.palette)

    if (!wallpaper.isLive || !animated) {
        Canvas(modifier.fillMaxSize().background(base)) {
            if (wallpaper.isLive) drawStaticHint(wallpaper)
        }
        return
    }

    val transition = rememberInfiniteTransition(label = wallpaper.id)
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(wallpaper.cycleMillis, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )

    // Stable per-instance layout for the scatter-based wallpapers.
    val seedPoints = remember(wallpaper) {
        val random = Random(wallpaper.ordinal * 7919L)
        List(wallpaper.pointCount) {
            SeedPoint(
                x = random.nextFloat(),
                y = random.nextFloat(),
                scale = 0.35f + random.nextFloat(),
                offset = random.nextFloat()
            )
        }
    }

    Canvas(modifier.fillMaxSize().background(base)) {
        when (wallpaper) {
            ZenWallpaper.BREATH -> drawBreath(phase)
            ZenWallpaper.AURORA -> drawAurora(phase)
            ZenWallpaper.DRIFT -> drawDrift(phase, seedPoints)
            ZenWallpaper.TIDE -> drawTide(phase)
            ZenWallpaper.STARFIELD -> drawStarfield(phase, seedPoints)
            else -> Unit
        }
    }
}

internal data class SeedPoint(
    val x: Float,
    val y: Float,
    val scale: Float,
    val offset: Float
)

private val ZenWallpaper.cycleMillis: Int
    get() = when (this) {
        // 10s: a 4s inhale / 6s exhale ratio, the usual calming asymmetry.
        ZenWallpaper.BREATH -> 10_000
        ZenWallpaper.AURORA -> 42_000
        ZenWallpaper.DRIFT -> 60_000
        ZenWallpaper.TIDE -> 22_000
        ZenWallpaper.STARFIELD -> 30_000
        else -> 30_000
    }

private val ZenWallpaper.pointCount: Int
    get() = when (this) {
        ZenWallpaper.DRIFT -> 28
        ZenWallpaper.STARFIELD -> 70
        else -> 0
    }

/** Non-animating stand-in so live wallpapers still read correctly as thumbnails. */
private fun DrawScope.drawStaticHint(wallpaper: ZenWallpaper) {
    val tint = wallpaper.palette.last().copy(alpha = 0.55f)
    drawCircle(
        brush = Brush.radialGradient(
            listOf(tint, Color.Transparent),
            center = Offset(size.width * 0.5f, size.height * 0.45f),
            radius = size.minDimension * 0.5f
        ),
        radius = size.minDimension * 0.5f,
        center = Offset(size.width * 0.5f, size.height * 0.45f)
    )
}

private fun DrawScope.drawBreath(phase: Float) {
    // Asymmetric envelope: expand over 40% of the cycle, contract over 60%.
    val amount = if (phase < 0.4f) phase / 0.4f else 1f - (phase - 0.4f) / 0.6f
    val eased = amount * amount * (3f - 2f * amount)
    val radius = size.minDimension * (0.22f + 0.20f * eased)
    val center = Offset(size.width / 2f, size.height * 0.44f)

    drawCircle(
        brush = Brush.radialGradient(
            listOf(
                Color(0xFF5FA8C7).copy(alpha = 0.20f + 0.16f * eased),
                Color.Transparent
            ),
            center = center,
            radius = radius
        ),
        radius = radius,
        center = center
    )
}

private fun DrawScope.drawAurora(phase: Float) {
    val colors = listOf(
        Color(0xFF2E7F8E),
        Color(0xFF3D6E9C),
        Color(0xFF4C8F7A)
    )
    colors.forEachIndexed { index, color ->
        val drift = sin((phase + index * 0.33f) * 2f * PI).toFloat()
        val centerY = size.height * (0.30f + 0.16f * index) + drift * size.height * 0.07f
        val band = size.height * (0.16f + 0.05f * index)

        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, color.copy(alpha = 0.17f), Color.Transparent),
                startY = centerY - band,
                endY = centerY + band
            ),
            topLeft = Offset(0f, centerY - band),
            size = Size(size.width, band * 2f)
        )
    }
}

private fun DrawScope.drawDrift(phase: Float, points: List<SeedPoint>) {
    points.forEach { point ->
        // Wrap upward; horizontal sway is independent so paths do not look ruled.
        val y = ((point.y - phase * point.scale) % 1f + 1f) % 1f
        val sway = sin((phase + point.offset) * 2f * PI * 2f).toFloat() * 0.02f
        val center = Offset((point.x + sway) * size.width, y * size.height)
        val radius = size.minDimension * 0.012f * point.scale

        drawCircle(
            color = Color(0xFFBFC8DA).copy(alpha = 0.06f + 0.07f * point.scale),
            radius = radius,
            center = center
        )
    }
}

private fun DrawScope.drawTide(phase: Float) {
    val shift = sin(phase * 2f * PI).toFloat()
    val mid = size.height * (0.55f + shift * 0.09f)

    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                Color(0xFF17555F).copy(alpha = 0.14f),
                Color(0xFF17555F).copy(alpha = 0.30f)
            ),
            startY = mid - size.height * 0.4f,
            endY = size.height
        )
    )
}

private fun DrawScope.drawStarfield(phase: Float, points: List<SeedPoint>) {
    points.forEach { point ->
        val twinkle = abs(sin((phase + point.offset) * 2f * PI)).toFloat()
        val alpha = 0.10f + 0.42f * twinkle * point.scale
        drawCircle(
            color = Color(0xFFDCE6F5).copy(alpha = alpha.coerceIn(0f, 0.7f)),
            radius = size.minDimension * 0.0035f * (0.6f + point.scale),
            center = Offset(point.x * size.width, point.y * size.height)
        )
    }
}
