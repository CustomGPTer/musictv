// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock
import uk.jj.musictv.core.Core
import uk.jj.musictv.core.Files
import uk.jj.musictv.core.Idle
import uk.jj.musictv.core.Party
import uk.jj.musictv.data.Look
import uk.jj.musictv.data.Pin
import uk.jj.musictv.data.Playlist
import uk.jj.musictv.data.Profile
import uk.jj.musictv.data.TextSize
import uk.jj.musictv.engine.Queues
import uk.jj.musictv.player.Now
import uk.jj.musictv.player.Playback
import uk.jj.musictv.ui.Feed
import uk.jj.musictv.ui.MusicRoot
import uk.jj.musictv.ui.Nav
import uk.jj.musictv.ui.Overlays
import uk.jj.musictv.ui.Route
import uk.jj.musictv.ui.SearchState
import uk.jj.musictv.ui.Tab
import uk.jj.musictv.ui.editProfile
import uk.jj.musictv.ui.guardParent
import uk.jj.musictv.ui.newPin
import uk.jj.musictv.ui.playlistOptions
import uk.jj.musictv.ui.songOptions
import java.time.Duration

/** On screen with a remote: locked profiles, PINs, the keyboard, searching, resting, USB drives and text size. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = TestApp::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class LocksTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ok = KeyEvent.KEYCODE_DPAD_CENTER

    @Before fun reset() { Core.unlock(); Nav.stack.clear(); Nav.tab = Tab.HOME; Overlays.clear(); Overlays.toast = null; Idle.dim = false; Idle.asking = false; Party.stop(); Playback.stop(); Playback.preview(Now()); Playback.testPosition = null; Feed.reset(); SearchState.clear(); Files.drives.value = emptyList() }
    @After fun tidy() { Playback.stop(); Party.stop(); Core.profiles.replaceAll(listOf(Profile("main", "Me"))); Core.switchProfile("main"); Files.drives.value = emptyList() }
    private fun open(tab: Tab = Tab.HOME, change: () -> Unit = {}) { Seed.fill(); Nav.tab = tab; change(); rule.mainClock.autoAdvance = false; rule.setContent { MusicRoot(rule.activity) }; settle(); settle() }
    private fun settle(n: Int = 10) { repeat(n) { rule.mainClock.advanceTimeBy(100); Thread.sleep(12); ShadowLooper.idleMainLooper() } }
    private fun ui(f: () -> Unit) { rule.runOnUiThread(f); settle() }
    private fun press(vararg codes: Int) = codes.forEach { c -> type(c); settle(5) }
    private fun type(c: Int, meta: Int = 0) { rule.runOnUiThread { val t = android.os.SystemClock.uptimeMillis(); rule.activity.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, c, 0, meta)); rule.activity.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, c, 0, meta)) }; settle(3) }
    private fun pin(n: String) = n.forEach { type(KeyEvent.KEYCODE_0 + (it - '0')) }
    private fun at(): String = rule.onAllNodes(isFocused()).fetchSemanticsNodes().singleOrNull()?.let { n -> (n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }).joinToString("|") } ?: "nothing"
    private fun texts(): List<String> = rule.onAllNodes(SemanticsMatcher("t") { it.config.contains(SemanticsProperties.Text) }, useUnmergedTree = true).fetchSemanticsNodes().flatMap { it.config[SemanticsProperties.Text].map { t -> t.text } }
    private fun box() = texts().first { it.endsWith("▏") }.dropLast(1)

    // ------------------------------------------------------------------ locks
    private fun two(pin: String) { Core.profiles.replaceAll(listOf(Profile("main", "Alex", pinHash = pin), Profile("b", "Sam"))); Core.switchProfile("main"); Seed.fill(); Core.unlock() }
    @Test fun nothingStaysOpenOverALockedProfile() {
        open { two("") }; Core.profiles.update("main") { it.copy(pinHash = Pin.hash("1234")) }; settle(); ui { songOptions(Seed.songs[2]) }; assertNotNull(Overlays.panel); ui { Core.lock() }; settle()
        assertNull("The panel went", Overlays.panel); assertTrue(texts().any { it.startsWith("Who's listening") }); ui { songOptions(Seed.songs[2]); Overlays.ask("New playlist") {}; Overlays.showQr("a", "b", "c") }; assertFalse("And nothing opens over it", Overlays.any)
        press(ok); assertNotNull("OK asks for the PIN", Overlays.pin); assertNull(Playback.now.value.track); pin("9999"); assertFalse(Core.unlocked); pin("1234"); settle(); assertTrue(Core.unlocked); assertEquals("main", Core.profiles.current.id)
    }
    @Test fun turningIntoAKidsProfileStopsEverything() {
        open { two(""); Nav.stack.add(Route.Profiles) }; Playback.preview(Now(queue = Queues.make(Seed.songs), index = 0)); Party.start(); settle(); assertTrue(Party.on.value)
        ui { editProfile(Core.profiles.current) }; ui { Overlays.panel!!.items.first { it.label == "Kids profile: off" }.let { Overlays.close(); it.onSelect() } }; settle()
        assertTrue(Core.kids != null); assertFalse("The party ends", Party.on.value); assertNull("The music stops", Playback.now.value.track); assertTrue(Nav.stack.isEmpty()); ui { Nav.railFocusTick++ }; settle(); assertFalse("The menu is a child's", texts().any { it == "Phone and party" }); assertTrue(texts().any { it == "Library" })
        ui { Playback.toggle() }; assertNull("And Play doesn't bring it back", Playback.now.value.track)
    }

    // ------------------------------------------------------------------ PINs
    @Test fun aNewPinIsTypedTwiceAndCanBeForgotten() {
        open(); fun make() = ui { newPin("New grown-up PIN") { p, c -> Core.settings.update { it.copy(parentPinHash = p, parentCodeHash = c) } } }
        make(); pin("1234"); assertEquals("Type it again", Overlays.pin!!.title); pin("1235"); assertEquals("A slip sets nothing", "", Core.settings.value.parentPinHash); assertEquals("New grown-up PIN", Overlays.pin!!.title)
        pin("2468"); pin("2468"); settle(); assertEquals(Pin.hash("2468"), Core.settings.value.parentPinHash); assertNull(Overlays.pin)
        val code = Overlays.panel!!.title.filter { it.isDigit() }; assertEquals(8, code.length); assertEquals(Pin.codeHash(code), Core.settings.value.parentCodeHash); ui { Overlays.close() }
        var through = 0; ui { guardParent { through++ } }; pin("0000"); assertEquals(0, through); assertTrue(texts().contains("Forgot"))
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, ok); assertTrue("${texts()}", texts().contains("Recovery code")); pin("00000000"); assertEquals("Not any eight numbers", 0, through); pin(code); settle(); assertEquals(1, through); assertEquals("The PIN is off", "", Core.settings.value.parentPinHash); assertNull(Overlays.pin)
    }
    @Test fun aPinWithoutACodeSaysSo() { open { Core.settings.update { it.copy(parentPinHash = Pin.hash("1111"), parentCodeHash = "") } }; ui { guardParent { } }; press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, ok); assertTrue(Overlays.toast!!.first.startsWith("No recovery code")); assertFalse(texts().contains("Recovery code")) }

    @Test fun allowingAListSaysWhatStaysOut() {
        open { Core.profiles.replaceAll(listOf(Profile("main", "Alex"), Profile("kid", "Robin", kids = true))) }; val list = Playlist("car", "Car", listOf(Seed.songs[0], Seed.songs[1].copy(explicit = true), Seed.songs[2].copy(title = "Salt (Explicit)")))
        ui { playlistOptions(list) }; val row = Overlays.panel!!.items.first { it.label.startsWith("Allow Car") }; assertTrue(row.detail, row.detail.startsWith("2 songs marked explicit")); ui { Overlays.close(); row.onSelect() }
        val k = Core.profiles.list.value[1]; assertTrue(Overlays.toast!!.first, "but not 2 songs" in Overlays.toast!!.first); assertEquals(listOf(true, false, false), list.tracks.map { k.approves(it) }); assertFalse("Even if a plain copy of it turns up", k.approves(Seed.songs[1]))
    }

    // ------------------------------------------------------------------ keyboard and searching
    @Test fun namesHaveCapitals() {
        var named = ""; open(Tab.LIBRARY); ui { Overlays.ask("New playlist") { named = it } }
        press(ok); assertEquals("The first letter", "A", box()); press(ok); assertEquals("Then small ones", "Aa", box())
        type(KeyEvent.KEYCODE_J, KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON); type(KeyEvent.KEYCODE_O); type(KeyEvent.KEYCODE_N); assertEquals("AaJon", box())
        type(KeyEvent.KEYCODE_ENTER); assertNull("Enter on a real keyboard is Done", Overlays.keyboard); assertEquals("AaJon", named)
        ui { Overlays.ask("New playlist") { named = it } }; type(KeyEvent.KEYCODE_X); press(KeyEvent.KEYCODE_DPAD_RIGHT); type(KeyEvent.KEYCODE_ENTER); assertNotNull("After an arrow, Enter is a remote's OK", Overlays.keyboard); assertEquals("xb", box())
    }
    @Test fun theShiftKeyChangesOneLetter() {
        open(Tab.LIBRARY); ui { Overlays.ask("Rename", "Bo") { } }; assertTrue(texts().contains("ABC")); assertTrue(texts().contains("g")); repeat(6) { press(KeyEvent.KEYCODE_DPAD_DOWN) }; repeat(4) { press(KeyEvent.KEYCODE_DPAD_LEFT) }; press(ok); assertTrue(texts().contains("G")); assertTrue(texts().contains("abc"))
        repeat(6) { press(KeyEvent.KEYCODE_DPAD_UP) }; press(ok); assertTrue("A capital: ${box()}", box().last().isUpperCase()); press(ok); assertTrue("Then small again: ${box()}", box().last().isLowerCase())
    }
    @Test fun halfWordsArentRemembered() {
        open(Tab.SEARCH) { Core.library.update { it.copy(searches = emptyList()) }; Core.settings.update { it.copy(searchHistory = true) } }
        for (c in "queen") { type(KeyEvent.keyCodeFromString("KEYCODE_" + c.uppercase())); settle(15) }
        assertEquals("Results came up on the way", "queen", SearchState.searched); assertEquals(emptyList<String>(), Core.library.value.searches); SearchState.remember(); assertEquals("Opening one remembers it", listOf("queen"), Core.library.value.searches)
    }
    @Test fun musicCarriesOnAfterAVoiceSearch() {
        val f = java.io.File(System.getProperty("java.io.tmpdir"), "voice.wav"); val n = 48_000 * 20; val b = java.nio.ByteBuffer.allocate(44 + n * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN); b.put("RIFF".toByteArray()).putInt(36 + n * 4).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(2).putInt(48_000).putInt(48_000 * 4).putShort(4).putShort(16).put("data".toByteArray()).putInt(n * 4); f.writeBytes(b.array())
        fun go(until: () -> Boolean): Boolean { repeat(400) { ShadowSystemClock.advanceBy(Duration.ofMillis(50)); ShadowLooper.idleMainLooper(); Thread.sleep(4); if (until()) return true }; return until() }
        Seed.fill { it.copy(endless = false) }; val app = rule.activity.application; org.robolectric.Shadows.shadowOf(app).declareComponentUnbindable(android.content.ComponentName(app, uk.jj.musictv.player.PlaybackService::class.java))
        Playback.play(listOf(uk.jj.musictv.engine.Track("v", "V", "V", durationSec = 20, uri = "file://" + f.path))); assertTrue(go { Playback.active.value }); SearchState.beforeVoice(); assertFalse(Playback.active.value); SearchState.afterVoice(); assertTrue(go { Playback.active.value })
        Playback.pause(); SearchState.beforeVoice(); SearchState.afterVoice(); assertFalse("Paused before stays paused", go { Playback.active.value })
    }

    // ------------------------------------------------------------------ resting and "Still listening?"
    @Test fun anOpenPanelDoesntKeepTheScreenLit() {
        open { Core.settings.update { it.copy(idleMinutes = 1) } }
        fun rests(): Boolean { Idle.wake(); ShadowSystemClock.advanceBy(Duration.ofMinutes(180)); repeat(3) { rule.mainClock.advanceTimeBy(5100); settle(2) }; return Idle.dim.also { Idle.dim = false } }
        assertTrue(rests()); ui { songOptions(Seed.songs[1]) }; assertTrue("With a panel left open too", rests()); assertNotNull("Which is still there afterwards", Overlays.panel)
    }
    @Test fun everyButtonCounts() {
        Seed.fill(); val a = Robolectric.buildActivity(MainActivity::class.java).create().get()
        fun hit(k: Int) { ShadowSystemClock.advanceBy(Duration.ofSeconds(5)); a.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, k)); a.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, k)) }
        for (k in listOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_NEXT, ok)) { Idle.asking = true; val before = Idle.lastInput; hit(k); assertFalse("$k answers", Idle.asking); assertTrue("$k is somebody there", Idle.lastInput > before) }
        Playback.preview(Now(queue = Queues.make(Seed.songs), index = 2)); Idle.asking = true; hit(KeyEvent.KEYCODE_MEDIA_NEXT); assertEquals("Answering does nothing else", 2, Playback.now.value.index)
        Idle.dim = true; hit(KeyEvent.KEYCODE_VOLUME_UP); assertTrue("Volume leaves the screen resting", Idle.dim); Idle.dim = false
        Idle.asking = true; uk.jj.musictv.player.SessionPlayer(Playback.deck.player).pause(); assertFalse("The TV's own controls count", Idle.asking)
    }

    @Test fun theOpeningSoundNeverPlaysOverMusic() {
        var made = 0; org.robolectric.shadows.ShadowMediaPlayer.setCreateListener { _, _ -> made++ }; val am = rule.activity.getSystemService(android.media.AudioManager::class.java)
        try {
            org.robolectric.Shadows.shadowOf(am).setIsMusicActive(true); Seed.fill { it.copy(openingAnimation = true, openingSound = true) }; rule.mainClock.autoAdvance = false
            val n = androidx.compose.runtime.mutableIntStateOf(0); rule.setContent { androidx.compose.runtime.key(n.intValue) { MusicRoot(rule.activity) } }; settle(3); assertEquals("Something is already on", 0, made)
            org.robolectric.Shadows.shadowOf(am).setIsMusicActive(false); n.intValue = 1; settle(3); assertEquals("In a quiet room it plays", 1, made)
        } finally { org.robolectric.shadows.ShadowMediaPlayer.setCreateListener(null) }
    }

    // ------------------------------------------------------------------ USB and text size
    @Test fun drivesAndFoldersWithTheSameNames() {
        val s = Seed.songs.map { it.copy(uri = "file:///storage/a/${it.id}.mp3") }; val z = s.map { it.copy(id = it.id + "b") }
        Files.drives.value = listOf(Files.Drive("USB drive", true, s, mapOf("All songs" to s.take(5), "Rock" to s.drop(5))), Files.Drive("USB drive", true, z, mapOf("B" to z)))
        open { Nav.stack.add(Route.Files) }; settle(); assertEquals("Both drives", 2, texts().count { it == "USB drive" }); assertTrue(texts().contains("Rock"))
        assertFalse("Only kinds that play", listOf("wma", "aiff", "aif").any { it in Files.TYPES }); assertTrue(listOf("mp3", "flac", "m4a", "wav").all { it in Files.TYPES })
    }
    @Test fun textSizeReachesThePlayingScreen() {
        fun height(t: String) = rule.onAllNodes(hasText(t), useUnmergedTree = true).fetchSemanticsNodes().maxOf { it.size.height }
        open { Playback.testPosition = 36_000; Playback.preview(Now(queue = Queues.make(Seed.songs), index = 0, look = Look.COVER, from = "Saturday kitchen")); Nav.stack.add(Route.Player) }
        val names = listOf("Paper Lanterns", "Marlowe Finch", "Long Way Round"); val a = names.map(::height); Core.settings.update { it.copy(textSize = TextSize.LARGER) }; settle(); settle(); names.map(::height).forEachIndexed { i, h -> assertTrue("${names[i]}: ${a[i]} to $h", h >= a[i] * 1.2) }
    }
}
