// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import uk.jj.musictv.core.Core
import uk.jj.musictv.core.SelfUpdate
import uk.jj.musictv.data.LibraryData
import uk.jj.musictv.data.Look
import uk.jj.musictv.data.Resume
import uk.jj.musictv.data.ThemeMode
import uk.jj.musictv.engine.Mix
import uk.jj.musictv.engine.Stations
import uk.jj.musictv.engine.Track
import uk.jj.musictv.player.Playback
import uk.jj.musictv.ui.theme.LocalPalette
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun clockText(): String {
    var t by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { t = System.currentTimeMillis(); delay(60_000 - t % 60_000 + 50) } }
    return SimpleDateFormat("HH:mm", Locale.UK).format(Date(t))
}

private fun greeting(name: String): String {
    val part = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) { in 5..11 -> "Good morning"; in 12..17 -> "Good afternoon"; else -> "Good evening" }
    return if (name == "Me") part else "$part, $name"
}

private sealed interface Recent { data class Resuming(val r: Resume, val t: Track) : Recent; data class Song(val t: Track) : Recent }

private fun recents(d: LibraryData, r: Resume): List<Recent> = buildList {
    r.queue.getOrNull(r.index)?.track?.let { add(Recent.Resuming(r, it)) }
    d.history.map { it.track }.filter { t -> t.id != r.queue.getOrNull(r.index)?.track?.id }.take(18).forEach { add(Recent.Song(it)) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen() {
    val pal = LocalPalette.current
    val s by Core.settings.flow.collectAsState()
    val lib by Core.library.data.collectAsState()
    val mixes by Feed.mixes.collectAsState()
    val trending by Feed.trending.collectAsState()
    val charts by Feed.charts.collectAsState()
    val because by Feed.because.collectAsState()
    val loading by Feed.loading.collectAsState()
    val problem by Feed.problem.collectAsState()
    val kid = Core.kids
    LaunchedEffect(Unit) { Core.mendNames(); Feed.load(); while (true) { delay(if (Feed.problem.value != null) 20_000 else 30 * 60_000L); Feed.load() } }
    val d = LocalDensity.current
    val list = rememberLazyListState()
    /** True while the remote is on the top bar or the first row. */
    val upTop = remember { java.util.concurrent.atomic.AtomicBoolean(true) }
    fun Modifier.top(yes: Boolean) = onFocusChanged { if (it.hasFocus) upTop.set(yes) }
    val resume by Core.library.resume.collectAsState()
    val recent = remember(resume, lib.history, kid) { recents(lib, resume).filter { kid == null || kid.approves(when (it) { is Recent.Resuming -> it.t; is Recent.Song -> it.t }) } }
    val seenOld = remember { lib.seenReleases }
    CompositionLocalProvider(LocalBringIntoViewSpec provides remember { pivotSpec(with(d) { 86.dp.toPx() }) { upTop.get() } }) {
        LazyColumn(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(pal.bg2.copy(alpha = 0.85f), Color.Transparent), center = androidx.compose.ui.geometry.Offset(with(d) { 760.dp.toPx() }, -60f), radius = with(d) { 520.dp.toPx() })),
            state = list, contentPadding = PaddingValues(bottom = 160.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item(key = "top") { Box(Modifier.top(true)) { HomeTop(greeting(Core.profiles.current.name)) } }
            if (recent.isNotEmpty()) item(key = "recent") {
                TvRow("Continue listening", recent, Modifier.top(true), key = { when (it) { is Recent.Resuming -> "resume"; is Recent.Song -> it.t.id } }) { _, r ->
                    when (r) {
                        is Recent.Resuming -> ResumeCard(r.r, r.t)
                        is Recent.Song -> SongCard(r.t, { start(listOf(r.t), "Recently played") })
                    }
                }
            }
            if (kid != null) {
                if (kid.okLists.isNotEmpty()) item(key = "kl") { TvRow("Playlists for you", kid.okLists, Modifier.top(false), key = { it.id }) { _, p -> CoverCard(p.tracks.firstOrNull()?.art(400) ?: "", p.name, Fmt.songs(p.tracks.size), { start(p.tracks, p.name) }, stacked = true) } }
                if (kid.okArtists.isNotEmpty()) item(key = "ka") { TvRow("Your artists", kid.okArtists, Modifier.top(false), key = { it.id }) { _, a -> ArtistBubble(a, { Nav.go(Route.Person(a)) }, onLong = null) } }
                if (kid.okSongs.isNotEmpty()) item(key = "ks") { TvRow("Your songs", kid.okSongs, Modifier.top(false), key = { it.id }) { i, t -> SongCard(t, { start(kid.okSongs, "Your songs", i) }) } }
                if (kid.okLists.isEmpty() && kid.okArtists.isEmpty() && kid.okSongs.isEmpty()) item(key = "ke") {
                    Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { EmptyState(title = "Nothing here yet", body = "A grown-up can add songs, artists and playlists: in their own profile, hold OK on one and choose Allow for ${kid.name}.") }
                }
            } else {
                item(key = "channels") {
                    val st = remember(lib.stations) { lib.stations + Stations.ready() }
                    TvRow("Music channels", st, Modifier.top(recent.isEmpty()), key = { it.id }) { _, x -> StationCard(x, { tuneIn(x) }, onLong = if (x.own) ({ stationOptions(x) }) else null) }
                }
                if (mixes.isNotEmpty()) item(key = "mixes") { TvRow("Your mixes", mixes, Modifier.top(false), key = { it.id }) { i, m -> MixCard(m, i) } }
                if (lib.releases.isNotEmpty()) item(key = "new") {
                    TvRow("New from your artists", lib.releases, Modifier.top(false), key = { it.id }) { _, a ->
                        CoverCard(a.art(400), a.title, a.artist, { Nav.go(Route.Record(a)) }, icon = Icons.Rounded.Album, badge = if (a.id !in seenOld) "NEW" else "", onLong = { albumOptions(a) },
                            onFocus = { f -> if (f && a.id !in Core.library.value.seenReleases) Core.library.update { x -> x.copy(seenReleases = (x.seenReleases + a.id).toList().takeLast(300).toSet()) } })
                    }
                }
                because?.let { (n, l) -> item(key = "because") { TvRow("Because you played $n", l, Modifier.top(false), key = { it.id }) { i, t -> SongCard(t, { start(l, "Because you played $n", i) }) } } }
                if (trending.isNotEmpty()) item(key = "trend") { TvRow("Top music videos today", trending, Modifier.top(false), key = { it.id }) { i, t -> SongCard(t, { start(trending, "Top music videos", i, look = Look.VIDEO) }, wide = true) } }
                else if (loading) item(key = "sk") { SkeletonRow("Top music videos today") }
                else if (problem != null) item(key = "prob") { ProblemLine(problem!!) }
                if (charts.isNotEmpty()) item(key = "charts") { TvRow("Charts", charts, Modifier.top(false), key = { it.id }) { _, p -> CoverCard(p.art(400), p.title, p.by, { Nav.go(Route.RemoteList(p)) }, stacked = true) } }
                if (lib.playlists.isNotEmpty()) item(key = "pl") { TvRow("Your playlists", lib.playlists, Modifier.top(false), key = { it.id }) { _, p -> CoverCard(p.tracks.firstOrNull()?.art(400) ?: "", p.name, Fmt.songs(p.tracks.size), { Nav.go(Route.LocalList(p.id)) }, stacked = true, onLong = { playlistOptions(p) }) } }
                if (lib.artists.isNotEmpty()) item(key = "ar") { TvRow("Artists you follow", lib.artists, Modifier.top(false), key = { it.id }) { _, a -> ArtistBubble(a, { Nav.go(Route.Person(a)) }) } }
            }
        }
    }
}

@Composable
private fun HomeTop(hello: String) {
    val pal = LocalPalette.current; val ctx = LocalContext.current
    val s by Core.settings.flow.collectAsState()
    val up by Core.update.collectAsState(); val st by SelfUpdate.state.collectAsState()
    val loading by Feed.loading.collectAsState()
    val scope = rememberCoroutineScope()
    val dark = uk.jj.musictv.ui.theme.isDark(s)
    Row(Modifier.fillMaxWidth().padding(start = 48.dp, end = 48.dp, top = 26.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(hello, style = MaterialTheme.typography.displaySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        up?.let { TvButton(UpdateFlow.label(st, it), { UpdateFlow.start(ctx) }, icon = Icons.Rounded.SystemUpdate, primary = true, compact = true) }
        if (Core.kids == null) RoundButton(Icons.Rounded.Refresh, { if (!loading) scope.launch { Feed.load(force = true); Overlays.toast(if (Feed.problem.value == null) "Home is up to date" else "Couldn't refresh. Check the TV's internet.") } }, size = 38.dp, label = "Refresh Home")
        RoundButton(if (dark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode, { Core.settings.update { it.copy(themeMode = if (dark) ThemeMode.LIGHT else ThemeMode.DARK) } }, size = 38.dp, label = if (dark) "Switch to light" else "Switch to dark")
        if (Core.kids == null) RoundButton(Icons.Rounded.PhoneAndroid, { Nav.tab(Tab.PHONE) }, size = 38.dp, label = "Phone and party")
        Text(clockText(), style = MaterialTheme.typography.titleLarge, color = pal.muted, modifier = Modifier.padding(start = 6.dp))
    }
}

/** The first card on Home: exactly what was playing, at the same spot. */
@Composable
private fun ResumeCard(r: Resume, t: Track) {
    val pal = LocalPalette.current
    val now by Playback.now.collectAsState()
    val on = now.track?.id == t.id
    val st = r.stationId.isNotBlank()
    val h = CardWidth
    TvSurface({ if (!on) Playback.resumeLast() else Playback.resume(); Nav.openPlayer() }, Modifier.width(h * 2.25f).height(h), onLong = { songOptions(t) }, sheen = true, color = pal.cardHi, label = "Carry on with ${t.title}, ${t.artist}") { f ->
        if (st) Img(t.wide, Modifier.fillMaxSize(), fallback = t.still)
        Box(Modifier.fillMaxSize().background(if (st) Brush.horizontalGradient(listOf(Color(0xE6120914), Color(0x66120914))) else Brush.linearGradient(listOf(pal.accent.copy(alpha = 0.34f), pal.accent2.copy(alpha = 0.18f)))))
        Row(Modifier.fillMaxSize().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!st) { Img(t.art(400), Modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp)), fallback = t.still); Spacer(Modifier.width(14.dp)) }
            Column(Modifier.weight(1f)) {
                val ink = if (st) Color.White else pal.text
                Text(if (on) "Playing now" else r.from.ifBlank { "Carry on" }, style = MaterialTheme.typography.labelMedium, color = if (st) Color(0xFFFFB84D) else pal.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Text(t.title, style = MaterialTheme.typography.headlineSmall, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(t.artist, style = MaterialTheme.typography.bodyMedium, color = ink.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.clip(RoundedCornerShape(50)).background(if (f) pal.accent else ink.copy(alpha = 0.14f)).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (on) MiniBars(15.dp, 13.dp, if (f) pal.onAccent else ink) else Icon(Icons.Rounded.PlayArrow, null, tint = if (f) pal.onAccent else ink, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (on) "Open" else if (r.positionMs > 5000 && !st) "Carry on from ${Fmt.clock(r.positionMs)}" else "Carry on", style = MaterialTheme.typography.labelLarge, color = if (f) pal.onAccent else ink, maxLines = 1)
                }
            }
        }
    }
}

/** A mix's cover: four covers from inside it, with its name across the corner. */
@Composable
private fun MixCard(m: Mix, i: Int) {
    val pal = LocalPalette.current
    val pics = remember(m) { m.seeds.map { it.art(240) }.filter { it.isNotBlank() }.distinct().take(4) }
    var focused by remember { mutableStateOf(false) }
    Column(Modifier.width(CardWidth)) {
        TvSurface({ Feed.playMix(m.id) }, Modifier.fillMaxWidth().aspectRatio(1f), sheen = true, color = pal.cardHi, onFocus = { focused = it }, label = "${m.name}. ${m.blurb}") {
            if (pics.size >= 4) Column { for (r in 0..1) Row(Modifier.weight(1f)) { for (c in 0..1) Img(pics[r * 2 + c], Modifier.weight(1f).fillMaxSize()) } } else if (pics.isNotEmpty()) Img(pics[0], Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6120914)), startY = 60f)))
            Row(Modifier.align(Alignment.BottomStart).padding(10.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Rounded.AutoAwesome, null, tint = if (i % 2 == 0) Color(0xFFFF7FA9) else Color(0xFFFFB84D), modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Mix", color = Color.White, style = MaterialTheme.typography.titleMedium) }
        }
        Spacer(Modifier.height(8.dp))
        Text(m.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (focused) pal.text else pal.text.copy(alpha = 0.86f))
        Text(m.blurb, style = MaterialTheme.typography.bodySmall, color = pal.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ProblemLine(text: String) {
    val pal = LocalPalette.current; val scope = rememberCoroutineScope()
    Row(Modifier.padding(horizontal = 48.dp, vertical = 10.dp).clip(RoundedCornerShape(16.dp)).background(pal.card).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.CloudOff, null, tint = pal.warn, modifier = Modifier.size(26.dp)); Spacer(Modifier.width(14.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.width(440.dp)); Spacer(Modifier.width(18.dp))
        TvButton("Try again", { scope.launch { Core.quickRepair(); Feed.load(force = true) } }, icon = Icons.Rounded.Refresh, compact = true)
    }
}
