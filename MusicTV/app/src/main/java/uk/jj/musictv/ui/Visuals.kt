// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.ui

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import uk.jj.musictv.core.Idle
import uk.jj.musictv.data.Visual
import uk.jj.musictv.engine.Track
import uk.jj.musictv.player.Viz
import uk.jj.musictv.ui.theme.LocalLightMotion
import uk.jj.musictv.ui.theme.LocalPalette
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** The playing screen's colours: two bright ones for light and lines, two deep ones for the backdrop. */
data class Tones(val a: Color, val b: Color, val deep: Color, val deep2: Color)

private val tonesCache = object : LinkedHashMap<String, Tones>(32, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Tones>?) = size > 60 }

private fun fromHsv(h: Float, s: Float, v: Float) = Color.hsv((h % 360 + 360) % 360, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f))

/** Works out a cover's colours. Whatever the cover, the backdrop stays dark enough for white words (checked by a test). */
fun tonesOf(b: Bitmap): Tones {
    val p = androidx.palette.graphics.Palette.from(b).maximumColorCount(12).generate()
    val main = p.vibrantSwatch ?: p.lightVibrantSwatch ?: p.darkVibrantSwatch ?: p.dominantSwatch
    val second = listOfNotNull(p.lightVibrantSwatch, p.mutedSwatch, p.darkVibrantSwatch, p.lightMutedSwatch, p.dominantSwatch).firstOrNull { main == null || abs(it.hsl[0] - main.hsl[0]) > 25 } ?: main
    val h1 = main?.hsl?.get(0) ?: 330f; val s1 = main?.hsl?.get(1) ?: 0.1f
    val h2 = second?.hsl?.get(0) ?: (h1 + 40); val s2 = second?.hsl?.get(1) ?: 0.1f
    // A black-and-white cover keeps its greys instead of being painted.
    val grey = s1 < 0.12f
    return Tones(fromHsv(h1, if (grey) 0.06f else max(0.5f, min(s1, 0.75f)), 1f), fromHsv(h2, if (s2 < 0.12f) 0.08f else max(0.4f, min(s2, 0.7f)), 0.95f),
        fromHsv(h1, if (grey) 0.08f else 0.62f, 0.12f), fromHsv(h2, if (s2 < 0.12f) 0.1f else 0.62f, 0.30f))
}

@Composable
fun rememberTones(t: Track?, on: Boolean): Tones {
    val pal = LocalPalette.current; val ctx = LocalContext.current
    val plain = Tones(if (pal.isDark) pal.accent else Color(0xFFFF7FA9), if (pal.isDark) pal.accent2 else Color(0xFFFFC66E), Color(0xFF150A18), Color(0xFF45173B))
    var tones by remember { mutableStateOf(t?.let { synchronized(tonesCache) { tonesCache[it.id] } } ?: plain) }
    LaunchedEffect(t?.id, on, pal.accent) {
        if (t == null || !on) { tones = plain; return@LaunchedEffect }
        synchronized(tonesCache) { tonesCache[t.id] }?.let { tones = it; return@LaunchedEffect }
        val got = withContext(Dispatchers.IO) {
            runCatching { (SingletonImageLoader.get(ctx).execute(ImageRequest.Builder(ctx).data(t.art(120)).size(120).allowHardware(false).build()) as? SuccessResult)?.image?.toBitmap()?.let(::tonesOf) }.getOrNull()
        }
        if (got != null) synchronized(tonesCache) { tonesCache[t.id] = got }
        tones = got ?: plain
    }
    val a by animateColorAsState(tones.a, tween(900), label = "a"); val b by animateColorAsState(tones.b, tween(900), label = "b")
    val c by animateColorAsState(tones.deep, tween(900), label = "c"); val d by animateColorAsState(tones.deep2, tween(900), label = "d")
    return Tones(a, b, c, d)
}

/** Two soft pools of the cover's colour, drifting so slowly you'd never see them move. */
@Composable
fun Backdrop(t: Tones, moving: Boolean, modifier: Modifier = Modifier) {
    var k by remember { mutableFloatStateOf(0f) }
    // Eight small steps a second look the same as sixty here, and leave the TV's chip free.
    if (moving && !Idle.covered) LaunchedEffect(Unit) { while (true) { k = (SystemClock.elapsedRealtime() / 1000.0 % 10_000).toFloat(); delay(120) } }
    Canvas(modifier.fillMaxSize()) {
        drawRect(t.deep)
        val w = size.width; val h = size.height
        val p1 = Offset(w * (0.18f + 0.06f * sin(k / 19f)), h * (0.25f + 0.10f * cos(k / 23f))); val p2 = Offset(w * (0.86f + 0.05f * cos(k / 17f)), h * (0.85f + 0.08f * sin(k / 21f)))
        drawRect(Brush.radialGradient(listOf(t.deep2, Color.Transparent), p1, w * 0.62f))
        drawRect(Brush.radialGradient(listOf(lerp(t.deep2, t.a, 0.10f).copy(alpha = 0.75f), Color.Transparent), p2, w * 0.5f))
    }
}

/**
 * Pictures that follow the real sound. Movement carries the beat, never brightness: nothing on screen
 * flashes, whatever is playing.
 */
@Composable
fun Visualiser(kind: Visual, seed: String, tones: Tones, modifier: Modifier = Modifier, centre: Offset? = null, ring: Float = 0f) {
    val light = LocalLightMotion.current
    val pick = if (kind == Visual.CHANGE) Visual.entries.drop(1).let { it[(seed.hashCode() and 0x7fffffff) % it.size] } else kind
    val st = remember(pick, seed) { VizState(Random(seed.hashCode())) }
    var frame by remember { mutableLongStateOf(0L) }
    if (!Idle.covered) LaunchedEffect(st, light) {
        var last = 0L
        while (true) withFrameNanos { now -> if (!light || now - last > 30_000_000L) { st.step(if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceAtMost(0.1f)); last = now; frame = now } }
    }
    Canvas(modifier.fillMaxSize()) {
        @Suppress("UNUSED_EXPRESSION") frame
        val c = centre ?: Offset(size.width / 2, size.height / 2)
        when (pick) {
            Visual.BARS -> skyline(st, tones); Visual.RING -> halo(st, tones, c, if (ring > 0) ring else size.height * 0.24f); Visual.RIBBON -> ribbons(st, tones)
            Visual.BUBBLES -> lanterns(st, tones); Visual.TUNNEL -> tunnel(st, tones, c); else -> dust(st, tones, c)
        }
    }
}

private const val N = 48

class VizState(rnd: Random) {
    val raw = FloatArray(N); val bar = FloatArray(N); val wave = FloatArray(160); val soft = FloatArray(160)
    var t = 0f; var bass = 0f; var level = 0f; var travel = 0f
    val seeds = FloatArray(400) { rnd.nextFloat() }

    fun step(dt: Float) {
        t += dt
        Viz.bars(raw)
        // Up quickly, down gently: this also keeps any change well below flashing speed.
        for (i in 0 until N) { val k = if (raw[i] > bar[i]) 1 - 0.5f.pow(dt / 0.035f) else 1 - 0.5f.pow(dt / 0.16f); bar[i] += (raw[i].coerceIn(0f, 1f) - bar[i]) * k }
        var b = 0f; for (i in 0 until 6) b += bar[i]; bass += (b / 6 - bass) * min(1f, dt * 7)
        var l = 0f; for (x in bar) l += x; level += (l / N - level) * min(1f, dt * 3)
        travel += dt * (0.05f + level * 0.42f)
        Viz.wave(wave); for (i in wave.indices) soft[i] += (wave[i] - soft[i]) * min(1f, dt * 14)
    }
}

private fun DrawScope.skyline(s: VizState, c: Tones) {
    val base = size.height * 0.70f; val side = size.width * 0.06f; val gap = (size.width - side * 2) / N; val w = gap * 0.62f
    for (i in 0 until N) {
        val h = max(w, s.bar[i] * size.height * 0.52f); val x = side + i * gap + (gap - w) / 2; val col = lerp(c.a, c.b, i / (N - 1f))
        drawRoundRect(Brush.verticalGradient(listOf(col, col.copy(alpha = 0.55f)), base - h, base), Offset(x, base - h), Size(w, h), CornerRadius(w / 2))
        val r = h * 0.36f
        drawRoundRect(Brush.verticalGradient(listOf(col.copy(alpha = 0.22f), Color.Transparent), base + 6, base + 6 + r), Offset(x, base + 6), Size(w, r), CornerRadius(w / 2))
    }
}

private fun DrawScope.halo(s: VizState, c: Tones, o: Offset, r: Float) {
    val n = N * 2; val r0 = r * (1.10f + 0.05f * s.bass)
    drawCircle(Brush.radialGradient(listOf(c.a.copy(alpha = 0.22f), Color.Transparent), o, r * 2.3f), r * 2.3f, o)
    for (i in 0 until n) {
        val v = s.bar[if (i < N) i else n - 1 - i]; val a = (i.toFloat() / n * 2 * PI + PI / 2 + s.t * 0.05).toFloat(); val l = r * (0.05f + v * 0.85f)
        drawLine(lerp(c.a, c.b, abs(i - N) / N.toFloat()), Offset(o.x + cos(a) * r0, o.y + sin(a) * r0), Offset(o.x + cos(a) * (r0 + l), o.y + sin(a) * (r0 + l)), r * 0.036f, StrokeCap.Round)
    }
}

private fun DrawScope.ribbons(s: VizState, c: Tones) {
    val n = s.soft.size
    for (k in 0 until 5) {
        val p = Path(); val amp = size.height * (0.24f - k * 0.02f) * (0.45f + s.level * 1.6f); val mid = size.height * (0.5f + (k - 2) * 0.045f)
        var px = 0f; var py = 0f
        for (i in 0 until n step 4) {
            val u = i / (n - 1f); val env = sin(u * PI).toFloat().pow(0.8f); val x = u * size.width
            val y = mid + env * (s.soft[(i + k * 13) % n] * amp + sin(u * 7f + s.t * (0.5f + k * 0.13f) + k) * size.height * 0.05f * (1 + s.bass * 2))
            if (i == 0) p.moveTo(x, y) else p.quadraticTo(px, py, (px + x) / 2, (py + y) / 2)
            px = x; py = y
        }
        drawPath(p, Brush.horizontalGradient(listOf(c.a.copy(alpha = 0f), lerp(c.a, c.b, k / 4f).copy(alpha = 0.85f - k * 0.12f), c.b.copy(alpha = 0f))), style = Stroke(size.height * (0.012f - k * 0.0012f), cap = StrokeCap.Round))
    }
}

private fun DrawScope.lanterns(s: VizState, c: Tones) {
    for (i in 0 until 22) {
        val band = s.bar[(i * 2) % N]; val sp = 0.010f + s.seeds[i + 100] * 0.014f
        val y = 1.12f - ((s.seeds[i] + s.t * sp) % 1.24f); val x = 0.04f + 0.92f * s.seeds[i + 50] + 0.02f * sin(s.t * 0.4f + i)
        val r = size.height * (0.035f + 0.045f * s.seeds[i + 150] + band * 0.085f); val o = Offset(x * size.width, y * size.height); val col = lerp(c.a, c.b, s.seeds[i + 200])
        drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.50f), col.copy(alpha = 0.16f), Color.Transparent), o, r * 1.7f), r * 1.7f, o)
        drawCircle(col.copy(alpha = 0.6f), r * 0.42f, o)
    }
}

private fun DrawScope.tunnel(s: VizState, c: Tones, o: Offset) {
    val far = size.maxDimension * 0.62f; val n = 13
    for (i in n downTo 0) {
        val z = ((i + s.travel * 5f) % (n + 1)) / (n + 1f); val r = far * z.pow(1.9f); val band = s.bar[(i * 3) % N]
        val wob = Path(); val pts = 120
        for (k in 0..pts) { val a = (k / pts.toFloat() * 2 * PI).toFloat(); val rr = r * (1 + 0.10f * band * (1 - z * 0.75f) * sin(a * 6 + s.t * 0.6f + i)); val x = o.x + cos(a) * rr; val y = o.y + sin(a) * rr; if (k == 0) wob.moveTo(x, y) else wob.lineTo(x, y) }
        drawPath(wob, lerp(c.a, c.b, z).copy(alpha = (z * 1.6f).coerceAtMost(1f) * (1 - z).coerceIn(0f, 1f).pow(0.4f) * 0.85f), style = Stroke(size.height * 0.0035f + size.height * 0.013f * z))
    }
}

private fun DrawScope.dust(s: VizState, c: Tones, o: Offset) {
    for (i in 0 until 130) {
        val z = (s.seeds[i] + s.travel * (0.35f + 0.4f * s.seeds[i + 130])) % 1f; val a = s.seeds[i + 260 - (i / 2)] * 2 * PI.toFloat() + i
        val r = z.pow(1.7f) * size.maxDimension * 0.62f; val p = Offset(o.x + cos(a) * r, o.y + sin(a) * r); val band = s.bar[i % N]; val rad = size.height * (0.0012f + 0.006f * z * (0.6f + band))
        val tail = z * size.height * (0.01f + s.level * 0.12f); val col = lerp(c.a, Color.White, s.seeds[i + 130] * 0.7f)
        drawLine(col.copy(alpha = (z * 1.5f).coerceAtMost(0.9f)), Offset(p.x - cos(a) * tail, p.y - sin(a) * tail), p, rad * 1.8f, StrokeCap.Round)
    }
}
