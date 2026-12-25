package com.ivor.ivormusic.remote

import org.json.JSONObject
import java.io.Closeable
import java.net.InetSocketAddress
import java.net.Socket
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager
import javax.security.auth.x500.X500Principal

internal interface TvChannel : Closeable {
    val endpoint: Endpoint
    val identity: String
    fun exchange(request: JSONObject): JSONObject
}

/** First use requires the short-lived code on the TV. Pin its certificate on success. */
internal class RemoteConnection(override val endpoint: Endpoint, pin: String?, advertised: String? = null) : TvChannel {
    internal val socket: SSLSocket
    override val identity: String

    init {
        val trust = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                throw CertificateException("Not a server")
            }
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
                val cert = chain.singleOrNull() ?: throw CertificateException("Expected one TV certificate")
                val hash = fingerprint(cert.encoded)
                if ((pin != null && pin != hash) || (advertised != null && advertised != hash) ||
                    cert.subjectX500Principal != X500Principal("CN=ADiOS TV") ||
                    cert.issuerX500Principal != cert.subjectX500Principal) {
                    throw CertificateException("The TV identity has changed")
                }
                cert.checkValidity()
                cert.verify(cert.publicKey)
            }
        }
        val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), random) }
        val tcp = Socket()
        try {
            tcp.tcpNoDelay = true
            tcp.connect(InetSocketAddress(endpoint.ip, endpoint.port), 3000)
            socket = context.socketFactory.createSocket(tcp, endpoint.ip.hostAddress, endpoint.port, true) as SSLSocket
            socket.soTimeout = 6500
            socket.enabledProtocols = socket.supportedProtocols.filter { it == "TLSv1.2" || it == "TLSv1.3" }.toTypedArray()
            socket.startHandshake()
            identity = fingerprint(socket.session.peerCertificates.first().encoded)
        } catch (e: Exception) {
            tcp.close()
            throw e
        }
    }

    override fun exchange(request: JSONObject): JSONObject {
        socket.sendFrame(request)
        return socket.readFrame()
    }

    override fun close() { runCatching { socket.close() } }
}
