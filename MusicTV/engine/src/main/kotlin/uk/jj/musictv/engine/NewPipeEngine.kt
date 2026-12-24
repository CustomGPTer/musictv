// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.engine

import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.kiosk.KioskInfo
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.Stream
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream

/** Fast primary engine. Pure Kotlin/Java, so it runs on the TV and in tests alike. */
class NewPipeEngine(downloader: HttpDownloader = HttpDownloader(), country: String = "GB") : DetailsSource {

    override val name = "Main engine"
    private val yt get() = ServiceList.YouTube

    init { setCountry(country, downloader) }

    fun setCountry(code: String, downloader: HttpDownloader? = null) {
        val loc = Localization("en", code)
        if (downloader != null) NewPipe.init(downloader, loc, ContentCountry(code))
        else NewPipe.setupLocalization(loc, ContentCountry(code))
    }

    // ---------- finding music ----------
    private fun filter(k: Find) = when (k) {
        Find.SONGS -> YoutubeSearchQueryHandlerFactory.MUSIC_SONGS
        Find.VIDEOS -> YoutubeSearchQueryHandlerFactory.VIDEOS
        Find.ARTISTS -> YoutubeSearchQueryHandlerFactory.MUSIC_ARTISTS
        Find.ALBUMS -> YoutubeSearchQueryHandlerFactory.MUSIC_ALBUMS
        Find.PLAYLISTS -> YoutubeSearchQueryHandlerFactory.PLAYLISTS
    }

    fun find(query: String, kind: Find): List<Hit> =
        SearchInfo.getInfo(yt, yt.searchQHFactory.fromQuery(query, listOf(filter(kind)), "")).relatedItems.mapNotNull { hit(it, kind == Find.SONGS) }

    fun suggestions(query: String): List<String> = runCatching { yt.suggestionExtractor.suggestionList(query) }.getOrDefault(emptyList())

    /** Songs that go with [videoId] (the site's music mix for it). */
    fun mix(videoId: String): List<Track> =
        PlaylistInfo.getInfo(yt, "https://www.youtube.com/watch?v=$videoId&list=RDAMVM$videoId").relatedItems.mapNotNull { (hit(it) as? Hit.Song)?.t }

    fun playlist(id: String, limit: Int = 1500): TrackList {
        val url = "https://www.youtube.com/playlist?list=$id"
        val info = PlaylistInfo.getInfo(yt, url)
        val all = ArrayList<InfoItem>(info.relatedItems)
        var page = info.nextPage
        while (page != null && all.size < limit) { val more = PlaylistInfo.getMoreItems(yt, url, page); all += more.items; page = more.nextPage; if (more.items.isEmpty()) break }
        return TrackList(info.name ?: "Playlist", Names.artist(info.uploaderName), best(info.thumbnails), all.mapNotNull { (hit(it) as? Hit.Song)?.t }.distinctBy { it.id })
    }

    /** What's popular in music right now. */
    fun trending(): List<Track> {
        val ex = yt.kioskList.getExtractorById("trending_music", null)
        ex.fetchPage()
        return KioskInfo.getInfo(ex).relatedItems.mapNotNull { (hit(it) as? Hit.Song)?.t }
    }

    /** Name, artist and length of one upload; throws when it has gone. */
    fun track(id: String): Track {
        val i = StreamInfo.getInfo(yt, "https://www.youtube.com/watch?v=$id")
        return Track(id, i.name, Names.artist(i.uploaderName), Ids.fromUrlChannel(i.uploaderUrl ?: ""), durationSec = i.duration.coerceAtLeast(0), thumb = best(i.thumbnails), video = !i.uploaderName.endsWith(" - Topic"))
    }

    // ---------- playing ----------
    override fun details(id: String): VideoDetails {
        val info = StreamInfo.getInfo(yt, "https://www.youtube.com/watch?v=$id")
        val live = info.streamType == StreamType.LIVE_STREAM || info.streamType == StreamType.AUDIO_LIVE_STREAM
        val streams = buildList {
            info.videoStreams.filter(::direct).forEach { add(video(it, StreamOption.Kind.MUXED)) }
            info.videoOnlyStreams.filter(::direct).forEach { add(video(it, StreamOption.Kind.VIDEO_ONLY)) }
            info.audioStreams.filter(::direct).forEach { add(audio(it)) }
        }
        if (streams.isEmpty() && info.hlsUrl.isNullOrBlank()) throw EngineException(name, "No playable streams returned")
        return VideoDetails(
            item = VideoItem(id, info.name, info.uploaderName ?: "", Ids.fromUrlChannel(info.uploaderUrl ?: ""), info.duration, info.viewCount, best(info.thumbnails), live),
            streams = streams, hlsUrl = info.hlsUrl ?: "", engine = name,
        )
    }

    private fun direct(s: Stream) = s.isUrl && s.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP

    private fun video(s: VideoStream, kind: StreamOption.Kind) = StreamOption(
        url = s.content, kind = kind, mime = s.format?.mimeType ?: "", codec = s.codec ?: "", height = s.height, width = s.width, fps = s.fps, bitrate = s.bitrate,
        sizeBytes = s.itagItem?.contentLength ?: -1, label = s.getResolution(), hdr = s.getResolution().contains("HDR", true),
    )

    private fun audio(s: AudioStream) = StreamOption(
        url = s.content, kind = StreamOption.Kind.AUDIO_ONLY, mime = s.format?.mimeType ?: "", codec = s.codec ?: "",
        bitrate = if (s.averageBitrate > 0) s.averageBitrate * 1000 else s.bitrate, sizeBytes = s.itagItem?.contentLength ?: -1,
        label = "${if (s.averageBitrate > 0) s.averageBitrate else s.bitrate / 1000} kbps",
        audioLang = s.audioLocale?.toLanguageTag() ?: "", audioTrackName = s.audioTrackName ?: "",
        isOriginalAudio = s.audioTrackType == null || s.audioTrackType?.name == "ORIGINAL",
    )

    // ---------- mapping ----------
    private fun hit(i: InfoItem, song: Boolean = false): Hit? = when (i) {
        is StreamInfoItem -> {
            val id = Ids.videoId(i.url)
            val live = i.streamType == StreamType.LIVE_STREAM || i.streamType == StreamType.AUDIO_LIVE_STREAM
            if (id == null || live || i.isShortFormContent) null
            else Hit.Song(Track(id, i.name, i.uploaderName ?: "", Ids.fromUrlChannel(i.uploaderUrl ?: "").takeIf { it.startsWith("UC") } ?: "",
                durationSec = i.duration.coerceAtLeast(0), thumb = best(i.thumbnails), video = !song && i.uploaderName?.endsWith(" - Topic") != true))
        }
        is ChannelInfoItem -> Hit.Person(Artist(Ids.fromUrlChannel(i.url), i.name, best(i.thumbnails)))
        is PlaylistInfoItem -> Ids.playlistId(i.url)?.let { Hit.Listing(ListRef(it, i.name, i.uploaderName ?: "", best(i.thumbnails), i.streamCount.toInt())) }
        else -> null
    }

    companion object {
        /** Picks the image closest to [target] px high, preferring larger. */
        fun best(images: List<Image>?, target: Int = 480): String {
            if (images.isNullOrEmpty()) return ""
            val known = images.filter { it.height > 0 }
            if (known.isEmpty()) return images.last().url
            return (known.filter { it.height >= target }.minByOrNull { it.height } ?: known.maxBy { it.height }).url
        }
    }
}

/** Anything that can turn a video id into playable streams. */
interface DetailsSource {
    val name: String
    fun details(id: String): VideoDetails
}
