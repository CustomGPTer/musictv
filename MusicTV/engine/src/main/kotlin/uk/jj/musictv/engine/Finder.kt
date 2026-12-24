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
        if (p.videos.isEmpty()) p = p.copy(videos = ownUploads(name))
        if (p.songs.isEmpty() && p.videos.isEmpty()) throw EngineException("finder", "Nothing found for $name")
        p.copy(videos = p.videos.map { Names.clean(it, own = it.artistId == id) })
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

    /**
     * The best music video for a song named "artist, title". The catalogue sometimes leaves every official upload out of its
     * answer, so the ordinary video search is asked first, and the artist's own page before settling for anybody else's copy.
     */
    fun videoFor(artist: String, title: String): Track? = kept("v:$artist|$title", 7 * 24 * 60) {
        val q = "$artist $title official video"; val all = ArrayList<Track>()
        fun best(l: List<Track>): Track? { all += l; return pickVideo(artist, title, l)?.takeIf { score(artist, title, it) >= OWN } }
        val v = best(runCatching { np.find(q, Find.VIDEOS).mapNotNull { (it as? Hit.Song)?.t } }.getOrDefault(emptyList()))
            ?: best(uploads(q))
            ?: runCatching { catalogue.search("$artist $title", Find.SONGS).items.mapNotNull { (it as? Hit.Song)?.t }.firstOrNull { isOwn(it, artist) && it.artistId.isNotBlank() }?.let { ownVideo(it.artistId, artist, title) } }.getOrNull()
            ?: pickVideo(artist, title, all.distinctBy { it.id })
        listOfNotNull(v?.let { Names.clean(it.copy(video = true)).copy(title = title, artist = artist) })
    }.firstOrNull()

    /** The video of a song from the artist's own page, so it's certainly theirs. */
    fun ownVideo(artistId: String, artist: String, title: String): Track? =
        pickVideo(artist, title, artist(artistId, artist).videos.filter { it.artistId == artistId })?.copy(title = title, artist = artist, video = true)

    /** Names exactly as the site gives them: once tidied, a stranger's upload looks like the artist's own. */
    private fun uploads(q: String): List<Track> {
        fun ask() = runCatching { catalogue.search(q, Find.VIDEOS).items.mapNotNull { (it as? Hit.Song)?.t } }.getOrDefault(emptyList())
        return ask().ifEmpty { ask() }
    }
    /** Videos on the artist's own channel, for when their page doesn't list any. */
    fun ownUploads(name: String): List<Track> = (runCatching { np.find("$name official video", Find.VIDEOS).mapNotNull { (it as? Hit.Song)?.t } }.getOrDefault(emptyList()).filter { isOwn(it, name) }
        .ifEmpty { uploads("$name official video").filter { isOwn(it, name) } }).map { Names.clean(it, own = true) }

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
        /** The score that says an upload is the artist's own and the song as released. */
        internal const val OWN = 20

        /** The site's always-current list of hits. */
        private const val HITS = "RDCLAK5uy_kmPRjHDECIcuVwnKsx2Ng7fyNgFKWNJFs"

        /** Leaves out podcasts, hour-long loops and ten-second clips. */
        fun playable(t: Track) = t.durationSec == 0L || t.durationSec in 60..900

        private fun who(s: String) = Names.tight(s).removeSuffix("music").ifEmpty { Names.tight(s) }
        /** On the artist's own channel, going by the uploader's name as the site gives it. */
        fun isOwn(t: Track, artist: String): Boolean { val a = who(artist); val u = who(t.artist).let { if (it.startsWith("the$a")) it.removePrefix("the") else it }; return a.isNotEmpty() && (u == a || (a.length >= 4 && u.startsWith(a) && OWN_TAIL.matches(u.removePrefix(a)))) }
        /** What bands and their labels add to a channel's name. */
        private val OWN_TAIL = Regex("(the|official|channel|vevo|tv|band|music|hq|uk|us|topic|records|recordings|parlophone|warner|emi|rca|sony|universal|atlantic|island|columbia|polydor|virgin|rhino)+")

        /** Not the song as its makers released it. */
        private val ODD = Regex("(?i)karaoke|\\bcover|reaction|tribute|sped up|slowed|nightcore|instrumental|tutorial|lesson|\\b8d\\b|remix|bootleg|\\bmix\\b|\\bedit\\b|backing|drumless|no (guitar|bass|drum)|vocals only|acap+ella|choreo|zumba|dance fitness|parody|\\bamv\\b|" +
            "\\bletra|legendad|tradu|subtitul|sub\\.? ?esp|lyric|ao vivo|\\blive\\b|festival|concert|acoustic|#?shorts\\b|\\bsolo\\b|isolated|\\baudio\\b|visuali|\\bteaser|\\btrailer|behind the scenes|making of")
        /** Another person's version, which a channel never shows even when nothing else turns up. */
        private val NEVER = Regex("(?i)\\b\\d{3} ?hz\\b|karaoke|\\bcover\\b|reaction|tribute|sped up|slowed|nightcore|tutorial|lesson|\\b8d\\b|parody|drumless|backing track|\\bteaser|\\btrailer|behind the scenes|making of")

        /** How good an upload is for this song: the artist's own channel first (or their label's, "RATMVEVO"), then anything called official, and other versions last. */
        internal fun score(artist: String, title: String, t: Track): Int {
            // Words that belong to the song's own name ("Live Forever") don't count against it.
            val rest = Regex(Regex.escape(title), RegexOption.IGNORE_CASE).replace(t.title, " ")
            return (if (isOwn(t, artist) || t.artist.endsWith("VEVO")) OWN else 0) + (if (rest.contains("official", true)) 4 else 0) - (if (ODD.containsMatchIn(rest)) 12 else 0)
        }

        /** Whether [text] names this artist: as whole words, or run together when the name is long enough not to turn up by chance. */
        private fun names(text: String, artist: String, tight: String) = Names.key(artist).let { it.isNotEmpty() && " ${Names.key(text)} ".contains(" ${it.removePrefix("the ")} ") } || (tight.length >= 5 && Names.tight(text).contains(tight))

        /** The best upload in [list], whose names must be as the site gave them. */
        fun pickVideo(artist: String, title: String, list: List<Track>): Track? {
            val a = who(artist); val what = Names.key(title).ifEmpty { title.lowercase().trim() }
            fun fits(t: Track): Boolean {
                val k = Names.key(t.title).ifEmpty { t.title.lowercase() }; val rest = Regex(Regex.escape(title), RegexOption.IGNORE_CASE).replace(t.title, " ")
                if ((t.durationSec != 0L && t.durationSec !in 90..720) || NEVER.containsMatchIn(rest)) return false
                if (!k.replace(" ", "").contains(what.replace(" ", "")) && !(what.startsWith("$k ") && k.length > 3)) return false
                return isOwn(t, artist) || names(t.title, artist, a) || names(t.artist, artist, a)
            }
            return list.filter(::fits).maxByOrNull { score(artist, title, it) }
        }
    }
}
