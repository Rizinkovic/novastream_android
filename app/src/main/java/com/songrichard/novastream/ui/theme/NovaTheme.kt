package com.songrichard.novastream.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.songrichard.novastream.core.Lang
import com.songrichard.novastream.core.T
import com.songrichard.novastream.data.Palette
import com.songrichard.novastream.data.Settings
import com.songrichard.novastream.data.ThemeMode

/** Same colour roles as the desktop `theme.rs::Colors`. */
@Immutable
data class NovaColors(
    val accent: Color,
    val accentHover: Color,
    val accentDark: Color,
    val wave1: Color,
    val wave2: Color,
    val wave3: Color,
    val canvas: Color,
    val bg: Color,
    val bar: Color,      // desktop "sidebar" -> bottom bar
    val card: Color,
    val cardHi: Color,
    val text: Color,
    val muted: Color,
    val stroke: Color,
    val danger: Color,
    val success: Color,
    val dark: Boolean,
)

private fun hex(h: Long) = Color(0xFF000000L or h)

/** Exact palette table from the desktop app (accent, hover, deep, wave-3, dark canvas). */
fun novaTarget(dark: Boolean, p: Palette): NovaColors {
    val (accent, hover, deep, w3, canvasDark) = when (p) {
        Palette.Blue -> listOf(0x3B8ED0L, 0x5AAEE8L, 0x1F538DL, 0x5AAEE8L, 0x0D1B2AL)
        Palette.Green -> listOf(0x1DB954L, 0x52C985L, 0x1A6B3AL, 0x52C985L, 0x0B1C10L)
        Palette.Pink -> listOf(0xE91E63L, 0xF06292L, 0x880E4FL, 0xF48FB1L, 0x1A0010L)
        Palette.Orange -> listOf(0xF57C00L, 0xFFAB40L, 0x8B4500L, 0xFFCC80L, 0x1A0D00L)
    }
    val a = hex(accent)
    val canvas = if (dark) hex(canvasDark) else lerp(Color.White, a, 0.10f)
    return if (dark) NovaColors(
        accent = a, accentHover = hex(hover), accentDark = hex(deep), wave1 = a, wave2 = hex(deep), wave3 = hex(w3),
        canvas = canvas, bg = hex(0x121212), bar = hex(0x000000), card = hex(0x1C1C1E), cardHi = hex(0x2A2A2D),
        text = hex(0xFFFFFF), muted = hex(0xA7A7AD), stroke = hex(0x2E2E32),
        danger = hex(0xEB5757), success = hex(0x4CD07D), dark = true,
    ) else NovaColors(
        accent = a, accentHover = hex(hover), accentDark = hex(deep), wave1 = a, wave2 = hex(deep), wave3 = hex(w3),
        canvas = canvas, bg = hex(0xF5F5F7), bar = hex(0xFFFFFF), card = hex(0xFFFFFF), cardHi = hex(0xEDEDF2),
        text = hex(0x1D1D1F), muted = hex(0x6E6E73), stroke = hex(0xD8D8DE),
        danger = hex(0xD93636), success = hex(0x1E9E55), dark = false,
    )
}

@Composable
private fun animated(t: NovaColors): NovaColors {
    val spec = tween<Color>(450)   // colours glide on theme/palette change, like the desktop app
    @Composable
    fun a(c: Color, label: String) = animateColorAsState(c, spec, label = label).value
    return NovaColors(
        accent = a(t.accent, "accent"), accentHover = a(t.accentHover, "hover"), accentDark = a(t.accentDark, "deep"),
        wave1 = a(t.wave1, "w1"), wave2 = a(t.wave2, "w2"), wave3 = a(t.wave3, "w3"),
        canvas = a(t.canvas, "canvas"), bg = a(t.bg, "bg"), bar = a(t.bar, "bar"), card = a(t.card, "card"),
        cardHi = a(t.cardHi, "cardHi"), text = a(t.text, "text"), muted = a(t.muted, "muted"), stroke = a(t.stroke, "stroke"),
        danger = a(t.danger, "danger"), success = a(t.success, "success"), dark = t.dark,
    )
}

val LocalNova = staticCompositionLocalOf<NovaColors> { error("NovaTheme missing") }
val LocalLang = staticCompositionLocalOf { Lang.Fr }

object Nova {
    val c: NovaColors @Composable @ReadOnlyComposable get() = LocalNova.current
}

/** Translate inside composables: `S.download.t()`. */
@Composable
@ReadOnlyComposable
fun T.t(): String = get(LocalLang.current)

@Composable
@ReadOnlyComposable
fun T.tf(vararg args: Any?): String = fmt(LocalLang.current, *args)

private val NovaTypography = Typography(
    headlineLarge = TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold),
    headlineMedium = TextStyle(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun NovaTheme(settings: Settings, content: @Composable () -> Unit) {
    val dark = when (settings.themeMode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Dark -> true
        ThemeMode.Light -> false
    }
    val c = animated(novaTarget(dark, settings.palette))
    val scheme = if (dark) darkColorScheme(
        primary = c.accent, onPrimary = Color.White, secondary = c.accentHover, background = c.bg, onBackground = c.text,
        surface = c.card, onSurface = c.text, surfaceVariant = c.cardHi, onSurfaceVariant = c.muted, outline = c.stroke, error = c.danger,
    ) else lightColorScheme(
        primary = c.accent, onPrimary = Color.White, secondary = c.accentHover, background = c.bg, onBackground = c.text,
        surface = c.card, onSurface = c.text, surfaceVariant = c.cardHi, onSurfaceVariant = c.muted, outline = c.stroke, error = c.danger,
    )
    CompositionLocalProvider(LocalNova provides c, LocalLang provides settings.lang) {
        MaterialTheme(colorScheme = scheme, typography = NovaTypography, content = content)
    }
}
