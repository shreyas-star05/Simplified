@file:OptIn(ExperimentalTextApi::class)

package com.simplified.app.ui.theme

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.simplified.app.R
import com.simplified.core.Look
import com.simplified.core.Roundness
import com.simplified.core.Settings
import com.simplified.core.ThemeMode

data class Accent(val id: String, val name: String, val light: Long, val dark: Long)

val Accents = listOf(
    Accent("signal", "Signal red", 0xFFE4002B, 0xFFFF5A6E),
    Accent("saffron", "Saffron", 0xFFD9480F, 0xFFFF9459),
    Accent("marigold", "Marigold", 0xFFB7791F, 0xFFF2BB4F),
    Accent("forest", "Forest", 0xFF2F7D4F, 0xFF74D39C),
    Accent("teal", "Teal", 0xFF0F766E, 0xFF52D3C7),
    Accent("ocean", "Ocean", 0xFF0B63B5, 0xFF72B7FF),
    Accent("indigo", "Indigo", 0xFF4F46E5, 0xFFA9ADFF),
    Accent("plum", "Plum", 0xFF8E3BB7, 0xFFD69EF2),
    Accent("rose", "Rose", 0xFFC2185B, 0xFFFF8DB8),
    Accent("graphite", "Graphite", 0xFF26262C, 0xFFE8E8EC),
)

data class FontChoice(val id: String, val name: String)
val Fonts = listOf(FontChoice("archivo", "Archivo"), FontChoice("nunito", "Nunito"), FontChoice("fraunces", "Fraunces"), FontChoice("system", "System"))

/** The colours Simplified draws with, beyond Material's scheme. */
@Immutable
data class Tones(
    val dark: Boolean,
    val bg: Color,
    val surface: Color,
    val raised: Color,
    val sunken: Color,
    val line: Color,
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val holiday: Color,
    val holidayInk: Color,
    val leave: Color,
    val leaveInk: Color,
    val season: Color,
    val success: Color,
    val danger: Color,
    /** The warm "soft" look: shadowed cards without borders and black pills for selection. */
    val soft: Boolean = false,
) {
    /** Category colours are tuned for light backgrounds; lift them on dark ones. */
    fun cat(argb: Long): Color {
        val c = Color(argb)
        return if (dark) lerp(c, Color.White, 0.28f) else c
    }

    fun catSoft(argb: Long): Color = lerp(bg, cat(argb), if (dark) 0.22f else 0.12f)
}

@Immutable
data class Ui(
    val pad: Dp,
    val gap: Dp,
    val rowH: Dp,
    val corner: Dp,
    val cornerSm: Dp,
    val laneH: Dp,
    val chipText: Float,
    val haptics: Boolean,
    val animations: Boolean,
    val wide: FontFamily,
    val body: FontFamily,
)

val LocalTones = staticCompositionLocalOf { tonesFor(false, false, Accents[0].light, null) }
val LocalUi = staticCompositionLocalOf {
    Ui(16.dp, 10.dp, 52.dp, 20.dp, 12.dp, 15.dp, 10f, true, true, FontFamily.Default, FontFamily.Default)
}

fun tonesFor(dark: Boolean, black: Boolean, accentArgb: Long, dynamic: ColorScheme?, soft: Boolean = false): Tones {
    if (soft && !black) return softTones(dark, dynamic?.primary ?: Color(accentArgb))
    val accent = dynamic?.primary ?: Color(accentArgb)
    val bg = when {
        black -> Color(0xFF000000)
        dark -> dynamic?.background ?: Color(0xFF0E0F12)
        else -> dynamic?.surfaceContainerLowest?.let { lerp(it, Color(0xFFF6F5F2), 0.4f) } ?: Color(0xFFF6F5F2)
    }
    val surface = when {
        black -> Color(0xFF0C0C0E)
        dark -> dynamic?.surfaceContainer ?: Color(0xFF17181C)
        else -> Color(0xFFFFFFFF)
    }
    val raised = when {
        black -> Color(0xFF151518)
        dark -> dynamic?.surfaceContainerHigh ?: Color(0xFF1F2025)
        else -> Color(0xFFFFFFFF)
    }
    val sunken = when {
        black -> Color(0xFF09090A)
        dark -> Color(0xFF131418)
        else -> Color(0xFFEFEDE9)
    }
    val ink = if (dark) Color(0xFFEDEDF0) else Color(0xFF16161A)
    return Tones(
        dark = dark,
        bg = bg,
        surface = surface,
        raised = raised,
        sunken = sunken,
        line = if (dark) Color(0xFF2A2B31) else Color(0xFFE6E3DE),
        ink = ink,
        ink2 = if (dark) Color(0xFFA3A3AD) else Color(0xFF63636B),
        ink3 = if (dark) Color(0xFF6E6E78) else Color(0xFF9A9AA2),
        accent = accent,
        onAccent = if (accent.luminance() > 0.55f) Color(0xFF16161A) else Color.White,
        accentSoft = lerp(surface, accent, if (dark) 0.22f else 0.12f),
        holiday = if (dark) Color(0xFF2E1218) else Color(0xFFFDECEF),
        holidayInk = if (dark) Color(0xFFFF7A8A) else Color(0xFFD1002A),
        leave = if (dark) Color(0xFF35250F) else Color(0xFFFFF1DF),
        leaveInk = if (dark) Color(0xFFF3AE62) else Color(0xFFC46A12),
        season = if (dark) Color(0xFF5C5C66) else Color(0xFFB4B4BC),
        success = if (dark) Color(0xFF6BD49A) else Color(0xFF1E8E52),
        danger = if (dark) Color(0xFFFF7A7A) else Color(0xFFC62828),
    )
}

/** Warm paper tones: greige page, near-white cards, brown-black ink. */
private fun softTones(dark: Boolean, accent: Color): Tones {
    val surface = if (dark) Color(0xFF201D1A) else Color(0xFFFBF9F6)
    return Tones(
        dark = dark,
        bg = if (dark) Color(0xFF161412) else Color(0xFFECE7E1),
        surface = surface,
        raised = if (dark) Color(0xFF292521) else Color(0xFFFFFFFF),
        sunken = if (dark) Color(0xFF1B1916) else Color(0xFFE6E0D9),
        line = if (dark) Color(0xFF34302A) else Color(0xFFE2DBD2),
        ink = if (dark) Color(0xFFF2EEE9) else Color(0xFF1E1B18),
        ink2 = if (dark) Color(0xFFADA59C) else Color(0xFF6F6861),
        ink3 = if (dark) Color(0xFF79726A) else Color(0xFFA49C93),
        accent = accent,
        onAccent = if (accent.luminance() > 0.55f) Color(0xFF1E1B18) else Color.White,
        accentSoft = lerp(surface, accent, if (dark) 0.22f else 0.12f),
        holiday = if (dark) Color(0xFF33161A) else Color(0xFFFBE6E6),
        holidayInk = if (dark) Color(0xFFFF8A94) else Color(0xFFC21F35),
        leave = if (dark) Color(0xFF3A2A14) else Color(0xFFFCEBD6),
        leaveInk = if (dark) Color(0xFFF3AE62) else Color(0xFFB8620F),
        season = if (dark) Color(0xFF5E5850) else Color(0xFFBDB3A8),
        success = if (dark) Color(0xFF7FD3A0) else Color(0xFF2F8A57),
        danger = if (dark) Color(0xFFFF8A80) else Color(0xFFC0392B),
        soft = true,
    )
}

private fun schemeFrom(t: Tones): ColorScheme = if (t.dark) darkColorScheme(
    primary = t.accent, onPrimary = t.onAccent, primaryContainer = t.accentSoft, onPrimaryContainer = t.ink,
    secondary = t.ink2, onSecondary = t.bg, secondaryContainer = t.raised, onSecondaryContainer = t.ink,
    tertiary = t.accent, background = t.bg, onBackground = t.ink, surface = t.surface, onSurface = t.ink,
    surfaceVariant = t.raised, onSurfaceVariant = t.ink2, outline = t.ink3, outlineVariant = t.line,
    surfaceContainerLowest = t.bg, surfaceContainerLow = t.surface, surfaceContainer = t.surface,
    surfaceContainerHigh = t.raised, surfaceContainerHighest = t.raised, inverseSurface = t.ink, inverseOnSurface = t.bg,
    error = t.danger, errorContainer = lerp(t.surface, t.danger, 0.2f), onErrorContainer = t.ink, surfaceTint = Color.Transparent,
) else lightColorScheme(
    primary = t.accent, onPrimary = t.onAccent, primaryContainer = t.accentSoft, onPrimaryContainer = t.ink,
    secondary = t.ink2, onSecondary = Color.White, secondaryContainer = t.sunken, onSecondaryContainer = t.ink,
    tertiary = t.accent, background = t.bg, onBackground = t.ink, surface = t.surface, onSurface = t.ink,
    surfaceVariant = t.sunken, onSurfaceVariant = t.ink2, outline = t.ink3, outlineVariant = t.line,
    surfaceContainerLowest = Color.White, surfaceContainerLow = t.bg, surfaceContainer = t.surface,
    surfaceContainerHigh = t.surface, surfaceContainerHighest = t.sunken, inverseSurface = t.ink, inverseOnSurface = t.bg,
    error = t.danger, errorContainer = lerp(t.surface, t.danger, 0.12f), onErrorContainer = t.ink, surfaceTint = Color.Transparent,
)

private fun varFont(res: Int, weight: Int, width: Float?): Font {
    val settings = if (width != null) FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(width))
    else FontVariation.Settings(FontVariation.weight(weight))
    return Font(res, weight = FontWeight(weight), variationSettings = settings)
}

private fun family(id: String, wide: Boolean): FontFamily = when (id) {
    "archivo" -> FontFamily(listOf(400, 500, 600, 700, 800).map { varFont(R.font.archivo_var, it, if (wide) (if (it >= 700) 118f else 110f) else 100f) })
    "nunito" -> FontFamily(listOf(400, 500, 600, 700, 800).map { varFont(R.font.nunito_var, it, null) })
    "fraunces" -> if (wide) FontFamily(listOf(400, 500, 600, 700, 800).map { varFont(R.font.fraunces_var, it, null) })
    else FontFamily.Default
    else -> FontFamily.Default
}

private fun typography(body: FontFamily, wide: FontFamily): Typography {
    val b = Typography()
    fun TextStyle.f(fam: FontFamily) = copy(fontFamily = fam)
    return Typography(
        displayLarge = b.displayLarge.f(wide), displayMedium = b.displayMedium.f(wide), displaySmall = b.displaySmall.f(wide),
        headlineLarge = b.headlineLarge.f(wide).copy(fontWeight = FontWeight.ExtraBold),
        headlineMedium = b.headlineMedium.f(wide).copy(fontWeight = FontWeight.ExtraBold),
        headlineSmall = b.headlineSmall.f(wide).copy(fontWeight = FontWeight.Bold),
        titleLarge = b.titleLarge.f(wide).copy(fontWeight = FontWeight.Bold),
        titleMedium = b.titleMedium.f(body).copy(fontWeight = FontWeight.SemiBold),
        titleSmall = b.titleSmall.f(body).copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = b.bodyLarge.f(body), bodyMedium = b.bodyMedium.f(body), bodySmall = b.bodySmall.f(body),
        labelLarge = b.labelLarge.f(body).copy(fontWeight = FontWeight.SemiBold),
        labelMedium = b.labelMedium.f(body).copy(fontWeight = FontWeight.Medium),
        labelSmall = b.labelSmall.f(body).copy(fontWeight = FontWeight.Medium, fontSize = 11.sp),
    )
}

@Composable
fun isDarkFor(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK, ThemeMode.BLACK -> true
}

fun accentFor(id: String): Accent = Accents.firstOrNull { it.id == id } ?: Accents[0]

fun dynamicScheme(ctx: Context, dark: Boolean): ColorScheme = if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)

@Composable
fun SimplifiedTheme(s: Settings, content: @Composable () -> Unit) {
    val dark = isDarkFor(s.theme)
    val black = s.theme == ThemeMode.BLACK
    val ctx = LocalContext.current
    val tones = remember(dark, black, s.accent, s.look) {
        val acc = accentFor(s.accent)
        val dyn = if (s.accent == "wallpaper") runCatching { dynamicScheme(ctx, dark) }.getOrNull() else null
        tonesFor(dark, black, if (dark) acc.dark else acc.light, dyn, soft = s.look == Look.SOFT)
    }
    val bodyFamily = remember(s.font) { family(s.font, wide = false) }
    val wideFamily = remember(s.font) { family(s.font, wide = true) }
    val ui = remember(s.density, s.roundness, s.haptics, s.animations, bodyFamily, wideFamily) {
        val k = when (s.density) { com.simplified.core.Density.COMPACT -> 0.86f; com.simplified.core.Density.COMFORTABLE -> 1f; com.simplified.core.Density.SPACIOUS -> 1.14f }
        val corner = when (s.roundness) { Roundness.SHARP -> 6.dp; Roundness.SOFT -> 18.dp; Roundness.ROUND -> 28.dp }
        val cornerSm = when (s.roundness) { Roundness.SHARP -> 4.dp; Roundness.SOFT -> 10.dp; Roundness.ROUND -> 16.dp }
        Ui(
            pad = (16 * k).dp, gap = (10 * k).dp, rowH = (52 * k).dp, corner = corner, cornerSm = cornerSm,
            laneH = (15 * k).dp, chipText = 10f * (if (k < 1f) 0.95f else 1f), haptics = s.haptics, animations = s.animations,
            wide = wideFamily, body = bodyFamily,
        )
    }
    val density = LocalDensity.current
    val scaled = remember(density, s.textScale) { Density(density.density, density.fontScale * s.textScale) }
    MaterialTheme(colorScheme = schemeFrom(tones), typography = remember(bodyFamily, wideFamily) { typography(bodyFamily, wideFamily) }) {
        CompositionLocalProvider(LocalTones provides tones, LocalUi provides ui, LocalDensity provides scaled, content = content)
    }
}
