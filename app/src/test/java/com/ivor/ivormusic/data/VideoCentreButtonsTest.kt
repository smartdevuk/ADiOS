package com.ivor.ivormusic.data

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoCentreButtonsTest {
    @Test
    fun aViewerWithoutASavedLayoutGetsPreviousAndNext() {
        assertEquals(VideoCentreButtons.PREVIOUS_NEXT, VideoGestureCustomization().centreButtons)
        assertEquals(VideoCentreButtons.PREVIOUS_NEXT, VideoCentreButtons.fromId(null))
        assertEquals(VideoCentreButtons.PREVIOUS_NEXT, VideoCentreButtons.fromId("unknown"))
    }

    @Test
    fun upgradingPreservesEachSavedLayout() {
        assertEquals(VideoCentreButtons.SKIP, VideoCentreButtons.fromId("skip"))
        assertEquals(VideoCentreButtons.PREVIOUS_NEXT, VideoCentreButtons.fromId("previous_next"))
        assertEquals(VideoCentreButtons.BOTH, VideoCentreButtons.fromId("both"))
    }
}
