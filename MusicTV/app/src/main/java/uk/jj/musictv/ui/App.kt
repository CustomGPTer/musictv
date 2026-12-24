// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uk.jj.musictv.core.Core
import uk.jj.musictv.core.Idle
import uk.jj.musictv.core.Screen
import uk.jj.musictv.data.Pin
import uk.jj.musictv.player.Playback
import uk.jj.musictv.ui.theme.LocalLightMotion
import uk.jj.musictv.ui.theme.LocalPalette
import uk.jj.musictv.ui.theme.MusicTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key

private enum class Phase { OPENING, WHO, MAIN }

@Composable
fun MusicRoot(activity: Activity) {
    val s by Core.settings.flow.collectAsState()
    val ctx = LocalContext.current
    val light = remember(s.motion) { Screen.lightMotion(ctx, s.motion) }
    val profiles by Core.profiles.list.collectAsState()
    val active by Core.profiles.active.collectAsState()
    // A PIN-locked profile is never just left open: on a fresh start it asks first.
    fun afterOpening() = if ((s.askWho && profiles.size > 1) || Core.profiles.current.locked) Phase.WHO else Phase.MAIN
    var phase by rememberSaveable { mutableStateOf(if (s.openingAnimation) Phase.OPENING else afterOpening()) }
    // Never over music: Music TV's own may still be playing from before it was closed, or another app's.
    LaunchedEffect(Unit) { if (phase == Phase.OPENING && s.openingSound && !Playback.active.value && ctx.getSystemService(android.media.AudioManager::class.java)?.isMusicActive != true) Sting.play(ctx) }
    // Unlocked once someone is in; anything that arrived before (a launcher row, a phone) runs then.
    LaunchedEffect(phase) { if (phase == Phase.MAIN) Core.unlock() }
    // Locked again when the app went to the background with a PIN profile in use.
    val unlocked by Core.session.collectAsState()
    LaunchedEffect(unlocked) { if (!unlocked && phase == Phase.MAIN) phase = Phase.WHO }
    val kid = profiles.firstOrNull { it.id == active }?.kids == true
    LaunchedEffect(Unit) {
        uk.jj.musictv.core.SelfUpdate.justUpdatedFrom(ctx)?.let { kotlinx.coroutines.delay(3000); Overlays.toast("Music TV is updated to ${uk.jj.musictv.BuildConfig.VERSION_NAME}") }
    }
    MusicTheme(s, light) {
        val pal = LocalPalette.current
        Box(Modifier.fillMaxSize().background(pal.bg)) {
            // Behind the dim view nothing is drawn at all, so a resting TV is left alone.
            AnimatedContent(phase, Modifier.drawWithContent { if (!Idle.covered) drawContent() }, transitionSpec = { fadeIn(tween(if (light) 150 else 500)) togetherWith fadeOut(tween(if (light) 120 else 350)) }, label = "phase") { ph ->
                when (ph) {
                    Phase.OPENING -> OpeningScreen(light) { phase = afterOpening() }
                    Phase.WHO -> WhoIsListening(fresh = true) { phase = Phase.MAIN }
                    Phase.MAIN -> key(active, kid) { Shell(activity, onSwitchProfile = { phase = Phase.WHO }) }
                }
            }
            OverlayHost()
            UpdatePopupHost(phase == Phase.MAIN)
            DimHost()
        }
    }
}

private data class RailItem(val tab: Tab, val icon: ImageVector)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Shell(activity: Activity, onSwitchProfile: () -> Unit) {
    val pal = LocalPalette.current
    val light = LocalLightMotion.current
    val s by Core.settings.flow.collectAsState()
    val profile = Core.profiles.current
    val kids = profile.kids
    val items = buildList {
        add(RailItem(Tab.SEARCH, Icons.Rounded.Search))
        add(RailItem(Tab.HOME, Icons.Rounded.Home))
        add(RailItem(Tab.CHANNELS, Icons.Rounded.Tv))
        add(RailItem(Tab.LIBRARY, Icons.Rounded.LibraryMusic))
        if (!kids) add(RailItem(Tab.PHONE, Icons.Rounded.PhoneAndroid))
        add(RailItem(Tab.SETTINGS, if (kids) Icons.Rounded.Lock else Icons.Rounded.Settings))
    }
    val now by Playback.now.collectAsState()
    val reqs = remember { Tab.entries.associateWith { FocusRequester() } }
    val profileReq = remember { FocusRequester() }
    var railFocused by remember { mutableStateOf(false) }
    // The menu only takes focus when you press left past the edge of a screen (or press Back),
    // so it always opens on the place you're in rather than whichever item happens to be nearest.
    var railActive by remember { mutableStateOf(false) }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun openRail() { railActive = true; scope.launch { androidx.compose.runtime.withFrameNanos { }; androidx.compose.runtime.withFrameNanos { }; runCatching { reqs[Nav.tab]?.requestFocus() } } }
    val railW by animateDpAsState(if (railFocused) 228.dp else 68.dp, tween(if (light) 100 else 260), label = "rail")
    val top = Nav.stack.lastOrNull { it !is Route.Player }
    val player = Nav.stack.any { it is Route.Player }

    // When the player, a panel or the keyboard closes, focus goes back to the card you were on.
    val spots = remember { HashMap<Any, FocusSpot>() }
    // Each screen's scrolling is kept while another is on top of it, and forgotten once it's closed.
    val holder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val opened = remember { HashSet<Route>() }
    LaunchedEffect(Nav.stack.toList()) { val open = Nav.stack.toSet(); (opened - open).forEach { spots.remove(it); holder.removeState("route-${it.hashCode()}") }; opened.clear(); opened.addAll(open) }
    fun spot(place: Any) = spots.getOrPut(place) { FocusSpot() }
    /** Right, Back or OK on the place you're already in: out of the menu, back to the card or button you left. */
    fun closeRail(): Boolean = spot(Nav.tab).back()
    /** When a second Back closes the app. Any other button in between calls it off. */
    var exitUntil by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    val overlayOpen = Overlays.any
    var contentFocused by remember { mutableStateOf(false) }
    // Something is always selected: when a panel or the playing screen closes, a screen opens, or a row that had the
    // remote is replaced, it goes back to the card you were on, or the first thing on the screen.
    var entering by remember { mutableStateOf(false) }      // a place was just picked in the menu: go straight into it
    LaunchedEffect(player, overlayOpen, contentFocused, railFocused, entering, Nav.tab, top) {
        if (player || overlayOpen || (contentFocused && !entering) || ((railFocused || railActive) && !entering)) return@LaunchedEffect
        delay(70)
        for (i in 1..200) { if (spot(top ?: Nav.tab).back(wait = i < 9)) { entering = false; break }; delay(if (i < 20) 50 else 200) }
    }
    LaunchedEffect(Nav.railFocusTick) { if (Nav.railFocusTick > 0) openRail() }
    LaunchedEffect(railFocused) { if (!railFocused) railActive = false }

    // Back never closes the app by surprise: it opens the menu, then closes the menu and says that one
    // more press will close Music TV. Only that press, within three seconds, does.
    BackHandler(enabled = !Overlays.any) {
        val now = android.os.SystemClock.elapsedRealtime()
        when {
            Nav.back() -> exitUntil = 0L
            now < exitUntil -> activity.finish()
            !railFocused -> openRail()
            else -> { closeRail(); exitUntil = now + 3_000L; Overlays.toast("Press Back again to close Music TV") }
        }
    }

    Box(Modifier.fillMaxSize().onPreviewKeyEvent { e -> if (e.type == KeyEventType.KeyDown && e.key != Key.Back) exitUntil = 0L; false }) {
        // Screens opened on top cover the whole TV; the side menu sits beside the main places.
        // While the player is open nothing behind it can take the remote's focus.
        // and isn't drawn either: the player is opaque, and redrawing the screens under it (banner
        // animations, artwork) took graphics time the video needed on slower TV chips.
        val blockBehind = Modifier.focusProperties { onEnter = { if (Nav.stack.any { it is Route.Player }) cancelFocusChange() } }
            .graphicsLayer { alpha = if (player) 0f else 1f }
        if (top == null) {
            Row(Modifier.fillMaxSize().padding(bottom = if (now.track != null) StripHeight else 0.dp).then(blockBehind)
                .onPreviewKeyEvent { e ->
                    if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionLeft && !railFocused && !Overlays.any && Nav.stack.none { it is Route.Player }) {
                        if (!focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Left)) openRail()
                        true
                    } else false
                }.focusGroup()) {
                Spacer(Modifier.width(68.dp))
                Box(Modifier.weight(1f).fillMaxHeight().onFocusChanged { contentFocused = it.hasFocus }) {
                    AnimatedContent(Nav.tab, transitionSpec = {
                        (fadeIn(tween(if (light) 120 else 320)) + slideInHorizontally(tween(if (light) 120 else 320)) { it / 18 }) togetherWith fadeOut(tween(160))
                    }, label = "tab") { t ->
                        WithFocusSpot(spot(t)) { holder.SaveableStateProvider("tab-$t") { TabScreen(t) } }
                    }
                }
            }
            if (now.track != null) NowStrip(Modifier.align(Alignment.BottomCenter).then(blockBehind))
            // Side menu, drawn above the content so it can widen over it.
            AnimatedVisibility(railFocused, enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) {
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(pal.scrim.copy(alpha = 0.85f), pal.scrim.copy(alpha = 0.55f), Color.Transparent), endX = 1400f)))
            }
            Column(
                Modifier.fillMaxHeight().width(railW).then(blockBehind)
                    .background(if (railFocused) Brush.horizontalGradient(listOf(pal.bg, pal.bg)) else androidx.compose.ui.graphics.SolidColor(pal.bg))
                    .onFocusChanged { railFocused = it.hasFocus }
                    .onPreviewKeyEvent { e ->
                        if (e.key == Key.DirectionRight && railFocused && !Overlays.any) { if (e.type == KeyEventType.KeyDown) closeRail(); true } else false
                    }
                    // Coming into the menu always lands on the place you're in.
                    .focusGroup()
                    .padding(top = 22.dp, bottom = 18.dp, start = 12.dp, end = 10.dp),
            ) {
                // Profile at the top
                TvSurface({
                    Overlays.show(PanelSpec("Who's listening?", Core.profiles.list.value.map { p ->
                        PanelItem(p.name, if (p.kids) "Kids profile" else if (p.locked) "PIN protected" else "", selected = p.id == profile.id) {
                            switchTo(p.id)
                        }
                    } + PanelItem("Manage profiles", "Add, rename, lock or remove", onSelect = { guardParent { Nav.go(Route.Profiles) } })))
                }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(50), scale = 1.04f, border = false, glow = false, requester = profileReq, focusColor = pal.cardTop, canFocus = railActive || railFocused) { f ->
                    Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        ProfileAvatar(profile, 36.dp, ring = f)
                        if (railFocused) {
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(profile.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                Text("Switch profile", style = MaterialTheme.typography.bodySmall, color = pal.muted, maxLines = 1)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                now.track?.let { t ->
                    // The song that's on, always one press away.
                    TvSurface({ Nav.openPlayer() }, Modifier.fillMaxWidth().padding(bottom = 6.dp), shape = RoundedCornerShape(12.dp), scale = 1.04f, border = false, glow = false, focusColor = pal.cardTop, canFocus = railActive || railFocused, label = "Playing now: ${t.title}, ${t.artist}") {
                        Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Img(t.art(120), Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)), fallback = t.still)
                            if (railFocused) { Spacer(Modifier.width(12.dp)); Column { Text(t.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis); Text("Playing now", style = MaterialTheme.typography.bodySmall, color = pal.accent, maxLines = 1) } }
                        }
                    }
                }
                Spacer(Modifier.height(if (now.track == null) 12.dp else 4.dp))
                items.forEach { it -> RailButton(it, Nav.tab == it.tab, railFocused, reqs.getValue(it.tab), railActive || railFocused) {
                    if (it.tab == Nav.tab) closeRail()
                    else if (it.tab == Tab.SETTINGS && kids) guardParent { entering = true; Nav.tab(Tab.SETTINGS) } else { entering = true; Nav.tab(it.tab) }
                } }
                Spacer(Modifier.weight(1f))
                // Small mark at the bottom
                Row(Modifier.padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    MiniMark(18.dp)
                    if (railFocused) { Spacer(Modifier.width(10.dp)); Text("Music TV", style = MaterialTheme.typography.labelLarge, color = pal.muted) }
                }
            }
        } else {
            Box(Modifier.fillMaxSize().then(blockBehind).onFocusChanged { contentFocused = it.hasFocus }.focusGroup()) { AnimatedContent(top, transitionSpec = { (fadeIn(tween(if (light) 120 else 300)) + scaleIn(tween(if (light) 120 else 300), initialScale = 0.98f)) togetherWith fadeOut(tween(150)) }, label = "route") { r ->
                WithFocusSpot(spot(r)) { holder.SaveableStateProvider("route-${r.hashCode()}") { RouteScreen(r) } }
            } }
        }
        if (player) PlayingScreen()
    }
}

@Composable
private fun RailButton(item: RailItem, selected: Boolean, expanded: Boolean, req: FocusRequester, canFocus: Boolean, onClick: () -> Unit) {
    val pal = LocalPalette.current
    TvSurface(onClick, Modifier.fillMaxWidth().padding(vertical = 3.dp), shape = RoundedCornerShape(14.dp), scale = 1.03f, border = false, glow = false,
        requester = req, focusColor = pal.accent, canFocus = canFocus) { f ->
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(contentAlignment = Alignment.Center) {
                Icon(item.icon, item.tab.label, tint = if (f) pal.onAccent else if (selected) pal.accent else pal.muted, modifier = Modifier.size(22.dp))
            }
            if (expanded) {
                Spacer(Modifier.width(16.dp))
                Text(item.tab.label, style = MaterialTheme.typography.titleMedium, fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (f) pal.onAccent else if (selected) pal.text else pal.muted, maxLines = 1)
            }
        }
        if (selected && !f) Box(Modifier.align(Alignment.CenterStart).padding(start = 1.dp).width(3.dp).height(20.dp).clip(RoundedCornerShape(2.dp)).background(pal.accent))
    }
}

private val StripHeight = 58.dp

/** The bar across the bottom while music plays: full width, sitting on the edge of the screen. */
@Composable
private fun NowStrip(modifier: Modifier) {
    val pal = LocalPalette.current; val now by Playback.now.collectAsState(); val on by Playback.active.collectAsState()
    val t = now.track ?: return; val pos by rememberPosition(500, on = Nav.stack.none { it is Route.Player }); val len = Playback.length()
    Box(modifier.fillMaxWidth().height(StripHeight).background(pal.card)) {
        Row(Modifier.fillMaxSize().padding(start = 82.dp, end = 48.dp, top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Img(t.art(120), Modifier.size(42.dp).clip(RoundedCornerShape(8.dp)), fallback = t.still); Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(t.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(now.error ?: now.note ?: t.artist, style = MaterialTheme.typography.bodySmall, color = if (now.error != null) pal.warn else pal.muted, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            if (now.sleepAt > 0 || now.sleepEnd) Text("Sleep timer on", style = MaterialTheme.typography.bodySmall, color = pal.muted, modifier = Modifier.padding(end = 18.dp))
            if (on) MiniBars(20.dp, 18.dp) else Text("Paused", style = MaterialTheme.typography.bodySmall, color = pal.muted)
        }
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(3.dp)) { drawRect(pal.outline); if (len > 0) drawRect(pal.accent, size = androidx.compose.ui.geometry.Size(size.width * (pos.toFloat() / len).coerceIn(0f, 1f), size.height)) }
    }
}

@Composable
fun TabScreen(t: Tab) {
    when (t) {
        Tab.SEARCH -> SearchScreen()
        Tab.HOME -> HomeScreen()
        Tab.CHANNELS -> ChannelsScreen()
        Tab.LIBRARY -> LibraryScreen()
        Tab.PHONE -> PhoneScreen()
        Tab.SETTINGS -> SettingsScreen()
    }
}

@Composable
fun RouteScreen(r: Route) {
    when (r) {
        is Route.Person -> ArtistScreen(r.a)
        is Route.Record -> AlbumScreen(r.a)
        is Route.LocalList -> LocalListScreen(r.id)
        is Route.RemoteList -> RemoteListScreen(r.p)
        Route.Saved -> SavedScreen()
        Route.History -> HistoryScreen()
        Route.Gone -> GoneScreen()
        Route.Files -> FilesScreen()
        is Route.Folder -> FolderScreen(r.title, r.tracks)
        is Route.MakeStation -> MakeStationScreen(r.id)
        Route.Profiles -> ProfilesScreen()
        Route.Player -> {}
    }
}

/** Everything one listener leaves behind when the TV changes hands: playback, screens, cached rows. */
fun leaveProfile() {
    Overlays.clear(); Playback.keep(now = true); Playback.stop(); uk.jj.musictv.core.Party.stop(); Nav.stack.clear(); Nav.tab = Tab.HOME; Feed.reset()
    Core.scope.launch { kotlinx.coroutines.delay(500); runCatching { uk.jj.musictv.core.HomeRow.publish(Core.app) } }
}

/** After a backup is put back: fresh rows, and a clean start when the profile in use has turned out to be a child's. */
fun afterRestore(wasKid: Boolean) { if (!wasKid && Core.kids != null) { leaveProfile(); Core.switchProfile(Core.profiles.current.id) } else Feed.reset() }

/** Runs [then] straight away, or after the grown-up PIN when one is set. */
fun guardParent(then: () -> Unit) {
    val h = Core.settings.value.parentPinHash
    if (h.isBlank()) { then(); return }
    val forgot = Forgot(Core.settings.value.parentCodeHash) { Core.settings.update { it.copy(parentPinHash = "", parentCodeHash = "") }; Overlays.toast("Grown-up PIN removed. Set a new one in Settings"); then() }
    Overlays.askPin("Grown-up PIN", "Enter the parental PIN to continue", forgot) { pin -> (Pin.hash(pin) == h).also { if (it) then() } }
}

/** Forgetting a profile's own PIN: the code takes the lock off, and [then] carries on. */
fun forgotPin(p: uk.jj.musictv.data.Profile, then: () -> Unit) = Forgot(p.pinCodeHash) { Core.profiles.update(p.id) { it.copy(pinHash = "", pinCodeHash = "") }; Overlays.toast("${p.name}'s PIN removed. Set a new one in Profiles"); then() }

/**
 * A new PIN, typed twice so a slip can't lock anybody out, then a code to write down in case it's forgotten.
 * [save] gets the PIN's hash and the code's hash; neither the PIN nor the code itself is kept.
 */
fun newPin(title: String, save: (String, String) -> Unit) {
    Overlays.askPin(title, "Choose four numbers") { a ->
        Overlays.askPin("Type it again", "To make sure it's the one you meant") { b ->
            if (a == b) { val code = Pin.code(); save(Pin.hash(a), Pin.codeHash(code)); showCode(code) }
            else { newPin(title, save); Overlays.toast("Those weren't the same. Start again") }
            true
        }
        true
    }
}

/** The one time a recovery code is shown. */
fun showCode(code: String) = Overlays.show(PanelSpec(code.take(4) + " " + code.drop(4), listOf(PanelItem("I've written it down") { Overlays.toast("Keep it somewhere safe") }),
    subtitle = "Write these numbers down and keep them away from the children. If the PIN is ever forgotten, choose Forgot on the PIN screen and type them. They're only shown now."))

/** Switches profile, asking for that profile's PIN first when it has one. */
fun switchTo(id: String, fresh: Boolean = false, after: () -> Unit = {}) {
    val p = Core.profiles.list.value.firstOrNull { it.id == id } ?: return
    val current = Core.profiles.current
    fun go() { leaveProfile(); Core.switchProfile(id); after() }
    when {
        // The same profile again: no PIN while in use, but a fresh start of a locked profile asks.
        p.id == current.id -> if (fresh && p.locked) askProfilePin(p) { after() } else after()
        // Leaving a Kids profile always needs the grown-up PIN.
        current.kids && Core.settings.value.parentPinHash.isNotBlank() -> guardParent { if (p.locked) askProfilePin(p) { go() } else go() }
        p.locked -> askProfilePin(p) { go() }
        else -> go()
    }
}

private fun askProfilePin(p: uk.jj.musictv.data.Profile, then: () -> Unit) {
    Overlays.askPin("${p.name}'s PIN", "", forgotPin(p, then)) { pin -> (Pin.hash(pin) == p.pinHash).also { if (it) then() } }
}

