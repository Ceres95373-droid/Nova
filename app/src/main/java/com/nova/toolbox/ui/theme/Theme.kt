package com.nova.toolbox.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova.toolbox.data.AppearanceSettings
import com.nova.toolbox.data.PageStyle
import java.time.LocalDate
import java.util.Locale

/**
 * Nova's complete runtime palette. Every color token used by screens is a
 * composable getter backed by [LocalNovaPalette], which lets the app switch
 * between light/dark and let each page resolve its own custom colors without
 * touching the individual screens.
 */
@Immutable
data class NovaPalette(
    val dark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val muted: Color,
    val text: Color,
    val secondary: Color,
    val mutedText: Color,
    val ink: Color,
    val onInk: Color,
    val onInkMuted: Color,
    val primary: Color,
    val primaryDeep: Color,
    val peach: Color,
    val peachSoft: Color,
    val butter: Color,
    val sage: Color,
    val sageDeep: Color,
    val mist: Color,
    val mistDeep: Color,
    val lilac: Color,
    val lilacDeep: Color,
    val rose: Color,
    val roseDeep: Color,
    val outline: Color,
    val danger: Color,
)

fun defaultLightPalette(): NovaPalette = NovaPalette(
    dark = false,
    background = Color(0xFFF8F3EB),
    surface = Color(0xFFFFFCF7),
    surfaceHigh = Color(0xFFFDF8F0),
    muted = Color(0xFFF2EBE0),
    text = Color(0xFF2C2420),
    secondary = Color(0xFF6F625A),
    mutedText = Color(0xFFA9988D),
    ink = Color(0xFF2C2420),
    onInk = Color(0xFFFFF9F2),
    onInkMuted = Color(0xFFE6D8CB),
    primary = Color(0xFFC97B4A),
    primaryDeep = Color(0xFF9E5B32),
    peach = Color(0xFFF3D2BA),
    peachSoft = Color(0xFFFBE8D8),
    butter = Color(0xFFF6E8C8),
    sage = Color(0xFFDDE7D3),
    sageDeep = Color(0xFF5F7F58),
    mist = Color(0xFFDCE6EE),
    mistDeep = Color(0xFF56738C),
    lilac = Color(0xFFE8DFF3),
    lilacDeep = Color(0xFF74608F),
    rose = Color(0xFFF6DCDC),
    roseDeep = Color(0xFFA65A55),
    outline = Color(0xFFEDE4D8),
    danger = Color(0xFFB3523F),
)

fun defaultDarkPalette(): NovaPalette = NovaPalette(
    dark = true,
    background = Color(0xFF14110F),
    surface = Color(0xFF1F1A17),
    surfaceHigh = Color(0xFF28221E),
    muted = Color(0xFF2A2420),
    text = Color(0xFFF5ECE2),
    secondary = Color(0xFFC8B7AA),
    mutedText = Color(0xFF978779),
    ink = Color(0xFF352A23),
    onInk = Color(0xFFFFF7EE),
    onInkMuted = Color(0xFFD8C5B5),
    primary = Color(0xFFE0A077),
    primaryDeep = Color(0xFFF1C2A0),
    peach = Color(0xFF5A3C2B),
    peachSoft = Color(0xFF32251E),
    butter = Color(0xFF3A3220),
    sage = Color(0xFF2A3727),
    sageDeep = Color(0xFFB5D1AA),
    mist = Color(0xFF25343F),
    mistDeep = Color(0xFFA6C8E2),
    lilac = Color(0xFF332B45),
    lilacDeep = Color(0xFFCEB9EF),
    rose = Color(0xFF3F2828),
    roseDeep = Color(0xFFEEAFA7),
    outline = Color(0xFF3B312B),
    danger = Color(0xFFEF8D7C),
)

// ------------------------------------------------------------------ palette seeds (Chrome-like swatches)

@Immutable
data class NovaPaletteSeed(
    val id: String,
    val label: String,
    val accent: Color,
    val lightBackground: Color,
    val lightSurface: Color,
    val darkBackground: Color,
    val darkSurface: Color,
)

val NovaPaletteSeeds: List<NovaPaletteSeed> = listOf(
    NovaPaletteSeed("caramel", "原版", Color(0xFFC97B4A), Color(0xFFF8F3EB), Color(0xFFFFFCF7), Color(0xFF14110F), Color(0xFF1F1A17)),
    NovaPaletteSeed("ocean", "海盐蓝", Color(0xFF4D6FC0), Color(0xFFF3F6FB), Color(0xFFFFFFFF), Color(0xFF101620), Color(0xFF19212D)),
    NovaPaletteSeed("teal", "湖水青", Color(0xFF2F8F86), Color(0xFFF1F8F6), Color(0xFFFFFFFF), Color(0xFF0D1918), Color(0xFF162825)),
    NovaPaletteSeed("forest", "森林绿", Color(0xFF4F8A55), Color(0xFFF4F8F1), Color(0xFFFFFFFF), Color(0xFF10180F), Color(0xFF1A2518)),
    NovaPaletteSeed("olive", "橄榄", Color(0xFF858347), Color(0xFFF7F6EE), Color(0xFFFFFFFF), Color(0xFF181711), Color(0xFF24221A)),
    NovaPaletteSeed("wheat", "燕麦", Color(0xFFB59462), Color(0xFFFAF6EE), Color(0xFFFFFFFF), Color(0xFF1B1712), Color(0xFF28221A)),
    NovaPaletteSeed("rose", "樱粉", Color(0xFFC05E7C), Color(0xFFFFF4F6), Color(0xFFFFFFFF), Color(0xFF1D1115), Color(0xFF2A1A20)),
    NovaPaletteSeed("violet", "葡萄紫", Color(0xFF7E5BB0), Color(0xFFF7F3FC), Color(0xFFFFFFFF), Color(0xFF17111F), Color(0xFF231A2D)),
    NovaPaletteSeed("lilac", "香芋紫", Color(0xFF9A86D8), Color(0xFFF6F3FC), Color(0xFFFFFFFF), Color(0xFF12101C), Color(0xFF1D1A2B)),
    NovaPaletteSeed("slate", "雾灰", Color(0xFF66798B), Color(0xFFF3F5F7), Color(0xFFFFFFFF), Color(0xFF11161A), Color(0xFF1B2329)),
)

val NovaPaletteIds: List<String> = NovaPaletteSeeds.map { it.id }

// ------------------------------------------------------------------ color strings / validation

private val HEX_COLOR = Regex("^#?([0-9a-fA-F]{6})$")

/** Parses #RRGGBB (optionally without '#'), returns null for invalid input. */
fun parseHexColor(raw: String?): Color? {
    if (raw.isNullOrBlank()) return null
    val match = HEX_COLOR.matchEntire(raw.trim()) ?: return null
    val rgb = match.groupValues[1].toLongOrNull(16) ?: return null
    return Color(0xFF000000L or rgb)
}

fun colorToHex(color: Color): String = String.format(
    Locale.US, "#%02X%02X%02X",
    (color.red * 255f + 0.5f).toInt().coerceIn(0, 255),
    (color.green * 255f + 0.5f).toInt().coerceIn(0, 255),
    (color.blue * 255f + 0.5f).toInt().coerceIn(0, 255),
)

private fun contrastOn(background: Color): Color =
    if (background.luminance() < 0.42f) Color(0xFFFFF7EE) else Color(0xFF2A211C)

private fun seedPalette(seed: NovaPaletteSeed, dark: Boolean): NovaPalette {
    val base = if (dark) defaultDarkPalette() else defaultLightPalette()
    if (seed.id == "caramel") return base
    val accent = seed.accent
    val bg = if (dark) seed.darkBackground else seed.lightBackground
    val surface = if (dark) seed.darkSurface else seed.lightSurface
    return base.copy(
        background = bg,
        surface = surface,
        surfaceHigh = lerp(surface, accent, if (dark) 0.07f else 0.025f),
        muted = lerp(bg, accent, if (dark) 0.10f else 0.06f),
        primary = if (dark) lerp(accent, Color.White, 0.18f) else accent,
        primaryDeep = if (dark) lerp(accent, Color.White, 0.50f) else lerp(accent, Color.Black, 0.25f),
        peach = lerp(accent, surface, if (dark) 0.68f else 0.72f),
        peachSoft = lerp(accent, surface, if (dark) 0.82f else 0.86f),
        butter = lerp(accent, surface, if (dark) 0.78f else 0.82f),
        outline = lerp(base.outline, accent, if (dark) 0.12f else 0.06f),
    )
}

/** Base palette for a palette id (ignores per-page overrides). */
fun basePaletteFor(paletteId: String, dark: Boolean, customAccent: String = ""): NovaPalette {
    if (paletteId.isBlank() || paletteId == "caramel") return if (dark) defaultDarkPalette() else defaultLightPalette()
    if (paletteId == "custom") {
        val accent = parseHexColor(customAccent) ?: return if (dark) defaultDarkPalette() else defaultLightPalette()
        val seed = NovaPaletteSeed(
            id = "custom",
            label = "自定义",
            accent = accent,
            lightBackground = Color(0xFFFCF8F2),
            lightSurface = Color(0xFFFFFFFF),
            darkBackground = Color(0xFF16120F),
            darkSurface = Color(0xFF221B16),
        )
        return seedPalette(seed, dark)
    }
    val seed = NovaPaletteSeeds.firstOrNull { it.id == paletteId }
        ?: return if (dark) defaultDarkPalette() else defaultLightPalette()
    return seedPalette(seed, dark)
}

// ------------------------------------------------------------------ appearance resolution

val BuiltinBackgrounds: List<String> = listOf("", "aurora", "sunset", "mint", "night", "paper", "grid")

fun backgroundLabel(id: String): String = when (id) {
    "" -> "无"
    "aurora" -> "极光"
    "sunset" -> "日落"
    "mint" -> "薄荷"
    "night" -> "星夜"
    "paper" -> "纸纹"
    "grid" -> "网格"
    else -> id
}

fun densityScale(density: String): Float = when (density) {
    "compact" -> 0.9f
    "spacious" -> 1.08f
    else -> 1.0f
}

fun densityLabel(density: String): String = when (density) {
    "compact" -> "紧凑"
    "spacious" -> "宽松"
    else -> "舒适"
}

@Immutable
data class ResolvedPage(
    val palette: NovaPalette,
    val style: PageStyle,
    val effectiveDark: Boolean,
)

val NovaPageIds: List<String> = listOf("home", "nodes", "routing", "ai", "settings")

fun pageLabel(pageId: String): String = when (pageId) {
    "home" -> "首页"
    "nodes" -> "节点"
    "routing" -> "路由"
    "ai" -> "AI"
    "settings" -> "设置"
    else -> pageId
}

/**
 * Resolves the palette for one page: base mode (system/light/dark) + palette
 * seed (+ optional daily rotation) + per-page background, rectangle colors,
 * hero color and accent overrides.
 */
fun resolvePageAppearance(
    appearance: AppearanceSettings,
    pageId: String,
    systemDark: Boolean,
    epochDay: Long = LocalDate.now().toEpochDay(),
): ResolvedPage {
    val modeDark = when (appearance.mode) {
        "dark" -> true
        "light" -> false
        else -> systemDark
    }
    val style = appearance.pages[pageId] ?: PageStyle()
    val bgOverride = parseHexColor(style.background)
    val nightBackdrop = style.backgroundImage == "night"
    val effectiveDark = bgOverride?.let { it.luminance() < 0.36f } ?: (nightBackdrop || modeDark)

    val paletteId = if (appearance.dailyRefresh) {
        val index = (((epochDay % NovaPaletteSeeds.size) + NovaPaletteSeeds.size) % NovaPaletteSeeds.size).toInt()
        NovaPaletteSeeds[index].id
    } else appearance.paletteId

    var p = basePaletteFor(paletteId, effectiveDark, appearance.customAccent)
    if (bgOverride != null) p = p.copy(background = bgOverride) else if (nightBackdrop) p = p.copy(background = Color(0xFF0E1326))
    parseHexColor(style.card)?.let { col ->
        p = p.copy(surface = col, surfaceHigh = lerp(col, p.background, 0.08f))
    }
    parseHexColor(style.cardAlt)?.let { col ->
        p = p.copy(surfaceHigh = col, peachSoft = col, butter = col)
    }
    parseHexColor(style.hero)?.let { col ->
        p = p.copy(ink = col, onInk = contrastOn(col), onInkMuted = lerp(contrastOn(col), col, 0.30f))
    }
    parseHexColor(style.accent)?.let { col ->
        p = p.copy(
            primary = col,
            primaryDeep = if (effectiveDark) lerp(col, Color.White, 0.45f) else lerp(col, Color.Black, 0.25f),
            peach = lerp(col, p.surface, if (effectiveDark) 0.68f else 0.72f),
        )
    }
    return ResolvedPage(p, style, effectiveDark)
}

// ------------------------------------------------------------------ CompositionLocal + token getters

val LocalNovaPalette = staticCompositionLocalOf { defaultLightPalette() }

/** Uploaded image paths for the current page's card rectangles. */
@Immutable
data class NovaPageAssets(
    val cardImage: String = "",
    val cardAltImage: String = "",
    val heroImage: String = "",
)

val LocalNovaAssets = staticCompositionLocalOf { NovaPageAssets() }

val CreamBg: Color @Composable @ReadOnlyComposable get() = LocalNovaPalette.current.background
val CreamSurface: Color @Composable @ReadOnlyComposable get() = LocalNovaPalette.current.surface
val CreamSurfaceHigh: Color @Composable @ReadOnlyComposable get() = LocalNovaPalette.current.surfaceHigh
val CreamMuted: Color @Composable @ReadOnlyComposable get() = LocalNovaPalette.current.muted
val Espresso: Color @Composable @ReadOnlyComposable get() = LocalNovaPalette.current.text
val Mocha: Color @Composable @ReadOnlyComposable get() = LocalNovaPalette.current.secondary
val Latte: Color @Composable @ReadOnlyComposable get() = LocalNovaPalette.current.mutedText
val Ink: Color @Composable @ReadOnlyComposable get() = LocalNovaPalette.current.ink
val OnInkMuted: Color @Composable @ReadOnlyComposable get() = LocalNovaPalette.current.onInkMuted
val Caramel: Color @Composable @ReadOnlyComposable get() = LocalNovaPalette.current.primary
val CaramelDeep: Color @Composable @ReadOnlyComposable get() = LocalNovaPalette.current.primaryDeep
val Peach: Color @Composable @ReadOnlyComposable get() = LocalNovaPalette.current.peach
val PeachSoft: Color @Composable @ReadOnlyComposable get() = LocalNovaPalette.current.peachSoft
val Butter: Color @Composable @ReadOnlyComposable get() = LocalNovaPalette.current.butter
val Sage: Color @Composable @ReadOnlyComposable get() = LocalNovaPalette.current.sage
val SageDeep: Color @Composable @ReadOnlyComposable get() = LocalNovaPalette.current.sageDeep
val Mist: Color @Composable @ReadOnlyComposable get() = LocalNovaPalette.current.mist
val MistDeep: Color @Composable @ReadOnlyComposable get() = LocalNovaPalette.current.mistDeep
val Lilac: Color @Composable @ReadOnlyComposable get() = LocalNovaPalette.current.lilac
val LilacDeep: Color @Composable @ReadOnlyComposable get() = LocalNovaPalette.current.lilacDeep
val Rose: Color @Composable @ReadOnlyComposable get() = LocalNovaPalette.current.rose
val RoseDeep: Color @Composable @ReadOnlyComposable get() = LocalNovaPalette.current.roseDeep
val OutlineSoft: Color @Composable @ReadOnlyComposable get() = LocalNovaPalette.current.outline
val Danger: Color @Composable @ReadOnlyComposable get() = LocalNovaPalette.current.danger

// ------------------------------------------------------------------ typography / shapes / Material theme

private val NovaTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Black,
        fontSize = 46.sp,
        lineHeight = 50.sp,
        letterSpacing = (-1.2).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 36.sp,
        lineHeight = 42.sp,
        letterSpacing = (-0.6).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.3).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 23.sp,
        lineHeight = 29.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
    ),
)

private val NovaShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(34.dp),
)

private fun NovaPalette.toColorScheme() = lightColorScheme(
    primary = primary,
    onPrimary = Color.White,
    primaryContainer = peach,
    onPrimaryContainer = text,
    secondary = secondary,
    onSecondary = Color.White,
    secondaryContainer = butter,
    onSecondaryContainer = text,
    tertiary = sageDeep,
    onTertiary = Color.White,
    tertiaryContainer = sage,
    onTertiaryContainer = text,
    background = background,
    onBackground = text,
    surface = surface,
    onSurface = text,
    surfaceVariant = muted,
    onSurfaceVariant = secondary,
    surfaceContainer = surface,
    surfaceContainerLow = surface,
    surfaceContainerLowest = surface,
    surfaceContainerHigh = surfaceHigh,
    surfaceContainerHighest = muted,
    outline = outline,
    outlineVariant = outline,
    error = danger,
    onError = Color.White,
    errorContainer = rose,
    onErrorContainer = text,
    scrim = Color(0x662C2420),
)

/** Provides [palette] + Material typography/shapes + Material color scheme. */
@Composable
fun NovaTheme(palette: NovaPalette = defaultLightPalette(), content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalNovaPalette provides palette) {
        MaterialTheme(
            colorScheme = palette.toColorScheme(),
            typography = NovaTypography,
            shapes = NovaShapes,
            content = content,
        )
    }
}
