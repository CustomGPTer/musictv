// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.data

import android.content.Context
import uk.jj.musictv.engine.Artist
import uk.jj.musictv.engine.Names
import uk.jj.musictv.engine.Track
import uk.jj.musictv.engine.sha256Hex
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * One person on the TV. Each profile has its own songs, playlists, history and mixes (its own library file).
 * A Kids profile only ever plays what a grown-up has approved.
 */
@Serializable
data class Profile(
    val id: String = UUID.randomUUID().toString().take(8),
    val name: String,
    val colour: Int = 0,
    val icon: Int = 0,
    val kids: Boolean = false,
    val pinHash: String = "",
    /** Hash of the code shown once when the PIN was made, for when it's forgotten. */
    val pinCodeHash: String = "",
    /** Kids: approved artists, songs and playlists (each playlist is a copy, so it can't change by itself). */
    val okArtists: List<Artist> = emptyList(),
    val okSongs: List<Track> = emptyList(),
    val okLists: List<Playlist> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
) {
    val locked get() = pinHash.isNotBlank()

    /**
     * Whether a Kids profile may play this song. One marked explicit only ever passes on its own, never because its artist
     * or a playlist it's in was allowed. An artist is known by their own page, not by name: anyone can put a name in a title.
     */
    fun approves(t: Track): Boolean {
        if (!kids || okSongs.any { it.id == t.id }) return true
        if (rude(t)) return false
        return okLists.any { l -> l.tracks.any { it.id == t.id && !rude(it) } } || (!t.isLocal && t.artistId.isNotBlank() && okArtists.any { it.id == t.artistId })
    }
}

private fun rude(t: Track) = t.explicit || Names.saysExplicit(t.title)

/** How many of [tracks] stay hidden from [p] even once the whole list is allowed. */
fun leftOut(p: Profile, tracks: List<Track>): Int = tracks.count { t -> rude(t) && p.okSongs.none { it.id == t.id } }

object Pin {
    fun hash(pin: String, salt: String = "musictv") = sha256Hex("$salt:$pin")

    /** Eight numbers to write down, for the day the PIN is forgotten. */
    fun code(): String = java.security.SecureRandom().let { r -> (1..8).joinToString("") { "${r.nextInt(10)}" } }
    fun codeHash(code: String) = hash(code.filter { it.isDigit() }, "musictv-code")
}

class Profiles(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val file = File(context.filesDir, "data/profiles.json").apply { parentFile?.mkdirs() }
    private val prefs = context.getSharedPreferences("musictv_profiles", Context.MODE_PRIVATE)

    private val _list = MutableStateFlow(load())
    val list: StateFlow<List<Profile>> = _list

    private val _active = MutableStateFlow(prefs.getString("active", null)?.takeIf { id -> _list.value.any { it.id == id } } ?: _list.value.first().id)
    val active: StateFlow<String> = _active
    val current: Profile get() = _list.value.firstOrNull { it.id == _active.value } ?: _list.value.first()

    private fun load(): List<Profile> = SafeFile.read(file) { json.decodeFromString(ListSerializer(Profile.serializer()), it) }
        ?.takeIf { it.isNotEmpty() } ?: listOf(Profile(id = "main", name = "Me", colour = 0, icon = 0))

    /** False after a failed save; the profiles stay as they are on screen and the last good file is kept. */
    @Volatile var lastSaveOk = true; private set
    @Synchronized private fun save() { lastSaveOk = SafeFile.write(file, json.encodeToString(ListSerializer(Profile.serializer()), _list.value)) }

    fun libraryFile(id: String): File = File(context.filesDir, "data/profiles/$id/library.json").apply { parentFile?.mkdirs() }

    fun select(id: String) {
        if (_list.value.none { it.id == id }) return
        prefs.edit().putString("active", id).apply()
        _active.value = id
    }

    fun add(p: Profile): Profile { synchronized(this) { _list.value = _list.value + p; save() }; return p }

    fun update(id: String, f: (Profile) -> Profile) = synchronized(this) {
        _list.value = _list.value.map { if (it.id == id) f(it) else it }; save()
    }

    /** Removes a profile and its folder. [beforeFiles] runs first so its open library can be closed. */
    fun delete(id: String, beforeFiles: (String) -> Unit = {}) = synchronized(this) {
        if (_list.value.size <= 1) return@synchronized
        _list.value = _list.value.filterNot { it.id == id }; save()
        beforeFiles(id)
        File(context.filesDir, "data/profiles/$id").deleteRecursively()
        if (_active.value == id) select(_list.value.first().id)
    }

    /** Replaces the whole list in one save (used by restore). */
    fun replaceAll(list: List<Profile>): Boolean = synchronized(this) {
        val old = _list.value
        _list.value = list; save()
        if (!lastSaveOk) { _list.value = old; save() }
        if (_list.value.none { it.id == _active.value }) select(_list.value.first().id)
        lastSaveOk
    }

    fun allowArtist(pid: String, a: Artist) = update(pid) { p -> if (p.okArtists.any { it.id == a.id }) p else p.copy(okArtists = p.okArtists + a) }
    fun allowSong(pid: String, t: Track) = update(pid) { p -> if (p.okSongs.any { it.id == t.id }) p else p.copy(okSongs = p.okSongs + t) }
    fun allowList(pid: String, l: Playlist) = update(pid) { p -> p.copy(okLists = p.okLists.filterNot { it.id == l.id } + l) }

    fun exportJson(): String = json.encodeToString(ListSerializer(Profile.serializer()), _list.value.map { it.copy(pinHash = "", pinCodeHash = "") })
}
