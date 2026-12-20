package com.urbanmonk.zenmode.ui

import com.urbanmonk.zenmode.session.Element
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandAccessTest {
    @Test fun freeAccessAlwaysUsesBlossom() {
        for (element in Element.entries) {
            for (saved in listOf(true, false, null)) {
                assertFalse(showStoneIsland(false, saved, element))
            }
        }
    }

    @Test fun ownersKeepExplicitChoiceRegardlessOfRank() {
        for (element in Element.entries) {
            assertTrue(showStoneIsland(true, true, element))
            assertFalse(showStoneIsland(true, false, element))
        }
    }

    @Test fun onlyPremiumEarthDefaultsToStone() {
        assertTrue(showStoneIsland(true, null, Element.EARTH))
        assertFalse(showStoneIsland(true, null, Element.SPIRIT))
        assertFalse(showStoneIsland(true, null, Element.FIRE))
    }

    @Test fun refundAndRestoreRespectSavedPreference() {
        val saved = true
        assertFalse(showStoneIsland(false, saved, Element.EARTH))
        assertTrue(showStoneIsland(true, saved, Element.EARTH))
    }
}
