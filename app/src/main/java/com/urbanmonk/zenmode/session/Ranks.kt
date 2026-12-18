package com.urbanmonk.zenmode.session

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
    val name: String,
    val element: Element,
    val glow: Glow,
    /** Stable id, also the drop-in art name: res/drawable-nodpi/rank_<key>. */
    val key: String,
    val motto: String,
    /** Art to show until rank_<key> exists. */
    val fallbackArt: String? = null
)

object Ranks {

    val ladder: List<Rank> = listOf(
        // Everyone starts here; not celebrated.
        Rank(0, "Novice Monk", Element.SPIRIT, Glow.NONE, "novice_monk", "Every journey starts with one quiet breath."),
        Rank(1, "Earth Initiate", Element.EARTH, Glow.SOFT, "earth_initiate", "The ground wakes beneath you."),
        Rank(3, "Earth Guardian", Element.EARTH, Glow.SILVER, "earth_guardian", "Unmoved by distraction."),
        Rank(7, "Earth Ascendant", Element.EARTH, Glow.GOLD, "earth_ascendant", "The mountain answers to you."),
        Rank(10, "Inner Flame", Element.FIRE, Glow.SILVER, "inner_flame", "A quiet fire that does not go out."),
        Rank(14, "Blazing Spirit", Element.FIRE, Glow.GOLD, "blazing_spirit", "Your focus burns bright."),
        Rank(21, "Soul of Agni", Element.FIRE, Glow.RADIANT, "soul_of_agni", "Three weeks. The fire is yours to command."),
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
