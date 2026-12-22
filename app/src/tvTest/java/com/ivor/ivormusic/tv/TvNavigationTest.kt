package com.ivor.ivormusic.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TvNavigationTest {
    private fun TvCursor.press(d: TvDirection, count: Int = 7) = move(d, count, 3, true)

    @Test fun gridEdgesNeverWrapAndLeftOpensTheMenu() {
        val first = TvCursor()
        assertEquals(TvArea.MENU, first.press(TvDirection.LEFT).area)
        val edge = first.press(TvDirection.RIGHT).press(TvDirection.RIGHT)
        assertEquals(edge, edge.press(TvDirection.RIGHT))
        assertEquals(first, first.press(TvDirection.UP).press(TvDirection.DOWN))
    }

    @Test fun movingBackFromAPartialRowRestoresTheOriginalColumn() {
        val end = TvCursor(index = 5, preferredColumn = 2)
        val last = end.press(TvDirection.DOWN)
        assertEquals(6, last.index)
        assertEquals(last, last.press(TvDirection.DOWN))
        assertEquals(end, last.press(TvDirection.UP))
    }

    @Test fun historyAndFollowingAdjustToItemsMovingOrDisappearing() {
        val cursor = TvCursor(index = 5, preferredColumn = 2)
        assertEquals(0, cursor.resolveIndex(0, 6, 3).index)
        assertEquals(2, cursor.resolveIndex(-1, 3, 3).index)
        assertEquals(0, cursor.resolveIndex(-1, 0, 3).index)
        assertEquals(TvArea.MENU, TvCursor().press(TvDirection.LEFT, 0).area)
    }

    @Test fun everyItemIsReachableAndEveryDirectionStaysInBounds() {
        for (count in 1..50) {
            for (index in 0 until count) {
                val cursor = TvCursor(index = index, preferredColumn = index % 3)
                for (direction in TvDirection.entries) {
                    assertTrue(cursor.press(direction, count).index in 0 until count)
                }
                var reached = TvCursor()
                repeat(index / 3) { reached = reached.press(TvDirection.DOWN, count) }
                repeat(index % 3) { reached = reached.press(TvDirection.RIGHT, count) }
                assertEquals(cursor, reached)
            }
        }
    }
}
