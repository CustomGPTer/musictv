// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.ui

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import uk.jj.musictv.core.Core
import uk.jj.musictv.core.Releases
import uk.jj.musictv.data.Look
import uk.jj.musictv.engine.ListRef
import uk.jj.musictv.engine.Mix
import uk.jj.musictv.engine.Mixes
import uk.jj.musictv.engine.Track
import uk.jj.musictv.player.Playback

/** What Home shows, kept while you move around so coming back is instant. All of it is worked out on the TV. */
object Feed {
    val mixes = MutableStateFlow<List<Mix>>(emptyList())
    val trending = MutableStateFlow<List<Track>>(emptyList())
    val charts = MutableStateFlow<List<ListRef>>(emptyList())
    /** "Because you played …" and the songs that go with it. */
    val because = MutableStateFlow<Pair<String, List<Track>>?>(null)
    val loading = MutableStateFlow(false)
    /** Set when nothing could be fetched, with a line saying why. */
    val problem = MutableStateFlow<String?>(null)
    private var builtAt = 0L; private var builtFor = ""

    fun reset() { mixes.value = emptyList(); trending.value = emptyList(); charts.value = emptyList(); because.value = null; problem.value = null; builtAt = 0 }

    /** Songs someone has just blocked or marked "not for me" go at once. */
    fun refilter() {
        trending.value = Core.visible(trending.value)
        because.value = because.value?.let { (n, l) -> n to Core.visible(l) }?.takeIf { it.second.isNotEmpty() }
        planMixes()
    }

    private fun planMixes() {
        val lib = Core.library
        mixes.value = if (Core.kids != null) emptyList() else Mixes.plan(lib.forMixes(), lib.value.songs, lib.value.artists).map { m -> m.copy(seeds = m.seeds.filter { lib.allowed(it) }) }.filter { it.seeds.isNotEmpty() }
    }

    suspend fun load(force: Boolean = false) {
        planMixes()
        if (Core.kids != null || loading.value) return
        if (!force && builtFor == Core.profiles.current.id && trending.value.isNotEmpty() && System.currentTimeMillis() - builtAt < 60 * 60_000L) return
        loading.value = true
        val epoch = Core.profileEpoch; val who = Core.profiles.current.id
        try {
            withContext(Dispatchers.IO) {
                coroutineScope {
                    val t = async { withTimeoutOrNull(25_000) { runCatching { Core.finder.trending() }.getOrNull() }.orEmpty() }
                    val c = async { withTimeoutOrNull(20_000) { runCatching { Core.finder.charts() }.getOrNull() }.orEmpty() }
                    val b = async {
                        val seed = Core.library.value.history.take(12).map { it.track }.filter { !it.isLocal && !it.title.contains("karaoke", true) }.randomOrNull() ?: return@async null
                        withTimeoutOrNull(20_000) { runCatching { Core.finder.radio(seed) }.getOrNull() }?.takeIf { it.size >= 5 }?.let { seed.title to Core.visible(it).take(24) }
                    }
                    val top = t.await()
                    if (epoch == Core.profileEpoch) { if (top.isNotEmpty()) trending.value = Core.visible(top).take(40); problem.value = if (top.isEmpty() && trending.value.isEmpty()) (if (Core.online()) "The music site didn't answer. Music TV will keep trying." else Playback.NO_NET) else null }
                    val cs = c.await(); if (epoch == Core.profileEpoch && cs.isNotEmpty()) charts.value = cs.take(20)
                    val bc = b.await(); if (epoch == Core.profileEpoch && bc != null) because.value = bc
                }
            }
            if (epoch == Core.profileEpoch && trending.value.isNotEmpty()) { builtAt = System.currentTimeMillis(); builtFor = who }
            // Someone new to following an artist shouldn't wait for tonight to see their new music.
            if (epoch == Core.profileEpoch && Core.library.value.artists.isNotEmpty() && Core.library.value.releases.isEmpty()) Core.scope.launch { runCatching { Releases.refresh(who) } }
        } finally { loading.value = false }
    }

    fun playMix(id: String) {
        if (mixes.value.none { it.id == id }) planMixes()
        val m = mixes.value.firstOrNull { it.id == id } ?: return
        if (m.id == "again") { start(m.seeds.shuffled(), m.name); return }
        fetchAndPlay(m.name) {
            val lists = m.seeds.take(5).mapNotNull { s -> runCatching { listOf(s) + Core.finder.radio(s).shuffled().take(30) }.getOrNull() }
            Core.visible(Mixes.weave(lists, if (m.seeds.size > 1) 60 else 40))
        }
    }
}

/** Plays [tracks] from [at] and opens the playing screen. */
fun start(tracks: List<Track>, from: String, at: Int = 0, shuffle: Boolean = false, look: Look? = null) {
    Playback.play(tracks, at, from, shuffle, look)
    if (Playback.now.value.track != null) Nav.openPlayer()
}

/** Fetches a list, then plays it; says so if it can't be fetched. */
fun fetchAndPlay(from: String, shuffle: Boolean = false, look: Look? = null, load: () -> List<Track>) {
    Overlays.toast("Starting $from…")
    val epoch = Core.profileEpoch
    Core.scope.launch {
        val l = runCatching(load).getOrDefault(emptyList())
        withContext(Dispatchers.Main) {
            if (epoch != Core.profileEpoch) return@withContext
            if (l.isEmpty()) Overlays.toast(if (Core.online()) "Couldn't open $from. Try again in a moment." else Playback.NO_NET) else start(l, from, shuffle = shuffle, look = look)
        }
    }
}

fun tuneIn(st: uk.jj.musictv.engine.Station) { Playback.playStation(st); if (Playback.now.value.station != null) Nav.openPlayer() }
