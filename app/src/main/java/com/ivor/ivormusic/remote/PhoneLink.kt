package com.ivor.ivormusic.remote

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import java.io.IOException
import javax.net.ssl.SSLHandshakeException

internal data class PhoneLinkState(
    val loaded: Boolean = false,
    val savedTvs: List<SavedTv> = emptyList(),
    val followingId: String? = null,
    val connectionEvent: Long = 0L,
    val devices: List<NearbyTv> = emptyList(),
    val busy: Boolean = false,
    val message: String = "",
) {
    val following get() = followingId != null
}

/** A phone remembers many certificates, but only one player receives media at a time. */
internal class PhoneLink(
    private val store: TvStore,
    scope: CoroutineScope,
    private val connect: (Endpoint, String?, String?) -> TvChannel = ::RemoteConnection,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) {
    companion object {
        @Volatile private var shared: PhoneLink? = null
        fun get(context: Context): PhoneLink = shared ?: synchronized(this) {
            val app = context.applicationContext
            shared ?: PhoneLink(SavedTvs(app.noBackupFilesDir), CoroutineScope(SupervisorJob() + Dispatchers.IO))
                .also { link ->
                    link.discovery = TvDiscovery(app, link::nearbyChanged)
                    shared = link
                }
        }
    }

    private val ui = MutableStateFlow(PhoneLinkState())
    val state = ui.asStateFlow()
    private val active = MutableStateFlow<FollowTarget?>(null)
    val target = active.asStateFlow()
    private var discovery: TvDiscovery? = null

    // Only the queue mutates credentials, the on-disk book and the reusable remote socket.
    // Discovery on the main thread can read immutable snapshots, never write a new IP.
    private val actions = Channel<() -> Unit>(capacity = 24)
    @Volatile private var saved = emptyMap<String, TvPairing>()
    private var connection: TvChannel? = null
    private var lastUse = 0L
    private var selection = 0L

    init {
        scope.launch {
            try {
                saved = store.load()
                status("")
            } catch (_: Exception) {
                status("Couldn’t read saved TVs. You can add a TV again.")
            }
            try {
                for (action in actions) {
                    try {
                        action()
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (e: Exception) {
                        disconnect()
                        status(when (e) {
                            is SaveFailed -> "Couldn’t save the TV on this phone. Check available storage."
                            is SSLHandshakeException -> "Couldn’t verify this TV. Check its address and try again."
                            else -> "Can’t reach this TV. Open ADiOS TV on the same Wi-Fi and try again."
                        })
                    }
                }
            } finally {
                disconnect()
            }
        }
    }

    fun discover() { discovery?.start() }
    fun stopDiscovery() {
        discovery?.stop()
        actions.trySend { disconnect() }
    }

    internal fun nearbyChanged(devices: List<NearbyTv>) {
        ui.update { it.copy(devices = devices, savedTvs = saved.values.map { tv -> tv.display(devices) }) }
    }

    private fun status(message: String) {
        ui.update { state ->
            state.copy(loaded = true, savedTvs = saved.values.map { it.display(state.devices) },
                busy = false, message = message)
        }
    }

    private fun disconnect() {
        connection?.close()
        connection = null
    }

    private class SaveFailed(cause: Exception) : IOException(cause)

    private fun persist(updated: Map<String, TvPairing>) {
        try {
            store.save(updated)
            saved = updated
        } catch (e: IOException) {
            throw SaveFailed(e)
        }
    }

    private fun enqueue(message: String, action: () -> Unit) {
        ui.update { it.copy(busy = true, message = message) }
        if (actions.trySend(action).isFailure) status("Try again in a moment.")
    }

    // A late ping or pairing reply must never override a newer choice of TV or phone.
    @Synchronized private fun nextSelection() = ++selection

    @Synchronized private fun activate(request: Long, tv: TvPairing) {
        if (request != selection) {
            status(ui.value.message)
            return
        }
        active.value = FollowTarget(tv.endpoint, tv.identity, tv.token)
        ui.update { state ->
            state.copy(followingId = tv.identity, busy = false, connectionEvent = state.connectionEvent + 1,
                savedTvs = saved.values.map { it.display(state.devices) },
                message = "Ready to watch on ${tv.name}.")
        }
    }

    @Synchronized fun stopFollowing() {
        selection++
        clearTarget("Playing on this phone")
    }

    private fun clearTarget(message: String) {
        active.value = null
        ui.update { it.copy(followingId = null, message = message) }
    }

    @Synchronized fun ended(destination: FollowTarget, reason: String): Boolean {
        if (active.value !== destination) return false
        clearTarget(reason)
        return true
    }

    fun feedback(message: String) { ui.update { it.copy(message = message) } }

    fun rename(identity: String, name: String) = enqueue("Saving…") {
        val tv = saved[identity] ?: return@enqueue status("This TV is no longer saved.")
        persist(saved + (identity to tv.copy(name = tvName(name, identity, tv.name))))
        status("")
    }

    fun forget(identity: String) = enqueue("Removing TV…") {
        remove(identity, "TV forgotten on this phone.")
    }

    private fun remove(identity: String, message: String) {
        if (connection?.identity == identity) disconnect()
        persist(saved - identity)
        synchronized(this) {
            if (active.value?.pin == identity) clearTarget(message)
            status(message)
        }
    }

    fun pair(address: String, code: String, name: String) {
        val endpoint = Endpoint.parse(address)
        if (endpoint == null || !pairCode.matches(code)) {
            feedback("Choose a TV or enter its local address and six-digit code.")
            return
        }
        val advertised = ui.value.devices.firstOrNull { it.address == endpoint.toString() }?.identity
        val request = nextSelection()
        enqueue("Linking…") {
            disconnect()
            connect(endpoint, null, advertised).use { session ->
                val reply = session.exchange(JSONObject().put("action", "pair").put("code", code))
                if (reply.optString("status") != "ok") {
                    return@enqueue status("Check the code on the TV. Request a new one if it expired.")
                }
                val id = session.identity
                val tv = TvPairing(id, endpoint, reply.getString("token"), tvName(name, id, saved[id]?.name))
                persist(saved + (id to tv))
                activate(request, tv)
            }
        }
    }

    fun follow(identity: String) {
        val request = nextSelection()
        // Verify the destination before changing the active player. A switched-off
        // bedroom TV should leave the living room playing and both TVs saved.
        enqueue("Connecting…") {
            exchange(identity, JSONObject().put("action", "ping"), fresh = true) { tv ->
                activate(request, tv)
            }
        }
    }

    fun key(identity: String, keyCode: Int) {
        val frame = JSONObject().put("action", "key").put("key", keyCode)
        if (decodeCommand(frame) == null) return
        val queued = clock()
        actions.trySend {
            if (clock() - queued <= 1600) exchange(identity, frame) { feedback("") }
        }
    }

    fun reconnect(identity: String) = enqueue("Connecting…") {
        exchange(identity, JSONObject().put("action", "ping"), fresh = true) { status("Connected to ${it.name}") }
    }

    // Routers can change a TV's address and block discovery. Reuse its pin and
    // token only after the same certificate is verified at the new address.
    fun changeAddress(identity: String, address: String) {
        val endpoint = Endpoint.parse(address) ?: return feedback("Enter the local address shown on your TV.")
        enqueue("Checking TV…") {
            exchange(identity, JSONObject().put("action", "ping"), fresh = true, manual = endpoint) {
                status("Address verified for ${it.name}.")
            }
        }
    }

    fun search(identity: String, query: String) {
        if (query.isBlank()) return
        enqueue("Sending search…") {
            exchange(identity, JSONObject().put("action", "search").put("query", query.trim().take(240))) {
                status("Search sent to ${it.name}")
            }
        }
    }

    private fun exchange(
        identity: String,
        frame: JSONObject,
        fresh: Boolean = false,
        manual: Endpoint? = null,
        onSuccess: (TvPairing) -> Unit,
    ) {
        val tv = saved[identity] ?: return status("This TV is no longer saved.")
        val endpoint = manual ?: tv.nearby(ui.value.devices) ?: tv.endpoint
        if (fresh || connection?.identity != identity || connection?.endpoint != endpoint ||
            clock() - lastUse >= 22_000L) disconnect()
        val session = connection ?: connect(endpoint, identity, null).also { connection = it }
        // Authenticate against this TV's pinned certificate before sending its token.
        check(session.identity == identity)
        val response = session.exchange(frame.put("token", tv.token))
        lastUse = clock()
        when (response.optString("status")) {
            "ok" -> {
                val verified = if (endpoint == tv.endpoint) tv else tv.copy(endpoint = endpoint)
                if (verified != tv) persist(saved + (identity to verified))
                // An idle player can still have this TV selected when its IP changes.
                // Update that destination without switching away from another screen.
                active.update { current ->
                    if (current?.pin == identity && current.endpoint != endpoint) current.copy(endpoint = endpoint)
                    else current
                }
                onSuccess(verified)
            }
            "revoked" -> remove(identity, "${tv.name} has unlinked this phone. Add it again with a new code.")
            else -> status("The TV couldn’t use that command.")
        }
    }
}
