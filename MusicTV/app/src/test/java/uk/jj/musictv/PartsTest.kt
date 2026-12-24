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

    // ------------------------------------------------------------------ the phone page under pressure
    /** Several requests at once, answered while the TV's own thread keeps turning. */
    private fun together(n: Int, f: (Int) -> Pair<String, Pair<String, String?>>): List<Int> {
        val l = (0 until n).map { i -> val (path, r) = f(i); back.submit(Callable { web.newCall(Request.Builder().url("http://127.0.0.1:${LinkServer.port()}$path").header("Cookie", r.first).apply { r.second?.let { post(it.toRequestBody("application/json".toMediaType())) } }.build()).execute().use { it.code } }) }
        Thread.sleep(500); while (l.any { !it.isDone }) { org.robolectric.shadows.ShadowLooper.idleMainLooper(); Thread.sleep(3) }; return l.map { it.get() }
    }
    @Test fun silentPhonesDontHoldUpTheRest() {
        LinkServer.start(app); val key = ask("/?p=" + LinkServer.pairCode()).third; val idle = (1..40).map { java.net.Socket("127.0.0.1", LinkServer.port()) }; Thread.sleep(200)
        val t = System.currentTimeMillis(); assertEquals(200, ask("/api/state", key).first); val took = System.currentTimeMillis() - t; assertTrue("Took $took ms with 40 silent connections", took < 1500)
        Thread.sleep(2300); assertEquals("And they're let go", -1, idle[0].apply { soTimeout = 1500 }.getInputStream().read()); idle.forEach { it.close() }
    }
    @Test fun aPhoneIsForgottenAfterThirtyDays() {
        LinkServer.start(app); val (_, _, key) = ask("/?p=" + LinkServer.pairCode()); val d = LinkDevices.list.value[0]; val day = 86_400_000L; val now = System.currentTimeMillis()
        fun aged(added: Long, seen: Long) { LinkDevices.clear(); LinkDevices.add(d.copy(addedAt = now - added * day, lastSeen = if (seen < 0) 0 else now - seen * day)) }
        aged(29, -1); assertEquals(200, ask("/api/state", key).first); assertTrue("Using it starts the 30 days again", LinkDevices.list.value[0].lastSeen >= now)
        aged(400, 3); assertEquals("Used three days ago", 200, ask("/", key).first); aged(400, 31); assertEquals(401, ask("/api/state", key).first); assertTrue("And it's off the list", LinkDevices.list.value.isEmpty())
        aged(31, -1); assertEquals(401, ask("/", key).first)
    }
    @Test fun aPhonesButtonsStopWithTheRest() {
        LinkServer.start(app); val key = ask("/?p=" + LinkServer.pairCode()).third; Playback.preview(Now(queue = Queues.make(Seed.songs), index = 2)); val next = """{"key":"next"}"""
        Core.lock(); assertEquals("Locked", 409, ask("/api/key", key, next).first); Core.unlock(); Core.profiles.add(Profile("two", "Sam")); Core.switchProfile("two"); assertEquals("Somebody else's turn", 409, ask("/api/key", key, next).first); assertEquals(2, Playback.now.value.index)
        Core.switchProfile("main"); assertEquals(200, ask("/api/key", key, next).first)
    }
    @Test fun onlyGuestsWakeTheScreen() {
        LinkServer.start(app); Party.start(); uk.jj.musictv.core.Idle.dim = true; assertEquals(401, ask("/g/add", "", """{"id":"x"}""").first); assertTrue("A stranger can't", uk.jj.musictv.core.Idle.dim)
        val g = ask("/party?c=${Party.code}").third; ask("/g/vote", g, """{"uid":"1"}"""); assertFalse("A guest can", uk.jj.musictv.core.Idle.dim)
    }
    @Test fun quickTapsDontBeatTheLimit() {
        Playback.preview(Now(queue = Queues.make(Seed.songs.take(1)), index = 0)); LinkServer.start(app); Party.start(); val g = ask("/party?c=${Party.code}").third; Core.settings.update { it.copy(guestLimit = 2) }
        LinkServer::class.java.getDeclaredMethod("learn", List::class.java).apply { isAccessible = true }.invoke(LinkServer, Seed.songs)
        val codes = together(6) { "/g/add" to (g to """{"id":"${Seed.songs[it + 3].id}"}""") }; assertEquals("$codes", 2, codes.count { it == 200 }); assertEquals(4, codes.count { it == 403 }); assertEquals(2, Playback.now.value.upcoming.count { it.guest.isNotEmpty() })
    }

    // ------------------------------------------------------------------ backups
    @Test fun aNewTvTakesOnTheOldOnesSettings() {
        Core.settings.update { it.copy(darkTheme = AppTheme.OCEAN, crossfade = 6, parentPinHash = Pin.hash("1234"), parentCodeHash = "x") }; Core.profiles.update("main") { it.copy(name = "Jon", colour = 3, pinCodeHash = "y") }; val text = Backup.make(); assertFalse("No recovery codes either", text.contains("\"x\"") || text.contains("\"y\"")); val b = Backup.read(text)
        fun fresh() { Core.settings.replace(Settings(parentPinHash = Pin.hash("9999"))); Core.profiles.replaceAll(listOf(Profile("main", "Me"))); Core.library.replaceAll(LibraryData()) }
        fresh(); Backup.restore(b); assertEquals("Only songs unless asked", AppTheme.STAGE, Core.settings.value.darkTheme); assertEquals("The new TV's empty profile takes the name", "Jon", Core.profiles.current.name); assertEquals(3, Core.profiles.current.colour)
        fresh(); assertTrue(Backup.restore(b, settings = true).endsWith("and your settings.")); assertEquals(AppTheme.OCEAN, Core.settings.value.darkTheme); assertEquals(6, Core.settings.value.crossfade); assertEquals("This TV's own PIN stays", Pin.hash("9999"), Core.settings.value.parentPinHash)
        fresh(); Core.library.save(Seed.songs[0]); Backup.restore(b); assertEquals("A profile that's in use keeps its name", "Me", Core.profiles.current.name)
    }
    @Test fun backupsYouMakeAreNeverTidiedAway() {
        val dir = java.io.File(app.getExternalFilesDir(null), "Backups").apply { deleteRecursively(); mkdirs() }; val mine = (1..6).map { "Music TV backup 2026-01-0$it 10-00.json" }; val auto = (1..6).map { "Music TV backup 2026-02-0$it 03-00 weekly.json" }; (mine + auto).forEach { java.io.File(dir, it).writeText("{}") }
        Backup.rotate(app, 4); val left = dir.list()!!.toList(); assertTrue(left.containsAll(mine)); assertEquals(auto.takeLast(4), left.filter { "weekly" in it }.sorted()); assertTrue(Backup.isWeekly("Music TV backup 2026-02-01 03-00 weekly (2).json")); dir.deleteRecursively()
    }

    @Test fun albumSongsGetTheirArtistsBack() {
        val f = Core.profiles.libraryFile("names-test"); f.parentFile!!.deleteRecursively(); f.parentFile!!.mkdirs(); val lost = Track("a1", "Fate", "941m\u00a0plays", "", "The Album", "MPREx"); val fine = Track("a2", "Salt", "Ida Verne", "UC2")
        f.writeText(kotlinx.serialization.json.Json { encodeDefaults = true }.encodeToString(LibraryData.serializer(), LibraryData(songs = listOf(lost, fine), playlists = listOf(Playlist("p", "P", listOf(lost))), history = listOf(uk.jj.musictv.data.Play(lost, 1)))))
        val lib = uk.jj.musictv.data.Library(app, f); assertEquals(listOf("", "Ida Verne"), lib.value.songs.map { it.artist }); assertEquals(listOf("MPREx"), lib.nameless().map { it.id })
        lib.nameFrom(listOf(lost.copy(artist = "Taylor Swift", artistId = "UC9"))); assertEquals("Taylor Swift", lib.value.songs[0].artist); assertEquals("UC9", lib.value.playlists[0].tracks[0].artistId); assertEquals("Taylor Swift", lib.value.history[0].track.artist); assertTrue(lib.nameless().isEmpty())
        for (n in listOf("50 Cent", "10cc", "1000 Plays Band", "Plays")) assertFalse(n, uk.jj.musictv.engine.Names.isCount(n)); lib.close()
    }
    @Suppress("UNCHECKED_CAST")
    @Test fun aClearedCoverIsTakenFromTheSongAgain() {
        val c = uk.jj.musictv.core.Files; val song = java.io.File(app.filesDir, "a.mp3").apply { writeText("x") }; val uri = android.net.Uri.fromFile(song); val tags = c::class.java.getDeclaredField("tags").apply { isAccessible = true }.get(c) as HashMap<String, Any>
        val kind = Class.forName("uk.jj.musictv.core.Files\$Tags"); val make = kind.declaredConstructors.first { it.parameterCount == 5 }.apply { isAccessible = true }; val there = java.io.File(app.cacheDir, "kept.jpg").apply { writeText("x") }
        val read = c::class.java.declaredMethods.first { it.name == "track" }.apply { isAccessible = true }; var opened = 0; val open: (android.media.MediaMetadataRetriever) -> Unit = { opened++ }
        tags["k|1"] = make.newInstance("T", "A", "B", 9L, android.net.Uri.fromFile(there).toString()); assertEquals("T", (read.invoke(c, uri, "k", 1L, "a", open) as Track).title); assertEquals("Its cover is still there: nothing to read", 0, opened)
        there.delete(); val t = read.invoke(c, uri, "k", 1L, "a", open) as Track; assertEquals("Read again", 1, opened); assertFalse("No picture that isn't there", t.thumb.isNotBlank() && !java.io.File(android.net.Uri.parse(t.thumb).path!!).exists())
    }

    // ------------------------------------------------------------------ Kids, by whose page a song is on
    @Test fun aNameInATitleOpensNothing() {
        val k = Profile("k", "C", kids = true, okArtists = listOf(Artist("UC2", "Ida Verne")))
        assertFalse("A stranger's upload", k.approves(uk.jj.musictv.engine.Names.clean(Track("y", "Ida Verne - something else", "RandomUploads99", "UCrandom", video = true)))); assertFalse("No page at all", k.approves(Track("y", "Song", "Ida Verne")))
        assertTrue(k.approves(Track("y", "Song", "Ida Verne, Somebody", "UC2"))); assertFalse("Explicit only in its title", k.approves(uk.jj.musictv.engine.Names.clean(Track("z", "Rude song (Explicit)", "Ida Verne", "UC2", video = true))))
        val rude = Track("r", "Rude", "Else", "UC9", explicit = true); val l = k.copy(okLists = listOf(Playlist(name = "Car", tracks = listOf(rude, Track("s", "Sweet", "Else", "UC9"))))); assertFalse("Not by way of a playlist", l.approves(rude)); assertTrue(l.approves(Track("s", "Sweet", "Else", "UC9"))); assertTrue("One by one", l.copy(okSongs = listOf(rude)).approves(rude))
    }

    @Test fun lightThemesReadAsWellAsDarkOnes() {
        for (t in AppTheme.entries.filter { !it.dark }) for (a in uk.jj.musictv.data.Accent.entries) {
            val p = palette(spec(t), uk.jj.musictv.ui.theme.accentOverride(a, false))
            for ((n, c) in listOf("accent" to p.accent, "second accent" to p.accent2, "warning" to p.warn, "red" to p.danger, "green" to p.ok, "blue" to p.info)) for (bg in listOf(p.bg, p.card, p.cardHi, p.cardTop)) assertTrue("${t.label} ${a.label} $n ${contrast(c, bg)}", contrast(c, bg) >= 4.5f)
            assertTrue("${t.label} ${a.label} button", contrast(p.onAccent, p.accent) >= 4.5f)
        }
        assertEquals("Dark themes are as they were", spec(AppTheme.STAGE).accent, palette(spec(AppTheme.STAGE), null).accent)
    }
}
