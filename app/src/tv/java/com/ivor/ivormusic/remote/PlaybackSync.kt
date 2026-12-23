package com.ivor.ivormusic.remote

/** A sync frame reports a sampled position. Delivery time is not the phone's playback clock. */
internal class PlaybackSync {
    data class Action(val seek: Boolean, val speed: Float)

    private var previous: Transport? = null
    private var lastAt = 0L
    private var direction = 0
    private var driftSince = 0L
    private var farBehindSince: Long? = null
    private var catchUpAfter = 0L

    fun next(phone: Transport, localMs: Long, ready: Boolean, now: Long): Action {
        val prior = previous
        val elapsed = now - lastAt
        previous = phone
        lastAt = now
        // The first position is applied by setMediaSource. A changed seek serial
        // means the user moved the playhead, even by a few ms or while paused.
        val seek = when {
            prior == null -> false
            phone.seekSerial != null -> phone.seekSerial != prior.seekSerial
            else -> {
                // ADiOS 1.5: look for actual movement, never an extrapolated
                // backwards jump when a packet arrives late or the phone stalls.
                val moved = phone.position - prior.position
                val travel = (elapsed * maxOf(phone.speed, prior.speed)).toLong()
                moved < -600 || moved > travel + 1250 ||
                    (!prior.playing && !phone.playing && kotlin.math.abs(moved) > 200)
            }
        }
        if (seek || !ready || !phone.playing) {
            direction = 0
            farBehindSince = null
            if (seek) catchUpAfter = now + 10_000
            return Action(seek, phone.speed)
        }

        val drift = phone.position - localMs
        farBehindSince = if (drift > 4500) farBehindSince ?: now else null
        val nextDirection = when {
            drift > 550 -> 1
            drift < -550 -> -1
            drift * direction > 200 -> direction
            else -> 0
        }
        if (nextDirection != direction) {
            direction = nextDirection
            driftSince = now
        }
        if (direction == 0 || now - driftSince < 1200) return Action(false, phone.speed)

        // A sustained, large lead on the phone can require a forward catch-up
        // after initial loading. Never replay a section to correct clock drift.
        if (now >= catchUpAfter && now - (farBehindSince ?: now) >= 2000) {
            direction = 0
            farBehindSince = null
            catchUpAfter = now + 10_000
            return Action(true, phone.speed)
        }
        return Action(false, (phone.speed * (1f + direction * .025f)).coerceIn(.1f, 8f))
    }
}
