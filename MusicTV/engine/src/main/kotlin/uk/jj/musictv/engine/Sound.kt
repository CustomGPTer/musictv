// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** The listener's sound choices. Done in the app itself, so they work the same on every TV back to Android 8. */
data class SoundParams(val eq: List<Float> = FLAT, val even: Boolean = true, val night: Boolean = false) {
    companion object { val FLAT = List(5) { 0f } }
}

/** One filter section (RBJ cookbook), with its own memory per channel. */
class Biquad(channels: Int) {
    private var b0 = 1.0; private var b1 = 0.0; private var b2 = 0.0; private var a1 = 0.0; private var a2 = 0.0
    private val z1 = DoubleArray(channels); private val z2 = DoubleArray(channels)
    fun reset() { z1.fill(0.0); z2.fill(0.0) }
    private fun set(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double) { this.b0 = b0 / a0; this.b1 = b1 / a0; this.b2 = b2 / a0; this.a1 = a1 / a0; this.a2 = a2 / a0 }
    fun peak(rate: Int, f: Double, q: Double, db: Double) {
        val a = 10.0.pow(db / 40); val w = 2 * PI * f / rate; val al = sin(w) / (2 * q); val c = cos(w)
        set(1 + al * a, -2 * c, 1 - al * a, 1 + al / a, -2 * c, 1 - al / a)
    }
    fun shelf(rate: Int, f: Double, db: Double, high: Boolean) {
        val a = 10.0.pow(db / 40); val w = 2 * PI * f / rate; val c = cos(w); val al = sin(w) / 2 * sqrt(2.0); val s = 2 * sqrt(a) * al; val k = if (high) -1 else 1
        set(a * ((a + 1) - k * (a - 1) * c + s), 2.0 * k * a * ((a - 1) - k * (a + 1) * c), a * ((a + 1) - k * (a - 1) * c - s),
            (a + 1) + k * (a - 1) * c + s, -2.0 * k * ((a - 1) + k * (a + 1) * c), (a + 1) + k * (a - 1) * c - s)
    }
    fun highPass(rate: Int, f: Double) { val w = 2 * PI * f / rate; val c = cos(w); val al = sin(w) / sqrt(2.0); set((1 + c) / 2, -(1 + c), (1 + c) / 2, 1 + al, -2 * c, 1 - al) }
    fun run(x: Double, ch: Int): Double { val y = b0 * x + z1[ch]; z1[ch] = b1 * x - a1 * y + z2[ch]; z2[ch] = b2 * x - a2 * y; return y }
}

/**
 * Equaliser, even volume between songs, Night mode and a safety limiter, on the player's own samples.
 * Also keeps the last second or so of sound for the visualisers, so no microphone permission is needed.
 */
class SoundChain {
    @Volatile var params = SoundParams()
    /** Volume correction in dB to start a song with (remembered from last time it played). */
    @Volatile var startGain = 0f
    /** The correction this song has settled on, once enough of it has been heard; NaN until then. */
    @Volatile var learned = Float.NaN; private set

    val wave = FloatArray(SIZE)
    /** How many mono samples have ever been written to [wave]. */
    @Volatile var written = 0L; private set
    @Volatile var rate = 48_000; private set
    private var channels = 2
    private var eq = arrayOf<Biquad>(); private var set: List<Float>? = null
    private var pre = arrayOf<Biquad>()
    private var gainDb = 0.0; private var energy = 0.0; private var count = 0; private var blocks = 0L; private var sum = 0.0
    private var env = 0.0; private var limit = 1.0

    fun configure(rate: Int, channels: Int) {
        this.rate = rate; this.channels = channels
        eq = Array(5) { Biquad(channels) }; set = null
        pre = arrayOf(Biquad(channels).apply { shelf(rate, 1500.0, 4.0, true) }, Biquad(channels).apply { highPass(rate, 40.0) })
        env = 0.0; limit = 1.0
    }

    /** A new song: forget the last one's loudness. */
    fun newSong(start: Float) { startGain = start; learned = Float.NaN; gainDb = start.toDouble(); energy = 0.0; count = 0; blocks = 0; sum = 0.0 }

    /** Works on [frames] of interleaved samples (-1 to 1) in place. */
    fun process(x: FloatArray, frames: Int) {
        val p = params
        if (set !== p.eq) {
            set = p.eq
            BANDS.forEachIndexed { i, f -> val db = p.eq.getOrElse(i) { 0f }.toDouble(); when (i) { 0 -> eq[i].shelf(rate, f, db, false); 4 -> eq[i].shelf(rate, min(f, rate * 0.42), db, true); else -> eq[i].peak(rate, f, 0.9, db) } }
        }
        val useEq = p.eq.any { abs(it) > 0.05f }
        val block = rate / 10
        val attack = 1 - exp(-1.0 / (rate * 0.008)); val release = 1 - exp(-1.0 / (rate * 0.22)); val limRel = 1 - exp(-1.0 / (rate * 0.12))
        var g = if (p.even) 10.0.pow(gainDb / 20) else 1.0
        var w = written
        for (f in 0 until frames) {
            var peak = 0.0; var mono = 0.0; val at = f * channels
            for (c in 0 until channels) {
                var v = x[at + c].toDouble()
                if (p.even) { val k = pre[1].run(pre[0].run(v, c), c); energy += k * k }
                if (useEq) for (b in eq) v = b.run(v, c)
                v *= g
                x[at + c] = v.toFloat(); peak = max(peak, abs(v)); mono += v
            }
            if (p.night) {
                env += (peak - env) * if (peak > env) attack else release
                val over = 20 * log10(max(env, 1e-6)) + 30
                val n = 10.0.pow(((if (over > 0) -over * 0.72 else 0.0) + 11) / 20)
                for (c in 0 until channels) x[at + c] = (x[at + c] * n).toFloat()
                peak *= n; mono *= n
            }
            // Limiter: never past full scale, however much the volume was raised.
            val need = if (peak > CEILING) CEILING / peak else 1.0
            limit = if (need < limit) need else limit + (1 - limit) * limRel
            if (limit > need) limit = need
            for (c in 0 until channels) x[at + c] = (x[at + c] * limit).toFloat()
            wave[(w and MASK).toInt()] = (mono * limit / channels).toFloat(); w++
            if (p.even && ++count >= block) { g = step(block); count = 0 }
        }
        written = w
    }

    /** Every tenth of a second: measure loudness the way broadcasters do and move gently towards the target. */
    private fun step(block: Int): Double {
        val l = -0.691 + 10 * log10(max(energy / block, 1e-10)); val e = energy / block; energy = 0.0
        val mean = if (blocks > 0) -0.691 + 10 * log10(sum / blocks) else l
        if (l > -60 && l > mean - 12) { sum += e; blocks++ }
        if (blocks > 0) {
            val want = (TARGET - (-0.691 + 10 * log10(sum / blocks))).coerceIn(-12.0, 9.0)
            // Quick to turn a loud start down, slow and steady after that so nobody hears it working.
            val speed = if (blocks < 30) (if (want < gainDb) 0.5 else 0.12) else 0.03
            gainDb += (want - gainDb).coerceIn(-speed, speed)
            if (blocks >= 200) learned = want.toFloat()
        }
        return 10.0.pow(gainDb / 20)
    }

    companion object {
        const val SIZE = 1 shl 17; const val MASK = (SIZE - 1).toLong()
        val BANDS = listOf(70.0, 250.0, 1000.0, 3500.0, 10_000.0)
        val BAND_NAMES = listOf("Bass", "Low", "Middle", "Voice", "Treble")
        const val TARGET = -16.0
        private const val CEILING = 0.97
    }
}

/** Turns the sound into bars and a wave for the visualisers. */
class Spectrum(private val n: Int = 2048) {
    private val re = FloatArray(n); private val im = FloatArray(n)
    private val win = FloatArray(n) { (0.5 - 0.5 * cos(2 * PI * it / (n - 1))).toFloat() }

    /** [bars] levels from 0 to 1, bass first, for the sound that ended at sample [end]. */
    fun bars(chain: SoundChain, end: Long, bars: Int, out: FloatArray = FloatArray(bars)): FloatArray {
        val from = end - n
        if (from < 0 || chain.written - from > SoundChain.SIZE) { out.fill(0f); return out }
        for (i in 0 until n) { re[i] = chain.wave[((from + i) and SoundChain.MASK).toInt()] * win[i]; im[i] = 0f }
        fft(re, im)
        val lo = 45.0; val hi = min(14_000.0, chain.rate * 0.45); val hz = chain.rate.toDouble() / n
        for (b in 0 until bars) {
            val a = max(1, (lo * (hi / lo).pow(b.toDouble() / bars) / hz).toInt()); val z = max(a + 1, (lo * (hi / lo).pow((b + 1.0) / bars) / hz).toInt()).coerceAtMost(n / 2)
            var m = 0f
            for (k in a until z) m = max(m, re[k] * re[k] + im[k] * im[k])
            // Higher notes carry less energy, so they get a gentle lift to keep the picture balanced.
            val db = 10 * log10(m.toDouble() / (n * n / 16.0) + 1e-9) + b * 14.0 / bars
            out[b] = ((db + 52) / 50).coerceIn(0.0, 1.0).toFloat()
        }
        return out
    }

    private fun fft(re: FloatArray, im: FloatArray) {
        var j = 0
        for (i in 1 until n) { var bit = n shr 1; while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }; j = j or bit; if (i < j) { val t = re[i]; re[i] = re[j]; re[j] = t } }
        var len = 2
        while (len <= n) {
            val ang = -2 * PI / len; val wr = cos(ang).toFloat(); val wi = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var cr = 1f; var ci = 0f
                for (k in 0 until len / 2) {
                    val a = i + k; val b = a + len / 2
                    val xr = re[b] * cr - im[b] * ci; val xi = re[b] * ci + im[b] * cr
                    re[b] = re[a] - xr; im[b] = im[a] - xi; re[a] += xr; im[a] += xi
                    val t = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = t
                }
                i += len
            }
            len = len shl 1
        }
    }
}
