@file:Suppress("DEPRECATION")
package com.ivor.ivormusic.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.SystemClock
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.net.BindException
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket

internal data class TvLinkState(
    val code: String = "",
    val address: String = "",
    val linked: Boolean = false,
    val message: String = "",
)

/** A listener exists only while the activity is visible and opted in. */
internal class TvLink(context: Context, private val receiver: FollowReceiver, private val dispatch: (RemoteCommand) -> Unit) {
    private val app = context.applicationContext
    private val net = app.getSystemService(ConnectivityManager::class.java)
    private val nsd = app.getSystemService(NsdManager::class.java)
    private val prefs = app.getSharedPreferences("tv_link", Context.MODE_PRIVATE)
    private var tokenHash = prefs.getString("remote", null)
    private val ui = MutableStateFlow(TvLinkState(linked = tokenHash != null))
    val state = ui.asStateFlow()
    @Volatile private var scope: CoroutineScope? = null
    private var pairing: PairWindow? = null
    private var expiry: Job? = null
    private var shown = false
    private var server: SSLServerSocket? = null
    private var registration: NsdManager.RegistrationListener? = null
    private val clients = ConcurrentHashMap.newKeySet<Socket>()
    private val tls by lazy { tvTls() }
    private var binding: Job? = null
    private var boundIp: Inet4Address? = null
    private val network = object : ConnectivityManager.NetworkCallback() {
        override fun onLinkPropertiesChanged(n: Network, props: LinkProperties) = changed()
        override fun onLost(n: Network) = changed()
        private fun changed() { scope?.launch { listen() } }
    }

    fun start() {
        if (scope != null) return
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        runCatching { net?.registerDefaultNetworkCallback(network) }
        if (shown) showPairing() else listen()
    }

    fun stop() {
        runCatching { net?.unregisterNetworkCallback(network) }
        pairing = null
        ui.value = TvLinkState(linked = tokenHash != null)
        closeListener()
        scope?.cancel()
        scope = null
    }

    fun showPairing() {
        shown = true
        val active = scope ?: return
        if (tokenHash != null) {
            ui.value = ui.value.copy(code = "", message = "A phone is linked to this TV.")
            listen()
            return
        }
        expiry?.cancel()
        val window = PairWindow(random.nextInt(1_000_000).toString().padStart(6, '0'), SystemClock.elapsedRealtime())
        pairing = window
        ui.value = ui.value.copy(code = window.code, message = "Enter this code on your phone within two minutes.")
        expiry = active.launch {
            delay(CODE_LIFETIME_MS)
            if (pairing === window) endCode("Code expired. Request a new code.")
        }
        listen()
    }

    fun hidePairing() {
        shown = false
        endCode("")
    }

    fun forget() {
        prefs.edit().remove("remote").apply()
        tokenHash = null
        ui.value = ui.value.copy(linked = false)
        closeListener()
        if (shown) showPairing()
    }

    private fun endCode(message: String) {
        pairing = null
        expiry?.cancel()
        ui.value = ui.value.copy(code = "", message = message)
        if (tokenHash == null) closeListener()
    }

    private fun lanAddress(): Inet4Address? {
        val current = net?.activeNetwork ?: return null
        val caps = net.getNetworkCapabilities(current) ?: return null
        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return null
        return net.getLinkProperties(current)?.linkAddresses?.map { it.address }
            ?.filterIsInstance<Inet4Address>()?.firstOrNull { it.isSiteLocalAddress }
    }

    private fun listen() {
        val active = scope ?: return
        if (tokenHash == null && pairing == null) return
        val ip = lanAddress()
        if (ip != null && ip == boundIp) return
        closeListener()
        if (ip == null) {
            ui.value = ui.value.copy(message = "Connect the TV and phone to the same home network.")
            return
        }
        boundIp = ip
        binding = active.launch(Dispatchers.IO) {
            var listener: SSLServerSocket? = null
            try {
                val (context, fingerprint) = tls
                val socket = context.serverSocketFactory.createServerSocket() as SSLServerSocket
                listener = socket
                socket.reuseAddress = true
                socket.enabledProtocols = socket.supportedProtocols.filter { it == "TLSv1.2" || it == "TLSv1.3" }.toTypedArray()
                try {
                    socket.bind(InetSocketAddress(ip, DEFAULT_PORT), 5)
                } catch (_: BindException) {
                    socket.bind(InetSocketAddress(ip, 0), 5)
                }
                withContext(Dispatchers.Main.immediate) {
                    server = socket
                    ui.value = ui.value.copy(address = Endpoint(ip, socket.localPort).toString(),
                        message = if (pairing != null) "Enter this code on your phone within two minutes." else "")
                    advertise(socket.localPort, fingerprint)
                }
                while (isActive) {
                    val client = socket.accept() as SSLSocket
                    if (!isActive || !client.inetAddress.isSiteLocalAddress || clients.size >= 8) {
                        client.close()
                        continue
                    }
                    clients.add(client)
                    launch {
                        try {
                            client.use { serve(it) }
                        } catch (_: Exception) {
                            // A closed or invalid client cannot interrupt other remotes.
                        } finally {
                            clients.remove(client)
                        }
                    }
                }
            } catch (_: Exception) {
                if (isActive) withContext(Dispatchers.Main.immediate) {
                    closeListener()
                    ui.value = ui.value.copy(message = "Couldn’t start the link. Reopen Link phone to retry.")
                }
            } finally {
                runCatching { listener?.close() }
            }
        }
    }

    private suspend fun serve(client: SSLSocket) {
        client.soTimeout = 6_000
        client.tcpNoDelay = true
        client.startHandshake()
        var controlling = ""
        try {
            while (currentCoroutineContext().isActive) {
                val frame = client.readFrame()
                val action = frame.optString("action")
                if (action == "track") {
                    client.soTimeout = 15000
                    val pipe = TrackPipe(client)
                    val accepted = withContext(Dispatchers.Main.immediate) {
                        authorised(frame) && receiver.attach(frame.optString("session"), frame.optInt("index",-1), pipe)
                    }
                    client.sendFrame(JSONObject().put("status",if (accepted) "ok" else "rejected"))
                    if (accepted) pipe.closed.await()
                    return
                }
                val reply = withContext(Dispatchers.Main.immediate) { receive(frame) }
                if (action == "sync" && reply.optString("status") == "ok") controlling = frame.optString("session")
                client.sendFrame(reply)
                if (reply.optString("status") != "ok") return
                client.soTimeout = 30_000
            }
        } finally {
            if (controlling.isNotBlank()) withContext(NonCancellable + Dispatchers.Main) {
                receiver.disconnect(controlling)
            }
        }
    }

    private fun authorised(frame: JSONObject): Boolean {
        val expected = tokenHash ?: return false
        val actual = fingerprint(frame.optString("token").toByteArray())
        return MessageDigest.isEqual(expected.toByteArray(), actual.toByteArray())
    }

    private fun receive(frame: JSONObject): JSONObject {
        fun response(status: String) = JSONObject().put("status", status)
        if (frame.optString("action") == "pair") {
            val window = pairing ?: return response("closed")
            val now = SystemClock.elapsedRealtime()
            if (!window.accept(frame.optString("code"), now)) {
                if (!window.active(now)) endCode("Code expired. Request a new code.")
                return response("wrong")
            }
            val token = newToken()
            tokenHash = fingerprint(token.toByteArray())
            prefs.edit().putString("remote", tokenHash).apply()
            ui.value = ui.value.copy(linked = true)
            endCode("Phone linked. You can close this screen.")
            return response("ok").put("token", token)
        }
        if (!authorised(frame)) return response("revoked")
        if (frame.optString("action") == "sync") return receiver.sync(frame)
        if (frame.optString("action") != "ping") {
            val command = decodeCommand(frame) ?: return response("unsupported")
            dispatch(command)
        }
        return response("ok")
    }

    private fun advertise(port: Int, fingerprint: String) {
        val info = NsdServiceInfo().apply {
            serviceName = "ADiOS TV " + fingerprint.take(5)
            serviceType = SERVICE_TYPE
            setPort(port)
            setAttribute("id", fingerprint)
        }
        val cb = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {}
            override fun onServiceUnregistered(info: NsdServiceInfo) {}
            override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) {}
            override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) {}
        }
        // The numeric address still works on routers without multicast DNS.
        runCatching { nsd?.registerService(info, NsdManager.PROTOCOL_DNS_SD, cb); registration = cb }
    }

    private fun closeListener() {
        receiver.stop()
        registration?.let { runCatching { nsd?.unregisterService(it) } }
        registration = null
        binding?.cancel()
        binding = null
        boundIp = null
        val old = server
        server = null
        runCatching { old?.close() }
        val closed = clients.toList()
        scope?.launch(Dispatchers.IO, start = CoroutineStart.ATOMIC) {
            closed.forEach { runCatching { it.close() } }
        }
        ui.value = ui.value.copy(address = "")
    }
}
