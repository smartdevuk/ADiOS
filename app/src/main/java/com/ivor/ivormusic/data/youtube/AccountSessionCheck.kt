package com.ivor.ivormusic.data.youtube

import com.ivor.ivormusic.data.YouTubeSession
import org.json.JSONException
import org.json.JSONObject

/**
 * Only an account read can confirm a rejection. A public feed, a history
 * report or an error page can be anonymous even for a working account.
 */
internal fun accountVerdict(body: String): Boolean? {
    if (body.isBlank()) return null
    val root = try { JSONObject(body) } catch (_: JSONException) { return null }
    if (root.has("error")) return null
    val actions = root.optJSONArray("actions")
    for (i in 0 until (actions?.length() ?: 0)) {
        val header = actions?.optJSONObject(i)?.optJSONObject("openPopupAction")
            ?.optJSONObject("popup")?.optJSONObject("multiPageMenuRenderer")
            ?.optJSONObject("header")?.optJSONObject("activeAccountHeaderRenderer")
        if (header != null) return true
    }
    val context = root.optJSONObject("responseContext") ?: return null
    val loggedOut = context.optJSONObject("mainAppWebResponseContext")?.opt("loggedOut") as? Boolean
    if (loggedOut == false) return true
    var signedOut = loggedOut == true
    val tracking = context.optJSONArray("serviceTrackingParams") ?: return loggedOut?.not()
    for (i in 0 until tracking.length()) {
        val params = tracking.optJSONObject(i)?.optJSONArray("params") ?: continue
        for (j in 0 until params.length()) {
            val param = params.optJSONObject(j) ?: continue
            if (param.optString("key") != "logged_in") continue
            when (param.optString("value")) {
                "1" -> return true
                "0" -> signedOut = true
            }
        }
    }
    return if (signedOut) false else null
}

/**
 * Check again at most once, with any rotation from the first response.
 * No replay of account writes and no retry of HTTP failures or offline reads.
 * An inconclusive response leaves both the saved login and UI state intact.
 */
internal fun checkedAccountMenu(
    login: YouTubeSession,
    current: (YouTubeSession) -> YouTubeSession?,
    fetch: (YouTubeSession) -> String,
    noteExpired: (YouTubeSession, Boolean) -> Unit,
): String {
    val first = current(login) ?: return ""
    var sent = first
    repeat(2) { attempt ->
        val body = fetch(sent)
        val live = current(sent) ?: return ""
        when (accountVerdict(body)) {
            true -> {
                noteExpired(sent, false)
                return body
            }
            null -> return ""
            false -> {
                if (live.acceptedRevision != first.acceptedRevision) return ""
                if (attempt == 1) {
                    if (sent.cookies == live.cookies) noteExpired(sent, true)
                    return ""
                }
                sent = live
            }
        }
    }
    return ""
}

/**
 * The network interceptor has already stored any new cookies by the time
 * a browse response arrives. Recover that read without repeating a write,
 * a failure, or the same request with the same credentials.
 */
internal fun readWithRotation(
    endpoint: String,
    sent: YouTubeSession?,
    current: (YouTubeSession) -> YouTubeSession?,
    request: (YouTubeSession?) -> String?,
): String? {
    val body = request(sent) ?: return null
    if (sent == null || endpoint != "browse" ||
        LOGGED_IN_TRACKING_PARAM.find(body)?.groupValues?.get(1) != "0"
    ) return body
    val live = current(sent) ?: return null
    return if (live.cookies != sent.cookies) request(live) else body
}
