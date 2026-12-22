package com.ivor.ivormusic.remote

import android.view.KeyEvent
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.DataOutputStream
import java.net.ServerSocket
import java.net.Socket

class RemoteProtocolTest {
    @Test fun codeExpiresEvenIfTheScreenHasNotRefreshed() {
        val pairing = PairWindow("031625", 10L)
        assertFalse(pairing.accept("031625", 10 + CODE_LIFETIME_MS))
        assertFalse(pairing.active(9))
    }

    @Test fun codesAreSingleUseAndLockedAfterFiveBadAttempts() {
        val pairing = PairWindow("012345", 50)
        assertFalse(pairing.accept("12345", 51))
        assertTrue(pairing.accept("012345", 52))
        assertFalse(pairing.accept("012345", 53))
        val next = PairWindow("324518", 60)
        repeat(5) { assertFalse(next.accept("111111", 70)) }
        assertFalse(next.accept("324518", 80))
    }

    @Test fun onlyNumericPrivateAddressesAreAccepted() {
        assertEquals("192.168.1.5:38522", Endpoint.parse("192.168.1.5")?.toString())
        assertEquals("10.0.2.15:38523", Endpoint.parse("10.0.2.15:38523")?.toString())
        assertNotNull(Endpoint.parse("172.31.0.12"))
        listOf("", "localhost", "8.8.8.8", "172.32.0.1", "192.168.256.2", "192.168.1", "127.0.0.1",
            "10.1.1.3:80", "10.1.1.3:65536", "10.1.1.3:invalid", "https://10.0.0.1").forEach {
            assertNull(it, Endpoint.parse(it))
        }
    }

    @Test fun onlySupportedRemoteKeysAreDispatched() {
        fun key(code: Int) = decodeCommand(JSONObject().put("action", "key").put("key", code))
        assertEquals(RemoteCommand.Key(KeyEvent.KEYCODE_MENU), key(KeyEvent.KEYCODE_MENU))
        assertNull(key(KeyEvent.KEYCODE_HOME))
        assertNull(key(KeyEvent.KEYCODE_POWER))
        assertNull(decodeCommand(JSONObject().put("action", "launch")))
    }

    @Test fun phoneSendsAYouTubeIdAndPlaybackPositionWithoutStreamUrls() {
        val request = JSONObject().put("action", "video").put("id", "abc_xyz-123").put("position", 41230L)
            .put("title", "Song").put("channel", "Artist")
        assertEquals(RemoteCommand.Video("abc_xyz-123", "Song", "Artist", 41230), decodeCommand(request))
        assertNull(decodeCommand(request.put("id", "file:///video.mp4")))
        assertNull(decodeCommand(request.put("id", "https://example.com")))
    }

    @Test fun searchIsTrimmedAndEmptyRequestsAreRejected() {
        val request = JSONObject().put("action", "search")
        assertNull(decodeCommand(request.put("query", " ")))
        assertEquals(RemoteCommand.Search("live music"), decodeCommand(request.put("query", " live music ")))
    }

    @Test fun framesRoundTripUnicodeAndRejectOversizedInputBeforeAllocation() {
        ServerSocket(0).use { server ->
            Socket("127.0.0.1",server.localPort).use { sender ->
                server.accept().use { receiver ->
                    receiver.soTimeout = 1000
                    sender.sendFrame(JSONObject().put("query", "Björk 🎶"))
                    assertEquals("Björk 🎶", receiver.readFrame().getString("query"))
                    DataOutputStream(sender.getOutputStream()).writeShort(5000)
                    assertThrows(IllegalArgumentException::class.java) { receiver.readFrame() }
                }
            }
        }
    }
}
