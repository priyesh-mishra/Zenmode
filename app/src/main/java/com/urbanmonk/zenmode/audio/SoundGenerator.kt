package com.urbanmonk.zenmode.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin

/**
 * A mono ambient source, sampled one frame at a time in [-1, 1].
 *
 * Every texture here is synthesised rather than played from a file. Sampled
 * nature loops would mean shipping tens of megabytes, holding documented rights
 * to every clip for Play distribution, and living with an audible seam at each
 * loop point. Filtered noise gets convincingly close to water and wind, costs
 * nothing to ship, and never repeats.
 */
interface SoundGenerator {
    fun nextSample(): Float
}

/** Fixed pool of decaying blips, for droplets, bubbles and birdsong. */
internal class BlipPool(sampleRate: Int, size: Int) {
    private val voices = Array(size) { Blip(sampleRate) }

    fun trigger(startHz: Float, endHz: Float, amplitude: Float, decaySeconds: Float) {
        val free = voices.firstOrNull { !it.isActive } ?: return
        free.trigger(startHz, endHz, amplitude, decaySeconds)
    }

    fun next(): Float {
        var sum = 0f
        for (v in voices) sum += v.next()
        return sum
    }
}

/** Uniform [0, 1) from the audio-thread-safe noise source. */
private fun WhiteNoise.unit(): Float = (next() + 1f) * 0.5f

/** Soft brown noise. The most neutral option and the least fatiguing over hours. */
class BrownNoiseSound : SoundGenerator {
    private val brown = BrownNoise()
    private val smooth = OnePole(0.10f)
    private var lfoPhase = 0.0

    override fun nextSample(): Float {
        lfoPhase += LFO_STEP
        if (lfoPhase > 2 * PI) lfoPhase -= 2 * PI
        val breath = 1f + 0.12f * sin(lfoPhase).toFloat()
        return smooth.process(brown.next()) * breath
    }

    private companion object {
        const val LFO_STEP = 2 * PI * 0.05 / 44_100
    }
}

/**
 * Calm wind: brown noise through a resonant low-pass whose cutoff drifts.
 * The drift is a slow random walk rather than an LFO - a periodic sweep is
 * recognisably synthetic within about a minute of listening.
 */
class WindSound(private val sampleRate: Int = 44_100) : SoundGenerator {
    private val brown = BrownNoise()
    private val noise = WhiteNoise()
    private val filter = StateVariable(sampleRate)

    private var cutoff = 420f
    private var cutoffTarget = 420f
    private var gust = 0.5f
    private var gustTarget = 0.5f
    private var counter = 0

    override fun nextSample(): Float {
        // Re-aim the walk a few times a second; interpolate in between.
        if (counter++ >= sampleRate / 8) {
            counter = 0
            cutoffTarget = 260f + noise.unit() * 620f
            gustTarget = 0.35f + noise.unit() * 0.65f
        }
        cutoff += (cutoffTarget - cutoff) * 0.0004f
        gust += (gustTarget - gust) * 0.0002f

        filter.set(cutoff, 2.2f)
        filter.process(brown.next())
        return filter.lowOut * gust * 1.6f
    }
}

/**
 * Rain: a broadband hiss bed with individual droplets on top. Droplet density
 * and the bed are balanced so it reads as steady rainfall rather than static.
 */
class RainSound(private val sampleRate: Int = 44_100) : SoundGenerator {
    private val noise = WhiteNoise()
    private val bedLow = OnePole(0.45f)
    private val bedHigh = OnePole(0.02f)
    private val droplets = BlipPool(sampleRate, 24)

    private val dropletChance = 90f / sampleRate

    override fun nextSample(): Float {
        val white = noise.next()
        // Band-limited hiss: subtract the low content, then tame the very top.
        val bed = bedLow.process(white - bedHigh.process(white)) * 0.34f

        if (noise.unit() < dropletChance) {
            val pitch = 900f + noise.unit() * 2600f
            droplets.trigger(
                startHz = pitch,
                endHz = pitch * 0.75f,
                amplitude = 0.05f + noise.unit() * 0.10f,
                decaySeconds = 0.012f + noise.unit() * 0.030f
            )
        }
        return bed + droplets.next()
    }
}

/**
 * Running water: overlapping band-passed noise plus rising bubbles. The upward
 * pitch sweep on each bubble is what makes it read as a stream rather than rain.
 */
class StreamSound(private val sampleRate: Int = 44_100) : SoundGenerator {
    private val noise = WhiteNoise()
    private val bandA = StateVariable(sampleRate)
    private val bandB = StateVariable(sampleRate)
    private val rumble = OnePole(0.02f)
    private val bubbles = BlipPool(sampleRate, 20)

    private val bubbleChance = 26f / sampleRate
    private var sweep = 0f
    private var counter = 0

    init {
        bandA.set(1100f, 1.4f)
        bandB.set(2300f, 1.1f)
    }

    override fun nextSample(): Float {
        val white = noise.next()

        if (counter++ >= sampleRate / 10) {
            counter = 0
            sweep = 900f + noise.unit() * 700f
            bandA.set(sweep, 1.4f)
        }

        bandA.process(white)
        bandB.process(white)
        val body = bandA.bandOut * 0.30f + bandB.bandOut * 0.16f
        val low = rumble.process(white) * 0.55f

        if (noise.unit() < bubbleChance) {
            val start = 380f + noise.unit() * 520f
            bubbles.trigger(
                startHz = start,
                endHz = start * (1.6f + noise.unit() * 1.2f),
                amplitude = 0.05f + noise.unit() * 0.09f,
                decaySeconds = 0.030f + noise.unit() * 0.070f
            )
        }
        return body + low + bubbles.next()
    }
}

/**
 * Ocean: broadband noise under a slow asymmetric swell - a long build and a
 * faster wash, which is what distinguishes surf from a plain tremolo. Each wave
 * varies in length so the cycle never becomes obvious.
 */
class OceanSound(private val sampleRate: Int = 44_100) : SoundGenerator {
    private val noise = WhiteNoise()
    private val brown = BrownNoise()
    private val bright = OnePole(0.30f)
    private val body = OnePole(0.08f)

    private var phase = 0f
    private var wavePeriod = 9f

    override fun nextSample(): Float {
        phase += 1f / (wavePeriod * sampleRate)
        if (phase >= 1f) {
            phase -= 1f
            wavePeriod = 7f + noise.unit() * 6f
        }

        // Build slowly over the first 70% of the cycle, wash out over the rest.
        val envelope = if (phase < 0.7f) {
            (phase / 0.7f).pow(1.8f)
        } else {
            val t = (phase - 0.7f) / 0.3f
            (1f - t).pow(0.7f)
        }

        val white = noise.next()
        val hiss = bright.process(white - body.process(white))
        val swell = body.process(brown.next())

        // Foam only appears near the crest.
        val foam = hiss * (envelope - 0.45f).coerceAtLeast(0f) * 1.5f
        return (swell * 1.5f + foam) * (0.28f + envelope * 0.85f)
    }
}

/**
 * Forest: a quiet wind bed, intermittent leaf rustle, and occasional birdsong.
 * Birds are delivered in short phrases of two to four notes - evenly spaced
 * single chirps sound like a synthesiser, not an animal.
 */
class ForestSound(private val sampleRate: Int = 44_100) : SoundGenerator {
    private val noise = WhiteNoise()
    private val wind = WindSound(sampleRate)
    private val rustleFilter = StateVariable(sampleRate)
    private val birds = BlipPool(sampleRate, 8)

    private var rustleEnvelope = 0f
    private var rustleDecay = 0f

    private var phraseNotesLeft = 0
    private var samplesToNextNote = 0
    private var phraseBaseHz = 2600f
    private var samplesToNextPhrase = 3 * 44_100

    init {
        rustleFilter.set(1800f, 1.0f)
    }

    override fun nextSample(): Float {
        val white = noise.next()

        // Leaf rustle: short filtered-noise swells a few times a minute.
        if (rustleEnvelope < 0.001f && noise.unit() < 0.30f / sampleRate) {
            rustleEnvelope = 0.5f + noise.unit() * 0.5f
            rustleDecay = 1f - 1f / (sampleRate * (0.8f + noise.unit() * 1.4f))
        }
        rustleEnvelope *= rustleDecay
        rustleFilter.process(white)
        val rustle = rustleFilter.bandOut * rustleEnvelope * 0.30f

        // Birdsong, grouped into phrases.
        if (phraseNotesLeft > 0) {
            if (samplesToNextNote-- <= 0) {
                phraseNotesLeft--
                val hz = phraseBaseHz * (0.85f + noise.unit() * 0.45f)
                birds.trigger(
                    startHz = hz,
                    endHz = hz * (1.15f + noise.unit() * 0.5f),
                    amplitude = 0.06f + noise.unit() * 0.06f,
                    decaySeconds = 0.05f + noise.unit() * 0.10f
                )
                samplesToNextNote = ((0.09f + noise.unit() * 0.13f) * sampleRate).toInt()
            }
        } else if (samplesToNextPhrase-- <= 0) {
            phraseNotesLeft = 2 + (noise.unit() * 3f).toInt()
            phraseBaseHz = 2100f + noise.unit() * 1900f
            samplesToNextNote = 0
            samplesToNextPhrase = ((4f + noise.unit() * 11f) * sampleRate).toInt()
        }

        return wind.nextSample() * 0.55f + rustle + birds.next()
    }
}

/** Deep, slow drone for people who find noise textures distracting. */
class DroneSound(private val sampleRate: Int = 44_100) : SoundGenerator {
    private val noise = WhiteNoise()
    private val air = OnePole(0.006f)
    private var phaseA = 0.0
    private var phaseB = 0.0
    private var phaseC = 0.0
    private var swell = 0.0

    override fun nextSample(): Float {
        phaseA += 2 * PI * 55.0 / sampleRate
        phaseB += 2 * PI * 82.5 / sampleRate
        phaseC += 2 * PI * 110.3 / sampleRate
        swell += 2 * PI * 0.035 / sampleRate
        if (phaseA > 2 * PI) phaseA -= 2 * PI
        if (phaseB > 2 * PI) phaseB -= 2 * PI
        if (phaseC > 2 * PI) phaseC -= 2 * PI
        if (swell > 2 * PI) swell -= 2 * PI

        val tone = (sin(phaseA) * 0.5 + sin(phaseB) * 0.28 + sin(phaseC) * 0.22).toFloat()
        val breath = 0.75f + 0.25f * abs(sin(swell)).toFloat()
        return (tone * 0.45f + air.process(noise.next()) * 0.5f) * breath
    }
}
