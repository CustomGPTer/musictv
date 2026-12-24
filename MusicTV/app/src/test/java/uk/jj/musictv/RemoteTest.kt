// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import uk.jj.musictv.core.Core
import uk.jj.musictv.core.Idle
import uk.jj.musictv.data.Arrows
import uk.jj.musictv.data.LibraryData
import uk.jj.musictv.data.Look
import uk.jj.musictv.data.Pin
import uk.jj.musictv.data.Profile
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

/** Presses real remote buttons on every main screen and checks where they lead. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = TestApp::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class RemoteTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val left = KeyEvent.KEYCODE_DPAD_LEFT; private val right = KeyEvent.KEYCODE_DPAD_RIGHT; private val up = KeyEvent.KEYCODE_DPAD_UP; private val down = KeyEvent.KEYCODE_DPAD_DOWN
    private val ok = KeyEvent.KEYCODE_DPAD_CENTER; private val back = KeyEvent.KEYCODE_BACK

    @Before fun reset() { Nav.stack.clear(); Nav.tab = Tab.HOME; Overlays.panel = null; Overlays.toast = null; Overlays.pin = null; Overlays.keyboard = null; Idle.dim = false; Playback.preview(Now()); Playback.testPosition = null; Feed.reset(); SearchState.clear(); Core.unlock() }
    @After fun tidy() { Core.profiles.replaceAll(listOf(Profile("main", "Me"))); Core.switchProfile("main") }

    private fun open(tab: Tab = Tab.HOME, empty: Boolean = false, change: () -> Unit = {}) {
        Seed.fill(); if (empty) { Core.library.update { LibraryData() }; Feed.because.value = null }
        Nav.tab = tab; change(); rule.mainClock.autoAdvance = false
        rule.setContent { MusicRoot(rule.activity) }; settle(); settle()
    }
    private fun settle(n: Int = 10) { repeat(n) { rule.mainClock.advanceTimeBy(100); Thread.sleep(12); org.robolectric.shadows.ShadowLooper.idleMainLooper() } }
    private fun press(vararg codes: Int) = codes.forEach { c -> rule.runOnUiThread { rule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, c)); rule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, c)) }; settle() }
    private fun hold(c: Int, times: Int = 6) { rule.runOnUiThread { val t = android.os.SystemClock.uptimeMillis(); for (i in 0..times) rule.activity.dispatchKeyEvent(KeyEvent(t, t + i * 60L, KeyEvent.ACTION_DOWN, c, i)); rule.activity.dispatchKeyEvent(KeyEvent(t, t + 600, KeyEvent.ACTION_UP, c, 0)) }; settle() }
    private fun focused(): SemanticsNode? = rule.onAllNodes(isFocused()).fetchSemanticsNodes().singleOrNull()
    private fun at(): String = focused()?.let { n -> (n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }).joinToString("|") + "@" + n.boundsInRoot } ?: "nothing"
    private fun inMenu() = focused()?.let { it.boundsInRoot.left == 24f && it.boundsInRoot.right > 400f } == true

    private fun menuWorks(tab: Tab, empty: Boolean = false) {
        open(tab, empty)
        val start = at(); assertFalse("$tab starts in the screen: $start", inMenu() || start == "nothing")
        press(back); assertTrue("Back opens the menu on $tab, not ${at()}", inMenu())
        press(right); assertEquals("Right goes back to where it was on $tab", start, at())
        press(back, up, up, up, up, up, up, up, up); assertTrue(inMenu()); press(right); assertEquals("From the top of the menu", start, at())
        press(back, ok); assertEquals("OK on the place you're in", start, at())
        press(back, back); assertEquals("Back leaves the menu", start, at()); assertEquals(tab, Nav.tab); assertFalse(rule.activity.isFinishing); assertEquals("Press Back again to close Music TV", Overlays.toast?.first)
    }
    @Test fun menuHome() = menuWorks(Tab.HOME)
    @Test fun menuHomeEmpty() = menuWorks(Tab.HOME, true)
    @Test fun menuSearch() = menuWorks(Tab.SEARCH)
    @Test fun menuChannels() = menuWorks(Tab.CHANNELS)
    @Test fun menuLibrary() = menuWorks(Tab.LIBRARY)
    @Test fun menuLibraryEmpty() = menuWorks(Tab.LIBRARY, true)
    @Test fun menuPhone() = menuWorks(Tab.PHONE)
    @Test fun menuSettings() = menuWorks(Tab.SETTINGS)

    @Test fun secondBackClosesOnlyStraightAfter() {
        open(); press(back, back); press(right); press(back, back); assertFalse(rule.activity.isFinishing); press(back); assertTrue(rule.activity.isFinishing)
    }
    @Test fun everyPlaceOpensFromTheMenu() {
        open()
        for ((n, t) in listOf(1 to Tab.CHANNELS, 1 to Tab.LIBRARY, 1 to Tab.PHONE, 1 to Tab.SETTINGS)) { press(back); repeat(n) { press(down) }; press(ok); assertEquals(t, Nav.tab); assertFalse("Focus is in $t", inMenu() || at() == "nothing") }
    }
    @Test fun rowsKeepTheirPlace() {
        open(); press(right, right); val card = at(); press(down, down, up, up); assertEquals("Back on the same card", card.substringBefore("@"), at().substringBefore("@"))
        press(back, right); assertEquals(card.substringBefore("@"), at().substringBefore("@"))
    }
    @Test fun holdingOkOpensOptionsAndBackReturns() {
        open(); press(right); val card = at(); hold(ok); assertNotNull(Overlays.panel); assertEquals("Holding doesn't also play it", 0, Playback.now.value.queue.size)
        press(back); assertNull(Overlays.panel); assertEquals(card, at())
    }
    @Test fun aScreenOnTopReturnsToItsCard() {
        open(Tab.LIBRARY); press(down, right); val c = at(); press(ok); assertEquals(Route.LocalList("p1"), Nav.top); assertNotEquals("nothing", at()); press(right, down, down); press(back); assertNull(Nav.top); assertEquals(c, at())
    }

    // ---------------- the playing screen
    private fun playing(look: Look = Look.COVER, i: Int = 3) { open { Playback.preview(Now(queue = Queues.make(Seed.songs), index = i, look = look, lyrics = Seed.lyrics)); Playback.testPosition = 3000; Nav.stack.add(Route.Player) } }
    @Test fun leftAndRightChangeTheSong() { playing(); press(right); assertEquals(4, Playback.now.value.index); press(left); assertEquals(3, Playback.now.value.index) }
    @Test fun holdingAnArrowMovesInsideTheSong() { playing(); hold(right, 8); assertEquals("Same song", 3, Playback.now.value.index) }
    @Test fun arrowsCanBeSetToMoveInstead() { playing(); Core.settings.update { it.copy(arrows = Arrows.SEEK) }; settle(); press(right); assertEquals(3, Playback.now.value.index) }
    @Test fun upStepsThroughTheViews() { playing(Look.LYRICS); press(up); assertEquals(Look.VIDEO, Playback.now.value.look); press(up); assertEquals(Look.VISUAL, Playback.now.value.look); press(up); assertEquals(Look.COVER, Playback.now.value.look) }
    @Test fun downShowsButtonsThenTheQueue() {
        playing(); press(down); assertTrue(at(), at().startsWith("Play") || at().startsWith("Pause")); press(right); assertTrue(at(), at().startsWith("Next song")); press(up); assertTrue(at(), at().startsWith("Position"))
        press(down, down); settle(); assertTrue("The queue has the remote: ${at()}", at().startsWith("Slow Motion Sunday")); press(back); settle(); press(back); settle(); assertEquals("Buttons gone, still playing", Route.Player, Nav.top); press(back); assertNull(Nav.top); assertNotNull("The music carries on", Playback.now.value.track)
        assertNotEquals("nothing", at())
    }
    @Test fun holdingOkOnThePlayingScreen() { playing(); hold(ok); assertNotNull(Overlays.panel); press(back); assertNull(Overlays.panel); assertEquals(Route.Player, Nav.top) }
    @Test fun lyricsTimingIsRemembered() {
        playing(Look.LYRICS); hold(ok); val i = Overlays.panel!!.items.indexOfFirst { it.label.startsWith("Fix the lyrics") }; assertTrue(i >= 0); rule.runOnUiThread { Overlays.panel!!.items[i].onSelect(); Overlays.close() }; settle()
        press(right, right, left); assertEquals(250, Core.library.value.lyricShift[Seed.songs[3].id]); press(ok); press(right); assertEquals("Arrows change the song again", 4, Playback.now.value.index)
    }

    // ---------------- profiles
    @Test fun aKidsProfileIsKeptIn() {
        open { Core.settings.update { it.copy(parentPinHash = Pin.hash("4321")) }; Core.profiles.replaceAll(listOf(Profile("main", "Alex"), Profile("kid", "Robin", kids = true, okSongs = listOf(Seed.songs[0])))); Core.switchProfile("kid") }
        assertEquals(listOf(Seed.songs[0]), Core.visible(Seed.songs)); Playback.play(Seed.songs, 4); assertEquals("Only the approved song", 1, Playback.now.value.queue.size); Playback.stop(); settle()
        press(back, down, down, down, ok); assertNotNull("Settings asks for the PIN", Overlays.pin); press(KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_1); assertNotNull(Overlays.pin); assertNotEquals(Tab.SETTINGS, Nav.tab)
        press(KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_1); assertNull(Overlays.pin); assertEquals(Tab.SETTINGS, Nav.tab)
        rule.runOnUiThread { uk.jj.musictv.ui.switchTo("main") }; settle(); assertNotNull("Leaving needs the PIN", Overlays.pin); assertEquals("kid", Core.profiles.current.id)
    }
}
