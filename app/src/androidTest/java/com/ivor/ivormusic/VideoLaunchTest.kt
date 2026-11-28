package com.ivor.ivormusic

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ivor.ivormusic.data.StartMode
import com.ivor.ivormusic.data.StartTab
import com.ivor.ivormusic.data.YouTubeLinkParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VideoLaunchTest {
    @Test
    fun normalLaunchDefaultsToVideoHomeAndHonoursSavedChoices() {
        assertEquals(StartMode.VIDEO, StartMode.fromId(null))
        assertEquals(StartTab.HOME, StartTab.fromId(null))
        for (mode in StartMode.entries) assertEquals(mode, StartMode.fromId(mode.id))
        for (tab in StartTab.entries) assertEquals(tab, StartTab.fromId(tab.id))
    }

    @Test
    fun sharedShortKeepsItsViewerAndVideoId() {
        val shared = requireNotNull(YouTubeLinkParser.parseFromSharedText(
            "Watch this https://m.youtube.com/shorts/AAAAAAAAAAA?si=123"
        ))
        assertEquals("AAAAAAAAAAA", shared.videoId)
        assertTrue(shared.isShortsLink)
        assertFalse(shared.isMusicLink)
    }

    @Test
    fun ordinaryWatchShortenedAndMusicLinksKeepTheirPlayers() {
        for (link in listOf("https://www.youtube.com/watch?v=AAAAAAAAAAA", "https://youtu.be/AAAAAAAAAAA")) {
            val parsed = requireNotNull(YouTubeLinkParser.parse(link))
            assertEquals("AAAAAAAAAAA", parsed.videoId)
            assertFalse(parsed.isShortsLink)
            assertFalse(parsed.isMusicLink)
        }
        val music = requireNotNull(YouTubeLinkParser.parse("https://music.youtube.com/watch?v=AAAAAAAAAAA"))
        assertTrue(music.isMusicLink)
        assertFalse(music.isShortsLink)
    }
}
