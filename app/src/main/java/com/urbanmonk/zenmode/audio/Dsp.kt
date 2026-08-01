package com.urbanmonk.zenmode.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Minimal DSP primitives shared by the ambient generators.
 *
 * Everything is per-sample and allocation-free: the render thread runs these
 * ~44,100 times a second and must never make the audio callback wait on a GC.
 */

/** One-pole filter. Low-pass by default; `x - process(x)` gives the high-pass. */
internal class OnePole(private var coeff: Float = 0.1f) {
    private var z = 0f

    fun setCoeff(c: Float) {
        coeff = c.coerceIn(0.00001f, 1f)
    }

    fun process(x: Float): Float {
        z += coeff * (x - z)
        return z
    }
}

/**
 * Chamberlin state-variable filter, giving low/band outputs from one pass.
 * Used for wind (swept resonant low-pass) and water (band-passed noise).
 */
internal class StateVariable(private val sampleRate: Int) {
    private var low = 0f
    private var band = 0f
    private var f = 0.1f
    private var q = 1f

    fun set(cutoffHz: Float, resonance: Float) {
        val nyquistLimit = sampleRate / 2.5f
        val hz = cutoffHz.coerceIn(20f, nyquistLimit)
        f = (2f * sin(PI.toFloat() * hz / sampleRate)).coerceIn(0.0001f, 0.9f)
        q = (1f / resonance.coerceAtLeast(0.5f)).coerceIn(0.02f, 2f)
    }

    /** Advances the filter and returns both outputs via [lowOut]/[bandOut]. */
    fun process(x: Float) {
        val high = x - low - q * band
        band += f * high
        low += f * band
        // The SVF is only conditionally stable; clamp so a resonance sweep
        // cannot blow the state up into a burst of noise.
        if (low > 4f) low = 4f else if (low < -4f) low = -4f
        if (band > 4f) band = 4f else if (band < -4f) band = -4f
    }

    val lowOut: Float get() = low
    val bandOut: Float get() = band
}

/** White noise in [-1, 1]. */
internal class WhiteNoise(seed: Long = System.nanoTime()) {
    private var state = if (seed == 0L) 0x9E3779B97F4A7C15uL.toLong() else seed

    fun next(): Float {
        // xorshift64 - cheaper and more predictable than Random on the audio thread
        var x = state
        x = x xor (x shl 13)
        x = x xor (x ushr 7)
        x = x xor (x shl 17)
        state = x
        return (x ushr 40).toFloat() / 8_388_608f - 1f
    }
}

/** Brown noise: white noise through a leaky integrator. */
internal class BrownNoise(seed: Long = System.nanoTime()) {
    private val white = WhiteNoise(seed)
    private var integrator = 0f

    fun next(): Float {
        integrator = (integrator + 0.02f * white.next()) / 1.02f
        return integrator * 3.5f
    }
}

/**
 * A short pitched blip with exponential decay - the shared building block for
 * rain droplets, stream bubbles and bird chirps.
 */
internal class Blip(private val sampleRate: Int) {
    private var phase = 0.0
    private var freq = 0f
    private var freqTarget = 0f
    private var amp = 0f
    private var decay = 0.999f
    private var glide = 0f

    val isActive: Boolean get() = amp > 0.0005f

    fun trigger(startHz: Float, endHz: Float, amplitude: Float, decaySeconds: Float) {
        phase = 0.0
        freq = startHz
        freqTarget = endHz
        amp = amplitude
        decay = exp(-1f / (decaySeconds * sampleRate))
        glide = 1f - exp(-6f / (decaySeconds * sampleRate))
    }

    fun next(): Float {
        if (!isActive) return 0f
        freq += (freqTarget - freq) * glide
        phase += 2.0 * PI * freq / sampleRate
        if (phase > 2 * PI) phase -= 2 * PI
        val out = sin(phase).toFloat() * amp
        amp *= decay
        return out
    }
}
