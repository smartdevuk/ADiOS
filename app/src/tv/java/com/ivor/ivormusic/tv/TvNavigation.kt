package com.ivor.ivormusic.tv

internal enum class TvPage(val label: String) {
    HOME("Home"), SEARCH("Search"), FOLLOWING("Following"), HISTORY("History"), LINK("Link phone")
}

internal enum class TvDirection { UP, DOWN, LEFT, RIGHT }
internal enum class TvArea { MENU, HEADER, CONTENT }

/** The desired column survives a trip through a short last row. */
internal data class TvCursor(
    val area: TvArea = TvArea.CONTENT,
    val index: Int = 0,
    val preferredColumn: Int = 0,
) {
    fun move(direction: TvDirection, count: Int, columns: Int, hasHeaderAction: Boolean): TvCursor {
        if (area == TvArea.MENU) return this
        if (area == TvArea.HEADER) return when (direction) {
            TvDirection.LEFT -> copy(area = TvArea.MENU)
            TvDirection.DOWN -> copy(area = TvArea.CONTENT)
            else -> this
        }
        if (count == 0) return when (direction) {
            TvDirection.LEFT -> copy(area = TvArea.MENU)
            TvDirection.UP -> if (hasHeaderAction) copy(area = TvArea.HEADER) else this
            else -> this
        }
        val column = index % columns
        val rowStart = index - column
        return when (direction) {
            TvDirection.LEFT -> if (column == 0) copy(area = TvArea.MENU)
                else copy(index = index - 1, preferredColumn = column - 1)
            TvDirection.RIGHT -> if (column == columns - 1 || index == count - 1) this
                else copy(index = index + 1, preferredColumn = column + 1)
            TvDirection.UP -> when {
                rowStart > 0 -> copy(index = rowStart - columns + preferredColumn)
                hasHeaderAction -> copy(area = TvArea.HEADER)
                else -> this
            }
            TvDirection.DOWN -> if (rowStart + columns >= count) this
                else copy(index = minOf(count - 1, rowStart + columns + preferredColumn))
        }
    }

    /** Focus follows a video when History reorders or a channel disappears. */
    fun resolveIndex(found: Int, count: Int, columns: Int): TvCursor {
        val target = if (found >= 0) found else index.coerceAtMost((count - 1).coerceAtLeast(0))
        return if (index == target) this else copy(index = target, preferredColumn = target % columns)
    }
}
