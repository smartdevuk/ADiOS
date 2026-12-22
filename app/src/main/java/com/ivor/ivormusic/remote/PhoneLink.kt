package com.ivor.ivormusic.remote

import android.content.Context
import android.os.SystemClock
import android.util.AtomicFile
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import java.io.File
import javax.net.ssl.SSLHandshakeException

internal data class PhoneLinkState(
    val following: Boolean = false,
    val linked: Boolean = false,
    val address: String = "",
    val devices: List<NearbyTv> = emptyList(),
    val busy: Boolean = false,
    val message: String = "",
)

/** The UI can be reopened without starting another command queue or losing the link. */
internal class PhoneLink private constructor(app: Context) {
    companion object {
        @Volatile private var shared: PhoneLink? = null
        fun get(context: Context): PhoneLink = shared ?: synchronized(this) {
            shared ?: PhoneLink(context.applicationContext).also { shared = it }
        }
    }

    private data class Link(val endpoint: Endpoint, val identity: String, val token: String)
    private val file = AtomicFile(File(app.noBackupFilesDir, "adios-tv-link"))
    private val ui = MutableStateFlow(PhoneLinkState())
    val state = ui.asStateFlow()
    private val discovery = TvDiscovery(app) { devices -> ui.update { it.copy(devices = devices) } }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val actions = Channel<() -> Unit>(capacity = 24)
    @Volatile private var saved: Link? = null
    private var connection: RemoteConnection? = null
    private var lastUse = 0L

    init {
        scope.launch {
            saved = runCatching {
                val data = JSONObject(String(file.readFully(), Charsets.UTF_8))
                Link(requireNotNull(Endpoint.parse(data.getString("address"))), data.getString("id"), data.getString("token"))
            }.getOrNull()
            status("")
            for (action in actions) {
                try {
                    action()
                } catch (e: Exception) {
                    disconnect()
                    status(if (e is SSLHandshakeException) "Couldn’t verify this TV. Check its address and link again."
                        else "Can’t reach the TV. Open ADiOS TV on the same Wi-Fi and try again.")
                }
            }
        }
    }

    fun discover() = discovery.start()
    fun stopDiscovery() {
        discovery.stop()
        actions.trySend { disconnect() }
    }

    private fun status(message: String) {
        ui.update { it.copy(linked = saved != null, address = saved?.endpoint?.toString().orEmpty(),
            busy = false, message = message) }
    }

    private fun disconnect() {
        connection?.close()
        connection = null
    }

    private fun save(link: Link) {
        val stream = file.startWrite()
        try {
            val data = JSONObject().put("address", link.endpoint.toString()).put("id", link.identity).put("token", link.token)
            stream.write(data.toString().toByteArray())
            file.finishWrite(stream)
            saved = link
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
    }

    private val active = MutableStateFlow<FollowTarget?>(null)
    val target = active.asStateFlow()

    fun follow() {
        val tv = saved ?: return
        val endpoint = ui.value.devices.firstOrNull { it.identity == tv.identity }?.address
            ?.let(Endpoint::parse) ?: tv.endpoint
        active.value = FollowTarget(endpoint, tv.identity, tv.token)
        ui.update { it.copy(following = true, message = "Open a video on your phone to watch on TV.") }
    }

    fun stopFollowing(reason: String = "Playing on this phone") {
        active.value = null
        ui.update { it.copy(following = false, message = reason) }
    }

    fun feedback(message: String) { ui.update { it.copy(message = message) } }

    fun forget() {
        stopFollowing()
        actions.trySend {
            disconnect()
            file.delete()
            saved = null
            status("TV forgotten on this phone.")
        }
    }

    fun pair(address: String, code: String) {
        val target = Endpoint.parse(address)
        if (target == null || !pairCode.matches(code)) {
            ui.update { it.copy(message = "Choose a TV or enter its local address and six-digit code.") }
            return
        }
        val advertised = ui.value.devices.firstOrNull { it.address == target.toString() }?.identity
        ui.update { it.copy(busy = true, message = "Linking…") }
        if (!actions.trySend {
            disconnect()
            val session = RemoteConnection(target, null, advertised)
            connection = session
            val reply = session.exchange(JSONObject().put("action", "pair").put("code", code))
            if (reply.optString("status") == "ok") {
                save(Link(target, session.identity, reply.getString("token")))
                lastUse = SystemClock.elapsedRealtime()
                status("TV linked")
                follow()
            } else {
                disconnect()
                status("Check the code on the TV. Request a new one if it expired.")
            }
        }.isSuccess) ui.update { it.copy(busy = false, message = "Try again in a moment.") }
    }

    fun key(keyCode: Int) {
        val request = JSONObject().put("action", "key").put("key", keyCode)
        if (decodeCommand(request) != null) send(request, "")
    }

    fun reconnect() = send(JSONObject().put("action", "ping"), "Connected to TV")

    fun search(query: String) {
        if (query.isNotBlank()) send(JSONObject().put("action", "search").put("query", query.trim().take(240)), "Search sent")
    }

    private fun send(request: JSONObject, success: String) {
        val queued = SystemClock.elapsedRealtime()
        val key = request.optString("action") == "key"
        if (!key) ui.update { it.copy(busy = true, message = "Connecting…") }
        val result = actions.trySend {
            val link = saved
            if (link == null) {
                status("Link a TV first.")
                return@trySend
            }
            // Never replay a burst of stale button presses after a network interruption.
            if (key && SystemClock.elapsedRealtime() - queued > 1600L) return@trySend
            val target = ui.value.devices.firstOrNull { it.identity == link.identity }?.address
                ?.let(Endpoint::parse) ?: link.endpoint
            if (connection?.endpoint != target || SystemClock.elapsedRealtime() - lastUse >= 22_000L) disconnect()
            if (connection == null) connection = RemoteConnection(target, link.identity)
            val session = checkNotNull(connection)
            // A command may change playback, so only retry an idempotent connection test.
            val response = session.exchange(request.put("token", link.token))
            lastUse = SystemClock.elapsedRealtime()
            when (response.optString("status")) {
                "ok" -> {
                    if (target != link.endpoint) save(link.copy(endpoint = target))
                    status(success)
                }
                "revoked" -> {
                    disconnect()
                    file.delete()
                    saved = null
                    stopFollowing()
                    status("This TV has unlinked the phone. Link it again.")
                }
                else -> status("The TV couldn’t use that command.")
            }
        }
        if (result.isFailure && !key) ui.update { it.copy(busy = false, message = "Try again in a moment.") }
    }
}
