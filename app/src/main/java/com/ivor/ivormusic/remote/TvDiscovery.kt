@file:Suppress("DEPRECATION")
package com.ivor.ivormusic.remote

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper

internal data class NearbyTv(val name: String, val address: String, val identity: String = "")

/** Android 8–13 can resolve only one DNS-SD result at a time. */
internal class TvDiscovery(context: Context, private val report: (List<NearbyTv>) -> Unit) {
    private val manager = context.getSystemService(NsdManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val queue = linkedMapOf<String, NsdServiceInfo>()
    private val found = linkedMapOf<String, NearbyTv>()
    private var discovering: NsdManager.DiscoveryListener? = null
    private var resolving: NsdManager.ResolveListener? = null

    fun start() {
        if (discovering != null || manager == null) return
        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo) {
                main.post {
                    if (discovering === this && info.serviceName.startsWith("ADiOS TV") && queue.size < 20) {
                        queue[info.serviceName] = info
                        next()
                    }
                }
            }
            override fun onServiceLost(info: NsdServiceInfo) {
                main.post {
                    if (discovering === this) {
                        queue.remove(info.serviceName)
                        found.remove(info.serviceName)
                        report(found.values.toList())
                    }
                }
            }
            override fun onDiscoveryStarted(type: String) {}
            override fun onDiscoveryStopped(type: String) {}
            override fun onStopDiscoveryFailed(type: String, error: Int) {}
            override fun onStartDiscoveryFailed(type: String, error: Int) {
                main.post { if (discovering === this) stop() }
            }
        }
        discovering = listener
        runCatching { manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
            .onFailure { stop() }
    }

    private fun next() {
        if (resolving != null || queue.isEmpty() || manager == null) return
        val info = queue.remove(queue.keys.first()) ?: return
        val listener = object : NsdManager.ResolveListener {
            override fun onResolveFailed(service: NsdServiceInfo, error: Int) = done(null)
            override fun onServiceResolved(service: NsdServiceInfo) = done(service)
            private fun done(service: NsdServiceInfo?) {
                main.post {
                    if (resolving !== this) return@post
                    resolving = null
                    val id = service?.attributes?.get("id")?.toString(Charsets.UTF_8)
                    val endpoint = service?.let { Endpoint.parse("${it.host?.hostAddress}:${it.port}") }
                    if (id != null && id.length == 43 && endpoint != null) {
                        found[info.serviceName] = NearbyTv(info.serviceName, endpoint.toString(), id)
                        report(found.values.toList())
                    }
                    next()
                }
            }
        }
        resolving = listener
        runCatching { manager.resolveService(info, listener) }.onFailure { listener.onResolveFailed(info, 0) }
    }

    fun stop() {
        val old = discovering
        discovering = null
        resolving = null
        queue.clear()
        found.clear()
        if (old != null) runCatching { manager?.stopServiceDiscovery(old) }
        report(emptyList())
    }
}
