// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.engine

import kotlin.math.ln
import kotlin.math.pow
import kotlin.random.Random

/** One play, as the listener's own history remembers it. */
data class Heard(val track: Track, val at: Long, val plays: Int = 1)

data class Mix(val id: String, val name: String, val blurb: String, val seeds: List<Track>)

/** Works out personal mixes from what's been played on this TV. Nothing is sent anywhere to do it. */
object Mixes {
    private const val HALF_LIFE_DAYS = 21.0

    private fun lead(t: Track) = Names.artist(t.artist.split(',', '&').first().trim())

    /** Artists by how much, and how lately, they've been played or saved. */
    fun topArtists(heard: List<Heard>, liked: List<Track>, now: Long = System.currentTimeMillis()): List<Pair<String, Double>> {
        val score = LinkedHashMap<String, Double>(); val label = HashMap<String, String>()
        fun add(name: String, s: Double) { val k = Names.key(name); if (k.isEmpty()) return; label.putIfAbsent(k, name); score[k] = (score[k] ?: 0.0) + s }
        heard.forEach { h -> add(lead(h.track), ln(1.0 + h.plays) * 0.5.pow((now - h.at).coerceAtLeast(0) / 86_400_000.0 / HALF_LIFE_DAYS)) }
        liked.forEach { add(lead(it), 0.35) }
        return score.entries.sortedByDescending { it.value }.map { label.getValue(it.key) to it.value }
    }

    fun plan(heard: List<Heard>, liked: List<Track>, followed: List<Artist> = emptyList(), now: Long = System.currentTimeMillis(), limit: Int = 8): List<Mix> {
        val all = (heard.sortedByDescending { it.at }.map { it.track } + liked).filter { !it.isLocal }
        if (all.isEmpty()) return emptyList()
        val tops = topArtists(heard, liked, now)
        val day = now / 86_400_000L
        val seeds = tops.take(6).mapNotNull { (n, _) -> all.filter { Names.key(lead(it)) == Names.key(n) }.let { l -> if (l.isEmpty()) null else l[Random(day + n.hashCode()).nextInt(l.size.coerceAtMost(6))] } }.distinctBy { it.id }
        val out = ArrayList<Mix>()
        if (seeds.size >= 2) out += Mix("daily", "Your daily mix", tops.take(3).joinToString(", ") { it.first } + " and more", seeds)
        for ((name, _) in tops.take(limit - 2)) {
            val own = all.filter { Names.key(lead(it)) == Names.key(name) }.distinctBy { it.id }
            if (own.isNotEmpty()) out += Mix("artist:" + Names.key(name), "$name mix", "$name and artists like them", listOf(own.first()))
        }
        val old = heard.filter { now - it.at > 30 * 86_400_000L && it.plays > 1 }.sortedByDescending { it.plays }.map { it.track }.take(40)
        if (old.size >= 5) out += Mix("again", "Play it again", "Favourites you haven't heard for a while", old)
        return out.distinctBy { it.id }.take(limit)
    }

    /** Weaves several lists together, one from each in turn, without repeats or the same artist twice running. */
    fun weave(lists: List<List<Track>>, limit: Int = 60): List<Track> {
        val seen = HashSet<String>(); val out = ArrayList<Track>(); var i = 0
        while (out.size < limit && lists.any { i < it.size }) { for (l in lists) l.getOrNull(i)?.let { if (seen.add(Names.songKey(it))) out += it }; i++ }
        return Queues.spread(Queues.make(out)).map { it.track }.take(limit)
    }
}
