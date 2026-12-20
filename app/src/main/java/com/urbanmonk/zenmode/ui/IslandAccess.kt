package com.urbanmonk.zenmode.ui

import com.urbanmonk.zenmode.session.Element

/** Saved island and rank determine preference only. Ownership is checked even after a refund. */
internal fun showStoneIsland(premium: Boolean, savedStone: Boolean?, element: Element): Boolean =
    premium && (savedStone ?: (element == Element.EARTH))
