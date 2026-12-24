// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.ui

import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.jj.musictv.core.Core
import uk.jj.musictv.data.Look
import uk.jj.musictv.engine.Find
import uk.jj.musictv.engine.Hit
import uk.jj.musictv.player.Playback
import uk.jj.musictv.ui.theme.LocalPalette

/** What Search shows, kept outside the screen so Back from an artist or a song lands on the same results. Cleared with the profile. */
object SearchState {
    var query by mutableStateOf("")
    var searched by mutableStateOf("")
    /** Null shows everything at once, a row for each kind. */
    var kind by mutableStateOf<Find?>(null)
    val rows = mutableStateMapOf<Find, List<Hit>>()
    val hits = mutableStateListOf<Hit>()
    var next by mutableStateOf<Any?>(null)
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var epoch = -1
    private var token = 0L
    private var job: Job? = null

    fun clear() { job?.cancel(); token++; query = ""; searched = ""; rows.clear(); hits.clear(); next = null; loading = false; error = null }

    /** Kids only ever see approved songs and artists; everyone else loses what they've blocked. */
    private fun allowed(l: List<Hit>): List<Hit> {
        val songs = Core.visible(l.mapNotNull { (it as? Hit.Song)?.t }).map { it.id }.toSet(); val kid = Core.kids; val lib = Core.library.value
        return l.filter { h -> when (h) { is Hit.Song -> h.t.id in songs; is Hit.Person -> if (kid != null) kid.okArtists.any { it.id == h.a.id } else lib.blocked.none { it.id == h.a.id }; else -> kid == null } }
    }

    /** Music was playing when the voice search began: it carries on once that's over, whether anything was heard or not. */
    private var pausedForVoice = false
    fun beforeVoice() { if (Playback.active.value) { pausedForVoice = true; Playback.pause() } }
    fun afterVoice() { if (pausedForVoice) { pausedForVoice = false; Playback.resume() } }

    /** Kept under recent searches: only for something somebody asked for or opened, never the half words on the way there. */
    fun remember(q: String = searched) { if (q.isNotBlank() && Core.settings.value.searchHistory && Core.kids == null) Core.library.addSearch(q.trim()) }

    /** [asked] is false for the results that come up by themselves while the word is still being spelt. */
    fun run(scope: CoroutineScope, q: String, k: Find? = kind, asked: Boolean = true) {
        val t = q.trim(); if (t.isBlank()) return
        searched = t; kind = k
        if (asked) remember(t)
        job?.cancel(); val mine = ++token
        rows.clear(); hits.clear(); next = null; error = null; loading = true
        job = scope.launch {
            if (k == null) {
                val kinds = if (Core.kids != null) listOf(Find.SONGS, Find.ARTISTS) else Find.entries
                var failed = 0
                kinds.map { f -> async { val r = withContext(Dispatchers.IO) { runCatching { Core.finder.search(t, f).items } }; if (mine == token) { if (r.isFailure) failed++; rows[f] = allowed(r.getOrDefault(emptyList())).take(20) } } }.forEach { it.await() }
                if (mine == token && failed == kinds.size) error = trouble()
            } else {
                val r = withContext(Dispatchers.IO) { runCatching { Core.finder.search(t, k) } }
                if (mine != token) return@launch
                r.onSuccess { hits.addAll(allowed(it.items)); next = it.next }.onFailure { error = trouble() }
            }
            if (mine == token) loading = false
        }
    }

    fun more(scope: CoroutineScope) {
        val n = next ?: return; val k = kind ?: return; if (loading) return
        val mine = token; loading = true
        job = scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { Core.finder.search(searched, k, n) } }
            if (mine != token) return@launch
            r.onSuccess { p -> hits.addAll(allowed(p.items).filter { h -> hits.none { it.key == h.key } }); next = p.next }.onFailure { next = null }
            loading = false
        }
    }
    private fun trouble() = if (Core.online()) "The music site didn't answer. Try again in a moment." else Playback.NO_NET
}

/** Search: an alphabetical big-key keyboard on the left, results on the right as you type. */
@Composable
fun SearchScreen() {
    val pal = LocalPalette.current; val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    val s by Core.settings.flow.collectAsState()
    val lib by Core.library.data.collectAsState()
    val st = SearchState
    if (st.epoch != Core.profileEpoch) { st.clear(); st.epoch = Core.profileEpoch }
    var query by remember { mutableStateOf(st.query) }
    LaunchedEffect(query) { st.query = query }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    val firstKey = remember { FocusRequester() }
    val kids = Core.kids

    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { query = it; st.run(scope, it) } }
    val canVoice = remember { Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).resolveActivity(ctx.packageManager) != null }
    fun listen() {
        val go = { runCatching { st.beforeVoice(); voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH).putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a song or an artist")) }.onFailure { st.afterVoice(); Overlays.toast("This TV has no voice search") } }
        if (s.voiceNoticeShown) { go(); return }
        Overlays.show(PanelSpec("Voice search", listOf(PanelItem("Start listening", icon = Icons.Rounded.Mic) { Core.settings.update { it.copy(voiceNoticeShown = true) }; go() }),
            subtitle = "This uses your TV's own voice service. On most Google TVs that's Google's, so Google hears what you say. Nothing else leaves the TV."))
    }

    LaunchedEffect(Nav.pendingSearch) { Nav.pendingSearch?.let { query = it; st.run(scope, it); Nav.pendingSearch = null } }
    LaunchedEffect(Unit) { LinkInput.text.collect { t -> if (t != null && Overlays.keyboard == null) { query = t; LinkInput.text.value = null; st.run(scope, t) } } }
    LaunchedEffect(Unit) {
        // A newer letter cancels the wait. Spelling with a remote is slow, so what's found on the way is shown but not remembered.
        snapshotFlow { query }.distinctUntilChanged().collectLatest { q ->
            if (q.isBlank()) { suggestions = emptyList(); return@collectLatest }
            delay(400)
            if (kids == null) suggestions = withContext(Dispatchers.IO) { runCatching { Core.finder.suggestions(q) }.getOrDefault(emptyList()) }.take(5)
            delay(700)
            if (q.trim().length >= 3 && q == query && q.trim() != st.searched) st.run(scope, q, asked = false)
        }
    }

    Row(Modifier.fillMaxSize().padding(top = 26.dp)) {
        Column(Modifier.width(332.dp).fillMaxHeight().padding(start = 32.dp, end = 14.dp).typing { query = applyKey(query, it) }
            .onPreviewKeyEvent { e -> if (e.type == KeyEventType.KeyDown && (e.key == Key.Enter || e.key == Key.NumPadEnter || e.key == Key.Search) && query.isNotBlank() && Overlays.keyboard == null && e.nativeKeyEvent.repeatCount == 0 && e.nativeKeyEvent.device?.keyboardType == android.view.InputDevice.KEYBOARD_TYPE_ALPHABETIC) { st.run(scope, query); true } else false }) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(pal.cardHi).border(1.5.dp, pal.accent.copy(alpha = 0.55f), RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Search, null, tint = pal.accent, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(10.dp))
                Text(if (query.isEmpty()) "Song or artist" else "$query▏", style = MaterialTheme.typography.titleLarge, color = if (query.isEmpty()) pal.muted else pal.text, maxLines = 1, overflow = TextOverflow.StartEllipsis)
            }
            Spacer(Modifier.height(14.dp))
            KeyGrid({ query = applyKey(query, it); if (it == "\u0000") { st.clear(); suggestions = emptyList() } }, first = firstKey) { if (canVoice) KeyWide(Icons.Rounded.Mic, "Voice", 38) { listen() } }
            Spacer(Modifier.height(6.dp))
            KeyWide(null, "Search", 286) { if (query.isNotBlank()) st.run(scope, query) else Overlays.toast("Type something first") }
            Spacer(Modifier.height(12.dp))
            val list = if (query.isBlank()) (if (kids == null) lib.searches.take(5) else emptyList()).map { it to true } else suggestions.map { it to false }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                list.forEach { (text, past) ->
                    TvSurface({ query = text; st.run(scope, text) }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp), scale = 1.02f, border = false, glow = false, focusColor = pal.accent,
                        onLong = if (past) ({ Core.library.update { d -> d.copy(searches = d.searches - text) }; Overlays.toast("Forgotten") }) else null) { f ->
                        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (past) Icons.Rounded.History else Icons.Rounded.TrendingUp, null, tint = if (f) pal.onAccent else pal.muted, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(10.dp))
                            Text(text, style = MaterialTheme.typography.bodyLarge, color = if (f) pal.onAccent else pal.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight()) {
            if (st.searched.isNotBlank() && kids == null) Row(Modifier.padding(start = 18.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOf<Find?>(null) + Find.entries).forEach { k -> Chip(k?.label ?: "All", st.kind == k, { st.run(scope, st.searched, k, asked = false) }) }
            }
            val err = st.error; val none = if (st.kind == null) st.rows.values.all { it.isEmpty() } else st.hits.isEmpty()
            when {
                st.searched.isBlank() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { EmptyState(Icons.Rounded.Search, "Find any song", if (canVoice) "Spell it here, say it with the microphone, or type it on your phone from Phone and party." else "Spell it here, or type it on your phone from Phone and party.") }
                err != null && none -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { EmptyState(Icons.Rounded.WifiOff, "Couldn't search", err, action = "Try again", onAction = { st.run(scope, st.searched, asked = false) }) }
                st.loading && none -> Row(Modifier.padding(start = 20.dp, top = 30.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) { repeat(3) { Column { Shimmer(Modifier.width(CardWidth).aspectRatio(1f)); Spacer(Modifier.height(8.dp)); Shimmer(Modifier.width(110.dp).height(12.dp)) } } }
                none -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { EmptyState(title = "Nothing found for “${st.searched}”", body = if (kids != null) "Only songs a grown-up has allowed show here." else "Try fewer words, or the artist and the song.") }
                st.kind == null -> LazyColumn(state = rememberLazyListState(), contentPadding = PaddingValues(top = 6.dp, bottom = 90.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (f in listOf(Find.SONGS, Find.ARTISTS, Find.VIDEOS, Find.ALBUMS, Find.PLAYLISTS)) { val l = st.rows[f].orEmpty(); if (l.isNotEmpty()) item(key = f.name) { TvRow(f.label, l, key = { it.key }, start = 20.dp, spacing = 15.dp) { _, h -> HitCard(h) } } }
                }
                else -> {
                    val grid = rememberLazyGridState()
                    LaunchedEffect(grid) { snapshotFlow { (grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= st.hits.size - 8 }.distinctUntilChanged().collect { if (it) st.more(scope) } }
                    LazyVerticalGrid(if (st.kind == Find.VIDEOS) GridCells.Fixed(2) else GridCells.Fixed(3), state = grid, contentPadding = PaddingValues(start = 20.dp, end = 40.dp, top = 10.dp, bottom = 90.dp), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        itemsIndexed(st.hits, key = { _, h -> h.key }) { _, h -> HitCard(h) }
                    }
                }
            }
        }
    }
}

@Composable
private fun HitCard(h: Hit) {
    val kept = { SearchState.remember() }
    when (h) {
        is Hit.Song -> SongCard(h.t, { kept(); start(listOf(h.t), "Search", look = if (h.t.video) Look.VIDEO else null) }, wide = h.t.video)
        is Hit.Person -> ArtistBubble(h.a, { kept(); Nav.go(Route.Person(h.a)) }, size = 112.dp)
        is Hit.Record -> CoverCard(h.a.art(400), h.a.title, listOf(h.a.artist, h.a.year).filter { it.isNotBlank() }.joinToString("  ·  "), { kept(); Nav.go(Route.Record(h.a)) }, icon = Icons.Rounded.Album, onLong = { albumOptions(h.a) })
        is Hit.Listing -> CoverCard(h.p.art(400), h.p.title, h.p.by, { kept(); Nav.go(Route.RemoteList(h.p)) }, stacked = true)
    }
}
