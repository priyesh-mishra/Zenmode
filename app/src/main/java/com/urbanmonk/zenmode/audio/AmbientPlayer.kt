package com.urbanmonk.zenmode.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.util.Log

/**
 * Renders the selected [AmbientSound] for the duration of a session.
 *
 * Every texture is synthesised on the render thread, so there are no audio
 * assets in the APK and no music licensing to clear for Play distribution.
 *
 * Android 17 note: audio that continues while the screen is off counts as
 * background audio, and non-compliant playback is *silenced without throwing* -
 * AudioTrack.write() simply emits nothing and logcat stays clean. Compliance
 * comes from the foreground service being started while an activity is visible,
 * which is why ZenSessionService is only ever started from ZenLockActivity.
 * Verify with: adb shell cmd audio set-enable-hardening throw
 */
class AmbientPlayer(context: Context) {

    private val audioManager = context.applicationContext
        .getSystemService(AudioManager::class.java)

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    private var track: AudioTrack? = null
    private var renderThread: Thread? = null
    private var focusRequest: AudioFocusRequest? = null

    @Volatile private var running = false

    /** Target the render loop ramps towards, so focus changes stay click-free. */
    @Volatile private var targetGain = 0f

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> targetGain = FULL_GAIN
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> targetGain = DUCKED_GAIN
            // A ringing call lands here. Fall silent but keep rendering, so
            // resuming after hang-up is a fade rather than a restart.
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> targetGain = 0f
            AudioManager.AUDIOFOCUS_LOSS -> stop()
        }
    }

    fun start(sound: AmbientSound) {
        if (running) return

        // Silence is the default. Taking audio focus for it would pause the
        // user's own music the moment a session starts, which is not what
        // choosing "no sound" should mean.
        val generator = sound.create(SAMPLE_RATE) ?: return

        if (!requestFocus()) {
            Log.w(TAG, "Audio focus denied; continuing without ambience")
            return
        }

        val minBuffer = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val bufferSize = (minBuffer * 4).coerceAtLeast(SAMPLE_RATE)

        val newTrack = AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(bufferSize)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        track = newTrack
        running = true
        targetGain = FULL_GAIN
        newTrack.play()

        renderThread = Thread({ render(newTrack, generator, sound.gain) }, "zen-ambient").apply {
            priority = Thread.NORM_PRIORITY + 1
            start()
        }
    }

    fun stop() {
        if (!running) return
        running = false
        renderThread?.join(RENDER_JOIN_TIMEOUT_MS)
        renderThread = null

        track?.runCatching {
            pause()
            flush()
            release()
        }
        track = null

        focusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
        focusRequest = null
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

    private fun render(track: AudioTrack, generator: SoundGenerator, soundGain: Float) {
        val buffer = ShortArray(RENDER_CHUNK_FRAMES)
        var gain = 0f

        while (running) {
            for (i in buffer.indices) {
                // Per-sample ramp keeps the initial fade-in and every focus
                // change free of clicks.
                gain += (targetGain - gain) * GAIN_SLEW
                val sample = (generator.nextSample() * soundGain * gain).coerceIn(-1f, 1f)
                buffer[i] = (sample * Short.MAX_VALUE).toInt().toShort()
            }

            val written = track.write(buffer, 0, buffer.size)
            if (written < 0) {
                Log.e(TAG, "AudioTrack.write failed: $written")
                break
            }
        }
    }

    private companion object {
        const val TAG = "AmbientPlayer"

        const val SAMPLE_RATE = 44_100
        const val RENDER_CHUNK_FRAMES = 4_096

        const val FULL_GAIN = 0.85f
        const val DUCKED_GAIN = 0.22f
        const val GAIN_SLEW = 0.00004f

        const val RENDER_JOIN_TIMEOUT_MS = 1_000L
    }
}
