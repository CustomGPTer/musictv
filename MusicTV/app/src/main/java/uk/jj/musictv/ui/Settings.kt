// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.jj.musictv.BuildConfig
import uk.jj.musictv.TorusLinks
import uk.jj.musictv.core.Backup
import uk.jj.musictv.core.Core
import uk.jj.musictv.core.HomeRow
import uk.jj.musictv.core.LinkServer
import uk.jj.musictv.core.RepairStatus
import uk.jj.musictv.core.Screen
import uk.jj.musictv.core.SelfUpdate
import uk.jj.musictv.core.SongCheck
import uk.jj.musictv.data.Accent
import uk.jj.musictv.data.AppTheme
import uk.jj.musictv.data.Arrows
import uk.jj.musictv.data.EqPreset
import uk.jj.musictv.data.IdleView
import uk.jj.musictv.data.Look
import uk.jj.musictv.data.LyricSize
import uk.jj.musictv.data.Motion
import uk.jj.musictv.data.OnLeave
import uk.jj.musictv.data.Pin
import uk.jj.musictv.data.Settings
import uk.jj.musictv.data.SkipMode
import uk.jj.musictv.data.TextSize
import uk.jj.musictv.data.ThemeMode
import uk.jj.musictv.data.Visual
import uk.jj.musictv.engine.SoundChain
import uk.jj.musictv.ui.theme.LocalPalette
import uk.jj.musictv.ui.theme.accentOverride
import uk.jj.musictv.ui.theme.isDark
import uk.jj.musictv.ui.theme.spec
import java.util.Locale

private enum class Cat(val label: String, val icon: ImageVector) {
    LOOK("Appearance", Icons.Rounded.Palette), PLAY("Playing", Icons.Rounded.PlayCircle), SCREEN("Playing screen", Icons.Rounded.ViewCarousel), SOUND("Sound", Icons.Rounded.GraphicEq), VIDEO("Video", Icons.Rounded.Tv),
    PROFILES("Profiles and Kids", Icons.Rounded.ChildCare), PHONE("Phone and party", Icons.Rounded.PhoneAndroid), PRIVACY("Privacy", Icons.Rounded.PrivacyTip), BACKUP("Backup", Icons.Rounded.Backup), REPAIR("Self-repair", Icons.Rounded.Build), ABOUT("About", Icons.Rounded.Info),
}

@Composable
fun SettingsScreen() {
    val pal = LocalPalette.current
    var cat by rememberSaveable { mutableStateOf(if (Core.update.value != null) Cat.ABOUT else Cat.LOOK) }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(248.dp).fillMaxHeight().padding(start = 30.dp, top = 28.dp)) {
            Text("Settings", style = MaterialTheme.typography.displaySmall, modifier = Modifier.padding(start = 12.dp, bottom = 12.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp), contentPadding = PaddingValues(bottom = 40.dp)) {
                items(Cat.entries.toList()) { c ->
                    TvSurface({ cat = c }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), scale = 1.03f, border = false, glow = false, onFocus = { if (it) cat = c }, label = c.label, color = if (cat == c) pal.cardHi else Color.Transparent, focusColor = pal.accent) { f ->
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(c.icon, null, tint = if (f) pal.onAccent else if (cat == c) pal.accent else pal.muted, modifier = Modifier.size(19.dp)); Spacer(Modifier.width(12.dp))
                            Text(c.label, style = MaterialTheme.typography.titleMedium, color = if (f) pal.onAccent else pal.text, maxLines = 1)
                        }
                    }
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxHeight().padding(top = 28.dp, end = 40.dp)) {
            AnimatedContent(cat, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(100)) }, label = "cat") { c ->
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(start = 14.dp, bottom = 120.dp, end = 8.dp)) {
                    item { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { when (c) {
                        Cat.LOOK -> LookPane(); Cat.PLAY -> PlayPane(); Cat.SCREEN -> ScreenPane(); Cat.SOUND -> SoundPane(); Cat.VIDEO -> VideoPane(); Cat.PROFILES -> ProfilesPane(); Cat.PHONE -> PhonePane()
                        Cat.PRIVACY -> PrivacyPane(); Cat.BACKUP -> BackupPane(); Cat.REPAIR -> RepairPane(); Cat.ABOUT -> AboutPane()
                    } } }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ rows
@Composable
fun SettingRow(title: String, value: String = "", help: String = "", toggle: Boolean? = null, icon: ImageVector? = null, onKey: ((Key) -> Boolean)? = null, onClick: () -> Unit) {
    val pal = LocalPalette.current
    TvSurface(onClick, Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), scale = 1.015f, border = false, glow = false, color = pal.card, focusColor = pal.cardTop, onKey = onKey,
        label = listOf(title, value, help).filter { it.isNotBlank() }.joinToString(". "), role = if (toggle != null) Role.Switch else Role.Button, toggled = toggle) { f ->
        Row(Modifier.padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) { Icon(icon, null, tint = pal.accent, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(14.dp)) }
            Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.titleMedium, color = pal.text); if (help.isNotBlank()) Text(help, style = MaterialTheme.typography.bodySmall, color = pal.muted, maxLines = 4) }
            Spacer(Modifier.width(12.dp))
            if (toggle != null) Switch(toggle) else if (value.isNotBlank()) Text(value, style = MaterialTheme.typography.labelLarge, color = if (f) pal.accent else pal.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(168.dp), textAlign = TextAlign.End)
        }
        if (f) Box(Modifier.align(Alignment.CenterStart).width(3.dp).height(24.dp).clip(RoundedCornerShape(2.dp)).background(pal.accent))
    }
}

@Composable
private fun Switch(on: Boolean) {
    val pal = LocalPalette.current; val x by animateDpAsState(if (on) 18.dp else 0.dp, tween(180), label = "sw")
    Box(Modifier.width(40.dp).height(22.dp).clip(RoundedCornerShape(11.dp)).background(if (on) pal.accent else pal.outline)) { Box(Modifier.padding(3.dp).offset(x = x).size(16.dp).clip(CircleShape).background(if (on) pal.onAccent else Color.White)) }
}

@Composable
private fun Section(text: String) = Text(text, style = MaterialTheme.typography.titleSmall, color = LocalPalette.current.accent, modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 3.dp))

private fun set(f: (Settings) -> Settings) = Core.settings.update(f)
@Composable private fun settings(): Settings { val s by Core.settings.flow.collectAsState(); return s }

// ------------------------------------------------------------------ panes
@Composable
private fun LookPane() {
    val s = settings(); val pal = LocalPalette.current; val dark = isDark(s)
    Section("Light or dark")
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { ThemeMode.entries.forEach { m -> Chip(m.label, s.themeMode == m, { set { it.copy(themeMode = m) } }) } }
    Section("Dark themes"); ThemeStrip(AppTheme.entries.filter { it.dark }, s.darkTheme, s.accent) { t -> set { it.copy(darkTheme = t, themeMode = if (it.themeMode == ThemeMode.FOLLOW_TV) it.themeMode else ThemeMode.DARK) } }
    Section("Light themes"); ThemeStrip(AppTheme.entries.filter { !it.dark }, s.lightTheme, s.accent) { t -> set { it.copy(lightTheme = t, themeMode = if (it.themeMode == ThemeMode.FOLLOW_TV) it.themeMode else ThemeMode.LIGHT) } }
    Section("Main colour")
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp)) {
        items(Accent.entries.toList()) { a -> val col = accentOverride(a, dark) ?: spec(if (dark) s.darkTheme else s.lightTheme).accent
            Column(Modifier.width(66.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                TvSurface({ set { it.copy(accent = a) } }, Modifier.size(42.dp), shape = CircleShape, scale = 1.15f, color = col, label = a.label) { if (s.accent == a) Icon(Icons.Rounded.Check, null, tint = Color(0xFF240616), modifier = Modifier.align(Alignment.Center).size(22.dp)) }
                Spacer(Modifier.height(4.dp)); Text(a.label, style = MaterialTheme.typography.bodySmall, color = pal.muted, maxLines = 1)
            } }
    }
    Section("Comfortable viewing")
    SettingRow("Text size", s.textSize.label, "For reading from further away") { choosePanel("Text size", TextSize.entries, { Core.settings.value.textSize }, { it.label }) { v -> set { it.copy(textSize = v) } } }
    SettingRow("Stronger focus border", help = "A thick, high-contrast outline round whatever is chosen", toggle = s.strongFocus) { set { it.copy(strongFocus = !it.strongFocus) } }
    SettingRow("Bigger cards", help = "Fewer in a row, each larger", toggle = s.bigCards) { set { it.copy(bigCards = !it.bigCards) } }
    SettingRow("Keep the chosen card still", help = "No growing or shine when a card is chosen", toggle = s.stillCards) { set { it.copy(stillCards = !it.stillCards) } }
    Section("Motion and opening")
    SettingRow("Animations", s.motion.label, s.motion.help) { choosePanel("Animations", Motion.entries, { Core.settings.value.motion }, { it.label }, { it.help }) { v -> set { it.copy(motion = v) } } }
    SettingRow("Opening animation", help = "The two seconds when Music TV starts", toggle = s.openingAnimation) { set { it.copy(openingAnimation = !it.openingAnimation) } }
    SettingRow("Opening sound", toggle = s.openingSound) { set { it.copy(openingSound = !it.openingSound) } }
}

@Composable
private fun ThemeStrip(list: List<AppTheme>, current: AppTheme, accent: Accent, onPick: (AppTheme) -> Unit) {
    val pal = LocalPalette.current
    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 8.dp, horizontal = 6.dp)) {
        items(list) { t -> val sp = spec(t); val a = accentOverride(accent, t.dark) ?: sp.accent
            Column(Modifier.width(128.dp)) {
                TvSurface({ onPick(t) }, Modifier.fillMaxWidth().height(76.dp), scale = 1.08f, label = "${t.label}. ${t.blurb}") {
                    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(sp.bg2, sp.bg)))) {
                        Row(Modifier.align(Alignment.BottomStart).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(26.dp).clip(RoundedCornerShape(6.dp)).background(sp.surfaceTop).border(1.5.dp, a, RoundedCornerShape(6.dp)))
                            listOf(20, 14, 9, 5).forEachIndexed { i, h -> Box(Modifier.width(4.dp).height(h.dp).clip(CircleShape).background(if (i < 2) a else sp.accent2)) }
                        }
                        Column(Modifier.padding(10.dp)) { Box(Modifier.width(52.dp).height(6.dp).clip(CircleShape).background(sp.text)); Spacer(Modifier.height(4.dp)); Box(Modifier.width(34.dp).height(5.dp).clip(CircleShape).background(sp.textDim)) }
                        if (t == current) Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(20.dp).clip(CircleShape).background(a), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Check, null, tint = if (t.dark) Color.Black else Color.White, modifier = Modifier.size(14.dp)) }
                    }
                }
                Spacer(Modifier.height(6.dp)); Text(t.label, style = MaterialTheme.typography.titleSmall, fontWeight = if (t == current) FontWeight.Bold else FontWeight.SemiBold); Text(t.blurb, style = MaterialTheme.typography.bodySmall, color = pal.muted, maxLines = 2)
            } }
    }
}

@Composable
private fun PlayPane() {
    val s = settings()
    Section("One song to the next")
    SettingRow("Crossfade", if (s.crossfade == 0) "Off" else "${s.crossfade} seconds", "Songs overlap as one ends and the next begins. Never inside an album, or between videos.") { crossfadePanel() }
    SettingRow("Endless", help = "When a list ends, songs that go with it carry on", toggle = s.endless) { set { it.copy(endless = !it.endless) } }
    SettingRow("Skip the parts that aren't music", s.skip.label, s.skip.help) { choosePanel("Skip the parts that aren't music", SkipMode.entries, { Core.settings.value.skip }, { it.label }, { it.help }, "Talking, long intros and adverts inside videos, marked by the SponsorBlock community") { v -> set { it.copy(skip = v) } } }
    Section("When you're not watching")
    SettingRow("Leaving Music TV", s.onLeave.label, s.onLeave.help) { choosePanel("Leaving Music TV", OnLeave.entries, { Core.settings.value.onLeave }, { it.label }, { it.help }) { v -> set { it.copy(onLeave = v) } } }
    SettingRow("Still listening?", if (s.stillHours == 0) "Never ask" else "After ${s.stillHours} hours", "Asks when nobody has touched the remote or a phone. With no answer the music fades out.") { choosePanel("Still listening?", listOf(2, 4, 8, 12, 0), { Core.settings.value.stillHours }, { if (it == 0) "Never ask" else "After $it hours" }) { v -> set { it.copy(stillHours = v) } } }
    Section("Remote")
    SettingRow("Left and right", s.arrows.label, s.arrows.help) { choosePanel("Left and right", Arrows.entries, { Core.settings.value.arrows }, { it.label }, { it.help }) { v -> set { it.copy(arrows = v) } } }
}

@Composable
private fun ScreenPane() {
    val s = settings()
    SettingRow("Songs open on", s.songLook.label, "Channels always open on video") { choosePanel("Songs open on", Look.entries, { Core.settings.value.songLook }, { it.label }) { v -> set { it.copy(songLook = v) } } }
    SettingRow("Colours from the cover", help = "The playing screen takes its colours from each song's cover", toggle = s.coverColours) { set { it.copy(coverColours = !it.coverColours) } }
    SettingRow("Visualiser", s.visual.label, s.visual.help) { choosePanel("Visualiser", Visual.entries, { Core.settings.value.visual }, { it.label }, { it.help }, "They follow the real sound and never flash") { v -> set { it.copy(visual = v) } } }
    SettingRow("Lyrics size", s.lyricSize.label) { choosePanel("Lyrics size", LyricSize.entries, { Core.settings.value.lyricSize }, { it.label }) { v -> set { it.copy(lyricSize = v) } } }
    SettingRow("Names on videos", help = "The song and artist slide in at the start and end of each video", toggle = s.captions) { set { it.copy(captions = !it.captions) } }
    Section("Looking after the screen")
    SettingRow("When nobody presses anything", s.idleView.label, s.idleView.help) { choosePanel("When nobody presses anything", IdleView.entries, { Core.settings.value.idleView }, { it.label }, { it.help }, "Videos, the visualiser and moving lyrics are never dimmed") { v -> set { it.copy(idleView = v) } } }
    if (s.idleView != IdleView.STAY) SettingRow("After", "${s.idleMinutes} minutes") { choosePanel("Rest the screen after", listOf(1, 2, 3, 5, 10, 20, 30), { Core.settings.value.idleMinutes }, { if (it == 1) "1 minute" else "$it minutes" }) { v -> set { it.copy(idleMinutes = v) } } }
}

@Composable
private fun SoundPane() {
    val s = settings(); val pal = LocalPalette.current
    SettingRow("Night mode", help = "Brings quiet parts up and loud parts down, so nobody wakes", toggle = s.night) { set { it.copy(night = !it.night) } }
    SettingRow("Even volume", help = "Every song at about the same loudness, without squashing it", toggle = s.evenVolume) { set { it.copy(evenVolume = !it.evenVolume) } }
    Section("Equaliser")
    SettingRow("Preset", EqPreset.entries.firstOrNull { it.bands == s.eq }?.label ?: "Your own") { eqPanel() }
    SoundChain.BAND_NAMES.forEachIndexed { i, n ->
        val v = s.eq.getOrElse(i) { 0f }
        fun to(d: Float) = set { x -> x.copy(eq = List(SoundChain.BAND_NAMES.size) { k -> val o = x.eq.getOrElse(k) { 0f }; if (k == i) (o + d).coerceIn(-9f, 9f) else o }) }
        TvSurface({ set { x -> x.copy(eq = List(SoundChain.BAND_NAMES.size) { k -> if (k == i) 0f else x.eq.getOrElse(k) { 0f } }) } }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), scale = 1.01f, border = false, glow = false, color = pal.card, focusColor = pal.cardTop,
            label = "$n, ${v.toInt()} decibels. Left and right to change, OK to reset", onKey = { k -> when (k) { Key.DirectionLeft -> if (v <= -9f) false else { to(-1f); true }; Key.DirectionRight -> { to(1f); true }; else -> false } }) { f ->
            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(n, style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(120.dp))
                androidx.compose.foundation.Canvas(Modifier.weight(1f).height(16.dp)) { val y = size.height / 2; val h = 4.dp.toPx(); val r = androidx.compose.ui.geometry.CornerRadius(h / 2); drawRoundRect(pal.outline, androidx.compose.ui.geometry.Offset(0f, y - h / 2), androidx.compose.ui.geometry.Size(size.width, h), r)
                    val x = size.width * (v + 9) / 18; val m = size.width / 2; drawRect(pal.accent, androidx.compose.ui.geometry.Offset(minOf(x, m), y - h / 2), androidx.compose.ui.geometry.Size(kotlin.math.abs(x - m), h)); drawCircle(if (f) pal.accent else pal.text, 7.dp.toPx(), androidx.compose.ui.geometry.Offset(x, y)) }
                Text("${if (v > 0) "+" else ""}${v.toInt()} dB", style = MaterialTheme.typography.labelLarge, color = pal.muted, textAlign = TextAlign.End, modifier = Modifier.width(62.dp))
            }
        }
    }
    Section("Soundbars and receivers")
    SettingRow("Sound timing", "${if (s.audioDelayMs > 0) "+" else ""}${s.audioDelayMs} ms", "If lips move before you hear the words, add time") { choosePanel("Sound timing", (-300..500 step 20).toList(), { Core.settings.value.audioDelayMs }, { "${if (it > 0) "+" else ""}$it ms" }, { if (it == 0) "No change" else if (it > 0) "The picture waits for the sound" else "The sound waits for the picture" }) { v -> set { it.copy(audioDelayMs = v) } } }
    InfoNote("Music TV always fetches the best sound the music site has. That's very good, but it isn't lossless; your own FLAC files on a USB drive are.")
}

@Composable
private fun VideoPane() {
    val s = settings(); val ctx = LocalContext.current; val dec = remember { Screen.decoders() }
    fun q(h: Int) = if (h >= 2160) "4K" else "${h}p"
    InfoNote("This TV shows up to ${q(Screen.maxHeight(ctx))}. Music TV picks the sharpest video the TV's chip plays smoothly, and drops down by itself if it struggles.")
    SettingRow("Best video quality", q(s.videoQuality)) { choosePanel("Best video quality", listOf(480, 720, 1080, 1440, 2160), { Core.settings.value.videoQuality }, ::q) { v -> set { it.copy(videoQuality = v) } } }
    SettingRow("Video format", when (s.codec) { "av1" -> "AV1 first"; "h264" -> "H.264 first"; else -> "Automatic" }, "Leave on Automatic unless videos stutter or show wrong colours") { choosePanel("Video format", listOfNotNull("auto", "h264", "av1".takeIf { dec.av1 }), { Core.settings.value.codec }, { when (it) { "av1" -> "AV1 first"; "h264" -> "H.264 first, the most compatible"; else -> "Automatic" } }) { v -> set { it.copy(codec = v) } } }
    SettingRow("Use less data", help = "Smaller sound files and videos up to 480p, for a slow or limited connection", toggle = s.saveData) { set { it.copy(saveData = !it.saveData) } }
}

@Composable
private fun ProfilesPane() {
    val s = settings(); val profiles by Core.profiles.list.collectAsState()
    SettingRow("Profiles", "${profiles.size} of 5", "Each person gets their own songs, playlists, history and mixes") { guardParent { Nav.go(Route.Profiles) } }
    SettingRow("Ask who's listening", help = "When Music TV opens and there's more than one profile", toggle = s.askWho) { set { it.copy(askWho = !it.askWho) } }
    Section("Grown-up PIN")
    if (s.parentPinHash.isBlank()) SettingRow("Set a grown-up PIN", help = "Needed to leave a Kids profile, open Settings from one, or change what a child can play") { newPin("New grown-up PIN") { pin, code -> set { it.copy(parentPinHash = pin, parentCodeHash = code) } } }
    else { SettingRow("Change the PIN") { guardParent { newPin("New grown-up PIN") { pin, code -> set { it.copy(parentPinHash = pin, parentCodeHash = code) } } } }
        SettingRow("New recovery code", help = if (s.parentCodeHash.isBlank()) "This PIN has no code yet. With one, you can get back in if the PIN is forgotten" else "For when the PIN is forgotten. The old code stops working") { guardParent { if (Core.settings.value.parentPinHash.isNotBlank()) { val c = Pin.code(); set { it.copy(parentCodeHash = Pin.codeHash(c)) }; showCode(c) } } }
        SettingRow("Remove the PIN") { guardParent { set { it.copy(parentPinHash = "", parentCodeHash = "") }; Overlays.toast("PIN removed") } } }
}

@Composable
private fun PhonePane() {
    val s = settings(); val ctx = LocalContext.current
    SettingRow("Phone page", help = "Lets phones on your Wi-Fi be a remote and join a party. Off means the TV answers nobody.", toggle = s.linkEnabled) { val on = !s.linkEnabled; set { it.copy(linkEnabled = on) }; if (on) LinkServer.start(ctx) else { uk.jj.musictv.core.Party.stop(); LinkServer.stop() } }
    SettingRow("This TV's name", LinkServer.tvName()) { Overlays.ask("Name this TV", LinkServer.tvName()) { n -> set { it.copy(tvName = n.take(30)) } } }
    SettingRow("Linked phones") { linkedPhones() }
    Section("Party")
    SettingRow("Songs waiting per guest", if (s.guestLimit == 0) "No limit" else "${s.guestLimit}") { choosePanel("Songs waiting per guest", listOf(1, 2, 3, 5, 10, 0), { Core.settings.value.guestLimit }, { if (it == 0) "No limit" else Fmt.songs(it) }) { v -> set { it.copy(guestLimit = v) } } }
    SettingRow("Code on the playing screen", help = "Shows the guests' code in a corner during a party", toggle = s.partyQr) { set { it.copy(partyQr = !it.partyQr) } }
}

@Composable
private fun PrivacyPane() {
    val s = settings(); val lib by Core.library.data.collectAsState(); val ctx = LocalContext.current
    InfoNote("No account, no adverts and no tracking. Songs come straight from the music site, lyrics from LRCLIB (which gets the song's name and artist) and skipped parts from SponsorBlock. Everything Music TV learns about your taste stays on this TV.")
    SettingRow("Pause history for everyone", help = "Nothing played is remembered. Mixes stop learning.", toggle = s.historyPaused) { set { it.copy(historyPaused = !it.historyPaused) } }
    SettingRow("Keep history for", when (s.historyKeepDays) { 0 -> "Always"; 30 -> "A month"; 90 -> "3 months"; 365 -> "A year"; else -> "2 years" }) { choosePanel("Keep history for", listOf(30, 90, 365, 730, 0), { Core.settings.value.historyKeepDays }, { when (it) { 0 -> "Always"; 30 -> "A month"; 90 -> "3 months"; 365 -> "A year"; else -> "2 years" } }) { v -> set { it.copy(historyKeepDays = v) }; Core.library.prune(v) } }
    SettingRow("Remember searches", toggle = s.searchHistory) { set { it.copy(searchHistory = !it.searchHistory) }; if (s.searchHistory) Core.library.update { it.copy(searches = emptyList()) } }
    SettingRow("Row on the TV's home screen", help = "Shows what you've been playing on the TV's own home screen, where the TV allows it", toggle = s.tvHomeRow) { set { it.copy(tvHomeRow = !it.tvHomeRow) }; Core.scope.launch { HomeRow.publish(ctx.applicationContext) } }
    SettingRow("Blocked artists", "${lib.blocked.size}") {
        fun spec(): PanelSpec = PanelSpec("Blocked artists", Core.library.value.blocked.map { b -> PanelItem(b.name, "OK to unblock", keepOpen = true) { Core.library.unblock(b.name) } }.ifEmpty { listOf(PanelItem("Nobody is blocked", "Close") {}) }, live = { spec() })
        Overlays.show(spec())
    }
    if (lib.notForMe.isNotEmpty()) SettingRow("Songs marked Not for me", "${lib.notForMe.size}", "Forget them all, so they can play again") { Core.library.update { it.copy(notForMe = emptySet()) }; Overlays.toast("Forgotten") }
    Section("Country")
    val codes = listOf("GB", "IE", "US", "CA", "AU", "NZ", "FR", "DE", "ES", "IT", "PT", "NL", "BE", "PL", "SE", "NO", "DK", "FI", "IN", "PK", "ZA", "NG", "JM", "BR", "MX", "JP", "KR")
    fun country(c: String) = Locale("", c).getDisplayCountry(Locale.UK)
    SettingRow("Charts and suggestions for", country(s.region)) { choosePanel("Charts and suggestions for", codes, { Core.settings.value.region }, ::country) { v -> Core.setRegion(v); Feed.reset() } }
}

@Composable
private fun BackupPane() {
    val s = settings(); val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    InfoNote("A backup is a file you keep: every profile's songs, playlists, artists and channels, and your settings. History and PINs are left out. To save one on your phone, use Phone and party, then More on the phone page.")
    SettingRow("Back up now", help = "Saved on this TV, in Documents, Music TV where the TV has one") { scope.launch { val r = withContext(Dispatchers.IO) { runCatching { Backup.save(ctx) } }; Overlays.toast(r.fold({ "Saved in $it" }, { "Couldn't save. Is the TV's storage full?" })) } }
    SettingRow("Restore a backup", help = "Adds what's in it to what's here. Nothing is removed.") {
        scope.launch {
            val l = withContext(Dispatchers.IO) { runCatching { Backup.saved(ctx) }.getOrDefault(emptyList()) }
            Overlays.show(PanelSpec("Restore a backup", l.take(12).map { (n, read) -> PanelItem(n.removePrefix("Music TV backup ").removeSuffix(".json"), keepOpen = true) {
                scope.launch {
                    val b = withContext(Dispatchers.IO) { runCatching { Backup.read(read()) } }
                    b.onFailure { Overlays.close(); Overlays.toast(it.message ?: "That backup can't be read") }.onSuccess { f ->
                        // Not tied to this screen: putting the settings back can redraw it.
                        fun go(all: Boolean) { Core.scope.launch { val kid = Core.kids != null; val m = Backup.restore(f, all); withContext(Dispatchers.Main) { afterRestore(kid); Overlays.toast(m) } } }
                        Overlays.show(PanelSpec("Restore this backup?", listOfNotNull(PanelItem("Songs and playlists", "This TV's settings stay as they are") { go(false) }, PanelItem("Settings too", "Theme, sound, text size and the rest. PINs stay as they are") { go(true) }.takeIf { f.settings != null }, PanelItem("Cancel") {}), subtitle = Backup.summary(f))) }
                } } }.ifEmpty { listOf(PanelItem("No backups on this TV yet", "Close") {}) }))
        }
    }
    SettingRow("Back up every week", toggle = s.weeklyBackup) { set { it.copy(weeklyBackup = !it.weeklyBackup) } }
    if (s.weeklyBackup) SettingRow("Keep the last", "${s.backupKeep} weekly", "Backups you make yourself are never deleted") { choosePanel("Keep the last", listOf(2, 4, 8, 12), { Core.settings.value.backupKeep }, { "$it backups" }) { v -> set { it.copy(backupKeep = v) } } }
}

@Composable
private fun RepairPane() {
    val s = settings(); val st by Core.status.collectAsState(); val pal = LocalPalette.current; val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }; var checking by remember { mutableStateOf("") }
    val good = st.state == RepairStatus.State.OK || st.state == RepairStatus.State.UNKNOWN
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(pal.card).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(CircleShape).background((if (good) pal.ok else pal.warn).copy(alpha = 0.2f)), contentAlignment = Alignment.Center) { Icon(if (good) Icons.Rounded.Check else Icons.Rounded.Build, null, tint = if (good) pal.ok else pal.warn, modifier = Modifier.size(24.dp)) }
        Spacer(Modifier.width(16.dp))
        Column { Text(st.message, style = MaterialTheme.typography.titleLarge); Text(listOf(if (st.lastCheck > 0) "Checked ${Fmt.ago(st.lastCheck)}" else "", if (st.mended > 0) "${Fmt.songs(st.mended)} mended while playing" else "").filter { it.isNotBlank() }.joinToString("  ·  "), style = MaterialTheme.typography.bodyMedium, color = pal.muted); if (st.notice.isNotBlank()) Text(st.notice, style = MaterialTheme.typography.bodyMedium, color = pal.accent) }
    }
    SettingRow(if (busy) "Checking and mending…" else "Check now", help = "Reads the fix file, updates the backup engine and tests both for real. Takes up to a minute.", icon = Icons.Rounded.Refresh) { if (!busy) { busy = true; scope.launch { val r = Core.repair(force = true); busy = false; Overlays.toast(r.message) } } }
    SettingRow("Repair by itself", help = "Every day, and straight away when a song won't play: a fresh link, then the other engine, then a repair, then another copy of the song", toggle = s.autoRepair) { set { it.copy(autoRepair = !it.autoRepair) } }
    fun line(ok: Boolean?, e: String) = when (ok) { null -> "Not tested yet"; true -> "Working"; false -> e.ifBlank { "Not working" } }
    Section("Engines")
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(pal.card).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Main engine: ${line(st.mainOk, st.mainError)}", style = MaterialTheme.typography.bodyLarge); Text("Backup engine: ${line(st.backupOk, st.backupError)}" + if (st.ytdlpVersion.isNotBlank()) " (version ${st.ytdlpVersion})" else "", style = MaterialTheme.typography.bodyLarge)
        if (st.updateError.isNotBlank()) Text("Last backup engine update: ${st.updateError}", style = MaterialTheme.typography.bodyMedium, color = pal.warn)
        Text("One signed fix file mends Vidora, Vidora TV and Music TV together.", style = MaterialTheme.typography.bodyMedium, color = pal.muted)
    }
    Section("Your songs")
    SettingRow(checking.ifBlank { "Look for songs that have been taken down" }, help = "Done by itself every week. Finds another copy for each one that has gone.") {
        if (checking.isBlank()) { checking = "Looking…"; val id = Core.profiles.current.id; Core.scope.launch { val n = runCatching { SongCheck.run(id) { i, all -> checking = "Checked $i of $all" } }.getOrDefault(0); checking = ""; withContext(Dispatchers.Main) { Overlays.toast(if (n == 0) "Every song is still there" else "${Fmt.songs(n)} gone. See Library, Taken down.") } } }
    }
}

@Composable
private fun AboutPane() {
    val s = settings(); val ctx = LocalContext.current; val pal = LocalPalette.current; val scope = rememberCoroutineScope()
    val up by Core.update.collectAsState(); val st by SelfUpdate.state.collectAsState()
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)) { MiniMark(46.dp); Spacer(Modifier.width(14.dp)); Column { Text("Music TV", style = MaterialTheme.typography.displaySmall); Text("by Torus  ·  version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyLarge, color = pal.muted) } }
    if (up != null) SettingRow(UpdateFlow.label(st, up!!), help = "Your profiles, songs and settings stay", icon = Icons.Rounded.SystemUpdate) { UpdateFlow.start(ctx) }
    else SettingRow("Look for an update", help = "Music TV looks by itself every time it opens", icon = Icons.Rounded.SystemUpdate) { scope.launch { Overlays.toast("Looking…"); val e = SelfUpdate.check(ctx.applicationContext, fetch = Core.settings.value.autoUpdate); Core.setUpdate(e?.version); Overlays.toast(if (e != null) "Version ${e.version} is ready" else SelfUpdate.state.value.message ?: "Music TV is up to date") } }
    SettingRow("Update by itself", help = if (android.os.Build.VERSION.SDK_INT >= 31) "Fetches new versions and installs them while you're not using Music TV" else "Fetches new versions, ready for you to press Install. This TV's Android always asks.", toggle = s.autoUpdate) { set { it.copy(autoUpdate = !it.autoUpdate) } }
    SettingRow("Music TV's page", "torusapps.com/musictv") { Overlays.showQr("Music TV", TorusLinks.PAGE, "Scan with your phone for help, news and every version.") }
    SettingRow("Privacy", "torusapps.com/privacy") { Overlays.showQr("Privacy", TorusLinks.PRIVACY, "Scan to read how Music TV treats your information.") }
    SettingRow("Source code", "GPL-3.0") { Overlays.showQr("Source code", "https://github.com/CustomGPTer/musictv", "Music TV is free software. Anyone may read, change and share it under the GNU General Public Licence, version 3.") }
    SettingRow("Thanks to") { Overlays.show(PanelSpec("Thanks to", listOf("NewPipe Extractor" to "The main engine. GPL-3.0", "yt-dlp and youtubedl-android" to "The backup engine. Unlicense and GPL-3.0", "AndroidX Media3" to "The player. Apache-2.0", "LRCLIB" to "Lyrics, shared by volunteers", "SponsorBlock" to "Parts to skip, marked by volunteers. CC BY-NC-SA 4.0", "OkHttp and Coil" to "Fetching and pictures. Apache-2.0", "ZXing" to "QR codes. Apache-2.0", "Conscrypt" to "Secure connections on older TVs. Apache-2.0", "Unbounded" to "The display typeface. SIL Open Font Licence 1.1").map { (a, b) -> PanelItem(a, b, keepOpen = true) {} })) }
    InfoNote("Music TV plays music videos and songs that are free to watch on YouTube. It isn't made or approved by YouTube or Google. Use it for your own listening at home; playing music in public may need a licence.")
    Text(TorusLinks.DEVELOPER, style = MaterialTheme.typography.bodyMedium, color = pal.muted, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
}
