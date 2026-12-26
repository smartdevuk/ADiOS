package com.ivor.ivormusic.data

import okhttp3.CacheControl
import okhttp3.Cookie
import okhttp3.HttpUrl
import okhttp3.Request
import java.io.IOException

/**
 * The login a request is being sent for.
 *
 * A session is a login incarnation, not a frozen cookie jar. Google rotates the
 * session cookies while the app is using them, and a rotation keeps the same
 * [generation] - only signing in or out bumps it. That distinction is the whole
 * point of this type: comparing cookie strings to ask "is this still the
 * session I started with" answers no every time Google rotates a cookie, which
 * is how video history reporting used to stop partway through a video on a
 * perfectly valid account.
 *
 * [cookies] is a snapshot and goes stale on its own. Re-read it through
 * [SessionManager.currentSession] before each use rather than replaying a held
 * copy.
 */
internal data class YouTubeSession(
    val profileId: String,
    val generation: Long,
    val cookies: String,
    /**
     * The brand channel this login acts as, or null for the Google account's
     * personal channel. Sent with every call ([authenticate],
     * [com.ivor.ivormusic.data.youtube.BrandChannelInterceptor]); without it
     * YouTube answers as the personal channel whatever the profile shows.
     */
    val pageId: String? = null,
    /** Successful replies for this profile since launch. Never persisted or sent. */
    val acceptedRevision: Long = 0L,
) {
    /** Never log a cookie string: KLog's release ring buffer ends up in bug reports. */
    override fun toString(): String = "YouTubeSession(profileId=$profileId, generation=$generation)"
}

// These are the YouTube web origins used by the account APIs, extractor and watch
// history pings. A media CDN, Google API, image host or login host needs no copy
// of the YouTube website cookie jar.
private val sessionHosts = setOf("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com", "s.youtube.com")

internal fun HttpUrl.acceptsYouTubeSession(): Boolean =
    isHttps && port == 443 && encodedUsername.isEmpty() && encodedPassword.isEmpty() &&
        host in sessionHosts

internal fun isYouTubeAccountHeader(name: String): Boolean =
    name.equals("Cookie", ignoreCase = true) || name.equals("Authorization", ignoreCase = true) ||
        name.equals("X-Goog-AuthUser", ignoreCase = true) || name.equals("X-Goog-PageId", ignoreCase = true)

private val privateRequestCache = CacheControl.Builder().noCache().noStore().build()

/** Keep the request headers, authenticated pages and Set-Cookie responses out of the shared HTTP disk cache. */
internal fun Request.Builder.withYouTubeSession(session: YouTubeSession): Request.Builder =
    header("Cookie", session.cookies)
        .cacheControl(privateRequestCache)
        .tag(YouTubeSession::class.java, session)

/** Check each actual network hop, including follow-up requests created inside OkHttp. */
internal fun checkSessionDestination(initial: HttpUrl, destination: HttpUrl) {
    if (!initial.acceptsYouTubeSession() || !destination.acceptsYouTubeSession() ||
        initial.host != destination.host
    ) {
        throw IOException("Refused to send a YouTube session to a different origin")
    }
}

/**
 * Refreshes only. A blank or already-expired cookie is a deletion, and applying
 * one of those is how a single unlucky response could sign the user out.
 */
internal fun sessionCookieUpdates(cookies: List<Cookie>, nowMs: Long): Map<String, String> =
    cookies.asSequence()
        .filter { it.value.isNotBlank() && it.expiresAt > nowMs }
        .associate { it.name to it.value }

/**
 * Fold [updates] into [current], skipping any cookie whose value has changed
 * since this request went out carrying [sent].
 *
 * Several authenticated calls are usually in flight together and come back in
 * an arbitrary order. Without this, the last response to land wins and an older
 * one quietly rolls a newer rotation back to the value it replaced.
 */
internal fun mergeSessionCookieUpdates(sent: String, current: String, updates: Map<String, String>): String =
    YouTubeAuthUtils.mergeCookies(current, updates.filterKeys { name ->
        YouTubeAuthUtils.getCookieValue(sent, name) == YouTubeAuthUtils.getCookieValue(current, name)
    })
