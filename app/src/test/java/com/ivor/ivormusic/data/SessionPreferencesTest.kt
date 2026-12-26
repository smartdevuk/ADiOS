package com.ivor.ivormusic.data

import java.io.IOException
import java.security.GeneralSecurityException
import kotlinx.coroutines.CancellationException
import org.junit.Assert.*
import org.junit.Test

class SessionPreferencesTest {
    private val saved = VolatileSharedPreferences().apply {
        edit().putString("active_profile", "original").apply()
    }

    @Test fun transientFailureReopensTheExistingStore() {
        var attempts = 0
        val opened = openSessionPreferences({
            if (++attempts == 1) throw IOException()
            saved
        }) { fail("Recovered on retry") }
        assertEquals(2, attempts)
        assertSame(saved, opened)
        assertEquals("original", opened.getString("active_profile", null))
    }

    @Test fun unavailableKeystoreLeavesSavedProfilesIntactForNextLaunch() {
        var attempts = 0
        val failures = mutableListOf<Exception>()
        val temporary = openSessionPreferences({
            attempts++
            throw GeneralSecurityException()
        }) { failures.add(it) }
        assertEquals(2, attempts)
        assertEquals(1, failures.size)
        assertTrue(temporary is VolatileSharedPreferences)
        assertFalse(temporary.contains("active_profile"))
        temporary.edit().putString("active_profile", "temporary").apply()

        val reopened = openSessionPreferences({ saved }) { fail("Store available again") }
        assertEquals("original", reopened.getString("active_profile", null))
    }

    @Test fun cancellationPropagatesWithoutRetryOrFallback() {
        var attempts = 0
        assertThrows(CancellationException::class.java) {
            openSessionPreferences({
                attempts++
                throw CancellationException()
            }) { fail("Cancellation is not a store failure") }
        }
        assertEquals(1, attempts)
    }
}
