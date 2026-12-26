package com.ivor.ivormusic.data

import android.content.SharedPreferences
import kotlinx.coroutines.CancellationException

/**
 * A failed open can mean Android Keystore is temporarily unavailable. Never
 * delete the saved accounts or the master key shared with Last.fm on this path.
 * Retry once without sleeping on the startup thread. If both attempts fail,
 * use memory only and leave the encrypted store intact for the next launch.
 */
internal fun openSessionPreferences(
    openEncrypted: () -> SharedPreferences,
    onUnavailable: (Exception) -> Unit,
): SharedPreferences {
    repeat(2) { attempt ->
        try {
            return openEncrypted()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            if (attempt == 1) onUnavailable(failure)
        }
    }
    return VolatileSharedPreferences()
}
