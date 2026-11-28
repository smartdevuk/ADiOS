package com.ivor.ivormusic.util

/** Shared by logcat, the in-memory log and the crash/bug reporter. */
internal object DiagnosticPrivacy {
    private const val REDACTED = "[private diagnostic omitted]"

    // Discard the whole message, including folded headers or multi-line payloads.
    private val credential = Regex(
        """\b(?:set-cookie|cookie|authorization|proxy-authorization|x-goog-visitor-id|""" +
            """x-goog-pageid|x-goog-authuser|(?:access|refresh|id)[_-]?token|visitorData|""" +
            """password|passwd|login_info|(?:__Secure-|__Host-)[\w-]+|(?:H|S|L|O|D)?SID(?:CC|TS)?|""" +
            """APISID|SAPISID)\s*["']?\s*[:=]|\b(?:Bearer|SAPISID(?:1P|3P)?HASH)\s+\S""",
        RegexOption.IGNORE_CASE
    )
    private val url = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)

    fun message(text: String): String {
        if (credential.containsMatchIn(text)) return REDACTED
        // Media URLs can include signed bearer parameters and account identifiers.
        return url.replace(text, "[URL]")
    }

    /** Exception messages from parsers and HTTP clients may echo an entire input payload. */
    fun stackTrace(throwable: Throwable): String = buildString {
        var current: Throwable? = throwable
        val seen = mutableSetOf<Throwable>()
        while (current != null && seen.add(current)) {
            if (isNotEmpty()) append("Caused by: ")
            appendLine(current.javaClass.name)
            for (frame in current.stackTrace.take(12)) appendLine("    at $frame")
            current = current.cause
        }
    }
}
