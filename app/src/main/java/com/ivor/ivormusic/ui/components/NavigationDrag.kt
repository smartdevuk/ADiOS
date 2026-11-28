package com.ivor.ivormusic.ui.components

import kotlin.math.abs

/** Distances are relative to the first touch, in the navigation control's axes. */
internal class NavigationDrag(private val touchSlop: Float) {
    enum class Axis { Undecided, Along, Across }

    var axis = Axis.Undecided
        private set

    fun update(along: Float, across: Float): Axis {
        val forward = abs(along)
        val sideways = abs(across)
        if (axis != Axis.Across && maxOf(forward, sideways) > touchSlop) {
            // Once the user starts to scroll the feed, a sideways finish to
            // that same stroke must never turn it back into tab navigation.
            axis = if (forward >= 2f * sideways) Axis.Along else Axis.Across
        }
        return axis
    }
}
