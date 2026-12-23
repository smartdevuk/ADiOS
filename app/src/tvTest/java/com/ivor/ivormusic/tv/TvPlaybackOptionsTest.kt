package com.ivor.ivormusic.tv

import android.view.KeyEvent
import org.junit.Assert.*
import org.junit.Test

class TvPlaybackOptionsTest {
    private val id = "aB_-0123456"

    @Test fun onlyOnlineYoutubeItemsCanBeOpened() {
        assertNull(youtubeOptions(id, 0, true))
        listOf("file:///abc", "short", id + "&t=1", "<script>", "x'abcdefghi").forEach {
            assertNull(youtubeOptions(it, 0, false))
        }
    }

    @Test fun alternativesResumeAtSameWholeSecond() {
        val item = checkNotNull(youtubeOptions(id, 45123, false))
        assertEquals("https://www.youtube.com/watch?v=aB_-0123456&t=45s", item.watchUrl)
        val page = youtubePage(item, "https://uk.smartdev.adios.tv")
        assertTrue("start:45," in page)
        assertTrue("origin:'https://uk.smartdev.adios.tv'" in page)
        assertEquals(0L, youtubeOptions(id, Long.MIN_VALUE, false)?.seconds)
    }

    @Test fun remoteKeysLeaveBackAndHomeToTheHost() {
        assertNull(embedCommand(KeyEvent.KEYCODE_BACK))
        assertNull(embedCommand(KeyEvent.KEYCODE_HOME))
        assertEquals("toggle", embedCommand(KeyEvent.KEYCODE_DPAD_CENTER))
        assertEquals("forward", embedCommand(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertEquals("rewind", embedCommand(KeyEvent.KEYCODE_MEDIA_REWIND))
        assertEquals("pause", embedCommand(KeyEvent.KEYCODE_MEDIA_PAUSE))
    }
}
