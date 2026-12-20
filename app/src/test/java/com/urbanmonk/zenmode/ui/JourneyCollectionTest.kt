package com.urbanmonk.zenmode.ui

import com.urbanmonk.zenmode.session.Ranks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JourneyCollectionTest {
    @Test fun chaptersCoverFourteenCardsInOrder() {
        assertEquals(listOf(1, 3, 3, 3, 3, 1), Chapter.entries.map { it.slots.count() })
        assertEquals((0..13).toList(), Chapter.entries.flatMap { it.slots })
        assertEquals(14, Chapter.count)
        assertEquals(Ranks.ladder, (0..6).map { Chapter.rank(it) })
        for (index in 7..13) {
            assertNull(Chapter.rank(index))
            assertNull(Chapter.replay(index, 6))
            assertEquals(0, Chapter.at(index).earned(6))
        }
    }

    @Test fun replayOnlyIncludesEarnedTransitions() {
        listOf(0, 1, 3, 7, 10, 14, 21).forEachIndexed { current, days ->
            assertEquals(Chapter.rank(current), Ranks.earned(days))
            assertEquals(current, Chapter.at(current).landing(current))
            assertEquals(current + 1, Chapter.entries.sumOf { it.earned(current) })
            for (index in 0 until Chapter.count) {
                val expected = if (index in 1..current) Ranks.ladder[index] else null
                assertEquals(expected, Chapter.replay(index, current))
            }
        }
    }
}
