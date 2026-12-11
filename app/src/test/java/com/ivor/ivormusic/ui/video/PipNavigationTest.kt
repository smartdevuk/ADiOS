package com.ivor.ivormusic.ui.video

import org.junit.Assert.assertEquals
import org.junit.Test

class PipNavigationTest {
    @Test
    fun `first standalone video can restart or play its recommendation`() {
        assertEquals(
            PipTransport.Videos(hasPrevious = true, hasNext = true, restart = true),
            pipTransport(hasQueue = false, hasPrevious = false, hasNext = true, isLive = false, seekOnly = false),
        )
    }

    @Test
    fun `last standalone video keeps its history button`() {
        assertEquals(
            PipTransport.Videos(hasPrevious = true, hasNext = false, restart = false),
            pipTransport(hasQueue = false, hasPrevious = true, hasNext = false, isLive = false, seekOnly = false),
        )
    }

    @Test
    fun `seek preference wins even in a playlist`() {
        assertEquals(
            PipTransport.Seek,
            pipTransport(hasQueue = true, hasPrevious = true, hasNext = true, isLive = false, seekOnly = true),
        )
    }
}
