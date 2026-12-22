package com.ivor.ivormusic.tv

/** Left and right seek on the picture, and move between buttons below it. */
internal enum class TvTransport {
    Hidden, Timeline, Previous, Play, Next, Follow, Chapters, Captions, Settings;

    val onPicture get() = this == Hidden || this == Timeline

    fun vertical(down: Boolean): TvTransport = when {
        !down -> Timeline
        onPicture -> Play
        else -> this
    }

    fun horizontal(buttons: List<TvTransport>, forward: Boolean): TvTransport {
        val index = buttons.indexOf(this)
        if (index < 0) return Play
        return buttons.getOrNull(if (forward) index + 1 else index - 1) ?: this
    }
}

/** A long press covers more of the video than individual ten-second taps. */
internal fun tvSeekTarget(positionMs: Long, durationMs: Long, forward: Boolean, heldMs: Long): Long {
    val step = when {
        heldMs >= 4_000 -> 60_000L
        heldMs >= 2_000 -> 30_000L
        else -> 10_000L
    }
    return (positionMs + if (forward) step else -step).coerceIn(0L, durationMs.coerceAtLeast(0L))
}
