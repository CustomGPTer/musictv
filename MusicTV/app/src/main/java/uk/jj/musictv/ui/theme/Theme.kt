// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uk.jj.musictv.data.Accent
import uk.jj.musictv.data.AppTheme
import uk.jj.musictv.data.Settings
import uk.jj.musictv.data.ThemeMode

/** A complete colour set for one theme. */
@Immutable
data class Spec(
    val bg: Color, val bg2: Color, val surface: Color, val surfaceHi: Color, val surfaceTop: Color,
    val text: Color, val textDim: Color, val accent: Color, val accent2: Color, val outline: Color, val dark: Boolean,
)

fun spec(t: AppTheme): Spec = when (t) {
    AppTheme.STAGE -> Spec(Color(0xFF120914), Color(0xFF431438), Color(0xFF1C1020), Color(0xFF27162C), Color(0xFF341E3A),
        Color(0xFFFBEEF6), Color(0xFFBFA3B8), Color(0xFFFF4F8B), Color(0xFFFFB84D), Color(0xFF4F3150), true)
    AppTheme.ENCORE -> Spec(Color(0xFFFFF8EF), Color(0xFFFFDDB8), Color(0xFFFFFFFF), Color(0xFFFAEDE0), Color(0xFFF1DFD2),
        Color(0xFF2B1230), Color(0xFF735A72), Color(0xFFC91F63), Color(0xFFB86E00), Color(0xFFE2CDBF), false)
    AppTheme.MIDNIGHT -> Spec(Color(0xFF070B16), Color(0xFF0E1630), Color(0xFF0C1324), Color(0xFF121B31), Color(0xFF1A2540),
        Color(0xFFE8ECF7), Color(0xFF9AA4BD), Color(0xFF2EE6C5), Color(0xFF8B7CFF), Color(0xFF2E3A58), true)
    AppTheme.CINEMA -> Spec(Color(0xFF000000), Color(0xFF0A0A0F), Color(0xFF07090E), Color(0xFF0E121B), Color(0xFF161B28),
        Color(0xFFF2F4F8), Color(0xFF9097A6), Color(0xFF2EE6C5), Color(0xFF8B7CFF), Color(0xFF262B38), true)
    AppTheme.OCEAN -> Spec(Color(0xFF031321), Color(0xFF062B45), Color(0xFF07202F), Color(0xFF0B2C40), Color(0xFF113A53),
        Color(0xFFE6F4FB), Color(0xFF8FB1C4), Color(0xFF3FD5FF), Color(0xFF5B8CFF), Color(0xFF1D4560), true)
    AppTheme.AURORA -> Spec(Color(0xFF0B0718), Color(0xFF1C0F38), Color(0xFF140D27), Color(0xFF1D1436), Color(0xFF281C48),
        Color(0xFFEFEAFB), Color(0xFFA79CC4), Color(0xFF5CF2A6), Color(0xFFB57BFF), Color(0xFF3A2C5E), true)
    AppTheme.EMBER -> Spec(Color(0xFF110C09), Color(0xFF2A1408), Color(0xFF1A1310), Color(0xFF241A15), Color(0xFF30231C),
        Color(0xFFFBEFE7), Color(0xFFBFA596), Color(0xFFFF8A3D), Color(0xFFFFC65C), Color(0xFF4A3529), true)
    AppTheme.FOREST -> Spec(Color(0xFF06120D), Color(0xFF0B2A1C), Color(0xFF0B1B14), Color(0xFF11261C), Color(0xFF183226),
        Color(0xFFE7F6EE), Color(0xFF93B5A3), Color(0xFF4BE3A0), Color(0xFFB9E66B), Color(0xFF244536), true)
    AppTheme.CRIMSON -> Spec(Color(0xFF14070B), Color(0xFF330C19), Color(0xFF1E0C12), Color(0xFF2A121A), Color(0xFF371923),
        Color(0xFFFBEAF0), Color(0xFFC197A6), Color(0xFFFF4F7B), Color(0xFFFF9A6B), Color(0xFF52222F), true)
    AppTheme.SLATE -> Spec(Color(0xFF0D1014), Color(0xFF1A2129), Color(0xFF151A20), Color(0xFF1C232B), Color(0xFF252E38),
        Color(0xFFEDF2F7), Color(0xFF9BA7B4), Color(0xFF7CC4FF), Color(0xFFA5B4FC), Color(0xFF34404D), true)
    AppTheme.NEON -> Spec(Color(0xFF07050D), Color(0xFF170A26), Color(0xFF0F0B18), Color(0xFF171222), Color(0xFF211A30),
        Color(0xFFF7F2FF), Color(0xFFA99BC0), Color(0xFFFF3DCB), Color(0xFF24E5FF), Color(0xFF362A4C), true)
    AppTheme.ROYAL -> Spec(Color(0xFF080A1E), Color(0xFF141A45), Color(0xFF0F1330), Color(0xFF161B3E), Color(0xFF1F264F),
        Color(0xFFEEF0FC), Color(0xFFA2A8CF), Color(0xFFFFC94D), Color(0xFF8C9BFF), Color(0xFF2E3670), true)
    AppTheme.DAYLIGHT -> Spec(Color(0xFFF4F6FB), Color(0xFFE3F7F2), Color(0xFFFFFFFF), Color(0xFFEFF2F9), Color(0xFFE5E9F3),
        Color(0xFF0D1326), Color(0xFF5A6480), Color(0xFF00A88E), Color(0xFF6E5CF0), Color(0xFFC9D0E0), false)
    AppTheme.ARCTIC -> Spec(Color(0xFFF2F7FC), Color(0xFFDDEBFA), Color(0xFFFFFFFF), Color(0xFFEAF1F9), Color(0xFFDDE7F3),
        Color(0xFF0B1A2C), Color(0xFF52677F), Color(0xFF126CD2), Color(0xFF0BA5C4), Color(0xFFC3D2E3), false)
    AppTheme.SANDSTONE -> Spec(Color(0xFFFAF5EE), Color(0xFFF5E3D2), Color(0xFFFFFCF8), Color(0xFFF3EBE0), Color(0xFFEBE0D2),
        Color(0xFF2A1D14), Color(0xFF715E4F), Color(0xFFBC4F24), Color(0xFF8E6B2F), Color(0xFFDCCBB8), false)
    AppTheme.BLOSSOM -> Spec(Color(0xFFFCF4F7), Color(0xFFF9E0EA), Color(0xFFFFFFFF), Color(0xFFF7EBF0), Color(0xFFF0DFE7),
        Color(0xFF2B1220), Color(0xFF795A69), Color(0xFFD63A78), Color(0xFF9B59D0), Color(0xFFE6CBD7), false)
    AppTheme.MINT -> Spec(Color(0xFFF1FAF6), Color(0xFFDAF3E7), Color(0xFFFFFFFF), Color(0xFFE8F5EE), Color(0xFFDAEDE3),
        Color(0xFF0E2219), Color(0xFF557264), Color(0xFF0E9F6E), Color(0xFF2B8CB8), Color(0xFFC2DCCF), false)
    AppTheme.PAPER -> Spec(Color(0xFFEFEFEC), Color(0xFFE2E4E8), Color(0xFFFAFAF8), Color(0xFFE9E9E5), Color(0xFFDEDFDA),
        Color(0xFF1A1C22), Color(0xFF61646D), Color(0xFF2747A8), Color(0xFF7A5230), Color(0xFFCACBC6), false)
}

fun accentOverride(a: Accent, dark: Boolean): Color? = when (a) {
    Accent.THEME -> null
    Accent.TEAL -> if (dark) Color(0xFF2EE6C5) else Color(0xFF00A88E)
    Accent.VIOLET -> if (dark) Color(0xFF9D8CFF) else Color(0xFF6E5CF0)
    Accent.BLUE -> if (dark) Color(0xFF4EA8FF) else Color(0xFF1677E5)
    Accent.AMBER -> if (dark) Color(0xFFFFB547) else Color(0xFFC77A00)
    Accent.ROSE -> if (dark) Color(0xFFFF6FA8) else Color(0xFFD63A78)
    Accent.LIME -> if (dark) Color(0xFFB4F05A) else Color(0xFF5E9C0F)
    Accent.CORAL -> if (dark) Color(0xFFFF7A66) else Color(0xFFD9472F)
}

/** Colours Material has no slot for. */
@Immutable
data class Palette(
    val accent: Color, val accent2: Color, val danger: Color, val warn: Color, val ok: Color, val info: Color,
    val bg: Color, val bg2: Color, val card: Color, val cardHi: Color, val cardTop: Color,
    val text: Color, val muted: Color, val outline: Color, val isDark: Boolean, val glow: Color, val onAccent: Color,
    val scrim: Color,
)

val LocalPalette = staticCompositionLocalOf { palette(spec(AppTheme.STAGE), null) }

/** True when lighter animations should be used (set from Settings > Motion and the TV's power). */
val LocalLightMotion = staticCompositionLocalOf { false }

fun palette(s: Spec, accentOver: Color?): Palette {
    // On the light themes these colours are used for words as well as buttons, so each is deepened just enough to read on every surface.
    val on = listOf(s.bg, s.surface, s.surfaceHi, s.surfaceTop)
    fun words(c: Color): Color { if (s.dark) return c; var x = c; var i = 0; while (i++ < 60 && on.any { contrast(x, it) < 4.6f }) x = Color(x.red * 0.97f, x.green * 0.97f, x.blue * 0.97f); return x }
    val a = words(accentOver ?: s.accent)
    // Whichever of dark or white text reads better on the accent, by measured contrast (WCAG relative luminance).
    val dark = Color(0xFF061412)
    val onA = if (contrast(a, dark) >= contrast(a, Color.White)) dark else Color.White
    return Palette(
        accent = a, accent2 = words(s.accent2),
        danger = if (s.dark) Color(0xFFFF5D73) else words(Color(0xFFD8334A)),
        warn = if (s.dark) Color(0xFFFFB547) else words(Color(0xFFC77A00)),
        ok = if (s.dark) Color(0xFF34D399) else words(Color(0xFF0E9F6E)),
        info = if (s.dark) Color(0xFF5AA9FF) else words(Color(0xFF2B6FD6)),
        bg = s.bg, bg2 = s.bg2, card = s.surface, cardHi = s.surfaceHi, cardTop = s.surfaceTop,
        text = s.text, muted = s.textDim, outline = s.outline, isDark = s.dark,
        glow = a.copy(alpha = if (s.dark) 0.45f else 0.3f), onAccent = onA,
        scrim = if (s.dark) Color.Black else Color(0xFF0D1326),
    )
}

private fun lin(c: Float): Float = if (c <= 0.03928f) c / 12.92f else Math.pow(((c + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
/** WCAG relative luminance. */
fun Color.relLuminance(): Float = 0.2126f * lin(red) + 0.7152f * lin(green) + 0.0722f * lin(blue)
/** WCAG contrast ratio between two solid colours (1 to 21). */
fun contrast(a: Color, b: Color): Float { val x = a.relLuminance(); val y = b.relLuminance(); return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f) }

private fun scheme(p: Palette): ColorScheme = if (p.isDark) darkColorScheme(
    primary = p.accent, onPrimary = p.onAccent, primaryContainer = p.accent.copy(alpha = 0.2f).compositeOver(p.card), onPrimaryContainer = p.accent,
    secondary = p.accent2, onSecondary = Color.Black, background = p.bg, onBackground = p.text, surface = p.card, onSurface = p.text,
    surfaceVariant = p.cardHi, onSurfaceVariant = p.muted, surfaceContainer = p.cardHi, surfaceContainerHigh = p.cardTop,
    outline = p.outline, error = p.danger,
) else lightColorScheme(
    primary = p.accent, onPrimary = p.onAccent, primaryContainer = p.accent.copy(alpha = 0.14f).compositeOver(Color.White), onPrimaryContainer = p.accent,
    secondary = p.accent2, onSecondary = Color.White, background = p.bg, onBackground = p.text, surface = p.card, onSurface = p.text,
    surfaceVariant = p.cardHi, onSurfaceVariant = p.muted, surfaceContainer = p.cardHi, surfaceContainerHigh = p.cardTop,
    outline = p.outline, error = p.danger,
)

/** Type sized for reading from the sofa (TV layouts are 960 x 540 dp). [k] is the viewer's text size (1 = normal). */
fun tvType(k: Float): Typography = TvType.let { t ->
    fun TextStyle.x() = copy(fontSize = fontSize * k, lineHeight = if (lineHeight.isSp) lineHeight * k else lineHeight, letterSpacing = letterSpacing)
    t.copy(displayLarge = t.displayLarge.x(), displayMedium = t.displayMedium.x(), displaySmall = t.displaySmall.x(), headlineMedium = t.headlineMedium.x(),
        headlineSmall = t.headlineSmall.x(), titleLarge = t.titleLarge.x(), titleMedium = t.titleMedium.x(), titleSmall = t.titleSmall.x(),
        bodyLarge = t.bodyLarge.x(), bodyMedium = t.bodyMedium.x(), bodySmall = t.bodySmall.x(), labelLarge = t.labelLarge.x(), labelMedium = t.labelMedium.x(), labelSmall = t.labelSmall.x())
}

/** Viewing comfort choices that change how focus and cards look. */
data class Comfort(val strongFocus: Boolean = false, val stillCards: Boolean = false, val bigCards: Boolean = false, val text: Float = 1f)
val LocalComfort = staticCompositionLocalOf { Comfort() }

/** A size of its own (not one of the theme's), still following the viewer's Text size. */
@Composable fun sized(n: Float) = (n * LocalComfort.current.text).sp

/** The display face: wide, rounded letters like a music channel's own titles. Used for names of places, never for small text. */
val Marquee = FontFamily(androidx.compose.ui.text.font.Font(uk.jj.musictv.R.font.unbounded_500, FontWeight.Medium), androidx.compose.ui.text.font.Font(uk.jj.musictv.R.font.unbounded_800, FontWeight.ExtraBold))
private val Plain = FontFamily.SansSerif

val TvType = Typography(
    displayLarge = TextStyle(fontFamily = Marquee, fontWeight = FontWeight.ExtraBold, fontSize = 36.sp, letterSpacing = (-0.8).sp, lineHeight = 42.sp),
    displayMedium = TextStyle(fontFamily = Marquee, fontWeight = FontWeight.ExtraBold, fontSize = 25.sp, letterSpacing = (-0.5).sp, lineHeight = 31.sp),
    displaySmall = TextStyle(fontFamily = Marquee, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp, letterSpacing = (-0.3).sp, lineHeight = 25.sp),
    headlineMedium = TextStyle(fontFamily = Plain, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, letterSpacing = (-0.2).sp, lineHeight = 23.sp),
    headlineSmall = TextStyle(fontFamily = Plain, fontWeight = FontWeight.Bold, fontSize = 15.5.sp, lineHeight = 20.sp),
    titleLarge = TextStyle(fontFamily = Plain, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 18.sp),
    titleMedium = TextStyle(fontFamily = Plain, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, lineHeight = 16.sp),
    titleSmall = TextStyle(fontFamily = Plain, fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp, lineHeight = 15.sp),
    bodyLarge = TextStyle(fontFamily = Plain, fontSize = 12.5.sp, lineHeight = 17.5.sp),
    bodyMedium = TextStyle(fontFamily = Plain, fontSize = 11.5.sp, lineHeight = 16.sp),
    bodySmall = TextStyle(fontFamily = Plain, fontSize = 11.sp, lineHeight = 14.5.sp),
    labelLarge = TextStyle(fontFamily = Plain, fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp),
    labelMedium = TextStyle(fontFamily = Plain, fontWeight = FontWeight.SemiBold, fontSize = 11.sp),
    labelSmall = TextStyle(fontFamily = Plain, fontWeight = FontWeight.Bold, fontSize = 10.5.sp),
)

val TvShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(26.dp),
)

@Composable
fun isDark(s: Settings): Boolean = when (s.themeMode) {
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
    ThemeMode.FOLLOW_TV -> isSystemInDarkTheme()
}

fun activeTheme(s: Settings, dark: Boolean): AppTheme = if (dark) s.darkTheme.takeIf { it.dark } ?: AppTheme.STAGE else s.lightTheme.takeIf { !it.dark } ?: AppTheme.ENCORE

/** Applies the chosen theme. Colours glide over half a second when the sun/moon button switches sides. */
@Composable
fun MusicTheme(s: Settings, lightMotion: Boolean = false, content: @Composable () -> Unit) {
    val dark = isDark(s)
    val t = activeTheme(s, dark)
    val target = palette(spec(t), accentOverride(s.accent, t.dark))
    val dur = if (lightMotion) 150 else 550
    val bg by animateColorAsState(target.bg, tween(dur), label = "bg")
    val bg2 by animateColorAsState(target.bg2, tween(dur), label = "bg2")
    val card by animateColorAsState(target.card, tween(dur), label = "card")
    val cardHi by animateColorAsState(target.cardHi, tween(dur), label = "cardHi")
    val cardTop by animateColorAsState(target.cardTop, tween(dur), label = "cardTop")
    val text by animateColorAsState(target.text, tween(dur), label = "text")
    val muted by animateColorAsState(target.muted, tween(dur), label = "muted")
    val accent by animateColorAsState(target.accent, tween(dur), label = "accent")
    val p = target.copy(bg = bg, bg2 = bg2, card = card, cardHi = cardHi, cardTop = cardTop, text = text, muted = muted, accent = accent,
        glow = accent.copy(alpha = target.glow.alpha))
    val comfort = Comfort(s.strongFocus, s.stillCards, s.bigCards, s.textSize.scale)
    CompositionLocalProvider(LocalPalette provides p, LocalLightMotion provides lightMotion, LocalComfort provides comfort) {
        MaterialTheme(colorScheme = scheme(p), typography = tvType(s.textSize.scale), shapes = TvShapes) {
            CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides p.text, content = content)
        }
    }
}
