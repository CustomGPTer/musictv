// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.jj.musictv.core.Core
import uk.jj.musictv.engine.Artist
import uk.jj.musictv.engine.Find
import uk.jj.musictv.engine.Hit
import uk.jj.musictv.engine.Names
import uk.jj.musictv.engine.Station
import uk.jj.musictv.engine.Stations
import uk.jj.musictv.ui.theme.LocalPalette
import java.util.UUID

@Composable
fun ChannelsScreen() {
    val pal = LocalPalette.current
    val lib by Core.library.data.collectAsState()
    val kid = Core.kids
    val all = remember(lib.stations, kid) { lib.stations + if (kid == null) Stations.ready() else emptyList() }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Channels", "Pick one and the videos just keep coming")
        LazyVerticalGrid(GridCells.Adaptive(WideWidth), contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 14.dp, bottom = 80.dp), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            items(all, key = { it.id }) { st -> StationCard(st, { tuneIn(st) }, Modifier.fillMaxWidth(), onLong = if (st.own && kid == null) ({ stationOptions(st) }) else null) }
            if (kid == null) item(key = "make") {
                TvSurface({ Nav.go(Route.MakeStation(null)) }, Modifier.width(WideWidth).aspectRatio(16f / 9f), color = pal.cardHi, label = "Make your own channel") {
                    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.Add, null, tint = pal.accent, modifier = Modifier.size(34.dp)); Spacer(Modifier.height(6.dp))
                        Text("Make your own", style = MaterialTheme.typography.titleLarge); Text("From artists and styles you pick", style = MaterialTheme.typography.bodySmall, color = pal.muted)
                    }
                }
            }
        }
    }
}

/** Your own channel: tick artists and styles, give it a name. */
@Composable
fun MakeStationScreen(id: String?) {
    val pal = LocalPalette.current
    val scope = rememberCoroutineScope()
    val lib = Core.library
    val old = remember { id?.let { x -> lib.value.stations.firstOrNull { it.id == x } } }
    var name by remember { mutableStateOf(old?.name ?: "") }
    val chosen = remember { mutableStateListOf<Artist>().apply { old?.artists?.let { addAll(it) } } }
    val styles = remember { mutableStateListOf<String>().apply { old?.songs?.toSet()?.let { mine -> addAll(Stations.all.filter { s -> s.songs.isNotEmpty() && mine.containsAll(s.songs) }.map { it.id }) } } }
    val found = remember { mutableStateListOf<Artist>() }
    var looking by remember { mutableStateOf(false) }
    // Followed artists first, then the ones played most.
    val known = remember {
        val heard = lib.value.history.filter { it.track.artistId.isNotBlank() }.groupBy { it.track.artistId }.entries.sortedByDescending { e -> e.value.sumOf { it.plays } }.map { (i, l) -> Artist(i, l[0].track.artist.split(',').first().trim()) }
        (chosen + lib.value.artists + heard).distinctBy { it.id }.distinctBy { Names.key(it.name) }.take(40)
    }
    val shown = (found + known).distinctBy { it.id }

    fun find() = Overlays.ask("Find an artist") { q ->
        looking = true
        scope.launch {
            val l = withContext(Dispatchers.IO) { runCatching { Core.finder.search(q, Find.ARTISTS).items.mapNotNull { (it as? Hit.Person)?.a } }.getOrDefault(emptyList()) }.take(8)
            looking = false
            if (l.isEmpty()) Overlays.toast("Nobody found called $q") else { found.removeAll { f -> l.any { it.id == f.id } }; found.addAll(0, l) }
        }
    }
    fun save() {
        if (chosen.isEmpty() && styles.isEmpty()) { Overlays.toast("Pick at least one artist or style first"); return }
        fun keep(n: String) {
            val picked = Stations.all.filter { it.id in styles }
            val st = Station(old?.id ?: ("own-" + UUID.randomUUID().toString().take(8)), n.take(28), (chosen.map { it.name } + picked.map { it.name }).take(3).joinToString(", "),
                old?.hue ?: ((n.hashCode() and 0xffff) % 360), picked.flatMap { it.songs }.distinct(), chosen.toList(), own = true)
            lib.saveStation(st); Nav.back(); Overlays.toast("$n is on your channels")
        }
        if (name.isNotBlank()) keep(name) else Overlays.ask("Name your channel", hint = "For example: Friday night") { name = it; keep(it) }
    }
    Column(Modifier.fillMaxSize().background(pal.bg)) {
        ScreenHeader(name.ifBlank { "Your own channel" }, if (chosen.isEmpty() && styles.isEmpty()) "Tick the artists and styles you want on it" else (chosen.map { it.name } + Stations.all.filter { it.id in styles }.map { it.name }).joinToString(", ")) {
            TvButton("Find an artist", { find() }, icon = Icons.Rounded.Search, busy = looking, compact = true)
            TvButton("Name", { Overlays.ask("Name your channel", name) { name = it } }, icon = Icons.Rounded.Edit, compact = true)
            TvButton("Save", { save() }, icon = Icons.Rounded.Check, primary = true, compact = true)
        }
        Spacer(Modifier.height(14.dp))
        RowTitle("Styles")
        LazyRow(contentPadding = PaddingValues(horizontal = 48.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(Stations.all.filter { it.songs.isNotEmpty() }, key = { it.id }) { s -> Chip((if (s.id in styles) "✓  " else "") + s.name, s.id in styles, { if (!styles.remove(s.id)) styles.add(s.id) }) }
        }
        Spacer(Modifier.height(14.dp))
        RowTitle("Artists")
        if (shown.isEmpty()) Text("Choose Find an artist to add the first one.", style = MaterialTheme.typography.bodyLarge, color = pal.muted, modifier = Modifier.padding(start = 48.dp))
        LazyVerticalGrid(GridCells.Adaptive(112.dp), contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 8.dp, bottom = 80.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            items(shown, key = { it.id }) { a ->
                val on = chosen.any { it.id == a.id }
                Box { ArtistBubble(a, { if (on) chosen.removeAll { it.id == a.id } else if (chosen.size >= 20) Overlays.toast("That's the most artists a channel can hold") else chosen.add(a) }, size = 88.dp, selected = on, onLong = null) }
            }
        }
    }
}
