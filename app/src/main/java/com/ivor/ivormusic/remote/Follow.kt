package com.ivor.ivormusic.remote

import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Socket

internal const val BLOCK = 128 * 1024
internal const val MAX_OFFSET = 1L shl 40
internal data class FollowMedia(val video: MediaItem, val audio: MediaItem?, val factory: DataSource.Factory)
internal data class FollowTarget(val endpoint: Endpoint, val pin: String, val token: String)
internal data class Transport(
    val position: Long,
    val playing: Boolean,
    val speed: Float,
    val seekSerial: Long? = null, // absent on ADiOS 1.5
)
internal fun Transport.frame(session: String) = JSONObject().put("action","sync").put("session",session)
    .put("position",position).put("playing",playing).put("speed",speed.toDouble())
    .put("seekSerial", seekSerial)

// A phone can rebuffer while the TV still has playable media. Ride through
// short stalls, but never defer an actual pause or audio focus interruption.
internal class PlaybackIntent {
    private var lastPlayingAt: Long? = null

    fun playing(now: Long, active: Boolean, waitingForData: Boolean): Boolean {
        if (active) lastPlayingAt = now
        else if (!waitingForData) lastPlayingAt = null
        return active || lastPlayingAt?.let { now - it < 900 } == true
    }
}

// Only the current player's selected tracks can be read. The TV supplies no URI,
// cache key, cookie or HTTP header. The pinned connection is initiated by the phone.
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun supply(socket: Socket, item: MediaItem, factory: DataSource.Factory) {
    val input = DataInputStream(socket.getInputStream())
    val out = DataOutputStream(socket.getOutputStream())
    val track = requireNotNull(item.localConfiguration)
    require(track.uri.scheme == "https")
    val buffer = ByteArray(BLOCK)
    var next = -1L
    var end = -1L
    var source: DataSource? = null
    try {
        while (!socket.isClosed) {
            val position = input.readLong()
            require(position in 0..MAX_OFFSET)
            if (position != next) {
                source?.close()
                val reader = factory.createDataSource()
                source = reader
                val length = reader.open(DataSpec.Builder().setUri(track.uri)
                    .setKey(track.customCacheKey).setPosition(position).build())
                end = if (length < 0) -1L else position + length
                next = position
            }
            var count = 0
            val reader = requireNotNull(source)
            while (count < BLOCK && (end < 0 || next < end)) {
                val n = reader.read(buffer, count, BLOCK - count)
                if (n <= 0) break
                count += n
                next += n
            }
            out.writeLong(end)
            out.writeInt(count)
            out.write(buffer, 0, count)
            out.flush()
        }
    } finally {
        source?.close()
    }
}

internal class FollowSession(
    private val destination: FollowTarget,
    private val media: FollowMedia,
    private val player: Player,
    private val report: (String) -> Unit
) {
    private val id = newToken()
    private fun connect() = RemoteConnection(destination.endpoint, destination.pin)
    private fun auth(frame: JSONObject) = frame.put("token", destination.token)
    private fun track(index: Int) = connect().also { connection ->
        try {
            val result = connection.exchange(auth(JSONObject().put("action","track")
                .put("session",id).put("index",index)))
            check(result.optString("status") == "ok") { "Update ADiOS TV to use linked playback." }
            connection.socket.soTimeout = 0
        } catch (e: Exception) {
            connection.close()
            throw e
        }
    }

    // Own all three sockets as a unit. Even a blocked media read must not
    // prevent a video change, Back or unlink from ending the control session.
    suspend fun run() = withContext(Dispatchers.IO) {
        val video = track(0)
        var audio: RemoteConnection? = null
        var control: RemoteConnection? = null
        val workers = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val intent = PlaybackIntent()
        var seekSerial = 0L // read and written only on the player thread
        val listener = object : Player.Listener {
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK ||
                    reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT ||
                    reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION
                ) seekSerial++
            }
        }
        var volume = 1f
        var muted = false
        try {
            withContext(Dispatchers.Main) {
                volume = player.volume
                player.addListener(listener)
            }
            fun serve(pipe: RemoteConnection, item: MediaItem) {
                workers.launch { pipe.use { runCatching { supply(it.socket, item, media.factory) } } }
            }
            serve(video, media.video)
            media.audio?.let { item ->
                val pipe = track(1)
                audio = pipe
                serve(pipe, item)
            }
            val link = connect()
            control = link
            while (isActive) {
                val state = withContext(Dispatchers.Main) {
                    val waiting = player.playWhenReady && player.playbackState == Player.STATE_BUFFERING &&
                        player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE
                    Transport(
                        player.currentPosition.coerceAtLeast(0),
                        intent.playing(SystemClock.elapsedRealtime(), player.isPlaying, waiting),
                        player.playbackParameters.speed,
                        seekSerial,
                    )
                }
                val response = link.exchange(auth(state.frame(id).put("audio", audio != null)))
                if (response.optString("status") == "ended") {
                    withContext(Dispatchers.Main) { report("Disconnected on TV") }
                    break
                }
                if (response.optString("status") != "ok") throw java.io.IOException("TV playback failed")
                withContext(Dispatchers.Main) {
                    if (response.optBoolean("ready") && !muted) {
                        player.volume = 0f
                        muted = true
                        report("Playing on TV")
                    }
                    when (response.optString("key")) {
                        "toggle" -> if (player.playWhenReady) player.pause() else player.play()
                        "back" -> player.seekBack()
                        "ahead" -> player.seekForward()
                    }
                }
                delay(300)
            }
        } finally {
            control?.close()
            video.close()
            audio?.close()
            workers.cancel()
            withContext(NonCancellable + Dispatchers.Main) {
                player.removeListener(listener)
                if (muted && player.volume == 0f) player.volume = volume
            }
        }
    }
}
