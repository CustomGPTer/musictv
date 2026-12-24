// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uk.jj.musictv.core.Core
import uk.jj.musictv.core.Files
import uk.jj.musictv.data.Look
import uk.jj.musictv.engine.Album as Record
import uk.jj.musictv.engine.Artist
import uk.jj.musictv.engine.ArtistPage
import uk.jj.musictv.engine.ListRef
import uk.jj.musictv.engine.Station
import uk.jj.musictv.engine.Track
import uk.jj.musictv.engine.TrackList
import uk.jj.musictv.player.Playback
import uk.jj.musictv.ui.theme.LocalPalette
import kotlin.math.abs

@Composable
fun LibraryScreen() {
    val pal = LocalPalette.current
    val lib by Core.library.data.collectAsState()
    val kid = Core.kids
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 90.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item { ScreenHeader("Library", "Everything ${Core.profiles.current.name.let { if (it == "Me") "you keep" else "$it keeps" }}, on this TV only") }
        item {
            Row(Modifier.padding(horizontal = 48.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Tile(Icons.Rounded.Favorite, "Saved songs", Fmt.songs(lib.songs.size), Modifier.weight(1f)) { Nav.go(Route.Saved) }
                Tile(Icons.Rounded.History, "History", if (Core.historyPaused()) "Paused" else Fmt.songs(lib.history.size), Modifier.weight(1f)) { Nav.go(Route.History) }
                if (kid == null) Tile(Icons.Rounded.Usb, "USB and this TV", "Your own music files", Modifier.weight(1f)) { Nav.go(Route.Files) }
                if (lib.gone.isNotEmpty() && kid == null) Tile(Icons.Rounded.LinkOff, "Taken down", "${Fmt.songs(lib.gone.size)}, with replacements", Modifier.weight(1f)) { Nav.go(Route.Gone) }
            }
        }
        item {
            Column {
                TvRow("Playlists", listOf(null) + lib.playlists, key = { it?.id ?: "new" }) { _, p ->
                    if (p == null) CoverCard("", "New playlist", "", { Overlays.ask("New playlist", hint = "Give it a name") { n -> val id = Core.library.createPlaylist(n); Nav.go(Route.LocalList(id)) } }, icon = Icons.Rounded.Add)
                    else CoverCard(p.tracks.firstOrNull()?.art(400) ?: "", p.name, Fmt.songs(p.tracks.size), { Nav.go(Route.LocalList(p.id)) }, stacked = true, onLong = { playlistOptions(p) })
                }
            }
        }
        if (lib.artists.isNotEmpty()) item { TvRow("Artists you follow", lib.artists, key = { it.id }) { _, a -> ArtistBubble(a, { Nav.go(Route.Person(a)) }) } }
        if (lib.albums.isNotEmpty()) item { TvRow("Albums", lib.albums, key = { it.id }) { _, a -> CoverCard(a.art(400), a.title, a.artist, { Nav.go(Route.Record(a)) }, icon = Icons.Rounded.Album, onLong = { albumOptions(a) }) } }
        if (lib.stations.isNotEmpty()) item { TvRow("Your channels", lib.stations, key = { it.id }) { _, s -> StationCard(s, { tuneIn(s) }, onLong = { stationOptions(s) }) } }
        if (lib.songs.isEmpty() && lib.playlists.isEmpty() && lib.artists.isEmpty() && kid == null) item {
            Text("Hold OK on any song to save it, put it on a playlist or start a mix from it.", style = MaterialTheme.typography.bodyLarge, color = pal.muted, modifier = Modifier.padding(horizontal = 48.dp))
        }
    }
}

@Composable
private fun Tile(icon: ImageVector, title: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
    val pal = LocalPalette.current
    TvSurface(onClick, modifier.height(74.dp), color = pal.cardHi, scale = 1.04f, label = "$title, $sub") {
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = pal.accent, modifier = Modifier.size(25.dp)); Spacer(Modifier.width(13.dp))
            Column { Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(sub, style = MaterialTheme.typography.bodySmall, color = pal.muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

// ------------------------------------------------------------------ one screen for every list of songs
/** The cover, name and buttons on the left; the songs on the right. */
@Composable
fun SongList(
    title: String, by: String, art: String, tracks: List<Track>, busy: Boolean = false, problem: String? = null, onRetry: () -> Unit = {}, icon: ImageVector = Icons.Rounded.MusicNote,
    empty: String = "Nothing here yet", covers: Boolean = true, notes: (Track) -> String = { "" }, extra: (Track) -> List<PanelItem> = { emptyList() }, buttons: @Composable () -> Unit = {},
) {
    val pal = LocalPalette.current
    Row(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(pal.bg2.copy(alpha = 0.7f), pal.bg)))) {
        Column(Modifier.width(290.dp).fillMaxHeight().padding(start = 48.dp, end = 22.dp, top = 34.dp)) {
            Box(Modifier.size(176.dp).clip(RoundedCornerShape(16.dp)).background(Brush.linearGradient(listOf(pal.accent.copy(alpha = 0.5f), pal.accent2.copy(alpha = 0.4f)))), contentAlignment = Alignment.Center) {
                if (art.isBlank()) Icon(icon, null, tint = Color.White, modifier = Modifier.size(56.dp)) else Img(art, Modifier.fillMaxSize(), fallback = tracks.firstOrNull()?.still ?: "")
            }
            Spacer(Modifier.height(14.dp))
            Text(title, style = MaterialTheme.typography.headlineMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(listOf(by, if (tracks.isEmpty()) "" else Fmt.songs(tracks.size), Fmt.total(tracks)).filter { it.isNotBlank() }.joinToString("  ·  "), style = MaterialTheme.typography.bodyMedium, color = pal.muted, maxLines = 3, modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(14.dp))
            if (tracks.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                TvButton("Play", { start(tracks, title) }, icon = Icons.Rounded.PlayArrow, primary = true, compact = true)
                TvButton("Shuffle", { start(tracks, title, shuffle = true) }, icon = Icons.Rounded.Shuffle, compact = true)
            }
            Spacer(Modifier.height(9.dp))
            buttons()
        }
        Box(Modifier.weight(1f).fillMaxHeight()) {
            when {
                tracks.isNotEmpty() -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 30.dp, bottom = 60.dp, end = 44.dp, start = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    itemsIndexed(tracks, key = { i, t -> "$i${t.id}" }) { i, t -> SongLine(t, i + 1, { start(tracks, title, i) }, onLong = { songOptions(t, extra(t)) }, showCover = covers, note = notes(t)) }
                }
                busy -> CircularProgressIndicator(Modifier.align(Alignment.Center).size(42.dp), color = pal.accent, strokeWidth = 3.dp)
                problem != null -> EmptyState(Icons.Rounded.LinkOff, "Couldn't open this", problem, Modifier.align(Alignment.Center), action = "Try again", onAction = onRetry)
                else -> EmptyState(title = empty, body = "", modifier = Modifier.align(Alignment.Center))
            }
        }
    }
}

private class Loaded<T>(val v: T? = null, val busy: Boolean = true, val problem: String? = null)

@Composable
private fun <T> load(key: Any, tick: Int, f: () -> T): Loaded<T> {
    val s by produceState(Loaded<T>(), key, tick) {
        value = Loaded(value.v)
        val r = withContext(Dispatchers.IO) { runCatching(f) }
        value = Loaded(r.getOrNull(), false, if (r.isSuccess) null else if (Core.online()) "The music site didn't answer. Try again in a moment." else Playback.NO_NET)
    }
    return s
}

@Composable
fun AlbumScreen(a: Record) {
    var tick by remember { mutableIntStateOf(0) }
    val r = load(a.id, tick) { Core.finder.album(a) }
    val lib by Core.library.data.collectAsState()
    val has = lib.albums.any { it.id == a.id }
    val l = r.v
    SongList(a.title.ifBlank { l?.title ?: "Album" }, listOf(a.artist.ifBlank { l?.by ?: "" }, a.kind.takeIf { it != "Album" } ?: "", a.year).filter { it.isNotBlank() }.joinToString("  ·  "), a.art(500).ifBlank { l?.thumb ?: "" }, Core.visible(l?.tracks.orEmpty()), r.busy, r.problem, { tick++ }, Icons.Rounded.Album, covers = false,
        empty = if (Core.kids != null) "Nothing on this album is on your list" else "No songs found on this album") {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            TvButton(if (has) "Saved" else "Save album", { Core.library.toggleAlbum(a.copy(title = a.title.ifBlank { l?.title ?: "Album" })) }, icon = if (has) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, compact = true)
            if (l != null && l.tracks.isNotEmpty()) TvButton("Add to a playlist", { pickPlaylist(l.tracks) }, icon = Icons.AutoMirrored.Rounded.PlaylistAdd, compact = true)
        }
    }
}

@Composable
fun RemoteListScreen(p: ListRef) {
    var tick by remember { mutableIntStateOf(0) }
    val r: Loaded<TrackList> = load(p.id, tick) { Core.finder.playlist(p.id) }
    val lib by Core.library.data.collectAsState()
    val saved = lib.playlists.any { it.sourceId == p.id }
    val l = Core.visible(r.v?.tracks.orEmpty())
    SongList(p.title, p.by, p.art(500), l, r.busy, r.problem, { tick++ }) {
        if (l.isNotEmpty() && Core.kids == null) TvButton(if (saved) "In your playlists" else "Keep a copy", { if (!saved) { Core.library.createPlaylist(p.title, l, p.id); Overlays.toast("Copied to your playlists") } }, icon = if (saved) Icons.Rounded.Favorite else Icons.AutoMirrored.Rounded.PlaylistAdd, compact = true)
    }
}

@Composable
fun LocalListScreen(id: String) {
    val lib by Core.library.data.collectAsState()
    val p = lib.playlists.firstOrNull { it.id == id }
    LaunchedEffect(p == null) { if (p == null && Nav.top == Route.LocalList(id)) Nav.back() }
    p ?: return
    SongList(p.name, "Playlist", p.tracks.firstOrNull()?.art(500) ?: "", p.tracks, empty = "This playlist is empty. Hold OK on any song and choose Add to a playlist.",
        extra = { t -> listOf(
            PanelItem("Move up", icon = Icons.Rounded.ArrowUpward) { Core.library.move(id, t.id, -1) }, PanelItem("Move down", icon = Icons.Rounded.ArrowDownward) { Core.library.move(id, t.id, 1) },
            PanelItem("Take off this playlist", icon = Icons.Rounded.Delete) { Core.library.removeFrom(id, t.id); Overlays.toast("Taken off ${p.name}") }) }) {
        TvButton("More", { playlistOptions(p) }, icon = Icons.Rounded.MoreHoriz, compact = true)
    }
}

@Composable
fun SavedScreen() {
    val lib by Core.library.data.collectAsState()
    SongList("Saved songs", "", "", Core.visible(lib.songs), icon = Icons.Rounded.Favorite, empty = "No saved songs yet. Hold OK on any song and choose Save.")
}

@Composable
fun HistoryScreen() {
    val lib by Core.library.data.collectAsState()
    val at = remember(lib.history) { lib.history.associate { it.track.id to it } }
    SongList("History", if (Core.historyPaused()) "Paused" else "Kept only on this TV", "", lib.history.map { it.track }.let { l -> if (Core.kids != null) Core.visible(l) else l }, icon = Icons.Rounded.History, empty = if (Core.historyPaused()) "History is paused" else "Songs you play appear here",
        notes = { t -> at[t.id]?.let { h -> Fmt.ago(h.at) + if (h.plays > 1) "  ·  played ${h.plays} times" else "" } ?: "" }) {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            val paused = lib.historyPaused
            TvButton(if (paused) "Turn history on" else "Pause history", { Core.library.update { it.copy(historyPaused = !paused) } }, compact = true)
            if (lib.history.isNotEmpty()) TvButton("Clear history", { Overlays.show(PanelSpec("Clear all history?", listOf(PanelItem("Clear it", "Your mixes start again from what you play next", danger = true) { Core.library.clearHistory(); Feed.reset(); Overlays.toast("History cleared") }, PanelItem("Keep it") {}), focusIndex = 1)) }, icon = Icons.Rounded.Delete, compact = true)
        }
    }
}

/** Songs that have been taken down, each with the copy Music TV found in its place. */
@Composable
fun GoneScreen() {
    val pal = LocalPalette.current
    val lib by Core.library.data.collectAsState()
    val old = remember(lib) { lib.gone.mapNotNull { g -> (lib.songs + lib.playlists.flatMap { it.tracks } + lib.history.map { it.track }).firstOrNull { it.id == g.id }?.let { it to g.suggestion } } }
    LaunchedEffect(old.isEmpty()) { if (old.isEmpty() && Nav.top == Route.Gone) Nav.back() }
    Column(Modifier.fillMaxSize().background(pal.bg)) {
        ScreenHeader("Taken down", "These have gone from the music site. Swap each one for a copy that plays.") {
            val ready = old.filter { it.second != null }
            if (ready.size > 1) TvButton("Swap all ${ready.size}", { ready.forEach { (t, s) -> Core.library.acceptReplacement(t.id, s!!) }; Overlays.toast("All swapped") }, icon = Icons.Rounded.AutoAwesome, primary = true, compact = true)
        }
        LazyColumn(contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 12.dp, bottom = 60.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(old, key = { _, p -> p.first.id }) { i, (t, s) ->
                SongLine(t, i + 1, { if (s != null) { Core.library.acceptReplacement(t.id, s); Overlays.toast("Swapped for a copy that plays") } else songOptions(t) }, note = if (s != null) "Press OK to use ${s.artist}: ${s.title}" else "No other copy found yet")
            }
        }
    }
}

// ------------------------------------------------------------------ an artist
@Composable
fun ArtistScreen(a: Artist) {
    val pal = LocalPalette.current
    var tick by remember { mutableIntStateOf(0) }
    val r: Loaded<ArtistPage> = load(a.id, tick) { Core.finder.artist(a.id, a.name) }
    val lib by Core.library.data.collectAsState()
    val p = r.v; val who = p?.artist?.takeIf { it.thumb.isNotBlank() } ?: a
    val follows = lib.artists.any { it.id == a.id }; val kid = Core.kids != null
    val songs = Core.visible(p?.songs.orEmpty()); val vids = Core.visible(p?.videos.orEmpty())
    Box(Modifier.fillMaxSize().background(pal.bg)) {
        val wide = p?.wide?.ifBlank { null } ?: who.art(1000)
        if (wide.isNotBlank()) Img(wide, Modifier.fillMaxWidth().height(300.dp))
        Box(Modifier.fillMaxWidth().height(301.dp).background(Brush.verticalGradient(listOf(pal.bg.copy(alpha = 0.35f), pal.bg.copy(alpha = 0.75f), pal.bg))))
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 70.dp, bottom = 80.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                Column(Modifier.padding(horizontal = 48.dp)) {
                    Text(a.name.ifBlank { who.name }, style = MaterialTheme.typography.displayLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val about = who.note.ifBlank { p?.about?.lineSequence()?.firstOrNull()?.take(180) ?: "" }
                    if (about.isNotBlank()) Text(about, style = MaterialTheme.typography.bodyLarge, color = pal.text.copy(alpha = 0.8f), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp).width(600.dp))
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TvButton("Play", { if (songs.isNotEmpty()) start(songs, a.name) else if (vids.isNotEmpty()) start(vids, a.name) }, icon = Icons.Rounded.PlayArrow, primary = true, busy = r.busy && p == null)
                        if (songs.size > 2) TvButton("Shuffle", { start(songs, a.name, shuffle = true) }, icon = Icons.Rounded.Shuffle)
                        if (!kid) TvButton("Video channel", { tuneIn(Station("artist:" + a.id, a.name, "Videos by ${a.name}", abs(a.name.hashCode()) % 360, artists = listOf(a), own = true)) }, icon = Icons.Rounded.Tv)
                        if (!kid) TvButton(if (follows) "Following" else "Follow", { Core.library.toggleFollow(if (follows) a else who.copy(name = a.name.ifBlank { who.name })) }, icon = if (follows) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder)
                        if (!kid) RoundButton(Icons.Rounded.MoreHoriz, { artistOptions(who) }, label = "More")
                    }
                }
            }
            if (p == null && r.busy) item { SkeletonRow("Songs") }
            if (r.problem != null && p == null) item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { EmptyState(Icons.Rounded.LinkOff, "Couldn't open ${a.name}", r.problem, action = "Try again", onAction = { tick++ }) } }
            if (songs.isNotEmpty()) item { TvRow("Songs", songs, key = { it.id }) { i, t -> SongCard(t, { start(songs, a.name, i) }) } }
            if (vids.isNotEmpty()) item { TvRow("Videos", vids, key = { it.id }) { i, t -> SongCard(t, { start(vids, a.name, i, look = Look.VIDEO) }, wide = true) } }
            if (p != null && p.albums.isNotEmpty()) item { TvRow("Albums", p.albums, key = { it.id }) { _, b -> CoverCard(b.art(400), b.title, b.year, { Nav.go(Route.Record(b)) }, icon = Icons.Rounded.Album, onLong = { albumOptions(b) }) } }
            if (p != null && p.singles.isNotEmpty()) item { TvRow("Singles", p.singles, key = { it.id }) { _, b -> CoverCard(b.art(400), b.title, b.year, { Nav.go(Route.Record(b)) }, icon = Icons.Rounded.Album, onLong = { albumOptions(b) }) } }
            if (p != null && p.similar.isNotEmpty() && !kid) item { TvRow("Similar artists", p.similar, key = { it.id }) { _, x -> ArtistBubble(x, { Nav.go(Route.Person(x)) }) } }
        }
    }
}

// ------------------------------------------------------------------ your own files
@Composable
fun FilesScreen() {
    val pal = LocalPalette.current; val ctx = LocalContext.current
    val drives by Files.drives.collectAsState(); val busy by Files.scanning.collectAsState()
    var allowed by remember { mutableStateOf(Files.allowed(ctx)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it; if (it) Files.scan(ctx) else Overlays.toast("Music TV can't see your files without that") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> r.data?.data?.let { allowed = true; Files.choose(ctx, it) } }
    LaunchedEffect(allowed) { Files.listen(ctx); if (allowed && drives.isEmpty()) Files.scan(ctx) }
    Column(Modifier.fillMaxSize().background(pal.bg)) {
        ScreenHeader("USB and this TV", if (busy) "Looking for music…" else "Plug in a USB stick or drive with music on it. Nothing is copied.") {
            if (allowed) TvButton("Look again", { Files.scan(ctx) }, icon = Icons.Rounded.Refresh, busy = busy, compact = true)
            val i = remember { Files.picker(ctx) }
            if (i != null) TvButton("Choose a folder", { runCatching { pick.launch(i) }.onFailure { Overlays.toast("This TV has no folder chooser") } }, icon = Icons.Rounded.Folder, compact = true)
        }
        if (!allowed && drives.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyState(Icons.Rounded.Usb, "Play your own music", "The TV will ask whether Music TV may see music files. It only reads them; nothing leaves the TV.", action = "Allow", onAction = { ask.launch(Files.permission) })
        }
        else if (drives.all { it.tracks.isEmpty() }) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (busy) CircularProgressIndicator(color = pal.accent, strokeWidth = 3.dp) else EmptyState(Icons.Rounded.Usb, "No music found", "Music TV plays MP3, M4A, FLAC, OGG, Opus and WAV files. Some TVs hide USB drives from apps; Choose a folder gets round that.")
        }
        else LazyColumn(contentPadding = PaddingValues(top = 14.dp, bottom = 80.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            // Two sticks can have the same name, and a folder can be called "All songs": places are told apart by where they are.
            drives.filter { it.tracks.isNotEmpty() }.forEachIndexed { at, d ->
                item(key = "drive$at") {
                    val folders = listOf(Triple("all", "All songs", d.tracks)) + d.folders.entries.map { Triple("in " + it.key, it.key, it.value) }
                    TvRow(d.name, folders, sub = Fmt.songs(d.tracks.size), key = { it.first }) { i, (_, n, l) ->
                        CoverCard(l.firstOrNull { it.thumb.isNotBlank() }?.thumb ?: "", n.substringAfterLast('/'), Fmt.songs(l.size), { Nav.go(Route.Folder(if (i == 0) d.name else n.substringAfterLast('/'), l)) }, icon = if (i == 0) Icons.Rounded.MusicNote else Icons.Rounded.Folder)
                    }
                }
            }
        }
    }
}

@Composable
fun FolderScreen(title: String, tracks: List<Track>) = SongList(title, "On your drive", tracks.firstOrNull { it.thumb.isNotBlank() }?.thumb ?: "", tracks, icon = Icons.Rounded.Folder)
