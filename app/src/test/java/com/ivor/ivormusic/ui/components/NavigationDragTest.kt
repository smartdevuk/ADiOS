package com.ivor.ivormusic.ui.components

import com.ivor.ivormusic.ui.components.NavigationDrag.Axis
import org.junit.Assert.assertEquals
import org.junit.Test

class NavigationDragTest {
    private val drag = NavigationDrag(touchSlop = 8f)

    @Test
    fun slightMovementLeavesTheItemTapAlone() {
        assertEquals(Axis.Undecided, drag.update(6f, -7f))
    }

    @Test
    fun verticalScrollThatCurvesSidewaysCannotSwitchTabs() {
        assertEquals(Axis.Across, drag.update(3f, -15f))
        assertEquals(Axis.Across, drag.update(120f, -30f))
        assertEquals(Axis.Across, drag.update(145f, 0f))
    }

    @Test
    fun diagonalMotionAcrossTheCornerOfTheBarCannotSelectLibrary() {
        assertEquals(Axis.Across, drag.update(-12f, -10f))
        assertEquals(Axis.Across, drag.update(-40f, -130f))
    }

    @Test
    fun clearNavigationGesturesCanGoInEitherDirection() {
        for (sign in listOf(1, -1)) {
            val swipe = NavigationDrag(8f)
            assertEquals(Axis.Along, swipe.update(sign * 14f, 2f))
            assertEquals(Axis.Along, swipe.update(sign * 130f, -18f))
        }
    }

    @Test
    fun startingSidewaysAndThenScrollingCancelsTheNavigation() {
        assertEquals(Axis.Along, drag.update(20f, 3f))
        assertEquals(Axis.Across, drag.update(28f, 49f))
        assertEquals(Axis.Across, drag.update(105f, 10f))
    }
}
