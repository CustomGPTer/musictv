// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.core

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import android.view.Display
import uk.jj.musictv.data.Motion
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * What this TV can do: its real screen size and which video formats its chip decodes in hardware.
 */
object Screen {
    private fun display(c: Context): Display? = c.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)

    /** The panel's real height in pixels (2160 on a 4K TV even when the menus are drawn at 1080p). */
    fun maxHeight(c: Context): Int {
        val d = display(c) ?: return 1080
        val best = d.supportedModes.maxOfOrNull { minOf(it.physicalWidth, it.physicalHeight) } ?: 1080
        return when {
            best >= 2100 -> 2160
            best >= 1400 -> 1440
            best >= 1000 -> 1080
            best >= 700 -> 720
            else -> 480
        }
    }

    data class Decoders(
        val av1: Boolean, val vp9: Boolean, val vp9Hdr: Boolean, val av1Hdr: Boolean, val maxAvc: Int,
        /** Whether a hardware decoder for this kind ("av1", "vp9", "avc") keeps up with this size and frame rate. */
        val keepsUp: (kind: String, width: Int, height: Int, fps: Int) -> Boolean = { _, _, _, _ -> true },
    )

    /** Software decoders: on a TV chip these drop frames on anything above small sizes. */
    fun isSoftwareDecoder(name: String): Boolean {
        val n = name.lowercase()
        return n.startsWith("omx.google.") || n.startsWith("c2.android.") || n.startsWith("c2.google.") || n.contains(".sw.") || n.endsWith(".sw") || n.contains("ffmpeg") || n.contains("libdav1d") || n.contains("libgav1")
    }

    @Volatile private var cached: Decoders? = null

    /**
     * Hardware decoders only: software decoding of VP9/AV1 on a TV stick stutters, so those don't count.
     * Each hardware decoder's own speed limits are kept too, because many TV chips list a format but can
     * only decode it smoothly up to a certain size and frame rate (4K at 30 fps but not 60, say).
     */
    fun decoders(): Decoders {
        cached?.let { return it }
        var av1 = false; var vp9 = false; var vp9Hdr = false; var av1Hdr = false; var maxAvc = 1080
        val caps = HashMap<String, MutableList<MediaCodecInfo.VideoCapabilities>>()
        val points = HashMap<String, MutableList<MediaCodecInfo.VideoCapabilities.PerformancePoint>>()
        runCatching {
            for (info in MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos) {
                if (info.isEncoder) continue
                val hw = (if (Build.VERSION.SDK_INT >= 29) info.isHardwareAccelerated && !info.isSoftwareOnly else true) && !isSoftwareDecoder(info.name)
                if (!hw) continue
                for (type in info.supportedTypes) {
                    val c = runCatching { info.getCapabilitiesForType(type) }.getOrNull() ?: continue
                    val kind = when (type.lowercase()) { "video/av01" -> "av1"; "video/x-vnd.on2.vp9" -> "vp9"; "video/avc" -> "avc"; else -> null } ?: continue
                    c.videoCapabilities?.let { vc ->
                        caps.getOrPut(kind) { mutableListOf() } += vc
                        if (Build.VERSION.SDK_INT >= 29) vc.supportedPerformancePoints?.let { points.getOrPut(kind) { mutableListOf() } += it }
                    }
                    when (kind) {
                        "av1" -> { av1 = true; if (c.profileLevels.any { it.profile == MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10 || it.profile == MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10Plus }) av1Hdr = true }
                        "vp9" -> { vp9 = true; if (c.profileLevels.any { it.profile == MediaCodecInfo.CodecProfileLevel.VP9Profile2HDR || it.profile == MediaCodecInfo.CodecProfileLevel.VP9Profile2HDR10Plus }) vp9Hdr = true }
                        "avc" -> { val h = c.videoCapabilities?.supportedHeights?.upper ?: 1080; maxAvc = maxOf(maxAvc, minOf(h, 2160)) }
                    }
                }
            }
        }
        val keepsUp = { kind: String, width: Int, height: Int, fps: Int -> keepsUpWith(caps[kind].orEmpty(), points[kind].orEmpty(), width, height, fps) }
        return Decoders(av1, vp9, vp9Hdr, av1Hdr, maxAvc, keepsUp).also { cached = it }
    }

    private fun keepsUpWith(caps: List<MediaCodecInfo.VideoCapabilities>, points: List<MediaCodecInfo.VideoCapabilities.PerformancePoint>, width: Int, height: Int, fps: Int): Boolean {
        if (caps.isEmpty() || height <= 0) return true          // nothing known: don't rule anything out
        val h = height; val w = if (width > 0) width else (height * 16 + 8) / 9
        val rate = if (fps > 0) fps else 30
        // Declared performance points are the chip maker's own promise (Android 10+).
        if (Build.VERSION.SDK_INT >= 29 && points.isNotEmpty()) {
            val want = MediaCodecInfo.VideoCapabilities.PerformancePoint(maxOf(w, h), minOf(w, h), rate)
            return points.any { it.covers(want) }
        }
        return caps.any { vc ->
            runCatching {
                (vc.areSizeAndRateSupported(w, h, rate.toDouble()) || vc.areSizeAndRateSupported(h, w, rate.toDouble())) &&
                    // Measured speeds, when the chip publishes them, must reach this frame rate at this size.
                    (runCatching { vc.getAchievableFrameRatesFor(w, h)?.upper }.getOrNull()?.let { it >= rate * 0.9 } ?: true)
            }.getOrDefault(true)
        }
    }

    /** True on slower sticks (little memory or few cores), where lighter animations keep things smooth. */
    fun lowEnd(c: Context): Boolean {
        val am = c.getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        return am.isLowRamDevice || mi.totalMem < 1_700_000_000L || Runtime.getRuntime().availableProcessors() < 4
    }

    fun lightMotion(c: Context, m: Motion) = when (m) { Motion.FULL -> false; Motion.LIGHT -> true; Motion.AUTO -> lowEnd(c) }
}
