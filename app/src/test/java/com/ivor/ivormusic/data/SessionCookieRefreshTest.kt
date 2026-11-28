package com.ivor.ivormusic.data

import java.io.IOException
import okhttp3.Request
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The cookie-refresh rules behind [SessionRefreshInterceptor]. The storage side
 * (generations, profile ownership) lives in ProfileManager on
 * EncryptedSharedPreferences and is not reachable from a JVM test; these are the
 * decisions it depends on.
 */
class SessionCookieRefreshTest {

    private val url = "https://www.youtube.com/youtubei/v1/browse".toHttpUrl()

    private fun cookie(name: String, value: String, expiresAt: Long): Cookie =
        Cookie.Builder().name(name).value(value).domain("youtube.com").expiresAt(expiresAt).build()

    @Test
    fun `a rotated cookie is taken`() {
        val updates = sessionCookieUpdates(
            listOf(cookie("__Secure-1PSIDTS", "fresh", NOW + 86_400_000L)),
            NOW,
        )
        assertEquals(mapOf("__Secure-1PSIDTS" to "fresh"), updates)
    }

    @Test
    fun `a deletion is not a refresh`() {
        // Google clears a cookie by sending it back empty or already expired.
        // Applying either is how one unlucky response could sign the user out.
        val updates = sessionCookieUpdates(
            listOf(
                cookie("SID", "", NOW + 86_400_000L),
                cookie("HSID", "gone", NOW - 1L),
                cookie("SAPISID", "kept", NOW + 86_400_000L),
            ),
            NOW,
        )
        assertEquals(mapOf("SAPISID" to "kept"), updates)
    }

    @Test
    fun `set-cookie is read off the response that carried it`() {
        val headers = okhttp3.Headers.Builder()
            .add("Set-Cookie", "__Secure-3PSIDTS=rotated; Domain=.youtube.com; Path=/; Max-Age=86400; Secure")
            .add("Set-Cookie", "YSC=throwaway; Domain=.youtube.com; Path=/; Secure")
            .build()
        val updates = sessionCookieUpdates(Cookie.parseAll(url, headers), NOW)
        assertEquals("rotated", updates["__Secure-3PSIDTS"])
        // Every response also sets throwaway cookies. They survive the parse
        // and are dropped on the way into storage, which is where the list of
        // names that authenticate anything lives.
        val stored = "SID=a; __Secure-3PSIDTS=stale"
        assertEquals(
            "SID=a; __Secure-3PSIDTS=rotated",
            mergeSessionCookieUpdates(stored, stored, updates),
        )
    }

    @Test
    fun `a rotation lands on the stored session`() {
        val sent = "SID=a; SAPISID=b; __Secure-1PSIDTS=old"
        val merged = mergeSessionCookieUpdates(sent, sent, mapOf("__Secure-1PSIDTS" to "new"))
        assertEquals("SID=a; SAPISID=b; __Secure-1PSIDTS=new", merged)
    }

    @Test
    fun `an older response does not roll back a newer rotation`() {
        // Two calls go out together carrying `old`. The second response lands
        // first and stores `newer`; the first must not put `older` back.
        val sent = "SID=a; __Secure-1PSIDTS=old"
        val current = "SID=a; __Secure-1PSIDTS=newer"
        val merged = mergeSessionCookieUpdates(sent, current, mapOf("__Secure-1PSIDTS" to "older"))
        assertEquals(current, merged)
    }

    @Test
    fun `an untouched cookie in the same response still applies`() {
        val sent = "SID=a; __Secure-1PSIDTS=old; SIDCC=one"
        val current = "SID=a; __Secure-1PSIDTS=newer; SIDCC=one"
        val merged = mergeSessionCookieUpdates(
            sent,
            current,
            mapOf("__Secure-1PSIDTS" to "older", "SIDCC" to "two"),
        )
        assertEquals("SID=a; __Secure-1PSIDTS=newer; SIDCC=two", merged)
    }

    @Test
    fun `only explicit YouTube HTTPS origins can receive a session`() {
        listOf("youtube.com", "www.youtube.com", "music.youtube.com", "m.youtube.com", "s.youtube.com").forEach {
            assertTrue("https://$it".toHttpUrl().acceptsYouTubeSession())
        }
        listOf(
            "https://accounts.google.com/", "https://example.google.com/", "https://accounts.youtube.com/",
            "https://i.ytimg.com/", "https://rr3---sn-4g5e6nez.googlevideo.com/", "https://unknown.youtube.com/",
            "https://notyoutube.com/", "https://youtube.com.other.test/", "https://www.youtube.com@other.test/",
            "https://name@www.youtube.com/", "https://music.youtube.com:8443/", "http://music.youtube.com/",
        ).forEach { assertFalse(it, it.toHttpUrl().acceptsYouTubeSession()) }
    }

    @Test
    fun `authenticated follow-ups must stay on the original HTTPS origin`() {
        checkSessionDestination(url, "https://www.youtube.com/other".toHttpUrl())
        listOf(
            "https://music.youtube.com/", "https://example.org/", "http://www.youtube.com/",
            "https://www.youtube.com:8443/", "https://www.youtube.com.evil.test/",
        ).forEach { next ->
            assertThrows(IOException::class.java) {
                checkSessionDestination(url, next.toHttpUrl())
            }
        }
        val foreign = "https://cdn.example.org/".toHttpUrl()
        assertThrows(IOException::class.java) { checkSessionDestination(foreign, foreign) }
    }

    @Test
    fun `session requests skip disk cache and carry their source profile`() {
        val session = YouTubeSession("profile", 1L, "SID=test-only")
        val request = Request.Builder().url(url).withYouTubeSession(session).build()
        assertTrue(request.cacheControl.noCache)
        assertTrue(request.cacheControl.noStore)
        assertEquals(session, request.tag(YouTubeSession::class.java))
        assertEquals(session.cookies, request.header("Cookie"))
    }

    @Test
    fun `extractor header policy compares names case-insensitively`() {
        listOf("cOokie", "AUTHORIZATION", "X-Goog-PageId", "x-goog-authuser").forEach {
            assertTrue(isYouTubeAccountHeader(it))
        }
        assertFalse(isYouTubeAccountHeader("User-Agent"))
    }

    @Test
    fun `a changed origin is rejected before transport sees a signed follow-up`() {
        val session = YouTubeSession("profile", 1L, "SID=test-only")
        val signed = Request.Builder().url(url).withYouTubeSession(session).build()
        var transported = false
        // Simulate OkHttp creating a follow-up. call().request() remains the
        // original signed call while request() is the next hop.
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().url("https://cdn.example.org/").build())
            }
            .addInterceptor(SessionRefreshInterceptor { _, _ -> error("unexpected refresh") })
            .addInterceptor { chain ->
                transported = true
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(200).message("OK").body("".toResponseBody()).build()
            }.build()
        assertThrows(IOException::class.java) { client.newCall(signed).execute().close() }
        assertFalse(transported)
    }

    private companion object {
        const val NOW = 1_757_000_000_000L
    }
}
