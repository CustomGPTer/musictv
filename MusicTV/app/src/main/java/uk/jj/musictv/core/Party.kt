// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.core

import kotlinx.coroutines.flow.MutableStateFlow
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

/** A party: guests scan a second code and add songs or vote. They can't pause, skip or change anything else. */
object Party {
    class Guest(val id: String, @Volatile var name: String) { @Volatile var lastSearch = 0L; @Volatile var seen = System.currentTimeMillis() }

    val on = MutableStateFlow(false)
    /** The host has closed the queue: guests can still vote and look. */
    val locked = MutableStateFlow(false)
    val guests = MutableStateFlow(0)
    @Volatile var code = ""; private set
    private val people = ConcurrentHashMap<String, Guest>()

    fun token(n: Int): String { val b = ByteArray(n); SecureRandom().nextBytes(b); return b.joinToString("") { "%02x".format(it) } }

    fun start() { if (Core.kids != null) return; people.clear(); guests.value = 0; code = token(5); locked.value = false; on.value = true }
    fun stop() { on.value = false; code = ""; people.clear(); guests.value = 0 }

    /** Lets a phone in when its code is right. Returns the key it keeps for the evening. */
    fun join(c: String): String? {
        if (!on.value || code.isEmpty() || c != code || people.size >= 60) return null
        val key = token(12); people[key] = Guest(token(4), "Guest ${people.size + 1}"); guests.value = people.size; return key
    }
    fun who(key: String): Guest? = if (on.value) people[key]?.also { it.seen = System.currentTimeMillis() } else null
}
