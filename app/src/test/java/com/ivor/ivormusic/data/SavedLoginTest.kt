package com.ivor.ivormusic.data

import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.mockito.Mockito

/** Recreate the real profile store from the same preferences, without a device or a Google login. */
class SavedLoginTest {
    private fun field(name: String) = ProfileManager::class.java.getDeclaredField(name).apply { isAccessible = true }

    private fun simulateRestart(block: (launch: () -> ProfileManager) -> Unit) {
        val context = Mockito.mock(Context::class.java)
        Mockito.`when`(context.applicationContext).thenReturn(context)
        val fields = listOf("prefsInstance", "sharedProfiles", "sharedActiveId").map(::field)
        val previous = fields.map { it.get(null) }
        @Suppress("UNCHECKED_CAST")
        val accepted = field("accepted").get(null) as MutableMap<String, Long>
        val before = accepted.toMap()
        val prefs = VolatileSharedPreferences()
        prefs.edit().putString("session_cookies", "SID=initial; SAPISID=test").putString("user_name", "Example").commit()
        try {
            block {
                fields.forEach { it.set(null, null) }
                accepted.clear()
                field("prefsInstance").set(null, prefs)
                ProfileManager(context)
            }
        } finally {
            fields.forEachIndexed { i, field -> field.set(null, previous[i]) }
            accepted.clear()
            accepted.putAll(before)
        }
    }

    @Test fun existingLoginAndRotationSurviveRestartUntilSignOut() = simulateRestart { launch ->
        val profiles = launch()
        val before = requireNotNull(profiles.captureSession())
        profiles.mergeSessionCookies(before, mapOf("SID" to "fresh"))
        val restored = launch()
        assertEquals("Example", restored.active().name)
        val session = requireNotNull(restored.captureSession())
        assertEquals(before.profileId, session.profileId)
        assertEquals(before.generation, session.generation)
        assertEquals("fresh", YouTubeAuthUtils.getCookieValue(session.cookies, "SID"))
        restored.replaceWithFreshLocal(session.profileId)
        restored.mergeSessionCookies(session, mapOf("SID" to "late"))
        restored.updateSessionIdentity(session, name = "Old account")
        assertFalse(restored.noteSessionExpired(session, false))
        val after = launch()
        assertTrue(after.active().isLocal)
        assertNull(after.captureSession())
        assertNull(after.cookiesFor(session.profileId))
    }

    @Test fun lateRejectionCannotOverrideUpdatedLoginOrNewerSuccess() = simulateRestart { launch ->
        val profiles = launch()
        val original = requireNotNull(profiles.captureSession())
        profiles.mergeSessionCookies(original, mapOf("SID" to "updated"))
        assertFalse(profiles.noteSessionExpired(original, true))
        val current = requireNotNull(profiles.captureSession())
        assertTrue(profiles.noteSessionExpired(current, false))
        assertFalse(profiles.noteSessionExpired(current, true))
        assertFalse(profiles.active().expired)
        val latest = requireNotNull(profiles.captureSession())
        assertTrue(profiles.noteSessionExpired(latest, true))
        assertTrue(profiles.active().expired)
        assertNotNull(profiles.captureSession())
        assertTrue(profiles.noteSessionExpired(latest, false))
        assertFalse(launch().active().expired)
    }
}
