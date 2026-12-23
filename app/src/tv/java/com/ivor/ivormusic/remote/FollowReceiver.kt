package com.ivor.ivormusic.remote

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.view.KeyEvent
import androidx.media3.common.*
import androidx.media3.datasource.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.source.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import java.io.*
import java.net.Socket

// One independent connection per selected track. Seek/reopen retains the
// socket. No listening port on the phone and no web URLs on the receiver.
internal class TrackPipe(private val socket: Socket) : Closeable {
    val closed = CompletableDeferred<Unit>()
    private val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
    private val output = DataOutputStream(socket.getOutputStream())
    private val buffer = ByteArray(BLOCK)
    private var first = -1L
    private var size = 0
    var end = -1L
        private set

    @Synchronized
    fun read(at: Long, destination: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (end >= 0 && at >= end) return -1
        if (at < first || at >= first + size) {
            output.writeLong(at)
            output.flush()
            end = input.readLong()
            size = input.readInt()
            if (size !in 0..BLOCK || end !in -1..MAX_OFFSET) throw IOException("Invalid track response")
            if (size == 0) return -1
            input.readFully(buffer, 0, size)
            first = at
        }
        val start = (at - first).toInt()
        val count = minOf(length, size - start)
        buffer.copyInto(destination, offset, start, start + count)
        return count
    }

    override fun close() {
        closed.complete(Unit)
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private class TrackSource(private val pipe: TrackPipe) : BaseDataSource(true) {
    private var uri: Uri? = null
    private var at = 0L
    private var remaining = -1L
    override fun getUri() = uri
    override fun open(spec: DataSpec): Long {
        transferInitializing(spec)
        at = spec.position
        // Prime the block so extractors can build a length-aware seek map.
        pipe.read(at, ByteArray(1), 0, 1)
        remaining = when {
            spec.length >= 0 -> spec.length
            pipe.end >= 0 -> (pipe.end - at).coerceAtLeast(0)
            else -> -1L
        }
        uri = spec.uri
        transferStarted(spec)
        return remaining
    }
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val n = pipe.read(at, buffer, offset, if (remaining < 0) length else minOf(length.toLong(), remaining).toInt())
        if (n > 0) {
            at += n
            if (remaining >= 0) remaining -= n
            bytesTransferred(n)
        }
        return n
    }
    override fun close() {
        if (uri != null) {
            uri = null
            transferEnded()
        }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class FollowReceiver(private val context: Context, private val onStart: () -> Unit) {
    val player = MutableStateFlow<ExoPlayer?>(null)
    private val tasks = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private var timeout: Job? = null
    private var session = ""
    private var lastEnded = ""
    private val tracks = mutableMapOf<Int, TrackPipe>()
    private var pending = ""
    private var syncClock = PlaybackSync()

    private fun arm() {
        timeout?.cancel()
        timeout = tasks.launch { delay(8500); stop() }
    }

    fun stop() {
        timeout?.cancel()
        if (session.isNotEmpty()) lastEnded = session
        session = ""
        pending = ""
        tracks.values.forEach { it.close() }
        tracks.clear()
        val old = player.value
        player.value = null
        old?.release()
    }

    fun disconnect(id: String) { if (session == id) stop() }

    fun attach(id: String, index: Int, pipe: TrackPipe): Boolean {
        if (!id.matches(Regex("[a-zA-Z0-9_-]{43}"))) return false
        if (index == 0) {
            stop()
            session = id
            syncClock = PlaybackSync()
        } else if (index != 1 || session != id || tracks.containsKey(index)) return false
        tracks[index] = pipe
        arm()
        return true
    }

    private fun source(index: Int): MediaSource {
        val pipe = tracks.getValue(index)
        return ProgressiveMediaSource.Factory(DataSource.Factory { TrackSource(pipe) })
            .createMediaSource(MediaItem.fromUri("adios://phone/" + index))
    }

    fun sync(frame: JSONObject): JSONObject {
        fun reply(status: String) = JSONObject().put("status",status)
        val id = frame.optString("session")
        if (id.isEmpty() || id != session) return reply(if (id == lastEnded) "ended" else "lost")
        val pos = frame.optLong("position",0).coerceIn(0,604800000)
        val playing = frame.optBoolean("playing")
        val speed = frame.optDouble("speed",1.0).toFloat().let { if (it.isFinite()) it.coerceIn(.1f,8f) else 1f }
        val current = player.value
        val serial = if (frame.has("seekSerial")) frame.optLong("seekSerial") else null
        val action = syncClock.next(
            Transport(pos, playing, speed, serial),
            current?.currentPosition ?: pos,
            current?.playbackState == Player.STATE_READY,
            SystemClock.elapsedRealtime(),
        )
        if (current == null) {
            if (frame.optBoolean("audio") && 1 !in tracks) return reply("lost")
            onStart()
            val picture = source(0)
            val streams = if (1 in tracks) MergingMediaSource(true,picture,source(1)) else picture
            // The adios:// items arrive over Wi-Fi, even though they look
            // local. Reserve a few seconds before starting or resuming, and
            // bound memory when buffering a high bitrate stream on a stick.
            val buffer = DefaultLoadControl.Builder()
                .setBufferDurationsMs(20_000, 50_000, 2_500, 3_500)
                .setTargetBufferBytes(48 * 1024 * 1024)
                .setPrioritizeTimeOverSizeThresholds(false)
                .setBackBuffer(5_000, true)
                .build()
            val p = ExoPlayer.Builder(context).setLoadControl(buffer).build()
            player.value = p
            p.setAudioAttributes(AudioAttributes.DEFAULT,true)
            p.setMediaSource(streams,pos)
            p.setPlaybackSpeed(speed)
            p.prepare()
            p.playWhenReady = playing
        } else {
            if (current.playerError != null) { stop(); return reply("error") }
            if (action.seek) current.seekTo(pos)
            if (current.playbackParameters.speed != action.speed) current.setPlaybackSpeed(action.speed)
            if (playing != current.playWhenReady) current.playWhenReady = playing
        }
        arm()
        val key = pending
        pending = ""
        return reply("ok").put("ready",player.value?.playbackState == Player.STATE_READY).put("key",key)
    }

    fun handle(event: KeyEvent): Boolean {
        if (player.value == null) return false
        val key = when (event.keyCode) {
            KeyEvent.KEYCODE_BACK -> "exit"
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> "toggle"
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> "back"
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> "ahead"
            else -> return false
        }
        if (event.action == KeyEvent.ACTION_UP) {
            if (key == "exit") stop() else pending = key
        }
        return true
    }
}
