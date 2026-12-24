// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uk.jj.musictv.R
import uk.jj.musictv.ui.theme.Marquee
import kotlin.math.abs
import kotlin.math.sin

private fun phase(p: Float, a: Float, b: Float) = ((p - a) / (b - a)).coerceIn(0f, 1f)
private fun easeOut(t: Float) = 1f - (1f - t) * (1f - t) * (1f - t)
private fun easeInOut(t: Float) = if (t < 0.5f) 4 * t * t * t else 1 - (-2 * t + 2).let { it * it * it } / 2
private fun spring(t: Float): Float { val c = 1.7f; return 1 + (c + 1) * (t - 1) * (t - 1) * (t - 1) + c * (t - 1) * (t - 1) }

/** The short sound under the opening (switched off in Settings, Appearance). */
object Sting {
    fun play(c: Context) {
        runCatching {
            val mp = MediaPlayer.create(c, R.raw.sting, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(), 0) ?: return
            mp.setVolume(0.5f, 0.5f); mp.setOnCompletionListener { it.release() }; mp.start()
        }
    }
}

private val Pink = Color(0xFFFF4F8B); private val Amber = Color(0xFFFFB84D)

/** Music TV's mark: a play sign made of four sound bars. */
@Composable
fun MiniMark(size: Dp) {
    Canvas(Modifier.size(size)) { val w = this.size.width * 0.17f; val gap = this.size.width * 0.085f; val x0 = this.size.width * 0.06f
        listOf(1f, 0.76f, 0.52f, 0.28f).forEachIndexed { i, k -> val h = this.size.height * 0.88f * k; drawRoundRect(lerp(Pink, Amber, i / 3f), Offset(x0 + i * (w + gap), (this.size.height - h) / 2), Size(w, h), CornerRadius(w / 2)) } }
}

/**
 * Two seconds: a row of sound bars fills the screen like a song starting, the outer ones fall away, and the four
 * left standing settle into the play sign while the name comes in beside it. Any button skips it.
 */
@Composable
fun OpeningScreen(light: Boolean, onDone: () -> Unit) {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, tween(if (light) 900 else 2000, easing = LinearEasing)); onDone() }
    OpeningFrame(p.value)
}

@Composable
fun OpeningFrame(p: Float, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxSize().background(Color(0xFF120914))) {
        val d = LocalDensity.current; val wPx = with(d) { maxWidth.toPx() }; val hPx = with(d) { maxHeight.toPx() }
        val bw = hPx * 0.052f; val gap = bw * 1.36f; val mid = Offset(wPx * 0.5f - with(d) { 236.dp.toPx() }, hPx * 0.485f)
        Canvas(Modifier.fillMaxSize()) {
            val glow = easeOut(phase(p, 0.05f, 0.6f))
            drawRect(Brush.radialGradient(listOf(Color(0xFF5A1D46).copy(alpha = 0.95f * glow), Color.Transparent), Offset(size.width * 0.42f, size.height * 0.4f), size.width * 0.6f))
            drawRect(Brush.radialGradient(listOf(Color(0xFF6B3A12).copy(alpha = 0.45f * phase(p, 0.35f, 0.9f)), Color.Transparent), Offset(size.width * 0.75f, size.height * 0.95f), size.width * 0.45f))
            val n = 27; val go = easeInOut(phase(p, 0.36f, 0.68f))
            for (i in 0 until n) {
                val keep = i - 11                                 // bars 11..14 stay
                val wide = (i - (n - 1) / 2f) * (size.width / n) + size.width / 2
                val rise = easeOut(phase(p, 0.02f + abs(i - 13) * 0.010f, 0.24f + abs(i - 13) * 0.010f))
                val beat = 0.25f + 0.75f * abs(sin(i * 0.83f + p * 9f) * sin(i * 0.31f + p * 5.3f + 1))
                val tall = size.height * 0.46f * beat * rise
                if (keep in 0..3) {
                    val h = tall + (hPx * 0.34f * listOf(1f, 0.76f, 0.52f, 0.28f)[keep] - tall) * go; val x = wide + (mid.x + keep * gap - wide) * go; val w = size.width / n * 0.5f + (bw - size.width / n * 0.5f) * go
                    drawRoundRect(lerp(Pink, Amber, keep / 3f), Offset(x - w / 2, mid.y - h / 2), Size(w, h.coerceAtLeast(w)), CornerRadius(w / 2), alpha = rise)
                } else if (go < 1f) {
                    val h = tall * (1 - go); val w = size.width / n * 0.5f
                    drawRoundRect(lerp(Pink, Amber, i / (n - 1f)), Offset(wide - w / 2, mid.y - h / 2 + size.height * 0.12f * go), Size(w, h), CornerRadius(w / 2), alpha = rise * (1 - go) * 0.75f)
                }
            }
        }
        Column(Modifier.offset(x = with(d) { (mid.x + gap * 3 + bw * 1.6f).toDp() }, y = with(d) { (mid.y - hPx * 0.105f).toDp() })) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                "Music".forEachIndexed { i, c -> val t = easeOut(phase(p, 0.55f + i * 0.03f, 0.74f + i * 0.03f)); Text(c.toString(), fontFamily = Marquee, fontWeight = FontWeight.ExtraBold, color = Color(0xFFFBEEF6), fontSize = 62.sp, letterSpacing = (-2).sp, modifier = Modifier.offset(x = (-18 * (1 - t)).dp).alpha(t)) }
                Spacer(Modifier.width(16.dp)); val b = phase(p, 0.76f, 0.93f)
                Box(Modifier.graphicsLayer { val k = if (b <= 0f) 0f else spring(b); scaleX = k; scaleY = k }.clip(RoundedCornerShape(50)).background(Brush.linearGradient(listOf(Pink, Amber))).padding(horizontal = 17.dp, vertical = 1.dp)) { Text("TV", fontFamily = Marquee, fontWeight = FontWeight.ExtraBold, color = Color(0xFF240616), fontSize = 27.sp) }
            }
            val g = easeOut(phase(p, 0.82f, 0.98f))
            Text("Turn it up. Keep it private.", color = Color(0xFFBFA3B8), fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 5.dp).alpha(g))
        }
    }
}
