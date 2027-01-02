package net.lifeupapp.app.ui.theme

import androidx.compose.material.Colors
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

enum class ThemeStyle { JOURNAL, MODERN }

data class AppPalette(
    val desk: Color,
    val page: Color,
    val sidebar: Color,
    val ink: Color,
    val muted: Color,
    val border: Color,
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val coin: Color,
    val success: Color,
    val error: Color,
    val isLight: Boolean,
) {
    val field get() = lerp(page, ink, if (isLight) 0.035f else 0.065f)
    val hover get() = lerp(page, accent, if (isLight) 0.055f else 0.12f)
    val reward get() = if (isLight) Color(0xFF6941B2) else Color(0xFFC8AAFF)
    val accentInk = legible(accent, accentSoft, ink, page)
    val buttonFill = legible(accent, onAccent, if (onAccent.luminance() > .5f) Color.Black else Color.White)
    val secondaryLine get() = lerp(page, ink, if (isLight) 0.18f else 0.26f)

    fun toColors(): Colors = Colors(
        primary = accent,
        onPrimary = onAccent,
        // Material 2 checkboxes and radio buttons read secondary, not primary.
        secondary = accentInk,
        onSecondary = page,
        error = error,
        onError = if (isLight) Color.White else desk,
        background = desk,
        onBackground = ink,
        surface = page,
        onSurface = ink,
        isLight = isLight,
        primaryVariant = accent,
        secondaryVariant = accentInk
    )

    companion object {
        fun resolve(style: ThemeStyle, dark: Boolean): AppPalette = when (style) {
            ThemeStyle.JOURNAL -> if (dark) JournalDark else JournalLight
            ThemeStyle.MODERN -> if (dark) ModernDark else ModernLight
        }
    }
}

private val JournalLight = AppPalette(
    desk = Color(0xFFFAF7F2), page = Color(0xFFFFFDFC), sidebar = Color(0xFFF5F0E8),
    ink = Color(0xFF2C231E), muted = Color(0xFF706259), border = Color(0xFFE9E1D7),
    accent = Color(0xFFC45C26), onAccent = Color.White, accentSoft = Color(0xFFFCE9D9),
    coin = Color(0xFF92550B), success = Color(0xFF237251), error = Color(0xFFB33C2D), isLight = true
)

private val JournalDark = AppPalette(
    desk = Color(0xFF191714), page = Color(0xFF24201C), sidebar = Color(0xFF201D19),
    ink = Color(0xFFF5EBDF), muted = Color(0xFFC0B4A7), border = Color(0xFF3B352F),
    accent = Color(0xFFF39759), onAccent = Color(0xFF231910), accentSoft = Color(0xFF462D20),
    coin = Color(0xFFFFCA68), success = Color(0xFF83D2AC), error = Color(0xFFFFA59C), isLight = false
)

private val ModernLight = AppPalette(
    desk = Color(0xFFF5F7FB), page = Color.White, sidebar = Color(0xFFFCFDFF),
    ink = Color(0xFF17243C), muted = Color(0xFF5C6A81), border = Color(0xFFE2E7F0),
    accent = Color(0xFF2563EB), onAccent = Color.White, accentSoft = Color(0xFFE7EFFF),
    coin = Color(0xFF935401), success = Color(0xFF0A755B), error = Color(0xFFC43844), isLight = true
)

private val ModernDark = AppPalette(
    desk = Color(0xFF10141C), page = Color(0xFF1A202D), sidebar = Color(0xFF151A24),
    ink = Color(0xFFF0F5FE), muted = Color(0xFFACB9CD), border = Color(0xFF2C3546),
    accent = Color(0xFF83ADFF), onAccent = Color(0xFF0C1D39), accentSoft = Color(0xFF20365D),
    coin = Color(0xFFFFCE6E), success = Color(0xFF6ED7B1), error = Color(0xFFFF939B), isLight = false
)

internal fun contrast(a: Color, b: Color): Float {
    val x = a.luminance() + 0.05f
    val y = b.luminance() + 0.05f
    return maxOf(x, y) / minOf(x, y)
}

internal fun legible(color: Color, background: Color, ink: Color, other: Color = background): Color {
    var candidate = color
    repeat(16) {
        if (contrast(candidate, background) >= 4.5f && contrast(candidate, other) >= 4.5f) return candidate
        candidate = lerp(candidate, ink, .1f)
    }
    return ink
}

val AccentPresets = listOf(
    Color(0xFFC45C26),
    Color(0xFF0D9488),
    Color(0xFF2563EB),
    Color(0xFF16A34A),
    Color(0xFFE11D48),
    Color(0xFF7C3AED),
)

fun AppPalette.withAccent(accent: Color): AppPalette {
    val on = if (contrast(accent, Color.White) >= contrast(accent, Color.Black)) Color.White else Color.Black
    return copy(accent = accent, onAccent = on, accentSoft = lerp(page, accent, if (isLight) 0.12f else 0.22f))
}
