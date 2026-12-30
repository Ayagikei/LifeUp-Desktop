package net.lifeupapp.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.DefaultContextMenuRepresentation
import androidx.compose.foundation.LocalContextMenuRepresentation
import androidx.compose.foundation.LocalScrollbarStyle
import androidx.compose.foundation.defaultScrollbarStyle
import androidx.compose.material.Colors
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.ExperimentalUnitApi
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import lifeupdesktop.composeapp.generated.resources.HONORSansCN_Regular
import lifeupdesktop.composeapp.generated.resources.Res

val LocalAppPalette = staticCompositionLocalOf {
    AppPalette.resolve(ThemeStyle.MODERN, dark = false)
}

@Composable
private fun desktopTypography(): androidx.compose.material.Typography {
    val font = FontFamily(org.jetbrains.compose.resources.Font(Res.font.HONORSansCN_Regular))
    fun type(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
        TextStyle(fontFamily = font, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = 0.sp)
    return androidx.compose.material.Typography(
        defaultFontFamily = font, h4 = type(34, 42, FontWeight.Bold), h5 = type(26, 34, FontWeight.Bold),
        h6 = type(20, 28, FontWeight.SemiBold), subtitle1 = type(16, 23, FontWeight.Medium),
        subtitle2 = type(14, 21, FontWeight.SemiBold), body1 = type(15, 22), body2 = type(14, 21),
        caption = type(13, 18), button = type(14, 20, FontWeight.Medium)
    )
}

val androidx.compose.material.Typography.wordmark: TextStyle
    get() = h5.copy(fontSize = 22.sp, lineHeight = 30.sp)

@OptIn(ExperimentalUnitApi::class)
@get:Composable
val androidx.compose.material.Typography.dialogTitle: TextStyle
    get() = TextStyle(fontSize = TextUnit(18f, TextUnitType.Sp), fontWeight = FontWeight.Medium)

@OptIn(ExperimentalUnitApi::class)
@get:Composable
val androidx.compose.material.Typography.dialogMessage: TextStyle
    get() = TextStyle(fontSize = TextUnit(14f, TextUnitType.Sp))

val Colors.unimportantText: Color
    @Composable get() = LocalAppPalette.current.muted

val Colors.important: Color
    get() = onSurface

val Colors.sidebar: Color
    @Composable get() = LocalAppPalette.current.sidebar

val Colors.cardBorder: Color
    @Composable get() = LocalAppPalette.current.border

val Colors.accentSoft: Color
    @Composable get() = LocalAppPalette.current.accentSoft

val Colors.coin: Color
    @Composable get() = LocalAppPalette.current.coin

val Colors.success: Color
    @Composable get() = LocalAppPalette.current.success

@OptIn(ExperimentalUnitApi::class)
val androidx.compose.material.Typography.subTitle3: TextStyle
    @Composable
    get() = TextStyle(
        fontSize = TextUnit(16f, TextUnitType.Sp),
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colors.important
    )

@Composable
fun AppTheme(
    style: ThemeStyle = ThemeStyle.MODERN,
    accentArgb: Int = 0,
    useDarkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val base = AppPalette.resolve(style, useDarkTheme)
    val palette = if (accentArgb != 0) base.withAccent(Color(accentArgb)) else base
    val scrollbar = defaultScrollbarStyle().copy(
        thickness = 5.dp, shape = RoundedCornerShape(3.dp),
        unhoverColor = palette.muted.copy(.29f), hoverColor = palette.muted.copy(.65f)
    )
    val contextMenu = remember(palette) {
        DefaultContextMenuRepresentation(
            backgroundColor = if (palette.isLight) palette.page else palette.field,
            textColor = palette.ink,
            itemHoverColor = palette.accentSoft,
        )
    }
    CompositionLocalProvider(
        LocalAppPalette provides palette,
        LocalScrollbarStyle provides scrollbar,
        LocalContextMenuRepresentation provides contextMenu,
    ) {
        MaterialTheme(
            colors = palette.toColors(),
            content = {
                val baseScheme = if (palette.isLight) androidx.compose.material3.lightColorScheme()
                    else androidx.compose.material3.darkColorScheme()
                // Date and time pickers are Material 3 even though the surrounding editor uses Material 2.
                androidx.compose.material3.MaterialTheme(
                    colorScheme = baseScheme.copy(
                        primary = palette.accentInk, onPrimary = palette.page,
                        primaryContainer = palette.accentSoft, onPrimaryContainer = palette.accentInk,
                        secondary = palette.accentInk, onSecondary = palette.page,
                        secondaryContainer = palette.accentSoft, onSecondaryContainer = palette.accentInk,
                        surface = palette.page, surfaceVariant = palette.field,
                        onSurface = palette.ink, onSurfaceVariant = palette.muted,
                        background = palette.desk, onBackground = palette.ink,
                        surfaceTint = palette.accentInk, error = palette.error
                    ),
                    content = content
                )
            },
            shapes = androidx.compose.material.Shapes(
                small = RoundedCornerShape(AppDimens.radiusButton),
                medium = RoundedCornerShape(AppDimens.radiusCard),
                large = RoundedCornerShape(18.dp)
            ),
            typography = desktopTypography()
        )
    }
}
