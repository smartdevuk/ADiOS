package com.ivor.ivormusic.ui.auth

import com.ivor.ivormusic.data.YouTubeAuthUtils
import java.net.URI
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

internal const val YOUTUBE_COOKIE_ORIGIN = "https://music.youtube.com"
internal const val YOUTUBE_SIGN_IN_PAGE = "https://www.youtube.com/signin?next=%2F"
internal const val YOUTUBE_LOGIN_URL =
    "https://accounts.google.com/ServiceLogin?service=youtube&continue=" +
        "https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26app%3Ddesktop%26next%3D%252F"

private val youtubePages = setOf("www.youtube.com", "m.youtube.com", "music.youtube.com", "youtube.com")
private val loginPages = youtubePages + setOf(
    "accounts.google.com", "accounts.google.co.uk", "accounts.youtube.com",
    "consent.google.com", "consent.youtube.com",
)

// Parse only the authority. Some nested return URLs contain unescaped braces
// or brackets in the query that WebView accepts but java.net.URI rejects.
internal fun signInTargetHost(raw: String?): String? {
    if (raw == null || !raw.startsWith("https://", ignoreCase = true)) return null
    val endOfAuthority = raw.indexOfAny(charArrayOf('/', '?', '#'), startIndex = 8)
    val origin = if (endOfAuthority == -1) raw else raw.substring(0, endOfAuthority)
    val uri = runCatching { URI(origin) }.getOrNull() ?: return null
    if (uri.rawUserInfo != null || uri.port !in setOf(-1, 443)) return null
    return uri.host?.lowercase()
}

internal fun signInHost(raw: String?): String? {
    val host = signInTargetHost(raw) ?: return null
    if (host in loginPages) return host
    // These are account hand-off and recovery prompts on broader Google sites.
    val path = raw?.substringBefore('?')?.substringBefore('#')?.let {
        runCatching { URI(it).rawPath.trimEnd('/') }.getOrNull()
    }
    return when {
        host == "myaccount.google.com" && path == "/accounts/SetOSID" -> host
        host == "gds.google.com" && path in setOf("/web/recoveryoptions", "/web/homeaddress") -> host
        else -> null
    }
}

internal fun isYouTubeLoginResult(raw: String?): Boolean = signInHost(raw) in youtubePages

/** YouTube can publish the session after the page commits, including after returning from 2FA. */
internal suspend fun awaitYouTubeSession(
    atYouTubePage: () -> Boolean,
    readCookies: () -> String?,
    timeoutMillis: Long = 30_000,
): String? = withTimeoutOrNull(timeoutMillis) {
    while (atYouTubePage()) {
        val cookies = readCookies()
        if (cookies != null && YouTubeAuthUtils.missingRequiredCookies(cookies).isEmpty()) return@withTimeoutOrNull cookies
        delay(750)
    }
    null
}
