package com.ivor.ivormusic.remote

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
internal data class Transport(val position: Long, val playing: Boolean, val speed: Float)
internal fun Transport.frame(session: String) = JSONObject().put("action","sync").put("session",session)
    .put("position",position).put("playing",playing).put("speed",speed.toDouble())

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
        val volume = withContext(NonCancellable + Dispatchers.Main) { player.volume }
        var muted = false
        try {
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
                    Transport(player.currentPosition.coerceAtLeast(0),player.isPlaying,player.playbackParameters.speed)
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
            if (muted) withContext(NonCancellable + Dispatchers.Main) {
                if (player.volume == 0f) player.volume = volume
            }
        }
    }
}
