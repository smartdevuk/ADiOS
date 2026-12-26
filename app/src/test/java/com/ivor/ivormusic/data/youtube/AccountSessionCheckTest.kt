package com.ivor.ivormusic.data.youtube

import com.ivor.ivormusic.data.YouTubeSession
import org.junit.Assert.*
import org.junit.Test

class AccountSessionCheckTest {
    private val original = YouTubeSession("primary", 5L, "SID=first", "channel")
    private val rotated = original.copy(cookies = "SID=next")
    private var active: YouTubeSession? = original
    private val requests = mutableListOf<YouTubeSession>()
    private val results = mutableListOf<Boolean>()
    private val no = """{"responseContext":{"serviceTrackingParams":[{"params":[{"key":"logged_in","value":"0"}]}]}}"""
    private val yes = no.replace("\"0\"", "\"1\"")

    private fun current(sent: YouTubeSession) = active?.takeIf {
        it.profileId == sent.profileId && it.generation == sent.generation
    }

    private fun checkMenu(fetch: (Int) -> String) = checkedAccountMenu(
        original, ::current, { requests.add(it); fetch(requests.size) },
        { sent, expired ->
            assertNotNull(current(sent))
            results.add(expired)
        },
    )

    @Test fun acceptedAccountDoesNotNeedASecondRequest() {
        active = rotated
        assertEquals(yes, checkMenu { yes })
        assertEquals(listOf(rotated), requests)
        assertEquals(listOf(false), results)
    }

    @Test fun oneAnonymousResultDoesNotEndALogin() {
        assertEquals(yes, checkMenu { if (it == 1) no else yes })
        assertEquals(listOf(original, original), requests)
        assertEquals(listOf(false), results)
    }

    @Test fun checkAgainWithNewCookiesWhenGoogleRotatesTheSession() {
        assertEquals(yes, checkMenu {
            if (it == 1) { active = rotated; no } else yes
        })
        assertEquals(listOf(original, rotated), requests)
        assertEquals(listOf(false), results)
    }

    @Test fun confirmedServerRejectionStillAllowsReauthentication() {
        assertEquals("", checkMenu { no })
        assertEquals(2, requests.size)
        assertEquals(listOf(true), results)
        assertEquals(original, active)
    }

    @Test fun offlineOrUnexpectedResponsesDoNotCountAsRejections() {
        for (body in listOf("", "bad json", "{}", """{"error":{"code":429}}""",
            """{"userText":{"key":"logged_in","value":"0"}}""")) {
            requests.clear()
            assertEquals("", checkMenu { body })
            assertEquals(1, requests.size)
            assertTrue(results.isEmpty())
        }
        requests.clear()
        assertEquals("", checkMenu { if (it == 1) no else "" })
        assertTrue(results.isEmpty())
    }

    @Test fun signOutProfileSwitchAndNewLoginCannotBeUndone() {
        for (replacement in listOf(null, original.copy(profileId = "other"), original.copy(generation = 6))) {
            for (step in 1..2) {
                requests.clear()
                active = original
                assertEquals("", checkMenu {
                    if (it == step) { active = replacement; yes } else no
                })
                assertTrue(results.isEmpty())
                assertEquals(step, requests.size)
            }
        }
        requests.clear()
        assertEquals("", checkMenu { error("login no longer active") })
        assertTrue(requests.isEmpty())
    }

    @Test fun staleNegativeCannotBeatNewerSuccessOrRotation() {
        for (newer in listOf(original.copy(acceptedRevision = 1L), rotated)) {
            requests.clear()
            active = original
            assertEquals("", checkMenu {
                if (it == 2) active = newer
                no
            })
            assertTrue(results.isEmpty())
        }
    }

    @Test fun explicitAccountHeaderOrContextSuppliesVerdict() {
        val header = """{"actions":[{"openPopupAction":{"popup":{"multiPageMenuRenderer":{"header":{"activeAccountHeaderRenderer":{}}}}}}]}"""
        assertEquals(true, accountVerdict(header))
        assertEquals(false, accountVerdict("""{"responseContext":{"mainAppWebResponseContext":{"loggedOut":true}}}"""))
        assertEquals(true, accountVerdict("""{"responseContext":{"mainAppWebResponseContext":{"loggedOut":false}}}"""))
        assertNull(accountVerdict("""{"responseContext":{"mainAppWebResponseContext":{"loggedOut":"unknown"}}}"""))
    }

    @Test fun browseUsesRotatedCookiesOnceWithoutReplayingAnythingElse() {
        active = rotated
        val read = readWithRotation("browse", original, ::current) {
            requests.add(requireNotNull(it))
            if (requests.size == 1) no else yes
        }
        assertEquals(yes, read)
        assertEquals(listOf(original, rotated), requests)
        for (endpoint in listOf("like/like", "subscription/subscribe", "player", "next")) {
            var calls = 0
            readWithRotation(endpoint, original, ::current) { calls++; no }
            assertEquals(1, calls)
        }
    }

    @Test fun browseDoesNotReplayFailureOrResurrectSignedOutSession() {
        var calls = 0
        assertEquals(no, readWithRotation("browse", original, ::current) { calls++; no })
        assertNull(readWithRotation("browse", original, ::current) { calls++; null })
        active = null
        assertNull(readWithRotation("browse", original, ::current) { calls++; no })
        assertEquals(3, calls)
    }
}
