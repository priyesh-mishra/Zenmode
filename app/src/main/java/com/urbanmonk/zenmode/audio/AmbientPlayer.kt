package com.urbanmonk.zenmode.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlin.math.abs

/**
 * Loops the selected [AmbientSound] for the duration of a session.
 *
 * Each texture is a looping audio file in res/raw played through MediaPlayer.
 *
 * Android 17 note: audio that continues while the screen is off counts as
 * background audio, and non-compliant playback is *silenced without throwing*.
 * Compliance comes from the foreground service being started while an activity
 * is visible, which is why ZenSessionService is only ever started from
 * ZenLockActivity. Verify with: adb shell cmd audio set-enable-hardening throw
 */
class AmbientPlayer(context: Context) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    private val handler = Handler(Looper.getMainLooper())

    private var player: MediaPlayer? = null
    private var focusRequest: AudioFocusRequest? = null

    private var soundGain = 1f
    private var currentVolume = 0f

    /** Target the fader ramps towards, so focus changes stay click-free. */
    @Volatile private var targetVolume = 0f

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> fadeTo(FULL_GAIN)
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> fadeTo(DUCKED_GAIN)
            // A ringing call lands here. Fall silent but keep playing, so resuming
            // after hang-up is a fade rather than a restart.
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> fadeTo(0f)
            AudioManager.AUDIOFOCUS_LOSS -> stop()
        }
    }

    /** Not every calling app takes audio focus, so a live call silences us directly. */
    private var callLive = false

    fun setCallLive(live: Boolean) {
        if (callLive == live) return
        callLive = live
        fadeTo(targetVolume)
    }

    private fun fadeTo(volume: Float) {
        targetVolume = volume
        // The fader stops once it arrives, so every new target restarts it.
        handler.removeCallbacks(fader)
        handler.post(fader)
    }

    private val fader: Runnable = object : Runnable {
        override fun run() {
            val mp = player ?: return
            val targetVolume = if (callLive) 0f else targetVolume
            currentVolume += (targetVolume - currentVolume) * FADE_STEP
            if (abs(targetVolume - currentVolume) < 0.001f) currentVolume = targetVolume
            val v = (soundGain * currentVolume).coerceIn(0f, 1f)
            mp.runCatching { setVolume(v, v) }
            if (currentVolume != targetVolume) handler.postDelayed(this, FADE_INTERVAL_MS)
        }
    }

    fun start(sound: AmbientSound) {
        if (player != null) return

        // Silence is the default. Taking audio focus for it would pause the
        // user's own music the moment a session starts, which is not what
        // choosing "no sound" should mean.
        if (sound == AmbientSound.NONE) return

        if (!requestFocus()) {
            Log.w(TAG, "Audio focus denied; continuing without ambience")
            return
        }

        val mp = MediaPlayer()
        try {
            val afd = appContext.resources.openRawResourceFd(sound.rawResId)
            if (afd == null) {
                Log.e(TAG, "No file descriptor for ${sound.id}")
                mp.release()
                abandonFocus()
                return
            }
            afd.use { mp.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            mp.setAudioAttributes(attributes)
            mp.isLooping = true
            mp.prepare()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to prepare ${sound.id}", e)
            mp.runCatching { release() }
            abandonFocus()
            return
        }

        soundGain = sound.gain
        currentVolume = 0f
        targetVolume = FULL_GAIN
        mp.setVolume(0f, 0f)
        mp.start()
        player = mp
        handler.post(fader)
    }

    fun stop() {
        handler.removeCallbacks(fader)
        player?.runCatching {
            if (isPlaying) stop()
            release()
        }
        player = null
        abandonFocus()
    }

    private fun requestFocus(): Boolean {
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes)
            .setWillPauseWhenDucked(false)
            .setOnAudioFocusChangeListener(focusListener)
            .build()
        focusRequest = request
        return audioManager?.requestAudioFocus(request) ==
            AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonFocus() {
        focusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
        focusRequest = null
    }

    private companion object {
        const val TAG = "AmbientPlayer"

        const val FULL_GAIN = 0.9f
        const val DUCKED_GAIN = 0.22f

        // Per-tick approach toward the target and the tick period. Together they
        // give a smooth ~0.5s fade with no audible steps.
        const val FADE_STEP = 0.08f
        const val FADE_INTERVAL_MS = 40L
    }
}
