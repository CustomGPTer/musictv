// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.LocalFlorist
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.MusicVideo
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Rocket
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import uk.jj.musictv.core.Core
import uk.jj.musictv.core.Idle
import uk.jj.musictv.data.Look
import uk.jj.musictv.data.Playlist
import uk.jj.musictv.data.Profile
import uk.jj.musictv.engine.Album as Record
import uk.jj.musictv.engine.Artist
import uk.jj.musictv.engine.Station
import uk.jj.musictv.engine.Track
import uk.jj.musictv.player.Playback
import uk.jj.musictv.ui.theme.LocalLightMotion
import uk.jj.musictv.ui.theme.LocalPalette
import uk.jj.musictv.ui.theme.Marquee
import kotlin.math.abs
import kotlin.math.sin

// ------------------------------------------------------------------ headers
@Composable
fun ScreenHeader(title: String, sub: String = "", modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    val pal = LocalPalette.current
    Row(modifier.fillMaxWidth().padding(start = 48.dp, end = 48.dp, top = 30.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.displaySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodyLarge, color = pal.muted, maxLines = 2, modifier = Modifier.padding(top = 3.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

// ------------------------------------------------------------------ cards
/** A cover with a name under it: songs, albums, playlists and mixes all use this one shape. */
@Composable
fun CoverCard(
    art: String, title: String, sub: String, onClick: () -> Unit, modifier: Modifier = Modifier, width: Dp = CardWidth, wide: Boolean = false,
    fallback: String = "", icon: ImageVector = Icons.Rounded.MusicNote, badge: String = "", playing: Boolean = false, stacked: Boolean = false,
    onLong: (() -> Unit)? = null, requester: FocusRequester? = null, onFocus: ((Boolean) -> Unit)? = null,
) {
    val pal = LocalPalette.current
    var focused by remember { mutableStateOf(false) }
    val spoken = listOf(title, sub, badge).filter { it.isNotBlank() }.joinToString(", ") + if (onLong != null) ". Hold OK for options" else ""
    Column(modifier.width(width)) {
        Box {
            if (stacked) Box(Modifier.padding(horizontal = 9.dp).fillMaxWidth().aspectRatio(if (wide) 16f / 9f else 1f).graphicsLayer { translationY = -9f }.clip(RoundedCornerShape(13.dp)).background(pal.cardTop))
            TvSurface(onClick, Modifier.fillMaxWidth().aspectRatio(if (wide) 16f / 9f else 1f), onLong = onLong, sheen = true, requester = requester, color = pal.cardHi, label = spoken,
                onFocus = { focused = it; onFocus?.invoke(it) }) {
                if (art.isBlank()) Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(pal.accent.copy(alpha = 0.45f), pal.accent2.copy(alpha = 0.35f)))), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(38.dp))
                } else Img(art, Modifier.fillMaxSize(), fallback = fallback)
                if (playing) Box(Modifier.align(Alignment.BottomStart).padding(8.dp).clip(RoundedCornerShape(7.dp)).background(Color(0xCC120914)).padding(horizontal = 7.dp, vertical = 5.dp)) { MiniBars(16.dp, 14.dp) }
                if (badge.isNotBlank()) Badge(badge, Modifier.align(Alignment.BottomEnd).padding(7.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = if (wide) 1 else 2, overflow = TextOverflow.Ellipsis, color = if (focused) pal.text else pal.text.copy(alpha = 0.86f), modifier = Modifier.padding(horizontal = 2.dp))
        if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = pal.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 2.dp, vertical = 1.dp))
    }
}

@Composable
fun SongCard(t: Track, onClick: () -> Unit, modifier: Modifier = Modifier, wide: Boolean = false, onLong: () -> Unit = { songOptions(t) }, requester: FocusRequester? = null, onFocus: ((Boolean) -> Unit)? = null) {
    val now by Playback.now.collectAsState()
    CoverCard(if (wide) t.wide else t.art(400), t.title, t.artist, onClick, modifier, if (wide) WideWidth else CardWidth, wide, fallback = t.still, playing = now.track?.id == t.id, onLong = onLong, requester = requester, onFocus = onFocus)
}

@Composable
fun ArtistBubble(a: Artist, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 104.dp, selected: Boolean = false, onLong: (() -> Unit)? = { artistOptions(a) }, onFocus: ((Boolean) -> Unit)? = null) {
    val pal = LocalPalette.current
    var focused by remember { mutableStateOf(false) }
    Column(modifier.width(size + 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TvSurface(onClick, Modifier.size(size), onLong = onLong, shape = CircleShape, scale = 1.08f, onFocus = { focused = it; onFocus?.invoke(it) }, label = a.name + if (selected) ", chosen" else "") {
            Avatar(a.art(), size, name = a.name)
            if (selected) Box(Modifier.fillMaxSize().border(4.dp, pal.accent, CircleShape))
        }
        Spacer(Modifier.height(8.dp))
        Text(a.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, color = if (focused || selected) pal.text else pal.text.copy(alpha = 0.8f))
    }
}

/** A channel's two colours, darkened as far as each needs for white words to read clearly on them. */
fun ident(hue: Int): Pair<Color, Color> {
    fun safe(h: Float, s: Float, from: Float, ratio: Float): Color { var v = from; while (v > 0.2f && uk.jj.musictv.ui.theme.contrast(Color.White, Color.hsv(h % 360f, s, v)) < ratio) v -= 0.02f; return Color.hsv(h % 360f, s, v) }
    return safe(hue.toFloat(), 0.80f, 0.42f, 6.5f) to safe(hue + 34f, 0.74f, 0.80f, 4.6f)
}

/** A channel's own little ident: its colour, its name in the display face, and sound bars that dance while the remote is on it. */
@Composable
fun StationCard(st: Station, onClick: () -> Unit, modifier: Modifier = Modifier, width: Dp = WideWidth, onLong: (() -> Unit)? = null, requester: FocusRequester? = null, onFocus: ((Boolean) -> Unit)? = null) {
    var focused by remember { mutableStateOf(false) }
    val light = LocalLightMotion.current
    val now by Playback.now.collectAsState()
    val onAir = now.station?.id == st.id
    var t by remember { mutableFloatStateOf(st.hue * 0.1f) }
    if (focused && !light) LaunchedEffect(Unit) { val s = withFrameNanos { it }; val from = t; while (true) withFrameNanos { t = from + (it - s) / 1e9f } }
    val (a, b) = remember(st.hue) { ident(st.hue) }
    TvSurface(onClick, modifier.width(width).aspectRatio(16f / 9f), onLong = onLong, requester = requester, sheen = true, onFocus = { focused = it; onFocus?.invoke(it) }, label = "${st.name} channel. ${st.blurb}") {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.linearGradient(listOf(a, b), Offset(0f, size.height), Offset(size.width, 0f)))
            val n = 17; val gap = size.width / n
            for (i in 0 until n) {
                val h = size.height * (0.10f + 0.34f * abs(sin(i * 0.9f + t * 3.1f + st.hue) * sin(i * 0.37f + t * 1.7f)))
                drawRoundRect(Color.White.copy(alpha = 0.20f), Offset(i * gap + gap * 0.22f, size.height - h), Size(gap * 0.56f, h + 20f), CornerRadius(gap * 0.28f))
            }
        }
        Column(Modifier.padding(14.dp)) {
            Text(st.name, fontFamily = Marquee, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, lineHeight = 20.sp, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (st.blurb.isNotBlank()) Text(st.blurb, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.88f), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        }
        if (onAir) Badge("ON NOW", Modifier.align(Alignment.TopEnd).padding(9.dp), bg = Color.White, fg = Color(0xFF240616))
    }
}

/** One line of a song list. */
@Composable
fun SongLine(t: Track, n: Int, onClick: () -> Unit, modifier: Modifier = Modifier, onLong: () -> Unit = { songOptions(t) }, showCover: Boolean = true, note: String = "", requester: FocusRequester? = null, onFocus: ((Boolean) -> Unit)? = null) {
    val pal = LocalPalette.current
    val now by Playback.now.collectAsState()
    val lib by Core.library.data.collectAsState()
    val playing = now.track?.id == t.id; val saved = lib.songs.any { it.id == t.id }; val gone = lib.gone.any { it.id == t.id }
    TvSurface(onClick, modifier.fillMaxWidth(), onLong = onLong, shape = RoundedCornerShape(12.dp), scale = 1.015f, border = false, glow = false, focusColor = pal.cardTop, requester = requester, onFocus = onFocus,
        label = "${t.title}, ${t.artist}" + (if (gone) ", taken down" else "") + ". Hold OK for options") { f ->
        Row(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(26.dp), contentAlignment = Alignment.CenterStart) { if (playing) MiniBars(16.dp, 14.dp) else Text("$n", style = MaterialTheme.typography.bodyMedium, color = pal.muted) }
            if (showCover) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(pal.cardHi), contentAlignment = Alignment.Center) {
                    if (t.art(120).isBlank()) Icon(Icons.Rounded.MusicNote, null, tint = pal.muted, modifier = Modifier.size(20.dp)) else Img(t.art(120), Modifier.fillMaxSize(), fallback = t.still)
                }
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(t.title, style = MaterialTheme.typography.titleMedium, color = if (playing) pal.accent else pal.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOf(t.artist, note).filter { it.isNotBlank() }.joinToString("  ·  "), style = MaterialTheme.typography.bodySmall, color = pal.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (gone) Badge("TAKEN DOWN", Modifier.padding(end = 10.dp), bg = pal.warn, fg = if (pal.isDark) Color(0xFF240616) else Color.White)
            if (saved) Icon(Icons.Rounded.Favorite, "Saved", tint = pal.accent, modifier = Modifier.size(15.dp))
            Text(Fmt.duration(t.durationSec), style = MaterialTheme.typography.bodyMedium, color = pal.muted, textAlign = TextAlign.End, modifier = Modifier.width(48.dp))
        }
        if (f) Box(Modifier.align(Alignment.CenterStart).width(3.dp).height(26.dp).clip(RoundedCornerShape(2.dp)).background(pal.accent))
    }
}

/** Three little bars that move while music plays. */
@Composable
fun MiniBars(w: Dp, h: Dp, color: Color = LocalPalette.current.accent) {
    val on by Playback.active.collectAsState()
    val light = LocalLightMotion.current
    var t by remember { mutableFloatStateOf(1f) }
    if (on && !light && !Idle.covered && Nav.stack.none { it is Route.Player }) LaunchedEffect(Unit) { while (true) { t = (android.os.SystemClock.elapsedRealtime() / 1000.0 % 1000).toFloat(); delay(60) } }
    Canvas(Modifier.width(w).height(h)) {
        val bw = size.width / 4.4f
        for (i in 0..2) { val k = if (on) 0.3f + 0.7f * abs(sin(t * (4.1f + i * 1.3f) + i * 1.9f)) else 0.28f; drawRoundRect(color, Offset(i * bw * 1.7f, size.height * (1 - k)), Size(bw, size.height * k), CornerRadius(bw / 2)) }
    }
}

// ------------------------------------------------------------------ options for a song, artist, album, playlist, channel
fun openArtist(t: Track) { if (t.artistId.isNotBlank()) { Nav.closePlayer(); Nav.go(Route.Person(Artist(t.artistId, t.artist.split(',').first()))) } else Nav.search(t.artist) }

/** The options panel for any song (hold OK on it, or press the menu key). */
fun songOptions(t: Track, extra: List<PanelItem> = emptyList()) {
    val lib = Core.library; val kids = Core.kids != null; val now = Playback.now.value; val saved = lib.isSaved(t.id); val gone = lib.value.gone.firstOrNull { it.id == t.id }
    Overlays.show(PanelSpec(t.title, buildList {
        gone?.suggestion?.let { s -> add(PanelItem("Use another copy", "${s.title}, ${s.artist}", icon = Icons.Rounded.AutoAwesome) { lib.acceptReplacement(t.id, s); Overlays.toast("Swapped for a copy that plays") }) }
        if (now.track?.id != t.id) add(PanelItem("Play now", icon = Icons.Rounded.PlayArrow) { start(listOf(t), t.title) })
        if (now.track != null && now.track?.id != t.id) {
            add(PanelItem("Play next", icon = Icons.Rounded.SkipNext) { if (Playback.playNext(listOf(t))) Overlays.toast("Plays next") })
            add(PanelItem("Add to the queue", icon = Icons.AutoMirrored.Rounded.QueueMusic) { if (Playback.addToEnd(listOf(t))) Overlays.toast("Added to the queue") })
        }
        add(PanelItem(if (saved) "Remove from Saved songs" else "Save", icon = if (saved) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder) { Overlays.toast(if (lib.toggle(t)) "Saved" else "Removed from Saved songs") })
        add(PanelItem("Add to a playlist", icon = Icons.AutoMirrored.Rounded.PlaylistAdd, keepOpen = true) { pickPlaylist(listOf(t)) })
        if (!t.isLocal && !kids) {
            add(PanelItem("Start a mix from this song", "Songs that go with it, for as long as you like", icon = Icons.Rounded.AutoAwesome) { Playback.radio(t); Nav.openPlayer() })
            if (!t.video) add(PanelItem("Watch the video", icon = Icons.Rounded.MusicVideo) { start(listOf(t), t.title, look = Look.VIDEO) })
        }
        if (t.artist.isNotBlank() && !kids) add(PanelItem("Go to ${t.artist.split(',').first()}", icon = Icons.Rounded.Person) { openArtist(t) })
        if (t.albumId.isNotBlank() && !kids) add(PanelItem("Go to the album", t.album, icon = Icons.Rounded.Album) { Nav.closePlayer(); Nav.go(Route.Record(Record(t.albumId, t.album, t.artist, thumb = t.thumb))) })
        addAll(extra)
        if (!kids && !t.isLocal) {
            Core.profiles.list.value.filter { it.kids }.forEach { k ->
                val ok = k.okSongs.any { it.id == t.id }
                add(PanelItem(if (ok) "Take off ${k.name}'s list" else "Allow for ${k.name}", if (t.explicit && !ok) "This song is marked explicit" else "", icon = Icons.Rounded.ChildCare) {
                    guardParent { if (ok) Core.profiles.update(k.id) { p -> p.copy(okSongs = p.okSongs.filterNot { it.id == t.id }) } else Core.profiles.allowSong(k.id, t); Overlays.toast(if (ok) "Taken off ${k.name}'s list" else "${k.name} can play this song") }
                })
            }
            add(PanelItem("Not for me", "Leave this song out from now on", icon = Icons.Rounded.ThumbDown) { lib.notForMe(t); Feed.refilter(); if (Playback.now.value.track?.id == t.id) Playback.next(); Overlays.toast("You won't hear that one again") })
            val who = t.artist.split(',', '&').first().trim()
            if (who.isNotBlank()) add(PanelItem("Block $who", "Never play them", icon = Icons.Rounded.Block, danger = true) { lib.block(t.artistId, who); Feed.refilter(); if (Playback.now.value.track?.id == t.id) Playback.next(); Overlays.toast("$who is blocked. Undo it in Settings, Privacy.") })
        }
        if (lib.value.history.any { it.track.id == t.id }) add(PanelItem("Remove from history", icon = Icons.Rounded.Delete) { lib.forget(t.id); Overlays.toast("Removed from history") })
    }, subtitle = listOf(t.artist, t.album, Fmt.duration(t.durationSec)).filter { it.isNotBlank() }.joinToString("  ·  ")))
}

fun pickPlaylist(tracks: List<Track>) {
    val lib = Core.library
    fun panel(): PanelSpec = PanelSpec("Add to a playlist", listOf(PanelItem("New playlist", icon = Icons.AutoMirrored.Rounded.PlaylistAdd) {
        Overlays.ask("New playlist", hint = "Give it a name") { n -> lib.createPlaylist(n, tracks); Overlays.toast("Added to $n") }
    }) + lib.value.playlists.map { p ->
        val has = tracks.size == 1 && p.tracks.any { it.id == tracks[0].id }
        PanelItem(p.name, Fmt.songs(p.tracks.size), selected = has, keepOpen = tracks.size == 1) { if (has) lib.removeFrom(p.id, tracks[0].id) else { lib.addTo(p.id, tracks); if (tracks.size > 1) Overlays.toast("Added to ${p.name}") } }
    }, subtitle = if (tracks.size == 1) tracks[0].title else Fmt.songs(tracks.size), live = { panel() })
    Overlays.show(panel())
}

private fun kidRows(name: String, has: (Profile) -> Boolean, tracks: List<Track> = emptyList(), set: (Profile, Boolean) -> Unit): List<PanelItem> = Core.profiles.list.value.filter { it.kids }.map { k ->
    val ok = has(k); val out = uk.jj.musictv.data.leftOut(k, tracks)
    PanelItem(if (ok) "Take $name off ${k.name}'s list" else "Allow $name for ${k.name}", when { ok -> ""; out > 0 -> "${Fmt.songs(out)} marked explicit will stay hidden"; else -> "Songs marked explicit stay hidden" }, icon = Icons.Rounded.ChildCare) {
        guardParent { set(k, !ok); Overlays.toast(if (ok) "Taken off ${k.name}'s list" else if (out > 0) "${k.name} can play $name, but not ${Fmt.songs(out)} marked explicit" else "${k.name} can play $name") }
    }
}

fun artistOptions(a: Artist) {
    if (Core.kids != null) return
    val lib = Core.library; val follows = lib.follows(a)
    Overlays.show(PanelSpec(a.name, listOf(
        PanelItem("Play their songs", icon = Icons.Rounded.PlayArrow) { fetchAndPlay(a.name) { Core.visible(Core.finder.artist(a.id, a.name).songs) } },
        PanelItem("Watch their videos", icon = Icons.Rounded.Tv) { tuneIn(Station("artist:" + a.id, a.name, "Videos by ${a.name}", abs(a.name.hashCode()) % 360, artists = listOf(a), own = true)) },
        PanelItem(if (follows) "Stop following" else "Follow", if (follows) "" else "New albums and singles show on Home", icon = if (follows) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder) { Overlays.toast(if (lib.toggleFollow(a)) "Following ${a.name}" else "Stopped following ${a.name}") },
    ) + kidRows(a.name, { k -> k.okArtists.any { it.id == a.id } }, set = { k, on -> if (on) Core.profiles.allowArtist(k.id, a) else Core.profiles.update(k.id) { p -> p.copy(okArtists = p.okArtists.filterNot { it.id == a.id }) } }) +
        PanelItem("Block ${a.name}", "Never play them", icon = Icons.Rounded.Block, danger = true) { lib.block(a.id, a.name); if (follows) lib.toggleFollow(a); Feed.refilter(); Overlays.toast("${a.name} is blocked. Undo it in Settings, Privacy.") }))
}

fun albumOptions(a: Record) {
    val lib = Core.library; val has = lib.hasAlbum(a.id)
    fun songs() = Core.visible(Core.finder.album(a).tracks)
    Overlays.show(PanelSpec(a.title, listOf(
        PanelItem("Play", icon = Icons.Rounded.PlayArrow) { fetchAndPlay(a.title) { songs() } },
        PanelItem("Shuffle", icon = Icons.Rounded.Shuffle) { fetchAndPlay(a.title, shuffle = true) { songs() } },
        PanelItem(if (has) "Remove from your albums" else "Save the album", icon = if (has) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder) { Overlays.toast(if (lib.toggleAlbum(a)) "Album saved" else "Removed from your albums") },
    ), subtitle = listOf(a.artist, a.kind, a.year).filter { it.isNotBlank() }.joinToString("  ·  ")))
}

fun playlistOptions(p: Playlist) {
    val lib = Core.library
    Overlays.show(PanelSpec(p.name, buildList {
        add(PanelItem("Play", icon = Icons.Rounded.PlayArrow) { start(p.tracks, p.name) })
        add(PanelItem("Shuffle", icon = Icons.Rounded.Shuffle) { start(p.tracks, p.name, shuffle = true) })
        if (Core.kids == null) {
            add(PanelItem("Rename", icon = Icons.Rounded.Edit) { Overlays.ask("Rename playlist", p.name) { lib.rename(p.id, it) } })
            addAll(kidRows(p.name, { k -> k.okLists.any { it.id == p.id } }, p.tracks, { k, on -> if (on) Core.profiles.allowList(k.id, p) else Core.profiles.update(k.id) { x -> x.copy(okLists = x.okLists.filterNot { it.id == p.id }) } }))
        }
        add(PanelItem("Delete playlist", icon = Icons.Rounded.Delete, danger = true, keepOpen = true) {
            Overlays.show(PanelSpec("Delete ${p.name}?", listOf(PanelItem("Delete", "Only the list goes. Saved songs stay.", danger = true) { lib.deletePlaylist(p.id); if ((Nav.top as? Route.LocalList)?.id == p.id) Nav.back(); Overlays.toast("Playlist deleted") }, PanelItem("Keep it") {}), focusIndex = 1))
        })
    }, subtitle = listOf(Fmt.songs(p.tracks.size), Fmt.total(p.tracks)).filter { it.isNotBlank() }.joinToString("  ·  ")))
}

fun stationOptions(st: Station) {
    Overlays.show(PanelSpec(st.name, listOf(
        PanelItem("Turn on", icon = Icons.Rounded.Tv) { tuneIn(st) },
        PanelItem("Change it", "Its name and artists", icon = Icons.Rounded.Edit) { Nav.go(Route.MakeStation(st.id)) },
        PanelItem("Delete channel", icon = Icons.Rounded.Delete, danger = true) { Core.library.deleteStation(st.id); Overlays.toast("${st.name} deleted") },
    ), subtitle = st.blurb))
}

// ------------------------------------------------------------------ profiles
val ProfileColours = listOf(
    listOf(Color(0xFFFF4F8B), Color(0xFFFFB84D)), listOf(Color(0xFF2EE6C5), Color(0xFF8B7CFF)), listOf(Color(0xFF3FD5FF), Color(0xFF5B8CFF)),
    listOf(Color(0xFFB4F05A), Color(0xFF0E9F6E)), listOf(Color(0xFFFF6FA8), Color(0xFFB57BFF)), listOf(Color(0xFFFF8A3D), Color(0xFFFF4F7B)),
    listOf(Color(0xFF9DA9FF), Color(0xFF24E5FF)), listOf(Color(0xFFE6E9F2), Color(0xFF8A94AD)),
)
val ProfileIcons = listOf(Icons.Rounded.Face, Icons.Rounded.Star, Icons.Rounded.Pets, Icons.Rounded.Rocket, Icons.Rounded.SportsSoccer,
    Icons.Rounded.MusicNote, Icons.Rounded.SportsEsports, Icons.Rounded.LocalFlorist, Icons.Rounded.Favorite, Icons.Rounded.ChildCare)

@Composable
fun ProfileAvatar(p: Profile, size: Dp, ring: Boolean = false) {
    val pal = LocalPalette.current
    Box(Modifier.size(size).clip(CircleShape).background(Brush.linearGradient(ProfileColours[p.colour % ProfileColours.size]))
        .then(if (ring) Modifier.border(2.5.dp, pal.text, CircleShape) else Modifier), contentAlignment = Alignment.Center) {
        Icon(ProfileIcons[p.icon % ProfileIcons.size], null, tint = Color(0xFF240616), modifier = Modifier.size(size * 0.56f))
    }
}
