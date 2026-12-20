package com.urbanmonk.zenmode.ui.wallpaper

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * A looping, muted video as a Zen background, with the same scrim as photos.
 *
 * The clip's first frame is shown as a still underneath, so there is no black
 * flash while the player starts, and nothing worse than a still picture if the
 * device cannot play the clip. Thumbnails ([animated] false) show only the still.
 *
 * Playback pauses whenever the screen is not started (screen off, app in the
 * background), so a long session behind the keyguard does not keep a decoder busy.
 */
@Composable
fun VideoBackground(
    @RawRes video: Int,
    @DrawableRes poster: Int,
    modifier: Modifier = Modifier,
    animated: Boolean = true,
    scrim: Float = 1f
) {
    Box(modifier.fillMaxSize()) {
        Image(
            painter = painterResource(poster),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        if (animated) LoopingVideo(video)
        PhotoScrim(scrim)
    }
}

/**
 * The player belongs to the TextureView's surface: made when the surface
 * appears, released when it goes. A surface can be torn down and rebuilt
 * while the screen sits in the back stack, and a player kept across that
 * would be left stopped with nowhere to draw.
 */
@Composable
private fun LoopingVideo(@RawRes video: Int) {
    // A new clip gets a new view, so nothing from the old one carries over.
    key(video) {
        var rendering by remember { mutableStateOf(false) }
        val holder = remember { arrayOfNulls<MediaPlayer>(1) }
        val lifecycle = LocalLifecycleOwner.current.lifecycle

        DisposableEffect(lifecycle) {
            val observer = LifecycleEventObserver { _, event ->
                val player = holder[0] ?: return@LifecycleEventObserver
                runCatching {
                    when (event) {
                        Lifecycle.Event.ON_START -> if (!player.isPlaying) player.start()
                        Lifecycle.Event.ON_STOP -> if (player.isPlaying) player.pause()
                        else -> Unit
                    }
                }
            }
            lifecycle.addObserver(observer)
            onDispose {
                lifecycle.removeObserver(observer)
                holder[0]?.let { runCatching { it.release() } }
                holder[0] = null
            }
        }

        AndroidView(
            // Hidden until the first frame is drawn; the poster shows meanwhile.
            modifier = Modifier.fillMaxSize().alpha(if (rendering) 1f else 0f),
            factory = { ctx ->
                TextureView(ctx).apply {
                    isOpaque = false
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(texture: SurfaceTexture, w: Int, h: Int) {
                            holder[0]?.let { runCatching { it.release() } }
                            val player = MediaPlayer()
                            holder[0] = player
                            runCatching {
                                player.setDataSource(ctx, Uri.parse("android.resource://${ctx.packageName}/$video"))
                                player.setSurface(Surface(texture))
                                player.setVolume(0f, 0f)
                                player.isLooping = true
                                player.setOnVideoSizeChangedListener { _, vw, vh -> centerCrop(this@apply, vw, vh) }
                                player.setOnInfoListener { _, what, _ ->
                                    if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) rendering = true
                                    false
                                }
                                // On failure the poster simply stays.
                                player.setOnErrorListener { _, _, _ -> rendering = false; true }
                                player.setOnPreparedListener {
                                    if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) it.start()
                                }
                                player.prepareAsync()
                            }
                        }

                        override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, w: Int, h: Int) {
                            holder[0]?.let { p -> runCatching { centerCrop(this@apply, p.videoWidth, p.videoHeight) } }
                        }

                        override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                            rendering = false
                            holder[0]?.let { runCatching { it.release() } }
                            holder[0] = null
                            return true
                        }

                        override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                    }
                }
            }
        )
    }
}

/** Fills the view with the video, cropping the overflow, like ContentScale.Crop. */
private fun centerCrop(view: TextureView, videoW: Int, videoH: Int) {
    val viewW = view.width.toFloat()
    val viewH = view.height.toFloat()
    if (videoW <= 0 || videoH <= 0 || viewW <= 0f || viewH <= 0f) return
    val scale = maxOf(viewW / videoW, viewH / videoH)
    view.setTransform(
        Matrix().apply { setScale(videoW * scale / viewW, videoH * scale / viewH, viewW / 2f, viewH / 2f) }
    )
}
