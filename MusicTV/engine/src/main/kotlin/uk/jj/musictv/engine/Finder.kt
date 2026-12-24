// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.engine

import java.util.concurrent.ConcurrentHashMap

/**
 * Every way of finding music, each with a second way behind it: the music catalogue first (proper names,
 * covers, artists, albums), then the main engine. So a change on the site rarely empties a screen.
 */
class Finder(val catalogue: Catalogue, private val np: NewPipeEngine) {
    private val memo = ConcurrentHashMap<String, Pair<Long, Any>>()

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> kept(key: String, minutes: Int, worth: (T) -> Boolean = { true }, load: () -> T): T {
        memo[key]?.let { if (System.currentTimeMillis() - it.first < minutes * 60_000L) return it.second as T }
        val v = load()
        if (!worth(v)) return v
        if (memo.size > 300) memo.entries.sortedBy { it.value.first }.take(100).forEach { memo.remove(it.key) }
        memo[key] = System.currentTimeMillis() to v
        return v
    }

    /** The first page of results; [next] continues it. Names are tidied ("(Official Video)" and channel names go). */
    fun search(q: String, kind: Find, next: Any? = null): Paged<Hit> {
        if (next != null) return Paged(tidy(catalogue.search(q, kind, next as String).items), null)
        // An empty answer isn't remembered, so trying again really asks again.
        return kept("s:$kind:${q.lowercase().trim()}", 60, { it.items.isNotEmpty() }) {
            // The catalogue sometimes answers "nothing" for a moment: ask twice, then use the main engine.
            var page = runCatching { catalogue.search(q, kind) }.getOrNull()
            if (page == null || page.items.isEmpty()) page = runCatching { catalogue.search(q, kind) }.getOrNull()?.takeIf { it.items.isNotEmpty() }
            if (page != null) Paged(tidy(page.items), page.next)
            else {
                val other = runCatching { np.find(q, kind) }
                val hits = other.getOrNull().orEmpty().ifEmpty { if (kind == Find.SONGS) np.find(q, Find.VIDEOS) else other.getOrThrow() }
                Paged(tidy(hits), null)
            }
        }
    }

    private fun tidy(l: List<Hit>) = l.map { if (it is Hit.Song) Hit.Song(Names.clean(it.t)) else it }.distinctBy { it.key }

    fun songs(q: String, kind: Find = Find.SONGS): List<Track> = search(q, kind).items.mapNotNull { (it as? Hit.Song)?.t }

    /** Songs that go with this one, without the song itself. */
    fun radio(t: Track): List<Track> = kept("r:${t.id}", 180) {
        val a = runCatching { catalogue.radio(t.id) }.getOrDefault(emptyList())
        (if (a.size > 5) a else (a + runCatching { np.mix(t.id) }.getOrDefault(emptyList()))).ifEmpty { throw EngineException("finder", "No mix for that song") }
    }.map(Names::clean).filter { it.id != t.id && playable(it) }.distinctBy { Names.songKey(it) }.filter { Names.songKey(it) != Names.songKey(t) }

    fun artist(id: String, name: String): ArtistPage = kept("a:$id", 360) {
        val page = runCatching { catalogue.artist(id) }.getOrNull()
        var p = page ?: ArtistPage(Artist(id, name))
        // Some connections get a page without songs or albums: fill the gaps from search.
        if (p.songs.isEmpty()) p = p.copy(songs = runCatching { songs(name).filter { Names.sameArtist(it.artist.split(',', '&').first(), name) } }.getOrDefault(emptyList()))
        if (p.albums.isEmpty()) p = p.copy(albums = runCatching { search(name, Find.ALBUMS).items.mapNotNull { (it as? Hit.Record)?.a }.filter { Names.sameArtist(it.artist, name) } }.getOrDefault(emptyList()))
        if (p.videos.isEmpty()) p = p.copy(videos = runCatching { songs("$name official video", Find.VIDEOS).filter { Names.sameArtist(it.artist, name) } }.getOrDefault(emptyList()))
        if (p.songs.isEmpty() && p.videos.isEmpty()) throw EngineException("finder", "Nothing found for $name")
        p.copy(videos = p.videos.map(Names::clean))
    }

    fun album(a: Album): TrackList = kept("b:${a.id}", 720) { runCatching { catalogue.album(a.id) }.getOrElse { runCatching { catalogue.album(a.id) }.getOrThrow() } }

    fun playlist(id: String): TrackList = kept("p:$id", 30) {
        val first = runCatching { catalogue.playlist(id) }.getOrNull()
        if (first == null) np.playlist(id).let { it.copy(tracks = it.tracks.map(Names::clean)) }
        else {
            val all = ArrayList(first.tracks); var next = first.next; var guard = 0
            while (next != null && all.size < 1500 && guard++ < 20) { val more = runCatching { catalogue.playlist(id, next!!) }.getOrNull() ?: break; if (more.tracks.isEmpty()) break; all += more.tracks; next = more.next }
            first.copy(tracks = all.map(Names::clean).distinctBy { it.id }, next = null)
        }
    }

    /** The site's own charts for this country, as playlists. */
    fun charts(): List<ListRef> = kept("charts", 360, { it.isNotEmpty() }) { catalogue.charts().mapNotNull { (it as? Hit.Listing)?.p }.filter { !it.title.contains("podcast", true) } }

    /** What everyone is playing: today's top music videos here, then a current-hits list, then the main engine's own trends. */
    fun trending(): List<Track> = kept("trending", 120) {
        val list = runCatching { charts() }.getOrDefault(emptyList())
        val chart = listOf("daily top music videos", "top 100 music videos", "top 100 songs", "trending 20").firstNotNullOfOrNull { w -> list.firstOrNull { it.title.contains(w, true) } }
        val a = chart?.let { runCatching { playlist(it.id).tracks }.getOrNull() }.orEmpty().take(60)
        val b = if (a.size >= 20) emptyList() else runCatching { playlist(HITS).tracks }.getOrDefault(emptyList())
        val all = (a + b).ifEmpty { np.trending().map(Names::clean) }
        all.filter(::playable).distinctBy { Names.songKey(it) }.ifEmpty { throw EngineException("finder", "No chart") }
    }

    /** An artist's newest albums and singles (this year and last), newest first as the site lists them. */
    fun newestFrom(a: Artist, year: Int): List<Album> = artist(a.id, a.name).let { p -> (p.singles.take(6) + p.albums.take(4)).filter { (it.year.toIntOrNull() ?: 0) >= year - 1 }.sortedByDescending { it.year.toIntOrNull() ?: 0 } }

    fun suggestions(q: String): List<String> = np.suggestions(q)
    fun track(id: String): Track = Names.clean(np.track(id))

    /** The best music video for a song named "artist, title". */
    fun videoFor(artist: String, title: String): Track? = kept("v:$artist|$title", 7 * 24 * 60) {
        val found = songs("$artist $title official video", Find.VIDEOS)
        listOfNotNull(pickVideo(artist, title, found) ?: pickVideo(artist, title, runCatching { np.find("$artist $title official video", Find.VIDEOS).mapNotNull { (it as? Hit.Song)?.t } }.getOrDefault(emptyList())))
    }.firstOrNull()

    /** Another upload of a song that has gone or won't play. */
    fun replacement(t: Track): Track? {
        val c = Names.clean(t)
        val q = "${c.artist} ${c.title}".trim()
        return Replace.pick(t, runCatching { songs(q) }.getOrDefault(emptyList())) ?: Replace.pick(t, runCatching { songs(q, Find.VIDEOS) }.getOrDefault(emptyList()))
            ?: Replace.pick(t, runCatching { np.find(q, Find.VIDEOS).mapNotNull { (it as? Hit.Song)?.t } }.getOrDefault(emptyList()))
    }

    /** A sing-along copy: the music without the main voice, words on screen. */
    fun karaoke(t: Track): Track? {
        val c = Names.clean(t); val want = Names.key(c.title)
        val words = Regex("(?i)\\b(karaoke|instrumental|sing[- ]?along)\\b")
        return (runCatching { np.find("${c.title} ${c.artist} karaoke", Find.VIDEOS) }.getOrDefault(emptyList())).mapNotNull { (it as? Hit.Song)?.t }
            .filter { words.containsMatchIn(it.title) && Names.key(it.title).contains(want) }
            .minByOrNull { x -> (if (Regex("(?i)karaoke").containsMatchIn(x.title)) 0 else 5) + (if (t.durationSec > 0) kotlin.math.abs(x.durationSec - t.durationSec) / 10 else 0) }
            ?.copy(title = "${c.title} (karaoke)", artist = c.artist, video = true)
    }

    companion object {
        /** The site's always-current list of hits. */
        private const val HITS = "RDCLAK5uy_kmPRjHDECIcuVwnKsx2Ng7fyNgFKWNJFs"

        /** Leaves out podcasts, hour-long loops and ten-second clips. */
        fun playable(t: Track) = t.durationSec == 0L || t.durationSec in 60..900

        fun pickVideo(artist: String, title: String, list: List<Track>): Track? {
            val who = Names.key(artist); val what = Names.key(title)
            val odd = Regex("(?i)\\b(karaoke|cover|reaction|tribute|sped up|slowed|nightcore|instrumental|tutorial|lesson|8d)\\b")
            return list.filter { t -> val k = Names.key(t.title); (k.contains(what) || what.contains(k) && k.length > 3) && !odd.containsMatchIn(t.title) && t.durationSec in 90..720 && (Names.key(t.artist).contains(who.substringBefore(" ").ifBlank { who }) || k.contains(who)) }
                .maxByOrNull { t -> var s = 0
                    if (Regex("(?i)official").containsMatchIn(t.title)) s += 4
                    if (Regex("(?i)lyric|audio|visuali").containsMatchIn(t.title)) s -= 3
                    if (Regex("(?i)\\blive\\b|concert|acoustic").containsMatchIn(t.title)) s -= 3
                    if (Names.key(Names.artist(t.artist)) == who) s += 5
                    s }?.let { Names.clean(it.copy(video = true)).copy(title = title, artist = artist) }
        }
    }
}
