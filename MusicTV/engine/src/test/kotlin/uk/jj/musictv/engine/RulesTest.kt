// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class RulesTest {
    private fun t(id: String, title: String = id, artist: String = "A$id", sec: Long = 200, video: Boolean = false) = Track(id, title, artist, durationSec = sec, video = video)
    private fun List<QueueItem>.ids() = map { it.track.id }

    // ---------------- queue
    @Test fun guestsGoFirstMostVotesFirstThenInOrder() {
        var q = Queues.make(listOf(t("1"), t("2"), t("3")))
        q = Queues.guest(q, 0, t("g1"), "ann", "Ann"); q = Queues.guest(q, 0, t("g2"), "bob", "Bob")
        assertEquals(listOf("1", "g1", "g2", "2", "3"), q.ids())
        q = Queues.vote(q, 0, q.first { it.track.id == "g2" }.uid, "cat", true)
        assertEquals(listOf("1", "g2", "g1", "2", "3"), q.ids())
        // Asking for a song that's already waiting is a vote, not a second place in the queue.
        q = Queues.guest(q, 0, t("g1"), "cat", "Cat"); q = Queues.guest(q, 0, t("g1"), "dan", "Dan")
        assertEquals(listOf("1", "g1", "g2", "2", "3"), q.ids()); assertEquals(3, q[1].votes.size)
        // Voting twice counts once, and nobody can vote for the host's own songs.
        q = Queues.vote(q, 0, q[1].uid, "dan", true); assertEquals(3, q[1].votes.size)
        q = Queues.vote(q, 0, q[3].uid, "dan", true); assertTrue(q[3].votes.isEmpty())
    }
    @Test fun nothingMovesThePlayingSong() {
        val q = Queues.make((0..9).map { t("$it") })
        assertEquals("4", Queues.shuffle(q, 4)[4].track.id); assertEquals(q.ids().take(5), Queues.shuffle(q, 4).ids().take(5))
        assertEquals(q.ids(), Queues.unshuffle(Queues.shuffle(q, 4), 4).ids())
        assertEquals(q to 4, Queues.remove(q, 4, q[4].uid)); val (r, i) = Queues.remove(q, 4, q[1].uid); assertEquals(3, i); assertEquals("4", r[i].track.id)
        assertEquals(q, Queues.move(q, 4, q[5].uid, -1)); assertEquals("6", Queues.move(q, 4, q[6].uid, -1)[5].track.id); assertEquals(q, Queues.move(q, 4, q[9].uid, 1))
        val (trimmed, at) = Queues.trim(Queues.make((0..200).map { t("$it") }), 150); assertEquals("150", trimmed[at].track.id); assertEquals(60, at)
    }
    @Test fun shuffleKeepsArtistsApart() {
        val q = Queues.make((0 until 12).map { t("$it", artist = "Artist ${it % 3}") })
        val s = Queues.spread(q.shuffled(Random(3))); assertEquals(12, s.size); assertTrue(s.zipWithNext().count { (a, b) -> a.track.artist == b.track.artist } <= 2)
    }

    // ---------------- names and replacements
    @Test fun titlesAreTidied() {
        val c = Names.clean(Track("x", "Queen – Bohemian Rhapsody (Official Video Remastered)", "Queen Official", video = true)); assertEquals("Bohemian Rhapsody", c.title); assertEquals("Queen", c.artist)
        assertEquals("a-ha", Names.clean(Track("x", "a-ha - Take On Me (Official Video) [4K]", "a-ha", video = true)).artist)
        assertEquals("Ed Sheeran", Names.artist("Ed Sheeran - Topic")); assertEquals("AC/DC", Names.clean(Track("x", "Thunderstruck", "AC/DC")).artist)
        assertEquals("Perfect (Live)", Names.clean(Track("x", "Perfect (Live)", "Ed Sheeran")).title)
    }
    @Test fun replacementIsTheSameSongOrNothing() {
        val o = t("old", "Take On Me", "a-ha", 225)
        val good = t("n1", "Take On Me (Official Video)", "a-ha", 244); val exact = t("n2", "a-ha - Take On Me", "a-ha", 226)
        assertEquals("n2", Replace.pick(o, listOf(good, exact, t("k", "Take On Me karaoke", "a-ha", 225)))?.id)
        assertNull(Replace.pick(o, listOf(t("k", "Take On Me (Karaoke)", "Sing King", 225), t("w", "Take It Easy", "Eagles", 225), t("c", "Take On Me", "Weezer", 225), o)))
        assertNull("An hour-long loop isn't the song", Replace.pick(o, listOf(t("l", "Take On Me", "a-ha", 3600))))
    }
    @Test fun videoPickPrefersTheRealOne() {
        val l = listOf(t("lyr", "Take On Me (Lyrics)", "7clouds", 226), t("live", "a-ha - Take On Me (Live 1986)", "a-ha", 260), t("off", "a-ha - Take On Me (Official Video) [4K]", "a-ha", 244), t("cov", "Take On Me cover", "Bob", 200))
        assertEquals("off", Finder.pickVideo("a-ha", "Take On Me", l)?.id)
    }

    // ---------------- lyrics
    @Test fun lyricsFindTheRightLine() {
        val l = LyricsSource.parse("[00:01.50] One\n[00:10.05]Two\n[01:02.123] Three\nnot a line\n[00:05.5] Early")
        assertEquals(listOf(1500L, 5500L, 10_050L, 62_123L), l.map { it.timeMs }); assertEquals("Two", l[2].text)
        assertEquals(-1, LyricsSource.lineAt(l, 0)); assertEquals(0, LyricsSource.lineAt(l, 1500)); assertEquals(2, LyricsSource.lineAt(l, 60_000)); assertEquals(3, LyricsSource.lineAt(l, 999_999)); assertEquals(-1, LyricsSource.lineAt(emptyList(), 5))
    }
    @Test fun lyricsFromAnotherRecordingAreNotTimed() {
        val body = """[{"artistName":"X","duration":200,"instrumental":false,"plainLyrics":"la la","syncedLyrics":"[00:01.00] la la"},{"artistName":"X","duration":310,"plainLyrics":"other","syncedLyrics":"[00:09.00] other"}]"""
        assertEquals(1, LyricsSource.choose(body, 202)!!.synced.size); val far = LyricsSource.choose(body, 240)!!; assertTrue(far.synced.isEmpty()); assertEquals("la la", far.plain)
        assertNull(LyricsSource.choose("""[{"instrumental":true,"duration":200}]""", 200)); assertNull(LyricsSource.choose("[]", 200)); assertNull(LyricsSource.choose("oops", 200))
    }

    // ---------------- mixes and channels
    @Test fun mixesFollowWhatIsPlayedLately() {
        val now = 1_800_000_000_000L; val day = 86_400_000L
        val h = listOf(Heard(t("a", artist = "Fresh"), now - day, 5), Heard(t("b", artist = "Fresh"), now - 2 * day, 3), Heard(t("c", artist = "Old"), now - 200 * day, 9), Heard(t("d", artist = "Mid"), now - 9 * day, 4))
        assertEquals("Fresh", Mixes.topArtists(h, emptyList(), now)[0].first)
        val m = Mixes.plan(h, emptyList(), now = now); assertEquals("daily", m[0].id); assertTrue(m.any { it.name == "Fresh mix" }); assertEquals(m.size, m.map { it.id }.toSet().size)
        assertTrue(Mixes.plan(emptyList(), emptyList(), now = now).isEmpty())
        val w = Mixes.weave(listOf(listOf(t("1"), t("2")), listOf(t("1"), t("3")), emptyList())); assertEquals(setOf("1", "2", "3"), w.map { it.id }.toSet())
    }
    @Test fun channelsAreFullAndDontRepeat() {
        assertEquals(12, Stations.all.size); assertEquals(Stations.all.size, Stations.all.map { it.id }.toSet().size)
        for (s in Stations.all.filter { it.id != "pop" }) { assertTrue("${s.name} has ${s.songs.size}", s.songs.size >= 25); assertEquals("${s.name} repeats a song", s.songs.size, s.songs.toSet().size); assertTrue(s.songs.all { l -> l.split('|').let { it.size == 2 && it.all { x -> x.isNotBlank() } } }) }
        val st = Stations.byId("80s")!!; val heard = ArrayDeque<String>(); val rnd = Random(5)
        repeat(100) { for (x in Stations.choose(st, heard, 2, rnd)) { assertFalse("Repeated too soon: $x", x in heard); heard.addLast(x); while (heard.size > st.songs.size * 0.6) heard.removeFirst() } }
        fun on(m: Int, d: Int) = Stations.ready(Calendar.getInstance().apply { set(2026, m, d) }).any { it.id == "xmas" || it.name == "Christmas" }
        assertTrue(on(Calendar.DECEMBER, 24)); assertTrue(on(Calendar.NOVEMBER, 25)); assertFalse(on(Calendar.DECEMBER, 30)); assertFalse(on(Calendar.JUNE, 1))
    }

    // ---------------- sound
    private fun tone(c: SoundChain, hz: Double, amp: Double, sec: Double): FloatArray { val n = (48_000 * sec).toInt(); val x = FloatArray(n * 2) { i -> (amp * sin(2 * PI * hz * (i / 2) / 48_000)).toFloat() }; var at = 0; while (at < n) { val k = minOf(1024, n - at); val b = x.copyOfRange(at * 2, (at + k) * 2); c.process(b, k); b.copyInto(x, at * 2); at += k }; return x }
    private fun rms(x: FloatArray, lastSec: Double): Double { val k = (48_000 * lastSec * 2).toInt(); return sqrt(x.takeLast(k).sumOf { it.toDouble() * it } / k) }
    private fun db(a: Double) = 20 * log10(a)

    @Test fun flatSoundIsUntouched() { val c = SoundChain().apply { params = SoundParams(even = false); configure(48_000, 2) }; val x = tone(c, 1000.0, 0.5, 0.5); for (i in x.indices step 97) assertEquals(0.5 * sin(2 * PI * 1000 * (i / 2) / 48_000), x[i].toDouble(), 1e-4) }
    @Test fun equaliserLiftsOnlyItsBand() {
        fun level(hz: Double, eq: List<Float>): Double { val c = SoundChain().apply { params = SoundParams(eq, even = false); configure(48_000, 2) }; return db(rms(tone(c, hz, 0.1, 1.0), 0.5) / (0.1 / sqrt(2.0))) }
        assertEquals(6.0, level(40.0, listOf(6f, 0f, 0f, 0f, 0f)), 0.8); assertEquals(0.0, level(3000.0, listOf(6f, 0f, 0f, 0f, 0f)), 0.4); assertEquals(6.0, level(1000.0, listOf(0f, 0f, 6f, 0f, 0f)), 0.5); assertEquals(-9.0, level(16_000.0, listOf(0f, 0f, 0f, 0f, -9f)), 1.2)
    }
    @Test fun evenVolumeBringsSongsTogether() {
        val loud = SoundChain().apply { configure(48_000, 2); newSong(0f) }; val quiet = SoundChain().apply { configure(48_000, 2); newSong(0f) }
        val a = db(rms(tone(loud, 1000.0, 0.7, 40.0), 1.0)); val b = db(rms(tone(quiet, 1000.0, 0.09, 40.0), 1.0))
        assertTrue("Loud and quiet songs end up close: $a and $b", abs(a - b) < 1.5)
        assertFalse(loud.learned.isNaN())
    }
    @Test fun nothingEverClips() { for (night in listOf(false, true)) { val c = SoundChain().apply { params = SoundParams(listOf(9f, 9f, 9f, 9f, 9f), true, night); configure(48_000, 2); newSong(9f) }; val x = tone(c, 60.0, 1.0, 2.0); assertTrue(x.all { abs(it) <= 0.98f }) } }
    @Test fun nightModeNarrowsTheGap() {
        fun gap(night: Boolean): Double { fun l(a: Double): Double { val c = SoundChain().apply { params = SoundParams(even = false, night = night); configure(48_000, 2) }; return db(rms(tone(c, 500.0, a, 2.0), 0.5)) }; return l(0.8) - l(0.02) }
        assertTrue("${gap(true)} against ${gap(false)}", gap(true) < gap(false) - 12)
    }
    @Test fun visualiserSeesTheRightNote() {
        val c = SoundChain().apply { params = SoundParams(even = false); configure(48_000, 2) }
        fun top(hz: Double): Int { tone(c, hz, 0.5, 0.3); val b = Spectrum().bars(c, c.written, 48); return b.indices.maxBy { b[it] } }
        val low = top(80.0); val mid = top(1000.0); val high = top(8000.0); assertTrue("$low $mid $high", low < mid && mid < high)
        assertTrue(Spectrum().bars(SoundChain(), 0, 48).all { it == 0f })
    }

    // ---------------- the shared fix file
    @Test fun onlyAProperlySignedFixIsObeyed() {
        val g = java.security.KeyPairGenerator.getInstance("EC").apply { initialize(java.security.spec.ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val key = java.util.Base64.getEncoder().encodeToString(g.public.encoded)
        assertNull(FixFile.verify("{}", key)); assertNull(FixFile.verify("""{"payload":"{}","sig":"AAAA"}""", key))
        val good = FixFile.sign(FixFile.Fix(engineOrder = listOf("b", "a"), notice = "hi"), g.private); assertEquals(listOf("b", "a"), FixFile.verify(good, key)?.engineOrder)
        val other = java.security.KeyPairGenerator.getInstance("EC").apply { initialize(java.security.spec.ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        assertNull("Signed by somebody else", FixFile.verify(good, java.util.Base64.getEncoder().encodeToString(other.public.encoded)))
    }
    // ---------------- engines taking turns
    private class Fake(override val name: String, val url: String, val calls: ArrayList<String>) : DetailsSource {
        override fun details(id: String): VideoDetails { calls += name; if (url.isEmpty()) throw EngineException(name, "broken"); return VideoDetails(VideoItem(id, id), listOf(StreamOption("https://x.test/$url/${calls.size}", StreamOption.Kind.AUDIO_ONLY)), engine = name) }
    }
    private fun client(code: (String) -> Int) = okhttp3.OkHttpClient.Builder().addInterceptor { c -> okhttp3.Response.Builder().request(c.request()).protocol(okhttp3.Protocol.HTTP_1_1).code(code(c.request().url.toString())).message("").body(okhttp3.ResponseBody.create(null, "")).build() }.build()
    @Test fun aRefusedLinkIsAskedForAgainThenTheNextEngineTakesOver() {
        val calls = ArrayList<String>()
        assertEquals("a", EngineChain(listOf(Fake("a", "a", calls), Fake("b", "b", calls)), client { if (it.endsWith("/1")) 403 else 206 }).details("s").engine); assertEquals(listOf("a", "a"), calls)
        calls.clear(); val ch = EngineChain(listOf(Fake("a", "a", calls), Fake("b", "b", calls)), client { if ("/a/" in it) 403 else 206 }); assertEquals("b", ch.details("s").engine); assertEquals(listOf("a", "a", "b"), calls)
        calls.clear(); assertEquals("Kept, not asked for again", "b", ch.details("s").engine); assertTrue(calls.isEmpty()); ch.details("t"); assertEquals("One odd song doesn't change the order", listOf("a", "a", "b"), calls)
        calls.clear(); assertEquals("Two running, and it waits its turn", "b", ch.details("u").engine); assertEquals(listOf("b"), calls)
        calls.clear(); val one = EngineChain(listOf(Fake("a", "a", calls), Fake("b", "b", calls)), client { 206 }); one.details("s"); one.failed("a", "wouldn't play"); one.invalidate("s"); assertEquals("The player said no: the other one next", "b", one.details("s").engine)
        calls.clear(); assertEquals("b", EngineChain(listOf(Fake("a", "", calls), Fake("b", "b", calls)), client { 206 }).details("s").engine)
        assertTrue(runCatching { EngineChain(listOf(Fake("a", "", calls), Fake("b", "", calls)), client { 206 }).details("s") }.isFailure)
    }
    @Test fun artSizes() { assertTrue(Art.sized("https://lh3.googleusercontent.com/abc=w60-h60-l90-rj", 400).endsWith("abc=w400-h400-l90-rj")); assertEquals("https://i.ytimg.com/vi/x/hqdefault.jpg", Art.sized("https://i.ytimg.com/vi/x/hqdefault.jpg", 400)); assertNotNull(Ids.videoId("https://youtu.be/dQw4w9WgXcQ")) }
}
