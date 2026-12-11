package com.ivor.ivormusic.ui.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoNavigationHistoryTest {
    private data class Origin(val id: String, val queueIndex: Int? = null, val file: String? = null)

    @Test
    fun `previous and next restore each visit including its playlist position and local file`() {
        val download = Origin("a", queueIndex = 3, file = "content://downloads/19")
        val home = Origin("b")
        val related = Origin("c")
        var history = VideoNavigationHistory<Origin>().leave(download).leave(home)

        assertEquals(home, history.back.last())
        history = history.stepBack(related)
        assertEquals(download, history.back.last())
        history = history.stepBack(home)
        assertNull(history.back.lastOrNull())
        assertEquals(home, history.forwardFrom(download, Origin::equals))
        history = history.stepForward(download)
        assertEquals(related, history.forwardFrom(home, Origin::equals))
        assertEquals(download, history.back.last())
    }

    @Test
    fun `a different selection replaces the forward route without forgetting recently played ids`() {
        val first = Origin("a")
        val second = Origin("b")
        val history = VideoNavigationHistory<Origin>()
            .played(first.id).leave(first).played(second.id)
            .stepBack(second).played(first.id)
            .leave(first).played("c")

        assertNull(history.forwardFrom(first, Origin::equals))
        assertEquals(first, history.back.last())
        assertEquals(setOf("a", "b", "c"), history.recentIds.toSet())
    }

    @Test
    fun `next at the restored playlist occurrence returns to the standalone video`() {
        val playlist = Origin("a", queueIndex = 2)
        val standalone = Origin("b")
        val history = VideoNavigationHistory<Origin>().leave(playlist).stepBack(standalone)

        assertEquals(standalone, history.forwardFrom(playlist, Origin::equals))
        assertNull(history.forwardFrom(playlist.copy(queueIndex = 1), Origin::equals))
        assertNull(history.clearForward().forwardFrom(playlist, Origin::equals))
    }

    @Test
    fun `next after leaving the first entry in a new playlist returns to that playlist`() {
        val oldPlaylist = Origin("x", queueIndex = 3)
        val newPlaylist = Origin("y", queueIndex = 0)
        var history = VideoNavigationHistory<Origin>().leave(oldPlaylist)
        assertEquals(oldPlaylist, history.back.last())
        history = history.stepBack(newPlaylist)
        assertEquals(newPlaylist, history.forwardFrom(oldPlaylist, Origin::equals))
        assertNull(history.forwardFrom(oldPlaylist.copy(queueIndex = 2), Origin::equals))
    }

    @Test
    fun `long sessions keep a bounded trail and retrying the current video adds no recent entry`() {
        val history = (1..100).fold(VideoNavigationHistory<Int>()) { trail, index ->
            trail.leave(index).played(index.toString())
        }
        assertEquals(64, history.back.size)
        assertEquals(64, history.recentIds.size)
        assertEquals(history, history.played("100"))
    }
}
