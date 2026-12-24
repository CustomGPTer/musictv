// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Whose song is it: names, uploads, lyrics and what counts as explicit. */
class NamesTest {
    private fun v(id: String, title: String, by: String, sec: Long = 200) = Track(id, title, by, "UC$id", durationSec = sec, video = true)

    @Test fun aLiveVersionKeepsItsName() {
        fun c(title: String, by: String) = Names.clean(v("x", title, by)).let { it.title to it.artist }
        assertEquals("Fix You - Live in Buenos Aires" to "Coldplay", c("Fix You - Live in Buenos Aires", "Coldplay"))
        assertEquals("Someone Like You - Live at the Royal Albert Hall" to "Adele", c("Someone Like You - Live at the Royal Albert Hall", "Adele"))
        assertEquals("Chasing Cars" to "Snow Patrol", c("Chasing Cars - Official Video", "Snow Patrol"))
        assertEquals("Heroes - 2017 Remaster" to "David Bowie", c("Heroes - 2017 Remaster", "David Bowie"))
        // Names in the title of somebody else's upload are still read.
        assertEquals("Wonderwall" to "Oasis", c("Oasis - Wonderwall (Official Video)", "Some Fan")); assertEquals("Live Forever" to "Oasis", c("Oasis - Live Forever", "Some Fan"))
        assertEquals("Live and Let Die" to "Wings", c("Wings - Live and Let Die", "Some Fan")); assertEquals("Video Games" to "Lana Del Rey", c("Lana Del Rey - Video Games", "Some Fan"))
        assertEquals("Fix You - Live in Madrid" to "Coldplay", c("Coldplay - Fix You - Live in Madrid", "Some Fan"))
        assertEquals("On the artist's own page nobody else is read out of a title", "Hello - Goodbye" to "The Beatles", Names.clean(v("x", "Hello - Goodbye", "The Beatles"), own = true).let { it.title to it.artist })
    }

    @Test fun explicitIsNoticedInTheTitle() {
        for (t in listOf("Rude Song (Explicit)", "Rude Song [Official Video] [Explicit]", "Rude Song - Explicit Version", "Rude Song (Uncensored)")) assertTrue(t, Names.clean(v("x", t, "Ida Verne")).explicit)
        for (t in listOf("Rude Song (Clean)", "Rude Song (Non-Explicit)", "Rude Song (Not Explicit)", "Explicitly Yours")) assertFalse(t, Names.clean(v("x", t, "Ida Verne")).explicit)
        assertTrue("A mark from the site is kept", Names.clean(v("x", "Song", "A").copy(explicit = true)).explicit)
    }

    @Test fun theArtistsOwnUploadWins() {
        fun pick(a: String, t: String, vararg l: Track) = Finder.pickVideo(a, t, l.toList())?.id
        assertEquals("own", pick("The Killers", "Mr Brightside", v("fan", "The Killers - Mr. Brightside (Official Music Video)", "Rock Uploads"), v("own", "Mr Brightside", "The Killers")))
        assertEquals("Channel names run together", "own", pick("Taylor Swift", "Love Story", v("fan", "Taylor Swift - Love Story official", "Swift Fans"), v("own", "Taylor Swift - Love Story", "TaylorSwiftVEVO")))
        assertEquals("official over a stranger's lyrics", "b", pick("Mud", "Tiger Feet", v("a", "Mud - Tiger Feet (Lyrics)", "Words 4 U"), v("b", "Mud - Tiger Feet (Official Video)", "Union Square")))
        assertEquals("own studio over own live", "s", pick("Queen", "Radio Ga Ga", v("l", "Radio Ga Ga (Live at Live Aid)", "Queen Official"), v("s", "Queen - Radio Ga Ga (Official Video)", "Queen Official")))
        assertEquals("A word in the song's own name isn't held against it", "o", pick("Oasis", "Live Forever", v("f", "Oasis - Live Forever", "A Fan"), v("o", "Oasis - Live Forever (Official Video)", "OasisVEVO")))
        for ((a, u) in listOf("The Killers" to "The Cover Room", "The Verve" to "The Piano Channel", "a-ha" to "Aurora Harmony Band")) assertNull("$a isn't $u", pick(a, "Mr Brightside", v("q", "Mr Brightside", u)))
        assertEquals("A label's channel with the band's initials", "l", pick("Rage Against the Machine", "Killing in the Name", v("f", "Rage Against the Machine - Killing in the Name official video", "Metal Hits"), v("l", "Rage Against The Machine - Killing In The Name (Official HD Video)", "RATMVEVO")))
        assertNull("Never karaoke, even with nothing else", pick("Mud", "Tiger Feet", v("a", "Mud - Tiger Feet (Karaoke Version)", "Sing King")))
        assertNull("Nor a retuned copy", pick("Frank Ocean", "Thinkin Bout You", v("a", "Frank Ocean - Thinkin Bout You 639hz", "444Malachi")))
        assertFalse("Fans aren't the band", Finder.isOwn(v("x", "s", "Queen Fans"), "Queen")); assertTrue(Finder.isOwn(v("x", "s", "queenofficial"), "Queen")); assertTrue(Finder.isOwn(v("x", "s", "The Beatles - Topic"), "Beatles"))
        for ((a, u) in listOf("The Verve" to "TheVerveVEVO", "The Killers" to "TheKillersMusic", "Pet Shop Boys" to "PetShopBoys Parlophone", "The The" to "TheTheVEVO", "Muse" to "Muse", "AC/DC" to "AC/DC")) assertTrue("$u is $a", Finder.isOwn(v("x", "s", u), a))
        for ((a, u) in listOf("The Verve" to "The Verve Pipe", "Queen" to "Queensrÿche", "Toto" to "Totofan", "Blondie" to "Blondie Tribute Band UK")) assertFalse("$u isn't $a", Finder.isOwn(v("x", "s", u), a))
    }

    @Test fun lyricsAreForThisSong() {
        val body = """[{"trackName":"Another Tune Entirely","artistName":"Ida Verne","duration":187.0,"instrumental":false,"syncedLyrics":"[00:01.00] wrong","plainLyrics":"wrong"},{"trackName":"Salt","artistName":"Ida Verne","duration":190.0,"instrumental":false,"syncedLyrics":"[00:01.00] salt words","plainLyrics":"salt words"}]"""
        assertEquals("salt words", LyricsSource.choose(body, 187, title = "Salt")!!.plain); assertNull("Better none than another song's", LyricsSource.choose(body, 187, title = "Pepper"))
        assertEquals(2, LyricsSource.sameSong("Don't Stop Me Now", "Dont Stop Me Now")); assertEquals(2, LyricsSource.sameSong("You & Me", "You and Me")); assertEquals(2, LyricsSource.sameSong("Perfect", "Perfect (Acoustic)"))
        assertEquals(1, LyricsSource.sameSong("Umbrella", "Umbrella feat. JAY-Z")); assertEquals(0, LyricsSource.sameSong("Hello", "Hell")); assertEquals(0, LyricsSource.sameSong("One", "Oneness"))
        assertEquals("Names in other alphabets", 2, LyricsSource.sameSong("夜に駆ける", "夜に駆ける")); assertEquals("Names that are only signs", 2, LyricsSource.sameSong("???", "???"))
    }

    @Test fun aHostsNewListKeepsTheGuests() {
        fun t(i: Int) = Track("t$i", "T$i", "A$i")
        var q = Queues.make(listOf(t(0), t(1))); q = Queues.guest(q, 0, t(5), "g1", "Ann"); q = Queues.guest(q, 0, t(6), "g2", "Bob"); q = Queues.vote(q, 0, q.first { it.track.id == "t6" }.uid, "g1", true)
        val n = Queues.keepGuests(q, 0, Queues.make(listOf(t(8), t(9))), 0); assertEquals(listOf("t8", "t6", "t5", "t9"), n.map { it.track.id }); assertEquals(2, n[1].votes.size)
        assertEquals("Songs already played aren't brought back", listOf("t8", "t5"), Queues.keepGuests(q, 1, Queues.make(listOf(t(8))), 0).map { it.track.id })
    }
}
