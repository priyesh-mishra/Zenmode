package com.urbanmonk.zenmode.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SpiritFoilTest {
    @Test fun cumulativeTimeDoesNotWrapAtMidnight() {
        assertEquals("0m", zenTime(0))
        assertEquals("59m", zenTime(59))
        assertEquals("1h", zenTime(60))
        assertEquals("24h 30m", zenTime(1470))
    }

    @Test fun dayCaptionOnlyAfterAFullDay() {
        assertNotEquals(caption(6, 1439), caption(6, 1440))
    }
}
