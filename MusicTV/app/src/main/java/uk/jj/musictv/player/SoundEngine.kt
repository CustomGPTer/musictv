// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import uk.jj.musictv.core.Core
import uk.jj.musictv.engine.SoundChain
import uk.jj.musictv.engine.SoundParams
import uk.jj.musictv.engine.Spectrum
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Runs the app's own equaliser, volume levelling and limiter on the player's samples, whatever the TV's chip offers. */
@OptIn(UnstableApi::class)
class SoundProcessor(val chain: SoundChain) : BaseAudioProcessor() {
    private var work = FloatArray(0)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        chain.configure(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val n = inputBuffer.remaining() / 2; if (n == 0) return
        if (work.size < n) work = FloatArray(n)
        val src = inputBuffer.order(ByteOrder.nativeOrder()).asShortBuffer()
        for (i in 0 until n) work[i] = src.get(i) / 32768f
        chain.process(work, n / inputAudioFormat.channelCount)
        val out = replaceOutputBuffer(n * 2)
        for (i in 0 until n) out.putShort((work[i] * 32767f).toInt().coerceIn(-32768, 32767).toShort())
        inputBuffer.position(inputBuffer.limit())
        out.flip()
    }
}

/**
 * Two jobs. Lip-sync for soundbars: the picture is timed against the sound's clock, so shifting that clock moves
 * the picture. And telling the visualisers which sample is coming out of the speakers right now, because the
 * player works about half a second ahead of what's heard.
 */
@OptIn(UnstableApi::class)
class TimedSink(sink: AudioSink, private val chain: SoundChain) : ForwardingAudioSink(sink) {
    @Volatile private var fedUs = 0L
    @Volatile private var heardUs = 0L
    @Volatile private var heardAt = 0L

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        fedUs = presentationTimeUs
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val p = super.getCurrentPositionUs(sourceEnded)
        if (p == AudioSink.CURRENT_POSITION_NOT_SET) return p
        heardUs = p; heardAt = System.nanoTime()
        return (p - Core.settings.value.audioDelayMs * 1000L).coerceAtLeast(0)
    }

    /** The sample being heard now, as a count from the start of [SoundChain.wave]. */
    fun heardSample(): Long {
        val since = ((System.nanoTime() - heardAt) / 1000).coerceIn(0, 60_000)
        val behind = (fedUs - (heardUs + since)).coerceIn(0, 2_000_000)
        return chain.written - behind * chain.rate / 1_000_000
    }
}

@OptIn(UnstableApi::class)
class MusicRenderers(context: Context, private val chain: SoundChain) : DefaultRenderersFactory(context) {
    var sink: TimedSink? = null; private set
    init { setEnableDecoderFallback(true) }
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
        TimedSink(DefaultAudioSink.Builder(context).setEnableFloatOutput(false).setAudioProcessors(arrayOf(SoundProcessor(chain))).build(), chain).also { sink = it }
}

/** What the visualisers draw from: the sound that's being heard this instant. */
object Viz {
    private val spectrum = Spectrum()
    /** Tests and previews can stand in for the player. */
    @Volatile var fake: ((bars: FloatArray) -> Unit)? = null

    fun bars(out: FloatArray) {
        fake?.let { it(out); return }
        val d = Playback.deck
        if (!d.player.isPlaying) { out.fill(0f); return }
        spectrum.bars(d.chain, d.sink?.heardSample() ?: d.chain.written, out.size, out)
    }

    /** The wave itself, [out].size points over about a fiftieth of a second. */
    fun wave(out: FloatArray) {
        if (fake != null) { for (i in out.indices) out[i] = (kotlin.math.sin(i * 0.12) * kotlin.math.sin(i * 0.031) * 0.6).toFloat(); return }
        val d = Playback.deck; val c = d.chain
        val end = d.sink?.heardSample() ?: c.written; val step = 2; val from = end - out.size.toLong() * step
        if (!d.player.isPlaying || from < 0 || c.written - from > SoundChain.SIZE) { out.fill(0f); return }
        for (i in out.indices) out[i] = c.wave[((from + i * step) and SoundChain.MASK).toInt()]
    }
}

fun soundParams(): SoundParams { val s = Core.settings.value; return SoundParams(s.eq, s.evenVolume, s.night) }
