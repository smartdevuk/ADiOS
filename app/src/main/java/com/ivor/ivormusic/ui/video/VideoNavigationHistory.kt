package com.ivor.ivormusic.ui.video

/**
 * In-memory navigation between playback origins. A playlist keeps its own index.
 * Each entry here carries the origin to restore when leaving or returning to it.
 */
internal data class VideoNavigationHistory<T>(
    val back: List<T> = emptyList(),
    private val forward: List<ReturnVisit<T>> = emptyList(),
    val recentIds: List<String> = emptyList(),
) {
    data class ReturnVisit<T>(val from: T, val to: T)

    fun leave(current: T) = copy(back = push(back, current), forward = emptyList())

    fun stepBack(current: T) =
        copy(back = back.dropLast(1), forward = push(forward, ReturnVisit(back.last(), current)))

    fun forwardFrom(current: T, sameOrigin: (T, T) -> Boolean): T? =
        forward.lastOrNull()?.takeIf { sameOrigin(it.from, current) }?.to

    fun stepForward(current: T) =
        copy(back = push(back, current), forward = forward.dropLast(1))

    fun clearForward() = if (forward.isEmpty()) this else copy(forward = emptyList())

    fun played(id: String) =
        if (recentIds.lastOrNull() == id) this else copy(recentIds = push(recentIds, id))

    private fun <V> push(items: List<V>, item: V): List<V> =
        items.takeLast(63) + item
}
