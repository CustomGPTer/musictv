// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import uk.jj.musictv.core.Core
import uk.jj.musictv.core.Idle
import uk.jj.musictv.core.Party
import uk.jj.musictv.core.RepairStatus
import uk.jj.musictv.data.AppTheme
import uk.jj.musictv.data.Look
import uk.jj.musictv.data.Profile
import uk.jj.musictv.data.ThemeMode
import uk.jj.musictv.data.Visual
import uk.jj.musictv.engine.Find
import uk.jj.musictv.engine.Hit
import uk.jj.musictv.engine.Queues
import uk.jj.musictv.engine.Stations
import uk.jj.musictv.player.Now
import uk.jj.musictv.player.Playback
import uk.jj.musictv.player.Viz
import uk.jj.musictv.ui.DimView
import uk.jj.musictv.ui.MusicRoot
import uk.jj.musictv.ui.Nav
import uk.jj.musictv.ui.OpeningFrame
import uk.jj.musictv.ui.Overlays
import uk.jj.musictv.ui.PhonePage
import uk.jj.musictv.ui.Route
import uk.jj.musictv.ui.SearchState
import uk.jj.musictv.ui.Tab
import java.io.File
import kotlin.math.abs
import kotlin.math.sin

/** Renders every main screen at 1920 x 1080 (a 1080p TV) so the look can be checked. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = TestApp::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
@OptIn(ExperimentalTestApi::class)
class ShotsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val out = File("build/shots").apply { mkdirs() }
    private val s = Seed.songs

    /** The pictures always show an evening and a home network, whenever and wherever they're made. */
    @Before fun evening() { val day = 86_400_000L; val want = (19 * 60 + 42) * 60_000L; java.util.TimeZone.setDefault(java.util.SimpleTimeZone(((want - System.currentTimeMillis() % day + day) % day).toInt(), "Evening")); uk.jj.musictv.core.LinkServer.testAddress = "192.168.1.20" }
    @org.junit.After fun usual() { java.util.TimeZone.setDefault(null); uk.jj.musictv.core.LinkServer.testAddress = null }
    @Before fun reset() { Nav.stack.clear(); Nav.tab = Tab.HOME; Overlays.panel = null; Overlays.qr = null; Idle.dim = false; PhonePage.party = false; Party.stop(); Playback.preview(Now()); Playback.testPosition = null; Viz.fake = { b -> for (i in b.indices) b[i] = (0.25f + 0.7f * abs(sin(i * 0.41f) * sin(i * 0.13f + 1))) * (1 - i / 80f) }; Core.unlock() }

    private fun settle(n: Int = 18) { rule.mainClock.advanceTimeBy(1200); repeat(n) { rule.mainClock.advanceTimeBy(80); Thread.sleep(45); org.robolectric.shadows.ShadowLooper.idleMainLooper() } }
    private fun shot(name: String, content: @Composable () -> Unit = { MusicRoot(rule.activity) }) { rule.mainClock.autoAdvance = false; rule.setContent { content() }; settle(); snap(name) }
    private fun keys(vararg k: Any) { k.forEach { x -> val key = x as Key; rule.onRoot().performKeyInput { pressKey(key) }; settle(6) } }
    private fun snap(name: String) {
        rule.mainClock.advanceTimeBy(300); org.robolectric.shadows.ShadowLooper.idleMainLooper()
        val v = rule.activity.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
        File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun playing(look: Look, i: Int = 0, at: Long = 36_000, more: (Now) -> Now = { it }) { Playback.testPosition = at; Playback.preview(more(Now(queue = Queues.make(s), index = i, look = look, from = "Saturday kitchen", lyrics = Seed.lyrics))); Nav.stack.add(Route.Player) }

    @Test fun opening() { val p = mutableFloatStateOf(0.2f); shot("01_opening_20") { OpeningFrame(p.floatValue) }; for (x in listOf(0.45f, 0.62f, 0.8f, 1f)) { p.floatValue = x; settle(3); snap("01_opening_${(x * 100).toInt()}") } }
    @Test fun home() { Seed.fill(); shot("02_home"); keys(Key.DirectionDown); snap("03_home_channels"); keys(Key.DirectionDown); snap("04_home_mixes"); keys(Key.DirectionDown, Key.DirectionDown, Key.DirectionDown); snap("05_home_lower") }
    @Test fun homeNew() { Core.settings.replace(uk.jj.musictv.data.Settings(openingAnimation = false, askWho = false, idleMinutes = 0)); Core.library.update { uk.jj.musictv.data.LibraryData() }; uk.jj.musictv.ui.Feed.reset(); uk.jj.musictv.ui.Feed.trending.value = s; shot("06_home_first_time") }
    @Test fun homeLight() { Seed.fill { it.copy(themeMode = ThemeMode.LIGHT) }; shot("07_home_light"); Core.settings.update { it.copy(themeMode = ThemeMode.DARK, darkTheme = AppTheme.OCEAN) }; settle(); snap("08_home_ocean") }
    @Test fun rail() { Seed.fill(); Playback.preview(Now(queue = Queues.make(s), index = 2, from = "Long drives")); shot("09_strip"); keys(Key.DirectionLeft); snap("10_rail") }
    @Test fun channels() { Seed.fill(); Nav.tab = Tab.CHANNELS; shot("11_channels") }
    @Test fun library() { Seed.fill(); Nav.tab = Tab.LIBRARY; shot("12_library") }
    @Test fun playlist() { Seed.fill(); Nav.stack.add(Route.LocalList("p1")); shot("13_playlist") }
    @Test fun search() { Seed.fill(); Nav.tab = Tab.SEARCH; shot("14_search_empty"); Nav.tab = Tab.HOME; settle(4); SearchState.apply { query = "paper"; searched = "paper"; rows[Find.SONGS] = s.map { Hit.Song(it.copy(video = false)) }; rows[Find.ARTISTS] = Seed.artists.map { Hit.Person(it) }; rows[Find.VIDEOS] = s.map { Hit.Song(it.copy(video = true)) } }; Nav.tab = Tab.SEARCH; settle(); snap("15_search") }
    @Test fun cover() { Seed.fill(); playing(Look.COVER); shot("20_cover") }
    @Test fun coverLong() { Seed.fill(); playing(Look.COVER, 1) { it.copy(lyrics = null) }; shot("21_cover_long"); keys(Key.DirectionDown); snap("22_controls"); keys(Key.DirectionDown); snap("23_queue") }
    @Test fun lyrics() { Seed.fill(); playing(Look.LYRICS, 4); shot("24_lyrics") }
    @Test fun visuals() { for (v in Visual.entries.drop(1)) Unit; Seed.fill { it.copy(visual = Visual.BARS) }; playing(Look.VISUAL, 5); shot("25_visual_BARS"); for (v in Visual.entries.drop(2)) { Core.settings.update { it.copy(visual = v) }; repeat(6) { settle(4) }; snap("25_visual_$v") } }
    @Test fun videoCaption() { Seed.fill(); playing(Look.VIDEO, 3, 6_000) { it.copy(hasVideo = true, station = Stations.all[0], from = "80s Hits") }; shot("26_video") }
    @Test fun optionsPanel() { Seed.fill(); shot("27_x"); uk.jj.musictv.ui.songOptions(s[3]); settle(); snap("27_options") }
    @Test fun error() { Seed.fill(); playing(Look.COVER) { it.copy(error = Playback.NO_NET) }; shot("28_error") }
    @Test fun phone() { Seed.fill(); Nav.tab = Tab.PHONE; shot("30_phone"); PhonePage.party = true; settle(); snap("31_party_off"); Party.start(); settle(); snap("32_party_on") }
    @Test fun dim() { Seed.fill(); Playback.preview(Now(queue = Queues.make(s), index = 0)); shot("33_dim") { DimView(false, 1_700_000_000_000) } }
    @Test fun settings() {
        Seed.fill(); Core.previewStatus(RepairStatus(RepairStatus.State.OK, "2026.12.20", System.currentTimeMillis() - 3_600_000, message = "Everything is working", mainOk = true, backupOk = true, mended = 3)); Nav.tab = Tab.SETTINGS; shot("40_settings_look")
        for (n in listOf("play", "screen", "sound", "video", "profiles", "phone", "privacy", "backup", "repair", "about")) { keys(Key.DirectionDown); snap("41_settings_$n") }
    }
    @Test fun profiles() { Seed.fill(); Core.profiles.replaceAll(listOf(Profile("main", "Alex"), Profile("b", "Sam", 1, 5), Profile("c", "Robin", 3, 3, kids = true))); Nav.stack.add(Route.Profiles); shot("42_profiles") }
    @Test fun station() { Seed.fill(); Nav.stack.add(Route.MakeStation(null)); shot("43_make_channel") }
    /** The largest text on the playing screen, with the longest name there is room for. */
    @Test fun largeText() {
        fun big() = Seed.fill { it.copy(textSize = uk.jj.musictv.data.TextSize.LARGER) }
        big(); playing(Look.COVER, 0); shot("50_large_cover"); Playback.preview(Now(queue = Queues.make(s.map { it.copy(title = "Northern Line, Last Train Home (The Long Way Round Version)", artist = "The Kestrel Club, Vesper & Lowe", album = "Copper & Rain, Collected") }), index = 1, look = Look.COVER, from = "Saturday kitchen")); settle(); snap("51_large_long")
        keys(Key.DirectionDown); snap("52_large_controls"); playing(Look.LYRICS, 1); settle(); snap("53_large_lyrics")
    }
    @Test fun lightThemes() {
        Seed.fill { it.copy(themeMode = ThemeMode.LIGHT, lightTheme = AppTheme.DAYLIGHT) }; Playback.preview(Now(queue = Queues.make(s), index = 2, error = Playback.NO_NET)); shot("54_light_daylight"); Core.settings.update { it.copy(lightTheme = AppTheme.MINT) }; Nav.stack.add(Route.LocalList("p1")); settle(); snap("55_light_mint")
        Core.settings.update { it.copy(lightTheme = AppTheme.BLOSSOM, accent = uk.jj.musictv.data.Accent.AMBER) }; Nav.stack.clear(); Nav.tab = Tab.SETTINGS; settle(); snap("56_light_blossom")
    }
    @Test fun asking() {
        Seed.fill(); shot("57_x"); Overlays.ask("New playlist", hint = "Give it a name") {}; settle(); snap("57_keyboard"); keys(Key.DirectionCenter); snap("58_keyboard_small"); Overlays.keyboard = null
        Core.settings.update { it.copy(parentPinHash = "x", parentCodeHash = "y") }; uk.jj.musictv.ui.guardParent {}; settle(); snap("59_pin"); keys(Key.DirectionDown, Key.DirectionDown, Key.DirectionDown, Key.DirectionCenter, Key.DirectionUp, Key.DirectionCenter, Key.DirectionCenter); snap("60_code"); Overlays.pin = null
        uk.jj.musictv.ui.showCode("48291736"); settle(); snap("61_code_shown")
    }
}
