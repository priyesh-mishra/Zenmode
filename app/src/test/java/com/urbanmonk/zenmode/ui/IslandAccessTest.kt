package com.urbanmonk.zenmode.ui

import com.urbanmonk.zenmode.session.Element
import com.urbanmonk.zenmode.settings.IslandChoice
import com.urbanmonk.zenmode.settings.IslandChoice.BLOSSOM
import com.urbanmonk.zenmode.settings.IslandChoice.FIRE
import com.urbanmonk.zenmode.settings.IslandChoice.STONE
import org.junit.Assert.assertEquals
import org.junit.Test

class IslandAccessTest {
    @Test fun freeAccessAlwaysUsesBlossom() {
        for (element in Element.entries) {
            for (saved in IslandChoice.entries + null) {
                assertEquals(BLOSSOM, chooseIsland(false, saved, element))
            }
        }
    }

    @Test fun ownersKeepExplicitChoiceRegardlessOfRank() {
        for (element in Element.entries) {
            for (saved in IslandChoice.entries) assertEquals(saved, chooseIsland(true, saved, element))
        }
    }

    @Test fun premiumDefaultsFollowTheRanksElement() {
        assertEquals(STONE, chooseIsland(true, null, Element.EARTH))
        assertEquals(FIRE, chooseIsland(true, null, Element.FIRE))
        assertEquals(BLOSSOM, chooseIsland(true, null, Element.SPIRIT))
    }

    @Test fun refundAndRestoreRespectSavedPreference() {
        assertEquals(BLOSSOM, chooseIsland(false, FIRE, Element.EARTH))
        assertEquals(FIRE, chooseIsland(true, FIRE, Element.EARTH))
    }
}
