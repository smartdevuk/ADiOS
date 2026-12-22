package com.ivor.ivormusic.remote

import android.view.KeyEvent
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

internal const val SERVICE_TYPE = "_adiostv._tcp."
internal const val DEFAULT_PORT = 38522
internal const val CODE_LIFETIME_MS = 120_000L
internal val random = SecureRandom()

internal data class Endpoint(val ip: Inet4Address, val port: Int) {
    override fun toString() = "${ip.hostAddress}:$port"

    companion object {
        // Never connect to arbitrary hostnames, public addresses or loopback.
        fun parse(address: String): Endpoint? {
            val value = address.trim()
            val parts = value.substringBefore(':').split('.')
            if (parts.size != 4 || parts.any { it.length !in 1..3 || !it.all { c -> c in '0'..'9' } || it.toInt() > 255 }) return null
            val ip = InetAddress.getByAddress(parts.map { it.toInt().toByte() }.toByteArray()) as Inet4Address
            val port = value.substringAfter(':', DEFAULT_PORT.toString()).toIntOrNull() ?: return null
            if (!ip.isSiteLocalAddress || port !in 1024..65535) return null
            return Endpoint(ip, port)
        }
    }
}

internal sealed interface RemoteCommand {
    data class Key(val keyCode: Int) : RemoteCommand
    data class Video(val videoId: String, val title: String, val channelName: String, val positionMs: Long) : RemoteCommand
    data class Search(val query: String) : RemoteCommand
}

private val remoteKeys = setOf(
    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
    KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_MENU,
    KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_REWIND,
    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_NEXT,
)

internal val youtubeId = Regex("[a-zA-Z0-9_-]{11}")
internal val pairCode = Regex("[0-9]{6}")

internal fun decodeCommand(request: JSONObject): RemoteCommand? = when (request.optString("action")) {
    "key" -> request.optInt("key").takeIf { it in remoteKeys }?.let { RemoteCommand.Key(it) }
    "search" -> request.optString("query").trim().takeIf { it.length in 1..240 }?.let { RemoteCommand.Search(it) }
    "video" -> request.optString("id").takeIf(youtubeId::matches)?.let {
        RemoteCommand.Video(
            it, request.optString("title").trim().take(240).ifEmpty { "YouTube video" },
            request.optString("channel").trim().take(120), request.optLong("position", 0L).coerceIn(0, 604_800_000L)
        )
    }
    else -> null
}

// A pair request is valid only while the TV is displaying this code.
// Limited retries and monotonic time prevent stale codes from being reused.
internal class PairWindow(val code: String, val opened: Long) {
    private var attempts = 5
    fun active(now: Long) = attempts > 0 && now - opened in 0 until CODE_LIFETIME_MS
    fun accept(candidate: String, now: Long): Boolean {
        if (!active(now)) return false
        attempts--
        if (!MessageDigest.isEqual(candidate.toByteArray(), code.toByteArray())) return false
        attempts = 0
        return true
    }
}

internal fun fingerprint(bytes: ByteArray): String =
    Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(bytes))

internal fun newToken(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(random::nextBytes))

// A frame is length-prefixed and carries exactly one request or response.
internal fun Socket.sendFrame(frame: JSONObject) {
    val bytes = frame.toString().toByteArray()
    require(bytes.size in 1..4096)
    DataOutputStream(getOutputStream()).run { writeShort(bytes.size); write(bytes); flush() }
}

internal fun Socket.readFrame(): JSONObject {
    val input = DataInputStream(getInputStream())
    val size = input.readUnsignedShort()
    require(size in 1..4096)
    val bytes = ByteArray(size)
    input.readFully(bytes)
    return JSONObject(String(bytes, Charsets.UTF_8))
}
