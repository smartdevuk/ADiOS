package com.ivor.ivormusic.ui.video

/** Scale relative to the player's fit/fill mode, and translation in viewport pixels. */
internal data class VideoMagnification(
    val scale: Float = 1f,
    val x: Float = 0f,
    val y: Float = 0f,
) {
    fun transform(
        factor: Float,
        focusX: Float,
        focusY: Float,
        panX: Float,
        panY: Float,
        viewportWidth: Int,
        viewportHeight: Int,
        pictureWidth: Int,
        pictureHeight: Int,
    ): VideoMagnification {
        if (!factor.isFinite() || factor <= 0f || viewportWidth <= 0 || viewportHeight <= 0 ||
            pictureWidth <= 0 || pictureHeight <= 0) return this
        val next = (scale * factor).coerceIn(1f, 8f)
        if (next == 1f) return VideoMagnification()
        val ratio = next / scale
        // Keep the pixel under the old pinch centre under the moving fingers.
        val dx = x * ratio + (focusX - viewportWidth / 2f) * (1f - ratio) + panX
        val dy = y * ratio + (focusY - viewportHeight / 2f) * (1f - ratio) + panY
        val maxX = ((pictureWidth * next - viewportWidth) / 2f).coerceAtLeast(0f)
        val maxY = ((pictureHeight * next - viewportHeight) / 2f).coerceAtLeast(0f)
        return VideoMagnification(next, dx.coerceIn(-maxX, maxX), dy.coerceIn(-maxY, maxY))
    }
}
