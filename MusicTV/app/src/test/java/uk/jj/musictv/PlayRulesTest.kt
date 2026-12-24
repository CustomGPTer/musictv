// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv

import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowSystemClock
import uk.jj.musictv.core.Core
import uk.jj.musictv.core.Party
import uk.jj.musictv.data.LibraryData
import uk.jj.musictv.data.Look
import uk.jj.musictv.data.Profile
import uk.jj.musictv.data.Resume
import uk.jj.musictv.data.Settings
import uk.jj.musictv.engine.Catalogue
import uk.jj.musictv.engine.DetailsSource
import uk.jj.musictv.engine.EngineChain
import uk.jj.musictv.engine.Finder
import uk.jj.musictv.engine.HttpDownloader
import uk.jj.musictv.engine.NewPipeEngine
import uk.jj.musictv.engine.Queues
import uk.jj.musictv.engine.SponsorBlock
import uk.jj.musictv.engine.Station
import uk.jj.musictv.engine.StreamOption
import uk.jj.musictv.engine.Track
import uk.jj.musictv.engine.Tuner
import uk.jj.musictv.engine.VideoDetails
import uk.jj.musictv.engine.VideoItem
import uk.jj.musictv.engine.sha256Hex
import uk.jj.musictv.player.Playback
import uk.jj.musictv.player.Repeat
import uk.jj.musictv.player.SessionPlayer
import java.io.File
import java.time.Duration
import kotlin.math.PI
import kotlin.math.sin

/** What the player must do when several things happen at once: sleep, no internet, parties, Kids, other apps, a change of view while loading. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = TestApp::class)
class PlayRulesTest {
    private val app: android.app.Application get() = androidx.test.core.app.ApplicationProvider.getApplicationContext()
    private val dir = File(System.getProperty("java.io.tmpdir"), "musictvrules").apply { mkdirs() }
    private fun wav(name: String, sec: Int, hz: Double): File {
        val f = File(dir, "$name-$sec.wav"); if (f.exists()) return f
        val n = 48_000 * sec; val b = java.nio.ByteBuffer.allocate(44 + n * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + n * 4).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(2).putInt(48_000).putInt(48_000 * 4).putShort(4).putShort(16).put("data".toByteArray()).putInt(n * 4)
        for (i in 0 until n) { val v = (8000 * sin(2 * PI * hz * i / 48_000)).toInt().toShort(); b.putShort(v).putShort(v) }
        f.writeBytes(b.array()); return f
    }
    private fun song(i: Int, sec: Int = 20) = Track("s$i", "Song $i", "Artist $i", durationSec = sec.toLong(), uri = "file://" + wav("s$i", sec, 200.0 + 60 * i).path)
    private fun web(i: Int, sec: Int = 20) = Track("webvideo%03d".format(i), "Net $i", "Band $i", durationSec = sec.toLong())
    private val now get() = Playback.now.value

    private var server: MockWebServer? = null
    private var broken = false; private var slowMs = 0L; private var picture = false; private val asked = java.util.Collections.synchronizedList(ArrayList<String>())
    private val oldChain = Core.chain; private val oldFinder = Core.finder; private val oldTuner = Core.tuner; private val oldSkips = Core.skips
    private fun field(name: String, v: Any) { Core::class.java.getDeclaredField(name).apply { isAccessible = true }.set(null, v) }

    /** A pretend site: every id plays a tone from a local web server. */
    private fun site(sec: Int = 20) {
        val f = wav("net", sec, 440.0).readBytes()
        val s = MockWebServer().apply { dispatcher = object : Dispatcher() { override fun dispatch(request: RecordedRequest): MockResponse {
            if (broken) return MockResponse().setResponseCode(500)
            val g = request.getHeader("Range")?.let { Regex("bytes=(\\d+)-(\\d*)").find(it) }
            val a = g?.groupValues?.get(1)?.toInt() ?: 0; val b = g?.groupValues?.get(2)?.toIntOrNull() ?: (f.size - 1)
            return MockResponse().setResponseCode(if (g != null) 206 else 200).setHeader("Content-Type", "audio/wav").setHeader("Content-Range", "bytes $a-$b/${f.size}").setBody(okio.Buffer().write(f, a, minOf(b, f.size - 1) - a + 1))
        } }; start() }
        server = s
        field("chain", EngineChain(listOf(object : DetailsSource {
            override val name = "Main engine"
            override fun details(id: String): VideoDetails {
                asked += id; if (slowMs > 0) Thread.sleep(slowMs); if (broken) throw java.net.UnknownHostException("no net"); val u = s.url("/$id").toString()
                return VideoDetails(VideoItem(id, "t", durationSec = sec.toLong()), listOfNotNull(StreamOption(u, StreamOption.Kind.AUDIO_ONLY, "audio/wav", "pcm", bitrate = 128_000), StreamOption(u, StreamOption.Kind.VIDEO_ONLY, "video/mp4", "avc1", height = 360, width = 640, fps = 30).takeIf { picture }), engine = name)
            }
        }), OkHttpClient()))
    }
    /** A finder whose every web request takes [ms] and then fails. */
    private fun deadFinder(ms: Long) {
        val c = OkHttpClient.Builder().addInterceptor { Thread.sleep(ms); throw java.io.IOException("no") }.build()
        Core.finder = Finder(Catalogue(c, "GB"), NewPipeEngine(HttpDownloader(c), "GB")); Core.tuner = Tuner(Core.finder)
    }
    private fun online(on: Boolean) {
        val cm = app.getSystemService(ConnectivityManager::class.java); val c = ShadowNetworkCapabilities.newInstance(); if (on) shadowOf(c).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, c)
    }
    private fun netBack() { broken = false; online(true); val cm = app.getSystemService(ConnectivityManager::class.java); shadowOf(cm).networkCallbacks.forEach { it.onAvailable(cm.activeNetwork!!) } }
    private fun am() = Playback::class.java.getDeclaredMethod("getAm").apply { isAccessible = true }.invoke(Playback) as AudioManager
    private fun focus(c: Int) { Playback::class.java.getDeclaredMethod("focusChanged", Int::class.java).apply { isAccessible = true }.invoke(Playback, c) }

    @Before fun clean() {
        shadowOf(app).declareComponentUnbindable(android.content.ComponentName(app, uk.jj.musictv.player.PlaybackService::class.java))
        online(true); deadFinder(0); field("skips", SponsorBlock(OkHttpClient.Builder().addInterceptor { throw java.io.IOException("no") }.build()))
        Core.profiles.replaceAll(listOf(Profile("main", "Me"))); Core.switchProfile("main")
        Core.settings.replace(Settings(endless = false, tipsShown = true)); Core.library.replaceAll(LibraryData()); Core.unlock(); Party.stop(); Playback.testPosition = null; Playback.stop(); while (now.repeat != Repeat.OFF) Playback.cycleRepeat()
        shadowOf(am()).setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
    }
    @After fun off() {
        Playback.stop(); Party.stop(); server?.shutdown(); field("chain", oldChain); Core.finder = oldFinder; Core.tuner = oldTuner; field("skips", oldSkips)
        Core.profiles.replaceAll(listOf(Profile("main", "Me"))); Core.switchProfile("main")
    }

    /** Quick time: small steps until [until] or [sec] seconds have gone. */
    private fun run(sec: Double, until: () -> Boolean = { false }): Boolean {
        repeat((sec * 20).toInt()) { ShadowSystemClock.advanceBy(Duration.ofMillis(50)); ShadowLooper.idleMainLooper(); Thread.sleep(4); ShadowLooper.idleMainLooper(); if (until()) return true }
        return until()
    }
    /** Real time, for work on other threads. */
    private fun real(ms: Long, until: () -> Boolean = { false }): Boolean { val t = System.currentTimeMillis(); while (System.currentTimeMillis() - t < ms) { ShadowSystemClock.advanceBy(Duration.ofMillis(20)); ShadowLooper.idleMainLooper(); Thread.sleep(10); if (until()) return true }; return until() }
    private fun to(ms: Long) = run(400.0) { Playback.position() >= ms }
    private fun part(from: Double) = Playback.preview(now.copy(parts = listOf(SponsorBlock.Segment("music_offtopic", from, 19.5))))

    @Test fun aChildNeverGetsTheOldListBack() {
        Core.profiles.replaceAll(listOf(Profile("main", "Alex"), Profile("kid", "Robin", kids = true, okSongs = listOf(song(1), song(4))))); Core.switchProfile("kid")
        val list = Queues.make((1..5).map { song(it) })
        Core.library.setResume(Resume(list, 1, 9_000, "Old list")); Playback.toggle(); assertEquals("On to the next one allowed", "s4", now.track!!.id); assertEquals(listOf("s1", "s4"), now.queue.map { it.track.id }); assertEquals("From its start", 0L, Core.library.value.resume.positionMs)
        Playback.stop(); Core.library.setResume(Resume(list, 3, 9_000, "Old list")); Playback.toggle(); assertEquals("s4", now.track!!.id); assertTrue(run(5.0) { Playback.position() >= 9_000 })
        Playback.stop(); Core.library.setResume(Resume(Queues.make(listOf(song(2), song(3))), 0, 0, "Old list")); Playback.toggle(); assertNull("Nothing allowed, nothing plays", now.track)
        Core.library.setResume(Resume(list, 0, 0, "80s Hits", "80s")); Playback.resumeLast(); assertNull("Channels stay shut", now.station)
    }
    @Test fun aLockedProfilesMusicDoesntStart() { Core.library.setResume(Resume(Queues.make(listOf(song(1))), 0, 0, "x")); Core.lock(); Playback.toggle(); assertNull(now.track); Core.unlock() }

    @Test fun theSleepTimerIsFinal() {
        for ((x, look) in listOf(0 to Look.COVER, 2 to Look.COVER, 0 to Look.VIDEO)) {
            Core.settings.update { it.copy(crossfade = x) }; Playback.stop(); Playback.play((1..6).map { song(it) }, look = look); to(14_000)
            Playback.preview(now.copy(sleepAt = Playback.ticks() + 50)); assertTrue("Stops, crossfade $x, $look", run(60.0) { !Playback.active.value }); run(6.0)
            assertFalse("And stays stopped, crossfade $x, $look", Playback.active.value); assertTrue(now.index <= 1); assertEquals("Full volume next time", 1f, Playback.deck.player.volume, 0.01f)
            Playback.toggle(); assertTrue("Plays again when asked", run(5.0) { Playback.active.value })
        }
    }
    @Test fun choosingSomethingDuringTheFadeKeepsItPlaying() {
        Playback.play((1..3).map { song(it) }); to(3_000); Playback.preview(now.copy(sleepAt = Playback.ticks() + 50)); run(3.0); assertTrue(Playback.deck.player.volume < 0.95f)
        Playback.play(listOf(song(5))); run(14.0); assertTrue(Playback.active.value); assertEquals(1f, Playback.deck.player.volume, 0.01f)
    }
    @Test fun afterThisSongHoldsWhenItsEndingIsSkipped() {
        Playback.play((1..3).map { song(it) }); run(3.0) { Playback.active.value }; Playback.sleepAtEnd(); part(8.0); assertTrue(run(30.0) { !Playback.active.value }); run(4.0)
        assertEquals("s1", now.track!!.id); assertFalse(Playback.active.value); assertFalse(now.sleepEnd)
    }
    @Test fun repeatOneHoldsWhenItsEndingIsSkipped() {
        Playback.play((1..3).map { song(it) }); Playback.cycleRepeat(); Playback.cycleRepeat(); assertEquals(Repeat.ONE, now.repeat); run(3.0) { Playback.active.value }; part(8.0); to(7_000)
        assertTrue("Back to its start", run(20.0) { Playback.position() < 3_000 && Playback.active.value }); assertEquals("s1", now.track!!.id)
    }
    @Test fun nothingIsSaidToBeSkippedUnlessItWas() {
        Playback.play(listOf(song(1))); run(3.0) { Playback.active.value }; part(6.0); to(5_800); var said = false; assertTrue("The last song plays out", run(90.0) { said = said || now.note?.startsWith("Skipped") == true; Playback.position() > 9_000 }); assertTrue(Playback.active.value); assertFalse(said)
        Playback.play(listOf(song(1), song(2))); run(3.0) { Playback.active.value }; part(6.0); assertTrue(run(20.0) { now.note?.startsWith("Skipped") == true }); assertEquals("s2", now.track!!.id)
    }

    @Test fun musicOnlyComesBackWithTheInternetIfItWasPlaying() {
        site(); Core.settings.update { it.copy(autoRepair = false) }
        fun drop() { broken = true; online(false); Playback.play(listOf(web(3))); assertTrue(real(8000) { now.error != null }) }
        drop(); assertEquals(Playback.NO_NET, now.error); Playback.pause(); assertEquals("No promise to carry on by itself", Playback.NO_NET_PAUSED, now.error); netBack(); assertFalse("Paused, so silent", real(3500) { Playback.active.value })
        Playback.stop(); drop(); app.sendBroadcast(android.content.Intent(android.content.Intent.ACTION_SCREEN_OFF)); ShadowLooper.idleMainLooper(); netBack(); assertFalse("The TV was switched off", real(3500) { Playback.active.value })
        Playback.stop(); drop(); netBack(); assertTrue("Left waiting, it carries on by itself", real(6000) { Playback.active.value })
    }
    @Test fun carryOnKeepsItsPlaceWithNoInternet() {
        site(200); broken = true; online(false); Core.settings.update { it.copy(autoRepair = false) }
        Playback.resumeLast(Resume(Queues.make(listOf(web(1, 200))), 0, 95_000, "x")); assertEquals("Kept while it loads", 95_000L, Core.library.value.resume.positionMs)
        assertTrue(real(8000) { now.error != null }); Playback.keep(now = true); assertEquals("Kept after it failed", 95_000L, Core.library.value.resume.positionMs)
        netBack(); assertTrue(real(8000) { Playback.active.value }); assertTrue("Carries on from there, not the beginning: ${Playback.position()}", Playback.position() in 95_000..110_000)
    }
    @Test fun pauseWhileItLoadsIsKept() {
        site(); slowMs = 700; Playback.play(listOf(web(1))); run(0.2); assertTrue(now.loading); Playback.pause(); assertFalse("It loads, but waits", real(3000) { Playback.active.value }); assertFalse(now.loading)
        Playback.toggle(); assertTrue(real(3000) { Playback.active.value })
    }
    @Test fun stopFromTheTvThenPlay() {
        Playback.play(listOf(song(1), song(2))); run(3.0) { Playback.active.value }; to(3_000); SessionPlayer(Playback.deck.player).stop(); run(1.0); assertFalse(Playback.active.value); val at = Playback.position(); assertTrue(at >= 3_000)
        Playback.toggle(); assertTrue("Play works", run(5.0) { Playback.active.value }); assertTrue("From where it was", Playback.position() >= at - 200)
        Playback.pause(); Playback.deck.player.stop(); Playback.toggle(); assertTrue("Even when the player itself was stopped", run(5.0) { Playback.active.value }); assertEquals("s1", now.track!!.id)
    }

    @Test fun nextDoesntCutOffALaterChoice() {
        deadFinder(500); val chan = Station("own-x", "Mine", "", 1, songs = listOf("A|B", "C|D", "E|F"), own = true)
        Playback.play(listOf(song(1))); run(5.0) { Playback.deck.player.isPlaying && !now.loading }; Playback.preview(now.copy(station = chan)); Playback.next(); run(0.3); assertTrue(now.loading)
        Playback.play((4..6).map { song(it, 60) }); real(7000); assertEquals("s4", now.track!!.id); assertEquals(0, now.index)
    }
    @Test fun aMixStartsWithRepeatOff() {
        Playback.play(listOf(song(1), song(2))); Playback.cycleRepeat(); assertEquals(Repeat.ALL, now.repeat); Playback.radio(song(3)); assertEquals(Repeat.OFF, now.repeat); assertTrue(Core.settings.value.endless); assertEquals("s3", now.track!!.id)
    }
    @Test fun repeatAllKeepsTheWholeList() {
        val l = (1..100).map { song(1 + it % 3, 4).copy(id = "r$it") }; Playback.play(l); Playback.cycleRepeat(); Playback.jump(now.queue[90].uid); assertEquals(100, now.queue.size); assertEquals(90, now.index)
        Playback.jump(now.queue[99].uid); run(3.0) { Playback.active.value }; Playback.next(); assertEquals("Round to the very first", "r1", now.track!!.id); assertEquals(100, now.queue.size)
    }

    @Test fun theHostsChoiceKeepsTheGuestsWaiting() {
        Party.start(); Playback.play(listOf(song(1), song(2))); Playback.guestAdd(song(4), "g1", "Ann"); Playback.guestAdd(song(5), "g2", "Bob"); Playback.guestVote(now.upcoming[1].uid, "g1", true)
        Playback.play(listOf(song(6), song(3)), from = "Search"); assertEquals("Behind the host's song, most votes first", listOf("s6", "s5", "s4", "s3"), now.queue.map { it.track.id }); assertEquals(0, now.index)
        Party.stop(); Playback.play(listOf(song(6))); assertEquals("Only during a party", 1, now.queue.size)
    }
    @Test fun aGuestStartsAFinishedListAgain() {
        Playback.play(listOf(song(1, 6))); run(3.0) { Playback.active.value }; assertTrue(run(30.0) { !Playback.active.value }); run(1.0); Playback.guestAdd(song(2), "g1", "Sam"); assertTrue(run(5.0) { Playback.active.value }); assertEquals("s2", now.track!!.id)
        Playback.pause(); Playback.guestAdd(song(3), "g1", "Sam"); run(3.0); assertFalse("Paused by the host stays paused", Playback.active.value); assertEquals("s2", now.track!!.id)
    }

    @Test fun anotherAppsSoundIsRespected() {
        shadowOf(am()).setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED); Playback.play(listOf(song(1), song(2))); assertTrue(now.note!!.startsWith("Another app")); assertFalse("Not over the top of it", run(4.0) { Playback.deck.player.isPlaying })
        shadowOf(am()).setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED); Playback.toggle(); assertTrue("Play tries again", run(4.0) { Playback.deck.player.isPlaying })
        focus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT); run(1.0); assertFalse(Playback.active.value); focus(AudioManager.AUDIOFOCUS_GAIN); assertTrue("Back when the other app has finished", run(3.0) { Playback.active.value })
        focus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT); run(0.5); Playback.pause(); focus(AudioManager.AUDIOFOCUS_GAIN); run(3.0); assertFalse("Paused by hand meanwhile: stays paused", Playback.active.value)
    }

    @Test fun videoChosenWhileTheSongLoads() {
        site(); slowMs = 600; Playback.play(listOf(web(1), web(2))); run(0.2); assertTrue(now.loading); Playback.setLook(Look.VIDEO)
        assertTrue("No video, so the song plays", real(9000) { Playback.active.value && !now.loading }); assertEquals(Look.COVER, now.look); assertEquals("webvideo001", now.track!!.id)
    }
    @Suppress("UNCHECKED_CAST")
    @Test fun aVideoFoundWhileTheSongLoadsPlays() {
        site(60); picture = true; slowMs = 400; (Playback::class.java.getDeclaredField("videoIds").apply { isAccessible = true }.get(Playback) as HashMap<String, Track?>)["webvideo001"] = web(50).copy(video = true)
        Playback.play(listOf(web(1), web(2))); run(0.2); Playback.setLook(Look.VIDEO); assertTrue(real(5000) { Playback.deck.playingId == "webvideo050" }); assertTrue("It plays without another press", Playback.deck.player.playWhenReady)
        Playback.stop(); Playback.play(listOf(web(1), web(2))); run(0.2); Playback.setLook(Look.VIDEO); Playback.pause(); assertTrue(real(5000) { Playback.deck.playingId == "webvideo050" }); assertFalse("Paused while it loaded", Playback.deck.player.playWhenReady)
    }
    @Test fun singAlongGoesBackToTheViewBefore() {
        Playback.play((1..3).map { song(it, 6) }, look = Look.LYRICS); run(3.0) { Playback.active.value }; Playback.singNow(song(9, 6)); assertEquals(Look.VIDEO, now.look); assertEquals("s9", now.track!!.id)
        assertTrue(run(40.0) { now.track!!.id == "s2" }); assertEquals("Lyrics again", Look.LYRICS, now.look); assertEquals("And not saved as the way songs open", Look.COVER, Core.settings.value.songLook)
        Playback.singNow(song(9, 6)); Playback.setLook(Look.VISUAL); Playback.next(); assertEquals("One picked by hand stays", Look.VISUAL, now.look)
        Playback.setLook(Look.COVER); Playback.singNow(song(9, 6)); Playback.play(listOf(song(1)), look = Look.VIDEO); assertEquals("A choice made for the next list wins", Look.VIDEO, now.look)
    }
    @Test fun skipsAreForTheUploadThatsPlaying() {
        site(); val urls = java.util.Collections.synchronizedList(ArrayList<String>()); field("skips", SponsorBlock(OkHttpClient.Builder().addInterceptor { urls += it.request().url.toString(); throw java.io.IOException("no") }.build()))
        Core.library.swap("webvideo001", web(77)); Playback.play(listOf(web(1))); assertTrue(real(5000) { Playback.active.value }); real(300)
        assertTrue("Asked about the copy: $urls", urls.any { sha256Hex("webvideo077").take(4) in it }); assertFalse("Not about the one that's gone", urls.any { "/" + sha256Hex("webvideo001").take(4) in it })
    }
    @Test fun onlyThePlaceIsSavedWhileASongPlays() {
        val f = Core.profiles.libraryFile("write-test"); f.parentFile!!.deleteRecursively(); f.parentFile!!.mkdirs(); val lib = uk.jj.musictv.data.Library(app, f)
        fun wait(ok: () -> Boolean) { val t = System.currentTimeMillis(); while (!ok() && System.currentTimeMillis() - t < 4000) Thread.sleep(20); assertTrue(ok()) }
        val q = Queues.make((1..150).map { web(it) }); lib.update { it.copy(songs = (1..300).map { i -> web(i) }) }; lib.setResume(Resume(q, 2, 1_000, "Test")); val place = File(f.parentFile, "place.json"); val list = File(f.parentFile, "resume.json")
        wait { f.exists() && place.exists() && list.exists() }; Thread.sleep(700); val a = f.lastModified(); val b = list.lastModified(); f.setLastModified(a - 60_000); list.setLastModified(b - 60_000); val a0 = f.lastModified(); val b0 = list.lastModified()
        for (i in 2..4) { lib.setResume(Resume(q, 2, i * 10_000L, "Test")); wait { "${i * 10_000}" in place.readText() } }
        Thread.sleep(700); assertEquals("The library file isn't touched", a0, f.lastModified()); assertEquals("Nor the list", b0, list.lastModified()); assertTrue("Only a line: ${place.length()}", place.length() < 200)
        assertEquals("The place comes back", 40_000L, uk.jj.musictv.data.Library(app, f).value.resume.positionMs); assertEquals(150, uk.jj.musictv.data.Library(app, f).value.resume.queue.size)
        lib.setResume(Resume(q, 3, 500, "Test")); wait { "\"index\":3" in place.readText() }; assertEquals(3, uk.jj.musictv.data.Library(app, f).value.resume.index)
        // A library from 1.0.0, with the place inside it.
        lib.close(); Thread.sleep(200); f.parentFile!!.listFiles()!!.forEach { it.delete() }; f.writeText(kotlinx.serialization.json.Json { encodeDefaults = true }.encodeToString(LibraryData.serializer(), LibraryData(songs = listOf(web(1)), resume = Resume(q, 5, 7_000, "Old"))))
        val old = uk.jj.musictv.data.Library(app, f).value; assertEquals(5, old.resume.index); assertEquals(7_000L, old.resume.positionMs); assertEquals(1, old.songs.size); wait { list.exists() }
    }
}
