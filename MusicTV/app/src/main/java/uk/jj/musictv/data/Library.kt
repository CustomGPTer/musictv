// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import uk.jj.musictv.engine.Album
import uk.jj.musictv.engine.Artist
import uk.jj.musictv.engine.Heard
import uk.jj.musictv.engine.Names
import uk.jj.musictv.engine.QueueItem
import uk.jj.musictv.engine.Station
import uk.jj.musictv.engine.Track
import java.io.File
import java.util.UUID

@Serializable data class Playlist(val id: String = UUID.randomUUID().toString().take(12), val name: String, val tracks: List<Track> = emptyList(), val sourceId: String = "", val updatedAt: Long = System.currentTimeMillis())
@Serializable data class Play(val track: Track, val at: Long, val plays: Int = 1)
@Serializable data class Blocked(val id: String, val name: String)
/** What was playing last, so Continue listening can put it back. */
@Serializable data class Resume(val queue: List<QueueItem> = emptyList(), val index: Int = 0, val positionMs: Long = 0, val from: String = "", val stationId: String = "", val at: Long = 0)
/** A song that has gone from the site, and the copy suggested in its place. */
@Serializable data class Gone(val id: String, val suggestion: Track? = null, val at: Long = System.currentTimeMillis())

@Serializable data class LibraryData(
    /** Saved songs, newest first. */
    val songs: List<Track> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val albums: List<Album> = emptyList(),
    val stations: List<Station> = emptyList(),
    val history: List<Play> = emptyList(),
    /** Kept in its own small file while the app runs (see [Library.resume]); here for older files and for changes. */
    val resume: Resume = Resume(),
    /** Contexts opened lately (a playlist, a channel, an album), newest first, as "kind:id". */
    val searches: List<String> = emptyList(),
    val blocked: List<Blocked> = emptyList(),
    val notForMe: Set<String> = emptySet(),
    val gone: List<Gone> = emptyList(),
    /** Songs that wouldn't play, and the copy that did. */
    val swaps: Map<String, Track> = emptyMap(),
    /** Lyric timing corrections by song, in milliseconds. */
    val lyricShift: Map<String, Int> = emptyMap(),
    /** Newest albums and singles from followed artists, and the ones already seen. */
    val releases: List<Album> = emptyList(),
    val seenReleases: Set<String> = emptySet(),
    val historyPaused: Boolean = false,
)

/**
 * Everything one listener keeps, in one private file on the TV. Nothing here is ever uploaded; the only
 * copies outside the app are the backup files you choose to make.
 */
@OptIn(FlowPreview::class)
class Library(private val context: Context, private val file: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** What was playing and how far in, in two small files: the place changes every few seconds, the rest of the library doesn't. */
    private val resumeFile = File(file.parentFile, "resume.json"); private val placeFile = File(file.parentFile, "place.json")
    private val _data: MutableStateFlow<LibraryData>
    private val _resume: MutableStateFlow<Resume>
    /** Everything but the place in the song, which has a flow of its own so screens aren't redrawn for it. */
    val data: StateFlow<LibraryData> get() = _data
    val resume: StateFlow<Resume> get() = _resume
    /** The whole library as it stands, the place in the song included. */
    val value: LibraryData get() = _data.value.copy(resume = _resume.value)
    /** One for changes (never held for long), one for writing files. */
    private val changing = Any(); private val saving = Any()
    /** Set when the profile is deleted: nothing is written any more. */
    @Volatile private var closed = false
    /** False after a save failed (full storage, missing folder); the next good save sets it back. */
    @Volatile var lastSaveOk = true; private set

    init {
        val d = (SafeFile.read(file) { json.decodeFromString(LibraryData.serializer(), it) } ?: LibraryData()).let { l -> if (l.everySong().any { Names.isCount(it.artist) }) l.named { if (Names.isCount(it.artist)) it.copy(artist = "", artistId = "") else it } else l }
        val r = (if (resumeFile.exists() || File(resumeFile.path + ".bak").exists()) SafeFile.read(resumeFile) { json.decodeFromString(Resume.serializer(), it) } else null) ?: d.resume
        val at = SafeFile.read(placeFile) { json.decodeFromString(Place.serializer(), it) }
        _data = MutableStateFlow(d.copy(resume = Resume()))
        _resume = MutableStateFlow(if (at != null && at.index == r.index && at.id == r.queue.getOrNull(r.index)?.track?.id) r.copy(positionMs = at.positionMs, at = at.at) else r)
        _data.drop(1).debounce(500).onEach { save(it) }.launchIn(scope)
        _resume.drop(1).debounce(400).onEach { savePlace(it) }.launchIn(scope)
        // From a version that kept it with everything else: moved across straight away.
        if (d.resume.queue.isNotEmpty() && !resumeFile.exists()) scope.launch { savePlace(_resume.value) }
    }

    @Serializable private data class Place(val index: Int, val id: String, val positionMs: Long, val at: Long)
    private var savedResume: Resume? = null

    /** The list is written only when it changes; how far into the song is a line of its own. */
    private fun savePlace(r: Resume): Boolean = synchronized(saving) {
        if (closed) return false
        val was = savedResume; var ok = true
        if (was == null || was.queue != r.queue || was.index != r.index || was.from != r.from || was.stationId != r.stationId) { ok = SafeFile.write(resumeFile, json.encodeToString(Resume.serializer(), r)); savedResume = r.takeIf { ok } }
        ok && SafeFile.write(placeFile, json.encodeToString(Place.serializer(), Place(r.index, r.queue.getOrNull(r.index)?.track?.id ?: "", r.positionMs, r.at)))
    }

    /** Checked, atomic save: a failed write leaves the last good file in place and never throws. */
    private fun save(d: LibraryData): Boolean = synchronized(saving) {
        if (closed) return false
        lastSaveOk = SafeFile.write(file, json.encodeToString(LibraryData.serializer(), d.copy(resume = Resume())))
        lastSaveOk
    }

    /** Saves straight away on the calling thread. Call from a background thread. */
    fun flushNow(): Boolean = save(_data.value) && savePlace(_resume.value)
    fun flushAsync() { scope.launch { flushNow() } }
    /** Stops all saving; used when the profile is deleted. */
    fun close() { closed = true; scope.cancel() }
    fun update(f: (LibraryData) -> LibraryData) { synchronized(changing) { set(f(value)) } }
    private fun set(d: LibraryData) { if (d.resume !== _resume.value) _resume.value = d.resume; _data.value = d.copy(resume = Resume()) }
    /** Where the music has got to. */
    fun setResume(r: Resume) { synchronized(changing) { _resume.value = r } }

    // ---- songs whose artist was never kept ----
    private fun LibraryData.everySong() = songs + playlists.flatMap { it.tracks } + history.map { it.track } + resume.queue.map { it.track }
    private fun LibraryData.named(f: (Track) -> Track) = copy(songs = songs.map(f), playlists = playlists.map { it.copy(tracks = it.tracks.map(f)) }, history = history.map { it.copy(track = f(it.track)) }, resume = resume.copy(queue = resume.queue.map { it.copy(track = f(it.track)) }))
    /** Albums that can say who sings the songs kept without a name. */
    fun nameless(): List<Album> = value.everySong().filter { !it.isLocal && it.artist.isBlank() && it.albumId.isNotBlank() }.distinctBy { it.albumId }.map { Album(it.albumId, it.album) }
    fun nameFrom(album: List<Track>) { val by = album.associateBy { it.id }; update { d -> d.named { t -> val n = by[t.id]; if (t.artist.isBlank() && n != null) t.copy(artist = n.artist, artistId = n.artistId) else t } } }

    // ---- saved songs ----
    fun isSaved(id: String) = value.songs.any { it.id == id }
    fun save(t: Track) = update { d -> if (d.songs.any { it.id == t.id }) d else d.copy(songs = listOf(t) + d.songs) }
    fun unsave(id: String) = update { d -> d.copy(songs = d.songs.filterNot { it.id == id }) }
    /** Returns true when the song is now saved. */
    fun toggle(t: Track): Boolean { val on = !isSaved(t.id); if (on) save(t) else unsave(t.id); return on }

    // ---- playlists ----
    fun createPlaylist(name: String, tracks: List<Track> = emptyList(), sourceId: String = ""): String {
        val p = Playlist(name = name.take(60), tracks = tracks.distinctBy { it.id }, sourceId = sourceId)
        update { it.copy(playlists = listOf(p) + it.playlists) }
        return p.id
    }
    private fun list(id: String, f: (Playlist) -> Playlist) = update { d -> d.copy(playlists = d.playlists.map { if (it.id == id) f(it).copy(updatedAt = System.currentTimeMillis()) else it }) }
    fun rename(id: String, name: String) = list(id) { it.copy(name = name.take(60)) }
    fun deletePlaylist(id: String) = update { d -> d.copy(playlists = d.playlists.filterNot { it.id == id }) }
    fun addTo(id: String, tracks: List<Track>) = list(id) { p -> p.copy(tracks = (p.tracks + tracks).distinctBy { it.id }) }
    fun removeFrom(id: String, trackId: String) = list(id) { p -> p.copy(tracks = p.tracks.filterNot { it.id == trackId }) }
    fun move(id: String, trackId: String, delta: Int) = list(id) { p ->
        val from = p.tracks.indexOfFirst { it.id == trackId }; val to = from + delta
        if (from < 0 || to !in p.tracks.indices) p else p.copy(tracks = p.tracks.toMutableList().apply { add(to, removeAt(from)) })
    }

    // ---- artists, albums, channels ----
    fun follows(a: Artist) = value.artists.any { it.id == a.id }
    fun toggleFollow(a: Artist): Boolean { val on = !follows(a); update { d -> d.copy(artists = if (on) listOf(a) + d.artists else d.artists.filterNot { it.id == a.id }) }; return on }
    fun hasAlbum(id: String) = value.albums.any { it.id == id }
    fun toggleAlbum(a: Album): Boolean { val on = !hasAlbum(a.id); update { d -> d.copy(albums = if (on) listOf(a) + d.albums else d.albums.filterNot { it.id == a.id }) }; return on }
    fun saveStation(s: Station) = update { d -> d.copy(stations = if (d.stations.any { it.id == s.id }) d.stations.map { if (it.id == s.id) s else it } else d.stations + s) }
    fun deleteStation(id: String) = update { d -> d.copy(stations = d.stations.filterNot { it.id == id }) }

    // ---- history ----
    fun heard(t: Track, paused: Boolean) {
        if (paused || value.historyPaused) return
        update { d ->
            val before = d.history.firstOrNull { it.track.id == t.id }
            d.copy(history = (listOf(Play(t, System.currentTimeMillis(), (before?.plays ?: 0) + 1)) + d.history.filterNot { it.track.id == t.id }).take(3000))
        }
    }
    fun forget(id: String) = update { d -> d.copy(history = d.history.filterNot { it.track.id == id }) }
    fun clearHistory() = update { it.copy(history = emptyList(), resume = Resume()) }
    fun prune(days: Int) { if (days <= 0) return; val cut = System.currentTimeMillis() - days * 86_400_000L; update { d -> if (d.history.none { it.at < cut }) d else d.copy(history = d.history.filter { it.at >= cut }) } }
    fun forMixes(): List<Heard> = value.history.map { Heard(it.track, it.at, it.plays) }

    // ---- filters ----
    fun notForMe(t: Track) = update { it.copy(notForMe = (it.notForMe + t.id).toList().takeLast(2000).toSet()) }
    fun block(id: String, name: String) = update { d -> if (d.blocked.any { Names.sameArtist(it.name, name) }) d else d.copy(blocked = d.blocked + Blocked(id, name)) }
    fun unblock(name: String) = update { d -> d.copy(blocked = d.blocked.filterNot { it.name == name }) }
    fun allowed(t: Track): Boolean = t.id !in value.notForMe && value.blocked.none { b -> (b.id.isNotBlank() && b.id == t.artistId) || Names.sameArtist(b.name, t.artist.split(',', '&').first()) }

    fun addSearch(q: String) = update { d -> d.copy(searches = (listOf(q) + d.searches.filterNot { it.equals(q, true) }).take(20)) }
    fun shiftLyrics(id: String, ms: Int) = update { d -> d.copy(lyricShift = if (ms == 0) d.lyricShift - id else (d.lyricShift + (id to ms)).entries.toList().takeLast(500).associate { it.key to it.value }) }

    // ---- songs that have gone ----
    fun swap(from: String, to: Track) = update { d -> d.copy(swaps = (d.swaps + (from to to)).entries.toList().takeLast(400).associate { it.key to it.value }) }
    fun setGone(g: Gone) = update { d -> d.copy(gone = d.gone.filterNot { it.id == g.id } + g) }
    fun notGone(id: String) = update { d -> if (d.gone.none { it.id == id }) d else d.copy(gone = d.gone.filterNot { it.id == id }) }
    /** Puts the suggested copy everywhere the old song was. */
    fun acceptReplacement(id: String, to: Track) = update { d ->
        fun List<Track>.swapped() = map { if (it.id == id) to else it }.distinctBy { it.id }
        d.copy(songs = d.songs.swapped(), playlists = d.playlists.map { it.copy(tracks = it.tracks.swapped()) }, gone = d.gone.filterNot { it.id == id })
    }
    /** Every streamed song worth checking: saved, or in a playlist. */
    fun keepers(): List<Track> = (value.songs + value.playlists.flatMap { it.tracks }).filter { !it.isLocal }.distinctBy { it.id }

    // ---- backup ----
    /** Both libraries together: nothing here is lost. Returns how many songs and playlists were new. */
    fun merge(o: LibraryData): Pair<Int, Int> {
        var songs = 0; var lists = 0
        update { d ->
            val add = o.songs.distinctBy { it.id }.filter { s -> d.songs.none { it.id == s.id } }; songs = add.size
            val pls = d.playlists.toMutableList()
            for (p in o.playlists.distinctBy { it.id }) {
                val i = pls.indexOfFirst { it.id == p.id || it.name.equals(p.name, true) }
                if (i >= 0) { val more = p.tracks.filter { t -> pls[i].tracks.none { it.id == t.id } }; if (more.isNotEmpty()) { pls[i] = pls[i].copy(tracks = (pls[i].tracks + more).distinctBy { it.id }); lists++ } }
                else { pls += p.copy(tracks = p.tracks.distinctBy { it.id }); lists++ }
            }
            d.copy(songs = d.songs + add, playlists = pls, artists = (d.artists + o.artists).distinctBy { it.id }, albums = (d.albums + o.albums).distinctBy { it.id },
                stations = (d.stations + o.stations).distinctBy { it.id }, blocked = (d.blocked + o.blocked).distinctBy { it.name }, notForMe = d.notForMe + o.notForMe,
                history = (d.history + o.history).sortedByDescending { it.at }.distinctBy { it.track.id }.take(3000), lyricShift = o.lyricShift + d.lyricShift, swaps = o.swaps + d.swaps)
        }
        return songs to lists
    }

    /** Replaces everything and saves at once. Returns false (and keeps the old data) if it couldn't be saved. */
    fun replaceAll(d: LibraryData): Boolean { if (!save(d)) return false; synchronized(changing) { set(d) }; return true }
}
