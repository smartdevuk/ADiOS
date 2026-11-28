package com.ivor.ivormusic.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticPrivacyTest {
    @Test fun headersCookiesAndTokensNeverReachDiagnostics() {
        listOf(
            "Cookie: something=private; SID=private",
            "HTTP 403\nSet-Cookie: rotating=private\n  continued",
            "Proxy-Authorization: Basic private",
            "__Secure-3PSIDTS=private",
            "SAPISID=private",
            "SIDCC=private",
            "SSID=private",
            "HSID=private",
            """{"access_token": "private"}""",
            "Authorization: Bearer private",
            "SAPISID1PHASH private"
        ).forEach { assertEquals("[private diagnostic omitted]", DiagnosticPrivacy.message(it)) }
        assertEquals("Music browse HTTP 403", DiagnosticPrivacy.message("Music browse HTTP 403"))
    }

    @Test fun mediaUrlParametersAndThrowablePayloadsAreOmitted() {
        assertEquals("failed [URL]", DiagnosticPrivacy.message("failed https://example.com/play?sig=secret"))
        val exception = IllegalStateException("secret account data", IllegalArgumentException("secret payload"))
        val trace = DiagnosticPrivacy.stackTrace(exception)
        assertFalse(trace.contains("secret"))
        assertTrue(trace.contains("IllegalStateException"))
        assertTrue(trace.contains("IllegalArgumentException"))
    }
}
