package com.urbanmonk.zenmode.audio

/**
 * Selectable ambient textures.
 *
 * [gain] trims each generator to roughly matched loudness. The generators are
 * built from different primitives - a resonant sweep and a blip pool do not
 * arrive at the same level for free - so without per-sound trim, switching
 * textures mid-session would be a jarring jump in volume.
 */
enum class AmbientSound(
    val id: String,
    val label: String,
    val description: String,
    val gain: Float
) {
    NONE("none", "Silence", "No sound at all", 0f),
    RAIN("rain", "Rain", "Steady rainfall", 0.62f),
    STREAM("stream", "Running water", "A shallow stream over stones", 0.58f),
    WIND("wind", "Calm wind", "Slow air through open space", 0.70f),
    FOREST("forest", "Forest", "Wind, leaves and distant birdsong", 0.68f),
    OCEAN("ocean", "Ocean", "Long waves breaking and washing back", 0.60f),
    BROWN("brown", "Brown noise", "Neutral, even and unobtrusive", 0.55f),
    DRONE("drone", "Deep drone", "A low sustained tone", 0.42f);

    fun create(sampleRate: Int): SoundGenerator? = when (this) {
        NONE -> null
        RAIN -> RainSound(sampleRate)
        STREAM -> StreamSound(sampleRate)
        WIND -> WindSound(sampleRate)
        FOREST -> ForestSound(sampleRate)
        OCEAN -> OceanSound(sampleRate)
        BROWN -> BrownNoiseSound()
        DRONE -> DroneSound(sampleRate)
    }

    companion object {
        val DEFAULT = NONE

        fun fromId(id: String?): AmbientSound =
            entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}
