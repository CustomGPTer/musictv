// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.engine

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The music side of the video site: songs with proper names and covers, artist and album pages,
 * endless mixes, new releases. No account, no cookies kept, nothing about the listener is sent.
 *
 * The replies are read by looking for the kinds of card inside them rather than by their exact place
 * in the page, so most redesigns don't break it. When something does, [Finder] falls back to the main engine.
 */
class Catalogue(private val client: OkHttpClient, @Volatile var country: String = "GB") {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    @Volatile private var version = ""

    private fun clientVersion(): String {
        if (version.isNotEmpty()) return version
        val found = runCatching {
            client.newCall(Request.Builder().url("https://music.youtube.com/sw.js").header("User-Agent", HttpDownloader.USER_AGENT).header("Referer", "https://music.youtube.com/").build())
                .execute().use { r -> Regex("1\\.20\\d{6}\\.\\d{2}\\.\\d{2}").find(r.body?.string() ?: "")?.value }
        }.getOrNull()
        version = found ?: ("1." + SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(System.currentTimeMillis() - 3 * 86_400_000L)) + ".01.00")
        return version
    }

    private fun post(path: String, extra: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit): JsonObject {
        val v = clientVersion()
        val body = buildJsonObject {
            putJsonObject("context") { putJsonObject("client") { put("clientName", "WEB_REMIX"); put("clientVersion", v); put("hl", "en-GB"); put("gl", country); put("platform", "DESKTOP"); put("utcOffsetMinutes", 0) } }
            extra()
        }.toString()
        val req = Request.Builder().url("https://music.youtube.com/youtubei/v1/$path?prettyPrint=false")
            .header("User-Agent", HttpDownloader.USER_AGENT).header("Origin", "https://music.youtube.com").header("Referer", "https://music.youtube.com/")
            .header("X-YouTube-Client-Name", "67").header("X-YouTube-Client-Version", v).header("Cookie", "SOCS=CAE=; CONSENT=YES+")
            .post(body.toRequestBody("application/json".toMediaType())).build()
        return client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw EngineException("catalogue", "HTTP ${r.code}")
            json.parseToJsonElement(r.body?.string() ?: "") as JsonObject
        }
    }

    // ------------------------------------------------------------------ public
    fun search(q: String, kind: Find, next: String? = null): Paged<Hit> {
        val d = if (next == null) post("search") { put("query", q); put("params", PARAMS.getValue(kind)) } else post("search") { put("continuation", next) }
        val hits = d.all("musicResponsiveListItemRenderer").mapNotNull { row(it) }.filter {
            when (kind) { Find.SONGS, Find.VIDEOS -> it is Hit.Song; Find.ARTISTS -> it is Hit.Person; Find.ALBUMS -> it is Hit.Record; Find.PLAYLISTS -> it is Hit.Listing }
        }.distinctBy { it.key }
        return Paged(hits, token(d))
    }

    /** Songs that go with [videoId], picked by the site's own "song radio". The first one is the song itself. */
    fun radio(videoId: String): List<Track> {
        val d = post("next") { put("videoId", videoId); put("playlistId", "RDAMVM$videoId"); put("isAudioOnly", true); put("tunerSettingValue", "AUTOMIX_SETTING_NORMAL") }
        return d.all("playlistPanelVideoRenderer").mapNotNull { panel(it) }.distinctBy { it.id }
    }

    fun album(id: String): TrackList {
        val d = post("browse") { put("browseId", id) }
        val head = d.all("musicResponsiveHeaderRenderer").firstOrNull() ?: d.all("musicDetailHeaderRenderer").firstOrNull()
        val title = head?.o("title").text(); val who = head?.o("straplineTextOne").text().ifBlank { head?.o("subtitle").text().split(" • ").getOrElse(1) { "" } }
        // The rows leave out the artist when it's the album's own, so the name and page come from the top of the album.
        val whoId = head?.let { h -> (h.o("straplineTextOne").a("runs") + h.o("subtitle").a("runs")).firstNotNullOfOrNull { r -> (r as? JsonObject)?.o("navigationEndpoint")?.o("browseEndpoint")?.s("browseId")?.takeIf { it.startsWith("UC") } } } ?: ""
        val thumb = head?.let { thumbOf(it) } ?: ""
        val tracks = shelfRows(d).mapNotNull { (row(it) as? Hit.Song)?.t }.map { it.copy(album = title, albumId = id, artist = it.artist.ifBlank { who }, artistId = it.artistId.ifBlank { if (it.artist.isBlank() || Names.sameArtist(it.artist, who)) whoId else "" }, thumb = thumb.ifBlank { it.thumb }) }
        if (tracks.isEmpty()) throw EngineException("catalogue", "No songs on that album")
        return TrackList(title, who, thumb, tracks.distinctBy { it.id })
    }

    fun playlist(id: String, next: String? = null): TrackList {
        val d = if (next == null) post("browse") { put("browseId", if (id.startsWith("VL")) id else "VL$id") } else post("browse") { put("continuation", next) }
        val head = d.all("musicResponsiveHeaderRenderer").firstOrNull() ?: d.all("musicDetailHeaderRenderer").firstOrNull()
        val tracks = (if (next == null) shelfRows(d) else d.all("musicResponsiveListItemRenderer")).mapNotNull { (row(it) as? Hit.Song)?.t }.distinctBy { it.id }
        if (tracks.isEmpty() && next == null) throw EngineException("catalogue", "Nothing in that playlist")
        return TrackList(head?.o("title").text(), head?.o("straplineTextOne").text(), head?.let { thumbOf(it) } ?: "", tracks, token(d))
    }

    fun artist(id: String): ArtistPage {
        val d = post("browse") { put("browseId", id) }
        val head = d.all("musicImmersiveHeaderRenderer").firstOrNull() ?: d.all("musicVisualHeaderRenderer").firstOrNull() ?: throw EngineException("catalogue", "Not an artist page")
        val name = head.o("title").text()
        val pic = thumbOf(head)
        val songs = d.all("musicShelfRenderer").flatMap { it.all("musicResponsiveListItemRenderer") }.mapNotNull { (row(it) as? Hit.Song)?.t }
            .map { it.copy(artist = it.artist.ifBlank { name }, artistId = it.artistId.ifBlank { id }) }
        val albums = ArrayList<Album>(); val singles = ArrayList<Album>(); val videos = ArrayList<Track>(); val lists = ArrayList<ListRef>(); val similar = ArrayList<Artist>()
        for (shelf in d.all("musicCarouselShelfRenderer")) {
            val label = shelf.o("header")?.all("title")?.firstOrNull().text().lowercase()
            for (c in shelf.all("musicTwoRowItemRenderer")) when (val h = card(c)) {
                is Hit.Record -> (if (label.contains("single") || label.contains("ep")) singles else albums) += h.a.copy(artist = h.a.artist.ifBlank { name })
                is Hit.Song -> videos += h.t.copy(artist = h.t.artist.ifBlank { name }, artistId = h.t.artistId.ifBlank { id })
                is Hit.Listing -> lists += h.p
                is Hit.Person -> similar += h.a
                null -> {}
            }
        }
        val about = d.all("musicDescriptionShelfRenderer").firstOrNull()?.o("description").text()
        return ArtistPage(Artist(id, name, pic), about, songs.distinctBy { it.id }, albums.distinctBy { it.id }, singles.distinctBy { it.id }, videos.distinctBy { it.id }, lists.distinctBy { it.id }, similar.distinctBy { it.id }, pic)
    }

    /** The country's chart as the site publishes it. */
    fun charts(): List<Hit> {
        val d = post("browse") { put("browseId", "FEmusic_charts") }
        return (d.all("musicTwoRowItemRenderer").mapNotNull { card(it) } + d.all("musicResponsiveListItemRenderer").mapNotNull { row(it) }).distinctBy { it.key }
    }

    // ------------------------------------------------------------------ reading the replies
    /** The rows of the page's main list, leaving out "you might also like" shelves underneath. */
    private fun shelfRows(d: JsonObject): List<JsonObject> {
        val shelf = d.all("musicPlaylistShelfRenderer").firstOrNull() ?: d.all("musicShelfRenderer").firstOrNull()
        return (shelf ?: d).all("musicResponsiveListItemRenderer")
    }

    fun row(r: JsonObject): Hit? {
        val cols = r.a("flexColumns").mapNotNull { (it as? JsonObject)?.o("musicResponsiveListItemFlexColumnRenderer")?.o("text") }
        val title = cols.firstOrNull().text(); if (title.isBlank()) return null
        val runs = cols.drop(1).flatMap { it.a("runs") }.mapNotNull { it as? JsonObject }
        val vid = r.o("playlistItemData")?.s("videoId") ?: r.o("overlay")?.all("watchEndpoint")?.firstOrNull()?.s("videoId") ?: cols.firstOrNull()?.all("watchEndpoint")?.firstOrNull()?.s("videoId")
        val thumb = thumbOf(r)
        val explicit = r.a("badges").toString().contains("MUSIC_EXPLICIT_BADGE")
        if (vid != null) {
            // Greyed-out rows are songs that can't be played here.
            if (r.s("musicItemRendererDisplayPolicy") == "MUSIC_ITEM_RENDERER_DISPLAY_POLICY_GREY_OUT") return null
            val by = credits(runs)
            val fixed = r.a("fixedColumns").firstNotNullOfOrNull { (it as? JsonObject)?.all("text")?.firstOrNull().text().ifBlank { null } }
            val type = r.all("watchEndpointMusicConfig").firstOrNull()?.s("musicVideoType") ?: ""
            return Hit.Song(Track(vid, title, by.artist, by.artistId, by.album, by.albumId, seconds(fixed ?: "").takeIf { it > 0 } ?: by.seconds, thumb, video = type.isNotEmpty() && type != "MUSIC_VIDEO_TYPE_ATV", explicit = explicit))
        }
        val go = r.o("navigationEndpoint")?.o("browseEndpoint") ?: return null
        val sub = runs.joinToString("") { it.s("text") ?: "" }
        return place(go, title, sub, thumb, explicit)
    }

    fun card(c: JsonObject): Hit? {
        val title = c.o("title").text(); if (title.isBlank()) return null
        val runs = c.o("subtitle").a("runs").mapNotNull { it as? JsonObject }
        val thumb = thumbOf(c)
        val nav = c.o("navigationEndpoint") ?: return null
        nav.o("watchEndpoint")?.s("videoId")?.let { id ->
            val by = credits(runs)
            return Hit.Song(Track(id, title, by.artist, by.artistId, by.album, by.albumId, by.seconds, thumb, video = nav.toString().let { !it.contains("MUSIC_VIDEO_TYPE_ATV") }))
        }
        return place(nav.o("browseEndpoint") ?: return null, title, c.o("subtitle").text(), thumb, c.a("subtitleBadges").toString().contains("MUSIC_EXPLICIT_BADGE"))
    }

    private fun place(go: JsonObject, title: String, sub: String, thumb: String, explicit: Boolean): Hit? {
        val id = go.s("browseId") ?: return null
        val type = go.all("browseEndpointContextMusicConfig").firstOrNull()?.s("pageType") ?: ""
        val bits = sub.split(" • ").map { it.trim() }.filter { it.isNotEmpty() }
        return when {
            type.contains("ARTIST") || type.contains("USER_CHANNEL") || id.startsWith("UC") -> Hit.Person(Artist(id, title, thumb, bits.lastOrNull { it.contains("subscriber") || it.contains("audience") } ?: ""))
            type.contains("ALBUM") || id.startsWith("MPRE") -> {
                val kind = bits.firstOrNull { it == "Album" || it == "Single" || it == "EP" } ?: "Album"
                val year = bits.firstOrNull { it.matches(Regex("(19|20)\\d\\d")) } ?: ""
                Hit.Record(Album(id, title, bits.firstOrNull { it != kind && it != year } ?: "", year, thumb, kind, explicit))
            }
            type.contains("PLAYLIST") || id.startsWith("VL") -> Hit.Listing(ListRef(id.removePrefix("VL"), title, bits.firstOrNull { it != "Playlist" } ?: "", thumb,
                Regex("(\\d[\\d,]*) (songs|tracks|videos)").find(sub)?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull() ?: -1))
            else -> null
        }
    }

    private class Credits(val artist: String, val artistId: String, val album: String, val albumId: String, val seconds: Long)
    private fun credits(runs: List<JsonObject>): Credits {
        val people = ArrayList<Pair<String, String>>(); var album = ""; var albumId = ""; var sec = 0L
        for (r in runs) {
            val text = r.s("text") ?: continue
            val b = r.o("navigationEndpoint")?.o("browseEndpoint"); val id = b?.s("browseId") ?: ""
            when {
                id.startsWith("MPRE") -> { album = text; albumId = id }
                id.startsWith("UC") || id.startsWith("MPLA") -> people += text to id
                DURATION.matches(text.trim()) -> sec = seconds(text)
            }
        }
        // Artists without a page of their own are plain text: take the first words that aren't a label, count or time.
        val name = if (people.isNotEmpty()) people.joinToString(", ") { it.first } else runs.mapNotNull { it.s("text")?.trim() }
            .firstOrNull { it.isNotEmpty() && it != "•" && it != "Song" && it != "Video" && !DURATION.matches(it) && !COUNT.containsMatchIn(it) && !it.matches(Regex("(19|20)\\d\\d")) && it != "&" && it != "," } ?: ""
        return Credits(name, people.firstOrNull()?.second ?: "", album, albumId, sec)
    }

    private fun panel(p: JsonObject): Track? {
        val id = p.s("videoId") ?: return null
        val by = credits(p.o("longBylineText").a("runs").mapNotNull { it as? JsonObject })
        val type = p.all("watchEndpointMusicConfig").firstOrNull()?.s("musicVideoType") ?: ""
        return Track(id, p.o("title").text(), by.artist, by.artistId, by.album, by.albumId, seconds(p.o("lengthText").text()), thumbOf(p),
            video = type.isNotEmpty() && type != "MUSIC_VIDEO_TYPE_ATV" && !by.artist.endsWith(" - Topic"), explicit = p.a("badges").toString().contains("MUSIC_EXPLICIT_BADGE"))
    }

    private fun thumbOf(o: JsonObject): String = o.all("thumbnails", arrays = true).firstOrNull()?.let { a -> (a["_"] as? JsonArray)?.mapNotNull { it as? JsonObject }?.maxByOrNull { it.s("width")?.toIntOrNull() ?: 0 }?.s("url") }
        ?.let { if (it.startsWith("//")) "https:$it" else it } ?: ""

    private fun token(d: JsonObject): String? = d.all("nextContinuationData").firstOrNull()?.s("continuation") ?: d.all("continuationCommand").firstOrNull()?.s("token")

    companion object {
        private val PARAMS = mapOf(
            Find.SONGS to "EgWKAQIIAWoKEAkQBRAKEAMQBA==", Find.VIDEOS to "EgWKAQIQAWoKEAkQChAFEAMQBA==", Find.ALBUMS to "EgWKAQIYAWoKEAkQChAFEAMQBA==",
            Find.ARTISTS to "EgWKAQIgAWoKEAkQChAFEAMQBA==", Find.PLAYLISTS to "EgeKAQQoAEABagoQAxAEEAoQCRAF",
        )
        private val COUNT = Regex("(?i)\\d[\\d.,]*[\\s\\u00a0\\u202f]*[kmbn]*[\\s\\u00a0\\u202f]*(plays?|views?)$")
        private val DURATION = Regex("\\d{1,2}(:\\d{2}){1,2}")
        fun seconds(t: String): Long = if (!DURATION.matches(t.trim())) 0 else t.trim().split(':').fold(0L) { a, b -> a * 60 + b.toLong() }

        private fun JsonObject?.o(k: String): JsonObject? = this?.get(k) as? JsonObject
        private fun JsonObject?.a(k: String): JsonArray = this?.get(k) as? JsonArray ?: JsonArray(emptyList())
        private fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull
        private fun JsonObject?.text(): String = this.a("runs").joinToString("") { ((it as? JsonObject)?.get("text") as? JsonPrimitive)?.contentOrNull ?: "" }

        /** Every object stored under [key], anywhere inside, in page order. Arrays are wrapped under "_". */
        fun JsonElement.all(key: String, arrays: Boolean = false): List<JsonObject> {
            val out = ArrayList<JsonObject>()
            fun go(e: JsonElement) {
                when (e) {
                    is JsonObject -> for ((k, v) in e) {
                        if (k == key && v is JsonObject) { out += v; continue }
                        if (arrays && k == key && v is JsonArray) { out += JsonObject(mapOf("_" to v)); continue }
                        go(v)
                    }
                    is JsonArray -> e.forEach(::go)
                    else -> {}
                }
            }
            go(this)
            return out
        }
    }
}
