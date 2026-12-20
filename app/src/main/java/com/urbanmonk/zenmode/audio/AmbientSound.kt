package com.urbanmonk.zenmode.audio

import androidx.annotation.RawRes
import androidx.annotation.StringRes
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
    @param:StringRes val label: Int,
    @param:StringRes val description: Int,
    @param:RawRes val rawResId: Int,
    val gain: Float
) {
    NONE("none", R.string.sound_none, R.string.sound_none_desc, 0, 0f),
    RAIN("rain", R.string.sound_rain, R.string.sound_rain_desc, R.raw.rain, 1f),
    STREAM("stream", R.string.sound_stream, R.string.sound_stream_desc, R.raw.running_water, 1f),
    WIND("wind", R.string.sound_wind, R.string.sound_wind_desc, R.raw.wind, 1f),
    FOREST("forest", R.string.sound_forest, R.string.sound_forest_desc, R.raw.forest, 1f),
    OCEAN("ocean", R.string.sound_ocean, R.string.sound_ocean_desc, R.raw.ocean_waves, 1f),
    BROWN("brown", R.string.sound_brown, R.string.sound_brown_desc, R.raw.brown_noise, 1f),
    MIDNIGHT("midnight", R.string.sound_midnight, R.string.sound_midnight_desc, R.raw.mid_night, 1f),
    OM("om", R.string.sound_om, R.string.sound_om_desc, R.raw.om_mantra, 1f);

    companion object {
        val DEFAULT = NONE

        fun fromId(id: String?): AmbientSound =
            entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}
