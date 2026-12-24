// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import uk.jj.musictv.core.Core
import uk.jj.musictv.core.LinkDevices
import uk.jj.musictv.core.LinkServer
import uk.jj.musictv.core.Party
import uk.jj.musictv.player.Playback
import uk.jj.musictv.ui.theme.LocalPalette

/** Which half of the screen is showing. */
object PhonePage { var party by mutableStateOf(false) }

/** Two codes: one makes your own phone a remote, the other lets party guests add songs. */
@Composable
fun PhoneScreen() {
    val ctx = LocalContext.current; val pal = LocalPalette.current
    val s by Core.settings.flow.collectAsState()
    val on by Party.on.collectAsState()
    LaunchedEffect(s.linkEnabled) { LinkDevices.load(); if (s.linkEnabled) LinkServer.start(ctx) }
    val kid = Core.kids != null
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(if (PhonePage.party && !kid) "Party" else "Your phone", if (PhonePage.party && !kid) "Everyone picks the music from their own phone" else "A remote, a keyboard and a way to find songs, in your phone's browser") {
            if (!kid) { Chip("Your phone", !PhonePage.party, { PhonePage.party = false }); Chip(if (on) "Party  ·  on" else "Party", PhonePage.party, { PhonePage.party = true }) }
        }
        when {
            !s.linkEnabled -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { EmptyState(Icons.Rounded.PhoneAndroid, "The phone page is off", "Turn it on to use a phone as a remote, or to start a party.", action = "Turn on", onAction = { Core.settings.update { it.copy(linkEnabled = true) } }) }
            PhonePage.party && !kid -> PartyHalf(on)
            else -> PhoneHalf()
        }
    }
}

@Composable
private fun CodeBox(url: String?) {
    val pal = LocalPalette.current
    Box(Modifier.size(248.dp).clip(RoundedCornerShape(26.dp)).background(if (url == null) pal.card else androidx.compose.ui.graphics.Color.White), contentAlignment = Alignment.Center) {
        if (url == null) Column(horizontalAlignment = Alignment.CenterHorizontally) { Icon(Icons.Rounded.WifiOff, null, tint = pal.muted, modifier = Modifier.size(40.dp)); Spacer(Modifier.height(8.dp)); Text("Not on a home network", color = pal.muted, style = MaterialTheme.typography.titleMedium) }
        else QrCode(url, Modifier.size(228.dp))
    }
}

@Composable
private fun PhoneHalf() {
    val pal = LocalPalette.current
    val seen by LinkServer.lastSeen.collectAsState(); val devices by LinkDevices.list.collectAsState()
    var url by remember { mutableStateOf(LinkServer.pairUrl()) }; var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { url = LinkServer.pairUrl(); now = System.currentTimeMillis(); delay(3000) } }
    Row(Modifier.padding(start = 48.dp, top = 22.dp, end = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        CodeBox(url); Spacer(Modifier.width(44.dp))
        Column(verticalArrangement = Arrangement.spacedBy(15.dp)) {
            Step(1, "Join the same Wi-Fi", "Your phone and this TV need to be on the same home network.")
            Step(2, "Scan the code", "Point the phone's camera at it and open the link. There's nothing to install.")
            Step(3, "That's it", "Find songs, type, change the volume, and keep a backup of your playlists.")
            Row(verticalAlignment = Alignment.CenterVertically) {
                val live = now - seen < 15_000
                Box(Modifier.size(10.dp).clip(CircleShape).background(if (live) pal.ok else pal.muted)); Spacer(Modifier.width(10.dp))
                Text(if (live) "A phone is connected" else if (seen > 0) "Last phone ${Fmt.ago(seen)}" else "Waiting for a phone…", style = MaterialTheme.typography.titleMedium, color = pal.muted)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvButton("Linked phones (${devices.size})", { linkedPhones() }, icon = Icons.Rounded.PhoneAndroid, compact = true)
                TvButton("Rename this TV", { Overlays.ask("Name this TV", LinkServer.tvName()) { n -> Core.settings.update { it.copy(tvName = n.take(30)) } } }, icon = Icons.Rounded.Edit, compact = true)
            }
        }
    }
}

@Composable
private fun PartyHalf(on: Boolean) {
    val pal = LocalPalette.current; val s by Core.settings.flow.collectAsState()
    val guests by Party.guests.collectAsState(); val locked by Party.locked.collectAsState(); val now by Playback.now.collectAsState()
    if (!on) {
        Box(Modifier.fillMaxSize().padding(bottom = 40.dp), contentAlignment = Alignment.Center) {
            EmptyState(Icons.Rounded.Celebration, "Let everyone add songs", "Guests scan a code, find a song and add it. They vote for what they want next, and the most wanted plays first. They can't skip, stop or change anything else.", action = "Start a party", onAction = { Party.start(); Overlays.toast("Party started") })
        }
        return
    }
    val url = remember(Party.code) { LinkServer.partyUrl() }
    Row(Modifier.padding(start = 48.dp, top = 22.dp, end = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        CodeBox(url); Spacer(Modifier.width(44.dp))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (guests == 0) "Waiting for the first guest" else if (guests == 1) "1 guest has joined" else "$guests guests have joined", style = MaterialTheme.typography.displaySmall)
            Text("Guests join your Wi-Fi, scan the code and start adding. The code works until the party ends, then every guest is signed out.", style = MaterialTheme.typography.bodyLarge, color = pal.muted, modifier = Modifier.width(420.dp))
            val asked = now.upcoming.count { it.guest.isNotBlank() }
            if (asked > 0) Text("${Fmt.songs(asked)} waiting from guests", style = MaterialTheme.typography.titleMedium, color = pal.accent)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvButton(if (now.track == null) "Play something to start" else "Back to the music", { if (now.track == null) Nav.tab(Tab.CHANNELS) else Nav.openPlayer() }, icon = Icons.Rounded.PlayArrow, primary = true, compact = true)
                TvButton(if (locked) "Open the queue" else "Close the queue", { Party.locked.value = !locked; Overlays.toast(if (locked) "Guests can add songs again" else "Guests can vote but not add") }, icon = if (locked) Icons.Rounded.LockOpen else Icons.Rounded.Lock, compact = true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvButton("Songs each: ${if (s.guestLimit == 0) "no limit" else s.guestLimit}", { choosePanel("Songs waiting per guest", listOf(1, 2, 3, 5, 10, 0), { Core.settings.value.guestLimit }, { if (it == 0) "No limit" else Fmt.songs(it) }) { v -> Core.settings.update { it.copy(guestLimit = v) } } }, compact = true)
                TvButton("End the party", { Party.stop(); Overlays.toast("Party over. Every guest is signed out.") }, icon = Icons.Rounded.Stop, compact = true)
            }
            Text(if (s.partyQr) "A small code also sits in a corner of the playing screen." else "The code only shows here.", style = MaterialTheme.typography.bodySmall, color = pal.muted)
        }
    }
}

/** Every linked phone, whose music it controls, and a way to disconnect each. */
fun linkedPhones() {
    LinkDevices.load(); val list = LinkDevices.list.value; val names = Core.profiles.list.value.associate { it.id to it.name }
    Overlays.show(PanelSpec("Linked phones", list.map { d -> PanelItem(d.name, "Controls ${names[d.profileId] ?: "a deleted profile"}. Linked ${Fmt.ago(d.addedAt)}. OK to disconnect.") { LinkDevices.remove(d.id); Overlays.toast("${d.name} disconnected") } } +
        if (list.size > 1) listOf(PanelItem("Disconnect them all", icon = Icons.Rounded.LinkOff, danger = true) { LinkDevices.clear(); Overlays.toast("All phones disconnected") }) else if (list.isEmpty()) listOf(PanelItem("Close") {}) else emptyList(),
        subtitle = if (list.isEmpty()) "No phones linked yet" else ""))
}

@Composable
private fun Step(n: Int, title: String, body: String) {
    val pal = LocalPalette.current
    Row {
        Box(Modifier.size(30.dp).clip(CircleShape).border(1.5.dp, pal.accent, CircleShape), contentAlignment = Alignment.Center) { Text("$n", color = pal.accent, style = MaterialTheme.typography.titleMedium) }
        Spacer(Modifier.width(14.dp))
        Column { Text(title, style = MaterialTheme.typography.titleLarge); Text(body, style = MaterialTheme.typography.bodyMedium, color = pal.muted, modifier = Modifier.width(400.dp)) }
    }
}
