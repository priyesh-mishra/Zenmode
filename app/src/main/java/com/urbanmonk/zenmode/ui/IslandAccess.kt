package com.urbanmonk.zenmode.ui

import com.urbanmonk.zenmode.session.Element
import com.urbanmonk.zenmode.settings.IslandChoice

/**
 * The island to show. Blossom is free; Stone and Fire are Premium. The saved
 * choice is only a preference: ownership is checked every time, so a refund
 * falls back to Blossom and a restore brings the saved island back. With no
 * saved choice, Earth ranks start on Stone and Fire ranks on Fire.
 */
internal fun chooseIsland(premium: Boolean, saved: IslandChoice?, element: Element): IslandChoice =
    if (!premium) IslandChoice.BLOSSOM
    else saved ?: when (element) {
        Element.EARTH -> IslandChoice.STONE
        Element.FIRE -> IslandChoice.FIRE
        else -> IslandChoice.BLOSSOM
    }
