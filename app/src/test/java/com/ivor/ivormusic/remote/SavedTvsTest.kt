package com.ivor.ivormusic.remote

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLHandshakeException
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Two TVs can share a display name or even reuse one local address over time. */
class SavedTvsTest {
    private val a = "A".repeat(43)
    private val b = "B".repeat(43)
    private val ipA = "192.168.1.7:38522"
    private val ipB = "192.168.1.8:38522"
    private val ipNew = "192.168.1.27:38522"
    private val tokenA = "x".repeat(43)
    private val tokenB = "y".repeat(43)
    private val legacy = JSONObject().put("id", a).put("token", tokenA).put("address", ipA).toString()

    private class Memory(var json: String) : TvStore {
        var fail = false
        override fun load() = SavedTvs.decode(json)
        override fun save(tvs: Map<String, TvPairing>) {
            if (fail) throw IOException()
            json = SavedTvs.encode(tvs.values)
        }
    }

    private val storage = Memory(legacy)
    private val network = mutableMapOf(ipA to a, ipB to b)
    private val revoked = mutableSetOf<String>()
    private val tokens = mutableMapOf(a to tokenA, b to tokenB)
    private val exchanges = mutableListOf<Pair<String, String>>()
    private var beforeAck: () -> Unit = {}

    private fun open(address: Endpoint, pin: String?, advertised: String?): TvChannel {
        val actual = network[address.toString()] ?: throw IOException("Offline")
        if ((pin != null && actual != pin) || (advertised != null && actual != advertised)) {
            throw SSLHandshakeException("Wrong TV")
        }
        return object : TvChannel {
            override val endpoint = address
            override val identity = actual
            override fun close() {}
            override fun exchange(request: JSONObject): JSONObject {
                val action = request.getString("action")
                exchanges.add(actual to action)
                if (action == "pair") {
                    if (request.optString("code") != "123456") return JSONObject().put("status", "wrong")
                    return JSONObject().put("status", "ok").put("token", tokens.getValue(actual))
                }
                assertEquals(actual, pin)
                assertEquals(tokens.getValue(actual), request.getString("token"))
                beforeAck()
                return JSONObject().put("status", if (actual in revoked) "revoked" else "ok")
            }
        }
    }

    private suspend fun PhoneLink.settled(): PhoneLinkState =
        withTimeout(5000) { state.first { it.loaded && !it.busy } }

    private fun scenario(test: suspend PhoneLink.() -> Unit) = runBlocking {
        val jobs = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val link = PhoneLink(storage, jobs, ::open) { 100L }
            link.settled()
            link.test()
        } finally {
            jobs.cancel()
        }
    }

    @Test fun upgradePairSwitchDisconnectAndRestart() {
        scenario {
            assertEquals(listOf(a), state.value.savedTvs.map { it.identity })
            assertFalse(state.value.following)
            follow(a)
            assertEquals(a, settled().followingId)
            val previous = checkNotNull(target.value)
            pair(ipB, "123456", " Bedroom ")
            assertEquals(b, settled().followingId)
            assertFalse(ended(previous, "Old TV closed"))
            assertEquals(tokenB, target.value?.token)
            rename(a, "Living room")
            assertEquals(listOf("Living room", "Bedroom"), settled().savedTvs.map { it.name })
            follow(a)
            assertEquals(a, settled().followingId)
            assertEquals(tokenA, target.value?.token)
            stopFollowing()
            assertNull(target.value)
            assertNull(state.value.followingId)
            assertFalse(storage.json.contains("123456"))
            assertFalse(state.value.toString().contains(tokenB))
        }
        scenario {
            assertNull(target.value)
            assertEquals(listOf("Living room", "Bedroom"), state.value.savedTvs.map { it.name })
            follow(b)
            assertEquals(b, settled().followingId)
            forget(a)
            assertEquals(b, settled().followingId)
            assertEquals(setOf(b), storage.load().keys)
            forget(b)
            assertNull(settled().followingId)
            assertNull(target.value)
            assertTrue(storage.load().isEmpty())
        }
        assertEquals(listOf(a to "ping", b to "pair", a to "ping", b to "ping"), exchanges)
    }

    @Test fun failureAndRevocationAffectOnlyTheSelectedDevice() = scenario {
        pair(ipB, "123456", "Bedroom")
        val seq = settled().connectionEvent
        network.remove(ipA)
        follow(a)
        assertEquals(b, settled().followingId)
        assertEquals(2, state.value.savedTvs.size)
        network[ipA] = b // an address was reassigned
        follow(a)
        assertEquals(seq, settled().connectionEvent)
        assertEquals(listOf(b to "pair"), exchanges)
        network[ipA] = a
        revoked.add(a)
        follow(a)
        assertEquals(b, settled().followingId)
        assertEquals(setOf(b), storage.load().keys)
        assertEquals(tokenB, target.value?.token)
    }

    @Test fun discoveredAddressIsOnlyRememberedAfterAuthenticatedReply() = scenario {
        nearbyChanged(listOf(NearbyTv("ADiOS TV", ipNew, a)))
        assertTrue(state.value.savedTvs.single().nearby)
        assertEquals(ipA, storage.load().getValue(a).endpoint.toString())
        network[ipNew] = a
        follow(a)
        assertEquals(a, settled().followingId)
        nearbyChanged(emptyList())
        assertEquals(ipNew, storage.load().getValue(a).endpoint.toString())
        assertEquals(ipNew, state.value.savedTvs.single().address)
    }

    @Test fun manualAddressRequiresTheOriginalTvEvenWithoutDiscovery() = scenario {
        pair(ipB, "123456", "Bedroom")
        settled()
        changeAddress(a, ipB)
        assertEquals(b, settled().followingId)
        assertEquals(ipA, storage.load().getValue(a).endpoint.toString())
        assertEquals(listOf(b to "pair"), exchanges)
        network[ipNew] = a
        changeAddress(a, ipNew)
        assertEquals(b, settled().followingId)
        assertEquals(ipNew, storage.load().getValue(a).endpoint.toString())
        assertEquals(listOf(b to "pair", a to "ping"), exchanges)
        follow(a)
        settled()
        changeAddress(a, ipA)
        assertEquals(a, settled().followingId)
        assertEquals(ipA, target.value?.endpoint.toString())
    }

    @Test fun pairingAgainUpdatesTokenWithoutDuplicatingOrLosingNames() = scenario {
        rename(a, "Office")
        settled()
        tokens[a] = "z".repeat(43)
        pair(ipA, "123456", "")
        assertEquals("Office", settled().savedTvs.single().name)
        assertEquals(tokens[a], target.value?.token)
        pair(ipB, "111111", "Other TV")
        assertEquals(a, settled().followingId)
        assertEquals(setOf(a), storage.load().keys)
        storage.fail = true
        rename(a, "Do not persist")
        assertEquals("Office", settled().savedTvs.single().name)
    }

    @Test fun choosingPhoneCancelsAnInFlightSwitch() = scenario {
        pair(ipB, "123456", "Bedroom")
        val seq = settled().connectionEvent
        val waiting = CountDownLatch(1)
        val release = CountDownLatch(1)
        beforeAck = { waiting.countDown(); release.await(5, TimeUnit.SECONDS) }
        follow(a)
        assertTrue(waiting.await(5, TimeUnit.SECONDS))
        stopFollowing()
        release.countDown()
        assertEquals(seq, settled().connectionEvent)
        assertNull(target.value)
        assertEquals(2, state.value.savedTvs.size)
    }

    @Test fun remoteRequestsDoNotChangePlaybackOrCrossTvs() = scenario {
        pair(ipB, "123456", "Bedroom")
        settled()
        reconnect(a)
        settled()
        search(b, "New video")
        settled()
        search(a, "Something else")
        assertEquals(b, settled().followingId)
        assertEquals(listOf(b to "pair", a to "ping", b to "search", a to "search"), exchanges)
    }

    @Test fun invalidRowDoesNotLoseTheOtherTvs() {
        val rows = JSONArray().put(JSONObject(legacy))
            .put(JSONObject(legacy).put("address", "8.8.8.8").put("id", b))
            .put(JSONObject(legacy).put("token", "").put("id", b))
        assertEquals(setOf(a), SavedTvs.decode(JSONObject().put("tvs", rows).toString()).keys)
    }
}
