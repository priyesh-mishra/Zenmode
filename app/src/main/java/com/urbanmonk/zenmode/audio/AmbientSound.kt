package com.urbanmonk.zenmode.audio

import androidx.annotation.RawRes
import com.urbanmonk.zenmode.R

/**
 * Selectable ambient tracks.
 *
 * Each texture is a looping audio file in res/raw rather than a synthesised
 * generator. [gain] trims each track to roughly matched loudness so switching
 * mid-session is not a jump in volume; tune per file if one sits too loud or
 * quiet against the others.
 */
enum class AmbientSound(
    val id: String,
    val label: String,
    val description: String,
    @param:RawRes val rawResId: Int,
    val gain: Float
) {
    NONE("none", "Silence", "No sound at all", 0, 0f),
    RAIN("rain", "Rain", "Steady rainfall", R.raw.rain, 1f),
    STREAM("stream", "Running water", "A shallow stream over stones", R.raw.running_water, 1f),
    WIND("wind", "Calm wind", "Slow air through open space", R.raw.wind, 1f),
    FOREST("forest", "Forest", "Wind, leaves and distant birdsong", R.raw.forest, 1f),
    OCEAN("ocean", "Ocean", "Long waves breaking and washing back", R.raw.ocean_waves, 1f),
    BROWN("brown", "Brown noise", "Neutral, even and unobtrusive", R.raw.brown_noise, 1f),
    MIDNIGHT("midnight", "Midnight", "Calm, late-night stillness", R.raw.mid_night, 1f),
    OM("om", "Om mantra", "A slow, resonant chant", R.raw.om_mantra, 1f);

    companion object {
        val DEFAULT = NONE

        fun fromId(id: String?): AmbientSound =
            entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}
