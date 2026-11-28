package com.ivor.ivormusic.ui.video

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoMagnificationTest {
    private fun VideoMagnification.gesture(
        factor: Float = 1f, x: Float = 500f, y: Float = 300f,
        panX: Float = 0f, panY: Float = 0f,
        pictureWidth: Int = 1000, pictureHeight: Int = 600,
    ) = transform(factor, x, y, panX, panY, 1000, 600, pictureWidth, pictureHeight)

    @Test fun offCentrePinchKeepsTextUnderTheMovingFingers() {
        val zoom = VideoMagnification().gesture(2f, x = 700f, y = 180f, panX = 15f, panY = -10f)
        assertEquals(VideoMagnification(2f, -185f, 110f), zoom)
        assertEquals(715f, 500f + (700f - 500f) * zoom.scale + zoom.x, 0.001f)
        assertEquals(170f, 300f + (180f - 300f) * zoom.scale + zoom.y, 0.001f)
    }

    @Test fun reversingAPinchAtTheSamePointRestoresTheOriginalFrame() {
        val zoom = VideoMagnification().gesture(4f, x = 700f, y = 100f)
        assertEquals(VideoMagnification(), zoom.gesture(0.25f, x = 700f, y = 100f))
    }

    @Test fun panningStopsAtAllFourPictureEdges() {
        val zoom = VideoMagnification().gesture(3f)
        assertEquals(VideoMagnification(3f, 1000f, 600f), zoom.gesture(panX = 5000f, panY = 5000f))
        assertEquals(VideoMagnification(3f, -1000f, -600f), zoom.gesture(panX = -5000f, panY = -5000f))
    }

    @Test fun letterboxedPictureStaysCentredUntilItsPixelsFillThatAxis() {
        val zoom = VideoMagnification().gesture(1.5f, panX = 40f, panY = 40f, pictureHeight = 300)
        assertEquals(VideoMagnification(1.5f, 40f, 0f), zoom)
    }

    @Test fun overshootingEitherScaleLimitDoesNotAccumulateExtraScaleOrPan() {
        val capped = VideoMagnification().gesture(20f, x = 600f)
        assertEquals(VideoMagnification(8f, -700f, 0f), capped)
        assertEquals(4f, capped.gesture(0.5f).scale, 0f)
        assertEquals(VideoMagnification(), capped.gesture(0.01f, panX = 10f))
    }

    @Test fun missingFrameOrInvalidDistanceLeavesThePreviousTransformInPlace() {
        val zoom = VideoMagnification().gesture(2f)
        assertEquals(zoom, zoom.gesture(Float.NaN))
        assertEquals(zoom, zoom.gesture(2f, pictureWidth = 0))
    }
}
