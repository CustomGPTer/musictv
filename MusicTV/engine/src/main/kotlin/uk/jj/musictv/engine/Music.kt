// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.engine

import kotlinx.serialization.Serializable
import kotlin.math.abs

/** One song, music video, or a file on a USB stick. */
@Serializable
data class Track(
    val id: String,
    val title: String,
    val artist: String = "",
    val artistId: String = "",
    val album: String = "",
    val albumId: String = "",
    val durationSec: Long = 0,
    val thumb: String = "",
    /** True for a music video, false for a song from the catalogue. */
    val video: Boolean = false,
    val explicit: Boolean = false,
    /** Address of a file on this TV or a USB drive; blank for everything that streams. */
    val uri: String = "",
) {
    val isLocal: Boolean get() = uri.isNotEmpty()
    /** Square cover (or the video's picture) at about [px] pixels. */
    fun art(px: Int = 480): String = Art.sized(thumb.ifBlank { if (isLocal) "" else Art.still(id) }, px)
    /** Wide picture for backdrops: the video still, which exists for every streamed song. */
    val wide: String get() = if (isLocal) thumb else "https://i.ytimg.com/vi/$id/hq720.jpg"
    val still: String get() = if (isLocal) thumb else Art.still(id)
}

@Serializable data class Artist(val id: String, val name: String, val thumb: String = "", val note: String = "") {
    fun art(px: Int = 360) = Art.sized(thumb, px)
}
@Serializable data class Album(val id: String, val title: String, val artist: String = "", val year: String = "", val thumb: String = "", val kind: String = "Album", val explicit: Boolean = false) {
    fun art(px: Int = 360) = Art.sized(thumb, px)
}
@Serializable data class ListRef(val id: String, val title: String, val by: String = "", val thumb: String = "", val count: Int = -1) {
    fun art(px: Int = 360) = Art.sized(thumb, px)
}

sealed interface Hit {
    data class Song(val t: Track) : Hit
    data class Person(val a: Artist) : Hit
    data class Record(val a: Album) : Hit
    data class Listing(val p: ListRef) : Hit
    val key: String get() = when (this) { is Song -> "t" + t.id; is Person -> "a" + a.id; is Record -> "b" + a.id; is Listing -> "p" + p.id }
}

enum class Find(val label: String) { SONGS("Songs"), VIDEOS("Videos"), ARTISTS("Artists"), ALBUMS("Albums"), PLAYLISTS("Playlists") }

data class ArtistPage(
    val artist: Artist, val about: String = "", val songs: List<Track> = emptyList(), val albums: List<Album> = emptyList(),
    val singles: List<Album> = emptyList(), val videos: List<Track> = emptyList(), val lists: List<ListRef> = emptyList(), val similar: List<Artist> = emptyList(), val wide: String = "",
)
data class TrackList(val title: String, val by: String = "", val thumb: String = "", val tracks: List<Track>, val next: String? = null)

object Art {
    fun still(id: String) = "https://i.ytimg.com/vi/$id/hqdefault.jpg"
    private val SIZE = Regex("=w\\d+-h\\d+[^/?]*$|=s\\d+[^/?]*$")
    /** The catalogue's covers come in any size you ask for; other pictures are left alone. */
    fun sized(url: String, px: Int): String = if ("googleusercontent.com" in url || "ggpht.com" in url) SIZE.replace(url, "") + "=w$px-h$px-l90-rj" else url
}

/** Tidying song names so the same song matches wherever it came from. */
object Names {
    private val NOISE = Regex("(?i)\\s*[(\\[][^)\\]]*\\b(official|video|audio|lyrics?|remaster(ed)?|hd|hq|4k|uhd|visuali[sz]er|music video|clip|explicit|mv|m/v|colou?r coded)\\b[^)\\]]*[)\\]]")
    private val TAIL = Regex("(?i)\\s*[|•·]\\s*(official|lyrics?|music video|audio|hd|4k|top of the pops).*$")
    private val TRAILING = Regex("(?i)\\s+(official\\s+)?(music\\s+)?(video|audio|lyric video|lyrics)$")
    private val STRIP = Regex("(?i)[(\\[][^)\\]]*[)\\]]|[^\\p{L}\\p{Nd} ]")
    private val DASH = Regex("\\s+[-–—]\\s+")
    private val EXPLICIT = Regex("(?i)(?<!non[- ])(?<!not )\\b(explicit|uncensored|parental advisory)\\b")
    /** What follows the dash is only a kind of upload: "Chasing Cars - Official Video". */
    private val ONLY_KIND = Regex("(official|music|lyrics?|video|audio|visuali[sz]er|clip|hd|hq|4k|uhd)( (official|music|lyrics?|video|audio|visuali[sz]er|clip|hd|hq|4k|uhd))*")
    /** What follows the dash is a version of the same song, never the song itself: "Fix You - Live in Buenos Aires". */
    private val ONLY_VERSION = Regex("live|(live|recorded|performed) (in(?! the moment)|at|from|on|for|version|session|performance|video|acoustic|(19|20)\\d\\d)( .*)?|(acoustic|unplugged|demo|instrumental|karaoke|stripped)( (version|video|audio|session|mix|live|performance))*|" +
        "((19|20)\\d\\d )?(digital )?remaster(ed)?( version)?( (19|20)\\d\\d)?|(remix|cover)|(radio|single|album|original|extended|club|piano|orchestral|full|video) (edit|mix|version|remix)")

    /**
     * "Queen – Bohemian Rhapsody (Official Video Remastered)" by "Queen Official" becomes "Bohemian Rhapsody" by "Queen".
     * [own] says the upload is on the artist's own page, so nobody else's name is ever read out of the title.
     */
    fun clean(t: Track, own: Boolean = false): Track {
        if (t.isLocal) return t
        // The title is the only place many videos say so, and tidying takes the words out.
        val explicit = t.explicit || saysExplicit(t.title)
        var artist = artist(t.artist)
        var title = TAIL.replace(NOISE.replace(t.title, ""), "").trim().trim('"', '“', '”')
        val parts = DASH.split(title, 2)
        if (parts.size == 2) {
            val a = key(parts[0]); val b = key(parts[1]); val mine = key(artist)
            if (mine.isNotEmpty() && (a == mine || a.startsWith("$mine ") || mine.startsWith("$a ") || mine.replace(" ", "") == a.replace(" ", ""))) { title = parts[1]; if (a.length >= mine.length || mine.startsWith("$a ")) artist = parts[0].trim() }
            else if (b == mine || ONLY_KIND.matches(b)) title = parts[0]
            else if (own || ONLY_VERSION.matches(b)) {}
            // An upload by somebody else ("Artist - Song" on a fan's channel): the name in the title is the artist.
            else if (t.video && a.isNotEmpty() && parts[0].length <= 48) { artist = parts[0].trim(); title = parts[1] }
        }
        title = TRAILING.replace(title, "").trim().trim('"', '“', '”')
        return t.copy(title = title.ifBlank { t.title }, artist = artist, explicit = explicit)
    }

    private val PLAYS = Regex("(?i)\\d[\\d.,]*[\\s\\u00a0\\u202f]*[kmbn]*[\\s\\u00a0\\u202f]*(plays?|views?)")
    /** Not a name at all: "50k plays", which 1.0.0 kept as the artist of songs from albums. */
    fun isCount(artist: String) = PLAYS.matches(artist.trim())

    fun saysExplicit(title: String) = EXPLICIT.containsMatchIn(title)

    fun artist(name: String?): String = (name ?: "").removeSuffix(" - Topic").replace(Regex("(?i)\\s*(official|vevo|\\btv\\b)$"), "").trim().ifEmpty { name ?: "" }

    /** Letters and digits only, for comparing two names. */
    fun key(s: String): String = STRIP.replace(s.lowercase(), " ").replace(Regex("\\s+"), " ").trim()

    /** The same song, however it was uploaded: title and first artist. */
    fun songKey(t: Track): String = key(clean(t).title) + "|" + key(clean(t).artist.split(',', '&').first())

    /** A name with everything but its letters and digits gone, for channels that run their words together ("TaylorSwiftVEVO"). */
    fun tight(s: String): String = artist(artist(s)).lowercase().removePrefix("the ").replace(Regex("[^\\p{L}\\p{Nd}]"), "")

    fun sameArtist(a: String, b: String): Boolean {
        val x = key(artist(a)); val y = key(artist(b))
        return x.isNotEmpty() && x == y
    }
}

/** Finds another copy of a song that has gone or won't play. */
object Replace {
    fun pick(original: Track, candidates: List<Track>): Track? {
        val want = Names.clean(original); val title = Names.key(want.title); val who = Names.key(want.artist)
        val pool = candidates.filter { it.id != original.id }.map { it to Names.clean(it) }
        fun gap(t: Track) = if (original.durationSec > 0 && t.durationSec > 0) abs(t.durationSec - original.durationSec) else 0L
        fun artistOk(t: Track): Boolean { val k = Names.key(t.artist); return who.isEmpty() || k.isEmpty() || k == who || k.contains(who) || who.contains(k) }
        // Covers, karaoke and sped-up copies are not the same song unless that's what was asked for.
        val odd = Regex("(?i)\\b(karaoke|cover|tribute|instrumental|sped up|slowed|nightcore|8d|reaction|remix)\\b")
        fun honest(t: Track) = odd.containsMatchIn(original.title) || !odd.containsMatchIn(t.title)
        if (title.length < 2) return null
        val same = pool.filter { (raw, c) -> val n = Names.key(c.title); honest(raw) && artistOk(c) && (n == title || n.startsWith("$title ") || (n.length >= 4 && title.startsWith("$n "))) }.map { it.first }
        return same.filter { gap(it) <= 12 }.minByOrNull { gap(it) } ?: same.filter { gap(it) <= 60 }.minByOrNull { gap(it) }
    }
}
