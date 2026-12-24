// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.LockReset
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import uk.jj.musictv.core.Core
import uk.jj.musictv.data.Pin
import uk.jj.musictv.data.Profile
import uk.jj.musictv.ui.theme.LocalPalette
import kotlinx.coroutines.delay

/** "Who's listening?": big avatars that float in one after another. */
@Composable
fun WhoIsListening(fresh: Boolean = false, onDone: () -> Unit) {
    val pal = LocalPalette.current
    val profiles by Core.profiles.list.collectAsState()
    val active by Core.profiles.active.collectAsState()
    val reqs = remember(profiles.size) { profiles.map { FocusRequester() } }
    LaunchedEffect(Unit) { delay(250); runCatching { reqs[profiles.indexOfFirst { it.id == active }.coerceAtLeast(0)].requestFocus() } }
    Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(pal.bg2, pal.bg), radius = 1400f)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Who's listening?", style = MaterialTheme.typography.displayMedium)
            Spacer(Modifier.height(40.dp))
            // Up to five profiles, all in one row.
            Column(verticalArrangement = Arrangement.spacedBy(26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                profiles.chunked(5).forEachIndexed { r, row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(if (profiles.size > 4) 16.dp else 34.dp)) {
                        row.forEachIndexed { c, p ->
                            val i = r * 5 + c
                            val rise = remember { Animatable(0f) }
                            LaunchedEffect(Unit) { delay(80L * i); rise.animateTo(1f, tween(450)) }
                            Column(Modifier.width(150.dp).graphicsLayer { alpha = rise.value; translationY = (1 - rise.value) * 40f }, horizontalAlignment = Alignment.CenterHorizontally) {
                                val big = if (profiles.size > 4) 96.dp else 112.dp
                                TvSurface({ switchTo(p.id, fresh = fresh) { onDone() } }, Modifier.size(big), shape = CircleShape, scale = 1.14f, requester = reqs.getOrNull(i)) {
                                    ProfileAvatar(p, big)
                                }
                                Spacer(Modifier.height(12.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(p.name, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                    if (p.locked) { Spacer(Modifier.width(6.dp)); Icon(Icons.Rounded.Lock, "PIN", tint = pal.muted, modifier = Modifier.size(16.dp)) }
                                }
                                if (p.kids) Text("Kids", style = MaterialTheme.typography.labelMedium, color = pal.accent)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(44.dp))
            // From a fresh start, managing profiles still needs the grown-up PIN, or the last profile's own PIN.
            TvButton("Manage profiles", {
                val cur = Core.profiles.current
                fun go() { Nav.go(Route.Profiles); onDone() }
                if (Core.settings.value.parentPinHash.isNotBlank() || !fresh || !cur.locked) guardParent { go() }
                else Overlays.askPin("${cur.name}'s PIN", "Or set a grown-up PIN in Settings", forgotPin(cur) { go() }) { pin -> (Pin.hash(pin) == cur.pinHash).also { if (it) go() } }
            }, icon = Icons.Rounded.Edit, compact = true)
        }
    }
}

@Composable
fun ProfilesScreen() {
    val pal = LocalPalette.current
    val profiles by Core.profiles.list.collectAsState()
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(150); runCatching { first.requestFocus() } }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Profiles", "Each person gets their own songs, playlists, history and mixes")
        // Scrolls sideways so every profile and Add stay reachable; the focused one is brought into view.
        Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(start = 48.dp, top = 30.dp, end = 48.dp), horizontalArrangement = Arrangement.spacedBy(30.dp)) {
            profiles.forEachIndexed { i, p ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(130.dp)) {
                    TvSurface({ editProfile(p) }, Modifier.size(104.dp), shape = CircleShape, scale = 1.12f, requester = if (i == 0) first else null) {
                        ProfileAvatar(p, 104.dp)
                        Box(Modifier.align(Alignment.Center).alpha(0.0f)) {}
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(p.name, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(listOfNotNull("Kids".takeIf { p.kids }, "PIN".takeIf { p.locked }).joinToString(" · ").ifBlank { " " }, style = MaterialTheme.typography.bodySmall, color = pal.muted)
                }
            }
            if (profiles.size < 5) Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(130.dp)) {
                TvSurface({ addProfile() }, Modifier.size(104.dp), shape = CircleShape, scale = 1.12f, color = pal.cardHi) {
                    Icon(Icons.Rounded.Add, "Add", tint = pal.accent, modifier = Modifier.align(Alignment.Center).size(44.dp))
                }
                Spacer(Modifier.height(12.dp))
                Text("Add profile", style = MaterialTheme.typography.titleLarge)
            }
        }
        Spacer(Modifier.height(40.dp))
        InfoNote("A Kids profile only plays what a grown-up has allowed. From your own profile, hold OK on a song, an artist or a playlist and choose Allow. Songs marked explicit are never let in by an artist or playlist you allow, only one by one. Set a grown-up PIN in Settings, Profiles and Kids, so children can't leave their profile.",
            Modifier.padding(horizontal = 48.dp).width(640.dp))
    }
}

/** The new profile is only made once the grown-up or child question is answered; Back at any step makes nothing. */
private fun addProfile() {
    Overlays.ask("New profile", hint = "Their name") { name ->
        val n = Core.profiles.list.value.size
        val draft = Profile(name = name.take(20), colour = n % ProfileColours.size, icon = n % ProfileIcons.size)
        Overlays.show(PanelSpec("Is ${draft.name} a child?", listOf(
            PanelItem("No, a grown-up", "Plays everything, like you") { Core.profiles.add(draft); Overlays.toast("${draft.name} added") },
            PanelItem("Yes, make a Kids profile", "Only plays what you allow. No search beyond that, no channels, no party", icon = Icons.Rounded.ChildCare) {
                Core.profiles.add(draft.copy(kids = true))
                Overlays.toast(if (Core.settings.value.parentPinHash.isBlank()) "Kids profile added. Set a grown-up PIN in Settings" else "Kids profile added")
            },
        ), subtitle = "Back cancels: nothing is added until you choose"))
    }
}

/** Asks for this profile's own PIN (or the grown-up PIN when one is set) before its lock is changed or it is deleted. */
private fun verifyLock(p: Profile, then: () -> Unit) {
    if (!p.locked) { then(); return }
    val parent = Core.settings.value.parentPinHash
    Overlays.askPin("${p.name}'s PIN", if (parent.isNotBlank()) "Or the grown-up PIN" else "Enter the current PIN", forgotPin(p, then)) { pin ->
        val h = Pin.hash(pin)
        (h == p.pinHash || (parent.isNotBlank() && h == parent)).also { if (it) then() }
    }
}

fun editProfile(p: Profile) {
    val ps = Core.profiles
    Overlays.show(PanelSpec(p.name, buildList {
        add(PanelItem("Rename", icon = Icons.Rounded.Edit) { Overlays.ask("Rename", p.name) { n -> ps.update(p.id) { it.copy(name = n.take(20)) } } })
        add(PanelItem("Colour", icon = Icons.Rounded.Palette, keepOpen = true) {
            Overlays.show(PanelSpec("Colour", ProfileColours.indices.map { i -> PanelItem("Colour ${i + 1}", selected = p.colour == i) { ps.update(p.id) { it.copy(colour = i) } } }))
        })
        add(PanelItem("Picture", icon = Icons.Rounded.Face, keepOpen = true) {
            val names = listOf("Face", "Star", "Pet", "Rocket", "Football", "Music", "Games", "Flower", "Heart", "Baby")
            Overlays.show(PanelSpec("Picture", ProfileIcons.indices.map { i -> PanelItem(names[i], icon = ProfileIcons[i], selected = p.icon == i) { ps.update(p.id) { it.copy(icon = i) } } }))
        })
        add(PanelItem(if (p.kids) "Kids profile: on" else "Kids profile: off", "Only plays what you allow", icon = Icons.Rounded.ChildCare) { guardParent {
            val on = !p.kids; val inUse = ps.current.id == p.id
            // The one in use is turning into a child's: everything that was on belongs to the grown-up who had it.
            if (on && inUse) leaveProfile()
            ps.update(p.id) { it.copy(kids = on) }
            if (on && inUse) { Core.switchProfile(p.id); Overlays.toast("${p.name} is a Kids profile now") }
        } })
        if (p.kids) add(PanelItem("What ${p.name} can play", "${p.okArtists.size} artists, ${p.okSongs.size} songs, ${p.okLists.size} playlists", icon = Icons.Rounded.LibraryMusic, keepOpen = true) { guardParent { Overlays.show(allowedPanel(p.id)) } })
        if (p.locked) add(PanelItem("Remove PIN", "Needs the current PIN", icon = Icons.Rounded.LockOpen) { verifyLock(p) { ps.update(p.id) { it.copy(pinHash = "", pinCodeHash = "") }; Overlays.toast("PIN removed") } })
        else add(PanelItem("Lock with a PIN", "Asked when switching to ${p.name}", icon = Icons.Rounded.Lock) {
            newPin("PIN for ${p.name}") { pin, code -> ps.update(p.id) { it.copy(pinHash = pin, pinCodeHash = code) } }
        })
        if (p.locked) add(PanelItem("New recovery code", "In case the PIN is forgotten. The old code stops working", icon = Icons.Rounded.LockReset) { verifyLock(p) { if (ps.list.value.any { it.id == p.id && it.locked }) { val c = Pin.code(); ps.update(p.id) { it.copy(pinCodeHash = Pin.codeHash(c)) }; showCode(c) } } })
        if (Core.profiles.list.value.size > 1) add(PanelItem("Delete profile", "Removes their songs, playlists and history", icon = Icons.Rounded.Delete, danger = true) {
            Overlays.show(PanelSpec("Delete ${p.name}?", listOf(PanelItem("Delete", "This can't be undone", danger = true) {
                verifyLock(p) {
                    val wasCurrent = Core.profiles.current.id == p.id
                    // Same clean hand-over as switching: nothing of theirs stays on screen or in the rows.
                    if (wasCurrent) leaveProfile()
                    ps.delete(p.id) { Core.forgetLibrary(it) }
                    if (wasCurrent) Core.switchProfile(Core.profiles.active.value)
                    Overlays.toast("${p.name} deleted")
                }
            }, PanelItem("Keep") {})))
        })
    }))
}

/** Everything a Kids profile can play; OK takes one off the list. */
private fun allowedPanel(id: String): PanelSpec {
    val ps = Core.profiles; val p = ps.list.value.first { it.id == id }
    val rows = p.okArtists.map { a -> PanelItem(a.name, "Artist. OK to take off", keepOpen = true) { ps.update(id) { x -> x.copy(okArtists = x.okArtists.filterNot { it.id == a.id }) } } } +
        p.okLists.map { l -> PanelItem(l.name, "Playlist, ${Fmt.songs(l.tracks.size)}. OK to take off", keepOpen = true) { ps.update(id) { x -> x.copy(okLists = x.okLists.filterNot { it.id == l.id }) } } } +
        p.okSongs.map { t -> PanelItem(t.title, "${t.artist}. OK to take off", keepOpen = true) { ps.update(id) { x -> x.copy(okSongs = x.okSongs.filterNot { it.id == t.id }) } } }
    return PanelSpec("What ${p.name} can play", rows.ifEmpty { listOf(PanelItem("Nothing yet", "Close") {}) }, subtitle = "Add more by holding OK on songs, artists and playlists in your own profile", live = { allowedPanel(id) })
}
