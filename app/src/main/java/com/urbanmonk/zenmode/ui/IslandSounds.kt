package com.urbanmonk.zenmode.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.urbanmonk.zenmode.R

/**
 * Short sounds for Bodhi's island: Bodhi's bell, the blossom tree, the
 * floating rocks and the stone floor. Opening and switching islands are silent.
 *
 * They play on the media stream, so the volume keys and silent media mute
 * them. A sound asked for before it has loaded plays as soon as it is ready.
 *
 * One set for the whole app, loaded by [warm] when the home or focus screen
 * opens, since decoding takes about a second. Kept loaded, it is about 1 MB.
 */
class IslandSounds private constructor(context: Context) {

    companion object {
        @Volatile private var instance: IslandSounds? = null

        fun get(context: Context): IslandSounds =
            instance ?: synchronized(this) {
                instance ?: IslandSounds(context.applicationContext).also { instance = it }
            }

        /** Starts loading, so the sounds are ready by the time Bodhi is tapped. */
        fun warm(context: Context) {
            get(context)
        }
    }

    enum class Cue(val res: Int) {
        BODHI(R.raw.sfx_bodhi_bell),
        TREE(R.raw.sfx_tree_rustle),
        ROCK(R.raw.sfx_rock),
        FLOOR(R.raw.sfx_stone_floor)
    }

    private val pool = SoundPool.Builder()
        // One sound at a time, so quick taps never pile up.
        .setMaxStreams(1)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()
    private val ids = mutableMapOf<Cue, Int>()
    private val loaded = mutableSetOf<Int>()
    private val waiting = mutableSetOf<Int>()

    init {
        pool.setOnLoadCompleteListener { _, id, status ->
            if (status != 0) return@setOnLoadCompleteListener
            loaded += id
            if (waiting.remove(id)) start(id)
        }
        Cue.entries.forEach { ids[it] = pool.load(context, it.res, 1) }
    }

    fun play(cue: Cue) {
        val id = ids[cue] ?: return
        if (id in loaded) start(id) else waiting += id
    }

    /** With one stream, playing a new sound ends the one before it. */
    private fun start(id: Int) {
        pool.play(id, 1f, 1f, 1, 0, 1f)
    }
}
