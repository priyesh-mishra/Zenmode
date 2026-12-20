package com.urbanmonk.zenmode.session

import androidx.annotation.StringRes
import com.urbanmonk.zenmode.R

/**
 * The streak ladder: a journey through the four elements.
 *
 * Gaps are front-loaded: a new rank every few days while the habit is
 * fragile, then wider once focusing is routine. No gap before day 60 is
 * longer than fifteen days.
 *
 * Ranks are earned by the *best* streak ever reached and are never taken away.
 * Breaking a streak resets the count, not the progress.
 */
enum class Element(val label: String) {
    FIRE("Fire"),
    EARTH("Earth"),
    WATER("Water"),
    AIR("Air"),
    SPIRIT("Spirit")
}

/** How much a badge shines. Rises steadily up the ladder. */
enum class Glow { NONE, SOFT, SILVER, GOLD, RADIANT }

data class Rank(
    val days: Int,
    /** Display name, translated. */
    @param:StringRes val name: Int,
    val element: Element,
    val glow: Glow,
    /** Stable id, also the drop-in art name: res/drawable-nodpi/rank_<key>. */
    val key: String,
    @param:StringRes val motto: Int,
    /** Art to show until rank_<key> exists. */
    val fallbackArt: String? = null
)

object Ranks {

    val ladder: List<Rank> = listOf(
        // Everyone starts here; not celebrated.
        Rank(0, R.string.rank_novice_monk, Element.SPIRIT, Glow.NONE, "novice_monk", R.string.motto_novice_monk),
        Rank(1, R.string.rank_earth_initiate, Element.EARTH, Glow.SOFT, "earth_initiate", R.string.motto_earth_initiate),
        Rank(3, R.string.rank_earth_guardian, Element.EARTH, Glow.SILVER, "earth_guardian", R.string.motto_earth_guardian),
        Rank(7, R.string.rank_earth_ascendant, Element.EARTH, Glow.GOLD, "earth_ascendant", R.string.motto_earth_ascendant),
        Rank(10, R.string.rank_inner_flame, Element.FIRE, Glow.SILVER, "inner_flame", R.string.motto_inner_flame),
        Rank(14, R.string.rank_blazing_spirit, Element.FIRE, Glow.GOLD, "blazing_spirit", R.string.motto_blazing_spirit),
        Rank(21, R.string.rank_soul_of_agni, Element.FIRE, Glow.RADIANT, "soul_of_agni", R.string.motto_soul_of_agni),
    )

    /** Highest rank earned for a best streak (Novice Monk at zero). */
    fun earned(bestStreak: Int): Rank? = ladder.lastOrNull { it.days <= bestStreak }

    /** The next rank still to earn, or null once the ladder is complete. */
    fun next(bestStreak: Int): Rank? = ladder.firstOrNull { it.days > bestStreak }

    fun byDays(days: Int): Rank? = ladder.firstOrNull { it.days == days }

    /**
     * The best streak to show on screen. A rank that has been earned but not
     * yet celebrated stays hidden, so its badge first appears at the end of its
     * evolution instead of before it.
     */
    fun revealedBest(bestStreak: Int, celebratedDays: Int): Int {
        val rank = earned(bestStreak) ?: return bestStreak
        return if (rank.days > celebratedDays) minOf(bestStreak, rank.days - 1) else bestStreak
    }
}
