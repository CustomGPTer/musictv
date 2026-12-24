// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.core

import android.content.Context
import uk.jj.musictv.engine.DetailsSource
import uk.jj.musictv.engine.EngineException
import uk.jj.musictv.engine.StreamOption
import uk.jj.musictv.engine.VideoDetails
import uk.jj.musictv.engine.VideoItem
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest

/**
 * Backup engine: yt-dlp (with its own JavaScript runtime) running on the TV. It is slower to
 * start than the main engine, but it can be updated in place — no new APK — which is what lets
 * Music TV repair itself when the video site changes.
 */
class YtDlpEngine(private val context: Context) : DetailsSource {
    override val name = "Backup engine"

    @Volatile private var ready = false

    @Synchronized fun ensureReady() {
        if (ready) return
        try {
            YoutubeDL.getInstance().init(context)
            ready = true
        } catch (t: Throwable) {
            throw EngineException(name, "Backup engine could not start: ${t.message}", t)
        }
    }

    fun version(): String = runCatching { ensureReady(); YoutubeDL.getInstance().version(context) ?: "" }.getOrDefault("")

    data class UpdateResult(val ok: Boolean, val message: String)

    /** Downloads the newest yt-dlp from its official releases. */
    fun update(): UpdateResult = runCatching {
        ensureReady()
        val st = YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
        UpdateResult(true, "${st?.name ?: "DONE"} · ${version()}")
    }.getOrElse { UpdateResult(false, "Update failed: ${it.message ?: it.javaClass.simpleName}") }

    override fun details(id: String): VideoDetails {
        ensureReady()
        val req = YoutubeDLRequest("https://www.youtube.com/watch?v=$id")
            .addOption("--no-playlist")
            // Give up in good time, so the next idea (a repair, or another copy of the song) gets its turn.
            .addOption("--socket-timeout", "15").addOption("--retries", "2").addOption("--extractor-retries", "1")
        val info = try { YoutubeDL.getInstance().getInfo(req) } catch (t: Throwable) {
            throw EngineException(name, t.message?.lineSequence()?.lastOrNull { it.isNotBlank() } ?: "yt-dlp failed", t)
        }
        val streams = info.formats.orEmpty().mapNotNull { f ->
            val url = f.url ?: return@mapNotNull null
            if (f.manifestUrl != null && (f.ext == "mp4" || f.ext == "webm").not()) return@mapNotNull null
            if (url.contains(".m3u8") || f.formatNote?.contains("storyboard") == true) return@mapNotNull null
            val hasV = !f.vcodec.isNullOrBlank() && f.vcodec != "none"
            val hasA = !f.acodec.isNullOrBlank() && f.acodec != "none"
            if (!hasV && !hasA) return@mapNotNull null
            val kind = when { hasV && hasA -> StreamOption.Kind.MUXED; hasV -> StreamOption.Kind.VIDEO_ONLY; else -> StreamOption.Kind.AUDIO_ONLY }
            val mime = when (f.ext) { "mp4" -> if (hasV) "video/mp4" else "audio/mp4"; "m4a" -> "audio/mp4"; "webm" -> if (hasV) "video/webm" else "audio/webm"; else -> "" }
            StreamOption(
                url = url, kind = kind, mime = mime,
                codec = (if (hasV) f.vcodec else f.acodec) ?: "",
                height = f.height, width = f.width, fps = f.fps,
                bitrate = (if (hasV) f.tbr else f.abr) * 1000,
                sizeBytes = if (f.fileSize > 0) f.fileSize else f.fileSizeApproximate,
                label = if (hasV) "${f.height}p${if (f.fps > 30) f.fps else ""}" else "${f.abr} kbps",
                hdr = f.formatNote?.contains("HDR", true) == true,
                isOriginalAudio = !(f.formatNote ?: "").contains("dubbed", true),
                userAgent = f.httpHeaders?.entries?.firstOrNull { it.key.equals("User-Agent", true) }?.value ?: "",
            )
        }
        if (streams.isEmpty() && info.manifestUrl.isNullOrBlank()) throw EngineException(name, "No streams")
        return VideoDetails(
            item = VideoItem(id = id, title = info.title ?: "", channelName = info.uploader ?: "", channelId = info.uploaderId ?: "", durationSec = info.duration.toLong(), thumbnail = info.thumbnail ?: ""),
            streams = streams,
            hlsUrl = info.manifestUrl?.takeIf { it.contains("m3u8") } ?: "",
            engine = name,
        )
    }
}
