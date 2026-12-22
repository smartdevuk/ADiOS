package com.ivor.ivormusic.remote

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.net.Socket
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Date
import javax.net.ssl.SSLContext
import javax.net.ssl.X509ExtendedKeyManager
import javax.security.auth.x500.X500Principal

private const val ALIAS = "adios-tv-link"

internal fun tvTls(): Pair<SSLContext, String> {
    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    if (!store.containsAlias(ALIAS)) {
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setCertificateSubject(X500Principal("CN=ADiOS TV"))
            .setCertificateNotBefore(Date(0L))
            .setCertificateNotAfter(Date(4_102_444_800_000L))
            // Conscrypt passes a precomputed TLS handshake digest to the keystore.
            .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_NONE)
            .build()
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").apply {
            initialize(spec)
            generateKeyPair()
        }
    }
    val key = store.getKey(ALIAS, null) as PrivateKey
    val cert = store.getCertificate(ALIAS) as X509Certificate
    val manager = object : X509ExtendedKeyManager() {
        override fun getClientAliases(type: String?, issuers: Array<out Principal>?) = null
        override fun chooseClientAlias(types: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) = null
        override fun getServerAliases(type: String?, issuers: Array<out Principal>?) =
            if (type == "EC") arrayOf(ALIAS) else null
        override fun chooseServerAlias(type: String?, issuers: Array<out Principal>?, socket: Socket?) =
            if (type == "EC") ALIAS else null
        override fun chooseEngineServerAlias(type: String?, issuers: Array<out Principal>?, engine: javax.net.ssl.SSLEngine?) =
            if (type == "EC") ALIAS else null
        override fun getCertificateChain(alias: String?) = if (alias == ALIAS) arrayOf(cert) else null
        override fun getPrivateKey(alias: String?) = if (alias == ALIAS) key else null
    }
    return SSLContext.getInstance("TLS").apply { init(arrayOf(manager), null, random) } to fingerprint(cert.encoded)
}
