package net.lifeupapp.app.ui.page.config

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import net.lifeupapp.app.ui.theme.LocalAppPalette

@Composable
internal fun PairingArt(modifier: Modifier) {
    val palette = LocalAppPalette.current
    Canvas(modifier) {
        val factor = minOf(size.width / 230f, size.height / 124f)
        withTransform({
            translate((size.width - 230f * factor) / 2, (size.height - 124f * factor) / 2)
            scale(factor, factor, Offset.Zero)
        }) {
            val accent = palette.accent
            val ink = palette.ink
            fun block(x: Int, y: Int, w: Int, h: Int, r: Int, color: Color) {
                drawRoundRect(color, Offset(x.toFloat(), y.toFloat()), Size(w.toFloat(), h.toFloat()), CornerRadius(r.toFloat()))
            }
            drawOval(accent.copy(alpha = .10f), Offset(12f, 101f), Size(207f, 17f))
            drawCircle(accent.copy(alpha = .07f), 58f, Offset(135f, 61f))
            // Monitor, stand and task list
            block(131, 81, 22, 26, 2, ink)
            block(112, 105, 60, 5, 2, ink)
            block(69, 19, 146, 79, 8, ink)
            block(73, 23, 138, 69, 5, palette.page)
            block(78, 28, 29, 59, 3, palette.accentSoft)
            block(81, 34, 23, 8, 3, accent)
            block(116, 33, 43, 5, 2, ink)
            repeat(3) { index ->
                val y = 45 + index * 14
                drawCircle(if (index == 0) accent else palette.border, 4f, Offset(120f, y + 4f))
                block(131, y + 2, 59 - index * 9, 4, 2, ink.copy(alpha = .20f))
            }
            // Phone and signal
            block(18, 38, 41, 73, 8, ink)
            block(21, 41, 35, 67, 6, accent)
            block(31, 40, 15, 5, 2, ink)
            block(31, 102, 15, 2, 1, palette.onAccent)
            drawCircle(palette.onAccent, 12f, Offset(38f, 74f))
            drawLine(accent, Offset(33f, 74f), Offset(37f, 78f), 2.5f, StrokeCap.Round)
            drawLine(accent, Offset(37f, 78f), Offset(44f, 70f), 2.5f, StrokeCap.Round)
            drawCircle(accent, 2.4f, Offset(42f, 27f))
            for (radius in listOf(8f, 15f, 22f)) {
                drawArc(accent, 229f, 82f, false, Offset(42f - radius, 27f - radius),
                    Size(radius * 2, radius * 2), style = Stroke(width = 3f, cap = StrokeCap.Round))
            }
        }
    }
}
