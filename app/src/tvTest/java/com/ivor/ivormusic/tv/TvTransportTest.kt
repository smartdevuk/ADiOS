package com.ivor.ivormusic.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvTransportTest {
    @Test fun downEntersPlayAndUpRestoresSeeking() {
        for (start in listOf(TvTransport.Hidden, TvTransport.Timeline)) {
            assertTrue(start.onPicture)
            assertEquals(TvTransport.Play, start.vertical(down = true))
        }
        assertFalse(TvTransport.Next.onPicture)
        assertEquals(TvTransport.Next, TvTransport.Next.vertical(down = true))
        assertEquals(TvTransport.Timeline, TvTransport.Next.vertical(down = false))
    }

    @Test fun horizontalNavigationSkipsAbsentActionsAndStopsAtEdges() {
        val actions = listOf(TvTransport.Play, TvTransport.Captions, TvTransport.Settings)
        assertEquals(TvTransport.Captions, TvTransport.Play.horizontal(actions, forward = true))
        assertEquals(TvTransport.Play, TvTransport.Captions.horizontal(actions, forward = false))
        assertEquals(TvTransport.Play, TvTransport.Play.horizontal(actions, forward = false))
        assertEquals(TvTransport.Settings, TvTransport.Settings.horizontal(actions, forward = true))
        assertEquals(TvTransport.Play, TvTransport.Next.horizontal(actions, forward = true))
    }

    @Test fun seekingAcceleratesOnHoldAndStaysWithinTheVideo() {
        assertEquals(90_000L, tvSeekTarget(100_000, 400_000, forward = false, heldMs = 0))
        assertEquals(130_000L, tvSeekTarget(100_000, 400_000, forward = true, heldMs = 2_500))
        assertEquals(160_000L, tvSeekTarget(100_000, 400_000, forward = true, heldMs = 4_000))
        assertEquals(0L, tvSeekTarget(5_000, 60_000, forward = false, heldMs = 0))
        assertEquals(60_000L, tvSeekTarget(55_000, 60_000, forward = true, heldMs = 0))
    }
}
