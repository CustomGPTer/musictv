// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.ui

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Inbox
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
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import uk.jj.musictv.ui.theme.LocalLightMotion
import uk.jj.musictv.ui.theme.LocalPalette

// ------------------------------------------------------------------ formatting
object Fmt {
    fun count(n: Long): String = when {
        n < 0 -> ""
        n < 1_000 -> "$n"
        n < 1_000_000 -> "%.1fK".format(n / 1_000.0).replace(".0K", "K")
        n < 1_000_000_000 -> "%.1fM".format(n / 1_000_000.0).replace(".0M", "M")
        else -> "%.1fB".format(n / 1_000_000_000.0).replace(".0B", "B")
    }
    fun views(n: Long) = if (n < 0) "" else "${count(n)} views"
    fun duration(sec: Long): String {
        if (sec <= 0) return ""
        val h = sec / 3600; val m = (sec % 3600) / 60; val s = sec % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }
    fun clock(ms: Long): String = duration((ms / 1000).coerceAtLeast(0)).ifBlank { "0:00" }
    fun ago(at: Long, fallback: String = ""): String {
        if (at <= 0) return fallback
        val d = (System.currentTimeMillis() - at) / 1000
        return when {
            d < 60 -> "just now"
            d < 3600 -> "${d / 60} min ago"
            d < 86400 -> "${d / 3600} hr ago"
            d < 86400 * 7 -> "${d / 86400} day${if (d / 86400 > 1) "s" else ""} ago"
            d < 86400 * 30 -> "${d / (86400 * 7)} week${if (d / (86400 * 7) > 1) "s" else ""} ago"
            d < 86400 * 365 -> "${d / (86400 * 30)} month${if (d / (86400 * 30) > 1) "s" else ""} ago"
            else -> "${d / (86400 * 365)} year${if (d / (86400 * 365) > 1) "s" else ""} ago"
        }
    }
    fun bytes(b: Long): String = when {
        b <= 0 -> ""
        b < 1024 * 1024 -> "${b / 1024} KB"
        b < 1024L * 1024 * 1024 -> "%.1f MB".format(b / 1048576.0)
        else -> "%.2f GB".format(b / 1073741824.0)
    }
    /** "1 hr 12 min" for a whole list. */
    fun total(tracks: List<uk.jj.musictv.engine.Track>): String { val m = tracks.sumOf { it.durationSec } / 60; return if (m <= 0) "" else if (m < 60) "$m min" else "${m / 60} hr ${m % 60} min" }
    fun songs(n: Int) = if (n == 1) "1 song" else "$n songs"
}

// ------------------------------------------------------------------ scrolling that suits a remote
/** Keeps a focused item at least [lead] in from the start and [trail] from the end, scrolling as little as possible. */
@OptIn(ExperimentalFoundationApi::class)
fun edgeSpec(leadPx: Float, trailPx: Float) = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val end = offset + size
        return when {
            offset < leadPx -> offset - leadPx
            end > containerSize - trailPx -> minOf(end - (containerSize - trailPx), offset - leadPx)
            else -> 0f
        }
    }
}

/** Moves the focused row to a fixed line near the top (leaving room for its title), the way TV home screens glide. */
@OptIn(ExperimentalFoundationApi::class)
fun pivotSpec(leadPx: Float, atTop: () -> Boolean = { false }) = object : BringIntoViewSpec {
    // On the first row the list goes all the way back up, so the greeting and buttons above it are whole.
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = if (atTop()) offset - containerSize else offset - leadPx
}

// ------------------------------------------------------------------ the focus surface
/**
 * Where the remote was on one screen: the exact control, so leaving the menu, a panel or the player goes
 * straight back to it. Every screen has its own, so one that is fading out can never take the remote back.
 */
class FocusSpot {
    var last: FocusRequester? = null
    /** Which control that was, by its row and name, so it's found again after the screen has been put away and brought back. */
    var lastId: String? = null
    val screen = FocusRequester()
    /** Back to that control, or into the screen when it has gone. True when something took the remote. */
    /** With [wait], a control that should be coming back is given a moment before anything else is chosen. */
    fun back(wait: Boolean = false): Boolean {
        if (last?.let { runCatching { it.requestFocus() }.getOrDefault(false) } == true) return true
        if (wait && lastId != null) return false
        return runCatching { screen.requestFocus() }.getOrDefault(false)
    }
}
/** The row a control sits in: the same song can be in several. */
val LocalRow = androidx.compose.runtime.staticCompositionLocalOf { "" }
val LocalFocusSpot = androidx.compose.runtime.staticCompositionLocalOf<FocusSpot?> { null }

/** A screen that remembers where the remote was. */
@Composable
fun WithFocusSpot(spot: FocusSpot, content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalFocusSpot provides spot) {
        Box(Modifier.fillMaxSize().focusRequester(spot.screen).focusGroup()) { content() }
    }
}

/**
 * Everything selectable on the TV goes through this: it grows a little, lights its edge in the
 * theme's colour and glows when the remote lands on it. OK selects, holding OK (or the menu key)
 * opens the options. Touch and air-mice work too.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLong: (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(14.dp),
    scale: Float = 1.07f,
    color: Color = Color.Transparent,
    focusColor: Color? = null,
    border: Boolean = true,
    glow: Boolean = true,
    sheen: Boolean = false,
    requester: FocusRequester? = null,
    onFocus: ((Boolean) -> Unit)? = null,
    onKey: ((Key) -> Boolean)? = null,
    canFocus: Boolean = true,
    /** What a screen reader says for this control (TalkBack), with what OK and holding OK do. */
    label: String? = null,
    role: Role? = Role.Button,
    toggled: Boolean? = null,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    val pal = LocalPalette.current
    val light = LocalLightMotion.current
    val comfort = uk.jj.musictv.ui.theme.LocalComfort.current
    val scale = if (comfort.stillCards) 1f else scale
    val spot = LocalFocusSpot.current
    val self = remember { FocusRequester() }
    val id = label?.let { LocalRow.current + "/" + it }
    if (spot != null) androidx.compose.runtime.DisposableEffect(id) {
        if (id != null && spot.lastId == id && spot.last == null) spot.last = self
        onDispose { if (spot.last === self) spot.last = null }
    }
    var focused by remember { mutableStateOf(false) }
    var longFired by remember { mutableStateOf(false) }
    /** True only after this control saw OK go down; a release that started elsewhere (waking the screen, a menu opening) is ignored. */
    var pressed by remember { mutableStateOf(false) }
    val s by animateFloatAsState(if (focused) scale else 1f, if (light) tween(90) else spring(dampingRatio = 0.62f, stiffness = 420f), label = "scale")
    val sheenPos = remember { Animatable(-1f) }
    LaunchedEffect(focused) {
        if (focused && sheen && !light) { sheenPos.snapTo(-0.4f); sheenPos.animateTo(1.4f, tween(750, easing = FastOutSlowInEasing)) }
    }
    Box(
        modifier
            .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
            .focusRequester(self)
            .onFocusChanged { if (it.isFocused) { spot?.last = self; spot?.lastId = id }; if (focused != it.isFocused) { focused = it.isFocused; onFocus?.invoke(it.isFocused); if (!it.isFocused) { pressed = false; longFired = false } } }
            .onKeyEvent { e ->
                if (onKey != null && e.type == KeyEventType.KeyDown && onKey(e.key)) return@onKeyEvent true
                when (e.key) {
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (e.type == KeyEventType.KeyDown) {
                            if (e.nativeKeyEvent.repeatCount == 0) { pressed = true; longFired = false }
                            else if (pressed && onLong != null && !longFired) { longFired = true; onLong() }
                        } else if (e.type == KeyEventType.KeyUp) {
                            // The whole press belongs to the control where it started.
                            if (pressed && !longFired) onClick()
                            pressed = false; longFired = false
                        }
                        true
                    }
                    Key.Menu -> { if (e.type == KeyEventType.KeyUp && onLong != null) onLong(); onLong != null }
                    else -> false
                }
            }
            .focusProperties { this.canFocus = canFocus }
            .semantics(mergeDescendants = true) {
                if (label != null) contentDescription = label
                if (role != null) this.role = role
                if (toggled != null) toggleableState = androidx.compose.ui.state.ToggleableState(toggled)
                onClick(label = "Open") { onClick(); true }
                if (onLong != null) onLongClick(label = "More options") { onLong(); true }
            }
            .focusable()
            .pointerInput(onClick, onLong) { detectTapGestures(onTap = { onClick() }, onLongPress = { onLong?.invoke() }) }
            .graphicsLayer { scaleX = s; scaleY = s }
            .then(if (focused && glow && !light) Modifier.shadow(18.dp, shape, ambientColor = pal.accent, spotColor = pal.accent) else Modifier)
            .clip(shape)
            .background(if (focused && focusColor != null) focusColor else color)
            .then(if (border || comfort.strongFocus) Modifier.border(BorderStroke(if (!focused) 0.dp else if (comfort.strongFocus) 4.dp else 2.5.dp,
                if (!focused) Color.Transparent else if (comfort.strongFocus) pal.text else pal.accent), shape) else Modifier)
            .drawWithContent {
                drawContent()
                val p = sheenPos.value
                if (focused && p > -0.4f && p < 1.4f) {
                    val x = size.width * p
                    drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.22f), Color.Transparent),
                        start = Offset(x - size.width * 0.25f, 0f), end = Offset(x + size.width * 0.25f, size.height)))
                }
            },
    ) { content(focused) }
}

// ------------------------------------------------------------------ images
@Composable
fun Img(url: String, modifier: Modifier = Modifier, fallback: String = "", scale: ContentScale = ContentScale.Crop) {
    var src by remember(url) { mutableStateOf(url.ifBlank { fallback }) }
    AsyncImage(model = src, contentDescription = null, contentScale = scale, modifier = modifier,
        onError = { if (fallback.isNotBlank() && src != fallback) src = fallback })
}

@Composable
fun Badge(text: String, modifier: Modifier = Modifier, bg: Color = Color(0xD9070B16), fg: Color = Color.White) {
    Box(modifier.clip(RoundedCornerShape(5.dp)).background(bg).padding(horizontal = 5.dp, vertical = 1.5.dp)) {
        Text(text, color = fg, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
fun Avatar(url: String, size: Dp, modifier: Modifier = Modifier, name: String = "") {
    val pal = LocalPalette.current
    Box(modifier.size(size).clip(CircleShape).background(Brush.linearGradient(listOf(pal.accent, pal.accent2))), contentAlignment = Alignment.Center) {
        if (name.isNotBlank()) Text(name.take(1).uppercase(), color = Color(0xFF240616), fontWeight = FontWeight.Black, fontSize = (size.value * 0.42f).sp)
        if (url.isNotBlank()) AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
fun Shimmer(modifier: Modifier, shape: Shape = RoundedCornerShape(12.dp)) {
    val pal = LocalPalette.current
    // Slower TVs get a still placeholder: a moving one would take power from the loading it stands in for.
    if (LocalLightMotion.current) { Box(modifier.clip(shape).background(pal.cardHi)); return }
    val t = rememberInfiniteTransition(label = "sh")
    val x by t.animateFloat(-1f, 2f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart), label = "x")
    Box(modifier.clip(shape).background(pal.cardHi).drawWithContent {
        drawContent()
        val w = size.width
        drawRect(Brush.linearGradient(listOf(Color.Transparent, pal.text.copy(alpha = 0.06f), Color.Transparent), Offset(w * x - w * 0.4f, 0f), Offset(w * x + w * 0.4f, size.height)))
    })
}

// ------------------------------------------------------------------ cards
/** Card width: wider (so fewer cards a row) with "Bigger cards" on. */
val CardWidth: Dp @Composable get() = if (uk.jj.musictv.ui.theme.LocalComfort.current.bigCards) 178.dp else 142.dp
val WideWidth: Dp @Composable get() = if (uk.jj.musictv.ui.theme.LocalComfort.current.bigCards) 252.dp else 206.dp

// ------------------------------------------------------------------ rows and titles
@Composable
fun RowTitle(text: String, modifier: Modifier = Modifier, sub: String = "", start: Dp = 48.dp) {
    val pal = LocalPalette.current
    Row(modifier.padding(start = start, end = 48.dp, bottom = 8.dp), verticalAlignment = Alignment.Bottom) {
        Text(text, style = MaterialTheme.typography.headlineSmall, color = pal.text)
        if (sub.isNotBlank()) { Spacer(Modifier.width(10.dp)); Text(sub, style = MaterialTheme.typography.bodySmall, color = pal.muted, modifier = Modifier.padding(bottom = 2.dp)) }
    }
}

/** A titled sideways row. Coming back into the row returns to the card you left. */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
fun <T> TvRow(
    title: String,
    items: List<T>,
    modifier: Modifier = Modifier,
    sub: String = "",
    state: LazyListState = rememberLazyListState(),
    key: ((T) -> Any)? = null,
    spacing: Dp = 18.dp,
    start: Dp = 48.dp,
    item: @Composable (index: Int, item: T) -> Unit,
) {
    if (items.isEmpty()) return
    val d = LocalDensity.current
    Column(modifier.fillMaxWidth()) {
        RowTitle(title, sub = sub, start = start)
        androidx.compose.runtime.CompositionLocalProvider(LocalRow provides title, androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides remember { edgeSpec(with(d) { start.toPx() }, with(d) { 96.dp.toPx() }) }) {
            LazyRow(
                state = state,
                contentPadding = PaddingValues(start = start, end = 48.dp, top = 8.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(spacing),
                modifier = Modifier.fillMaxWidth().focusRestorer(),
            ) {
                itemsIndexed(items, key = key?.let { k -> { _: Int, t: T -> k(t) } }) { i, t -> item(i, t) }
            }
        }
    }
}

// ------------------------------------------------------------------ buttons
@Composable
fun TvButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    requester: FocusRequester? = null,
    onFocus: ((Boolean) -> Unit)? = null,
    compact: Boolean = false,
    /** Shows a turning ring in place of the icon while something is on its way. */
    busy: Boolean = false,
) {
    val pal = LocalPalette.current
    TvSurface(onClick, modifier, shape = RoundedCornerShape(50), scale = 1.06f, border = false, requester = requester, onFocus = onFocus, label = text,
        color = if (primary) pal.text.copy(alpha = 0.14f) else pal.cardHi.copy(alpha = 0.85f), focusColor = pal.accent) { f ->
        Row(Modifier.padding(horizontal = if (compact) 14.dp else 20.dp, vertical = if (compact) 7.dp else 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (busy) { androidx.compose.material3.CircularProgressIndicator(Modifier.size(if (compact) 16.dp else 19.dp), color = if (f) pal.onAccent else pal.accent, strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)) }
            else if (icon != null) { Icon(icon, null, tint = if (f) pal.onAccent else pal.text, modifier = Modifier.size(if (compact) 16.dp else 19.dp)); Spacer(Modifier.width(8.dp)) }
            Text(text, color = if (f) pal.onAccent else pal.text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
fun RoundButton(icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 40.dp, requester: FocusRequester? = null,
                tint: Color? = null, onFocus: ((Boolean) -> Unit)? = null, active: Boolean = false, onKey: ((Key) -> Boolean)? = null, label: String? = null) {
    val pal = LocalPalette.current
    TvSurface(onClick, modifier.size(size), shape = CircleShape, scale = 1.14f, border = false, requester = requester, onFocus = onFocus, onKey = onKey,
        color = if (active) pal.accent.copy(alpha = 0.25f) else pal.cardHi.copy(alpha = 0.7f), focusColor = pal.accent, label = label ?: icon.name.substringAfterLast('.').replace(Regex("([a-z])([A-Z])"), "$1 $2")) { f ->
        Icon(icon, null, tint = if (f) pal.onAccent else tint ?: if (active) pal.accent else pal.text, modifier = Modifier.align(Alignment.Center).size(size * 0.5f))
    }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, onFocus: ((Boolean) -> Unit)? = null, requester: FocusRequester? = null) {
    val pal = LocalPalette.current
    TvSurface(onClick, modifier, shape = RoundedCornerShape(50), scale = 1.06f, border = false, onFocus = onFocus, requester = requester, label = text,
        color = if (selected) pal.text.copy(alpha = 0.16f) else pal.cardHi.copy(alpha = 0.6f), focusColor = pal.accent) { f ->
        Text(text, color = if (f) pal.onAccent else if (selected) pal.text else pal.muted, style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), maxLines = 1)
    }
}

@Composable
fun EmptyState(icon: ImageVector = Icons.Rounded.Inbox, title: String, body: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    val pal = LocalPalette.current
    Column(modifier.padding(32.dp).widthIn(max = 460.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(84.dp).clip(CircleShape).background(Brush.linearGradient(listOf(pal.accent.copy(alpha = 0.25f), pal.accent2.copy(alpha = 0.25f)))), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = pal.accent, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text(title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(body, style = MaterialTheme.typography.bodyLarge, color = pal.muted, textAlign = TextAlign.Center)
        if (action != null) { Spacer(Modifier.height(20.dp)); TvButton(action, onAction, primary = true) }
    }
}

/** Skeleton row shown while a row loads. */
@Composable
fun SkeletonRow(title: String) {
    Column {
        RowTitle(title)
        Row(Modifier.padding(start = 48.dp, top = 6.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            repeat(5) { Column { Shimmer(Modifier.width(CardWidth).aspectRatio(1f)); Spacer(Modifier.height(8.dp)); Shimmer(Modifier.width(110.dp).height(12.dp), RoundedCornerShape(4.dp)) } }
        }
    }
}
