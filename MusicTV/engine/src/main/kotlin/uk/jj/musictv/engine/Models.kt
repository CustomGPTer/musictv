// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.engine

import kotlinx.serialization.Serializable

/** What the video site says about one upload. */
@Serializable
data class VideoItem(
    val id: String,
    val title: String,
    val channelName: String = "",
    val channelId: String = "",
    val durationSec: Long = -1,
    val views: Long = -1,
    val thumbnail: String = "",
    val isLive: Boolean = false,
)

/** One playable/downloadable stream. */
@Serializable
data class StreamOption(
    val url: String,
    val kind: Kind,
    val mime: String = "",
    val codec: String = "",
    val height: Int = 0,
    val width: Int = 0,
    val fps: Int = 0,
    val bitrate: Int = 0,
    val sizeBytes: Long = -1,
    val label: String = "",
    val hdr: Boolean = false,
    val audioLang: String = "",
    val audioTrackName: String = "",
    val isOriginalAudio: Boolean = true,
    /** User agent the stream server expects for this link (blank = the default one). */
    val userAgent: String = "",
) {
    @Serializable enum class Kind { MUXED, VIDEO_ONLY, AUDIO_ONLY }
}

@Serializable
data class VideoDetails(
    val item: VideoItem,
    val streams: List<StreamOption> = emptyList(),
    val hlsUrl: String = "",
    val engine: String = "",
    val fetchedAt: Long = System.currentTimeMillis(),
) {
    val muxed get() = streams.filter { it.kind == StreamOption.Kind.MUXED }
    val videoOnly get() = streams.filter { it.kind == StreamOption.Kind.VIDEO_ONLY }
    val audioOnly get() = streams.filter { it.kind == StreamOption.Kind.AUDIO_ONLY }
    fun bestAudio(): StreamOption? = audioOnly.filter { it.isOriginalAudio }.ifEmpty { audioOnly }.maxByOrNull { it.bitrate }
}

/** A paged list result. [next] is an opaque cursor; null means no more pages. */
data class Paged<T>(val items: List<T>, val next: Any? = null)

/** Thrown when an engine cannot handle a request; the chain moves to the next engine. */
class EngineException(val engine: String, message: String, cause: Throwable? = null) : Exception(message, cause)

object Ids {
    private val vid = Regex("""(?:v=|/shorts/|youtu\.be/|/live/|/embed/|/v/)([A-Za-z0-9_-]{11})""")
    private val list = Regex("""[?&]list=([A-Za-z0-9_-]{10,})""")
    private val chan = Regex("""/channel/(UC[A-Za-z0-9_-]{22})""")

    fun videoId(text: String): String? {
        val t = text.trim()
        if (Regex("^[A-Za-z0-9_-]{11}$").matches(t)) return t
        return vid.find(t)?.groupValues?.get(1)
    }
    fun playlistId(text: String): String? = list.find(text)?.groupValues?.get(1)
    fun channelId(text: String): String? = chan.find(text)?.groupValues?.get(1)
    fun fromUrlChannel(url: String): String = channelId(url) ?: url.substringAfterLast('/').substringBefore('?')
}
