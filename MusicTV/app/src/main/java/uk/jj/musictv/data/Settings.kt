// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Every look the app can wear. Each one is a complete colour set; [dark] says which side of the sun/moon switch it sits on. */
@Serializable enum class AppTheme(val label: String, val dark: Boolean, val blurb: String) {
    STAGE("Stage", true, "Music TV's own: deep plum with stage-light pink"),
    MIDNIGHT("Midnight", true, "Deep navy with teal light"),
    CINEMA("Cinema", true, "True black for OLED screens"),
    OCEAN("Ocean", true, "Deep sea blue with bright cyan"),
    AURORA("Aurora", true, "Night purple with northern-lights green"),
    EMBER("Ember", true, "Warm charcoal with glowing orange"),
    FOREST("Forest", true, "Pine green with fresh mint"),
    CRIMSON("Crimson", true, "Dark wine with rose red"),
    SLATE("Slate", true, "Cool graphite with ice blue"),
    NEON("Neon", true, "Arcade black with pink and cyan"),
    ROYAL("Royal", true, "Deep indigo with gold"),
    ENCORE("Encore", false, "Music TV's own light look"),
    DAYLIGHT("Daylight", false, "Clean white with teal"),
    ARCTIC("Arctic", false, "Crisp white with cool blue"),
    SANDSTONE("Sandstone", false, "Warm cream with terracotta"),
    BLOSSOM("Blossom", false, "Soft pink with rose"),
    MINT("Mint", false, "Fresh white with green"),
    PAPER("Paper", false, "Soft grey with ink blue"),
}

/** Dark or light side (the sun and moon button on the home screen switches between them). */
@Serializable enum class ThemeMode(val label: String) { DARK("Dark"), LIGHT("Light"), FOLLOW_TV("Follow the TV") }

@Serializable enum class Accent(val label: String) { THEME("Theme's own"), TEAL("Teal"), VIOLET("Violet"), BLUE("Blue"), AMBER("Amber"), ROSE("Rose"), LIME("Lime"), CORAL("Coral") }

@Serializable enum class Motion(val label: String, val help: String) {
    AUTO("Automatic", "Full animations on capable TVs, lighter ones on slower sticks."),
    FULL("Full", "Every animation, at full quality."),
    LIGHT("Light", "Simpler, quicker animations for slower TV sticks."),
}

/** The four ways of looking at a song. One button on the playing screen steps through them. */
@Serializable enum class Look(val label: String) { COVER("Cover"), LYRICS("Lyrics"), VIDEO("Video"), VISUAL("Visualiser") }

@Serializable enum class Visual(val label: String, val help: String) {
    CHANGE("A different one each song", "Works through them all"),
    BARS("Skyline", "Bars that rise with each note"), RING("Halo", "A ring of light round the cover"), RIBBON("Ribbons", "The sound wave as silk"),
    BUBBLES("Lanterns", "Soft lights that swell with the bass"), TUNNEL("Tunnel", "Rings drifting towards you"), DUST("Stardust", "Stars that drift faster as it gets louder"),
}

@Serializable enum class SkipMode(val label: String, val help: String) {
    SOUND("When only listening", "Skips talking and long intros, but never cuts into a video you're watching"),
    ALWAYS("Always", "Also skips while a video is on screen"),
    OFF("Never", "Plays everything from start to finish"),
}

@Serializable enum class Arrows(val label: String, val help: String) {
    SONG("Change song", "Press left or right to change song, hold to move through it"),
    SEEK("Move 10 seconds", "Press left or right to jump 10 seconds; change song from the buttons on screen"),
}

@Serializable enum class OnLeave(val label: String, val help: String) {
    KEEP("Keep playing", "Music carries on until another app plays sound"),
    STOP("Stop", "Music pauses when you leave Music TV"),
}

@Serializable enum class IdleView(val label: String, val help: String) {
    DIM("Dim clock and cover", "A dark screen with the time and a slowly moving cover"),
    STAY("Same screen", "Stays as it is, drifting slightly so nothing burns in"),
    BLACK("Black screen", "Music only, with nothing on the screen"),
}

@Serializable enum class TextSize(val label: String, val scale: Float) { NORMAL("Normal", 1f), LARGE("Large", 1.15f), LARGER("Larger", 1.3f) }
@Serializable enum class LyricSize(val label: String, val scale: Float) { SMALL("Small", 0.8f), NORMAL("Normal", 1f), LARGE("Large", 1.25f), HUGE("Extra large", 1.5f) }

enum class EqPreset(val label: String, val bands: List<Float>) {
    FLAT("Flat", listOf(0f, 0f, 0f, 0f, 0f)), BASS("More bass", listOf(6f, 3f, 0f, 0f, 1f)), VOCAL("Clear voices", listOf(-2f, 0f, 3f, 4f, 1f)),
    BRIGHT("Bright", listOf(0f, -1f, 0f, 3f, 5f)), ROCK("Rock", listOf(4f, 2f, -1f, 2f, 4f)), DANCE("Dance", listOf(6f, 2f, -1f, 1f, 3f)),
    SMALL("Small TV speakers", listOf(4f, 2f, -1f, 2f, 1f)), SOFT("Soft", listOf(1f, 0f, -1f, -3f, -4f)),
}

@Serializable
data class Settings(
    // Look
    val themeMode: ThemeMode = ThemeMode.DARK,
    val darkTheme: AppTheme = AppTheme.STAGE,
    val lightTheme: AppTheme = AppTheme.ENCORE,
    val accent: Accent = Accent.THEME,
    /** The playing screen takes its colours from the cover. */
    val coverColours: Boolean = true,
    val motion: Motion = Motion.AUTO,
    val openingAnimation: Boolean = true,
    val openingSound: Boolean = true,
    // Viewing comfort
    val textSize: TextSize = TextSize.NORMAL,
    val strongFocus: Boolean = false,
    val stillCards: Boolean = false,
    val bigCards: Boolean = false,
    // Playing screen
    val songLook: Look = Look.COVER,
    val visual: Visual = Visual.CHANGE,
    val lyricSize: LyricSize = LyricSize.NORMAL,
    val arrows: Arrows = Arrows.SONG,
    val idleView: IdleView = IdleView.DIM,
    val idleMinutes: Int = 3,
    val captions: Boolean = true,
    // Playing
    val crossfade: Int = 0,
    val skip: SkipMode = SkipMode.SOUND,
    val endless: Boolean = true,
    val onLeave: OnLeave = OnLeave.KEEP,
    val stillHours: Int = 4,
    // Sound
    val eq: List<Float> = EqPreset.FLAT.bands,
    val evenVolume: Boolean = true,
    val night: Boolean = false,
    val audioDelayMs: Int = 0,
    val saveData: Boolean = false,
    // Video
    val videoQuality: Int = 1080,
    val codec: String = "auto",
    // Region
    val region: String = "GB",
    // Privacy
    val historyPaused: Boolean = false,
    val historyKeepDays: Int = 730,
    val searchHistory: Boolean = true,
    val tvHomeRow: Boolean = true,
    // Profiles and parental lock
    val askWho: Boolean = true,
    val parentPinHash: String = "",
    /** Hash of the code shown once when the grown-up PIN was made. */
    val parentCodeHash: String = "",
    // Phone and party
    val linkEnabled: Boolean = true,
    val tvName: String = "",
    val guestLimit: Int = 5,
    val partyQr: Boolean = true,
    val voiceNoticeShown: Boolean = false,
    // Self-repair and updates
    val autoRepair: Boolean = true,
    val autoUpdate: Boolean = true,
    // Backup
    val weeklyBackup: Boolean = true,
    val backupKeep: Int = 4,
    // First run
    val onboarded: Boolean = false,
    val tipsShown: Boolean = false,
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("musictv_settings", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
    private val _flow = MutableStateFlow(load())
    val flow: StateFlow<Settings> = _flow
    val value: Settings get() = _flow.value

    private fun load(): Settings = runCatching { prefs.getString("s", null)?.let { json.decodeFromString(Settings.serializer(), it) } }.getOrNull() ?: Settings()

    @Synchronized fun update(f: (Settings) -> Settings) {
        val n = f(_flow.value)
        _flow.value = n
        prefs.edit().putString("s", json.encodeToString(Settings.serializer(), n)).apply()
    }
    fun replace(s: Settings) = update { s }
}
