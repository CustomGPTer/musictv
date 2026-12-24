// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.engine

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import kotlin.math.abs

data class LyricLine(val timeMs: Long, val text: String)
data class Lyrics(val synced: List<LyricLine>, val plain: String) {
    val isEmpty get() = synced.isEmpty() && plain.isBlank()
}

/** Lyrics from the free LRCLIB database (only the song's name, artist and length are sent). */
object LyricsSource {
    private const val UA = "Music TV (https://torusapps.com/musictv/)"
    private val json = Json { ignoreUnknownKeys = true }
    private val TAG = Regex("^\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]\\s?(.*)$")

    fun fetch(http: OkHttpClient, t: Track): Lyrics? {
        val c = Names.clean(t)
        val first = c.artist.split(',', '&').first().trim()
        return ask(http, c.title, first, t.durationSec) ?: if (first.isNotBlank()) ask(http, c.title, "", t.durationSec, mustMatch = first) else null
    }

    private fun ask(http: OkHttpClient, title: String, artist: String, duration: Long, mustMatch: String = ""): Lyrics? {
        val url = "https://lrclib.net/api/search".toHttpUrl().newBuilder().addQueryParameter("track_name", title)
            .apply { if (artist.isNotBlank()) addQueryParameter("artist_name", artist) }.build()
        val body = http.newCall(Request.Builder().url(url).header("User-Agent", UA).build()).execute().use { if (it.isSuccessful) it.body?.string() else null } ?: return null
        return choose(body, duration, mustMatch, title)
    }

    /** One name as plain letters, so "Don't Stop" and "Dont Stop", or "You & Me" and "You and Me", are the same. */
    private fun plain(s: String) = Names.key(s.replace("&", " and ").replace("'", "").replace("’", "")).split(' ').filter { it != "and" }.joinToString(" ")

    /** Whether lyrics filed under [found] are for the song called [wanted]: 2 the same name, 1 the same with more after it, 0 another song. */
    internal fun sameSong(wanted: String, found: String): Int {
        val a = plain(wanted); val b = plain(found)
        if (a.isEmpty() || b.isEmpty()) return if (wanted.trim().equals(found.trim(), true)) 2 else 0
        return when { a.replace(" ", "") == b.replace(" ", "") -> 2; b.startsWith("$a ") || (b.length >= 4 && a.startsWith("$b ")) -> 1; else -> 0 }
    }

    /** The best match for a song this long: timed lines first, unless they're clearly from a different recording. */
    fun choose(body: String, durationSec: Long, mustMatch: String = "", title: String = ""): Lyrics? {
        val arr = runCatching { json.parseToJsonElement(body).jsonArray }.getOrNull() ?: return null
        fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
        fun JsonObject.len() = (this["duration"] as? JsonPrimitive)?.content?.toDoubleOrNull() ?: 0.0
        val best = arr.mapNotNull { it as? JsonObject }
            .filter { (it["instrumental"] as? JsonPrimitive)?.content != "true" && (mustMatch.isBlank() || Names.key(it.str("artistName") ?: "").contains(Names.key(mustMatch))) }
            // The search answers with other songs by the same person too: only this one's words will do.
            .filter { title.isBlank() || sameSong(title, it.str("trackName") ?: "") > 0 }
            .minByOrNull { o -> (if (durationSec > 0) abs(o.len() - durationSec) else 0.0) + (if (o.str("syncedLyrics") != null) 0.0 else 8.0) + if (title.isBlank() || sameSong(title, o.str("trackName") ?: "") == 2) 0.0 else 6.0 } ?: return null
        val synced = best.str("syncedLyrics")
        val lines = if (synced != null && (durationSec <= 0 || abs(best.len() - durationSec) <= 4)) parse(synced) else emptyList()
        val plain = best.str("plainLyrics") ?: synced?.lineSequence()?.joinToString("\n") { it.substringAfter(']').trim() } ?: ""
        return Lyrics(lines, plain).takeIf { !it.isEmpty }
    }

    fun parse(text: String): List<LyricLine> = text.lineSequence().mapNotNull { line ->
        val (min, sec, frac, words) = (TAG.find(line.trim()) ?: return@mapNotNull null).destructured
        val ms = when (frac.length) { 0 -> 0; 1 -> frac.toInt() * 100; 2 -> frac.toInt() * 10; else -> frac.take(3).toInt() }
        LyricLine(min.toLong() * 60_000 + sec.toLong() * 1000 + ms, words.trim())
    }.sortedBy { it.timeMs }.toList()

    /** The line being sung at [ms], or -1 before the first. */
    fun lineAt(lines: List<LyricLine>, ms: Long): Int {
        var lo = 0; var hi = lines.size - 1; var ans = -1
        while (lo <= hi) { val mid = (lo + hi) ushr 1; if (lines[mid].timeMs <= ms) { ans = mid; lo = mid + 1 } else hi = mid - 1 }
        return ans
    }
}
