package com.ivor.ivormusic.tv

import com.ivor.ivormusic.remote.*
import com.ivor.ivormusic.data.UpdateRepository
import com.ivor.ivormusic.data.UpdateResult
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.*
import java.net.*
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

class LinkedPlaybackTest {
    @Test fun separateTrackOffsetsAndRandomSeeks() {
        val bytes = ByteArray(BLOCK + 19) { (it % 239).toByte() }
        ServerSocket(0,1,InetAddress.getLoopbackAddress()).use { listener ->
            val server = FutureTask {
                listener.accept().use { peer ->
                    val input = DataInputStream(peer.getInputStream())
                    val out = DataOutputStream(peer.getOutputStream())
                    for (expected in listOf(0, BLOCK, 11)) {
                        assertEquals(expected.toLong(),input.readLong())
                        val size = minOf(BLOCK, bytes.size - expected)
                        out.writeLong(bytes.size.toLong())
                        out.writeInt(size)
                        out.write(bytes,expected,size)
                        out.flush()
                    }
                }
            }
            Thread(server).apply { isDaemon = true }.start()
            Socket(listener.inetAddress,listener.localPort).use { socket ->
                socket.soTimeout = 4000
                val pipe = TrackPipe(socket)
                val buffer = ByteArray(101)
                fun checkBlock(pos: Int, length: Int) {
                    assertEquals(length,pipe.read(pos.toLong(),buffer,1,100))
                    assertArrayEquals(bytes.copyOfRange(pos,pos+length), buffer.copyOfRange(1,1+length))
                }
                checkBlock(0,100)
                checkBlock(77,100)
                checkBlock(BLOCK-10,10)
                checkBlock(BLOCK,19)
                assertEquals(-1,pipe.read(bytes.size.toLong(),buffer,0,1))
                checkBlock(11,100)
                pipe.close()
                assertTrue(pipe.closed.isCompleted)
            }
            server.get(5,TimeUnit.SECONDS)
        }
    }

    @Test fun transportIsAbsoluteAndContainsNoCredentialsOrStreamUrl() {
        val frame = Transport(2525,false,1.5f).frame("session")
        assertEquals(2525,frame.getLong("position"))
        assertFalse(frame.getBoolean("playing"))
        assertEquals(1.5,frame.getDouble("speed"),0.0)
        assertFalse(frame.has("url") || frame.has("cookie"))
    }

    @Test fun bufferingGraceDoesNotSwallowPauseOrStartPlayback() {
        val intent = PlaybackIntent()
        assertFalse(intent.playing(0, false, true))
        assertTrue(intent.playing(300, true, false))
        assertTrue(intent.playing(600, false, true))
        assertFalse(intent.playing(1200, false, true))
        assertTrue(intent.playing(1500, true, false))
        assertFalse(intent.playing(1800, false, false))
        assertFalse(intent.playing(1900, false, true))
    }

    @Test fun delayedFramesAndBufferingNeverRewindTheTv() {
        for (serial in listOf(null, 0L)) {
            val sync = PlaybackSync()
            sync.next(Transport(1000, true, 1f, serial), 1000, true, 0)
            // A delayed sample used to move the TV back two seconds.
            val delayed = sync.next(Transport(1300, true, 1f, serial), 3300, true, 2300)
            assertEquals(PlaybackSync.Action(false, 1f), delayed)
            assertFalse(sync.next(Transport(1300, false, 1f, serial), 3600, true, 2600).seek)
            assertFalse(sync.next(Transport(1300, false, 1f, serial), 3600, false, 4000).seek)
        }
    }

    @Test fun seekSerialAppliesSmallSeeksOnceEvenDuringBuffering() {
        val sync = PlaybackSync()
        val start = Transport(1000, false, 1f, 0L)
        val seek = start.copy(position = 900, seekSerial = 1)
        assertEquals(1L, seek.frame("session").getLong("seekSerial"))
        assertFalse(sync.next(start, 1000, true, 0).seek)
        assertTrue(sync.next(seek, 1000, false, 300).seek)
        assertFalse(sync.next(seek, 1000, false, 600).seek)
        assertTrue(sync.next(seek.copy(position = 950, seekSerial = 2), 900, true, 900).seek)
    }

    @Test fun softCorrectionWaitsForPersistentDriftAndRestoresSpeed() {
        val sync = PlaybackSync()
        fun update(now: Long, drift: Long) =
            sync.next(Transport(now, true, 1f, 0), now - drift, true, now)
        assertEquals(PlaybackSync.Action(false, 1f), update(3000, -2000))
        assertEquals(PlaybackSync.Action(false, .975f), update(4500, -2000))
        assertEquals(PlaybackSync.Action(false, 1f), update(4800, -70))
        assertEquals(PlaybackSync.Action(false, 1f), update(5100, 2000))
        assertEquals(PlaybackSync.Action(false, 1.025f), update(6600, 2000))
        assertFalse(update(7000, 5000).seek)
        assertTrue(update(9200, 5000).seek)
        assertFalse(update(9500, 5000).seek)
        assertFalse(update(12000, 5000).seek)
    }

    @Test fun olderPhonesStillSeekInEitherDirection() {
        val sync = PlaybackSync()
        sync.next(Transport(10000, true, 1f), 10000, true, 0)
        assertTrue(sync.next(Transport(2000, true, 1f), 10300, true, 300).seek)
        assertTrue(sync.next(Transport(28000, true, 1f), 2300, true, 600).seek)
    }

    private fun release(tag: String,vararg names: String): JSONObject {
        val assets = JSONArray()
        for (name in names) assets.put(JSONObject().put("name",name).put("size",123)
            .put("browser_download_url","https://github.com/smartdevuk/ADiOS/releases/download/$tag/$name"))
        return JSONObject().put("tag_name",tag).put("assets",assets)
    }

    @Test fun updatesUseTheCorrectAppEvenOnMixedOrTvOnlyReleases() {
        val releases = JSONArray().put(release("tv-v1.9","ADiOS-TV-1.9.apk"))
            .put(release("v1.6","ADiOS-1.6-arm64.apk","ADiOS-TV-1.10.apk"))
            .put(release("v9.9","ADiOS-9.9-arm64.apk").put("prerelease",true))
            .put(release("v9.8","ADiOS-TV-9.8.apk").put("draft",true))
        val repo = UpdateRepository()
        val tv = repo.selectUpdate(releases,"1.9",true) as UpdateResult.UpdateAvailable
        val phone = repo.selectUpdate(releases,"1.5",false) as UpdateResult.UpdateAvailable
        assertEquals("ADiOS-TV-1.10.apk",tv.apkAssets.single().name)
        assertEquals("ADiOS-1.6-arm64.apk",phone.apkAssets.single().name)
        assertTrue(repo.selectUpdate(releases,"1.10",true) is UpdateResult.UpToDate)
    }

    @Test fun noOffsiteOrWrongPlatformUpdate() {
        val bad = release("v2.0","ADiOS-TV-2.0.apk")
        bad.getJSONArray("assets").getJSONObject(0).put("browser_download_url","https://example.org/test.apk")
        val releases = JSONArray().put(bad).put(release("v3.0","ADiOS-3.0-arm64.apk"))
        assertTrue(UpdateRepository().selectUpdate(releases,"1.0",true) is UpdateResult.NoReleases)
    }
}
