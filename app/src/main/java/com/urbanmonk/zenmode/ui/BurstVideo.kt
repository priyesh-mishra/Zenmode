package com.urbanmonk.zenmode.ui

import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.annotation.RawRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView

/**
 * A muted video (looping, or played once) on a dark background, with its edges faded into
 * [background] so the square frame never shows. Used behind the rank-up badge.
 *
 * Failures (codec missing, file unreadable) are swallowed: the celebration
 * still works without the effect behind it.
 */
@Composable
fun BurstVideo(
    @RawRes video: Int,
    background: Color,
    modifier: Modifier = Modifier,
    loop: Boolean = true,
    /** Where the edge fade begins, as a fraction of the radius. */
    fadeFrom: Float = 0.55f,
    onComplete: () -> Unit = {}
) {
    val context = LocalContext.current
    val player = remember { MediaPlayer() }

    DisposableEffect(Unit) {
        onDispose { runCatching { player.release() } }
    }

    Box(modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                TextureView(ctx).apply {
                    isOpaque = false
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(texture: SurfaceTexture, w: Int, h: Int) {
                            val started = runCatching {
                                player.setDataSource(ctx, Uri.parse("android.resource://${context.packageName}/$video"))
                                player.setSurface(Surface(texture))
                                player.setVolume(0f, 0f)
                                player.isLooping = loop
                                player.setOnCompletionListener { onComplete() }
                                player.setOnErrorListener { _, _, _ -> onComplete(); true }
                                player.setOnPreparedListener { it.start() }
                                player.prepareAsync()
                            }
                            // Never leave the celebration stuck on a clip that cannot play.
                            if (started.isFailure) onComplete()
                        }
                        override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, w: Int, h: Int) = Unit
                        override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                            runCatching { player.stop() }
                            return true
                        }
                        override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                    }
                }
            }
        )
        // Fade the square's edges into the page.
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                Brush.radialGradient(
                    0.0f to Color.Transparent,
                    fadeFrom to Color.Transparent,
                    1.0f to background,
                    center = center,
                    radius = size.minDimension / 2f
                )
            )
        }
    }
}
