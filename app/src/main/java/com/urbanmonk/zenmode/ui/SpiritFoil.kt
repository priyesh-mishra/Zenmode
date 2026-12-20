package com.urbanmonk.zenmode.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.widget.Toast
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.urbanmonk.zenmode.R
import com.urbanmonk.zenmode.session.Rank
import com.urbanmonk.zenmode.session.Ranks
import com.urbanmonk.zenmode.session.SessionHistory
import com.urbanmonk.zenmode.ui.components.Glass
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

@Composable
internal fun RankCardDialog(rank: Rank, close: () -> Unit) {
    val context = LocalContext.current
    val art = rememberRankArt(rank.key, rank.fallbackArt) ?: R.drawable.rank_novice_monk
    val history = remember { SessionHistory(context) }
    val minutes = remember { history.totalFocusedMillis / 60_000 }
    val streak = remember { history.streakDays }
    val level = Ranks.ladder.indexOf(rank) + 1
    val name = stringResource(rank.name)
    val shareLabel = stringResource(R.string.share_rank_card)
    val scope = rememberCoroutineScope()
    var sharing by remember { mutableStateOf(false) }
    val card by produceState<Bitmap?>(null, rank, name) {
        value = withContext(Dispatchers.Default) {
            renderFoil(context, art, level, name, minutes, streak)
        }
    }
    Dialog(onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // Same backdrop as Bodhi's island: the app shows through, blurred and darkened to 80%.
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.apply {
                setDimAmount(0f)
                addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                attributes = attributes.apply { blurBehindRadius = 8 }
            }
        }
        Column(
            Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.8f))
                .safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
        ) {
            Column(Modifier.widthIn(max = 380.dp).fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.view_rank_card), Modifier.weight(1f), color = Glass.accent, fontSize = 21.sp)
                    CloseAction(close)
                }
                Spacer(Modifier.height(12.dp))
                val bitmap = card
                if (bitmap == null) {
                    CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally), color = Glass.accent)
                } else {
                    TiltCard {
                        Image(bitmap.asImageBitmap(),
                            listOf(name, formatFocus(context, minutes * 60_000), streakLabel(streak), caption(level, minutes))
                                .joinToString(", "),
                            modifier = Modifier.fillMaxWidth().aspectRatio(1080f / 1710f))
                    }
                    Spacer(Modifier.height(16.dp))
                    GoldAction(shareLabel, enabled = !sharing) {
                        sharing = true
                        scope.launch {
                            try {
                                val send = withContext(Dispatchers.IO) { shareImage(context, bitmap) }
                                context.startActivity(Intent.createChooser(send, shareLabel))
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Toast.makeText(context, R.string.rank_share_error, Toast.LENGTH_SHORT).show()
                            } finally {
                                sharing = false
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val MAX_TILT = 12f

/** Touch and drag the card: it leans in 3D under the finger, catches the light, and springs back on release. */
@Composable
private fun TiltCard(content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val tiltX = remember { Animatable(0f) }
    val tiltY = remember { Animatable(0f) }
    val lift = remember { Animatable(1f) }
    var glare by remember { mutableStateOf(Offset(.5f, .5f)) }
    val settle = spring<Float>(dampingRatio = 0.4f, stiffness = Spring.StiffnessLow)
    Box(
        Modifier
            .pointerInput(Unit) {
                fun aim(at: Offset) {
                    val x = (at.x / size.width).coerceIn(0f, 1f)
                    val y = (at.y / size.height).coerceIn(0f, 1f)
                    glare = Offset(x, y)
                    scope.launch { tiltY.snapTo((x - .5f) * 2f * MAX_TILT) }
                    scope.launch { tiltX.snapTo((.5f - y) * 2f * MAX_TILT) }
                }
                fun release() {
                    scope.launch { tiltX.animateTo(0f, settle) }
                    scope.launch { tiltY.animateTo(0f, settle) }
                    scope.launch { lift.animateTo(1f, settle) }
                }
                detectDragGestures(
                    onDragStart = { scope.launch { lift.animateTo(1.02f, spring()) }; aim(it) },
                    onDragEnd = ::release,
                    onDragCancel = ::release,
                ) { change, _ -> change.consume(); aim(change.position) }
            }
            .graphicsLayer {
                rotationX = tiltX.value
                rotationY = tiltY.value
                scaleX = lift.value
                scaleY = lift.value
                cameraDistance = 16f * density
            }
            .drawWithContent {
                drawContent()
                val strength = (kotlin.math.abs(tiltX.value) + kotlin.math.abs(tiltY.value)) / (2 * MAX_TILT)
                if (strength > 0.01f) {
                    val centre = Offset(glare.x * size.width, glare.y * size.height)
                    drawRoundRect(
                        Brush.radialGradient(
                            listOf(androidx.compose.ui.graphics.Color.White.copy(alpha = .35f * strength.coerceAtMost(1f)),
                                androidx.compose.ui.graphics.Color.Transparent),
                            centre, size.maxDimension * .6f),
                        cornerRadius = CornerRadius(size.width * 70f / 1080f))
                }
            }
    ) { content() }
}

private fun shareImage(context: Context, bitmap: Bitmap): Intent {
    val directory = File(context.cacheDir, "rank-cards").apply { mkdirs() }
    val cutoff = System.currentTimeMillis() - 86_400_000L
    directory.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
    val file = File.createTempFile("ZenMode-", ".png", directory)
    file.outputStream().buffered().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    val uri = FileProvider.getUriForFile(context, context.packageName + ".rankcards", file)
    return Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newUri(context.contentResolver, "Zen Mode", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

internal fun caption(level: Int, minutes: Long): String = when {
    minutes == 0L -> "My first boss fight? Sitting still."
    minutes >= 1440 && level == 6 -> "I spent a whole day ignoring my phone."
    level == 1 -> "My phone and I are taking a break."
    level == 2 -> "One breath in. Six tabs closed."
    level == 3 -> "My phone blinked first."
    level == 4 -> "I moved a mountain. It was my inbox."
    level == 5 -> "My focus is lit. My screen isn’t."
    level == 6 -> "Doomscrolling took critical damage."
    else -> "I found inner peace. Mostly."
}

internal fun zenTime(minutes: Long): String = when {
    minutes < 60 -> "${minutes}m"
    minutes % 60 == 0L -> "${minutes / 60}h"
    else -> "${minutes / 60}h ${minutes % 60}m"
}

// One fixed-resolution print layout for both the on-screen preview and the PNG.
private fun renderFoil(context: Context, art: Int, level: Int, name: String, minutes: Long, streak: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(1080, 1710, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val gold = Color.rgb(255, 226, 164)
    val ivory = Color.rgb(255, 249, 232)
    val serif = Typeface.create("serif", Typeface.BOLD)
    val bold = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val italic = Typeface.create("serif", Typeface.ITALIC)
    fun text(value: String, x: Float, y: Float, size: Float, max: Float, face: Typeface = bold,
             color: Int = gold, align: Paint.Align = Paint.Align.CENTER, tracking: Float = 0f) {
        paint.shader = null
        paint.color = color
        paint.typeface = face
        paint.textSize = size
        paint.letterSpacing = tracking
        paint.textAlign = align
        val width = paint.measureText(value)
        if (width > max) paint.textSize *= max / width
        canvas.drawText(value, x, y, paint)
    }
    fun image(id: Int, bounds: RectF, sample: Int = 1) {
        val src = BitmapFactory.decodeResource(context.resources, id, BitmapFactory.Options().apply {
            inSampleSize = sample
            inScaled = false
        })
        paint.alpha = 255
        canvas.drawBitmap(src, null, bounds, paint)
        src.recycle()
    }
    paint.shader = LinearGradient(0f, 0f, 1080f, 1710f,
        intArrayOf(gold, ivory, 0xFF80C9B6.toInt(), 0xFF896336.toInt(), ivory, gold), null, Shader.TileMode.CLAMP)
    canvas.drawRoundRect(0f, 0f, 1080f, 1710f, 70f, 70f, paint)
    canvas.clipPath(Path().apply { addRoundRect(12f, 12f, 1068f, 1698f, 60f, 60f, Path.Direction.CW) })
    paint.shader = null
    image(R.drawable.wallpaper_forest_stream_poster, RectF(0f, -100f, 1080f, 1820f), 2)
    paint.shader = LinearGradient(0f, 0f, 0f, 1710f,
        intArrayOf(0xFC031A20.toInt(), 0x95042B30.toInt(), 0xFC062327.toInt(), 0xFF021519.toInt()),
        floatArrayOf(0f, .30f, .59f, 1f), Shader.TileMode.CLAMP)
    canvas.drawPaint(paint)
    paint.shader = RadialGradient(540f, 500f, 485f, 0x85FFE2A4.toInt(), Color.TRANSPARENT, Shader.TileMode.CLAMP)
    canvas.drawCircle(540f, 500f, 485f, paint)
    paint.shader = null
    paint.style = Paint.Style.STROKE
    paint.color = 0x99FFE1A0.toInt()
    paint.strokeWidth = 2.5f
    canvas.drawRoundRect(30f, 30f, 1050f, 1680f, 46f, 46f, paint)
    canvas.drawCircle(540f, 500f, 344f, paint)
    canvas.drawLine(76f, 1068f, 1004f, 1068f, paint)
    canvas.drawLine(76f, 1282f, 1004f, 1282f, paint)
    canvas.drawLine(540f, 1100f, 540f, 1250f, paint)
    paint.style = Paint.Style.FILL
    image(art, RectF(205f, 165f, 875f, 835f))
    fun star(x: Float, y: Float, r: Float) {
        paint.color = gold
        canvas.drawPath(Path().apply {
            moveTo(x, y-r)
            quadTo(x+2, y-2, x+r*.72f, y)
            quadTo(x+2, y+2, x, y+r)
            quadTo(x-2, y+2, x-r*.72f, y)
            quadTo(x-2, y-2, x, y-r)
        }, paint)
    }
    star(140f, 408f, 44f)
    star(240f, 225f, 28f)
    star(835f, 209f, 38f)
    star(938f, 569f, 43f)
    star(253f, 780f, 24f)
    star(858f, 755f, 21f)
    text("ZEN MODE", 80f, 112f, 39f, 450f, align = Paint.Align.LEFT, tracking = .17f)
    text(String.format(Locale.ROOT, "LV. %02d", level), 1000f, 112f, 39f, 280f, align = Paint.Align.RIGHT, tracking = .1f)
    text("BODHI", 540f, 913f, 33f, 310f, tracking = .25f)
    star(421f, 900f, 14f)
    star(659f, 900f, 14f)
    text(name, 540f, 1015f, 79f, 914f, serif, ivory)
    text(zenTime(minutes), 308f, 1178f, 78f, 423f, bold, ivory)
    text(streak.toString(), 772f, 1178f, 78f, 423f, bold, ivory)
    text("ZEN TIME", 308f, 1240f, 33f, 400f, tracking = .12f)
    text("DAY STREAK", 772f, 1240f, 33f, 400f, tracking = .12f)
    val quote = caption(level, minutes)
    val split = quote.indices.filter { quote[it] == ' ' }.minBy { kotlin.math.abs(it - quote.length / 2) }
    text(quote.take(split), 80f, 1415f, 52f, 556f, italic, ivory, Paint.Align.LEFT)
    text(quote.drop(split + 1), 80f, 1484f, 52f, 556f, italic, ivory, Paint.Align.LEFT)
    text("Get Zen Mode on Google Play →", 80f, 1587f, 35f, 556f, align = Paint.Align.LEFT)
    // Preserve the four-module quiet zone and integral module widths.
    paint.isFilterBitmap = false
    image(R.drawable.zen_play_qr, RectF(683f, 1325f, 998f, 1640f))
    return bitmap
}
