// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardReturn
import androidx.compose.material.icons.rounded.SpaceBar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import uk.jj.musictv.data.Pin
import uk.jj.musictv.ui.theme.LocalPalette
import kotlinx.coroutines.delay

/** Draws whichever overlay is open: the side panel, keyboard, PIN pad, QR card, and toasts. */
@Composable
fun OverlayHost() {
    val pal = LocalPalette.current
    Box(Modifier.fillMaxSize()) {
        // Side panel (options and choices)
        val panel = Overlays.panel
        AnimatedVisibility(panel != null, enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) {
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color.Transparent, pal.scrim.copy(alpha = 0.55f), pal.scrim.copy(alpha = 0.8f)))))
        }
        AnimatedVisibility(panel != null, Modifier.align(Alignment.CenterEnd),
            enter = slideInHorizontally(tween(280)) { it / 2 } + fadeIn(tween(220)),
            exit = slideOutHorizontally(tween(220)) { it / 2 } + fadeOut(tween(180))) {
            var last by remember { mutableStateOf(panel) }
            if (panel != null) last = panel
            last?.let { SidePanel(it) }
        }
        Overlays.keyboard?.let { KeyboardDialog(it) }
        Overlays.pin?.let { PinPad(it) }
        Overlays.qr?.let { QrDialog(it) }
        // Toast
        val toast = Overlays.toast
        LaunchedEffect(toast) { if (toast != null) { delay(2800); if (Overlays.toast == toast) Overlays.toast = null } }
        AnimatedVisibility(toast != null, Modifier.align(Alignment.TopCenter).padding(top = 22.dp),
            enter = slideInVertically(tween(260)) { -it } + fadeIn(), exit = slideOutVertically(tween(200)) { -it } + fadeOut()) {
            var last by remember { mutableStateOf(toast?.first ?: "") }
            if (toast != null) last = toast.first
            Row(Modifier.clip(RoundedCornerShape(50)).background(pal.cardTop).border(1.dp, pal.accent.copy(alpha = 0.5f), RoundedCornerShape(50))
                .padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CheckCircle, null, tint = pal.accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(last, style = MaterialTheme.typography.labelLarge, color = pal.text)
            }
        }
    }
}

@Composable
private fun SidePanel(p: PanelSpec) {
    val pal = LocalPalette.current
    val first = remember(p) { FocusRequester() }
    BackHandler { Overlays.close() }
    LaunchedEffect(p) { delay(60); for (i in 1..8) { if (runCatching { first.requestFocus() }.getOrDefault(false)) break; delay(50) } }
    Column(Modifier.fillMaxHeight().width(340.dp).trapFocus { Overlays.panel != null }.background(pal.card.copy(alpha = 0.98f)).padding(top = 34.dp)) {
        if (p.image.isNotBlank()) {
            Img(p.image, Modifier.padding(horizontal = 26.dp).fillMaxWidth().height(160.dp).clip(RoundedCornerShape(14.dp)))
            Spacer(Modifier.height(14.dp))
        }
        Text(p.title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 26.dp))
        if (p.subtitle.isNotBlank()) Text(p.subtitle, style = MaterialTheme.typography.bodyMedium, color = pal.muted, maxLines = 9,
            modifier = Modifier.padding(horizontal = 26.dp, vertical = 4.dp))
        Spacer(Modifier.height(12.dp))
        val start = if (p.focusIndex >= 0) p.focusIndex else p.items.indexOfFirst { it.selected }.coerceAtLeast(0)
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp), state = androidx.compose.foundation.lazy.rememberLazyListState((start - 2).coerceAtLeast(0))) {
            itemsIndexed(p.items) { i, it ->
                TvSurface({ if (!it.keepOpen) Overlays.close(); it.onSelect(); if (it.keepOpen && p.live != null && Overlays.panel === p) Overlays.show(p.live.invoke().copy(focusIndex = i)) }, Modifier.fillMaxWidth(), scale = 1.03f, border = false, glow = false,
                    requester = if (i == start) first else null, shape = RoundedCornerShape(12.dp), focusColor = pal.accent) { f ->
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (it.icon != null) { Icon(it.icon, null, tint = if (f) pal.onAccent else if (it.danger) pal.danger else pal.text, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(14.dp)) }
                        Column(Modifier.weight(1f)) {
                            Text(it.label, style = MaterialTheme.typography.titleMedium, color = if (f) pal.onAccent else if (it.danger) pal.danger else pal.text)
                            if (it.detail.isNotBlank()) Text(it.detail, style = MaterialTheme.typography.bodySmall, color = if (f) pal.onAccent.copy(alpha = 0.8f) else pal.muted, maxLines = 3)
                        }
                        if (it.selected) Icon(Icons.Rounded.Check, null, tint = if (f) pal.onAccent else pal.accent, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ on-screen keyboard
val KeyRows = listOf("abcdefg", "hijklmn", "opqrstu", "vwxyz-'", "1234567", "890.&?!")

/**
 * Alphabetical big-key keyboard laid out for a remote (fewest presses to any letter).
 * [onKey] gets a character, " " for space, "\b" for delete and "\u0000" for clear.
 */
@Composable
fun KeyGrid(onKey: (String) -> Unit, modifier: Modifier = Modifier, first: FocusRequester? = null, upper: Boolean = false, onShift: (() -> Unit)? = null, extra: @Composable (() -> Unit)? = null) {
    val pal = LocalPalette.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        KeyRows.forEachIndexed { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEachIndexed { c, low ->
                    val ch = if (upper) low.uppercaseChar() else low
                    TvSurface({ onKey(ch.toString()) }, Modifier.size(36.dp), shape = RoundedCornerShape(10.dp), scale = 1.15f, border = false,
                        requester = if (r == 0 && c == 0) first else null, color = pal.cardHi, focusColor = pal.accent) { f ->
                        Text(ch.toString(), color = if (f) pal.onAccent else pal.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.Center))
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (onShift != null) KeyWide(null, if (upper) "abc" else "ABC", 52, onShift)
            KeyWide(Icons.Rounded.SpaceBar, "Space", if (onShift != null) 76 else 110) { onKey(" ") }
            KeyWide(Icons.AutoMirrored.Rounded.Backspace, "Delete", 66) { onKey("\b") }
            KeyWide(null, "Clear", 56) { onKey("\u0000") }
            extra?.invoke()
        }
    }
}

@Composable
fun KeyWide(icon: androidx.compose.ui.graphics.vector.ImageVector?, label: String, width: Int, onClick: () -> Unit) {
    val pal = LocalPalette.current
    TvSurface(onClick, Modifier.width(width.dp).height(36.dp), shape = RoundedCornerShape(10.dp), scale = 1.1f, border = false, color = pal.cardHi, focusColor = pal.accent) { f ->
        Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) Icon(icon, label, tint = if (f) pal.onAccent else pal.text, modifier = Modifier.size(18.dp))
            else Text(label, color = if (f) pal.onAccent else pal.text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

fun applyKey(text: String, k: String): String = when (k) {
    "\b" -> text.dropLast(1)
    "\u0000" -> ""
    else -> (text + k).take(120)
}

/** Lets letters typed on a real keyboard (or sent from the phone link) land in the box too. [asTyped] keeps capitals. */
fun Modifier.typing(asTyped: Boolean = false, onKey: (String) -> Unit): Modifier = this.onPreviewKeyEvent { e ->
    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
    when {
        e.key == Key.Backspace || e.key == Key.Delete -> { onKey("\b"); true }
        e.key == Key.Spacebar -> { onKey(" "); true }
        e.utf16CodePoint in 33..126 && e.key != Key.DirectionCenter && e.key != Key.Enter -> { onKey(e.utf16CodePoint.toChar().toString().let { if (asTyped) it else it.lowercase() }); true }
        else -> false
    }
}

@Composable
private fun KeyboardDialog(k: KeyboardAsk) {
    val pal = LocalPalette.current
    var text by remember(k) { mutableStateOf(k.initial) }
    val first = remember { FocusRequester() }
    // Everything asked for here is a name, so words start with a capital by themselves. ABC changes the next letter.
    var shift by remember(k) { mutableStateOf<Boolean?>(null) }
    val upper = shift ?: (text.isEmpty() || text.last() == ' ')
    // The last button was a letter on a real keyboard, so Enter there means Done. After an arrow it's a remote's OK again.
    var typed by remember(k) { mutableStateOf(false) }
    fun done() { Overlays.keyboard = null; if (text.isNotBlank()) k.onDone(text.trim()) }
    fun key(x: String) { text = applyKey(text, x); shift = null }
    BackHandler { Overlays.keyboard = null }
    LaunchedEffect(k) { delay(60); runCatching { first.requestFocus() } }
    LaunchedEffect(Unit) { LinkInput.text.collect { t -> if (t != null) { text = t; LinkInput.text.value = null } } }
    Box(Modifier.fillMaxSize().trapFocus().background(pal.scrim.copy(alpha = 0.82f)).onPreviewKeyEvent { e ->
        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (e.key) {
            Key.Enter, Key.NumPadEnter -> if (typed) { done(); true } else false
            Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight -> { typed = false; false }
            else -> false
        }
    }.typing(asTyped = true) { typed = true; key(it) }, contentAlignment = Alignment.Center) {
        Column(Modifier.clip(RoundedCornerShape(24.dp)).background(pal.card).border(1.dp, pal.outline, RoundedCornerShape(24.dp)).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(k.title, style = MaterialTheme.typography.headlineMedium)
            if (k.hint.isNotBlank()) Text(k.hint, style = MaterialTheme.typography.bodyMedium, color = pal.muted, modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(16.dp))
            Box(Modifier.width(360.dp).clip(RoundedCornerShape(12.dp)).background(pal.bg).border(1.5.dp, pal.accent.copy(alpha = 0.6f), RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(text.ifEmpty { " " } + "▏", style = MaterialTheme.typography.titleLarge, color = pal.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(16.dp))
            KeyGrid({ key(it) }, first = first, upper = upper, onShift = { shift = !upper }) {
                KeyWide(Icons.Rounded.KeyboardReturn, "Done", 70) { done() }
            }
            Spacer(Modifier.height(10.dp))
            Text("Tip: type on your phone instead, from Phone and party", style = MaterialTheme.typography.bodySmall, color = pal.muted)
        }
    }
}

/** Text typed on a linked phone goes to whichever text box is open. */
object LinkInput { val text = kotlinx.coroutines.flow.MutableStateFlow<String?>(null) }

// ------------------------------------------------------------------ PIN pad
@Composable
private fun PinPad(a: PinAsk) {
    val pal = LocalPalette.current
    var pin by remember(a) { mutableStateOf("") }
    // "Forgot" turns the pad over to the eight-number code that was written down.
    var byCode by remember(a) { mutableStateOf(false) }; val need = if (byCode) 8 else 4
    val shake = remember { Animatable(0f) }
    var wrong by remember { mutableStateOf(0) }
    val first = remember { FocusRequester() }
    BackHandler { Overlays.pin = null }
    LaunchedEffect(a) { delay(60); runCatching { first.requestFocus() } }
    LaunchedEffect(wrong) { if (wrong > 0) { for (x in listOf(14f, -12f, 9f, -6f, 3f, 0f)) shake.animateTo(x, tween(45)) } }
    fun press(d: String) {
        if (d == "\b") { pin = pin.dropLast(1); return }
        if (d == "?") { if (byCode || a.forgot?.hash.isNullOrBlank()) Overlays.toast(if (byCode) "Type the eight numbers you wrote down" else "No recovery code was made for this PIN") else { byCode = true; pin = ""; wrong = 0 }; return }
        if (pin.length >= need) return
        pin += d
        if (pin.length == need) {
            if (byCode) { if (Pin.codeHash(pin) == a.forgot?.hash) { if (Overlays.pin === a) Overlays.pin = null; a.forgot.onRight() } else { pin = ""; wrong++ } }
            else if (a.onDone(pin)) { if (Overlays.pin === a) Overlays.pin = null } else { pin = ""; wrong++ }
        }
    }
    Box(Modifier.fillMaxSize().trapFocus().background(pal.scrim.copy(alpha = 0.85f)).onPreviewKeyEvent { e ->
        if (e.type == KeyEventType.KeyDown) {
            val c = e.utf16CodePoint
            if (c in '0'.code..'9'.code) { press(c.toChar().toString()); return@onPreviewKeyEvent true }
            if (e.key == Key.Backspace || e.key == Key.Delete) { press("\b"); return@onPreviewKeyEvent true }
        }
        false
    }, contentAlignment = Alignment.Center) {
        Column(Modifier.clip(RoundedCornerShape(24.dp)).background(pal.card).padding(30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val sub = if (byCode) "The eight numbers you wrote down when this PIN was made" else a.sub
            Text(if (byCode) "Recovery code" else a.title, style = MaterialTheme.typography.headlineMedium)
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodyMedium, color = pal.muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp).width(300.dp))
            Spacer(Modifier.height(18.dp))
            Row(Modifier.offset(x = shake.value.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(need) { i ->
                    Box(Modifier.size(16.dp).clip(CircleShape).background(if (i < pin.length) pal.accent else pal.cardTop).border(1.5.dp, if (wrong > 0 && pin.isEmpty()) pal.danger else pal.outline, CircleShape))
                }
            }
            Spacer(Modifier.height(20.dp))
            val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", if (a.forgot != null) "?" else "", "0", "\b")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                keys.chunked(3).forEachIndexed { r, row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEachIndexed { c, k ->
                            if (k.isEmpty()) Spacer(Modifier.size(56.dp))
                            else TvSurface({ press(k) }, Modifier.size(56.dp), shape = CircleShape, scale = 1.12f, border = false,
                                requester = if (r == 0 && c == 0) first else null, color = pal.cardHi, focusColor = pal.accent) { f ->
                                if (k == "\b") Icon(Icons.AutoMirrored.Rounded.Backspace, "Delete", tint = if (f) pal.onAccent else pal.text, modifier = Modifier.align(Alignment.Center).size(20.dp))
                                else if (k == "?") Text("Forgot", color = if (f) pal.onAccent else pal.muted, style = MaterialTheme.typography.labelMedium, modifier = Modifier.align(Alignment.Center))
                                else Text(k, color = if (f) pal.onAccent else pal.text, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.Center))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("You can also use the number keys on your remote", style = MaterialTheme.typography.bodySmall, color = pal.muted)
        }
    }
}

// ------------------------------------------------------------------ QR codes
@Composable
fun QrCode(text: String, modifier: Modifier = Modifier, dark: Color = Color(0xFF0B1020), light: Color = Color.White) {
    val matrix = remember(text) {
        runCatching { QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 1, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M)) }.getOrNull()
    }
    Canvas(modifier.clip(RoundedCornerShape(12.dp)).background(light)) {
        val m = matrix ?: return@Canvas
        val cell = size.minDimension / m.width
        for (y in 0 until m.height) for (x in 0 until m.width) if (m.get(x, y)) drawRect(dark, Offset(x * cell, y * cell), Size(cell + 0.6f, cell + 0.6f))
    }
}

@Composable
private fun QrDialog(q: QrAsk) {
    val pal = LocalPalette.current
    val ok = remember { FocusRequester() }
    BackHandler { Overlays.qr = null }
    LaunchedEffect(q) { delay(60); runCatching { ok.requestFocus() } }
    Box(Modifier.fillMaxSize().trapFocus().background(pal.scrim.copy(alpha = 0.85f)), contentAlignment = Alignment.Center) {
        Row(Modifier.clip(RoundedCornerShape(24.dp)).background(pal.card).padding(30.dp), verticalAlignment = Alignment.CenterVertically) {
            QrCode(q.url, Modifier.size(190.dp))
            Spacer(Modifier.width(28.dp))
            Column(Modifier.width(300.dp)) {
                Text(q.title, style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(8.dp))
                Text(q.body, style = MaterialTheme.typography.bodyLarge, color = pal.muted)
                Spacer(Modifier.height(10.dp))
                Text(q.url.removePrefix("https://"), style = MaterialTheme.typography.titleLarge, color = pal.accent)
                Spacer(Modifier.height(18.dp))
                TvButton("Done", { Overlays.qr = null }, requester = ok, icon = Icons.Rounded.Check)
            }
        }
    }
}

@Composable
fun InfoNote(text: String, modifier: Modifier = Modifier) {
    val pal = LocalPalette.current
    Row(modifier.clip(RoundedCornerShape(12.dp)).background(pal.info.copy(alpha = 0.12f)).padding(12.dp), verticalAlignment = Alignment.Top) {
        Icon(Icons.Rounded.Info, null, tint = pal.info, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = pal.text.copy(alpha = 0.9f))
    }
}

@Suppress("unused") private fun Modifier.dim(on: Boolean) = graphicsLayer { alpha = if (on) 0.5f else 1f }

/**
 * Keeps the remote's focus inside an overlay until it closes. One that slides away says when it's still [open]:
 * holding on while it leaves would stop the screen behind taking the remote back, and nothing would be selected.
 */
fun Modifier.trapFocus(open: () -> Boolean = { true }): Modifier = this.focusProperties { onExit = { if (open()) cancelFocusChange() } }.focusGroup()
