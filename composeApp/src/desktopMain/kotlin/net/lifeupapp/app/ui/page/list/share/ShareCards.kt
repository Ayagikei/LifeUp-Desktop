package net.lifeupapp.app.ui.page.list.share

import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import lifeupdesktop.composeapp.generated.resources.Res
import net.lifeupapp.app.ui.theme.desktopIcon
import net.lifeupapp.app.ui.theme.CoverStyle
import lifeupdesktop.composeapp.generated.resources.desk_share_done
import org.jetbrains.compose.resources.getString
import net.lifeupapp.app.ui.theme.AppPalette
import org.jetbrains.compose.resources.ExperimentalResourceApi
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.FontFormatException
import java.awt.Graphics2D
import java.awt.GraphicsEnvironment
import java.awt.RenderingHints
import java.awt.font.FontRenderContext
import java.awt.font.LineBreakMeasurer
import java.awt.font.TextAttribute
import java.awt.font.TextLayout
import java.awt.geom.Path2D
import java.awt.image.BufferedImage
import java.io.IOException
import java.text.AttributedString
import java.util.regex.Pattern
import kotlin.math.ceil

private const val WIDTH = 1080
private const val BOTTOM = 1388
private const val LEFT = 84
private const val TOP = 178
private val graphemes = Pattern.compile("\\X")
private val context = FontRenderContext(null, true, true)

@OptIn(ExperimentalResourceApi::class)
private suspend fun shareFont(): Font = try {
    Font.createFont(Font.TRUETYPE_FONT, Res.readBytes("font/HONORSansCN-Regular.ttf").inputStream())
} catch (_: FontFormatException) {
    Font(Font.SANS_SERIF, Font.PLAIN, 32)
} catch (_: IOException) {
    Font(Font.SANS_SERIF, Font.PLAIN, 32)
}

internal data class CardLine(
    val kind: Kind, val text: String, val layout: TextLayout?, val x: Int, val y: Int,
    val height: Int, val check: Boolean?, val dim: Boolean, val divider: Boolean,
)

private fun Kind.start() = when (this) {
    Kind.TITLE -> LEFT
    Kind.SUBTASK -> LEFT + 105
    else -> LEFT + 60
}

private fun Kind.points() = when (this) {
    Kind.TITLE -> 54
    Kind.TASK -> 36
    Kind.SUBTASK -> 31
    Kind.NOTE -> 29
}

private class CardFonts(val base: Font) {
    private val families = GraphicsEnvironment.getLocalGraphicsEnvironment().availableFontFamilyNames.toSet()
    private val fallbacks = (listOf(Font.DIALOG, "Apple Color Emoji", "Segoe UI Emoji", "Noto Color Emoji",
        "Noto Emoji", "Segoe UI Symbol", "PingFang SC", "Microsoft YaHei", "Noto Sans CJK SC")
        .filter { it == Font.DIALOG || it in families }).map { Font(it, Font.PLAIN, 32) }

    fun attributed(text: String, size: Int): AttributedString {
        val result = AttributedString(text)
        val normal = base.deriveFont(size.toFloat())
        result.addAttribute(TextAttribute.FONT, normal)
        val matcher = graphemes.matcher(text)
        while (matcher.find()) {
            if (normal.canDisplayUpTo(matcher.group()) == -1) continue
            val code = text.codePointAt(matcher.start())
            val font = fallbacks.find { it.canDisplayUpTo(matcher.group()) == -1 }
                ?: fallbacks.find { it.canDisplay(code) } ?: fallbacks.first()
            result.addAttribute(TextAttribute.FONT, font.deriveFont(size.toFloat()), matcher.start(), matcher.end())
        }
        return result
    }
}

// A dated text card uses the full column, without checklist indentation or completion statistics.
internal suspend fun layoutCards(blocks: List<ShareBlock>, palette: AppPalette, cardFooter: String? = null): ShareCards {
    val fonts = CardFonts(shareFont())
    val pages = mutableListOf<MutableList<CardLine>>(mutableListOf())
    var top = TOP
    for (block in blocks) {
        val kind = block.kind
        val size = if (cardFooter != null && kind == Kind.NOTE) 36 else kind.points()
        val x = if (cardFooter != null) LEFT else kind.start()
        var first = true
        fun addLine(text: String, layout: TextLayout?) {
            val height = maxOf((size * 1.45).toInt(), ceil((layout?.ascent ?: 0f) + (layout?.descent ?: 0f)).toInt())
            val spacing = when {
                !first -> 0
                kind == Kind.TASK -> 38
                else -> 10
            }
            if (top + spacing + height > BOTTOM) {
                pages.add(mutableListOf())
                top = TOP
            }
            val divider = first && kind == Kind.TASK && top > TOP
            if (top > TOP) top += spacing
            val check = if (first && (kind == Kind.TASK || kind == Kind.SUBTASK)) block.done else null
            pages.last().add(CardLine(kind, text, layout, x, top, height, check, block.done, divider))
            top += height
            first = false
        }
        for (line in block.text.lineSequence()) {
            currentCoroutineContext().ensureActive()
            if (line.isEmpty()) {
                addLine("", null)
                continue
            }
            val styled = fonts.attributed(line, size)
            val measure = LineBreakMeasurer(styled.iterator, context)
            val clusters = graphemes.matcher(line)
            var boundary = 0
            while (measure.position < line.length) {
                currentCoroutineContext().ensureActive()
                val start = measure.position
                val candidate = measure.nextOffset((WIDTH - LEFT - x - 10).toFloat())
                var end = start
                while (boundary < candidate && clusters.find()) {
                    boundary = clusters.end()
                    if (boundary <= candidate) end = boundary
                }
                if (boundary == candidate) end = candidate
                if (end <= start) end = boundary.coerceAtLeast(start + Character.charCount(line.codePointAt(start)))
                val layout = measure.nextLayout(Float.MAX_VALUE, end, false)
                addLine(line.substring(start, end), layout)
            }
        }
    }
    if (cardFooter != null) return ShareCards(pages, palette, fonts.base, null, cardFooter)
    val total = blocks.count { it.kind == Kind.TASK }
    val done = blocks.count { it.kind == Kind.TASK && it.done }
    return ShareCards(pages, palette, fonts.base, done.toFloat() / total.coerceAtLeast(1),
        getString(Res.string.desk_share_done, done, total))
}

internal class ShareCards(
    val pages: List<List<CardLine>>, palette: AppPalette, private val base: Font,
    private val progress: Float?, private val summary: String
) {
    private val paper = Color(palette.page.toArgb())
    private val ink = Color(palette.ink.toArgb())
    private val muted = Color(palette.muted.toArgb())
    private val accent = Color(palette.accentInk.toArgb())
    private val soft = Color(palette.accentSoft.toArgb())
    private val rule = Color(palette.border.toArgb())

    fun draw(index: Int): BufferedImage {
        val lines = pages[index]
        val bottom = lines.lastOrNull()?.let { it.y + it.height } ?: TOP
        val height = maxOf(520, bottom + 142)
        val image = BufferedImage(WIDTH, height, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)
            g.color = soft
            g.fillRect(0, 0, WIDTH, height)
            g.color = paper
            g.fillRoundRect(28, 28, WIDTH - 56, height - 56, 52, 52)
            header(g)
            for (line in lines) {
                if (line.divider) {
                    g.color = rule
                    g.fillRect(LEFT, line.y - 20, WIDTH - LEFT * 2, 2)
                }
                line.check?.let { done ->
                    val side = if (line.kind == Kind.TASK) 34 else 27
                    val cx = line.x - side - 18
                    val cy = line.y + (line.height - side) / 2
                    g.color = if (done) accent else muted
                    g.stroke = BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                    if (done) {
                        g.fillRoundRect(cx, cy, side, side, 10, 10)
                        g.color = paper
                        g.drawPolyline(intArrayOf(cx+7, cx+side*2/5, cx+side-6),
                            intArrayOf(cy+side/2, cy+side-8, cy+7), 3)
                    } else g.drawRoundRect(cx, cy, side, side, 10, 10)
                }
                g.color = if ((progress != null && line.kind == Kind.NOTE) || line.dim) muted else ink
                line.layout?.let { layout ->
                    val baseline = line.y + (line.height + layout.ascent - layout.descent) / 2
                    layout.draw(g, line.x.toFloat(), baseline)
                }
            }
            g.color = muted
            g.font = base.deriveFont(26f)
            val page = "${index+1} / ${pages.size}"
            if (pages.size > 1) g.drawString(page, WIDTH - LEFT - g.fontMetrics.stringWidth(page), height - 74)
            if (progress == null) {
                g.drawString(summary, LEFT, height - 74)
            } else {
                g.drawString(summary, LEFT + 273, height - 74)
                g.color = soft
                g.fillRoundRect(LEFT, height - 88, 250, 9, 9, 9)
                g.color = accent
                g.fillRoundRect(LEFT, height - 88, (250 * progress).toInt(), 9, 9, 9)
            }
        } finally {
            g.dispose()
        }
        return image
    }

    private fun header(g: Graphics2D) {
        g.drawImage(desktopIcon(CoverStyle.MINIMAL, accent.rgb, 52), LEFT, 78, null)
        g.color = accent
        g.font = base.deriveFont(Font.BOLD, 36f)
        g.drawString("LifeUp", LEFT + 65, 118)
        g.color = soft
        g.fillOval(884, 65, 66, 66)
        val ridge = Path2D.Float().apply {
            moveTo(740.0, 129.0)
            curveTo(798.0, 124.0, 817.0, 68.0, 855.0, 94.0)
            curveTo(894.0, 122.0, 914.0, 124.0, 993.0, 80.0)
            lineTo(993.0, 138.0)
            lineTo(740.0, 138.0)
            closePath()
        }
        g.fill(ridge)
        g.color = accent
        g.drawArc(802, 108, 217, 89, 25, 128)
    }
}
