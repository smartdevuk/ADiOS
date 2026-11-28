package com.ivor.ivormusic.ui.video

import android.view.View
import android.view.ViewOutlineProvider
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView

@Composable
internal fun rememberPlayerMagnifier(videoId: String): PlayerMagnifier {
    val magnifier = remember(videoId) { PlayerMagnifier() }
    DisposableEffect(magnifier) { onDispose { magnifier.unbind() } }
    return magnifier
}

/** Transform the native picture inside the fixed PlayerView, including its SurfaceView.
 * Compose captions, controls and the decoder's output buffer keep their original size. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class PlayerMagnifier {
    private var player: PlayerView? = null
    private var picture: View? = null
    private var magnification = VideoMagnification()
    var isMagnified by mutableStateOf(false)
        private set

    private val layoutListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
        transform(1f, Offset.Zero, Offset.Zero)
    }

    fun bind(view: PlayerView) {
        if (view === player) return
        unbind()
        player = view
        picture = view.findViewById(androidx.media3.ui.R.id.exo_content_frame)
        view.clipChildren = true
        view.outlineProvider = ViewOutlineProvider.BOUNDS
        view.clipToOutline = true
        view.addOnLayoutChangeListener(layoutListener)
        picture?.addOnLayoutChangeListener(layoutListener)
        apply(magnification)
    }

    fun unbind() {
        player?.removeOnLayoutChangeListener(layoutListener)
        picture?.removeOnLayoutChangeListener(layoutListener)
        picture = null
        player = null
    }

    fun reset() = apply(VideoMagnification())

    fun transform(factor: Float, focus: Offset, pan: Offset) {
        val viewport = player ?: return
        val frame = picture ?: return
        apply(magnification.transform(factor, focus.x, focus.y, pan.x, pan.y,
            viewport.width, viewport.height, frame.width, frame.height))
    }

    private fun apply(next: VideoMagnification) {
        magnification = next
        isMagnified = next.scale > 1f
        picture?.apply {
            scaleX = next.scale
            scaleY = next.scale
            translationX = next.x
            translationY = next.y
        }
    }
}

/** Main pass, before the other video gestures and after child controls have first refusal. */
internal fun Modifier.readingZoomGestures(
    magnifier: PlayerMagnifier?,
    locked: Boolean,
    singleFingerPanEnabled: () -> Boolean,
): Modifier {
    if (magnifier == null || locked) return this
    return pointerInput(magnifier) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = true)
            var transforming = false
            do {
                val event = awaitPointerEvent()
                val pressed = event.changes.filter { it.pressed }
                if (pressed.isEmpty() || event.changes.any { it.isConsumed }) break
                if (pressed.size >= 2) {
                    transforming = true
                    val previousCentre = event.calculateCentroid(useCurrent = false)
                    if (previousCentre != Offset.Unspecified) {
                        magnifier.transform(event.calculateZoom(), previousCentre, event.calculatePan())
                    }
                } else {
                    val change = pressed.single()
                    if (!transforming && magnifier.isMagnified && singleFingerPanEnabled() &&
                        (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                    ) transforming = true
                    if (transforming && change.previousPressed) {
                        magnifier.transform(1f, change.previousPosition, change.position - change.previousPosition)
                    }
                }
                if (transforming) event.changes.forEach { it.consume() }
            } while (true)
        }
    }
}
