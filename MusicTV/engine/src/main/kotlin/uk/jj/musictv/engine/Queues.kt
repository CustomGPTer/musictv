// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.engine

import kotlinx.serialization.Serializable
import kotlin.random.Random

/** A song waiting its turn. [guest] is set when somebody added it from their phone at a party. */
@Serializable
data class QueueItem(val track: Track, val uid: Long, val seq: Long = uid, val by: String = "", val guest: String = "", val votes: Set<String> = emptySet())

/** The play queue's rules, kept apart from the player so they can be tested. Nothing here ever moves the playing song. */
object Queues {
    private var counter = System.currentTimeMillis()
    @Synchronized fun uid(): Long = ++counter

    fun make(tracks: List<Track>): List<QueueItem> = tracks.map { QueueItem(it, uid()) }

    private inline fun after(q: List<QueueItem>, index: Int, change: (List<QueueItem>) -> List<QueueItem>): List<QueueItem> {
        val cut = (index + 1).coerceIn(0, q.size)
        return q.take(cut) + change(q.drop(cut))
    }

    /** Guests' songs come first, most votes first, then in the order they were asked for. */
    fun arrange(q: List<QueueItem>, index: Int): List<QueueItem> = after(q, index) { rest ->
        val (guests, own) = rest.partition { it.guest.isNotEmpty() }
        guests.sortedWith(compareByDescending<QueueItem> { it.votes.size }.thenBy { it.uid }) + own
    }

    fun shuffle(q: List<QueueItem>, index: Int, rnd: Random = Random): List<QueueItem> = after(q, index) { rest ->
        val (guests, own) = rest.partition { it.guest.isNotEmpty() }
        guests + spread(own.shuffled(rnd))
    }

    /** Back to the original order (songs before the playing one stay as they were heard). */
    fun unshuffle(q: List<QueueItem>, index: Int): List<QueueItem> = after(q, index) { rest ->
        val (guests, own) = rest.partition { it.guest.isNotEmpty() }
        guests + own.sortedBy { it.seq }
    }

    /** A shuffle that doesn't bunch one artist together. */
    fun spread(l: List<QueueItem>): List<QueueItem> {
        val left = l.toMutableList(); val out = ArrayList<QueueItem>(l.size)
        while (left.isNotEmpty()) {
            val last = out.lastOrNull()?.track?.artist
            val i = left.indexOfFirst { it.track.artist != last || it.track.artist.isBlank() }.coerceAtLeast(0)
            out += left.removeAt(i)
        }
        return out
    }

    fun next(q: List<QueueItem>, index: Int, tracks: List<Track>) = arrange(after(q, index) { make(tracks) + it }, index)
    fun end(q: List<QueueItem>, index: Int, tracks: List<Track>) = after(q, index) { it + make(tracks) }

    /** Adds a guest's song. A song already waiting gets the guest's vote instead of a second place. */
    fun guest(q: List<QueueItem>, index: Int, t: Track, guest: String, name: String): List<QueueItem> {
        val waiting = q.drop(index + 1).firstOrNull { it.guest.isNotEmpty() && Names.songKey(it.track) == Names.songKey(t) }
        if (waiting != null) return vote(q, index, waiting.uid, guest, true)
        return arrange(after(q, index) { it + QueueItem(t, uid(), by = name, guest = guest, votes = setOf(guest)) }, index)
    }

    fun vote(q: List<QueueItem>, index: Int, uid: Long, guest: String, on: Boolean): List<QueueItem> =
        arrange(q.mapIndexed { i, it -> if (i > index && it.uid == uid && it.guest.isNotEmpty()) it.copy(votes = if (on) it.votes + guest else it.votes - guest) else it }, index)

    /** Takes out an upcoming (or already played) song; the playing one can't be removed. Returns the queue and the playing song's new place. */
    fun remove(q: List<QueueItem>, index: Int, uid: Long): Pair<List<QueueItem>, Int> {
        val i = q.indexOfFirst { it.uid == uid }
        if (i < 0 || i == index) return q to index
        return q.filterNot { it.uid == uid } to if (i < index) index - 1 else index
    }

    fun move(q: List<QueueItem>, index: Int, uid: Long, delta: Int): List<QueueItem> {
        val from = q.indexOfFirst { it.uid == uid }; val to = from + delta
        if (from <= index || to <= index || to !in q.indices) return q
        return q.toMutableList().apply { add(to, removeAt(from)) }
    }

    /** A new list for the host, with the songs guests are still waiting for kept in their place behind its first song. */
    fun keepGuests(old: List<QueueItem>, oldIndex: Int, q: List<QueueItem>, index: Int): List<QueueItem> {
        val waiting = old.drop(oldIndex + 1).filter { it.guest.isNotEmpty() }
        return if (waiting.isEmpty()) q else arrange(after(q, index) { waiting + it }, index)
    }

    /** Keeps the list from growing for ever while Endless or a channel plays: old songs drop off the front. */
    fun trim(q: List<QueueItem>, index: Int, keep: Int = 60): Pair<List<QueueItem>, Int> =
        if (index <= keep) q to index else q.drop(index - keep) to keep
}
