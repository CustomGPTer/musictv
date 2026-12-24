// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock
import uk.jj.musictv.core.Core
import uk.jj.musictv.data.LibraryData
import uk.jj.musictv.data.Settings
import uk.jj.musictv.engine.Track
import uk.jj.musictv.player.Playback
import uk.jj.musictv.player.Repeat
import java.io.File
import java.time.Duration
import kotlin.math.PI
import kotlin.math.sin

/** The real players on real sound files: one song running into the next, crossfade, repeats, bad files and the sleep timer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = TestApp::class)
class PlayTest {
    private val dir = File(System.getProperty("java.io.tmpdir"), "musictvsongs").apply { mkdirs() }
    private fun wav(name: String, sec: Int, hz: Double): File {
        val f = File(dir, name); val n = 48_000 * sec; val b = java.nio.ByteBuffer.allocate(44 + n * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + n * 4).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(2).putInt(48_000).putInt(48_000 * 4).putShort(4).putShort(16).put("data".toByteArray()).putInt(n * 4)
        for (i in 0 until n) { val v = (8000 * sin(2 * PI * hz * i / 48_000)).toInt().toShort(); b.putShort(v).putShort(v) }
        f.writeBytes(b.array()); return f
    }
    private fun song(i: Int, sec: Int = 4, album: String = "") = Track("s$i", "Song $i", "Artist $i", album = album, durationSec = sec.toLong(), uri = "file://" + wav("s$i.wav", sec, 200.0 + 60 * i).path)
    private val log = ArrayList<Int>()

    @Before fun clean() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(app).declareComponentUnbindable(android.content.ComponentName(app, uk.jj.musictv.player.PlaybackService::class.java))
        Core.settings.replace(Settings(endless = false, tipsShown = true)); Core.library.replaceAll(LibraryData()); Core.unlock(); Playback.testPosition = null; Playback.stop(); log.clear() }
    @After fun off() { Playback.stop() }

    /** Lets time pass (in small steps) until [until] or [sec] seconds have gone. */
    private fun run(sec: Double, until: () -> Boolean = { false }): Boolean {
        repeat((sec * 20).toInt()) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(50)); ShadowLooper.idleMainLooper(); Thread.sleep(4); ShadowLooper.idleMainLooper()
            val i = Playback.now.value.index; if (log.lastOrNull() != i) log += i
            if (until()) return true
        }
        return until()
    }

    @Test fun songsRunStraightIntoEachOther() {
        val a = Playback.deck.chain.written
        Playback.play(listOf(song(1), song(2), song(3))); assertTrue("Starts", run(10.0) { Playback.active.value })
        run(400.0) { Playback.now.value.index == 2 && !Playback.active.value }
        assertEquals(listOf(0, 1, 2), log.distinct()); assertEquals("Every sample of all three, with nothing added or lost", 3L * 4 * 48_000, Playback.deck.chain.written - a); assertFalse("Stops at the end", Playback.active.value)
        assertEquals("s3", Playback.now.value.track!!.id)
    }
    @Test fun crossfadeUsesBothPlayers() {
        Core.settings.update { it.copy(crossfade = 2) }; val first = Playback.deck
        Playback.play(listOf(song(1, 20), song(2, 20))); assertTrue("It never got to the second song", run(400.0) { Playback.now.value.index == 1 }); assertFalse("The other player has it", first === Playback.deck); run(4.0); assertEquals(1f, Playback.deck.player.volume, 0.01f); assertEquals("The first one is empty again", 0, first.player.mediaItemCount)
    }
    @Test fun noCrossfadeInsideAnAlbum() { Core.settings.update { it.copy(crossfade = 4) }; val first = Playback.deck; Playback.play(listOf(song(1, 6, "Tides"), song(2, 6, "Tides"))); assertTrue(run(400.0) { Playback.now.value.index == 1 }); assertTrue("Same player, joined on", first === Playback.deck) }
    @Test fun changingTheQueueChangesWhatPlaysNext() {
        Playback.play(listOf(song(1, 30), song(2, 4), song(3, 4))); run(3.0); val next = Playback.now.value.upcoming.first(); assertEquals("s2", next.track.id); Playback.removeFromQueue(next.uid); assertTrue(run(400.0) { Playback.now.value.index == 1 }); assertEquals("s3", Playback.now.value.track!!.id)
    }
    @Test fun repeatOneAndAll() {
        Playback.play(listOf(song(1), song(2))); Playback.cycleRepeat(); assertEquals(Repeat.ALL, Playback.now.value.repeat); run(400.0) { log.count { it == 0 } >= 2 }; assertEquals("Round again", listOf(0, 1, 0), log.take(3))
        Playback.cycleRepeat(); val at = Playback.now.value.index; run(12.0); assertEquals("Stays on one", at, Playback.now.value.index); assertTrue(Playback.active.value)
    }
    @Test fun aBadFileIsPassedOver() {
        val bad = Track("bad", "Broken", "X", durationSec = 4, uri = "file://" + File(dir, "bad.mp3").apply { writeText("not music") }.path)
        Playback.play(listOf(song(1), bad, song(3))); assertTrue("Gets to the third", run(400.0) { Playback.now.value.track?.id == "s3" && Playback.active.value })
        Playback.play(listOf(bad)); run(8.0); assertNotNull("Alone, it says why", Playback.now.value.error); assertFalse(Playback.active.value)
    }
    @Test fun sleepAfterThisSong() { Playback.play(listOf(song(1, 6), song(2, 6))); run(1.0); Playback.sleepAtEnd(); run(400.0) { !Playback.active.value }; run(3.0); assertFalse(Playback.active.value); assertEquals(0, Playback.now.value.index); assertFalse(Playback.now.value.sleepEnd) }
    @Test fun historyAndPlaceAreKept() { Playback.play(listOf(song(1, 20), song(2, 20)), from = "Test"); run(400.0) { Playback.now.value.index == 1 }; Playback.pause(); assertTrue(Core.library.value.history.any { it.track.id == "s1" }); assertEquals("Test", Core.library.value.resume.from); assertEquals("s2", Core.library.value.resume.queue[Core.library.value.resume.index].track.id) }
    @Test fun theSleepTimerFadesOut() { Playback.play((1..9).map { song(it, 30) }); Playback.cycleRepeat(); run(1.0); Playback.sleepIn(1); assertTrue(run(400.0) { !Playback.active.value }); assertEquals("Ready to play at full volume again", 1f, Playback.deck.player.volume, 0.01f); Playback.resume(); assertTrue(run(5.0) { Playback.active.value }) }
    @Test fun askingAfterHoursWithNoAnswerStops() {
        Core.settings.update { it.copy(stillHours = 2) }; Playback.play((1..3).map { song(it, 30) }); Playback.cycleRepeat(); run(1.0); uk.jj.musictv.core.Idle.wake(); ShadowSystemClock.advanceBy(Duration.ofHours(2)); assertTrue("Asks", run(400.0) { uk.jj.musictv.core.Idle.asking })
        assertTrue("Any button keeps it going, and does nothing else", uk.jj.musictv.core.Idle.wake()); run(5.0); assertFalse(uk.jj.musictv.core.Idle.asking); assertTrue(Playback.active.value)
        ShadowSystemClock.advanceBy(Duration.ofHours(2)); assertTrue(run(400.0) { uk.jj.musictv.core.Idle.asking }); assertTrue("Then stops", run(400.0) { !Playback.active.value })
    }
    @Test fun historyCanBePaused() { Core.settings.update { it.copy(historyPaused = true) }; Playback.play(listOf(song(1, 8), song(2, 8))); run(400.0) { Playback.now.value.index == 1 }; Playback.pause(); assertTrue(Core.library.value.history.isEmpty()); assertTrue(Core.library.value.resume.queue.isEmpty()) }
}
