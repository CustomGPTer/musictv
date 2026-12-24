// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv

import uk.jj.musictv.core.Core
import uk.jj.musictv.data.LibraryData
import uk.jj.musictv.data.Play
import uk.jj.musictv.data.Playlist
import uk.jj.musictv.data.Resume
import uk.jj.musictv.data.Settings
import uk.jj.musictv.engine.Album
import uk.jj.musictv.engine.Artist
import uk.jj.musictv.engine.ListRef
import uk.jj.musictv.engine.LyricLine
import uk.jj.musictv.engine.Lyrics
import uk.jj.musictv.engine.Queues
import uk.jj.musictv.engine.Track
import uk.jj.musictv.ui.Feed

/** Made-up songs by made-up people, for screenshots and tests. */
object Seed {
    val now = System.currentTimeMillis()
    private val names = listOf("Paper Lanterns" to "Marlowe Finch", "Northern Line, Last Train Home" to "The Kestrel Club", "Salt" to "Ida Verne", "Carousel Weather" to "Golden Arcade", "Slow Motion Sunday" to "Tamsin Okoro",
        "Neon Allotment" to "Vesper & Lowe", "Glasshouse" to "The Quiet Hours", "Two Sugars" to "Dockside Social", "Halfway to Whitby" to "Rowan Pike", "Kitchen Disco" to "Bella Marsh")
    val songs: List<Track> = names.mapIndexed { i, (t, a) -> val id = "song$i".padEnd(11, 'x'); Pics.byId[id] = i; Track(id, t, a, "UC$i", if (i % 3 == 0) "Long Way Round" else "", if (i % 3 == 0) "al$i" else "", listOf(214L, 251, 187, 233, 305, 199, 268, 176, 222, 241)[i], video = i % 4 == 1) }
    val artists = songs.mapIndexed { i, t -> Artist(t.artistId, t.artist, Pics.file("c${(i + 4) % 10}.jpg"), "1.2M monthly listeners") }
    val albums = songs.mapIndexed { i, t -> Album("al$i", listOf("Long Way Round", "Copper & Rain", "The Good Room", "Tides", "First Light")[i % 5], t.artist, "${2026 - i % 4}", Pics.file("c${(i + 7) % 10}.jpg")) }
    val charts = listOf("Top 100 songs UK", "Daily top music videos", "Trending 20", "Global top 100").mapIndexed { i, n -> ListRef("ch$i", n, "Updated today", Pics.file("c${i + 2}.jpg")) }
    val lyrics = Lyrics(listOf("Paper lanterns on the water", "Every one a little louder", "You were counting down the summer", "I was counting on the rain", "", "So leave the light on in the hallway", "Leave the kettle on the stove", "I'll be home before the morning", "If the morning ever shows", "Paper lanterns on the water").mapIndexed { i, l -> LyricLine(4_000L + i * 6_000, l) }, "")

    fun fill(change: (Settings) -> Settings = { it }) {
        Core.settings.replace(change(Settings(openingAnimation = false, openingSound = false, askWho = false, tipsShown = true, idleMinutes = 0, weeklyBackup = false)))
        Core.library.update { LibraryData(songs = songs.take(6), playlists = listOf(Playlist("p1", "Saturday kitchen", songs.drop(3)), Playlist("p2", "Long drives", songs.shuffled())), artists = artists.take(6), albums = albums.take(4),
            history = songs.reversed().mapIndexed { i, t -> Play(t, now - i * 7_200_000L, 1 + i % 4) }, resume = Resume(Queues.make(songs), 0, 81_000, "Saturday kitchen", at = now), releases = albums.takeLast(5)) }
        Feed.trending.value = songs.map { it.copy(video = true) }; Feed.charts.value = charts; Feed.because.value = "Salt" to songs.reversed()
    }
}
