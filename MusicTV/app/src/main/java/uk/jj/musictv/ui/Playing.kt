// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.ui

import android.graphics.Color as AColor
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import uk.jj.musictv.core.Core
import uk.jj.musictv.core.Idle
import uk.jj.musictv.core.LinkServer
import uk.jj.musictv.core.Party
import uk.jj.musictv.data.Arrows
import uk.jj.musictv.data.EqPreset
import uk.jj.musictv.data.Look
import uk.jj.musictv.data.Visual
import uk.jj.musictv.engine.LyricsSource
import uk.jj.musictv.engine.QueueItem
import uk.jj.musictv.engine.Station
import uk.jj.musictv.engine.Track
import uk.jj.musictv.player.Now
import uk.jj.musictv.player.Playback
import uk.jj.musictv.player.Repeat
import uk.jj.musictv.ui.theme.LocalLightMotion
import uk.jj.musictv.ui.theme.LocalPalette
import uk.jj.musictv.ui.theme.sized
import uk.jj.musictv.ui.theme.Marquee
import kotlin.math.cos
import kotlin.math.sin

private val Ink = Color(0xFFFFF7FB)

/** Where the song is, refreshed a few times a second while it's on screen. */
@Composable
fun rememberPosition(everyMs: Long = 200, on: Boolean = true): State<Long> { val live = on && !Idle.covered; return produceState(Playback.position(), live) { while (live) { value = Playback.position(); delay(everyMs) } } }

/** A few pixels of slow movement, so nothing stays in one place long enough to mark the screen. */
@Composable
private fun rememberDrift(): State<Offset> {
    val d = with(LocalDensity.current) { 7.dp.toPx() }
    val live = !Idle.covered
    return produceState(Offset.Zero, live) { while (live) { val t = System.currentTimeMillis() / 1000.0; value = Offset((sin(t / 47) * d).toFloat(), (cos(t / 61) * d * 0.8).toFloat()); delay(500) } }
}

@Composable
fun PlayingScreen() {
    val pal = LocalPalette.current; val light = LocalLightMotion.current
    val s by Core.settings.flow.collectAsState()
    val now by Playback.now.collectAsState()
    val active by Playback.active.collectAsState()
    val t = now.track
    val tones = rememberTones(t, s.coverColours)
    var controls by remember { mutableStateOf(false) }
    var queue by remember { mutableStateOf(false) }
    var timing by remember { mutableStateOf(false) }
    var lastKey by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var seekTo by remember { mutableLongStateOf(-1L) }
    var lookChip by remember { mutableIntStateOf(0) }
    val root = remember { FocusRequester() }; val play = remember { FocusRequester() }
    val overlay = Overlays.any

    fun show() { controls = true; lastKey = System.currentTimeMillis() }
    LaunchedEffect(controls, queue, timing, overlay) {
        delay(70)
        if (overlay || queue) return@LaunchedEffect
        for (i in 1..12) { if (runCatching { (if (controls && !timing) play else root).requestFocus() }.getOrDefault(false)) break; delay(50) }
    }
    LaunchedEffect(controls, lastKey, overlay, queue, active) { if (controls && !overlay && !queue && active) { delay(7000); controls = false } }
    LaunchedEffect(lookChip) { if (lookChip > 0) { delay(1600); lookChip = 0 } }
    // A first-time line that says what the remote does here.
    LaunchedEffect(Unit) { if (!s.tipsShown) { Core.settings.update { it.copy(tipsShown = true) }; delay(1500); Playback.say(if (s.arrows == Arrows.SONG) "Left and right change the song. Up changes the view. Down shows the buttons." else "Left and right move through the song. Up changes the view. Down shows the buttons.", 9000) } }

    fun back() { when { timing -> timing = false; queue -> queue = false; controls -> controls = false; else -> Nav.closePlayer() } }
    BackHandler(enabled = !overlay) { back() }
    var backDown by remember { mutableStateOf(false) }
    fun options() { t?.let { songOptions(it, playingExtras(now) { timing = true; controls = false }) } }

    var okLong by remember { mutableStateOf(false) }; var okDown by remember { mutableStateOf(false) }; var arrowDown by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent { e ->
        lastKey = System.currentTimeMillis()
        if (overlay) return@onPreviewKeyEvent false
        val down = e.type == KeyEventType.KeyDown; val rep = e.nativeKeyEvent.repeatCount
        // Taken here, before a button can: otherwise the first Back would only step off the button.
        if (e.key == Key.Back) { if (down) backDown = true else if (backDown) { backDown = false; back() }; return@onPreviewKeyEvent true }
        if (queue) return@onPreviewKeyEvent false
        if (timing) return@onPreviewKeyEvent when (e.key) {
            Key.DirectionLeft, Key.DirectionRight -> { if (down && t != null) { val v = (Core.library.value.lyricShift[t.id] ?: 0) + if (e.key == Key.DirectionRight) 250 else -250; Core.library.shiftLyrics(t.id, v.coerceIn(-15_000, 15_000)) }; true }
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { if (e.type == KeyEventType.KeyUp) timing = false; true }
            Key.DirectionUp, Key.DirectionDown -> true
            else -> false
        }
        if (controls) return@onPreviewKeyEvent false
        when (e.key) {
            Key.DirectionLeft, Key.DirectionRight -> {
                val way = if (e.key == Key.DirectionRight) 1 else -1
                if (down) {
                    if (rep == 0) arrowDown = true
                    if (s.arrows == Arrows.SEEK || rep >= 2) { val step = when { rep > 40 -> 30_000L; rep > 15 -> 15_000L; s.arrows == Arrows.SEEK -> 10_000L; else -> 5_000L }; seekTo = ((if (seekTo >= 0) seekTo else Playback.position()) + way * step).coerceIn(0, (Playback.length() - 1000).coerceAtLeast(0)) }
                } else if (arrowDown) {
                    arrowDown = false
                    if (seekTo >= 0) { Playback.seekTo(seekTo); seekTo = -1 } else if (way > 0) Playback.next() else Playback.previous()
                }
                true
            }
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                if (down) { if (rep == 0) { okDown = true; okLong = false } else if (okDown && !okLong) { okLong = true; options() } }
                else { if (okDown && !okLong) { Playback.toggle(); show() }; okDown = false }
                true
            }
            Key.DirectionUp -> { if (down && rep == 0) { Playback.cycleLook(); lookChip++ }; true }
            Key.DirectionDown -> { if (down && rep == 0) show(); true }
            Key.Menu -> { if (!down) options(); true }
            Key.Info, Key.Guide -> { if (down && rep == 0) queue = true; true }
            else -> false
        }
    }.focusRequester(root).focusable()) {
        val drift by rememberDrift()
        // The cover moves up out of the way of the buttons.
        val lift by animateFloatAsState(if (controls || seekTo >= 0) 1f else 0f, tween(if (light) 80 else 320), label = "lift")
        if (now.look != Look.VIDEO || !now.hasVideo) Backdrop(tones, moving = !light)
        Crossfade(if (now.look == Look.VIDEO && !now.hasVideo) Look.COVER else now.look, animationSpec = tween(if (light) 120 else 450), label = "look") { look ->
            when (look) {
                Look.VIDEO -> VideoLook()
                Look.COVER -> Box(Modifier.fillMaxSize().graphicsLayer { translationX = drift.x; translationY = drift.y - lift * 62.dp.toPx() }) { CoverLook(now, tones) }
                Look.LYRICS -> Box(Modifier.fillMaxSize().graphicsLayer { translationX = drift.x; translationY = drift.y }) { LyricsLook(now, tones) }
                Look.VISUAL -> VisualLook(now, tones, s.visual, drift)
            }
        }
        if (now.look == Look.VIDEO && now.hasVideo && s.captions && t != null && !controls && seekTo < 0) VideoCaption(t, now)

        // Party code, moving to another corner with each song.
        val party by Party.on.collectAsState()
        if (party && s.partyQr && !controls && !queue) PartyCorner(if ((now.index + 1) % 2 == 0) Alignment.TopEnd else Alignment.BottomEnd)

        if (now.loading && now.error == null && !Idle.covered) Box(Modifier.align(Alignment.TopStart).padding(start = 48.dp, top = 30.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(20.dp), color = tones.a, strokeWidth = 2.5.dp); Spacer(Modifier.width(12.dp)); Text(if (t == null) "Tuning in to ${now.from}…" else "Loading…", color = Ink, style = MaterialTheme.typography.titleLarge) }
        }
        now.error?.let { ErrorCard(it, now.station != null && t == null) }

        AnimatedVisibility(seekTo >= 0, Modifier.align(Alignment.BottomCenter), enter = fadeIn(tween(100)), exit = fadeOut(tween(250))) {
            Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f)))).padding(horizontal = 48.dp, vertical = 30.dp)) { Bar(seekTo.coerceAtLeast(0), Playback.length(), tones, true, now) }
        }
        AnimatedVisibility(controls, enter = fadeIn(tween(if (light) 80 else 200)), exit = fadeOut(tween(if (light) 80 else 280))) {
            Controls(now, tones, active, play, onKey = { lastKey = System.currentTimeMillis() }, onQueue = { queue = true }, onMore = { options() }, onTiming = { timing = true; controls = false })
        }
        AnimatedVisibility(lookChip > 0, Modifier.align(Alignment.TopCenter).padding(top = 26.dp), enter = fadeIn(tween(120)), exit = fadeOut(tween(300))) { LookChips(now.look) }
        if (timing && t != null) TimingBar(t)
        val note = now.note
        AnimatedVisibility(note != null && now.error == null, Modifier.align(Alignment.BottomCenter).padding(bottom = if (controls) 150.dp else 34.dp), enter = slideInVertically { it / 2 } + fadeIn(), exit = fadeOut()) {
            var last by remember { mutableStateOf(note ?: "") }; if (note != null) last = note
            Text(last, color = Ink, style = MaterialTheme.typography.titleMedium, modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xE61C1020)).padding(horizontal = 18.dp, vertical = 10.dp))
        }
        AnimatedVisibility(queue, Modifier.align(Alignment.CenterEnd), enter = slideInHorizontally(tween(260)) { it / 2 } + fadeIn(tween(200)), exit = slideOutHorizontally(tween(200)) { it / 2 } + fadeOut(tween(160))) { QueuePanel(now) { queue } }
    }
}

// ------------------------------------------------------------------ the four views
@Composable
private fun CoverLook(now: Now, tones: Tones) {
    val t = now.track ?: return
    Row(Modifier.fillMaxSize().padding(start = 64.dp, end = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Crossfade(t, animationSpec = tween(600), label = "cover") { x -> Cover(x, 300.dp) }
        Spacer(Modifier.width(44.dp))
        Column(Modifier.weight(1f)) {
            if (now.from.isNotBlank() && now.from != t.title) Text(now.from, style = MaterialTheme.typography.labelLarge, color = tones.a, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            Text(t.title, fontFamily = Marquee, fontWeight = FontWeight.ExtraBold, fontSize = if (t.title.length > 26) sized(22f) else sized(29f), lineHeight = if (t.title.length > 26) sized(28f) else sized(36f), color = Ink, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            Text(t.artist, fontSize = sized(19f), fontWeight = FontWeight.SemiBold, color = Ink.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (t.album.isNotBlank() && t.album != t.title) Text(t.album, fontSize = sized(14f), color = Ink.copy(alpha = 0.62f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
            now.item?.by?.takeIf { it.isNotBlank() }?.let { Text("Added by $it", fontSize = sized(14f), color = tones.b, modifier = Modifier.padding(top = 6.dp)) }
            Spacer(Modifier.height(26.dp))
            val l = now.lyrics
            if (l != null && l.synced.isNotEmpty()) ThreeLines(t, now, tones)
            else now.upcoming.firstOrNull()?.let { Text("Next: ${it.track.title}, ${it.track.artist}", fontSize = sized(14f), color = Ink.copy(alpha = 0.62f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
private fun Cover(t: Track, size: Dp) {
    val pal = LocalPalette.current; val light = LocalLightMotion.current
    Box((if (light) Modifier else Modifier.shadow(30.dp, RoundedCornerShape(20.dp), ambientColor = Color.Black, spotColor = Color.Black)).size(size).clip(RoundedCornerShape(20.dp)).background(Brush.linearGradient(listOf(pal.accent.copy(alpha = 0.5f), pal.accent2.copy(alpha = 0.4f)))), contentAlignment = Alignment.Center) {
        val a = t.art(720)
        if (a.isBlank()) Icon(Icons.Rounded.MusicNote, null, tint = Ink, modifier = Modifier.size(size / 3)) else Img(a, Modifier.fillMaxSize(), fallback = t.still)
    }
}

@Composable
private fun lineNow(t: Track, now: Now): Int {
    val pos by rememberPosition(100); val lib by Core.library.data.collectAsState()
    return LyricsSource.lineAt(now.lyrics?.synced.orEmpty(), pos - (lib.lyricShift[t.id] ?: 0))
}

/** The line being sung, with the ones either side. */
@Composable
private fun ThreeLines(t: Track, now: Now, tones: Tones) {
    val lines = now.lyrics?.synced ?: return; val i = lineNow(t, now); val s by Core.settings.flow.collectAsState()
    Column(Modifier.height((128 * s.lyricSize.scale).dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        for (k in (i - 1).coerceAtLeast(0)..(i.coerceAtLeast(0) + 2).coerceAtMost(lines.size - 1)) key(k) {
            val on = k == i; val c by animateColorAsState(if (on) Ink else Ink.copy(alpha = 0.40f), tween(280), label = "l")
            Text(lines[k].text.ifBlank { "♪" }, color = c, fontSize = ((if (on) 20 else 17) * s.lyricSize.scale).sp, lineHeight = (25 * s.lyricSize.scale).sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun LyricsLook(now: Now, tones: Tones) {
    val t = now.track ?: return; val l = now.lyrics; val s by Core.settings.flow.collectAsState()
    Row(Modifier.fillMaxSize().padding(start = 56.dp, end = 40.dp)) {
        Column(Modifier.width(210.dp).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
            Cover(t, (168 / uk.jj.musictv.ui.theme.LocalComfort.current.text).dp); Spacer(Modifier.height(18.dp))
            Text(t.title, fontSize = sized(18f), lineHeight = sized(23f), fontWeight = FontWeight.ExtraBold, color = Ink, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(t.artist, fontSize = sized(14f), color = Ink.copy(alpha = 0.7f), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
            if (l != null && l.synced.isEmpty()) Text("These lyrics have no timing, so they move with the song.", fontSize = sized(12f), lineHeight = sized(16f), color = Ink.copy(alpha = 0.55f), modifier = Modifier.padding(top = 12.dp))
        }
        Spacer(Modifier.width(40.dp))
        // The words fade out at the top and bottom instead of being cut.
        Box(Modifier.weight(1f).fillMaxHeight().graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }.drawWithContent {
            drawContent()
            drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.16f to Color.Black, 0.74f to Color.Black, 1f to Color.Transparent), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
        }) {
            when {
                l == null || l.isEmpty -> Column(Modifier.align(Alignment.CenterStart)) {
                    if (now.lyricsBusy) Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(22.dp), color = tones.a, strokeWidth = 2.5.dp); Spacer(Modifier.width(14.dp)); Text("Finding the words…", fontSize = sized(20f), color = Ink.copy(alpha = 0.8f)) }
                    else { Text("No lyrics for this one", fontSize = sized(26f), fontWeight = FontWeight.Bold, color = Ink); Text("Press Up for another view.", fontSize = sized(15f), color = Ink.copy(alpha = 0.65f), modifier = Modifier.padding(top = 6.dp)) }
                }
                l.synced.isNotEmpty() -> {
                    val i = lineNow(t, now); val st = rememberLazyListState(); val d = LocalDensity.current
                    val up = with(d) { 170.dp.roundToPx() }
                    LaunchedEffect(i, t.id) { runCatching { if (kotlin.math.abs(st.firstVisibleItemIndex - i) > 12) st.scrollToItem(i.coerceAtLeast(0), 0) else st.animateScrollToItem(i.coerceAtLeast(0), 0) } }
                    LazyColumn(state = st, userScrollEnabled = false, contentPadding = PaddingValues(top = with(d) { up.toDp() }, bottom = 340.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
                        itemsIndexed(l.synced) { k, line ->
                            val on = k == i; val a by animateFloatAsState(if (on) 1f else if (k < i) 0.28f else 0.46f, tween(300), label = "a"); val z by animateFloatAsState(if (on) 1f else 0.86f, tween(300), label = "z")
                            Text(line.text.ifBlank { "♪" }, color = Ink, fontSize = (29 * s.lyricSize.scale).sp, lineHeight = (36 * s.lyricSize.scale).sp, fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = a; scaleX = z; scaleY = z; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f) })
                        }
                    }
                }
                else -> {
                    val sc = rememberScrollState(); val pos by rememberPosition(500)
                    LaunchedEffect(pos / 2000) { val len = Playback.length(); if (len > 0) sc.animateScrollTo((sc.maxValue * ((pos - 15_000f) / (len - 30_000f)).coerceIn(0f, 1f)).toInt(), tween(2000, easing = androidx.compose.animation.core.LinearEasing)) }
                    Text(l.plain, color = Ink.copy(alpha = 0.92f), fontSize = (20 * s.lyricSize.scale).sp, lineHeight = (31 * s.lyricSize.scale).sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxSize().verticalScroll(sc, enabled = false).padding(top = 80.dp, bottom = 260.dp))
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoLook() {
    val p by Playback.onAir.collectAsState()
    AndroidView({ c -> PlayerView(c).apply { useController = false; setShutterBackgroundColor(AColor.BLACK); setKeepContentOnPlayerReset(true); resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT; isFocusable = false; isFocusableInTouchMode = false; descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS } },
        Modifier.fillMaxSize(), update = { it.player = p }, onRelease = { it.player = null })
}

@Composable
private fun VisualLook(now: Now, tones: Tones, kind: Visual, drift: Offset) {
    val t = now.track ?: return; val d = LocalDensity.current
    val pick = if (kind == Visual.CHANGE) Visual.entries.drop(1).let { it[(t.id.hashCode() and 0x7fffffff) % it.size] } else kind
    Box(Modifier.fillMaxSize()) {
        val r = with(d) { 98.dp.toPx() }
        Visualiser(pick, t.id, tones, ring = r)
        if (pick == Visual.RING) Box(Modifier.align(Alignment.Center).size(196.dp).clip(CircleShape)) { Img(t.art(480), Modifier.fillMaxSize(), fallback = t.still) }
        Row(Modifier.align(Alignment.BottomStart).padding(start = 48.dp, bottom = 34.dp).graphicsLayer { translationX = drift.x; translationY = drift.y }, verticalAlignment = Alignment.CenterVertically) {
            if (pick != Visual.RING) { Cover(t, 64.dp); Spacer(Modifier.width(16.dp)) }
            Column(Modifier.widthIn(max = 520.dp)) { Text(t.title, fontSize = sized(20f), fontWeight = FontWeight.ExtraBold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(t.artist, fontSize = sized(15f), color = Ink.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/** The song's name slides in at the start and end of each video, the way music channels always did it. */
@Composable
private fun BoxScope.VideoCaption(t: Track, now: Now) {
    val pos by rememberPosition(400); val len = Playback.length()
    val on = !now.loading && (pos in 2_500..10_500 || (len > 60_000 && pos in (len - 11_000)..(len - 2_500)))
    val hue = now.station?.hue?.toFloat() ?: 338f
    AnimatedVisibility(on, Modifier.align(Alignment.BottomStart).padding(start = 48.dp, bottom = 46.dp), enter = slideInHorizontally(tween(520)) { -it } + fadeIn(tween(300)), exit = slideOutHorizontally(tween(420)) { -it } + fadeOut(tween(300))) {
        Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
            Box(Modifier.width(7.dp).fillMaxHeight().background(Brush.verticalGradient(listOf(Color.hsv(hue % 360, 0.72f, 1f), Color.hsv((hue + 34) % 360, 0.7f, 1f)))))
            Column(Modifier.background(Color(0xD9120914)).padding(horizontal = 18.dp, vertical = 12.dp).widthIn(max = 480.dp)) {
                Text(t.title, fontFamily = Marquee, fontWeight = FontWeight.ExtraBold, fontSize = sized(18f), lineHeight = sized(23f), color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(t.artist, fontSize = sized(15f), fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                val by = now.item?.by.orEmpty(); val line = if (by.isNotBlank()) "Added by $by" else now.station?.name.orEmpty()
                if (line.isNotBlank()) Text(line, fontSize = sized(12f), color = Color.hsv((hue + 34) % 360, 0.45f, 1f), modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun BoxScope.PartyCorner(where: Alignment) {
    val url = remember(Party.code) { LinkServer.partyUrl() } ?: return
    Row(Modifier.align(where).padding(34.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xD9120914)).padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
        QrCode(url, Modifier.size(84.dp)); Spacer(Modifier.width(12.dp))
        Text("Scan to add\na song", color = Ink, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(end = 6.dp))
    }
}

// ------------------------------------------------------------------ controls
@Composable
private fun Bar(pos: Long, len: Long, tones: Tones, focused: Boolean, now: Now) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(Fmt.clock(pos), color = Ink, style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(50.dp))
        androidx.compose.foundation.Canvas(Modifier.weight(1f).height(18.dp)) {
            val h = if (focused) 7.dp.toPx() else 4.dp.toPx(); val y = size.height / 2; val k = if (len > 0) (pos.toFloat() / len).coerceIn(0f, 1f) else 0f; val r = androidx.compose.ui.geometry.CornerRadius(h / 2)
            drawRoundRect(Ink.copy(alpha = 0.25f), Offset(0f, y - h / 2), androidx.compose.ui.geometry.Size(size.width, h), r)
            if (len > 0) now.parts.forEach { p -> drawRect(tones.b.copy(alpha = 0.6f), Offset((p.start * 1000 / len * size.width).toFloat(), y - h / 2), androidx.compose.ui.geometry.Size(((p.end - p.start) * 1000 / len * size.width).toFloat().coerceAtLeast(2f), h)) }
            drawRoundRect(Brush.horizontalGradient(listOf(tones.a, tones.b)), Offset(0f, y - h / 2), androidx.compose.ui.geometry.Size(size.width * k, h), r)
            drawCircle(Ink, if (focused) 9.dp.toPx() else 5.dp.toPx(), Offset(size.width * k, y))
        }
        Text(if (len > 0) Fmt.clock(len) else "", color = Ink.copy(alpha = 0.8f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.End, modifier = Modifier.width(50.dp))
    }
}

@Composable
private fun Controls(now: Now, tones: Tones, active: Boolean, play: FocusRequester, onKey: () -> Unit, onQueue: () -> Unit, onMore: () -> Unit, onTiming: () -> Unit) {
    val s by Core.settings.flow.collectAsState(); val lib by Core.library.data.collectAsState(); val party by Party.on.collectAsState()
    val t = now.track; val pos by rememberPosition(250)
    var scrub by remember { mutableLongStateOf(-1L) }; var label by remember { mutableStateOf("") }
    val kid = Core.kids != null
    Box(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent))).padding(start = 48.dp, end = 48.dp, top = 26.dp, bottom = 46.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                if (now.look == Look.VIDEO && t != null) { Text(t.title, style = MaterialTheme.typography.headlineMedium, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(t.artist, style = MaterialTheme.typography.bodyLarge, color = Ink.copy(alpha = 0.8f), maxLines = 1) }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(clockText(), color = Ink, style = MaterialTheme.typography.titleLarge)
                val line = when { now.sleepEnd -> "Stops after this song"; now.sleepAt > 0 -> "Stops in ${((now.sleepAt - Playback.ticks()) / 60_000).coerceAtLeast(0) + 1} min"; now.look == Look.VIDEO && now.videoHeight > 0 -> "${now.videoHeight}p"; else -> "" }
                if (line.isNotBlank()) Text(line, color = tones.a, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f), Color.Black.copy(alpha = 0.92f)))).padding(top = 64.dp, bottom = 24.dp)
) {
            var bar by remember { mutableStateOf(false) }
            TvSurface({ if (scrub >= 0) { Playback.seekTo(scrub); scrub = -1 } else Playback.toggle() }, Modifier.fillMaxWidth().padding(horizontal = 40.dp), shape = RoundedCornerShape(10.dp), scale = 1f, border = false, glow = false, label = "Position. Left and right move, OK jumps there",
                onFocus = { bar = it; if (it) label = "Left and right to move, OK to jump there" else scrub = -1 }, onKey = { k ->
                    onKey(); val len = Playback.length(); val step = (len / 60).coerceIn(3_000, 30_000)
                    when (k) { Key.DirectionLeft -> { scrub = ((if (scrub >= 0) scrub else pos) - step).coerceAtLeast(0); true }; Key.DirectionRight -> { scrub = ((if (scrub >= 0) scrub else pos) + step).coerceAtMost((len - 1000).coerceAtLeast(0)); true }; else -> false }
                }) { Box(Modifier.padding(horizontal = 8.dp, vertical = 3.dp)) { Bar(if (scrub >= 0) scrub else pos, Playback.length(), tones, bar, now) } }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.padding(horizontal = 48.dp).onKeyEvent { e -> if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown) { onQueue(); true } else false }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                @Composable fun B(i: ImageVector, l: String, on: Boolean = false, size: Dp = 42.dp, req: FocusRequester? = null, f: () -> Unit) = RoundButton(i, { onKey(); f() }, size = size, requester = req, active = on, tint = if (on) null else Ink, label = l, onFocus = { if (it) label = l })
                B(Icons.Rounded.SkipPrevious, "Previous song") { Playback.previous() }
                B(if (active) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (active) "Pause" else "Play", size = 56.dp, req = play) { Playback.toggle() }
                B(Icons.Rounded.SkipNext, "Next song") { Playback.next() }
                Spacer(Modifier.width(12.dp))
                B(Icons.Rounded.ViewCarousel, "View: ${now.look.label}. OK for ${Playback.looks().let { l -> l[(l.indexOf(now.look) + 1).mod(l.size)] }.label.lowercase()}") { Playback.cycleLook() }
                if (t != null) { val saved = lib.songs.any { it.id == t.id }; B(if (saved) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (saved) "Saved. OK to remove it" else "Save this song", on = saved) { Core.library.toggle(t) } }
                B(Icons.AutoMirrored.Rounded.QueueMusic, "Up next (${now.upcoming.size})") { onQueue() }
                if (now.look == Look.LYRICS && now.lyrics?.synced?.isNotEmpty() == true) B(Icons.Rounded.Timer, "Lyrics early or late? Fix the timing") { onTiming() }
                if (t?.isLocal == false && !kid) B(Icons.Rounded.Mic, "Sing along: find a version without the singer") { Playback.karaoke() }
                B(Icons.Rounded.GraphicEq, if (s.night) "Sound. Night mode is on" else "Sound", on = s.night || s.eq != EqPreset.FLAT.bands) { soundPanel() }
                B(Icons.Rounded.Bedtime, "Sleep timer", on = now.sleepAt > 0 || now.sleepEnd) { sleepPanel() }
                if (!kid) B(Icons.Rounded.Celebration, if (party) "Party is on" else "Start a party queue", on = party) { Nav.closePlayer(); Nav.tab(Tab.PHONE); PhonePage.party = true }
                B(Icons.Rounded.MoreHoriz, "More") { onMore() }
            }
            Text(label, color = Ink.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 50.dp, top = 10.dp).height(17.dp))
        }
    }
}

@Composable
private fun LookChips(look: Look) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(Color(0xE6120914)).padding(5.dp)) {
        Playback.looks().forEach { l -> Text(l.label, color = if (l == look) Color(0xFF240616) else Ink.copy(alpha = 0.8f), style = MaterialTheme.typography.titleMedium, modifier = Modifier.clip(RoundedCornerShape(50)).background(if (l == look) Ink else Color.Transparent).padding(horizontal = 16.dp, vertical = 7.dp)) }
    }
}

@Composable
private fun BoxScope.TimingBar(t: Track) {
    val lib by Core.library.data.collectAsState(); val ms = lib.lyricShift[t.id] ?: 0
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xF2120914)).padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(if (ms == 0) "Lyrics timing: as they came" else "Lyrics ${"%.2f".format(kotlin.math.abs(ms) / 1000f).trimEnd('0').trimEnd('.')} seconds ${if (ms > 0) "later" else "sooner"}", color = Ink, style = MaterialTheme.typography.headlineMedium)
        Text("Left if the words come too late, right if they come too soon. OK when it's right. Remembered for this song.", color = Ink.copy(alpha = 0.75f), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun BoxScope.ErrorCard(text: String, channel: Boolean) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
    Column(Modifier.align(Alignment.Center).widthIn(max = 520.dp).clip(RoundedCornerShape(22.dp)).background(Color(0xFF1C1020)).padding(horizontal = 30.dp, vertical = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Rounded.Refresh, null, tint = Color(0xFFFFB84D), modifier = Modifier.size(34.dp)); Spacer(Modifier.height(10.dp))
        Text(text, color = Ink, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(if (channel || text == Playback.NO_NET || text == Playback.NO_NET_PAUSED) "Press OK to try again" else "Press OK to try again, or right for the next song", color = Ink.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp))
    }
}

// ------------------------------------------------------------------ up next
@Composable
private fun QueuePanel(now: Now, open: () -> Boolean) {
    val pal = LocalPalette.current; val s by Core.settings.flow.collectAsState()
    val first = remember { FocusRequester() }; val top = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(90); for (i in 1..10) { if (runCatching { (if (now.upcoming.isEmpty()) top else first).requestFocus() }.getOrDefault(false)) break; delay(50) } }
    Column(Modifier.fillMaxHeight().width(410.dp).trapFocus(open).background(pal.card).padding(top = 28.dp)) {
        Text("Up next", style = MaterialTheme.typography.displaySmall, modifier = Modifier.padding(horizontal = 24.dp))
        Row(Modifier.padding(start = 20.dp, top = 12.dp, bottom = 8.dp, end = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (now.station == null) {
                Toggle(Icons.Rounded.Shuffle, "Shuffle", now.shuffle, top) { Playback.toggleShuffle() }
                Toggle(if (now.repeat == Repeat.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, when (now.repeat) { Repeat.OFF -> "Repeat"; Repeat.ALL -> "Repeat all"; Repeat.ONE -> "Repeat one" }, now.repeat != Repeat.OFF) { Playback.cycleRepeat() }
                if (Core.kids == null) Toggle(Icons.Rounded.AllInclusive, "Endless", s.endless) { Overlays.toast(if (Playback.toggleEndless()) "Similar songs follow when the list ends" else "Stops when the list ends") }
            }
            if (now.upcoming.isNotEmpty()) RoundButton(Icons.Rounded.Delete, { Playback.clearUpcoming() }, size = 34.dp, label = "Clear what's next", requester = if (now.station != null) top else null)
        }
        if (now.upcoming.isEmpty()) Text(if (now.station != null || (s.endless && Core.kids == null)) "More songs are on their way." else "Nothing after this song. Hold OK on any song to add it here.", style = MaterialTheme.typography.bodyLarge, color = pal.muted, modifier = Modifier.padding(24.dp))
        LazyColumn(contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            itemsIndexed(now.upcoming, key = { _, q -> q.uid }) { i, q -> QueueLine(q, i, if (i == 0) first else null) }
        }
    }
}

@Composable
private fun Toggle(icon: ImageVector, text: String, on: Boolean, req: FocusRequester? = null, f: () -> Unit) {
    val pal = LocalPalette.current
    TvSurface(f, shape = RoundedCornerShape(50), scale = 1.05f, border = false, glow = false, requester = req, color = if (on) pal.accent.copy(alpha = 0.22f) else pal.cardTop, focusColor = pal.accent, toggled = on, label = text) { x ->
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { val c = if (x) pal.onAccent else if (on) pal.accent else pal.text; Icon(icon, null, tint = c, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text(text, color = c, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
    }
}

@Composable
private fun QueueLine(q: QueueItem, i: Int, req: FocusRequester?) {
    val pal = LocalPalette.current; val t = q.track
    TvSurface({ Playback.jump(q.uid) }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), scale = 1.015f, border = false, glow = false, focusColor = pal.cardTop, requester = req, label = "${t.title}, ${t.artist}. Hold OK for options",
        onLong = { songOptions(t, buildList {
            if (i > 0) add(PanelItem("Move up", icon = Icons.Rounded.ArrowUpward) { Playback.moveInQueue(q.uid, -1) })
            add(PanelItem("Move down", icon = Icons.Rounded.ArrowDownward) { Playback.moveInQueue(q.uid, 1) })
            add(PanelItem("Take it out of the queue", icon = Icons.Rounded.Delete) { Playback.removeFromQueue(q.uid) })
        }) }) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(8.dp)).background(pal.cardHi)) { if (t.art(120).isNotBlank()) Img(t.art(120), Modifier.fillMaxSize(), fallback = t.still) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) { Text(t.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(t.artist + if (q.by.isNotBlank()) "  ·  ${q.by}" else "", style = MaterialTheme.typography.bodySmall, color = pal.muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            if (q.guest.isNotBlank()) Text("▲ ${q.votes.size}", style = MaterialTheme.typography.labelLarge, color = pal.accent2)
        }
    }
}

// ------------------------------------------------------------------ panels from the playing screen
private fun playingExtras(now: Now, onTiming: () -> Unit): List<PanelItem> = buildList {
    if (now.lyrics?.synced?.isNotEmpty() == true) add(PanelItem("Fix the lyrics timing", "If the words come early or late", icon = Icons.Rounded.Timer) { onTiming() })
    add(PanelItem("Lyrics size", icon = Icons.Rounded.Lyrics, keepOpen = true) { choosePanel("Lyrics size", uk.jj.musictv.data.LyricSize.entries, { Core.settings.value.lyricSize }, { it.label }) { v -> Core.settings.update { it.copy(lyricSize = v) } } })
    add(PanelItem("Visualiser", Core.settings.value.visual.label, icon = Icons.Rounded.GraphicEq, keepOpen = true) { choosePanel("Visualiser", Visual.entries, { Core.settings.value.visual }, { it.label }, { it.help }) { v -> Core.settings.update { it.copy(visual = v) }; Playback.setLook(Look.VISUAL) } })
}

fun <T> choosePanel(title: String, options: List<T>, current: () -> T, label: (T) -> String, help: (T) -> String = { "" }, sub: String = "", onPick: (T) -> Unit) {
    fun spec(): PanelSpec = PanelSpec(title, options.map { o -> PanelItem(label(o), help(o), selected = o == current()) { onPick(o) } }, subtitle = sub)
    Overlays.show(spec())
}

/** Sound settings that apply as you press them, so you hear the difference. */
fun soundPanel() {
    val st = Core.settings
    fun spec(): PanelSpec { val s = st.value
        return PanelSpec("Sound", listOf(
            PanelItem("Night mode", "Quiet parts come up, loud parts come down", selected = s.night, keepOpen = true) { st.update { it.copy(night = !it.night) } },
            PanelItem("Even volume", "Every song at about the same loudness", selected = s.evenVolume, keepOpen = true) { st.update { it.copy(evenVolume = !it.evenVolume) } },
            PanelItem("Equaliser", EqPreset.entries.firstOrNull { it.bands == s.eq }?.label ?: "Your own", keepOpen = true) { eqPanel() },
            PanelItem("Crossfade", if (s.crossfade == 0) "Off" else "${s.crossfade} seconds", keepOpen = true) { crossfadePanel() },
        ), subtitle = "Changes are heard straight away", live = { spec() }) }
    Overlays.show(spec())
}
fun eqPanel() {
    fun spec(): PanelSpec = PanelSpec("Equaliser", EqPreset.entries.map { p -> PanelItem(p.label, selected = Core.settings.value.eq == p.bands, keepOpen = true) { Core.settings.update { it.copy(eq = p.bands) } } }, subtitle = "Set each band yourself in Settings, Sound", live = { spec() })
    Overlays.show(spec())
}
fun crossfadePanel() = choosePanel("Crossfade", listOf(0, 2, 4, 6, 8, 10, 12), { Core.settings.value.crossfade }, { if (it == 0) "Off" else "$it seconds" }, sub = "Songs overlap as one ends and the next begins. Albums always play as they were made, and videos change cleanly.") { v -> Core.settings.update { it.copy(crossfade = v) } }

fun sleepPanel() {
    val n = Playback.now.value; val left = if (n.sleepAt > 0) ((n.sleepAt - Playback.ticks()) / 60_000).coerceAtLeast(0) + 1 else 0
    Overlays.show(PanelSpec("Sleep timer", buildList {
        if (n.sleepAt > 0 || n.sleepEnd) add(PanelItem("Turn it off", if (n.sleepEnd) "Set to stop after this song" else "$left min left", icon = Icons.Rounded.Bedtime) { Playback.sleepIn(0); Overlays.toast("Sleep timer off") })
        add(PanelItem("After this song", selected = n.sleepEnd) { Playback.sleepAtEnd(); Overlays.toast("Music stops after this song") })
        listOf(15, 30, 45, 60, 90, 120).forEach { m -> add(PanelItem("$m minutes") { Playback.sleepIn(m); Overlays.toast("Music fades out in $m minutes") }) }
    }, subtitle = "The music fades out gently, then stops"))
}
