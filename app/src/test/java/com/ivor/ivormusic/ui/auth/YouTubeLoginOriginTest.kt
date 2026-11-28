package com.ivor.ivormusic.ui.auth

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeLoginOriginTest {
    @Test
    fun `login can visit Google and YouTube but only YouTube completes it`() {
        assertEquals("accounts.google.com", signInHost(YOUTUBE_LOGIN_URL))
        assertFalse(isYouTubeLoginResult(YOUTUBE_LOGIN_URL))
        assertEquals("accounts.youtube.com", signInHost("https://accounts.youtube.com/accounts/SetSID"))
        assertFalse(isYouTubeLoginResult("https://consent.youtube.com/"))
        listOf(
            "https://accounts.google.co.uk/accounts/SetSID?continue=https%3A%2F%2Fwww.youtube.com",
            "https://gds.google.com/web/homeaddress",
            "https://gds.google.com/web/recoveryoptions?continue={value}",
            "https://myaccount.google.com/accounts/SetOSID",
        ).forEach {
            assertEquals(it.substringAfter("https://").substringBefore("/"), signInHost(it))
            assertFalse(isYouTubeLoginResult(it))
        }
        assertEquals("accounts.google.com", signInHost("https://accounts.google.com/challenge?state={a|b}"))
        assertTrue(isYouTubeLoginResult(YOUTUBE_SIGN_IN_PAGE))
        assertTrue(isYouTubeLoginResult(YOUTUBE_COOKIE_ORIGIN))
        assertTrue(isYouTubeLoginResult("https://www.youtube.com:443/"))
    }

    @Test
    fun `rejects foreign and ambiguous navigation targets`() {
        listOf(
            null, "", "file:///etc/test", "content://accounts.google.com/", "http://accounts.google.com/",
            "javascript:void(0)", "data:text/html,example", "intent://accounts.google.com/",
            "https://accounts.google.com.other.test/", "https://other.test/?next=accounts.google.com",
            "https://accounts.google.com@other.test/", "https://other.test@accounts.google.com/",
            "https://accounts.google.com:444/", "https://accounts.google.com\\@other.test/",
            "https://accounts.google.co.uk.other.test/", "https://accounts.google.other.test/",
            "https://myaccount.google.com/security", "https://gds.google.com/other/",
            "https://myaccount.google.com@other.test/", "https://gds.google.com.evil.test/",
            "https://accounts.google.com./", "https://accounts.google.com%2eother.test/",
        ).forEach { assertNull(it, signInHost(it)) }
    }

    @Test
    fun `session can finish after YouTube publishes its delayed cookies`() = runBlocking {
        val session = "SID=test-session; SAPISID=test-signature"
        val reads = listOf("SID=test-session", session).iterator()
        assertEquals(session, awaitYouTubeSession(atYouTubePage = { true }, readCookies = { reads.next() }))
    }

    @Test
    fun `leaving YouTube while cookies are pending abandons completion`() = runBlocking {
        var onYouTube = true
        val cookies = awaitYouTubeSession(
            atYouTubePage = { onYouTube },
            readCookies = {
                check(onYouTube)
                onYouTube = false
                null
            },
        )
        assertNull(cookies)
    }

    @Test
    fun `blocked page diagnostic contains only its host`() {
        assertEquals("other.test", signInTargetHost("https://other.test/verify?code=private#details"))
        assertNull(signInHost("https://other.test/verify?code=private#details"))
        assertNull(signInTargetHost("intent://account/?state=private"))
    }

    @Test
    fun `an anonymous YouTube page eventually offers a new sign-in`() = runBlocking {
        val cookies = awaitYouTubeSession(atYouTubePage = { true }, readCookies = { null }, timeoutMillis = 50)
        assertNull(cookies)
    }
}
