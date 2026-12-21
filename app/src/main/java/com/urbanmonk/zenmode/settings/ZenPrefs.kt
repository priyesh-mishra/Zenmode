package com.urbanmonk.zenmode.settings

import android.content.Context
import com.urbanmonk.zenmode.audio.AmbientSound
import com.urbanmonk.zenmode.ui.wallpaper.ZenWallpaper

/**
 * User preferences for how a session looks and sounds.
 *
 * Kept separate from SessionStore: that file is enforcement state with a
 * tamper-resistant clock and is cleared when a session ends, whereas these
 * settings must survive it.
 */
class ZenPrefs(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Sound defaults to silence. A focus tool that starts making noise the
     * moment you commit to it is working against the thing it is for; ambience
     * should be something you reach for, not something you have to turn off.
     */
    var sound: AmbientSound
        get() = AmbientSound.fromId(prefs.getString(KEY_SOUND, null))
        set(value) = prefs.edit().putString(KEY_SOUND, value.id).apply()

    var wallpaper: ZenWallpaper
        get() = ZenWallpaper.fromId(prefs.getString(KEY_WALLPAPER, null))
        set(value) = prefs.edit().putString(KEY_WALLPAPER, value.id).apply()

    /** Last duration chosen on the wheel, in seconds, so it is pre-set next time. */
    var lastDurationSeconds: Int
        get() = prefs.getInt(KEY_LAST_DURATION, DEFAULT_DURATION_SECONDS)
        set(value) = prefs.edit().putInt(KEY_LAST_DURATION, value).apply()

    /** Whether the one-time "journey with Bodhi" update pop-up has been seen. */
    var seenJourneyIntro: Boolean
        get() = prefs.getBoolean(KEY_SEEN_JOURNEY_INTRO, false)
        set(value) = prefs.edit().putBoolean(KEY_SEEN_JOURNEY_INTRO, value).apply()

    /**
     * Which island Bodhi was last shown on: true for the Earth stone sanctuary,
     * false for the blossom island, null until the user has picked one.
     */
    /** The island the user picked last, or null if they never picked one. */
    var island: IslandChoice?
        get() = prefs.getString(KEY_ISLAND, null)?.let { key -> IslandChoice.entries.firstOrNull { it.key == key } }
        set(value) = prefs.edit().putString(KEY_ISLAND, value?.key).apply()

    private companion object {
        const val PREFS_NAME = "zen_prefs"
        const val KEY_ISLAND = "island"
        const val KEY_SOUND = "sound"
        const val KEY_WALLPAPER = "wallpaper"
        // New key name so an old minutes value can't be misread as seconds.
        const val KEY_LAST_DURATION = "last_duration_seconds"
        const val KEY_SEEN_JOURNEY_INTRO = "seen_journey_intro"
        const val DEFAULT_DURATION_SECONDS = 30 * 60
    }
}

/** Bodhi's islands. [key] is what is saved, kept from when there were only two. */
enum class IslandChoice(val key: String) { BLOSSOM("novice"), STONE("earth"), FIRE("fire") }
