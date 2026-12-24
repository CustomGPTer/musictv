// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** When someone last touched the remote, and whether the dim view is up. */
object Idle {
    @Volatile var lastInput: Long = android.os.SystemClock.elapsedRealtime(); private set
    var dim by mutableStateOf(false)
    /** The dim view has fully faded in, so nothing behind it needs drawing or moving. */
    var covered by mutableStateOf(false)
    /** "Still listening?" is on screen. */
    var asking by mutableStateOf(false)

    /** Records a key press. Returns true when it only woke the dim view (so it does nothing else). */
    fun wake(): Boolean {
        lastInput = android.os.SystemClock.elapsedRealtime()
        covered = false
        if (asking) { asking = false; dim = false; return true }
        if (dim) { dim = false; return true }
        return false
    }
    /** Someone is there (a phone was used), without waking a dimmed screen. */
    fun touch() { lastInput = android.os.SystemClock.elapsedRealtime(); asking = false }
    fun idleMs() = android.os.SystemClock.elapsedRealtime() - lastInput
}
