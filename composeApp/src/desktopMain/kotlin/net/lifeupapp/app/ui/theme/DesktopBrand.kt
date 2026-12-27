package net.lifeupapp.app.ui.theme

import java.awt.Color
import java.awt.GradientPaint
import java.awt.RenderingHints
import java.awt.Taskbar
import java.awt.Window
import java.awt.geom.Path2D
import java.awt.image.BufferedImage
import java.util.prefs.Preferences

enum class CoverStyle {
    MINIMAL, ALPINE, CITY, IMAGE;

    val pixel get() = this == ALPINE || this == CITY

    fun save(preferences: Preferences) = preferences.put("lifeup.desktop.cover", name)

    companion object {
        fun load(preferences: Preferences): CoverStyle {
            val value = preferences.get("lifeup.desktop.cover", MINIMAL.name)
            return entries.find { it.name == value } ?: MINIMAL
        }
    }
}

// The launcher and the window share one sword silhouette. Pixel themes use a 24-cell grid.
internal fun desktopIcon(style: CoverStyle, accent: Int, size: Int = 256): BufferedImage {
    val result = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
    val g = result.createGraphics()
    try {
        val night = style == CoverStyle.CITY
        val blue = when (style) {
            CoverStyle.ALPINE -> Color(0x2472DC)
            CoverStyle.CITY -> Color(0x6948C4)
            else -> Color(accent)
        }
        val deep = if (night) Color(0x232758) else blue.darker()
        val ice = if (night) Color(0xE0C7FF) else Color(0xBDE6FF)
        val gold = Color(0xFFBE4C)
        if (style.pixel) {
            fun tile(x: Int, y: Int, w: Int, h: Int, color: Color) {
                g.color = color
                g.fillRect(x * size / 24, y * size / 24, (x+w) * size / 24 - x * size / 24,
                    (y+h) * size / 24 - y * size / 24)
            }
            for (y in 0..23) {
                val inset = when (minOf(y, 23-y)) { 0 -> 4; 1 -> 2; 2, 3 -> 1; else -> 0 }
                tile(inset, y, 24 - inset * 2, 1, if (y < 17) blue else deep)
            }
            for (i in 0..9) {
                tile(8+i, 13-i, 4, 2, Color.WHITE)
                tile(10+i, 14-i, 2, 2, ice)
            }
            tile(18, 3, 3, 2, Color.WHITE)
            tile(20, 5, 1, 2, ice)
            for (i in 0..4) tile(4+i, 18-i, 2, 2, ice)
            for (i in 0..5) tile(5+i, 12+i, 3, 2, gold)
            tile(3, 18, 3, 3, gold)
            tile(6, 4, 1, 5, Color.WHITE)
            tile(4, 6, 5, 1, Color.WHITE)
        } else {
            g.scale(size / 100.0, size / 100.0)
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.paint = GradientPaint(16f, 0f, blue.brighter(), 80f, 100f, deep)
            g.fillRoundRect(0, 0, 100, 100, 44, 44)
            fun shape(color: Color, vararg points: Int) {
                val path = Path2D.Float()
                path.moveTo(points[0].toFloat(), points[1].toFloat())
                for (i in 2 until points.size step 2) path.lineTo(points[i].toFloat(), points[i+1].toFloat())
                path.closePath()
                g.color = color
                g.fill(path)
            }
            shape(Color.WHITE, 31, 54, 64, 21, 84, 16, 79, 36, 46, 69)
            shape(ice, 39, 61, 84, 16, 79, 36, 46, 69)
            shape(Color.WHITE, 25, 81, 19, 75, 35, 59, 41, 65)
            g.rotate(Math.PI/4, 37.0, 63.0)
            g.color = gold
            g.fillRoundRect(16, 58, 42, 10, 9, 9)
            g.fillRoundRect(30, 77, 14, 12, 7, 7)
            g.rotate(-Math.PI/4, 37.0, 63.0)
            shape(Color.WHITE, 28, 16, 31, 25, 40, 28, 31, 31, 28, 40, 25, 31, 16, 28, 25, 25)
        }
    } finally {
        g.dispose()
    }
    return result
}

internal fun setDesktopIcon(window: Window, image: BufferedImage) {
    window.setIconImage(image)
    if (!Taskbar.isTaskbarSupported()) return
    val taskbar = Taskbar.getTaskbar()
    if (taskbar.isSupported(Taskbar.Feature.ICON_IMAGE)) {
        try {
            taskbar.iconImage = image
        } catch (_: UnsupportedOperationException) {
            // Some Linux desktop shells expose the feature without a running taskbar.
        } catch (_: SecurityException) {
            // Packaged window icons still work when the OS owns its launcher.
        }
    }
}
