// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import uk.jj.musictv.core.Backup
import uk.jj.musictv.core.Core
import uk.jj.musictv.core.LinkDevices
import uk.jj.musictv.core.LinkServer
import uk.jj.musictv.core.Party
import uk.jj.musictv.core.Screen
import uk.jj.musictv.data.AppTheme
import uk.jj.musictv.data.IdleView
import uk.jj.musictv.data.Look
import uk.jj.musictv.data.LibraryData
import uk.jj.musictv.data.Pin
import uk.jj.musictv.data.Playlist
import uk.jj.musictv.data.Profile
import uk.jj.musictv.data.Settings
import uk.jj.musictv.engine.Artist
import uk.jj.musictv.engine.Queues
import uk.jj.musictv.engine.StreamOption
import uk.jj.musictv.engine.Track
import uk.jj.musictv.player.Now
import uk.jj.musictv.player.Playback
import uk.jj.musictv.ui.ident
import uk.jj.musictv.ui.shouldDim
import uk.jj.musictv.ui.theme.contrast
import uk.jj.musictv.ui.theme.palette
import uk.jj.musictv.ui.theme.spec
import uk.jj.musictv.ui.tonesOf
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** The parts without a screen: the phone page's server, party rules, backups, Kids, video choice, colours. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = TestApp::class)
class PartsTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val web = OkHttpClient.Builder().proxy(java.net.Proxy.NO_PROXY).followRedirects(false).build()
    private val back = Executors.newCachedThreadPool()

    @Before fun set() { Seed.fill(); Core.profiles.replaceAll(listOf(Profile("main", "Alex"))); Core.switchProfile("main"); Seed.fill(); Core.unlock(); LinkDevices.clear(); Party.stop(); Playback.preview(Now()); LinkServer.testAnswer = null }
    @After fun off() { LinkServer.stop(); Party.stop() }

    /** Asks the TV from another thread while this one stands in for the TV's screen thread. */
    private fun ask(path: String, cookie: String = "", body: String? = null): Triple<Int, String, String> {
        val f = back.submit(Callable { web.newCall(Request.Builder().url("http://127.0.0.1:${LinkServer.port()}$path").apply { if (cookie.isNotEmpty()) header("Cookie", cookie); if (body != null) post(body.toRequestBody("application/json".toMediaType())) }.build()).execute().use { Triple(it.code, it.body!!.string(), it.header("Set-Cookie")?.substringBefore(';') ?: "") } })
        while (!f.isDone) { org.robolectric.shadows.ShadowLooper.idleMainLooper(); Thread.sleep(3) }
        return f.get(10, TimeUnit.SECONDS).also { repeat(3) { org.robolectric.shadows.ShadowLooper.idleMainLooper(); Thread.sleep(3) } }
    }

    @Test fun aPhoneNeedsTheCodeAndTheCodeWorksOnce() {
        LinkServer.start(app); val code = LinkServer.pairCode()
        assertEquals(401, ask("/").first); assertEquals(401, ask("/?p=wrong").first); assertEquals(401, ask("/api/state").first); assertEquals(401, ask("/api/key", body = """{"key":"ok"}""").first)
        val (c, page, key) = ask("/?p=$code"); assertEquals(200, c); assertTrue(page.contains("Add music") && page.contains("Remote")); assertTrue(key.startsWith("mt="))
        assertEquals("Second use", 401, ask("/?p=$code").first); assertEquals(200, ask("/api/state", key).first); assertEquals("Forged key", 401, ask("/api/state", "mt=abc").first)
        assertFalse("Only a hash of the key is kept", LinkDevices.list.value.any { key.substringAfter('=') in it.toString() })
        LinkDevices.clear(); assertEquals("Disconnected", 401, ask("/api/state", key).first)
    }
    @Test fun aPhoneOnlyControlsItsOwnProfile() {
        Core.profiles.add(Profile("two", "Sam")); LinkServer.start(app); val key = ask("/?p=" + LinkServer.pairCode()).third
        Core.switchProfile("two"); assertTrue(ask("/api/state", key).second.contains("linked to Alex")); assertEquals(409, ask("/api/play", key, """{"id":"${Seed.songs[0].id}"}""").first)
        Core.switchProfile("main"); Core.lock(); assertEquals(409, ask("/api/search?q=abc", key).first)
    }
    @Test fun turnedOffMeansOff() { LinkServer.start(app); val key = ask("/?p=" + LinkServer.pairCode()).third; Core.settings.update { it.copy(linkEnabled = false) }; assertEquals(403, ask("/api/state", key).first); assertEquals(403, ask("/?p=" + LinkServer.pairCode()).first) }

    @Test fun aFallenDecoderIsKnownForWhatItIs() {
        fun at(c: String) = IllegalStateException().apply { stackTrace = arrayOf(StackTraceElement(c, "native_flush", "x", 1), StackTraceElement("androidx.media3.exoplayer.Renderer", "flush", "x", 1)) }
        val f = { e: Throwable, c: Int -> uk.jj.musictv.player.isDecoderFault(e, c) }
        assertTrue("Said outright", f(RuntimeException(), 4001)); assertTrue("The whole service went", f(RuntimeException(at("android.media.MediaCodec")), 1000)); assertTrue(f(RuntimeException(at("android.media.AudioTrack")), 1000))
        assertFalse("A song's own trouble", f(RuntimeException(java.io.IOException("403")), 2004)); assertFalse(f(at("java.util.ArrayList"), 1000))
    }

    @Test fun nothingListensUntilItsWanted() {
        LinkServer.stop(); LinkDevices.clear(); val f = LinkServer::class.java.getDeclaredField("wanted").apply { isAccessible = true }; f.setBoolean(LinkServer, false)
        fun open() = runCatching { ask("/").first }.isSuccess
        LinkServer.startIfLinked(app); assertFalse("Nobody has asked for the phone page", open())
        LinkServer.start(app); assertTrue(open()); LinkServer.stop(); assertFalse("Rests while another app is on", open())
        LinkServer.startIfLinked(app); assertTrue("Back as it was", open()); LinkServer.stop(); f.setBoolean(LinkServer, false)
    }

    @Test fun partyGuestsCanOnlyAddAndVote() {
        Playback.preview(Now(queue = Queues.make(Seed.songs), index = 0)); LinkServer.start(app)
        assertEquals("No party, no page", 401, ask("/party?c=x").first)
        Party.start(); assertEquals(401, ask("/party?c=wrong").first)
        val (c, page, ann) = ask("/party?c=${Party.code}"); assertEquals(200, c); assertFalse("No remote for guests", page.contains("Louder")); val bob = ask("/party?c=${Party.code}").third; assertEquals(2, Party.guests.value)
        // Guests' keys open nothing of the host's, and the host's pages stay shut to them.
        for (p in listOf("/api/state", "/api/key", "/api/backup", "/api/remove")) assertEquals(p, 401, ask(p, ann, "{}").first)
        // A song nobody has found can't be slipped in; one that's on the page can be added.
        assertEquals(404, ask("/g/add", ann, """{"id":"madeUpId123"}""").first)
        val state = ask("/g/state", ann).second; assertTrue(state.contains(Seed.songs[1].title))
        assertEquals(200, ask("/g/name", ann, """{"name":"Ann <b>"}""").first); assertEquals(200, ask("/g/add", ann, """{"id":"${Seed.songs[5].id}"}""").first)
        val mine = Playback.now.value.upcoming.first(); assertEquals(Seed.songs[5].id, mine.track.id); assertEquals("Ann <b>", mine.by); assertEquals("The playing song didn't move", Seed.songs[0].id, Playback.now.value.track!!.id)
        assertEquals(200, ask("/g/vote", bob, """{"uid":"${mine.uid}","on":"true"}""").first); assertEquals(2, Playback.now.value.upcoming.first().votes.size)
        // The limit, and a closed queue.
        Core.settings.update { it.copy(guestLimit = 1) }; assertEquals(403, ask("/g/add", ann, """{"id":"${Seed.songs[6].id}"}""").first); Party.locked.value = true; assertEquals(403, ask("/g/add", bob, """{"id":"${Seed.songs[6].id}"}""").first)
        Party.stop(); assertEquals("Signed out when it ends", 401, ask("/g/state", ann).first)
    }
    @Test fun noPartyFromAKidsProfile() { Core.profiles.add(Profile("kid", "Robin", kids = true)); Core.switchProfile("kid"); Party.start(); assertFalse(Party.on.value) }

    @Test fun backupGoesOutAndComesBackWhole() {
        Core.settings.update { it.copy(parentPinHash = Pin.hash("1234")) }; Core.profiles.update("main") { it.copy(pinHash = Pin.hash("9")) }
        val text = Backup.make(); assertFalse("No PINs", text.contains(Pin.hash("1234")) || text.contains(Pin.hash("9"))); assertFalse("No history", text.contains("\"plays\""))
        val songs = Core.library.value.songs; Core.library.replaceAll(LibraryData(songs = listOf(Seed.songs[9])))
        assertTrue(Backup.restore(Backup.read(text)).startsWith("Restored")); assertEquals("What was here stays too", songs.size + 1, Core.library.value.songs.size); assertEquals(2, Core.library.value.playlists.size); assertEquals(1, Core.profiles.list.value.size)
        Backup.restore(Backup.read(text)); assertEquals("Twice adds nothing", songs.size + 1, Core.library.value.songs.size); assertEquals(2, Core.library.value.playlists.size)
        for (bad in listOf("", "{}", "hello", """{"app":"Other","profiles":[]}""")) assertTrue(runCatching { Backup.read(bad) }.isFailure)
        LinkServer.start(app); val key = ask("/?p=" + LinkServer.pairCode()).third; LinkServer.testAnswer = false; assertEquals("The TV said no", 403, ask("/api/backup", key).first); LinkServer.testAnswer = true; assertEquals(200, ask("/api/backup", key).first); assertEquals(404, ask("/api/restore", key, "nonsense").first); assertEquals(200, ask("/api/restore", key, text).first)
    }

    @Test fun aChildPlaysOnlyWhatIsAllowed() {
        val a = Track("1", "Clean", "Ida Verne", "UC2"); val dirty = a.copy(id = "2", explicit = true); val other = a.copy(id = "3", artist = "Else", artistId = "UC9"); val file = a.copy(id = "4", uri = "file:///x")
        val k = Profile("k", "C", kids = true, okArtists = listOf(Artist("UC2", "Ida Verne")))
        assertTrue(k.approves(a)); assertFalse(k.approves(dirty)); assertFalse(k.approves(other)); assertFalse(k.approves(file)); assertTrue(k.copy(okSongs = listOf(dirty)).approves(dirty)); assertTrue(k.copy(okLists = listOf(Playlist(name = "x", tracks = listOf(other)))).approves(other)); assertTrue(Profile("g", "G").approves(dirty))
    }
    @Test fun blockedAndUnwantedStayAway() { Core.library.block("UC2", "Ida Verne"); Core.library.notForMe(Seed.songs[4]); val v = Core.visible(Seed.songs).map { it.id }; assertFalse(Seed.songs[2].id in v); assertFalse(Seed.songs[4].id in v); assertEquals(8, v.size) }
    @Test fun replacingAGoneSongKeepsItsPlace() { val to = Track("new", "Slow Motion Sunday", "Tamsin Okoro"); val i = Core.library.value.playlists[0].tracks.indexOfFirst { it.id == Seed.songs[4].id }; Core.library.acceptReplacement(Seed.songs[4].id, to); assertEquals("new", Core.library.value.playlists[0].tracks[i].id); assertTrue(Core.library.isSaved("new")); assertFalse(Core.library.isSaved(Seed.songs[4].id)) }

    @Test fun videoFitsTheTv() {
        fun s(c: String, h: Int, fps: Int = 30, hdr: Boolean = false) = StreamOption("u$c$h$fps", StreamOption.Kind.VIDEO_ONLY, codec = c, height = h, width = h * 16 / 9, fps = fps, hdr = hdr)
        val l = listOf(s("avc1.4d", 1080), s("avc1.4d", 720), s("vp09.00", 2160), s("vp09.00", 1080), s("vp09.00", 720, 60), s("av01.0", 1080), s("vp09.02", 2160, 60, true))
        val old = Screen.Decoders(av1 = false, vp9 = false, vp9Hdr = false, av1Hdr = false, maxAvc = 1080); val good = Screen.Decoders(av1 = true, vp9 = true, vp9Hdr = false, av1Hdr = false, maxAvc = 2160)
        assertEquals("avc1.4d", Playback.pickVideoFor(l, 1080, old, "auto")!!.codec); assertEquals(1080, Playback.pickVideoFor(l, 1080, good, "auto")!!.height); assertEquals("vp09.00", Playback.pickVideoFor(l, 1080, good, "auto")!!.codec); assertEquals(2160, Playback.pickVideoFor(l, 2160, good, "auto")!!.height)
        assertFalse("HDR is left alone", Playback.pickVideoFor(l, 4320, good, "auto")!!.hdr); assertEquals("avc1.4d", Playback.pickVideoFor(l, 1080, good, "h264")!!.codec); assertNull(Playback.pickVideoFor(emptyList(), 1080, good, "auto"))
    }

    @Test fun restingTheScreen() {
        val n = Now(queue = Queues.make(Seed.songs), index = 0, look = Look.COVER); fun dim(x: Now = n, min: Long = 5, open: Boolean = true, party: Boolean = false, v: IdleView = IdleView.DIM) = shouldDim(min * 60_000, 3, v, x, open, party, true)
        assertTrue(dim()); assertFalse(dim(min = 2)); assertFalse(dim(n.copy(look = Look.VIDEO, hasVideo = true))); assertFalse(dim(n.copy(look = Look.VISUAL))); assertFalse(dim(n.copy(look = Look.LYRICS, lyrics = Seed.lyrics))); assertTrue(dim(n.copy(look = Look.LYRICS))); assertFalse(dim(party = true)); assertFalse(dim(v = IdleView.STAY)); assertTrue(dim(open = false))
    }

    @Test fun everythingCanBeRead() {
        for (t in AppTheme.entries) { val p = palette(spec(t), null); for (bg in listOf(p.bg, p.card, p.cardHi, p.cardTop)) { assertTrue("${t.label} text", contrast(p.text, bg) >= 7f); assertTrue("${t.label} muted ${contrast(p.muted, bg)}", contrast(p.muted, bg) >= 4.3f) }; assertTrue("${t.label} button", contrast(p.onAccent, p.accent) >= 4.4f) }
        for (h in 0..359 step 7) { val (a, b) = ident(h); assertTrue(contrast(androidx.compose.ui.graphics.Color.White, a) >= 4.5f); assertTrue(contrast(androidx.compose.ui.graphics.Color.White, b) >= 4.5f) }
        val white = androidx.compose.ui.graphics.Color.White
        for (i in 0..9) { val b = android.graphics.BitmapFactory.decodeStream(javaClass.classLoader!!.getResourceAsStream("pics/c$i.jpg")); val t = tonesOf(b); assertTrue(contrast(white, t.deep) >= 10f); assertTrue("c$i ${contrast(white, t.deep2)}", contrast(white, t.deep2) >= 6f); assertTrue(contrast(t.a, t.deep) >= 4.5f) }
    }
    @Test fun settingsSurviveAnOlderOrNewerFile() { val j = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; coerceInputValues = true }; val s = j.decodeFromString(Settings.serializer(), """{"crossfade":6,"darkTheme":"NOT_A_THEME","future":1}"""); assertEquals(6, s.crossfade); assertEquals(AppTheme.STAGE, s.darkTheme); assertNotNull(s.eq) }
}
